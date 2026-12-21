package team.terrafirmagreg.exporter.contract.text;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ConcatRecoveryTest {

    @AfterEach
    void resetRules() {
        ConcatRecovery.configure(ConcatOptions.DEFAULT);
    }

    @Test
    void concatRecoversAfterPrimaryMissInsideWindow() {
        try (ConcatRecovery.Session _ = ConcatRecovery.activate();
                ConcatRecovery.Context _ = ConcatRecovery.open()) {
            ConcatRecovery.record("test.recipe_tier", "Recipe Tier: ");

            DumpText recovered = ConcatRecovery.recover("Recipe Tier: L5", () -> null);

            assertNotNull(recovered);
            assertEquals("test.recipe_tier", recovered.translate());
            assertNull(recovered.with());
            assertNotNull(recovered.extra());
            assertEquals(1, recovered.extra().size());
            assertEquals("L5", recovered.extra().getFirst().text());
        }
    }

    @Test
    void primaryMatchWinsBeforeConcat() {
        try (ConcatRecovery.Session _ = ConcatRecovery.activate();
                ConcatRecovery.Context _ = ConcatRecovery.open()) {
            ConcatRecovery.record("test.recipe_tier", "Recipe Tier: ");
            RenderedKeys keys = RenderedKeys.of(Map.of("test.primary", "Recipe Tier: L5"));

            DumpText recovered =
                    ConcatRecovery.recover("Recipe Tier: L5", () -> keys.translationFor("Recipe Tier: L5"));

            assertNotNull(recovered);
            assertEquals("test.primary", recovered.translate());
        }
    }

    @Test
    void closedContextSkipsConcat() {
        try (ConcatRecovery.Session _ = ConcatRecovery.activate()) {
            ConcatRecovery.Context context = ConcatRecovery.open();
            ConcatRecovery.record("test.recipe_tier", "Recipe Tier: ");
            context.close();

            assertNull(ConcatRecovery.recover("Recipe Tier: L5", () -> null));
        }
    }

    @Test
    void inactiveCaptureDoesNotRecord() {
        long before = ConcatRecovery.mark();

        ConcatRecovery.record("test.recipe_tier", "Recipe Tier: ");

        assertEquals(before, ConcatRecovery.mark());
        try (ConcatRecovery.Context _ = ConcatRecovery.open()) {
            assertNull(ConcatRecovery.recover("Recipe Tier: L5", () -> null));
        }
    }

    @Test
    void windowSnapshotStartsAtOpen() {
        try (ConcatRecovery.Session _ = ConcatRecovery.activate();
                ConcatRecovery.Context outer = ConcatRecovery.open()) {
            ConcatRecovery.record("test.outer", "Outer prefix");
            ConcatRecovery.Context inner = ConcatRecovery.open();
            ConcatRecovery.record("test.inner", "Inner prefix");

            assertEquals(1, inner.snapshot().size());
            assertEquals("test.inner", inner.snapshot().getFirst().key());
            assertEquals(2, outer.snapshot().size());
            assertEquals("test.outer", outer.snapshot().getFirst().key());
            inner.close();

            assertSame(outer, ConcatRecovery.current());
        }
    }

    @Test
    void reopenedWindowIncludesEntriesSinceOriginalMark() {
        try (ConcatRecovery.Session _ = ConcatRecovery.activate()) {
            long from = ConcatRecovery.mark();
            ConcatRecovery.record("test.recipe_tier", "Recipe Tier: ");

            try (ConcatRecovery.Context _ = ConcatRecovery.openAt(from)) {
                DumpText recovered = ConcatRecovery.recover("Recipe Tier: L5", () -> null);

                assertNotNull(recovered);
                assertEquals("test.recipe_tier", recovered.translate());
            }
        }
    }

    @Test
    void configuredRulesReachDecomposer() {
        ConcatRecovery.configure(new ConcatDecomposer.Rules(2, 6, 32, 3, 512));
        try (ConcatRecovery.Session _ = ConcatRecovery.activate();
                ConcatRecovery.Context _ = ConcatRecovery.open()) {
            ConcatRecovery.record("test.ab", "ab");
            ConcatRecovery.record("test.cd", "cd");

            DumpText recovered = ConcatRecovery.recover("abcd", () -> null);

            assertNotNull(recovered);
            assertEquals("test.ab", recovered.translate());
            assertEquals("test.cd", recovered.extra().getFirst().translate());
        }
    }

    @Test
    void configuredJournalCapacityAppliesAndCountsEvictions() {
        ConcatRecovery.configure(new ConcatOptions(ConcatDecomposer.DEFAULT_RULES, 64));
        try (ConcatRecovery.Session _ = ConcatRecovery.activate();
                ConcatRecovery.Context _ = ConcatRecovery.open()) {
            for (int i = 0; i < 70; i++) {
                ConcatRecovery.record("test.key" + i, "value" + i);
            }

            assertEquals(64, ConcatRecovery.journalCapacity());
            assertEquals(6, ConcatRecovery.journalEvictions());
        }
    }

    @Test
    void resolvedModFallbackIsJournaled() {
        try (ConcatRecovery.Session _ = ConcatRecovery.activate();
                ConcatRecovery.Context context = ConcatRecovery.open()) {
            ConcatRecovery.recordTranslation("test.mod_fallback", "Mod fallback", "Translated prefix");

            assertEquals(1, context.snapshot().size());
            assertEquals("test.mod_fallback", context.snapshot().getFirst().key());
            assertEquals("Translated prefix", context.snapshot().getFirst().value());
        }
    }

    @Test
    void unresolvedFallbackAndPassthroughAreNotJournaled() {
        try (ConcatRecovery.Session _ = ConcatRecovery.activate();
                ConcatRecovery.Context context = ConcatRecovery.open()) {
            ConcatRecovery.recordTranslation("test.mod_fallback", "Mod fallback", "Mod fallback");
            ConcatRecovery.recordTranslation("test.passthrough", "Mod fallback", "test.passthrough");
            ConcatRecovery.recordTranslation("test.self", "test.self", "test.self");

            assertTrue(context.snapshot().isEmpty());
        }
    }
}
