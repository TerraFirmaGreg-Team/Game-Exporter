package team.terrafirmagreg.exporter.modern.recipe;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.widget.Widget;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import team.terrafirmagreg.exporter.assets.atlas.ArgbImage;
import team.terrafirmagreg.exporter.assets.atlas.CaptureMetrics;
import team.terrafirmagreg.exporter.data.recipe.capture.BlitProfile;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;
import team.terrafirmagreg.exporter.modern.texture.BlitCapture;
import team.terrafirmagreg.exporter.modern.texture.BlitProfiles;
import team.terrafirmagreg.exporter.modern.texture.OffScreenRenderer;
import team.terrafirmagreg.exporter.util.ExportLog;

final class BatchSettler {

    private static final int BATCH_CELLS = 256;
    private static final int ASYNC_BATCH_CELLS = 64;
    static final int GRID_EDGE = 4096;

    private final Map<CellSize, List<PendingCard>> pendingBatch = new LinkedHashMap<>();
    private final Map<CellSize, List<PendingCard>> deferredAsync = new LinkedHashMap<>();
    private final CardStats stats;
    private final EmiRecipeGui.Canvas canvas;
    private final ExportLog.WarnCap warnCap;
    private final CellAcceptor acceptor;
    private final CardReshooter reshooter;
    private OffScreenRenderer renderer;
    private int fbW;
    private int fbH;
    private Map<CellSize, List<PendingCard>> lastQueue;
    private int lastW = -1;
    private int lastH;
    private List<PendingCard> lastBatch;

    record CellSize(int w, int h) {}

    record CellGrid(int[] argb, int stride, boolean[] ok, SceneCapture.Result[] scenes) {}

    private record ChunkCells(List<EmiRecipeGui.CardCell> cells, int guiW, int guiH) {}

    @lombok.Builder
    record PendingCard(
            String id,
            EmiRecipe recipe,
            List<Widget> widgets,
            List<CardWidget> dumpWidgets,
            List<CardWidget> zoneWidgets,
            MemberGrid grid,
            String category,
            int displayW,
            int displayH,
            int pixelW,
            int pixelH,
            long concatFrom) {}

    @FunctionalInterface
    interface CellAcceptor {
        void accept(PendingCard card, CellGrid frame, int index, int cols, CellSize size);
    }

    @FunctionalInterface
    interface CardReshooter {
        void reshoot(PendingCard card);
    }

    BatchSettler(
            OffScreenRenderer renderer,
            EmiRecipeGui.Canvas canvas,
            CardStats stats,
            ExportLog.WarnCap warnCap,
            CellAcceptor acceptor,
            CardReshooter reshooter) {
        this.renderer = renderer;
        this.fbW = renderer.width();
        this.fbH = renderer.height();
        this.canvas = canvas;
        this.stats = stats;
        this.warnCap = warnCap;
        this.acceptor = acceptor;
        this.reshooter = reshooter;
    }

    Map<CellSize, List<PendingCard>> pendingBatch() {
        return pendingBatch;
    }

    Map<CellSize, List<PendingCard>> deferredAsync() {
        return deferredAsync;
    }

    OffScreenRenderer renderer() {
        return renderer;
    }

    void closeRenderer() {
        renderer.close();
    }

    private void accept(PendingCard card, CellGrid frame, int index, int cols, CellSize size) {
        acceptor.accept(card, frame, index, cols, size);
    }

    private void reshoot(PendingCard card) {
        reshooter.reshoot(card);
    }

    void enqueue(Map<CellSize, List<PendingCard>> queue, CellSize size, PendingCard card, boolean settle) {
        List<PendingCard> batch =
                queue == lastQueue && size.w() == lastW && size.h() == lastH ? lastBatch : batchFor(queue, size);
        batch.add(card);
        if (batch.size() >= (settle ? ASYNC_BATCH_CELLS : BATCH_CELLS)) {
            flush(size, batch, settle);
        }
    }

