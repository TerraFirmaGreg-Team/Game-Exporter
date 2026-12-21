package team.terrafirmagreg.exporter.data.recipe.capture;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ItemRenderSuppressionTest {

    @AfterEach
    void resetDepth() {
        ItemRenderSuppression.reset();
    }

    @Test
    void fallbackCaptureUsesGlobalSuppressionSentinel() {
        assertTrue(ItemRenderSuppression.suppresses(null, 0, 0));
        assertTrue(ItemRenderSuppression.suppresses(null, 500, 500));
        assertFalse(ItemRenderSuppression.suppresses(List.of(), 0, 0));
    }

    @Test
    void nestedRenderInsideAllowedParentSkipsZoneRecheck() {
        List<RedundantItemZones.Zone> zones = List.of(new RedundantItemZones.Zone(0, 0, 20, 20));

        assertTrue(ItemRenderSuppression.enterAt(zones, 100, 100));
        assertTrue(ItemRenderSuppression.enterAt(zones, 8, 8));
        assertFalse(ItemRenderSuppression.suppressDirectAt(zones, 8, 8));
        ItemRenderSuppression.exit();
        ItemRenderSuppression.exit();

        assertFalse(ItemRenderSuppression.nested());
        assertFalse(ItemRenderSuppression.enterAt(zones, 8, 8));
        assertFalse(ItemRenderSuppression.nested());
        assertTrue(ItemRenderSuppression.suppressDirectAt(zones, 8, 8));
    }

    @Test
    void exceptionDepthIsResetAtWidgetBoundary() {
        assertTrue(ItemRenderSuppression.enterAt(List.of(), 100, 100));
        try {
            throw new IllegalStateException("render failure");
        } catch (IllegalStateException ignored) {
        }

        assertTrue(ItemRenderSuppression.nested());
        ItemRenderSuppression.reset();

        assertFalse(ItemRenderSuppression.nested());
    }
}
