package team.terrafirmagreg.exporter.modern.recipe;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import lombok.experimental.UtilityClass;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import team.terrafirmagreg.exporter.assets.texture.TextureCopy;
import team.terrafirmagreg.exporter.contract.text.ConcatRecovery;
import team.terrafirmagreg.exporter.data.recipe.RecipeSnapshot;
import team.terrafirmagreg.exporter.data.recipe.capture.CardShot;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.data.recipe.capture.RecipeCardSink;
import team.terrafirmagreg.exporter.data.recipe.capture.RecipeLayoutPass;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.engine.run.RunScope;
import team.terrafirmagreg.exporter.engine.spec.options.ModIdFilter;
import team.terrafirmagreg.exporter.engine.spec.options.RecipesComponentConfig;
import team.terrafirmagreg.exporter.modern.EmiIndex;
import team.terrafirmagreg.exporter.modern.text.DumpTexts;
import team.terrafirmagreg.exporter.modern.texture.BlitProfiles;
import team.terrafirmagreg.exporter.util.ExportLog;

@UtilityClass
class EmiCardPipe {
    private static final int MAX_FAILURE_DIAGNOSTICS = 20;
    private static final int PREPARE_WINDOW = 1024;
    private static final long AWAIT_SLICE_MS = 50;
    private static final long STATS_LOG_MS = 15_000;

    private record Enumerated(List<EmiRecipe> recipes, Set<String> visible) {}

    private record Prep(ModIdFilter filter, Set<String> visible, RecipesComponentConfig options) {}

    private record ImageOwner(String recipeId, String category) {}

    private interface RenderThreadWork<T> {
        T run() throws Exception;
    }

    private record Consumed(
            List<RecipeLayoutPass.Capture> captures,
            Map<String, Integer> unknownTypes,
            List<String> diagnostics,
            int skippedVisible,
            int skippedFilter,
            int synthesized,
            int failed,
            int duplicates,
            int sharedIds,
            long prepWaitNs,
            EmiCardShots shots) {}

    static RecipeSnapshot run(
            Minecraft client,
            RunScope scope,
            ModIdFilter filter,
            RecipeCardSink sink,
            RecipesComponentConfig options,
            DumpLayout layout)
            throws IOException {
        return run(client, scope, filter, sink, options, layout, null);
    }

    static RecipeSnapshot run(
            Minecraft client,
            RunScope scope,
            ModIdFilter filter,
            RecipeCardSink sink,
            RecipesComponentConfig options,
            DumpLayout layout,
            RecipeLayoutPass.EntrySink entries)
            throws IOException {
        ConcatRecovery.configure(options.concat());
        try (ConcatRecovery.Session _ = ConcatRecovery.activate()) {
            return runActive(client, scope, filter, sink, options, layout, entries);
        }
    }

