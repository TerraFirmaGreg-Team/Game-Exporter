package team.terrafirmagreg.exporter.modern.model;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import team.terrafirmagreg.exporter.contract.text.DumpText;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.data.recipe.capture.ItemRenderSuppression;
import team.terrafirmagreg.exporter.data.recipe.capture.RedundantItemZones;
import team.terrafirmagreg.exporter.data.recipe.capture.SuppressedRegion;
import team.terrafirmagreg.exporter.modern.text.DumpTexts;
import team.terrafirmagreg.exporter.modern.texture.CaptureScissor;
import team.terrafirmagreg.exporter.util.ExportLog;

@UtilityClass
public class SceneCapture {

    private static final Pattern PROGRESS_TEXT = Pattern.compile("compil", Pattern.CASE_INSENSITIVE);
    private static final Set<String> BAKE_LOGGED = new HashSet<>();
    private static final float ENTITY_BAKE_SPAN = 20f;

    private static void bakeLog(String id, String fmt, Object... args) {
        if (BAKE_LOGGED.add(id + fmt)) {
            Object[] merged = new Object[args.length + 1];
            merged[0] = id;
            System.arraycopy(args, 0, merged, 1, args.length);
            ExportLog.warn("entity {} " + fmt, merged);
        }
    }

    public record Rect(int x, int y, int w, int h) {

        public static Rect union(Rect a, Rect b) {
            if (a == null) {
                return b;
            }
            if (b == null) {
                return a;
            }
            int x = Math.min(a.x(), b.x());
            int y = Math.min(a.y(), b.y());
            int r = Math.max(a.x() + a.w(), b.x() + b.w());
            int btm = Math.max(a.y() + a.h(), b.y() + b.h());
            return new Rect(x, y, r - x, btm - y);
        }
    }

    @Builder
    public record Result(
            Map<BlockPos, BlockState> blocks,
            List<DrawnItem> items,
            List<DrawnEntity> entities,
            List<DrawnText> texts,
            List<CardWidget> tips,
            Rect bounds,
            BlockAndTintGetter level,
            List<SuppressedRegion> suppressed,
            List<SuppressedRegion> standard,
            List<SuppressedRegion> rendered) {
        public Result {
            suppressed = suppressed == null ? List.of() : List.copyOf(suppressed);
            standard = standard == null ? List.of() : List.copyOf(standard);
            rendered = rendered == null ? List.of() : List.copyOf(rendered);
        }

        public boolean isEmpty() {
            return blocks.isEmpty() && items.isEmpty() && entities.isEmpty();
        }

        public boolean hasScene() {
            return !blocks.isEmpty() || !entities.isEmpty();
        }

        public boolean hasProgressText() {
            return texts.stream().anyMatch(text -> progressText(text.payload()));
        }
    }

    public record DrawnItem(ItemStack stack, int x, int y) {}

    public record DrawnEntity(String id, int x, int y, int w, int h, Rect clip, boolean rendered) {}

    public record DrawnText(int x, int y, int w, int h, DumpText payload, int color, boolean shadow, String plain) {}

    private static final Object LOCK = new Object();
    private static Map<BlockAndTintGetter, Map<BlockPos, BlockState>> blocks;
    private static List<DrawnItem> items;
    private static List<DrawnEntity> entities;
    private static List<Entity> entityObjects;
    private static List<DrawnText> texts;
    private static List<CardWidget> tips;
    private static Rect bounds;
    private static int widgetX;
    private static int widgetY;
    private static int widgetW;
    private static int widgetH;
    private static int widgetRelX;
    private static int widgetRelY;
    private static boolean widgetActive;
    private static boolean widgetTextCovered;
    private static int widgetScissorDepth;
    private static Deque<List<CaptureScissor.Entry>> suspendedScissors;
    private static int bakeDepth;
    private static int originX;
    private static int originY;
    private static boolean suppressed;
    private static List<RedundantItemZones.Zone> itemZones;
    private static List<SuppressedRegion> suppressedRegions;
    private static List<SuppressedRegion> standardRegions;
    private static List<SuppressedRegion> renderedRegions;

    public static void begin(int guiOriginX, int guiOriginY) {
        begin(guiOriginX, guiOriginY, false);
    }

    public static void begin(int guiOriginX, int guiOriginY, boolean suppressPixels) {
        begin(guiOriginX, guiOriginY, suppressPixels, null);
    }

