package team.terrafirmagreg.exporter.modern.recipe;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.widget.Widget;
import dev.emi.emi.runtime.EmiDrawContext;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.experimental.UtilityClass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import team.terrafirmagreg.exporter.contract.text.ConcatRecovery;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.data.recipe.capture.RecipeCardImage;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;
import team.terrafirmagreg.exporter.modern.model.SceneMerge;
import team.terrafirmagreg.exporter.modern.texture.BlitPassControl;
import team.terrafirmagreg.exporter.modern.texture.OffScreenRenderer;
import team.terrafirmagreg.exporter.util.ExportLog;

@UtilityClass
class EmiRecipeGui {
    static final int MARGIN = 4;
    private static final int CARD_SCALE_MAX = 2;
    static final double NON_BACKGROUND_GROWTH = 0.03;
    private static final int RETRY_LIMIT = 60;
    static final long RETRY_SLEEP_MS = 100;
    static final long STABLE_WINDOW_MS = 1500;
    static final int STABLE_FRAMES = 3;
    static final long EXTERNAL_WINDOW_MS = 3000;

    record CardCell(
            EmiRecipe recipe,
            List<Widget> widgets,
            List<CardWidget> zoneWidgets,
            Integer viewH,
            int displayW,
            int displayH,
            long concatFrom) {}

    record CardCapture(RecipeCardImage image, SceneCapture.Result scene) {}

    record Canvas(GuiGraphics graphics, EmiDrawContext context, MultiBufferSource.BufferSource buffers) {

        static Canvas create() {
            Minecraft client = Minecraft.getInstance();
            GuiGraphics graphics =
                    new GuiGraphics(client, client.renderBuffers().bufferSource());
            return new Canvas(
                    graphics,
                    EmiDrawContext.wrap(graphics),
                    client.renderBuffers().bufferSource());
        }
    }

    static CardCapture capture(
            Canvas canvas,
            OffScreenRenderer renderer,
            EmiRecipe recipe,
            List<Widget> fallbackWidgets,
            List<CardWidget> zoneWidgets,
            long concatFrom,
            CardStats stats,
            Integer viewH,
            boolean expectScene)
            throws Exception {
        try (ConcatRecovery.Context _ = ConcatRecovery.openAt(concatFrom)) {
            return captureScoped(canvas, renderer, recipe, fallbackWidgets, zoneWidgets, stats, viewH, expectScene);
        }
    }

    private static CardCapture captureScoped(
            Canvas canvas,
            OffScreenRenderer renderer,
            EmiRecipe recipe,
            List<Widget> fallbackWidgets,
            List<CardWidget> zoneWidgets,
            CardStats stats,
            Integer viewH,
            boolean expectScene)
            throws Exception {
        AtomicReference<SceneCapture.Result> scene = new AtomicReference<>();
        int displayW = Math.max(1, recipe.getDisplayWidth());
        int displayH = Math.max(1, viewH != null ? viewH : recipe.getDisplayHeight());
        int pixelW = pixelW(displayW);
        int pixelH = pixelH(displayH);
        if (RecipeCardImage.exceedsWebpEdge(pixelW, pixelH)) {
            throw new IllegalArgumentException("recipe card " + pixelW + "x" + pixelH + " exceeds cap");
        }
        List<Widget> widgets = fallbackWidgets;
        if (widgets == null || widgets.isEmpty()) {
            synchronized (WidgetTreeLock.LOCK) {
                widgets = EmiCardRender.addWidgetsOnce(recipe);
                if (EmiCardRender.containsExternalWidget(widgets)) {
                    return captureWidgets(
                            canvas, renderer, recipe, widgets, zoneWidgets, stats, scene, true, viewH, expectScene);
                }
            }
            return captureWidgets(
                    canvas, renderer, recipe, widgets, zoneWidgets, stats, scene, false, viewH, expectScene);
        }
        if (!EmiCardRender.containsExternalWidget(widgets)) {
            return captureWidgets(
                    canvas, renderer, recipe, widgets, zoneWidgets, stats, scene, false, viewH, expectScene);
        }
        synchronized (WidgetTreeLock.LOCK) {
            List<Widget> rebuilt = EmiCardRender.addWidgetsOnce(recipe);
            return captureWidgets(
                    canvas, renderer, recipe, rebuilt, zoneWidgets, stats, scene, true, viewH, expectScene);
        }
    }

