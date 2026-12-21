package team.terrafirmagreg.exporter.data.recipe.capture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.contract.id.EntryKind;

class RedundantItemZonesTest {

    @Test
    void emptyCaptureHasNoPositionalSource() {
        assertNull(RedundantItemZones.positionalSource(null));
        assertNull(RedundantItemZones.positionalSource(List.of()));
        List<CardWidget> captured =
                List.of(new CardWidget(20, 30, 16, 16, "input", new Interaction(EntryKind.ITEM, "minecraft:stone")));
        assertSame(captured, RedundantItemZones.positionalSource(captured));
    }

    @Test
    void interactionWidgetsCreateExpandedZones() {
        List<RedundantItemZones.Zone> zones = RedundantItemZones.of(List.of(
                new CardWidget(20, 30, 16, 16, "input", new Interaction(EntryKind.ITEM, "minecraft:stone")),
                CardWidget.textAt(60, 30, 20, 8, null, "text", 0, false)));

        assertTrue(RedundantItemZones.contains(zones, 28, 38));
        assertTrue(RedundantItemZones.contains(zones, 17, 31));
        assertFalse(RedundantItemZones.contains(zones, 15, 38));
        assertFalse(RedundantItemZones.contains(zones, 68, 38));
    }

    @Test
    void nonInteractiveWidgetsDoNotSuppress() {
        assertTrue(RedundantItemZones.of(List.of(CardWidget.textAt(0, 0, 10, 10, null, "text", 0, false)))
                .isEmpty());
        assertFalse(RedundantItemZones.contains(List.of(), 8, 8));
        assertTrue(RedundantItemZones.of(null).isEmpty());
    }

    @Test
    void fluidInteractionsDoNotCreateItemZones() {
        List<RedundantItemZones.Zone> zones = RedundantItemZones.of(List.of(
                new CardWidget(20, 30, 16, 16, "tank", new Interaction(EntryKind.FLUID, "minecraft:water")),
                new CardWidget(60, 30, 16, 16, "input", new Interaction(EntryKind.ITEM, "minecraft:stone"))));

        assertFalse(RedundantItemZones.contains(zones, 28, 38));
        assertTrue(RedundantItemZones.contains(zones, 68, 38));
    }
}
