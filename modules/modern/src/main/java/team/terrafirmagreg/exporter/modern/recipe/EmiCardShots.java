package team.terrafirmagreg.exporter.modern.recipe;

import com.mojang.blaze3d.platform.Window;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.widget.Widget;
import dev.emi.emi.config.EmiConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import team.terrafirmagreg.exporter.assets.atlas.ArgbImage;
import team.terrafirmagreg.exporter.data.recipe.capture.CardShot;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.data.recipe.capture.PaintEvidence;
import team.terrafirmagreg.exporter.data.recipe.capture.RecipeCardImage;
import team.terrafirmagreg.exporter.data.recipe.capture.RecipeCardSink;
import team.terrafirmagreg.exporter.data.recipe.capture.RedundantItemZones;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.engine.run.RunScope;
import team.terrafirmagreg.exporter.engine.spec.options.RecipesComponentConfig;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;
import team.terrafirmagreg.exporter.modern.recipe.BatchSettler.CellGrid;
import team.terrafirmagreg.exporter.modern.recipe.BatchSettler.CellSize;
import team.terrafirmagreg.exporter.modern.recipe.BatchSettler.PendingCard;
import team.terrafirmagreg.exporter.modern.texture.OffScreenRenderer;
import team.terrafirmagreg.exporter.util.ExportLog;

final class EmiCardShots implements AutoCloseable {

    private final RecipeCardSink sink;
    private final RecipesComponentConfig options;
    private final DumpLayout layout;
    private final RunScope scope;
    private final int savedMaxRecipeScreenHeight;
    private final CardStats stats = new CardStats();
    private final Map<String, CatPlan> catPlans = new HashMap<>();
    private final Map<String, SceneCapture.Result> scenes = new LinkedHashMap<>();
    private final Map<String, String> sceneCategories = new HashMap<>();
    private final Map<String, List<SceneCapture.DrawnText>> cardTexts = new LinkedHashMap<>();
    private final Map<String, EmiInfoText> infoTexts = new LinkedHashMap<>();
    private final Map<String, List<SceneCapture.DrawnItem>> cardItems = new LinkedHashMap<>();
    private final Map<String, List<CardWidget>> cardTips = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> multiblocks = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> sceneExtras = new LinkedHashMap<>();
    private final Map<String, String> categoryIcons = new LinkedHashMap<>();
    private final Map<String, PaintEvidence> paintEvidence = new LinkedHashMap<>();
    private final Set<String> failedCards = new HashSet<>();
    private final SceneJobs sceneJobs;
    private final EmiRecipeGui.Canvas canvas;
    private final BatchSettler settler;
    private final boolean nullAllowed;
    private int imageFailures;
    private int skippedTooLarge;
    private int cardsQueued;
    private final ExportLog.WarnCap warnCap = ExportLog.warnCapped(10);

    private static final class CatPlan {
        private final boolean allowed;
        private final boolean individual;
        private int count;

        private CatPlan(boolean allowed, boolean individual) {
            this.allowed = allowed;
            this.individual = individual;
        }
    }

    private EmiCardShots(RecipeCardSink sink, RecipesComponentConfig options, DumpLayout layout, RunScope scope) {
        this.sceneJobs = new SceneJobs(scope, stats, warnCap);
        this.sink = sink;
        this.options = options;
        this.layout = layout;
        this.scope = scope;
        this.nullAllowed = options.categoryAllowed(null);
        this.canvas = EmiRecipeGui.Canvas.create();
        var window = Minecraft.getInstance().getWindow();
        this.settler =
                new BatchSettler(windowSizedRenderer(window), canvas, stats, warnCap, this::accept, this::reshoot);
        this.savedMaxRecipeScreenHeight = EmiConfig.maximumRecipeScreenHeight;
        EmiConfig.maximumRecipeScreenHeight = RecipeCardImage.WEBP_MAX_EDGE;
        EmiViewportHeight.floor(9 + 7 * 18 + 5);
    }

    void overlay(String imageId, String category, AliOverlay.Spec spec) {
        if (spec == null) {
            return;
        }
        try {
            settler.ensureFramebuffer(
                    spec.contentW() * EmiRecipeGui.guiScale(), spec.contentH() * EmiRecipeGui.guiScale());
            RecipeCardImage image = AliOverlay.capture(canvas, settler.renderer(), spec);
            sinkAccept(imageId + ".overlay", category, image);
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            imageFailures++;
            warnCap.warn("card overlay {} failed: {}", imageId, t.toString());
        }
    }