    public static void begin(
            int guiOriginX, int guiOriginY, boolean suppressPixels, List<RedundantItemZones.Zone> redundantItemZones) {
        synchronized (LOCK) {
            blocks = new IdentityHashMap<>();
            items = new ArrayList<>();
            entities = new ArrayList<>();
            entityObjects = new ArrayList<>();
            texts = new ArrayList<>();
            tips = new ArrayList<>();
            bounds = null;
            widgetActive = false;
            widgetTextCovered = false;
            originX = guiOriginX;
            originY = guiOriginY;
            suppressed = suppressPixels;
            itemZones = redundantItemZones == null ? null : List.copyOf(redundantItemZones);
            suppressedRegions = new ArrayList<>();
            standardRegions = new ArrayList<>();
            renderedRegions = new ArrayList<>();
            resetItemRenderDepth();
            widgetScissorDepth = 0;
            suspendedScissors = null;
            bakeDepth = 0;
        }
    }

    public static boolean suppressed() {
        return suppressed;
    }

    public static boolean suppressItemAt(double x, double y) {
        return ItemRenderSuppression.suppresses(itemSuppressionZones(), x, y);
    }

    public static boolean suppressDirectItemAt(double x, double y) {
        return ItemRenderSuppression.suppressDirectAt(itemSuppressionZones(), x, y);
    }

    public static boolean enterItemRenderAt(double x, double y) {
        return ItemRenderSuppression.enterAt(itemSuppressionZones(), x, y);
    }

    private static List<RedundantItemZones.Zone> itemSuppressionZones() {
        synchronized (LOCK) {
            return suppressed ? itemZones : List.of();
        }
    }

    public static void exitItemRender() {
        ItemRenderSuppression.exit();
    }

    public static void resetItemRenderDepth() {
        ItemRenderSuppression.reset();
    }

    public static boolean nestedItemRender() {
        return ItemRenderSuppression.nested();
    }

    public static boolean suppressEntityDraw(Entity entity) {
        if (!(entity instanceof LivingEntity)) {
            return false;
        }
        synchronized (LOCK) {
            return bakeDepth == 0 && widgetActive;
        }
    }

    public static void widgetScope(int x, int y, int w, int h, boolean textCovered, int relX, int relY) {
        synchronized (LOCK) {
            resetItemRenderDepth();
            widgetX = x;
            widgetY = y;
            widgetW = w;
            widgetH = h;
            widgetRelX = relX;
            widgetRelY = relY;
            widgetActive = true;
            widgetTextCovered = textCovered;
            widgetScissorDepth = CaptureScissor.active() ? CaptureScissor.depth() : 0;
        }
    }

    /**
     * Widget-scope fallback for suppression paths that do not know the exact draw bounds (direct tessellator uploads,
     * 3d item-model renders). Prefer {@link #recordSuppressedContent(double, double, double, double)} where coordinates
     * are known — the whole-widget rect over-vetoes independent paint candidates sharing a composite widget (e.g. a
     * modular wrapper spanning the whole card).
     */
    public static void recordSuppressedContent() {
        synchronized (LOCK) {
            if (suppressedRegions == null || !widgetActive || widgetW <= 0 || widgetH <= 0) {
                return;
            }
            addSuppressed(new SuppressedRegion(widgetRelX, widgetRelY, widgetW, widgetH));
        }
    }

    /**
     * Exact-bounds suppression evidence. Coordinates are absolute gui-space (post-pose, same space as
     * {@link #recordItem}) and are converted to card-relative internally. The conversion baseline is derived from the
     * active widget scope ({@code widgetX - widgetRelX}), not the scene origin: the render pose is translated by the
     * card margin on top of the scene origin, and widget evidence rects must land in the same margin-free coordinate
     * space the dump widgets use — otherwise exact rects drift by the margin and veto neighbouring slots.
     */
    public static void recordSuppressedContent(double absX, double absY, double absW, double absH) {
        synchronized (LOCK) {
            if (suppressedRegions == null || !widgetActive) {
                return;
            }
            int relX = (int) Math.round(absX - (widgetX - widgetRelX));
            int relY = (int) Math.round(absY - (widgetY - widgetRelY));
            int w = Math.max(1, (int) Math.round(absW));
            int h = Math.max(1, (int) Math.round(absH));
            addSuppressed(new SuppressedRegion(relX, relY, w, h));
        }
    }