    private List<PendingCard> batchFor(Map<CellSize, List<PendingCard>> queue, CellSize size) {
        List<PendingCard> batch = queue.computeIfAbsent(size, k -> new ArrayList<>());
        lastQueue = queue;
        lastW = size.w();
        lastH = size.h();
        lastBatch = batch;
        return batch;
    }

    void ensureFramebuffer(int pw, int ph) {
        if (pw > renderer.width() || ph > renderer.height()) {
            renderer.close();
            fbW = Math.max(fbW, pw);
            fbH = Math.max(fbH, ph);
            renderer = new OffScreenRenderer(fbW, fbH);
        }
    }

    void flush(CellSize size, List<PendingCard> batch, boolean settle) {
        if (batch.isEmpty()) {
            return;
        }
        int offset = 0;
        while (offset < batch.size()) {
            int cols = Math.clamp(batch.size() - offset, 1, GRID_EDGE / size.w());
            int rows = Math.clamp((batch.size() - offset + cols - 1) / cols, 1, GRID_EDGE / size.h());
            int count = Math.min(cols * rows, batch.size() - offset);
            List<PendingCard> chunk = batch.subList(offset, offset + count);
            ChunkCells cells = chunkCells(chunk);
            if (settle) {
                settleChunk(size, chunk, cells, cols, rows);
            } else {
                flushChunk(size, chunk, cells, cols, rows);
            }
            offset += count;
        }
        batch.clear();
    }

    private ChunkCells chunkCells(List<PendingCard> chunk) {
        int guiW = 0;
        int guiH = 0;
        List<EmiRecipeGui.CardCell> cells = new ArrayList<>(chunk.size());
        for (PendingCard card : chunk) {
            Integer viewH = card.grid() != null ? card.grid().templateDisplayHeight() : null;
            guiW = Math.max(guiW, card.displayW() + EmiRecipeGui.MARGIN * 2);
            guiH = Math.max(guiH, (viewH != null ? viewH : card.displayH()) + EmiRecipeGui.MARGIN * 2);
            cells.add(new EmiRecipeGui.CardCell(
                    card.recipe(),
                    card.widgets(),
                    card.zoneWidgets(),
                    viewH,
                    card.displayW(),
                    card.displayH(),
                    card.concatFrom()));
        }
        return new ChunkCells(cells, guiW, guiH);
    }

    private void flushChunk(CellSize size, List<PendingCard> chunk, ChunkCells cells, int cols, int rows) {
        CellGrid frame = renderCells(size, cells, cols, rows);
        if (frame == null) {
            reshootAll(chunk);
            return;
        }
        for (int i = 0; i < chunk.size(); i++) {
            if (!frame.ok()[i]) {
                reshoot(chunk.get(i));
            } else {
                accept(chunk.get(i), frame, i, cols, size);
            }
        }
    }