    static EmiCardShots open(RecipeCardSink sink, RecipesComponentConfig options, DumpLayout layout, RunScope scope) {
        return sink == null ? null : new EmiCardShots(sink, options, layout, scope);
    }

    Map<String, Map<String, Object>> multiblocks() {
        return multiblocks;
    }

    Map<String, Map<String, Object>> sceneExtras() {
        return sceneExtras;
    }

    Map<String, List<SceneCapture.DrawnText>> cardTexts() {
        return cardTexts;
    }

    Map<String, List<CardWidget>> cardTips() {
        return cardTips;
    }

    Map<String, EmiInfoText> cardInfoTexts() {
        return infoTexts;
    }

    Map<String, List<SceneCapture.DrawnItem>> cardItems() {
        return cardItems;
    }

    Map<String, String> categoryIcons() {
        return categoryIcons;
    }

    int imageFailures() {
        return imageFailures;
    }

    int skippedTooLarge() {
        return skippedTooLarge;
    }

    int cardsQueued() {
        return cardsQueued;
    }

    CardStats stats() {
        return stats;
    }

    Set<String> failedCards() {
        return failedCards;
    }

    CardShot shoot(
            String recipeId,
            EmiPreparedCard prepared,
            List<Widget> emiWidgets,
            List<team.terrafirmagreg.exporter.data.recipe.capture.CardWidget> dumpWidgets,
            MemberGrid grid) {
        return new Shot(recipeId, prepared, emiWidgets, dumpWidgets, grid).run();
    }

    Map<String, PaintEvidence> paintEvidence() {
        return paintEvidence;
    }

    private void collectPaintEvidence(String id, SceneCapture.Result scene) {
        if (id == null) {
            return;
        }
        PaintEvidence next = scene == null
                ? new PaintEvidence(null, null, null)
                : new PaintEvidence(scene.suppressed(), scene.standard(), scene.rendered());
        paintEvidence.compute(id, (key, prev) -> prev == null ? next : prev.union(next));
    }

    private final class Shot {
        private final String recipeId;
        private final EmiPreparedCard prepared;
        private final List<Widget> emiWidgets;
        private final List<team.terrafirmagreg.exporter.data.recipe.capture.CardWidget> dumpWidgets;
        private final MemberGrid grid;

        private EmiRecipe recipe;
        private List<CardWidget> zoneWidgets;
        private Integer viewH;
        private int pw;
        private int ph;
        private int pageH;
        private String sinkCategory;
        private String category;
        private String batchCategory;
        private CatPlan plan;
        private int catFlags;

        private Shot(
                String recipeId,
                EmiPreparedCard prepared,
                List<Widget> emiWidgets,
                List<team.terrafirmagreg.exporter.data.recipe.capture.CardWidget> dumpWidgets,
                MemberGrid grid) {
            this.recipeId = recipeId;
            this.prepared = prepared;
            this.emiWidgets = emiWidgets;
            this.dumpWidgets = dumpWidgets;
            this.grid = grid;
        }

        private CardShot run() {
            try {
                recipe = prepared.recipe();
                zoneWidgets = suppressionWidgets();
                captureInfoText();
                int displayW = prepared.displayW();
                int displayH = prepared.displayH();
                viewH = grid != null ? grid.templateDisplayHeight() : null;
                pw = EmiRecipeGui.pixelW(displayW);
                ph = viewH != null ? EmiRecipeGui.pixelH(viewH) : EmiRecipeGui.pixelH(displayH);
                pageH = grid != null ? EmiRecipeGui.pixelH(grid.pageDisplayHeight()) : ph;
                boolean tooLarge = RecipeCardImage.exceedsWebpEdge(pw, ph);
                if (tooLarge) {
                    skippedTooLarge++;
                    return null;
                }
                boolean allowed = resolvePolicy();
                if (!allowed) {
                    stats.capped++;
                    return null;
                }
                boolean capped = isCapped();
                if (capped) {
                    stats.capped++;
                    return null;
                }
                Map<CellSize, List<PendingCard>> queue = selectQueue();
                boolean settle = queue == settler.deferredAsync();
                if (queue != null) {
                    settler.enqueue(
                            queue,
                            new CellSize(pw, ph),
                            PendingCard.builder()
                                    .id(recipeId)
                                    .recipe(recipe)
                                    .widgets(emiWidgets)
                                    .dumpWidgets(dumpWidgets)
                                    .zoneWidgets(zoneWidgets)
                                    .grid(grid)
                                    .category(sinkCategory)
                                    .displayW(displayW)
                                    .displayH(displayH)
                                    .pixelW(pw)
                                    .pixelH(ph)
                                    .concatFrom(prepared.concatFrom())
                                    .build(),
                            settle);
                    return new CardShot(EmiRecipeGui.MARGIN, pw, pageH);
                }
                return captureDirect();
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable t) {
                imageFailures++;
                warnCap.warn("card capture {} failed: {}", recipeId, t.toString());
                return null;
            }
        }