    private static RecipeSnapshot runActive(
            Minecraft client,
            RunScope scope,
            ModIdFilter filter,
            RecipeCardSink sink,
            RecipesComponentConfig options,
            DumpLayout layout,
            RecipeLayoutPass.EntrySink entries)
            throws IOException {
        EmiCardCats.reset();
        Enumerated enumerated = onRenderThread(client, scope, EmiCardPipe::enumerateAll);
        List<EmiRecipe> list = enumerated.recipes();
        if (list.isEmpty()) {
            ExportLog.warn("recipe manager returned no recipes");
            return RecipeSnapshot.empty();
        }
        EmiCardShots shots = sink == null
                ? null
                : onRenderThread(client, scope, () -> EmiCardShots.open(sink, options, layout, scope));
        emitScrollGuiTextures(client, scope, layout);
        boolean handedOff = false;
        try {
            Prep prep = new Prep(filter, enumerated.visible(), options);
            PrepChannel channel = prepareChannel(list, scope, prep, options.parallel());
            handedOff = true;
            Consumed consumed = onRenderThread(
                    client, scope, () -> consume(list, channel.prepared(), channel.window(), shots, scope, prep));
            Map<String, String> imageSrcs = sink == null ? Map.of() : sink.imageSrcs();
            ScrollOverlayPatch.patchScrollOverlays(consumed.captures(), imageSrcs);
            patchCaptures(consumed, sink, imageSrcs);
            summary(consumed);
            RecipeLayoutPass.Result pass = RecipeLayoutPass.run(consumed.captures(), imageSrcs, entries);
            List<String> diagnostics = new ArrayList<>(consumed.diagnostics());
            diagnostics.addAll(pass.diagnostics());
            for (Map.Entry<String, Integer> e : consumed.unknownTypes().entrySet()) {
                diagnostics.add("Unknown recipe type " + e.getKey() + ": properties empty (" + e.getValue() + ")");
            }
            EmiCardShots shotSet = consumed.shots();
            Map<String, String> categoryIcons = shotSet == null ? Map.of() : shotSet.categoryIcons();
            return new RecipeSnapshot(
                    pass.recipes(),
                    pass.layouts(),
                    entries == null ? RecipeSnapshot.demandOf(pass.recipes()) : null,
                    diagnostics,
                    categoryIcons);
        } finally {
            if (!handedOff && shots != null) {
                onRenderThread(client, scope, () -> {
                    shots.close();
                    return null;
                });
            }
        }
    }

    private static final class ConsumeState {
        private final List<EmiRecipe> list;
        private final CompletableFuture<EmiPreparedCard>[] prepared;
        private final Semaphore window;
        private final RunScope scope;
        private final Prep prep;
        private final EmiCardShots shots;
        final List<RecipeLayoutPass.Capture> captures;
        final Map<String, Integer> unknownTypes = new LinkedHashMap<>();
        final List<String> diagnostics = new ArrayList<>();
        final Map<String, Integer> seenIds = new HashMap<>();
        final Map<String, String> firstCategory = new HashMap<>();
        final Map<String, ImageOwner> imageOwner = new HashMap<>();
        int skippedVisible;
        int skippedFilter;
        int synthesized;
        int failed;
        int duplicates;
        int sharedIds;
        long prepWaitNs;
        long lastStatsLog = System.currentTimeMillis();

        ConsumeState(
                List<EmiRecipe> list,
                CompletableFuture<EmiPreparedCard>[] prepared,
                Semaphore window,
                RunScope scope,
                Prep prep,
                EmiCardShots shots) {
            this.list = list;
            this.prepared = prepared;
            this.window = window;
            this.scope = scope;
            this.prep = prep;
            this.shots = shots;
            captures = new ArrayList<>(list.size());
        }

        void consumeOne(int i, ExportLog.Progress progress) throws IOException {
            long prepWaitStart = System.nanoTime();
            EmiPreparedCard card = next(i, list, prepared, window, scope, prep);
            prepWaitNs += System.nanoTime() - prepWaitStart;
            String id = card.id();
            String category = card.category();
            try {
                if (card.skip() == EmiPreparedCard.Skip.FILTER) {
                    skippedFilter++;
                    return;
                }
                if (card.skip() == EmiPreparedCard.Skip.VISIBLE) {
                    skippedVisible++;
                    return;
                }
                if (card.skip() == EmiPreparedCard.Skip.FAILED) {
                    throw card.failure() != null ? card.failure() : new IllegalStateException("prepare failed");
                }
                if (card.synthesized()) {
                    synthesized++;
                }
                id = dedupeId(id, category);
                String imageId = resolveImageId(id, category);
                captures.add(captureOne(card, id, imageId));
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable t) {
                failed++;
                String where = "recipe #" + i + " " + (id == null ? "?" : id) + " (category " + category + ")";
                ExportLog.debug("{} capture failed: {}", where, t.toString());
                if (failed <= MAX_FAILURE_DIAGNOSTICS) {
                    diagnostics.add("EMI " + where + " capture failed: " + t);
                }
            } finally {
                progress.step();
                logStatsThrottled(i);
            }
        }