    private static CardCapture captureWidgets(
            Canvas canvas,
            OffScreenRenderer renderer,
            EmiRecipe recipe,
            List<Widget> widgets,
            List<CardWidget> zoneWidgets,
            CardStats stats,
            AtomicReference<SceneCapture.Result> scene,
            boolean externalWidget,
            Integer viewH,
            boolean expectScene)
            throws Exception {
        int displayW = Math.max(1, recipe.getDisplayWidth());
        int displayH = Math.max(1, viewH != null ? viewH : recipe.getDisplayHeight());
        int guiW = displayW + MARGIN * 2;
        int guiH = displayH + MARGIN * 2;
        int pixelW = pixelW(displayW);
        int pixelH = pixelH(displayH);
        String category = recipe.getCategory().getId().toString();
        BlitPassControl control = BlitPassControl.open(category, EmiCardCats.sync(category));
        try {
            return capturePasses(
                    canvas,
                    renderer,
                    recipe,
                    widgets,
                    zoneWidgets,
                    stats,
                    scene,
                    externalWidget,
                    viewH,
                    expectScene,
                    guiW,
                    guiH,
                    pixelW,
                    pixelH,
                    category,
                    control);
        } finally {
            control.finish();
        }
    }

    private static CardCapture capturePasses(
            Canvas canvas,
            OffScreenRenderer renderer,
            EmiRecipe recipe,
            List<Widget> widgets,
            List<CardWidget> zoneWidgets,
            CardStats stats,
            AtomicReference<SceneCapture.Result> scene,
            boolean externalWidget,
            Integer viewH,
            boolean expectScene,
            int guiW,
            int guiH,
            int pixelW,
            int pixelH,
            String category,
            BlitPassControl control)
            throws Exception {
        return new PassRun(
                        canvas,
                        renderer,
                        recipe,
                        widgets,
                        zoneWidgets,
                        stats,
                        scene,
                        externalWidget,
                        viewH,
                        expectScene,
                        guiW,
                        guiH,
                        pixelW,
                        pixelH,
                        category,
                        control)
                .run();
    }

    @RequiredArgsConstructor
    private static final class PassRun {
        private final Canvas canvas;
        private final OffScreenRenderer renderer;
        private final EmiRecipe recipe;
        private final List<Widget> widgets;
        private final List<CardWidget> zoneWidgets;
        private final CardStats stats;
        private final AtomicReference<SceneCapture.Result> scene;
        private final boolean externalWidget;
        private final Integer viewH;
        private final boolean expectScene;
        private final int guiW;
        private final int guiH;
        private final int pixelW;
        private final int pixelH;
        private final String category;
        private final BlitPassControl control;
        private int[] argb;
        private boolean async;

        CardCapture run() throws Exception {
            argb = renderPass(true);
            if (!control.diverged()
                    && !expectScene
                    && !externalWidget
                    && EmiCardCats.sync(category)
                    && !progressPending(scene.get())) {
                return capture();
            }
            boolean animated = EmiCardCats.animated(category);
            boolean sparse = EmiCardPixels.mostlyBackground(argb);
            boolean mayMaterialize = externalWidget || sparse || expectScene;
            if (!mayMaterialize && !animated && !control.classifying()) {
                verifySync();
                return capture();
            }
            async = EmiCardCats.async(category);
            boolean hasScene = scene.get() != null && scene.get().hasScene();
            SceneCapture.Rect sceneRegion = scene.get() != null ? scene.get().bounds() : null;
            int[] sceneRegionPx = sceneRegion == null
                    ? null
                    : new int[] {
                        sceneRegion.x() * guiScale(),
                        sceneRegion.y() * guiScale(),
                        sceneRegion.w() * guiScale(),
                        sceneRegion.h() * guiScale()
                    };
            if (externalWidget) {
                SceneCapture.begin(0, 0, true, EmiCardRender.redundantItemZones(zoneWidgets, 0, 0));
            }
            try {
                pumpQueues();
                int[] next = renderPass(!externalWidget);
                if (acceptsSecondPass(next, animated, sceneRegionPx)) {
                    if (animated) {
                        stats.animated++;
                    } else {
                        verifySync(next);
                    }
                    argb = next;
                } else {
                    stabilize(next, sparse, hasScene, sceneRegionPx);
                }
            } finally {
                if (externalWidget) {
                    scene.set(SceneMerge.merge(scene.get(), SceneCapture.end()));
                }
            }
            if (async && scene.get() != null && scene.get().hasScene() && EmiCardCats.markIndividual(category)) {
                ExportLog.info("EMI card category {} classified individual (materializing scene)", category);
            }
            return capture();
        }

        private int[] renderPass(boolean syncProbe) throws Exception {
            control.begin();
            try {
                return EmiCardRender.renderCard(
                                canvas,
                                renderer,
                                recipe,
                                widgets,
                                zoneWidgets,
                                guiW,
                                guiH,
                                pixelW,
                                pixelH,
                                stats,
                                scene,
                                syncProbe,
                                viewH)
                        .argb();
            } finally {
                control.end();
            }
        }