        private List<CardWidget> suppressionWidgets() {
            List<CardWidget> captured = RedundantItemZones.positionalSource(
                    prepared.widgets() == null ? List.of() : prepared.widgets().dumpWidgets());
            if (captured == null) {
                return null;
            }
            return grid == null ? captured : grid.compacted(captured);
        }

        private void captureInfoText() {
            if (recipe instanceof EmiInfoTextAccess access) {
                EmiInfoText infoText = access.gameExporter$infoText();
                if (infoText != null) {
                    infoTexts.put(recipeId, infoText);
                }
            }
        }

        private boolean resolvePolicy() {
            String preparedCategory = prepared.category();
            sinkCategory = preparedCategory == null || preparedCategory.isEmpty() ? null : preparedCategory;
            category = sinkCategory;
            batchCategory = pw <= BatchSettler.GRID_EDGE && ph <= BatchSettler.GRID_EDGE ? category : null;
            plan = category == null ? null : catPlan(category);
            boolean allowed = plan == null ? nullAllowed : plan.allowed;
            catFlags = 0;
            if (allowed && category != null) {
                catFlags = EmiCardCats.flags(category);
                if (plan.individual && EmiCardCats.markIndividual(category)) {
                    stats.individual++;
                    catFlags |= EmiCardCats.INDIVIDUAL;
                }
            }
            return allowed;
        }

        private boolean isCapped() {
            int perCategory = options.maxCardsPerCategory();
            boolean capped = perCategory > 0 && category != null && ++plan.count > perCategory;
            int maxCards = options.maxCards();
            return capped || (maxCards > 0 && cardsQueued >= maxCards);
        }

        private Map<CellSize, List<PendingCard>> selectQueue() {
            if (batchCategory == null || (catFlags & EmiCardCats.INDIVIDUAL) != 0) {
                return null;
            }
            if ((catFlags & EmiCardCats.ASYNC) != 0) {
                stats.deferred++;
                return settler.deferredAsync();
            }
            if ((catFlags & (EmiCardCats.SYNC | EmiCardCats.ANIMATED)) != 0 && !plan.individual) {
                stats.batched++;
                return settler.pendingBatch();
            }
            return null;
        }

        private CardShot captureDirect() throws Exception {
            settler.ensureFramebuffer(pw, ph);
            boolean expectScene = (catFlags & EmiCardCats.INDIVIDUAL) != 0 || expectsScene(sinkCategory);
            EmiRecipeGui.CardCapture card = EmiRecipeGui.capture(
                    canvas,
                    settler.renderer(),
                    recipe,
                    emiWidgets,
                    zoneWidgets,
                    prepared.concatFrom(),
                    stats,
                    viewH,
                    expectScene);
            RecipeCardImage image = card.image();
            if (grid == null) {
                if (expectScene && (card.scene() == null || !card.scene().hasScene())) {
                    card = EmiRecipeGui.capture(
                            canvas,
                            settler.renderer(),
                            recipe,
                            emiWidgets,
                            zoneWidgets,
                            prepared.concatFrom(),
                            stats,
                            viewH,
                            true);
                    image = card.image();
                    stats.reshoots++;
                }
                queueScene(recipeId, sinkCategory, card.scene(), zoneWidgets);
                if (expectScene && (card.scene() == null || !card.scene().hasScene())) {
                    warnCap.warn("individual card {} finished without a scene", recipeId);
                }
            }
            collectPaintEvidence(recipeId, card.scene());
            sinkAccept(recipeId, sinkCategory, deferred(image, dumpWidgets, recipeId));
            cardsQueued++;
            CardShot shot = new CardShot(EmiRecipeGui.MARGIN, image.width(), grid != null ? pageH : image.height());
            return shot;
        }
    }

