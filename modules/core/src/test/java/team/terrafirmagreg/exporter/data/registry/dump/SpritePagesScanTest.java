package team.terrafirmagreg.exporter.data.registry.dump;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.dump.io.NdjsonRows;
import team.terrafirmagreg.exporter.dump.io.NdjsonScan;
import team.terrafirmagreg.exporter.dump.io.NdjsonWriter;
import tools.jackson.databind.node.ObjectNode;

class SpritePagesScanTest {

    private static ObjectNode rowWithSprite(String id, String image, int x) {
        ObjectNode row = DumpJson.mapper().createObjectNode();
        row.put("id", id);
        ObjectNode sprite = row.putObject("sprite");
        sprite.put("image", image);
        sprite.put("x", x);
        sprite.put("y", 0);
        sprite.put("w", 32);
        sprite.put("h", 32);
        sprite.put("pw", 512);
        sprite.put("ph", 512);
        return row;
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
    void scanProducesPageMetadataAndPureRowTransforms() {
        ObjectNode rows = DumpJson.mapper().createObjectNode();
        rows.set("alpha:z", rowWithSprite("alpha:z", "atlas/page-z.webp", 32));
        rows.set("alpha:a", rowWithSprite("alpha:a", "atlas/page-a.webp", 64));

        NdjsonScan<ObjectNode> scan = SpritePages.scan(NdjsonRows.objects(rows));

        assertEquals(2, scan.metadata().get(SpritePages.FIELD).size());
        assertEquals(
                "atlas/page-z.webp",
                scan.metadata().get(SpritePages.FIELD).get(0).get("image").asString());
        ObjectNode transformed = scan.rowTransform().apply("alpha:z", (ObjectNode) rows.get("alpha:z"));
        assertEquals(0, transformed.get("sprite").get("p").asInt());
        assertNull(transformed.get("sprite").get("image"));
        assertEquals(32, transformed.get("sprite").get("x").asInt());
        assertTrue(((ObjectNode) rows.get("alpha:z")).get("sprite").has("image"), "source sprite is not mutated");
    }

    @Test
    void writerCompositionSortsRowsBeforeScanningAndWriting() throws Exception {
        ObjectNode rows = DumpJson.mapper().createObjectNode();
        rows.set("alpha:z", rowWithSprite("alpha:z", "atlas/page-z.webp", 32));
        rows.set("alpha:a", rowWithSprite("alpha:a", "atlas/page-a.webp", 64));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NdjsonWriter.writeRows(out, NdjsonRows.objects(rows), SpritePages::scan);
        List<ObjectNode> lines = readLines(out.toByteArray());

        assertEquals(
                "atlas/page-a.webp",
                lines.get(0).get(SpritePages.FIELD).get(0).get("image").asString());
        assertEquals(
                "atlas/page-z.webp",
                lines.get(0).get(SpritePages.FIELD).get(1).get("image").asString());
        assertEquals("alpha:a", lines.get(1).get("id").asString());
        assertEquals(0, lines.get(1).get("sprite").get("p").asInt());
        assertEquals("alpha:z", lines.get(2).get("id").asString());
        assertEquals(1, lines.get(2).get("sprite").get("p").asInt());
    }

    @Test
    void transformRejectsPagesThatWereNotScanned() {
        ObjectNode row = rowWithSprite("alpha:one", "atlas/page-0.webp", 0);
        NdjsonScan<ObjectNode> scan = SpritePages.scan(List.of(Map.entry("alpha:one", row)));
        ObjectNode changed = row.deepCopy();
        ((ObjectNode) changed.get("sprite")).put("image", "atlas/page-1.webp");

        assertThrows(IllegalStateException.class, () -> scan.rowTransform().apply("alpha:one", changed));
    }
}