        private String dedupeId(String id, String category) {
            String rawId = id;
            int seen = seenIds.merge(category + '|' + rawId, 1, Integer::sum) - 1;
            if (seen > 0) {
                String unique = rawId + "/dup_" + seen;
                diagnostics.add("Duplicate EMI recipe id " + rawId + " (category " + category + ") -> " + unique);
                duplicates++;
                id = unique;
            }
            String previous = firstCategory.putIfAbsent(rawId, category);
            if (previous != null && !previous.equals(category)) {
                sharedIds++;
            }
            return id;
        }

        private String resolveImageId(String id, String category) {
            ImageOwner ownerKey = new ImageOwner(id, category);
            ImageOwner owner = imageOwner.putIfAbsent(id, ownerKey);
            if (owner == null || owner.equals(ownerKey)) {
                return id;
            }
            String slug = RecipeProperties.categorySlug(category);
            String candidate = id + "__" + slug;
            int n = 2;
            while (true) {
                ImageOwner claimed = imageOwner.putIfAbsent(candidate, ownerKey);
                if (claimed == null || claimed.equals(ownerKey)) {
                    return candidate;
                }
                candidate = id + "__" + slug + "_" + n++;
            }
        }

        private RecipeLayoutPass.Capture captureOne(EmiPreparedCard card, String id, String imageId) {
            EmiRecipe recipe = card.recipe();
            List<CardWidget> widgets =
                    card.widgets() == null ? List.of() : card.widgets().dumpWidgets();
            if (widgets.isEmpty()) {
                widgets = EmiCardFallbackWidgets.build(recipe);
            }
            EmiScrollViewport scroll = EmiScrollViewport.detect(
                    recipe, card.widgets() == null ? List.of() : card.widgets().emiWidgets(), widgets);
            boolean composed = scroll != null && scroll.decomposed();
            MemberGrid grid = composed ? null : MemberGrid.detect(widgets, card.displayH());
            if (grid != null) {
                widgets = grid.compacted(widgets);
            }
            CardShot shot = shootOrOverlay(shots, imageId, card, composed, scroll, widgets, grid);
            boolean hasImage = shot != null;
            Map<String, Object> properties = captureProperties(recipe, grid, scroll);
            if (properties.isEmpty()) {
                unknownTypes.merge(recipe.getClass().getName(), 1, Integer::sum);
            }
            return new RecipeLayoutPass.Capture(
                    id,
                    imageId,
                    card.category(),
                    card.displayW(),
                    grid != null ? grid.pageDisplayHeight() : card.displayH(),
                    hasImage || composed ? EmiRecipeGui.guiScale() : null,
                    hasImage ? shot.margin() : composed ? EmiRecipeGui.MARGIN : null,
                    widgets,
                    properties,
                    hasImage,
                    hasImage ? shot.imageW() : composed ? EmiRecipeGui.pixelW(card.displayW()) : null,
                    hasImage ? shot.imageH() : composed ? EmiRecipeGui.pixelH(card.displayH()) : null);
        }

        private void logStatsThrottled(int i) {
            long now = System.currentTimeMillis();
            if (shots == null || now - lastStatsLog < STATS_LOG_MS) {
                return;
            }
            lastStatsLog = now;
            String summary = shots.stats().summary();
            long prepMs = prepWaitNs / 1_000_000;
            String prep = prepMs != 0 ? " prep=" + ExportLog.humanMs(prepMs) : "";
            Runtime rt = Runtime.getRuntime();
            long heapMb = (rt.totalMemory() - rt.freeMemory()) / 1_000_000;
            ExportLog.info(
                    "cards {}/{} queued={}{}{}{} heap={}m slots={} texts={}",
                    i + 1,
                    list.size(),
                    shots.cardsQueued(),
                    prep,
                    summary.isEmpty() ? "" : " ",
                    summary,
                    heapMb,
                    scope.tasks().imageSlotsAvailable(),
                    DumpTexts.sourceCount());
        }