    private void queueScene(
            String id,
            String category,
            SceneCapture.Result scene,
            List<team.terrafirmagreg.exporter.data.recipe.capture.CardWidget> dumpWidgets) {
        if (scene == null) {
            return;
        }
        sceneJobs.submit(id, category, () -> filterScene(category, scene, dumpWidgets));
    }

    private SceneJobs.SceneOutcome filterScene(
            String category,
            SceneCapture.Result scene,
            List<team.terrafirmagreg.exporter.data.recipe.capture.CardWidget> dumpWidgets) {
        List<SceneCapture.DrawnText> texts =
                scene.texts().isEmpty() ? List.of() : CardSceneFilter.dedupeTexts(scene.texts());
        List<SceneCapture.DrawnItem> items = CardSceneFilter.outsideSlots(scene.items(), dumpWidgets);
        List<CardWidget> tips = scene.tips();
        if (!scene.isEmpty()) {
            List<SceneCapture.DrawnEntity> entities =
                    CardSceneFilter.entitiesOutsideSlots(scene.entities(), dumpWidgets);
            if (!options.glbAllowed(category)) {
                Map<String, Object> extra = SceneExtras.extra(SceneCapture.Result.builder()
                        .blocks(Map.of())
                        .items(List.of())
                        .entities(entities)
                        .texts(List.of())
                        .tips(List.of())
                        .bounds(scene.bounds())
                        .build());
                return new SceneJobs.SceneOutcome(texts, items, tips, extra.isEmpty() ? null : extra, null);
            }
            if (!scene.blocks().isEmpty() || !items.isEmpty() || !entities.isEmpty()) {
                SceneCapture.Result glbScene = SceneCapture.Result.builder()
                        .blocks(scene.blocks())
                        .items(items)
                        .entities(entities)
                        .texts(scene.texts())
                        .tips(scene.tips())
                        .bounds(scene.bounds())
                        .level(scene.level())
                        .build();
                Map<String, Object> extra = SceneExtras.extra(glbScene);
                return new SceneJobs.SceneOutcome(texts, items, tips, extra.isEmpty() ? null : extra, glbScene);
            }
        }
        return new SceneJobs.SceneOutcome(texts, items, tips, null, null);
    }

    private void applySceneJob(SceneJobs.SceneJob job, SceneJobs.SceneOutcome outcome) {
        if (!outcome.texts().isEmpty()) {
            cardTexts.put(job.id(), outcome.texts());
        }
        if (!outcome.tips().isEmpty()) {
            cardTips.put(job.id(), outcome.tips());
        }
        if (!outcome.items().isEmpty()) {
            cardItems.put(job.id(), outcome.items());
        }
        if (outcome.extra() != null) {
            sceneExtras.put(job.id(), outcome.extra());
        }
        if (outcome.glbScene() != null) {
            scenes.put(job.id(), outcome.glbScene());
            sceneCategories.put(job.id(), job.category());
        }
    }

    private CatPlan catPlan(String category) {
        CatPlan plan = catPlans.get(category);
        if (plan == null) {
            plan = new CatPlan(options.categoryAllowed(category), options.individualCategory(category));
            catPlans.put(category, plan);
        }
        return plan;
    }

    private boolean expectsScene(String category) {
        return category != null
                && ((EmiCardCats.flags(category) & EmiCardCats.INDIVIDUAL) != 0 || catPlan(category).individual);
    }

    private void sinkAccept(String id, String category, RecipeCardImage image) throws Exception {
        sink.accept(id, category, image);
    }