        private CardCapture capture() {
            return new CardCapture(new RecipeCardImage(argb, pixelW, pixelH), scene.get());
        }

        private void verifySync() throws Exception {
            verifySync(argb);
        }

        private void verifySync(int[] frame) throws Exception {
            EmiCardCats.markSyncProbe(category);
            EmiCardRender.verifyGrid(
                    canvas,
                    renderer,
                    recipe,
                    widgets,
                    zoneWidgets,
                    guiW,
                    guiH,
                    pixelW,
                    pixelH,
                    frame,
                    category,
                    stats,
                    viewH);
        }

        private boolean acceptsSecondPass(int[] next, boolean animated, int[] sceneRegionPx) {
            return !control.classifying()
                    && (animated
                            || (!async
                                    && !EmiCardPixels.mostlyBackground(next)
                                    && Arrays.equals(argb, next)
                                    && sceneRegionPx == null
                                    && (!expectScene
                                            || (scene.get() != null
                                                    && scene.get().hasScene()))));
        }

        private void stabilize(int[] next, boolean sparse, boolean hasScene, int[] sceneRegionPx) throws Exception {
            stats.waits++;
            boolean individual = expectScene || (EmiCardCats.flags(category) & EmiCardCats.INDIVIDUAL) != 0;
            double baseNonBackground = EmiCardPixels.nonBackgroundFraction(argb);
            long deadline = System.currentTimeMillis()
                    + (individual && externalWidget
                            ? EXTERNAL_WINDOW_MS * 2
                            : externalWidget && (sparse || hasScene)
                                    ? EXTERNAL_WINDOW_MS + (hasScene ? EXTERNAL_WINDOW_MS : 0)
                                    : STABLE_WINDOW_MS);
            int stable = 0;
            boolean regionReady = sceneRegionPx == null;
            argb = next;
            for (int i = 0; i < RETRY_LIMIT && stable < STABLE_FRAMES && System.currentTimeMillis() < deadline; i++) {
                Thread.sleep(RETRY_SLEEP_MS);
                pumpQueues();
                int[] cur = renderPass(!externalWidget);
                double curNonBackground = EmiCardPixels.nonBackgroundFraction(cur);
                regionReady = sceneRegionPx == null
                        || EmiCardPixels.regionFill(cur, pixelW, pixelH, sceneRegionPx)
                                >= EmiCardPixels.MIN_NON_BACKGROUND;
                boolean sceneReady =
                        !individual || (scene.get() != null && scene.get().hasScene());
                stable = curNonBackground >= EmiCardPixels.MIN_NON_BACKGROUND
                                && regionReady
                                && sceneReady
                                && !progressPending(scene.get())
                                && Arrays.equals(argb, cur)
                        ? stable + 1
                        : 0;
                if (!async && curNonBackground > baseNonBackground + NON_BACKGROUND_GROWTH) {
                    if (EmiCardCats.markAsync(category)) {
                        ExportLog.info("EMI card category {} classified async (content grew during probe)", category);
                    }
                    async = true;
                }
                argb = cur;
            }
            if (stable >= STABLE_FRAMES) {
                if (!async) {
                    verifySync();
                }
            } else if (!async) {
                classifyUnstable(regionReady, hasScene);
            }
        }

        private void classifyUnstable(boolean regionReady, boolean hasScene) {
            if (!regionReady && hasScene) {
                if (EmiCardCats.markIndividual(category)) {
                    ExportLog.info(
                            "EMI card category {} classified individual (scene region never materialized)", category);
                }
            } else {
                if (EmiCardCats.markAnimated(category)) {
                    ExportLog.info("EMI card category {} classified animated (frames never stable)", category);
                }
                stats.animated++;
            }
        }
    }

    static boolean progressPending(SceneCapture.Result scene) {
        return scene != null && scene.hasProgressText();
    }

    static int guiScale() {
        return CARD_SCALE_MAX;
    }

    static int pixelW(int displayWidth) {
        return scaled(Math.max(1, displayWidth) + MARGIN * 2);
    }

    static int pixelH(int displayHeight) {
        return scaled(Math.max(1, displayHeight) + MARGIN * 2);
    }

    private static int scaled(int gui) {
        long pixels = (long) Math.ceil(Math.max(1, gui) * guiScale());
        if (pixels > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) pixels;
    }

    static void pumpQueues() {
        RenderSystem.replayQueue();
        Minecraft client = Minecraft.getInstance();
        while (client.pollTask()) {}
    }
}