        void recordMetrics() {
            scope.metrics().record("data.recipes.duplicates", duplicates);
            scope.metrics().record("data.recipes.sharedIds", sharedIds);
            scope.metrics().record("data.recipes.prepWaitMs", prepWaitNs / 1_000_000);
            if (shots == null) {
                return;
            }
            shots.close();
            CardStats stats = shots.stats();
            scope.metrics().record("data.recipes.renderMs", stats.renderMs);
            scope.metrics().record("data.recipes.readbackMs", stats.readbackMs);
            scope.metrics().record("data.recipes.batched", stats.batched);
            scope.metrics().record("data.recipes.renders", stats.renders);
            scope.metrics().record("data.recipes.animated", stats.animated);
            scope.metrics().record("data.recipes.reshoots", stats.reshoots);
            scope.metrics().record("data.recipes.verifyMismatch", stats.verifyMismatch);
            int profiled = BlitProfiles.categories().size();
            if (profiled > 0) {
                ExportLog.info(
                        "card blit profiles: {} categories, {} animated, {} over cap, {} verify mismatches",
                        profiled,
                        BlitProfiles.animatedCategories(),
                        BlitProfiles.cappedCategories(),
                        stats.verifyMismatch);
                scope.metrics().record("data.recipes.blitProfiles", profiled);
                scope.metrics().record("data.recipes.blitAnimatedCats", BlitProfiles.animatedCategories());
            }
        }

        Consumed consumed() {
            return new Consumed(
                    captures,
                    unknownTypes,
                    diagnostics,
                    skippedVisible,
                    skippedFilter,
                    synthesized,
                    failed,
                    duplicates,
                    sharedIds,
                    prepWaitNs,
                    shots);
        }
    }

    private static Consumed consume(
            List<EmiRecipe> list,
            CompletableFuture<EmiPreparedCard>[] prepared,
            Semaphore window,
            EmiCardShots shots,
            RunScope scope,
            Prep prep)
            throws IOException {
        ConsumeState state = new ConsumeState(list, prepared, window, scope, prep, shots);
        ExportLog.Progress progress = ExportLog.progress("data.recipes", list.size());
        try {
            for (int i = 0; i < list.size(); i++) {
                state.consumeOne(i, progress);
            }
        } finally {
            progress.done();
            state.recordMetrics();
        }
        return state.consumed();
    }

    private static CardShot shootOrOverlay(
            EmiCardShots shots,
            String imageId,
            EmiPreparedCard card,
            boolean composed,
            EmiScrollViewport scroll,
            List<CardWidget> widgets,
            MemberGrid grid) {
        if (shots == null) {
            return null;
        }
        if (composed) {
            shots.overlay(imageId, card.category(), scroll.overlay());
            return null;
        }
        return shots.shoot(
                imageId,
                card,
                card.widgets() == null ? List.of() : card.widgets().emiWidgets(),
                widgets,
                grid);
    }

    private static Map<String, Object> captureProperties(EmiRecipe recipe, MemberGrid grid, EmiScrollViewport scroll) {
        Map<String, Object> properties = RecipeProperties.recipeProperties(recipe);
        if (grid != null) {
            properties.put("grid", grid.properties());
            properties.put("members", grid.memberRefs());
        } else if (scroll != null) {
            properties.put("scroll", scroll.properties());
        }
        return properties;
    }

    private static EmiPreparedCard next(
            int i,
            List<EmiRecipe> list,
            CompletableFuture<EmiPreparedCard>[] prepared,
            Semaphore window,
            RunScope scope,
            Prep prep)
            throws IOException {
        if (prepared == null) {
            return EmiPreparedCard.prepare(list.get(i), i, prep.filter(), prep.visible(), prep.options());
        }
        EmiPreparedCard card = await(prepared, i, scope);
        window.release();
        return card;
    }