    private void accept(PendingCard card, CellGrid frame, int index, int cols, CellSize size) {
        collectPaintEvidence(card.id(), frame.scenes()[index]);
        if (card.grid() == null) {
            queueScene(card.id(), card.category(), frame.scenes()[index], card.zoneWidgets());
        }
        int x = (index % cols) * size.w();
        int y = (index / cols) * size.h();
        List<team.terrafirmagreg.exporter.data.recipe.capture.CardWidget> widgets = card.dumpWidgets();
        SceneJobs.SceneJob sceneJob = sceneJobs.pending(card.id());
        int scale = EmiRecipeGui.guiScale();
        try {
            int[] pixels = ArgbImage.crop(frame.argb(), frame.stride(), x, y, size.w(), size.h());
            RecipeCardImage image = new RecipeCardImage(pixels, size.w(), size.h(), raw -> {
                CardScrub.stripOverflow(widgets, raw.argb(), raw.width(), raw.height(), scale);
                EntityBakedCheck.verify(SceneJobs.extraOf(sceneJob), raw.argb(), raw.width(), raw.height(), scale);
                return raw;
            });
            sinkAccept(card.id(), card.category(), image);
            cardsQueued++;
        } catch (Throwable failed) {
            warnCap.warn("card grid cell {} submit failed: {}", card.id(), failed.toString());
            reshoot(card);
        }
    }

    private void reshoot(PendingCard card) {
        stats.reshoots++;
        try {
            settler.ensureFramebuffer(card.pixelW(), card.pixelH());
            EmiRecipeGui.CardCapture captured = EmiRecipeGui.capture(
                    canvas,
                    settler.renderer(),
                    card.recipe(),
                    card.widgets(),
                    card.zoneWidgets(),
                    card.concatFrom(),
                    stats,
                    card.grid() != null ? card.grid().templateDisplayHeight() : null,
                    expectsScene(card.category()));
            collectPaintEvidence(card.id(), captured.scene());
            if (card.grid() == null) {
                queueScene(card.id(), card.category(), captured.scene(), card.zoneWidgets());
            }
            sinkAccept(card.id(), card.category(), deferred(captured.image(), card.dumpWidgets(), card.id()));
            cardsQueued++;
        } catch (Throwable failed) {
            imageFailures++;
            failedCards.add(card.id());
            warnCap.warn("card reshoot {} failed: {}", card.id(), failed.toString());
        }
    }

    private RecipeCardImage deferred(
            RecipeCardImage image,
            List<team.terrafirmagreg.exporter.data.recipe.capture.CardWidget> dumpWidgets,
            String recipeId) {
        SceneJobs.SceneJob sceneJob = sceneJobs.pending(recipeId);
        int scale = EmiRecipeGui.guiScale();
        return image.withPrep(raw -> {
            CardScrub.stripOverflow(dumpWidgets, raw.argb(), raw.width(), raw.height(), scale);
            EntityBakedCheck.verify(SceneJobs.extraOf(sceneJob), raw.argb(), raw.width(), raw.height(), scale);
            return raw;
        });
    }

    @Override
    public void close() {
        try {
            for (Map.Entry<CellSize, List<PendingCard>> entry :
                    new ArrayList<>(settler.deferredAsync().entrySet())) {
                settler.flush(entry.getKey(), entry.getValue(), true);
            }
            for (Map.Entry<CellSize, List<PendingCard>> entry :
                    new ArrayList<>(settler.pendingBatch().entrySet())) {
                settler.flush(entry.getKey(), entry.getValue(), false);
            }
        } catch (Throwable t) {
            warnCap.warn("card batch flush failed: {}", t.toString());
        }
        try {
            sceneJobs.drain(this::applySceneJob);
        } catch (Throwable t) {
            warnCap.warn("card scene drain failed: {}", t.toString());
        }
        try {
            new SceneGlbWrite(layout, scope, scenes, sceneCategories, multiblocks, sceneExtras).write();
        } catch (Throwable t) {
            warnCap.warn("scene glb export failed: {}", t.toString());
        }
        try {
            new CategoryIconCapture(settler.renderer(), layout, scope, categoryIcons, warnCap).run();
        } catch (Throwable t) {
            warnCap.warn("category icon capture failed: {}", t.toString());
        } finally {
            settler.deferredAsync().clear();
            settler.pendingBatch().clear();
            EmiConfig.maximumRecipeScreenHeight = savedMaxRecipeScreenHeight;
            EmiViewportHeight.floor(0);
        }
        warnCap.done();
        settler.closeRenderer();
    }

    private static OffScreenRenderer windowSizedRenderer(Window window) {
        return new OffScreenRenderer(window.getWidth(), window.getHeight());
    }
}
