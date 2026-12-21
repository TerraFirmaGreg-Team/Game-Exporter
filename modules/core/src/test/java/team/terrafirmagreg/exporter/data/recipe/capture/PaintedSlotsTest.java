package team.terrafirmagreg.exporter.data.recipe.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.contract.id.EntryKind;

class PaintedSlotsTest {

    private static CardWidget painted(int x, int y) {
        return new CardWidget(
                x,
                y,
                18,
                18,
                "input",
                new Interaction(EntryKind.FLUID, "minecraft:water").withPaint(Interaction.PAINT_CONTENT));
    }

    private static CardWidget plain(int x, int y) {
        return new CardWidget(x, y, 18, 18, "input", new Interaction(EntryKind.ITEM, "minecraft:stone"));
    }

    private static PaintEvidence evidence(
            List<SuppressedRegion> suppressed, List<SuppressedRegion> standard, List<SuppressedRegion> rendered) {
        return new PaintEvidence(suppressed, standard, rendered);
    }

    private static List<SuppressedRegion> renderedAt(int x, int y) {
        return List.of(new SuppressedRegion(x, y, 18, 18));
    }

    @Test
    void selfRenderedSlotKeepsPaint() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(widgets, evidence(List.of(), List.of(), renderedAt(10, 10)));
        assertSame(widgets, out);
        assertEquals(Interaction.PAINT_CONTENT, out.get(0).interaction().paint());
    }

    @Test
    void standardStackRenderVetoesPaint() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<CardWidget> out =
                PaintedSlots.confirm(widgets, evidence(List.of(), renderedAt(10, 10), renderedAt(10, 10)));
        assertNull(out.get(0).interaction().paint());
    }

    @Test
    void overlappingSuppressionEvidenceVetoesPaint() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(
                widgets, evidence(List.of(new SuppressedRegion(10, 10, 18, 18)), List.of(), renderedAt(10, 10)));
        assertNull(out.get(0).interaction().paint());
    }

    @Test
    void missingEvidenceMeansUnrenderedAndClearsPaint() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(widgets, null);
        assertNull(out.get(0).interaction().paint());
    }

    @Test
    void missingRenderFactClearsPaint() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(widgets, evidence(List.of(), List.of(), List.of()));
        assertNull(out.get(0).interaction().paint());
    }

    @Test
    void renderFactAtWrongPositionDoesNotConfirm() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(widgets, evidence(List.of(), List.of(), renderedAt(60, 10)));
        assertNull(out.get(0).interaction().paint());
    }

    @Test
    void overlappingNeighborWithCenterOutsideDoesNotCountAsRender() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(
                widgets, evidence(List.of(), List.of(), List.of(new SuppressedRegion(0, 2, 14, 26))));
        assertNull(out.get(0).interaction().paint());
    }

    @Test
    void overlappingNeighborStandardDoesNotVeto() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<SuppressedRegion> regions = List.of(new SuppressedRegion(10, 10, 18, 18));
        List<CardWidget> out = PaintedSlots.confirm(
                widgets, evidence(List.of(), List.of(new SuppressedRegion(0, 2, 14, 26)), regions));
        assertEquals(Interaction.PAINT_CONTENT, out.get(0).interaction().paint());
    }

    @Test
    void plainSlotNeverGainsPaint() {
        List<CardWidget> widgets = List.of(plain(10, 10));
        assertSame(widgets, PaintedSlots.confirm(widgets, evidence(List.of(), List.of(), renderedAt(10, 10))));
        assertSame(widgets, PaintedSlots.confirm(widgets, null));
        assertSame(
                widgets,
                PaintedSlots.confirm(
                        widgets,
                        evidence(List.of(new SuppressedRegion(10, 10, 18, 18)), List.of(), renderedAt(10, 10))));
    }

    @Test
    void suppressionInNeighbouringSlotKeepsPaint() {
        List<CardWidget> widgets = List.of(painted(10, 10), plain(60, 10));
        List<CardWidget> out = PaintedSlots.confirm(
                widgets,
                evidence(List.of(new SuppressedRegion(60, 10, 18, 18)), renderedAt(60, 10), renderedAt(10, 10)));
        assertEquals(Interaction.PAINT_CONTENT, out.get(0).interaction().paint());
        assertNull(out.get(1).interaction().paint());
    }

    @Test
    void partialOverlapStillVetoes() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(
                widgets, evidence(List.of(new SuppressedRegion(0, 0, 11, 11)), List.of(), renderedAt(10, 10)));
        assertNull(out.get(0).interaction().paint());
    }

    @Test
    void emptyAndNullWidgetsPassThrough() {
        assertNull(PaintedSlots.confirm(null, evidence(List.of(), List.of(), List.of())));
        List<CardWidget> empty = List.of();
        assertSame(empty, PaintedSlots.confirm(empty, evidence(List.of(), List.of(), List.of())));
    }

    @Test
    void missingImageStripsPaintDespiteFullEvidence() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        PaintEvidence full = evidence(List.of(), List.of(), renderedAt(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(widgets, full, false);
        assertNull(out.get(0).interaction().paint());
    }

    @Test
    void presentImageKeepsPaintWithFullEvidence() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        PaintEvidence full = evidence(List.of(), List.of(), renderedAt(10, 10));
        List<CardWidget> out = PaintedSlots.confirm(widgets, full, true);
        assertEquals(Interaction.PAINT_CONTENT, out.get(0).interaction().paint());
    }

    @Test
    void twoArgConfirmBehavesAsWithImage() {
        List<CardWidget> widgets = List.of(painted(10, 10));
        PaintEvidence full = evidence(List.of(), List.of(), renderedAt(10, 10));
        assertSame(widgets, PaintedSlots.confirm(widgets, full));
    }
}
