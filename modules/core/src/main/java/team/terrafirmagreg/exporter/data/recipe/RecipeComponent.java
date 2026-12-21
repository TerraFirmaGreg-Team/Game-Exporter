package team.terrafirmagreg.exporter.data.recipe;

import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import team.terrafirmagreg.exporter.contract.dto.recipe.PreparedRecipeRow;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeCategoryLayout;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeEntry;
import team.terrafirmagreg.exporter.contract.id.ResourceId;
import team.terrafirmagreg.exporter.data.recipe.dump.RecipeDump;
import team.terrafirmagreg.exporter.data.recipe.spool.RecipeSpool;
import team.terrafirmagreg.exporter.data.recipe.spool.RecipeSpooler;
import team.terrafirmagreg.exporter.data.recipe.spool.SpoolSlicer;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.dump.artifact.ArtifactAddress;
import team.terrafirmagreg.exporter.engine.demand.ResourceDemand;
import team.terrafirmagreg.exporter.engine.graph.ExportComponent;
import team.terrafirmagreg.exporter.engine.graph.NodeContext;
import team.terrafirmagreg.exporter.engine.graph.OutputKey;
import team.terrafirmagreg.exporter.engine.graph.PlanNode;
import team.terrafirmagreg.exporter.engine.report.ComponentResult;
import team.terrafirmagreg.exporter.engine.report.ComponentResultBuilder;
import team.terrafirmagreg.exporter.engine.run.ExecutionContext;
import team.terrafirmagreg.exporter.engine.run.Lane;
import team.terrafirmagreg.exporter.engine.run.RunScope;
import team.terrafirmagreg.exporter.engine.spec.ComponentKey;
import team.terrafirmagreg.exporter.engine.spec.ComponentKeys;
import team.terrafirmagreg.exporter.engine.spec.ExportSpec;
import team.terrafirmagreg.exporter.engine.spec.options.ModIdFilter;
import team.terrafirmagreg.exporter.engine.spec.options.RecipesComponentConfig;
import team.terrafirmagreg.exporter.spi.MergePolicy;
import team.terrafirmagreg.exporter.spi.SourceSet;
import team.terrafirmagreg.exporter.util.ExportLog;

public final class RecipeComponent implements ExportComponent {
    static final int WRITE_BATCH = 1024;
    private final SourceSet<RecipeSource> sources = new SourceSet<>("recipes", MergePolicy.ORDERED_OVERLAY);

