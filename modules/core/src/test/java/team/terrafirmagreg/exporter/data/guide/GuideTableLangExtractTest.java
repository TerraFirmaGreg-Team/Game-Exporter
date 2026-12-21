package team.terrafirmagreg.exporter.data.guide;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.contract.text.LangExtractor;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.dump.io.DumpWriter;
import tools.jackson.databind.JsonNode;

class GuideTableLangExtractTest {

    private static final String EXPLICIT_KEY =
            "guide.tfg.field_guide.entries.game_mechanics.pets.pages.wolf_variant_locations.strings.0.text";

    private static final String ENTRY = """
            {
              "name": "Pets",
              "category": "tfg:game_mechanics",
              "icon": "species:wicked_treat",
              "pages": [
                {
                  "type": "tfg:table",
                  "anchor": "wolf_variant_locations",
                  "title": "%s",
                  "strings": [
                    {"text": "%s", "bold": true},
                    {"text": "Arctic, Subarctic (Forests)"},
                    {"text": ""}
                  ],
                  "legend": [
                    {"text": "Only in cold climates", "color": "0x3366cc"}
                  ],
                  "columns": 1
                }
              ]
            }
            """.formatted("{" + EXPLICIT_KEY + ".title}", EXPLICIT_KEY);

    private static final String ENTRY_DE = """
            {
              "name": "Haustiere",
              "category": "tfg:game_mechanics",
              "pages": [
                {
                  "type": "tfg:table",
                  "anchor": "wolf_variant_locations",
                  "title": "Wolfsvarianten",
                  "strings": [
                    {"text": "%s", "bold": true},
                    {"text": "Arktis, Subarktis (Waelder)"},
                    {"text": ""}
                  ],
                  "legend": [
                    {"text": "Nur in kalten Klimazonen", "color": "0x3366cc"}
                  ],
                  "columns": 1
                }
              ]
            }
            """.formatted(EXPLICIT_KEY);

    private static Map<String, byte[]> files() {
        return Map.of(
                "en_us/entries/game_mechanics/pets.json", ENTRY.getBytes(StandardCharsets.UTF_8),
                "de_de/entries/game_mechanics/pets.json", ENTRY_DE.getBytes(StandardCharsets.UTF_8));
    }

    private static JsonNode tablePage(Map<String, byte[]> out) throws Exception {
        JsonNode entries =
                DumpJson.readTree(new String(out.get("entries/game_mechanics.json"), StandardCharsets.UTF_8));
        JsonNode entry = entries.get("game_mechanics/pets");
        assertNotNull(entry, entries::toString);
        return entry.get("pages").get(0);
    }

    private static JsonNode cellText(JsonNode page, int cell) {
        return page.get("strings").get(cell).get("texts").get(0);
    }

    @Test
    void explicitKeysInTableCellsBecomeMarkers() throws Exception {
        LangExtractor extractor = new LangExtractor(lang -> Set.of(EXPLICIT_KEY, EXPLICIT_KEY + ".title"));
        Map<String, byte[]> out = GuideNormalize.shapeBook(
                "tfg", "field_guide", files(), extractor, List.of("en_us", "de_de"), DumpWriter.COMPACT);
        JsonNode page = tablePage(out);
        assertEquals("{" + EXPLICIT_KEY + "}", cellText(page, 0).asString());
    }

    @Test
    void literalCellTextIsExtractedWithPeerAbsorption() throws Exception {
        LangExtractor extractor = new LangExtractor(lang -> Set.of(EXPLICIT_KEY, EXPLICIT_KEY + ".title"));
        Map<String, byte[]> out = GuideNormalize.shapeBook(
                "tfg", "field_guide", files(), extractor, List.of("en_us", "de_de"), DumpWriter.COMPACT);
        JsonNode page = tablePage(out);
        String wrapped = cellText(page, 1).asString();
        assertTrue(wrapped.startsWith("{") && wrapped.endsWith("}"), wrapped);
        String key = wrapped.substring(1, wrapped.length() - 1);
        assertEquals(
                "guide.tfg.field_guide.entry.game_mechanics.pets.pages.wolf_variant_locations.strings.1.texts.0", key);
        Map<String, String> en = extractor.generated().get("en_us");
        assertEquals("Arctic, Subarctic (Forests)", en.get(key));
        Map<String, String> de = extractor.generated().get("de_de");
        assertEquals("Arktis, Subarktis (Waelder)", de.get(key));
    }

    @Test
    void legendTextIsExtracted() throws Exception {
        LangExtractor extractor = new LangExtractor(lang -> Set.of(EXPLICIT_KEY, EXPLICIT_KEY + ".title"));
        Map<String, byte[]> out = GuideNormalize.shapeBook(
                "tfg", "field_guide", files(), extractor, List.of("en_us", "de_de"), DumpWriter.COMPACT);
        JsonNode page = tablePage(out);
        JsonNode legendText = page.get("legend").get(0).get("texts").get(0);
        assertNotNull(legendText, () -> page.get("legend").get(0).toString());
        String wrapped = legendText.asString();
        assertTrue(wrapped.startsWith("{"), wrapped);
        String key = wrapped.substring(1, wrapped.length() - 1);
        assertEquals(
                "guide.tfg.field_guide.entry.game_mechanics.pets.pages.wolf_variant_locations.legend.0.texts.0", key);
        assertEquals(
                "Nur in kalten Klimazonen", extractor.generated().get("de_de").get(key));
    }

    @Test
    void structuralFieldsAreNotExtracted() throws Exception {
        LangExtractor extractor = new LangExtractor(lang -> Set.of(EXPLICIT_KEY, EXPLICIT_KEY + ".title"));
        Map<String, byte[]> out = GuideNormalize.shapeBook(
                "tfg", "field_guide", files(), extractor, List.of("en_us", "de_de"), DumpWriter.COMPACT);
        JsonNode page = tablePage(out);
        assertEquals("table", page.get("type").asString().replace("tfg:", ""));
        assertEquals("wolf_variant_locations", page.get("anchor").asString());
        assertTrue(page.get("columns").isNumber() || page.get("columns").isIntegralNumber());
        assertEquals("0x3366cc", page.get("legend").get(0).get("color").asString());
    }
}
