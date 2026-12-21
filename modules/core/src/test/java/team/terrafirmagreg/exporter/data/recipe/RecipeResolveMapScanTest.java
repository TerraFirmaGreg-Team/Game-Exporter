package team.terrafirmagreg.exporter.data.recipe;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.contract.dto.recipe.PreparedRecipeRow;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.dump.io.NdjsonScan;
import team.terrafirmagreg.exporter.dump.io.NdjsonWriter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class RecipeResolveMapScanTest {

    private static PreparedRecipeRow row(String id, String category, String bucket, Integer w, Integer h) {
        return new PreparedRecipeRow(id, category, bucket, 1, List.of(), List.of(), null, w, h);
    }

    private static List<ObjectNode> readLines(byte[] bytes) throws IOException {
        String text = new String(bytes, StandardCharsets.UTF_8);
        String[] lines = text.split("\n", -1);
        List<ObjectNode> out = new ArrayList<>();
        for (int i = 0; i < lines.length - 1; i++) {
            out.add((ObjectNode) DumpJson.readTree(lines[i]));
        }
        return out;
    }

    @Test
    void scanProducesEnvelopeMetadataAndResolveRowObjects() {
        Map<String, List<PreparedRecipeRow>> locations = new LinkedHashMap<>();
        locations.put("alpha:z", List.of(row("alpha:z", "craft:z", "data/z/recipes/craft/z/blocks/0.json", 20, 10)));
        locations.put("alpha:a", List.of(row("alpha:a", "craft:a", "data/z/recipes/craft/a/blocks/1.json", null, 30)));

        NdjsonScan<List<PreparedRecipeRow>> scan = RecipeResolveMap.scan(locations.entrySet());

        assertEquals(
                List.of("data/z/recipes/craft/z/blocks/0.json", "data/z/recipes/craft/a/blocks/1.json"),
                scan.metadata()
                        .get(RecipeResolveMap.BUCKETS)
                        .valueStream()
                        .map(JsonNode::asString)
                        .toList());
        assertEquals(
                List.of("craft:z", "craft:a"),
                scan.metadata()
                        .get(RecipeResolveMap.CATEGORIES)
                        .valueStream()
                        .map(JsonNode::asString)
                        .toList());
        ObjectNode transformed = scan.rowTransform().apply("alpha:z", locations.get("alpha:z"));
        JsonNode cells = transformed.get(RecipeResolveMap.ROWS_FIELD).get(0);
        assertEquals(0, cells.get(0).asInt());
        assertEquals(0, cells.get(1).asInt());
        assertEquals(20, cells.get(2).asInt());
        assertEquals(10, cells.get(3).asInt());
        assertNull(transformed.get("id"), "row identity is injected by the writer");
    }

    @Test
    void writerCompositionSortsRowsBeforeScanningAndWriting() throws Exception {
        Map<String, List<PreparedRecipeRow>> locations = new LinkedHashMap<>();
        locations.put("alpha:z", List.of(row("alpha:z", "craft:z", "data/z/recipes/craft/z/blocks/0.json", 20, 10)));
        locations.put(
                "alpha:a", List.of(row("alpha:a", "craft:a", "data/z/recipes/craft/a/blocks/1.json", null, null)));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NdjsonWriter.writeRows(out, locations.entrySet(), RecipeResolveMap::scan);
        List<ObjectNode> lines = readLines(out.toByteArray());

        assertEquals(
                List.of("data/z/recipes/craft/a/blocks/1.json", "data/z/recipes/craft/z/blocks/0.json"),
                lines.get(0)
                        .get(RecipeResolveMap.BUCKETS)
                        .valueStream()
                        .map(JsonNode::asString)
                        .toList());
        assertEquals(
                List.of("craft:a", "craft:z"),
                lines.get(0)
                        .get(RecipeResolveMap.CATEGORIES)
                        .valueStream()
                        .map(JsonNode::asString)
                        .toList());
        assertEquals("alpha:a", lines.get(1).get("id").asString());
        assertTrue(lines.get(1).get(RecipeResolveMap.ROWS_FIELD).get(0).get(2).isNull());
        assertEquals("alpha:z", lines.get(2).get("id").asString());
        assertEquals(
                1, lines.get(2).get(RecipeResolveMap.ROWS_FIELD).get(0).get(0).asInt());
    }

    @Test
    void transformRejectsValuesThatWereNotScanned() {
        Map<String, List<PreparedRecipeRow>> locations = new LinkedHashMap<>();
        locations.put(
                "alpha:one", List.of(row("alpha:one", "craft:one", "data/z/recipes/craft/one/blocks/0.json", 10, 5)));
        NdjsonScan<List<PreparedRecipeRow>> scan = RecipeResolveMap.scan(locations.entrySet());

        assertThrows(
                IllegalStateException.class,
                () -> scan.rowTransform()
                        .apply(
                                "alpha:one",
                                List.of(row(
                                        "alpha:one", "craft:other", "data/z/recipes/craft/one/blocks/0.json", 10, 5))));
    }
}
