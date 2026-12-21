package team.terrafirmagreg.exporter.data.recipe.capture;

import java.util.List;

public final class ItemRenderSuppression {

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private ItemRenderSuppression() {}

    public static boolean enterAt(List<RedundantItemZones.Zone> zones, double x, double y) {
        if (nested()) {
            enter();
            return true;
        }
        if (suppresses(zones, x, y)) {
            return false;
        }
        enter();
        return true;
    }

    public static boolean suppressDirectAt(List<RedundantItemZones.Zone> zones, double x, double y) {
        return !nested() && suppresses(zones, x, y);
    }

    public static boolean suppresses(List<RedundantItemZones.Zone> zones, double x, double y) {
        return zones == null || RedundantItemZones.contains(zones, x, y);
    }

    public static void exit() {
        int depth = DEPTH.get();
        if (depth <= 1) {
            DEPTH.remove();
        } else {
            DEPTH.set(depth - 1);
        }
    }

    public static void reset() {
        DEPTH.remove();
    }

    public static boolean nested() {
        return DEPTH.get() > 0;
    }

    private static void enter() {
        DEPTH.set(DEPTH.get() + 1);
    }
}