    private static void addSuppressed(SuppressedRegion region) {
        if (!suppressedRegions.contains(region)) {
            suppressedRegions.add(region);
        }
    }

    public static void recordStandardStackRender() {
        synchronized (LOCK) {
            recordScopeRegion(standardRegions);
        }
    }

    public static void recordSlotRendered() {
        synchronized (LOCK) {
            recordScopeRegion(renderedRegions);
        }
    }

    private static void recordScopeRegion(List<SuppressedRegion> target) {
        if (target == null || !widgetActive || widgetW <= 0 || widgetH <= 0) {
            return;
        }
        SuppressedRegion region = new SuppressedRegion(widgetRelX, widgetRelY, widgetW, widgetH);
        if (!target.contains(region)) {
            target.add(region);
        }
    }

    public static void widgetScopeClear() {
        synchronized (LOCK) {
            resetItemRenderDepth();
            widgetActive = false;
            widgetTextCovered = false;
            restoreSuspended();
        }
    }

    private static void restoreSuspended() {
        if (suspendedScissors == null) {
            return;
        }
        while (!suspendedScissors.isEmpty()) {
            CaptureScissor.restoreSuspended(suspendedScissors.pop());
        }
    }

    private static void markScene() {
        if (widgetActive && widgetW > 0 && widgetH > 0) {
            bounds = Rect.union(bounds, new Rect(widgetX - originX, widgetY - originY, widgetW, widgetH));
        }
    }

