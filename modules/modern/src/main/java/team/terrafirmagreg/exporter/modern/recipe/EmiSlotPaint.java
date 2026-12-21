package team.terrafirmagreg.exporter.modern.recipe;

import dev.emi.emi.api.widget.SlotWidget;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import team.terrafirmagreg.exporter.data.recipe.capture.CardWidget;
import team.terrafirmagreg.exporter.data.recipe.capture.Interaction;
import team.terrafirmagreg.exporter.data.recipe.capture.PaintEvidence;
import team.terrafirmagreg.exporter.data.recipe.capture.PaintedSlots;
import team.terrafirmagreg.exporter.data.recipe.capture.RecipeLayoutPass;
import team.terrafirmagreg.exporter.data.recipe.capture.SuppressedRegion;
import team.terrafirmagreg.exporter.util.ExportLog;

@UtilityClass
class EmiSlotPaint {

    static String candidacy(SlotWidget slot) {
        return slot == null ? null : Interaction.PAINT_CONTENT;
    }

    static void confirm(List<RecipeLayoutPass.Capture> captures, Map<String, PaintEvidence> evidence) {
        boolean debug = Boolean.getBoolean("exporter.paint.debug");
        Map<String, Integer> reasons = debug ? new LinkedHashMap<>() : null;
        String[] current = new String[1];
        if (debug) {
            PaintedSlots.stripListener((reason, widget, ev) -> {
                String rendered = evDetail(ev == null ? null : ev.rendered());
                String standard = evDetail(ev == null ? null : ev.standard());
                String suppressed = evDetail(ev == null ? null : ev.suppressed());
                reasons.merge(
                        current[0] + " | " + reason + " widget=" + widget.x() + "," + widget.y() + ","
                                + widget.w() + "x" + widget.h() + " | rendered=" + rendered + " standard=" + standard
                                + " suppressed=" + suppressed,
                        1,
                        Integer::sum);
            });
        }
        try {
            for (int i = 0; i < captures.size(); i++) {
                RecipeLayoutPass.Capture capture = captures.get(i);
                if (capture == null) {
                    continue;
                }
                if (debug) {
                    current[0] = capture.imageId();
                }
                List<CardWidget> confirmed =
                        PaintedSlots.confirm(capture.widgets(), evidence.get(capture.imageId()), capture.hasImage());
                if (confirmed != capture.widgets()) {
                    captures.set(i, capture.withWidgets(confirmed));
                }
                if (debug) {
                    current[0] = null;
                }
            }
        } finally {
            if (debug) {
                PaintedSlots.stripListener(null);
                reasons.forEach((key, count) -> ExportLog.warn("paint strip x{}: {}", count, key));
            }
        }
    }

    private static String evDetail(List<SuppressedRegion> regions) {
        if (regions == null) {
            return "null";
        }
        if (regions.size() > 4) {
            return regions.size() + " regions, first=" + regions.get(0);
        }
        return regions.toString();
    }
}