    private static EmiPreparedCard await(CompletableFuture<EmiPreparedCard>[] prepared, int i, RunScope scope)
            throws IOException {
        try {
            while (true) {
                try {
                    return prepared[i].get(AWAIT_SLICE_MS, TimeUnit.MILLISECONDS);
                } catch (TimeoutException ignored) {
                    scope.cancellation().throwIfCancelled();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted waiting for prepared recipe #" + i, e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            return EmiPreparedCard.failed(i, null, "", null, cause);
        } finally {
            prepared[i] = null;
        }
    }

    private static void summary(Consumed consumed) {
        int failed = consumed.failed();
        if (failed > MAX_FAILURE_DIAGNOSTICS) {
            consumed.diagnostics()
                    .add("EMI recipe capture failed for " + failed + " recipes (first " + MAX_FAILURE_DIAGNOSTICS
                            + " listed)");
        }
        EmiCardShots shots = consumed.shots();
        CardStats stats = shots == null ? null : shots.stats();
        StringBuilder sb = new StringBuilder();
        sb.append(consumed.captures().size()).append(" recipes");
        count(sb, "synthesized", consumed.synthesized());
        count(sb, "duplicates", consumed.duplicates());
        count(sb, "sharedIds", consumed.sharedIds());
        count(sb, "skippedVisible", consumed.skippedVisible());
        count(sb, "skippedFilter", consumed.skippedFilter());
        count(sb, "failed", failed);
        if (shots != null) {
            count(sb, "skippedTooLarge", shots.skippedTooLarge());
            count(sb, "cardsQueued", shots.cardsQueued());
            count(sb, "imageFailures", shots.imageFailures());
        }
        if (stats != null) {
            String cardStats = stats.summary();
            if (!cardStats.isEmpty()) {
                sb.append(' ').append(cardStats);
            }
        }
        ExportLog.info("{}", sb);
        String cats = EmiCardCats.summary();
        if (!cats.isEmpty()) {
            ExportLog.info("card categories: {}", cats);
        }
    }

    private static void count(StringBuilder sb, String key, long value) {
        if (value != 0) {
            sb.append(' ').append(key).append('=').append(value);
        }
    }

    private record PrepChannel(CompletableFuture<EmiPreparedCard>[] prepared, Semaphore window) {}

    private static PrepChannel prepareChannel(List<EmiRecipe> list, RunScope scope, Prep prep, boolean parallel) {
        if (!parallel) {
            return new PrepChannel(null, null);
        }
        int n = list.size();
        @SuppressWarnings("unchecked")
        CompletableFuture<EmiPreparedCard>[] target =
                (CompletableFuture<EmiPreparedCard>[]) new CompletableFuture<?>[n];
        for (int i = 0; i < n; i++) {
            target[i] = new CompletableFuture<>();
        }
        Semaphore gate = new Semaphore(PREPARE_WINDOW);
        AtomicInteger claim = new AtomicInteger();
        int producers = producerCount();
        for (int p = 0; p < producers; p++) {
            scope.tasks().submit(() -> {
                while (true) {
                    scope.cancellation().throwIfCancelled();
                    try {
                        gate.acquire();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    int i = claim.getAndIncrement();
                    if (i >= n) {
                        gate.release();
                        return;
                    }
                    try {
                        target[i].complete(
                                EmiPreparedCard.prepare(list.get(i), i, prep.filter(), prep.visible(), prep.options()));
                    } catch (Throwable t) {
                        target[i].complete(EmiPreparedCard.failed(i, list.get(i), "", null, t));
                    }
                }
            });
        }
        return new PrepChannel(target, gate);
    }

    private static void patchCaptures(Consumed consumed, RecipeCardSink sink, Map<String, String> imageSrcs) {
        EmiCardShots shots = consumed.shots();
        Set<String> failedCards = new HashSet<>();
        if (sink != null) {
            failedCards.addAll(sink.failedCards());
        }
        if (shots != null) {
            failedCards.addAll(shots.failedCards());
        }
        if (!failedCards.isEmpty()) {
            EmiCardPatcher.failedImages(consumed.captures(), failedCards);
        }
        EmiSlotPaint.confirm(consumed.captures(), shots == null ? Map.of() : shots.paintEvidence());
        if (shots == null) {
            return;
        }
        if (!shots.multiblocks().isEmpty()) {
            EmiCardPatcher.multiblocks(consumed.captures(), shots.multiblocks());
        }
        if (!shots.sceneExtras().isEmpty()) {
            EmiCardPatcher.scenes(
                    consumed.captures(), EmiCardPatcher.stripSharedFrameBaked(shots.sceneExtras(), imageSrcs));
        }
        if (!shots.cardTexts().isEmpty()) {
            EmiCardPatcher.texts(consumed.captures(), shots.cardTexts(), shots.cardInfoTexts());
        }
        if (!shots.cardItems().isEmpty()) {
            EmiCardPatcher.items(consumed.captures(), shots.cardItems());
        }
        if (!shots.cardTips().isEmpty()) {
            EmiCardPatcher.tips(consumed.captures(), shots.cardTips());
        }
    }

    private static Enumerated enumerateAll() {
        List<EmiRecipe> all = new ArrayList<>(enumerateRecipes());
        all.addAll(EmiBlockTagRecipes.synthesized());
        return new Enumerated(all, EmiIndex.ids());
    }

    private static List<EmiRecipe> enumerateRecipes() {
        EmiRecipeManager manager = EmiApi.getRecipeManager();
        if (manager == null) {
            return List.of();
        }
        List<EmiRecipe> recipes = manager.getRecipes();
        return recipes != null ? recipes : List.of();
    }

    private static void emitScrollGuiTextures(Minecraft client, RunScope scope, DumpLayout layout) {
        if (!AliScrollCompat.loaded() || client == null || layout == null) {
            return;
        }
        ResourceManager manager = client.getResourceManager();
        TextureCopy.ResourceReader assets = location -> {
            ResourceLocation loc = ResourceLocation.tryParse(location);
            if (loc == null) {
                return null;
            }
            return manager.getResource(loc)
                    .map(resource -> {
                        try (InputStream in = resource.open()) {
                            return in.readAllBytes();
                        } catch (IOException e) {
                            return null;
                        }
                    })
                    .orElse(null);
        };
        for (String texture : List.of(
                "ali:textures/gui/gui.png", "emi:textures/gui/widgets.png", "emi:textures/gui/background.png")) {
            TextureCopy.CopyPlan plan = TextureCopy.planTextureCopy(assets, layout, texture);
            if (plan != null) {
                scope.tasks().submit(() -> TextureCopy.writePlannedTexture(plan, layout));
            }
        }
    }

    private static int producerCount() {
        return Math.clamp(Runtime.getRuntime().availableProcessors(), 2, 16);
    }

    private static <T> T onRenderThread(Minecraft client, RunScope scope, RenderThreadWork<T> work) throws IOException {
        if (client.isSameThread()) {
            try {
                return work.run();
            } catch (IOException | RuntimeException | Error e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("EMI dump failed on render thread", e);
            }
        }
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        client.execute(() -> {
            try {
                out.set(work.run());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                done.countDown();
            }
        });
        try {
            while (!done.await(AWAIT_SLICE_MS, TimeUnit.MILLISECONDS)) {
                scope.cancellation().throwIfCancelled();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted waiting for EMI work on render thread", e);
        }
        Throwable error = failure.get();
        if (error != null) {
            if (error instanceof IOException io) {
                throw io;
            }
            if (error instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (error instanceof Error err) {
                throw err;
            }
            throw new IOException("EMI dump failed on render thread", error);
        }
        return out.get();
    }
}
