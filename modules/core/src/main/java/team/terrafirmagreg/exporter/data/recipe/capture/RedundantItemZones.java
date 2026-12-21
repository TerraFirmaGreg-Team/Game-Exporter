package team.terrafirmagreg.exporter.data.recipe.capture;

import java.util.ArrayList;
import java.util.List;
import team.terrafirmagreg.exporter.contract.id.EntryKind;

public final class RedundantItemZones {

    private static final int EDGE = 4;

    private RedundantItemZones() {}

    public record Zone(int x, int y, int w, int h) {

        boolean contains(double px, double py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    public static List<CardWidget> positionalSource(List<CardWidget> widgets) {
        return widgets == null || widgets.isEmpty() ? null : widgets;
    }

    public static List<Zone> of(List<CardWidget> widgets) {
        if (widgets == null || widgets.isEmpty()) {
            return List.of();
        }
        List<Zone> out = new ArrayList<>();
        for (CardWidget widget : widgets) {
            if (widget == null
                    || widget.interaction() == null
                    || widget.interaction().kind() == EntryKind.FLUID) {
                continue;
            }
            out.add(new Zone(
                    widget.x() - EDGE,
                    widget.y() - EDGE,
                    Math.max(1, widget.w()) + EDGE * 2,
                    Math.max(1, widget.h()) + EDGE * 2));
        }
        return out.isEmpty() ? List.of() : List.copyOf(out);
    }

    public static boolean contains(List<Zone> zones, double px, double py) {
        if (zones == null || zones.isEmpty()) {
            return false;
        }
        for (Zone zone : zones) {
            if (zone.contains(px, py)) {
                return true;
            }
        }
        return false;
    }
}
