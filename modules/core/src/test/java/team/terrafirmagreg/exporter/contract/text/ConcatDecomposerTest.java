package team.terrafirmagreg.exporter.contract.text;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConcatDecomposerTest {

    private final ConcatDecomposer decomposer = new ConcatDecomposer();

    @Test
    void prefixSuffixWithLiteralSeparator() {
        List<ConcatJournal.Entry> journal = journal(
                entry("recipe.condition.adjacent_fluid.tooltip", "Fluid blocks around"),
                entry("test.fluid.sea_water", "Sea Water"));

        ConcatDecomposition result = decomposer.decompose(journal, "Fluid blocks around Sea Water");

        assertNotNull(result);
        assertParts(result, "K:recipe.condition.adjacent_fluid.tooltip", "T: ", "K:test.fluid.sea_water");
    }

    @Test
    void singlePrefixTileWithDynamicSuffix() {
        List<ConcatJournal.Entry> journal = journal(entry("test.jei.recipe_tier", "Recipe Tier: "));

        ConcatDecomposition result = decomposer.decompose(journal, "Recipe Tier: L5");

        assertNotNull(result);
        assertParts(result, "K:test.jei.recipe_tier", "T:L5");
    }

    @Test
    void adjacentTilesWithoutSeparator() {
        List<ConcatJournal.Entry> journal =
                journal(entry("test.prefix", "Requires cleanroom"), entry("test.suffix", "of sterile grade"));

        ConcatDecomposition result = decomposer.decompose(journal, "Requires cleanroomof sterile grade");

        assertNotNull(result);
        assertParts(result, "K:test.prefix", "K:test.suffix");
    }

    @Test
    void infixDynamicContentBetweenTiles() {
        List<ConcatJournal.Entry> journal =
                journal(entry("test.usage.prefix", "Use the hammer on"), entry("test.usage.suffix", "to shape it"));

        ConcatDecomposition result = decomposer.decompose(journal, "Use the hammer on copper ingot to shape it");

        assertNotNull(result);
        assertParts(result, "K:test.usage.prefix", "T: copper ingot ", "K:test.usage.suffix");
    }

    @Test
    void unrelatedJournalNoiseDoesNotMatch() {
        List<ConcatJournal.Entry> journal = journal(
                entry("test.noise.one", "Energy consumption"),
                entry("test.noise.two", "Voltage requirement"),
                entry("test.target.prefix", "Recipe Tier: "));

        ConcatDecomposition result = decomposer.decompose(journal, "Recipe Tier: HV");

        assertNotNull(result);
        assertParts(result, "K:test.target.prefix", "T:HV");
    }

    @Test
    void shortValuesNeverTile() {
        List<ConcatJournal.Entry> journal = journal(entry("test.tiny", "in"));

        assertNull(decomposer.decompose(journal, "inverter"));
    }

    @Test
    void shortSingleTileIsRejected() {
        List<ConcatJournal.Entry> journal = journal(entry("test.short", "Tier"));

        assertNull(decomposer.decompose(journal, "Tiers of power"));
    }

    @Test
    void exactCoverageWithoutGapsIsNotConcatenation() {
        List<ConcatJournal.Entry> journal = journal(entry("test.exact", "Fluid blocks around"));

        assertNull(decomposer.decompose(journal, "Fluid blocks around"));
    }

    @Test
    void journalOrderMismatchIsRejected() {
        List<ConcatJournal.Entry> journal = journal(entry("test.world", "World"), entry("test.hello", "Hello"));

        assertNull(decomposer.decompose(journal, "HelloWorld"));
    }

    @Test
    void journalOrderMatchIsAccepted() {
        List<ConcatJournal.Entry> journal = journal(entry("test.hello", "Hello"), entry("test.world", "World"));

        ConcatDecomposition result = decomposer.decompose(journal, "HelloWorld");

        assertNotNull(result);
        assertParts(result, "K:test.hello", "K:test.world");
    }

    @Test
    void repeatedKeyResolutionCanTileTwice() {
        List<ConcatJournal.Entry> journal = journal(entry("test.token", "copper"), entry("test.token", "copper"));

        ConcatDecomposition result = decomposer.decompose(journal, "copper and copper");

        assertNotNull(result);
        assertParts(result, "K:test.token", "T: and ", "K:test.token");
    }

    @Test
    void singleResolutionCannotTileTwice() {
        List<ConcatJournal.Entry> journal = journal(entry("test.token", "copper"));

        assertNull(decomposer.decompose(journal, "copper and copper"));
    }

    @Test
    void ambiguousTileValueFallsBackToLiteralGap() {
        List<ConcatJournal.Entry> journal = journal(
                entry("test.first", "Sea Water"),
                entry("test.second", "Sea Water"),
                entry("test.prefix", "Fluid blocks around"));

        ConcatDecomposition result = decomposer.decompose(journal, "Fluid blocks around Sea Water");

        assertNotNull(result);
        assertParts(result, "K:test.prefix", "T: Sea Water");
    }

    @Test
    void maximalCoverageWinsOverDegenerateTiling() {
        List<ConcatJournal.Entry> journal = journal(entry("test.onetwo", "onetwo"), entry("test.two", "two"));

        ConcatDecomposition result = decomposer.decompose(journal, "onetwotwo");

        assertNotNull(result);
        assertParts(result, "K:test.onetwo", "K:test.two");
    }

    @Test
    void incomparableTilingsAreRejectedAsAmbiguous() {
        List<ConcatJournal.Entry> journal = journal(entry("test.token", "abcdef"));

        assertNull(decomposer.decompose(journal, "xabcdefyabcdefz"));
    }

    @Test
    void equalCoverageDivergentTilingsAreRejected() {
        List<ConcatJournal.Entry> journal =
                journal(entry("test.whole", "alphabeta"), entry("test.left", "alpha"), entry("test.right", "beta"));

        assertNull(decomposer.decompose(journal, "alphabetaX"));
    }

    @Test
    void parametricValuesNeverTile() {
        List<ConcatJournal.Entry> journal = journal(entry("test.template", "Coil: %s"));

        assertNull(decomposer.decompose(journal, "Coil: %s plus literal tail"));
    }

    @Test
    void oversizedGapIsRejected() {
        List<ConcatJournal.Entry> journal = journal(entry("test.prefix", "Recipe Tier: "));

        assertNull(decomposer.decompose(journal, "Recipe Tier: a rather long dynamic token that no rule allows"));
    }

    @Test
    void emptyAndNullInputsAreRejected() {
        List<ConcatJournal.Entry> journal = journal(entry("test.prefix", "Recipe Tier: "));

        assertNull(decomposer.decompose(journal, ""));
        assertNull(decomposer.decompose(journal, null));
        assertNull(decomposer.decompose(List.of(), "Recipe Tier: L5"));
        assertNull(decomposer.decompose(null, "Recipe Tier: L5"));
    }

    @Test
    void formatCodesSurviveInsideParts() {
        List<ConcatJournal.Entry> journal = journal(
                entry("test.condition.oxygenated", "§bIn Oxygenated Environment"),
                entry("test.condition.level", "§5high"));

        ConcatDecomposition result = decomposer.decompose(journal, "§bIn Oxygenated Environment §5high");

        assertNotNull(result);
        assertParts(result, "K:test.condition.oxygenated", "T: ", "K:test.condition.level");
    }

    @Test
    void leadingLiteralGapIsEmitted() {
        List<ConcatJournal.Entry> journal =
                journal(entry("test.machine.hull", "Machine Hull"), entry("test.suffix.marker", "required here"));

        ConcatDecomposition result = decomposer.decompose(journal, "T3 Machine Hull required here");

        assertNotNull(result);
        assertParts(result, "T:T3 ", "K:test.machine.hull", "T: ", "K:test.suffix.marker");
    }

    @Test
    void dumpTextEmissionComposesBaseAndExtra() {
        List<ConcatJournal.Entry> journal = journal(
                entry("recipe.condition.adjacent_fluid.tooltip", "Fluid blocks around"),
                entry("test.fluid.sea_water", "Sea Water"));

        ConcatDecomposition result = decomposer.decompose(journal, "Fluid blocks around Sea Water");

        assertNotNull(result);
        DumpText node = result.toDumpText();
        assertNotNull(node);
        assertEquals("recipe.condition.adjacent_fluid.tooltip", node.translate());
        assertNull(node.with());
        assertNotNull(node.extra());
        assertEquals(2, node.extra().size());
        assertEquals(" ", node.extra().get(0).text());
        assertEquals("test.fluid.sea_water", node.extra().get(1).translate());
    }

    @Test
    void dumpTextEmissionWithLeadingLiteral() {
        List<ConcatJournal.Entry> journal = journal(entry("test.jei.recipe_tier", "Recipe Tier: "));

        ConcatDecomposition result = decomposer.decompose(journal, "Recipe Tier: L5");

        assertNotNull(result);
        DumpText node = result.toDumpText();
        assertNotNull(node);
        assertEquals("test.jei.recipe_tier", node.translate());
        assertNotNull(node.extra());
        assertEquals(1, node.extra().size());
        assertEquals("L5", node.extra().getFirst().text());
    }

    @Test
    void collisionChainValuesStayRejectedWithoutJournalEvidence() {
        List<ConcatJournal.Entry> journal = journal(
                entry("test.unrelated.one", "Completely different"), entry("test.unrelated.two", "Nothing in common"));

        assertNull(decomposer.decompose(journal, "Fluid blocks around Sea Water"));
        assertNull(decomposer.decompose(journal, "Recipe Tier: L5"));
    }

    @Test
    void coveredFloorRejectsTinyMultitileChains() {
        List<ConcatJournal.Entry> journal = journal(entry("test.ab", "ab"), entry("test.cd", "cd"));

        assertNull(decomposer.decompose(journal, "abcd"));
    }

    @Test
    void customRulesCanRelaxCoveredFloor() {
        ConcatDecomposer relaxed = new ConcatDecomposer(new ConcatDecomposer.Rules(2, 6, 32, 3, 512));
        List<ConcatJournal.Entry> journal = journal(entry("test.ab", "ab"), entry("test.cd", "cd"));

        ConcatDecomposition result = relaxed.decompose(journal, "abcd");

        assertNotNull(result);
        assertParts(result, "K:test.ab", "K:test.cd");
    }

    private static ConcatJournal.Entry entry(String key, String value) {
        return new ConcatJournal.Entry(0, 0, key, value);
    }

    private static List<ConcatJournal.Entry> journal(ConcatJournal.Entry... entries) {
        List<ConcatJournal.Entry> out = new ArrayList<>();
        long sequence = 1;
        for (ConcatJournal.Entry entry : entries) {
            out.add(new ConcatJournal.Entry(sequence++, 0, entry.key(), entry.value()));
        }
        return out;
    }

    private static void assertParts(ConcatDecomposition result, String... expected) {
        List<String> actual = new ArrayList<>();
        for (ConcatDecomposition.Part part : result.parts()) {
            actual.add(part.key() != null ? "K:" + part.key() : "T:" + part.text());
        }
        assertEquals(List.of(expected), actual);
    }
}