    private static final Comparator<PreparedRecipeRow> ROW_ORDER = Comparator.comparing(
                    PreparedRecipeRow::order, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(PreparedRecipeRow::category)
            .thenComparing(PreparedRecipeRow::id);
    private static final Comparator<PreparedRecipeRow> LOCATION_ORDER =
            Comparator.comparing(PreparedRecipeRow::category).thenComparing(ROW_ORDER);

    static StreamingCardSink cardSink(RunScope scope, DumpLayout layout) {
        return new StreamingCardSink(scope, layout);
    }

    static ArtifactAddress.Asset recipeImageArtifact(String image) {
        if (image.startsWith("assets/")) {
            String[] parts = image.split("/", 3);
            if (parts.length == 3) {
                return new ArtifactAddress.Asset(parts[1], parts[2], ArtifactAddress.AssetKind.TEXTURE);
            }
        }
        return new ArtifactAddress.Asset("", image, ArtifactAddress.AssetKind.TEXTURE);
    }

    public RecipeComponent addSource(RecipeSource source) {
        sources.add(Objects.requireNonNull(source, "source"));
        return this;
    }

    @Override
    public ComponentKey id() {
        return ComponentKeys.DATA_RECIPES;
    }

    @Override
    public boolean hasSources() {
        return !sources.isEmpty();
    }

    @Override
    public List<PlanNode> nodes(NodeContext context) {
        if (sources.isEmpty()) {
            return List.of();
        }
        return List.of(captureNode(context));
    }

    @Override
    public Set<OutputKey<?>> inputs(NodeContext context) {
        return sources.isEmpty() ? Set.of() : Set.of(RecipeStageKeys.CAPTURED);
    }

    @Override
    public ComponentResult execute(ExportSpec request, DumpLayout layout, ExecutionContext context) throws IOException {
        RunScope scope = context.scope();
        ModIdFilter filter = request.filterFor(id());
        RecipeSnapshot captured = sources.isEmpty()
                ? RecipeSnapshot.empty()
                : context.find(RecipeStageKeys.CAPTURED)
                        .orElseThrow(() -> new IllegalStateException(
                                "recipe capture node did not publish " + RecipeStageKeys.CAPTURED.name()));
        RecipeSpool spool = captured.spool();
        ComponentResultBuilder result = ComponentResult.builder(id());
        for (String diagnostic : sources.diagnostics()) {
            result.diagnostic(diagnostic);
        }
        for (String diagnostic : captured.diagnostics()) {
            result.diagnostic(diagnostic);
        }
        ExportLog.Progress writes = ExportLog.progress("data.recipes.write", captured.recipeCount());
        WriteState state = new WriteState();
        if (spool != null) {
            streamSpool(spool, filter, layout, scope, state, writes, result);
        }
        scope.tasks().reapCompleted();
        writes.done();
        ExportLog.info(
                "recipe json submitted {} blocks/{}; card encodes in flight pending={}",
                state.submitted,
                state.writtenCount,
                scope.tasks().pendingCount());
        return assemble(state, result, context, scope);
    }

    private static void streamSpool(
            RecipeSpool spool,
            ModIdFilter filter,
            DumpLayout layout,
            RunScope scope,
            WriteState state,
            ExportLog.Progress writes,
            ComponentResultBuilder result)
            throws IOException {
        SpoolSlicer slicer = new SpoolSlicer(spool, filter);
        for (String partition : slicer.partitions()) {
            List<SpoolSlicer.SpooledRecipe> live = selectLive(slicer, partition, state);
            submitBlocks(slicer, partition, live, layout, scope, state);
            for (SpoolSlicer.SpooledRecipe recipe : live) {
                state.writtenCount++;
                writes.step();
                state.accept(recipe, slicer.row(recipe));
            }
        }
        state.oversizedBlocks = slicer.oversizedBlocks;
        try {
            spool.delete();
        } catch (IOException e) {
            result.diagnostic("Failed to clean up recipe spool: " + e.getMessage());
        }
    }

    private static List<SpoolSlicer.SpooledRecipe> selectLive(SpoolSlicer slicer, String partition, WriteState state)
            throws IOException {
        List<SpoolSlicer.SpooledRecipe> sorted = slicer.readPartition(partition);
        List<SpoolSlicer.SpooledRecipe> live = new ArrayList<>(sorted.size());
        for (SpoolSlicer.SpooledRecipe recipe : sorted) {
            if (!slicer.passFilter(recipe)) {
                continue;
            }
            if (!slicer.validId(recipe)) {
                state.invalidIds++;
                continue;
            }
            if (!slicer.validCategory(recipe)) {
                state.missingCategory++;
                continue;
            }
            live.add(recipe);
        }
        return live;
    }

    private static void submitBlocks(
            SpoolSlicer slicer,
            String partition,
            List<SpoolSlicer.SpooledRecipe> live,
            DumpLayout layout,
            RunScope scope,
            WriteState state)
            throws IOException {
        for (SpoolSlicer.BlockBatch batch : slicer.slice(partition, live)) {
            byte[] blockBytes = SpoolSlicer.assembleBlock(batch.entries);
            String path = batch.path;
            scope.tasks().submit(() -> RecipeDump.writeBlockBytes(layout, path, blockBytes));
            state.submitted++;
            state.blockCount++;
            if (state.submitted % WRITE_BATCH == 0) {
                scope.tasks().reapCompleted();
            }
        }
    }

    private static ComponentResult assemble(
            WriteState state, ComponentResultBuilder result, ExecutionContext context, RunScope scope) {
        state.categories.values().forEach(rows -> rows.sort(ROW_ORDER));
        state.locations.values().forEach(rows -> rows.sort(LOCATION_ORDER));
        Map<String, List<PreparedRecipeRow>> documents = new TreeMap<>();
        state.categories.forEach((category, rows) -> documents.put(category, List.copyOf(rows)));
        RecipeProjection projection = new RecipeProjection(Map.of(), documents, state.locations, state.oversizedBlocks);
        state.edgeRefs.sort(Comparator.comparing(RecipeEdges.SpooledRefs::scopedKey));
        RecipeEdges edges = RecipeEdges.invertSpooled(state.edgeRefs);
        result.ownedModIds(Set.copyOf(state.ownedNs))
                .resourceDemand(state.demand.build())
                .count("recipes", state.writtenCount);
        context.contribute(RecipeChannels.EDGES, edges);
        context.contribute(RecipeChannels.PROJECTION, projection);
        scope.metrics().record("recipeOversizedBlocks", state.oversizedBlocks);
        result.count("recipeBlocks", state.blockCount).count("recipeOversizedBlocks", state.oversizedBlocks);
        if (state.oversizedBlocks > 0) {
            result.diagnostic("Wrote " + state.oversizedBlocks
                    + " oversized recipes in individual blocks exceeding "
                    + RecipeProjection.DEFAULT_BLOCK_BYTES + " encoded JSON bytes");
        }
        if (state.invalidIds > 0) {
            result.diagnostic("Skipped " + state.invalidIds + " recipes with invalid ids");
        }
        if (state.missingCategory > 0) {
            result.diagnostic("Skipped " + state.missingCategory + " recipes without a usable category");
        }
        return result.build();
    }

    private static final class WriteState {
        final Map<String, List<PreparedRecipeRow>> categories = new TreeMap<>();
        final Map<String, List<PreparedRecipeRow>> locations = new TreeMap<>();
        final ResourceDemand.Builder demand = ResourceDemand.builder();
        final Set<String> ownedNs = new ObjectLinkedOpenHashSet<>();
        final List<RecipeEdges.SpooledRefs> edgeRefs = new ArrayList<>();
        int invalidIds;
        int missingCategory;
        int writtenCount;
        int submitted;
        int oversizedBlocks;
        int blockCount;

        void accept(SpoolSlicer.SpooledRecipe recipe, PreparedRecipeRow row) {
            categories
                    .computeIfAbsent(row.category(), ignored -> new ArrayList<>())
                    .add(row);
            locations.computeIfAbsent(row.id(), ignored -> new ArrayList<>()).add(row);
            edgeRefs.add(new RecipeEdges.SpooledRefs(recipe.scopedKey, recipe.bareId, recipe.edgesIn, recipe.edgesOut));
            for (String item : recipe.demandItems) {
                demand.itemId(item);
            }
            for (String block : recipe.demandBlocks) {
                demand.blockId(block);
            }
            for (String fluid : recipe.demandFluids) {
                demand.fluidId(fluid);
            }
            for (String texture : recipe.demandTextures) {
                demand.textureId(texture);
            }
            for (String entity : recipe.demandEntities) {
                demand.entityRef(entity);
            }
            String ns = ResourceId.namespaceOf(recipe.bareId);
            if (!ns.isEmpty()) {
                ownedNs.add(ns);
            }
        }
    }

    private PlanNode captureNode(NodeContext context) {
        return PlanNode.builder(RecipeStageKeys.CAPTURE_NODE, ctx -> {
                    RecipeSnapshot captured = captureAll(
                            context.layout(),
                            ctx.scope(),
                            context.request().data().recipes(),
                            context.request().filterFor(id()));
                    ctx.publish(RecipeStageKeys.CAPTURED, captured);
                })
                .lane(Lane.RENDER)
                .output(RecipeStageKeys.CAPTURED)
                .build();
    }

    private RecipeSnapshot captureAll(
            DumpLayout layout, RunScope scope, RecipesComponentConfig options, ModIdFilter filter) throws IOException {
        StreamingCardSink cards = options.cards() ? cardSink(scope, layout) : null;
        Map<String, RecipeCategoryLayout> layouts = new Object2ObjectLinkedOpenHashMap<>();
        Map<String, String> categoryIcons = new Object2ObjectLinkedOpenHashMap<>();
        List<String> diagnostics = new ObjectArrayList<>();
        ResourceDemand demand = ResourceDemand.empty();
        RecipeSpool spool = null;
        RecipeSpooler spooler = null;
        if (!sources.isEmpty()) {
            java.nio.file.Path spoolRoot =
                    layout.root().resolveSibling(layout.root().getFileName() + ".spool");
            spool = RecipeSpool.open(spoolRoot);
            spooler = new RecipeSpooler(spool);
        }
        for (RecipeSource source : sources.available()) {
            RecipeSnapshot snapshot =
                    source.capture(scope, filter, cards, options, layout, spooler == null ? null : spooler::accept);
            if (spooler != null && !snapshot.recipes().isEmpty()) {
                for (Map.Entry<String, RecipeEntry> e : snapshot.recipes().entrySet()) {
                    spooler.accept(
                            e.getKey(),
                            e.getValue(),
                            snapshot.layouts().get(e.getValue().category()));
                }
            }
            layouts.putAll(snapshot.layouts());
            categoryIcons.putAll(snapshot.categoryIcons());
            diagnostics.addAll(snapshot.diagnostics());
            demand = demand.merge(snapshot.demand());
        }
        int recipeCount = 0;
        if (spooler != null) {
            spool.close();
            recipeCount = spooler.written();
            demand = demand.merge(spooler.demand());
        }
        if (cards != null) {
            cards.resolve();
        }
        scope.metrics().record("recipeCardsQueued", cards == null ? 0 : cards.queued());
        return new RecipeSnapshot(Map.of(), layouts, demand, diagnostics, categoryIcons, spool, recipeCount);
    }
}