    public static void record(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir()) {
            return;
        }
        if (level == Minecraft.getInstance().level) {
            return;
        }
        synchronized (LOCK) {
            if (blocks == null) {
                return;
            }
            blocks.computeIfAbsent(level, ignored -> new LinkedHashMap<>()).put(pos.immutable(), state);
            markScene();
        }
    }

    public static void recordItem(ItemStack stack, int x, int y) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        synchronized (LOCK) {
            if (items == null) {
                return;
            }
            items.add(new DrawnItem(stack.copy(), x - originX, y - originY));
        }
    }

    public static boolean progressText(DumpText payload) {
        return payload != null
                && PROGRESS_TEXT.matcher(DumpTexts.plain(payload)).find();
    }

    public static void recordText(
            DumpText payload, FormattedCharSequence seq, int x, int y, int w, int h, int color, boolean shadow) {
        if (payload == null) {
            return;
        }
        synchronized (LOCK) {
            if (texts == null || !suppressed || widgetTextCovered) {
                return;
            }
            texts.add(new DrawnText(x - originX, y - originY, w, h, payload, color, shadow, plainSequence(seq)));
        }
    }

    private static String plainSequence(FormattedCharSequence seq) {
        if (seq == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        seq.accept((index, style, codePoint) -> {
            out.appendCodePoint(codePoint);
            return true;
        });
        return out.isEmpty() ? null : out.toString();
    }

    public static void recordEntity(Entity entity, PoseStack pose) {
        if (entity == null) {
            return;
        }
        var key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (key == null) {
            return;
        }
        Rect drawRect = entityDrawRect(entity, pose);
        synchronized (LOCK) {
            if (entities == null) {
                return;
            }
            entity.noCulling = true;
            markScene();
            Rect rect = widgetActive ? new Rect(widgetX - originX, widgetY - originY, widgetW, widgetH) : null;
            Rect clip = drawRect != null ? drawRect : currentClip();
            if (clip != null && rect != null && !overlaps(clip, rect)) {
                clip = null;
            }
            String id = key.toString();
            boolean suppressedNow = bakeDepth == 0 && entity instanceof LivingEntity;
            if (widgetActive && !suppressedNow) {
                if (suspendedScissors == null) {
                    suspendedScissors = new ArrayDeque<>();
                }
                suspendedScissors.push(
                        CaptureScissor.active() ? CaptureScissor.suspendAbove(widgetScissorDepth) : List.of());
            }
            for (int i = entities.size() - 1; i >= 0; i--) {
                DrawnEntity drawn = entities.get(i);
                if (!drawn.id().equals(id) || !drawn.rendered()) {
                    continue;
                }
                entities.set(
                        i,
                        new DrawnEntity(
                                drawn.id(),
                                drawn.x(),
                                drawn.y(),
                                drawn.w(),
                                drawn.h(),
                                clip != null ? clip : drawn.clip(),
                                false));
                entityObjects.set(i, entity);
                return;
            }
            entities.add(
                    rect == null
                            ? new DrawnEntity(id, 0, 0, 0, 0, clip, false)
                            : new DrawnEntity(id, rect.x(), rect.y(), rect.w(), rect.h(), clip, false));
            entityObjects.add(entity);
        }
    }

    private static Rect entityDrawRect(Entity entity, PoseStack pose) {
        if (pose == null || !CaptureScissor.active() || CaptureScissor.pixelsPerGui() <= 0) {
            return null;
        }
        try {
            Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix())
                    .mul(pose.last().pose());
            Matrix4f mvp = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(mv);
            Vector4f point = mvp.transform(new Vector4f(0, 0, 0, 1));
            if (point.w() == 0) {
                return null;
            }
            double ppg = CaptureScissor.pixelsPerGui();
            int fbW = CaptureScissor.framebufferWidth();
            int fbH = CaptureScissor.framebufferHeight();
            if (fbW <= 0 || fbH <= 0) {
                return null;
            }
            float feetX = (point.x() / point.w() + 1f) / 2f * fbW;
            float feetY = (1f - point.y() / point.w()) / 2f * fbH;
            float scale = Math.abs(pose.last().pose().m00());
            float wPx = Math.max(1f, entity.getBbWidth() * scale * (float) ppg);
            float hPx = Math.max(1f, entity.getBbHeight() * scale * (float) ppg);
            int x = Math.round((feetX - wPx / 2f) / (float) ppg) - originX;
            int y = Math.round((feetY - hPx) / (float) ppg) - originY;
            int w = Math.max(1, Math.round(wPx / (float) ppg));
            int h = Math.max(1, Math.round(hPx / (float) ppg));
            return new Rect(x, y, w, h);
        } catch (Throwable t) {
            return null;
        }
    }

    public static void recordEntityRendered(Entity entity) {
        if (entity == null) {
            return;
        }
        var key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (key == null) {
            return;
        }
        synchronized (LOCK) {
            if (entities == null) {
                return;
            }
            entity.noCulling = false;
            if (suspendedScissors != null && !suspendedScissors.isEmpty()) {
                CaptureScissor.restoreSuspended(suspendedScissors.pop());
            }
            String id = key.toString();
            for (int i = entities.size() - 1; i >= 0; i--) {
                DrawnEntity drawn = entities.get(i);
                if (drawn.id().equals(id) && !drawn.rendered()) {
                    entities.set(
                            i,
                            new DrawnEntity(
                                    drawn.id(), drawn.x(), drawn.y(), drawn.w(), drawn.h(), drawn.clip(), true));
                    return;
                }
            }
        }
    }

    public static void recordEntityFailed(Entity entity, Throwable throwable) {
        if (entity == null || throwable == null) {
            return;
        }
        var key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (key == null) {
            return;
        }
        entity.noCulling = false;
        synchronized (LOCK) {
            if (suspendedScissors != null && !suspendedScissors.isEmpty()) {
                CaptureScissor.restoreSuspended(suspendedScissors.pop());
            }
        }
        bakeLog(key.toString(), "capture render failed: {}", throwable);
    }

    private static Rect currentClip() {
        float[] gui = CaptureScissor.currentGui();
        if (gui == null || gui[2] - gui[0] <= 0 || gui[3] - gui[1] <= 0) {
            return null;
        }
        int x = Math.round(gui[0]) - originX;
        int y = Math.round(gui[1]) - originY;
        return new Rect(x, y, Math.round(gui[2]) - Math.round(gui[0]), Math.round(gui[3]) - Math.round(gui[1]));
    }

    private static boolean overlaps(Rect a, Rect b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    public static void bakeUnrendered(GuiGraphics graphics, int margin) {
        List<DrawnEntity> snapshot;
        List<Entity> sources;
        synchronized (LOCK) {
            if (entities == null || entityObjects == null) {
                return;
            }
            snapshot = List.copyOf(entities);
            sources = List.copyOf(entityObjects);
        }
        boolean flushed = false;
        for (int i = 0; i < snapshot.size(); i++) {
            DrawnEntity drawn = snapshot.get(i);
            if (drawn.rendered() || drawn.w() <= 0 || drawn.h() <= 0) {
                bakeLog(drawn.id(), "bake skip rendered={} rect={}x{}", drawn.rendered(), drawn.w(), drawn.h());
                continue;
            }
            if (!flushed) {
                graphics.flush();
                flushed = true;
            }
            Entity entity = i < sources.size() ? sources.get(i) : null;
            if (!(entity instanceof LivingEntity living)) {
                bakeLog(drawn.id(), "bake skip not-living obj={}", entity);
                continue;
            }
            Rect frame = new Rect(drawn.x(), drawn.y(), drawn.w(), drawn.h());
            if (frame.w() <= 0 || frame.h() <= 0) {
                continue;
            }
            Rect spot = drawn.clip() != null && overlaps(drawn.clip(), frame) ? drawn.clip() : frame;
            float fit = Math.min(
                    ENTITY_BAKE_SPAN / Math.max(0.1f, entity.getBbWidth()),
                    ENTITY_BAKE_SPAN / Math.max(0.1f, entity.getBbHeight()));
            int scale = Math.clamp(Math.round(fit), 1, 64);
            int cx = Math.max(
                    frame.x() - margin + 2,
                    Math.min(frame.x() - margin + frame.w() - 2, spot.x() - margin + spot.w() / 2));
            int feet = Math.max(
                    frame.y() - margin + 2,
                    Math.min(frame.y() - margin + frame.h() - 2, spot.y() - margin + spot.h() - 1));
            try {
                bakeDepth++;
                CaptureScissor.pushGui(
                        frame.x() + originX,
                        frame.y() + originY,
                        frame.x() + originX + frame.w(),
                        frame.y() + originY + frame.h());
                try {
                    InventoryScreen.renderEntityInInventoryFollowsMouse(
                            graphics, cx, feet, scale, cx, feet - frame.h() * 0.35f, living);
                    bakeLog(drawn.id(), "bake drawn at {},{} scale={}", cx, feet, scale);
                } finally {
                    CaptureScissor.pop();
                    bakeDepth--;
                }
            } catch (Throwable t) {
                bakeLog(drawn.id(), "capture bake failed: {}", t.toString());
            }
        }
    }

    public static void recordTip(CardWidget tip) {
        synchronized (LOCK) {
            if (tips != null) {
                tips.add(tip);
            }
        }
    }

    public static Result end() {
        synchronized (LOCK) {
            Map<BlockAndTintGetter, Map<BlockPos, BlockState>> captured = blocks;
            List<DrawnItem> drawn = items;
            List<DrawnEntity> drawnEntities = entities;
            List<DrawnText> drawnTexts = texts;
            List<CardWidget> drawnTips = tips;
            Rect region = bounds;
            List<SuppressedRegion> suppressedNow = suppressedRegions;
            List<SuppressedRegion> standardNow = standardRegions;
            List<SuppressedRegion> renderedNow = renderedRegions;
            blocks = null;
            items = null;
            entities = null;
            entityObjects = null;
            texts = null;
            tips = null;
            bounds = null;
            widgetActive = false;
            widgetTextCovered = false;
            suppressed = false;
            itemZones = null;
            suppressedRegions = null;
            standardRegions = null;
            renderedRegions = null;
            resetItemRenderDepth();
            suspendedScissors = null;
            SceneMerge.MergedBlocks merged = SceneMerge.mergeCapturedBlocks(captured);
            List<DrawnItem> uniqueItems = SceneMerge.uniqueItems(drawn);
            List<DrawnEntity> uniqueEntities = SceneMerge.uniqueEntities(drawnEntities);
            List<DrawnText> uniqueTexts = SceneMerge.collapseRepeatedTexts(drawnTexts);
            return Result.builder()
                    .blocks(Collections.unmodifiableMap(merged.blocks()))
                    .items(uniqueItems)
                    .entities(uniqueEntities)
                    .texts(uniqueTexts)
                    .tips(drawnTips == null || drawnTips.isEmpty() ? List.of() : List.copyOf(drawnTips))
                    .bounds(region)
                    .level(merged.sceneLevel())
                    .suppressed(
                            suppressedNow == null || suppressedNow.isEmpty() ? List.of() : List.copyOf(suppressedNow))
                    .standard(standardNow == null || standardNow.isEmpty() ? List.of() : List.copyOf(standardNow))
                    .rendered(renderedNow == null || renderedNow.isEmpty() ? List.of() : List.copyOf(renderedNow))
                    .build();
        }
    }
}
