package team.terrafirmagreg.exporter.data.recipe.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.contract.id.EntryKind;

/**
 * Pins the merge semantics behind direct-capture evidence collection: a card may be rendered more than once (reshoot
 * passes, batch/grid re-captures) and each pass merges into the same image-keyed evidence — no channel fact may be lost
 * or duplicated in the merge, otherwise the confirm rule sees a "not rendered" false negative or a spurious
 * standard/suppressed veto.
 */
class PaintEvidenceTest {

    private static SuppressedRegion region(int x, int y) {
        return new SuppressedRegion(x, y, 18, 18);
    }

    @Test
    void unionKeepsFactsFromBothPasses() {
        PaintEvidence first = new PaintEvidence(List.of(region(0, 0)), List.of(), List.of(region(10, 10)));
        PaintEvidence second = new PaintEvidence(List.of(), List.of(region(20, 20)), List.of(region(30, 30)));
        PaintEvidence merged = first.union(second);
        assertEquals(List.of(region(0, 0)), merged.suppressed());
        assertEquals(List.of(region(20, 20)), merged.standard());
        assertEquals(2, merged.rendered().size());
        assertTrue(merged.rendered().contains(region(10, 10)));
        assertTrue(merged.rendered().contains(region(30, 30)));
    }

    @Test
    void unionWithNullKeepsSelf() {
        PaintEvidence self = new PaintEvidence(List.of(region(0, 0)), List.of(), List.of());
        assertSame(self, self.union(null));
    }

    @Test
    void unionDedupesIdenticalRegions() {
        PaintEvidence first = new PaintEvidence(List.of(region(0, 0)), List.of(), List.of(region(10, 10)));
        PaintEvidence merged = first.union(first);
        assertEquals(1, merged.suppressed().size());
        assertEquals(1, merged.rendered().size());
    }

    @Test
    void emptyChannelsMergeAsEmpty() {
        PaintEvidence merged = new PaintEvidence(null, null, null).union(new PaintEvidence(null, null, null));
        assertTrue(merged.suppressed().isEmpty());
        assertTrue(merged.standard().isEmpty());
        assertTrue(merged.rendered().isEmpty());
    }

    @Test
    void emptyEvidenceDoesNotConfirmRenderFact() {
        // the "no render fact" state of a never-rendered or never-collected card must
        // stay distinct from a rendered one: confirm strips paint without a rendered overlap
        List<CardWidget> widgets = List.of(new CardWidget(
                10,
                10,
                18,
                18,
                "input",
                new Interaction(EntryKind.FLUID, "minecraft:water").withPaint(Interaction.PAINT_CONTENT)));
        PaintEvidence empty = new PaintEvidence(null, null, null);
        List<CardWidget> out = PaintedSlots.confirm(widgets, empty);
        assertNull(out.get(0).interaction().paint());
    }
}