    private void settleChunk(CellSize size, List<PendingCard> chunk, ChunkCells cells, int cols, int rows) {
        CellGrid last = renderCells(size, cells, cols, rows);
        if (last == null) {
            reshootAll(chunk);
            return;
        }
        int n = chunk.size();
        long now = System.currentTimeMillis();
        List<SettleCell> tracked = new ArrayList<>(n);
        long chunkDeadline = now;
        for (int i = 0; i < n; i++) {
            SettleCell cell = new SettleCell(chunk.get(i), last, i, cols, size, now);
            tracked.add(cell);
            chunkDeadline = Math.max(chunkDeadline, cell.deadline);
        }
        int open = (int) tracked.stream().filter(cell -> !cell.done).count();
        while (open > 0 && System.currentTimeMillis() < chunkDeadline) {
            try {
                Thread.sleep(EmiRecipeGui.RETRY_SLEEP_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            stats.waits++;
            CellGrid frame = renderCells(size, cells, cols, rows);
            if (frame == null) {
                break;
            }
            last = frame;
            long tick = System.currentTimeMillis();
            for (int i = 0; i < n; i++) {
                tracked.get(i).updateFrame(frame, i, cols, size, tick);
            }
            open = (int) tracked.stream().filter(cell -> !cell.done).count();
        }
        for (int i = 0; i < n; i++) {
            tracked.get(i).finishTimeout(last, i, cols, size);
        }
    }

    private final class SettleCell {
        private final PendingCard card;
        private int hash;
        private int stable;
        private double baseNonBackground;
        private double nonBackground;
        private boolean grew;
        private int[] regions;
        private boolean regionReady;
        private long deadline;
        private boolean done;

        SettleCell(PendingCard card, CellGrid frame, int i, int cols, CellSize size, long now) {
            this.card = card;
            if (!frame.ok()[i]) {
                reshoot(card);
                done = true;
                return;
            }
            hash = cellHash(frame, i, cols, size);
            baseNonBackground = cellNonBackground(frame, i, cols, size);
            nonBackground = baseNonBackground;
            SceneCapture.Result scene = frame.scenes()[i];
            regions = sceneRegionPx(scene);
            regionReady = regions == null;
            boolean external = EmiCardRender.containsExternalWidget(card.widgets());
            boolean sparse = baseNonBackground < EmiCardPixels.MIN_NON_BACKGROUND;
            boolean hasScene = scene != null && scene.hasScene();
            boolean individual =
                    card.category() != null && (EmiCardCats.flags(card.category()) & EmiCardCats.INDIVIDUAL) != 0;
            long window = individual && external
                    ? EmiRecipeGui.EXTERNAL_WINDOW_MS * 2
                    : external && (sparse || hasScene)
                            ? EmiRecipeGui.EXTERNAL_WINDOW_MS + (hasScene ? EmiRecipeGui.EXTERNAL_WINDOW_MS : 0)
                            : EmiRecipeGui.STABLE_WINDOW_MS;
            deadline = now + window;
        }

        void updateFrame(CellGrid frame, int i, int cols, CellSize size, long tick) {
            if (done) {
                return;
            }
            if (!frame.ok()[i]) {
                reshoot(card);
                done = true;
                return;
            }
            SceneCapture.Result scene = frame.scenes()[i];
            if (regions == null && scene != null && scene.bounds() != null) {
                regions = sceneRegionPx(scene);
            }
            regionReady = regions == null
                    || cellRegionFill(frame, i, cols, size, regions) >= EmiCardPixels.MIN_NON_BACKGROUND;
            String category = card.category();
            boolean cardAsync = grew || (category != null && EmiCardCats.async(category));
            int h = cellHash(frame, i, cols, size);
            if (h != hash) {
                hash = h;
                stable = 0;
                nonBackground = cellNonBackground(frame, i, cols, size);
                if (!grew && nonBackground > baseNonBackground + EmiRecipeGui.NON_BACKGROUND_GROWTH) {
                    grew = true;
                    cardAsync = true;
                    if (category != null && EmiCardCats.markAsync(category)) {
                        ExportLog.debug("EMI card category {} classified async (content grew during probe)", category);
                    }
                }
            } else {
                boolean sceneReady = category == null
                        || (EmiCardCats.flags(category) & EmiCardCats.INDIVIDUAL) == 0
                        || (scene != null && scene.hasScene());
                stable = nonBackground >= EmiCardPixels.MIN_NON_BACKGROUND
                                && regionReady
                                && sceneReady
                                && !EmiRecipeGui.progressPending(scene)
                        ? stable + 1
                        : 0;
            }
            if (stable >= EmiRecipeGui.STABLE_FRAMES) {
                finishCell(card, scene, cardAsync, frame, i, cols, size);
                done = true;
                return;
            }
            int flags = category == null ? 0 : EmiCardCats.flags(category);
            if ((flags & EmiCardCats.INDIVIDUAL) != 0) {
                reshoot(card);
                done = true;
            } else if ((flags & (EmiCardCats.SYNC | EmiCardCats.ANIMATED)) != 0) {
                accept(card, frame, i, cols, size);
                done = true;
            } else if (tick >= deadline) {
                timeoutCell(card, scene, cardAsync, regionReady);
                classifyAsyncScene(card, scene, cardAsync);
                stats.animated++;
                accept(card, frame, i, cols, size);
                done = true;
            }
        }

        void finishTimeout(CellGrid frame, int i, int cols, CellSize size) {
            if (done) {
                return;
            }
            SceneCapture.Result scene = frame.scenes()[i];
            boolean cardAsync = grew || (card.category() != null && EmiCardCats.async(card.category()));
            timeoutCell(card, scene, cardAsync, regionReady);
            classifyAsyncScene(card, scene, cardAsync);
            stats.animated++;
            accept(card, frame, i, cols, size);
            done = true;
        }
    }

    private void finishCell(
            PendingCard card,
            SceneCapture.Result scene,
            boolean cardAsync,
            CellGrid frame,
            int index,
            int cols,
            CellSize size) {
        String category = card.category();
        boolean verify = false;
        if (category != null && !cardAsync && !EmiCardCats.sync(category)) {
            EmiCardCats.markSyncProbe(category);
            verify = EmiCardCats.sync(category);
        }
        classifyAsyncScene(card, scene, cardAsync);
        if (verify && verifyCellDrift(card, frame, index, cols, size, category)) {
            reshoot(card);
        } else {
            accept(card, frame, index, cols, size);
        }
    }

    private void timeoutCell(PendingCard card, SceneCapture.Result scene, boolean cardAsync, boolean regionReady) {
        String category = card.category();
        if (cardAsync || category == null) {
            return;
        }
        if (!regionReady && scene != null && scene.hasScene()) {
            if (EmiCardCats.markIndividual(category)) {
                ExportLog.info(
                        "EMI card category {} classified individual (scene region never materialized)", category);
            }
        } else if (EmiCardCats.markAnimated(category)) {
            ExportLog.debug("EMI card category {} classified animated (frames never stable)", category);
        }
    }

    private void classifyAsyncScene(PendingCard card, SceneCapture.Result scene, boolean cardAsync) {
        String category = card.category();
        if (cardAsync
                && category != null
                && scene != null
                && scene.hasScene()
                && EmiCardCats.markIndividual(category)) {
            ExportLog.debug("EMI card category {} classified individual (materializing scene)", category);
        }
    }

    private boolean verifyCellDrift(
            PendingCard card, CellGrid frame, int index, int cols, CellSize size, String category) {
        if (!EmiCardCats.markGridChecked(category)) {
            return false;
        }
        try {
            List<Widget> widgets = card.widgets();
            if (EmiCardRender.containsExternalWidget(widgets)) {
                synchronized (WidgetTreeLock.LOCK) {
                    widgets = EmiCardRender.addWidgetsOnce(card.recipe());
                }
            } else if (widgets == null || widgets.isEmpty()) {
                widgets = EmiCardRender.addWidgetsOnce(card.recipe());
            }
            Integer viewH = card.grid() != null ? card.grid().templateDisplayHeight() : null;
            int guiW = card.displayW() + EmiRecipeGui.MARGIN * 2;
            int guiH = (viewH != null ? viewH : card.displayH()) + EmiRecipeGui.MARGIN * 2;
            AtomicReference<SceneCapture.Result> scene = new AtomicReference<>();
            BlitProfile profile = BlitProfiles.get(category);
            BitSet suppression = profile == null ? null : profile.suppression();
            boolean guard = suppression != null && !suppression.isEmpty();
            if (guard) {
                BlitCapture.begin(suppression);
            }
            int[] solo;
            try {
                solo = EmiCardRender.renderCard(
                                canvas,
                                renderer,
                                card.recipe(),
                                widgets,
                                card.zoneWidgets(),
                                guiW,
                                guiH,
                                size.w(),
                                size.h(),
                                stats,
                                scene,
                                true,
                                viewH)
                        .argb();
            } finally {
                if (guard) {
                    BlitCapture.end();
                }
            }
            int[] cell = ArgbImage.crop(
                    frame.argb(),
                    frame.stride(),
                    (index % cols) * size.w(),
                    (index / cols) * size.h(),
                    size.w(),
                    size.h());
            if (Math.abs(EmiCardPixels.nonBackgroundFraction(solo) - EmiCardPixels.nonBackgroundFraction(cell))
                    > EmiCardRender.GRID_DRIFT) {
                if (EmiCardCats.markIndividual(category)) {
                    ExportLog.debug("EMI card category {} classified individual (grid capture differs)", category);
                }
                return true;
            }
        } catch (Throwable t) {
            warnCap.warn("card grid verify {} failed: {}", card.id(), t.toString());
        }
        return false;
    }

    private CellGrid renderCells(CellSize size, ChunkCells cells, int cols, int rows) {
        int cellW = size.w();
        int cellH = size.h();
        int count = cells.cells().size();
        ensureFramebuffer(cols * cellW, rows * cellH);
        boolean[] ok = new boolean[count];
        SceneCapture.Result[] cellScenes = new SceneCapture.Result[count];
        CaptureMetrics captured;
        try {
            EmiRecipeGui.pumpQueues();
            captured = EmiCardRender.renderGrid(
                    canvas,
                    renderer,
                    cells.cells(),
                    cols,
                    rows,
                    cells.guiW(),
                    cells.guiH(),
                    cellW,
                    cellH,
                    ok,
                    stats,
                    cellScenes);
        } catch (Throwable t) {
            warnCap.warn("card grid render failed: {}", t.toString());
            return null;
        }
        return new CellGrid(captured.argb(), cols * cellW, ok, cellScenes);
    }

    private static int cellHash(CellGrid frame, int index, int cols, CellSize size) {
        int[] argb = frame.argb();
        int x0 = (index % cols) * size.w();
        int y0 = (index / cols) * size.h();
        int hash = 1;
        for (int y = y0; y < y0 + size.h(); y++) {
            int offset = y * frame.stride() + x0;
            for (int x = 0; x < size.w(); x++) {
                hash = 31 * hash + argb[offset + x];
            }
        }
        return hash;
    }

    private static double cellNonBackground(CellGrid frame, int index, int cols, CellSize size) {
        return EmiCardPixels.sampledNonBackground(
                frame.argb(), frame.stride(), (index % cols) * size.w(), (index / cols) * size.h(), size.w(), size.h());
    }

    private static double cellRegionFill(CellGrid frame, int index, int cols, CellSize size, int[] rectPx) {
        int x0 = Math.max(0, rectPx[0]);
        int y0 = Math.max(0, rectPx[1]);
        int x1 = Math.min(size.w(), rectPx[0] + rectPx[2]);
        int y1 = Math.min(size.h(), rectPx[1] + rectPx[3]);
        if (x1 <= x0 || y1 <= y0) {
            return 1.0;
        }
        return EmiCardPixels.sampledNonBackground(
                frame.argb(),
                frame.stride(),
                (index % cols) * size.w() + x0,
                (index / cols) * size.h() + y0,
                x1 - x0,
                y1 - y0);
    }

    private static int[] sceneRegionPx(SceneCapture.Result scene) {
        SceneCapture.Rect bounds = scene == null ? null : scene.bounds();
        if (bounds == null) {
            return null;
        }
        int scale = EmiRecipeGui.guiScale();
        return new int[] {bounds.x() * scale, bounds.y() * scale, bounds.w() * scale, bounds.h() * scale};
    }

    private void reshootAll(List<PendingCard> cards) {
        for (PendingCard card : cards) {
            reshoot(card);
        }
    }
}
