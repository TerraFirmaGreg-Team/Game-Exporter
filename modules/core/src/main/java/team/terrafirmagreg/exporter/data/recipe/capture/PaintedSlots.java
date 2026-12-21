package team.terrafirmagreg.exporter.data.recipe.capture;

import java.util.ArrayList;
import java.util.List;

public final class PaintedSlots {

    /** Diagnostic hook for live-run forensics; invoked only when set. Null in production. */
    public interface StripListener {
        void stripped(String reason, CardWidget widget, PaintEvidence evidence);
    }

    private static volatile StripListener stripListener;

    public static void stripListener(StripListener listener) {
        stripListener = listener;
    }

    private static CardWidget strip(CardWidget widget, PaintEvidence evidence, String reason) {
        StripListener listener = stripListener;
        if (listener != null) {
            listener.stripped(reason, widget, evidence);
        }
        return widget.withInteraction(widget.interaction().withPaint(null));
    }

    private PaintedSlots() {}

    public static List<CardWidget> confirm(List<CardWidget> widgets, PaintEvidence evidence) {
        return confirm(widgets, evidence, true);
    }

    /**
     * Confirm with image availability. A capture whose baked image failed ({@code hasImage=false}) is treated as having
     * no evidence at all: the paint flag marks content baked into the card image, and without that image a painted slot
     * would be invisible on the consumer side (paint suppresses the frontend-drawn icon, so nothing would represent the
     * slot).
     */
    public static List<CardWidget> confirm(List<CardWidget> widgets, PaintEvidence evidence, boolean hasImage) {
        PaintEvidence effective = hasImage ? evidence : null;
        if (widgets == null || widgets.isEmpty()) {
            return widgets;
        }
        List<CardWidget> out = null;
        for (int i = 0; i < widgets.size(); i++) {
            CardWidget widget = widgets.get(i);
            CardWidget next = confirmOne(widget, effective);
            if (next != widget && out == null) {
                out = new ArrayList<>(widgets);
            }
            if (out != null) {
                out.set(i, next);
            }
        }
        return out == null ? widgets : List.copyOf(out);
    }

    private static CardWidget confirmOne(CardWidget widget, PaintEvidence evidence) {
        if (widget == null
                || widget.interaction() == null
                || widget.interaction().paint() == null) {
            return widget;
        }
        if (evidence == null) {
            return strip(widget, null, "no-evidence");
        }
        if (!coversWidget(evidence.rendered(), widget)) {
            return strip(widget, evidence, "not-rendered");
        }
        if (coversWidget(evidence.standard(), widget)) {
            return strip(widget, evidence, "standard-render");
        }
        if (overlapsAny(evidence.suppressed(), widget)) {
            return strip(widget, evidence, "suppressed-overlap");
        }
        return widget;
    }

    private static boolean coversWidget(List<SuppressedRegion> regions, CardWidget widget) {
        for (SuppressedRegion region : regions) {
            if (region != null && centeredOn(region, widget)) {
                return true;
            }
        }
        return false;
    }

    private static boolean centeredOn(SuppressedRegion region, CardWidget widget) {
        int cx = region.x() + region.w() / 2;
        int cy = region.y() + region.h() / 2;
        return cx >= widget.x()
                && cx < widget.x() + Math.max(1, widget.w())
                && cy >= widget.y()
                && cy < widget.y() + Math.max(1, widget.h());
    }

    private static boolean overlapsAny(List<SuppressedRegion> evidence, CardWidget widget) {
        for (SuppressedRegion region : evidence) {
            if (region != null && region.overlaps(widget.x(), widget.y(), widget.w(), widget.h())) {
                return true;
            }
        }
        return false;
    }
}
