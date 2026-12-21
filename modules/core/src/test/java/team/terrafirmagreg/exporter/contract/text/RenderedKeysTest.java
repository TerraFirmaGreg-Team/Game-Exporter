package team.terrafirmagreg.exporter.contract.text;

import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

class RenderedKeysTest {

    @Test
    void resolvesFormattedValueToKey() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "tfg.tooltip.recipe_condition.oxygenated.true",
                "§bIn Oxygenated Environment",
                "tfg.tooltip.recipe_condition.oxygenated.false",
                "§5In De-oxygenated Environment"));

        assertEquals("tfg.tooltip.recipe_condition.oxygenated.true", keys.keyFor("§bIn Oxygenated Environment"));
        assertEquals("tfg.tooltip.recipe_condition.oxygenated.false", keys.keyFor("In De-oxygenated Environment"));
    }

    @Test
    void ambiguityDropsValue() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "first.key", "Same Rendered Text",
                "second.key", "Same Rendered Text",
                "third.key", "Other Text"));

        assertNull(keys.keyFor("Same Rendered Text"));
        assertEquals("third.key", keys.keyFor("Other Text"));
    }

    @Test
    void normalizationMatchesStyleAndPadding() {
        RenderedKeys keys = RenderedKeys.of(Map.of("key.item", "§x§f§f§0§0§0§0Styled §lValue"));

        assertEquals("key.item", keys.keyFor("  Styled Value  "));
        assertEquals("key.item", keys.keyFor("§rStyled Value"));
    }

    @Test
    void unknownAndEmptyReturnNull() {
        RenderedKeys keys = RenderedKeys.of(Map.of("key.item", "Value"));

        assertNull(keys.keyFor("Something Else"));
        assertNull(keys.keyFor(null));
        assertNull(keys.keyFor("   "));
        assertNull(RenderedKeys.of(Map.of()).keyFor("Value"));
        assertNull(RenderedKeys.of(null).keyFor("Value"));
        assertNull(keys.translationFor("Something Else"));
        assertNull(keys.translationFor(null));
    }

    @Test
    void exactMatchWinsBeforeTemplateMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "exact.temperature", "Temp: 1,000 K",
                "test.recipe.temperature", "Temp: %s"));

        DumpText node = keys.translationFor("Temp: 1,000 K");

        assertNotNull(node);
        assertEquals("exact.temperature", node.translate());
        assertNull(node.with());
    }

    @Test
    void templateMatchReverseResolvesArgument() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "test.recipe.coil_tier", "Coil: %s",
                "test.material.cupronickel", "Cupronickel"));

        assertTranslation(
                keys, "Coil: Cupronickel", "test.recipe.coil_tier", "Cupronickel", "test.material.cupronickel");
    }

    @Test
    void templateMatchKeepsUnresolvedArgumentAsText() {
        RenderedKeys keys = RenderedKeys.of(Map.of("test.recipe.temperature", "Temp: %s"));

        assertTranslation(keys, "Temp: 1,000 K", "test.recipe.temperature", "1,000 K", null);
    }

    @Test
    void shortArgumentsDoNotReverseResolve() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "test.recipe.tier", "Tier: %s",
                "test.voltage.hv", "HV",
                "test.material.cupronickel", "Cupronickel"));

        assertTranslation(keys, "Tier: HV", "test.recipe.tier", "HV", null);
        assertTranslation(keys, "Tier: Cupronickel", "test.recipe.tier", "Cupronickel", "test.material.cupronickel");
    }

    @Test
    void templateMatchSupportsEscapedPercentAndNumericConversions() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "test.progress", "Progress: %s%% complete",
                "test.amount", "Amount: %d units",
                "test.ratio", "Ratio: %.2f units"));

        assertTranslation(keys, "Progress: 50% complete", "test.progress", "50", null);
        assertTranslation(keys, "Amount: 1,000 units", "test.amount", "1,000", null);
        assertTranslation(keys, "Ratio: 1.25 units", "test.ratio", "1.25", null);
    }

    @Test
    void templateMatchReordersPositionalArguments() {
        RenderedKeys keys = RenderedKeys.of(Map.of("test.positional", "Values: %2$s / %1$s"));

        DumpText node = keys.translationFor("Values: second / first");

        assertNotNull(node);
        assertEquals("test.positional", node.translate());
        assertNotNull(node.with());
        assertEquals(2, node.with().size());
        assertEquals("first", node.with().get(0).text());
        assertEquals("second", node.with().get(1).text());
    }

    @Test
    void duplicateTemplatesAreAmbiguous() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "first.tier", "Tier: %s",
                "second.tier", "Tier: %s"));

        assertNull(keys.translationFor("Tier: HV"));
    }

    @Test
    void mostSpecificTemplateWins() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "tier.generic", "Tier: %s",
                "tier.exclaimed", "Tier: %s!"));

        assertTranslation(keys, "Tier: HV!", "tier.exclaimed", "HV", null);
    }

    @Test
    void shortTemplatesDoNotMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "short.anything", "%s",
                "short.prefixed", "x%s",
                "test.recipe.coil_tier", "Coil: %s"));

        assertNull(keys.translationFor("anything"));
        assertNull(keys.translationFor("xanything"));
        assertTranslation(keys, "Coil: Cupronickel", "test.recipe.coil_tier", "Cupronickel", null);
    }

    @Test
    void literalTokensAdjacentToArgumentsStillMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "prefix.adjacent", "abcdef%s",
                "suffix.adjacent", "%sabcdef"));

        assertTranslation(keys, "abcdefvalue", "prefix.adjacent", "value", null);
        assertTranslation(keys, "valueabcdef", "suffix.adjacent", "value", null);
    }

    @Test
    void ambiguousArgumentReverseLookupStaysText() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "test.recipe.coil_tier", "Coil: %s",
                "first.material", "Cupronickel",
                "second.material", "Cupronickel"));

        assertTranslation(keys, "Coil: Cupronickel", "test.recipe.coil_tier", "Cupronickel", null);
    }

    @Test
    void argumentReverseLookupIgnoresTemplateValues() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "outer.template", "Outer: %s",
                "nested.template", "Tier %s"));

        assertTranslation(keys, "Outer: Tier %s", "outer.template", "Tier %s", null);
    }

    @Test
    void gappedPositionalIndexesDoNotMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of("test.gapped", "Value: %2$s"));

        assertNull(keys.translationFor("Value: second"));
    }

    @Test
    void disagreeingDuplicateCapturesDoNotMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of("test.repeat", "Repeat: %1$s / %1$s"));

        assertTranslation(keys, "Repeat: same / same", "test.repeat", "same", null);
        assertNull(keys.translationFor("Repeat: first / second"));
    }

    @Test
    void relativeIndexesReusePreviousArgument() {
        RenderedKeys keys = RenderedKeys.of(Map.of("test.relative", "Repeat: %s %<s"));

        assertTranslation(keys, "Repeat: same same", "test.relative", "same", null);
        assertNull(keys.translationFor("Repeat: first second"));
    }

    @Test
    void regexMetacharactersAndUnicodeLiteralsMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "test.regex_literal", "Literal . * + ? [ ] ( ): %s",
                "test.unicode_literal", "Éénivåö: %s"));

        assertTranslation(keys, "Literal . * + ? [ ] ( ): value", "test.regex_literal", "value", null);
        assertTranslation(keys, "Éénivåö: ☃", "test.unicode_literal", "☃", null);
    }

    @Test
    void recipeCardExamplesFollowTemplateRecovery() {
        RenderedKeys keys = RenderedKeys.of(Map.ofEntries(
                entry("test.recipe.temperature", "Temp: %s"),
                entry("test.recipe.coil_tier", "Coil: %s"),
                entry("test.material.cupronickel", "Cupronickel"),
                entry("test.recipe.byproduct_tier", "Byproducts from %s§r+"),
                entry("recipe.condition.adjacent_fluid.tooltip", "Fluid blocks around"),
                entry("test.fluid.sea_water", "Sea Water"),
                entry("test.jei.recipe_tier", "Recipe Tier: "),
                entry("test.jei.byproducts", "Byproducts from §6HS§r+"),
                entry("test.recipe.cleanroom", "Requires %s"),
                entry("test.recipe.cleanroom.display_name", "Cleanroom"),
                entry("test.block.cleanroom", "Cleanroom"),
                entry("test.recipe.computation_per_tick", "Min. Computation: %s CWU/t")));

        assertTranslation(keys, "Temp: 1,000 K", "test.recipe.temperature", "1,000 K", null);
        assertTranslation(
                keys, "Coil: Cupronickel", "test.recipe.coil_tier", "Cupronickel", "test.material.cupronickel");
        assertTranslation(keys, "Byproducts from §6HV§r+", "test.recipe.byproduct_tier", "HV", null);
        assertNull(keys.translationFor("Fluid blocks around Sea Water"));
        assertNull(keys.translationFor("Recipe Tier: L5"));
        DumpText hardcoded = keys.translationFor("Byproducts from §6HS§r+");
        assertNotNull(hardcoded);
        assertEquals("test.jei.byproducts", hardcoded.translate());
        assertNull(hardcoded.with());
        assertTranslation(keys, "Requires Cleanroom", "test.recipe.cleanroom", "Cleanroom", null);
        assertTranslation(keys, "Min. Computation: 32 CWU/t", "test.recipe.computation_per_tick", "32", null);
    }

    @Test
    void invalidPrintfTokensDoNotBecomeTemplates() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "test.natural_percent", "100% sure: %s",
                "test.invalid_precision", "Value: %.2d",
                "test.invalid_string_flag", "Text: %+s"));

        assertNull(keys.translationFor("100% sure: x"));
        assertNull(keys.translationFor("Value: 12"));
        assertNull(keys.translationFor("Text: value"));
        DumpText exact = keys.translationFor("100% sure: %s");
        assertNotNull(exact);
        assertEquals("test.natural_percent", exact.translate());
        assertNull(exact.with());
    }

    @Test
    void euToStartAdjacentCapturesAreRejectedAsAmbiguous() {
        RenderedKeys keys = RenderedKeys.of(Map.of("recipe.condition.eu_to_start.tooltip", "EU to Start: %d%s"));

        assertNull(keys.translationFor("EU to Start: 12x"));
        assertNull(keys.translationFor("EU to Start: 1234"));
    }

    @Test
    void ambiguousAdjacentCapturesDoNotMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "test.adjacent_strings", "Values: %s%s",
                "test.adjacent_numbers", "Values: %d%f",
                "test.adjacent_string_number", "Values: %s%d",
                "test.adjacent_number_string", "Values: %d%s"));

        assertNull(keys.translationFor("Values: ambiguous"));
        assertNull(keys.translationFor("Values: 123.5"));
        assertNull(keys.translationFor("Values: x12"));
        assertNull(keys.translationFor("Values: 12x"));
    }

    @Test
    void fixedWidthAdjacentCapturesStillMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of("test.adjacent_character", "Grade: %c%s"));

        DumpText node = keys.translationFor("Grade: Ax");

        assertNotNull(node);
        assertEquals("test.adjacent_character", node.translate());
        assertNotNull(node.with());
        assertEquals(2, node.with().size());
        assertEquals("A", node.with().get(0).text());
        assertEquals("x", node.with().get(1).text());
    }

    @Test
    void validPrintfFlagsStillMatch() {
        RenderedKeys keys = RenderedKeys.of(Map.of(
                "test.grouped_amount", "Amount: %,d units",
                "test.padded_value", "Value: %2$s %1$05.2f"));

        assertTranslation(keys, "Amount: 1,000 units", "test.grouped_amount", "1,000", null);
        DumpText node = keys.translationFor("Value: text 01.25");
        assertNotNull(node);
        assertEquals("test.padded_value", node.translate());
        assertNotNull(node.with());
        assertEquals(2, node.with().size());
        assertEquals("01.25", node.with().get(0).text());
        assertEquals("text", node.with().get(1).text());
    }

    private static void assertTranslation(
            RenderedKeys keys, String rendered, String key, String argumentText, String argumentKey) {
        DumpText node = keys.translationFor(rendered);
        assertNotNull(node);
        assertEquals(key, node.translate());
        assertNotNull(node.with());
        assertEquals(1, node.with().size());
        DumpText argument = node.with().getFirst();
        if (argumentKey == null) {
            assertEquals(argumentText, argument.text());
            assertNull(argument.translate());
        } else {
            assertEquals(argumentKey, argument.translate());
            assertNull(argument.text());
        }
    }
}
