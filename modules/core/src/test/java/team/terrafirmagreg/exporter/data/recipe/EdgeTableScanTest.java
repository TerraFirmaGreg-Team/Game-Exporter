package team.terrafirmagreg.exporter.data.recipe;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.dump.io.NdjsonRows;
import team.terrafirmagreg.exporter.dump.io.NdjsonScan;
import team.terrafirmagreg.exporter.dump.io.NdjsonWriter;
import tools.jackson.databind.node.ObjectNode;

class EdgeTableScanTest {

    private static ObjectNode usesRow(String id, String... usedBy) {
        ObjectNode row = DumpJson.mapper().createObjectNode();
        row.put("id", id);
        var used = row.putArray("usedBy");
        for (String ref : usedBy) {
            used.add(ref);
        }
        row.putArray("producedBy");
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
    void scanProducesEnvelopeMetadataAndPureRowTransforms() {
        ObjectNode root = DumpJson.mapper().createObjectNode();
        root.set("alpha:z", usesRow("alpha:z", "recipe/z", "recipe/shared"));
        root.set("alpha:a", usesRow("alpha:a", "recipe/shared", "recipe/a"));

        NdjsonScan<ObjectNode> scan = EdgeTable.scan(NdjsonRows.objects(root));

        assertEquals(
                List.of("recipe/z", "recipe/shared", "recipe/a"),
                scan.metadata()
                        .get(EdgeTable.FIELD)
                        .valueStream()
                        .map(ref -> ref.asString())
                        .toList());
        ObjectNode transformed = scan.rowTransform().apply("alpha:z", (ObjectNode) root.get("alpha:z"));
        assertEquals(0, transformed.get("usedBy").get(0).asInt());
        assertEquals(1, transformed.get("usedBy").get(1).asInt());
        assertEquals("recipe/z", root.get("alpha:z").get("usedBy").get(0).asString(), "source row is not mutated");
        assertNotSame(root.get("alpha:z"), transformed);
    }

    @Test
    void writerCompositionSortsRowsBeforeScanningAndWriting() throws Exception {
        ObjectNode root = DumpJson.mapper().createObjectNode();
        root.set("alpha:z", usesRow("alpha:z", "recipe/z"));
        root.set("alpha:a", usesRow("alpha:a", "recipe/a"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NdjsonWriter.writeRows(out, NdjsonRows.objects(root), EdgeTable::scan);
        List<ObjectNode> lines = readLines(out.toByteArray());

        assertEquals(3, lines.size());
        assertEquals(
                List.of("recipe/a", "recipe/z"),
                lines.get(0)
                        .get(EdgeTable.FIELD)
                        .valueStream()
                        .map(ref -> ref.asString())
                        .toList());
        assertEquals("alpha:a", lines.get(1).get("id").asString());
        assertEquals(0, lines.get(1).get("usedBy").get(0).asInt());
        assertEquals("alpha:z", lines.get(2).get("id").asString());
        assertEquals(1, lines.get(2).get("usedBy").get(0).asInt());
        assertEquals("recipe/z", root.get("alpha:z").get("usedBy").get(0).asString(), "source rows stay string-based");
    }

    @Test
    void scanWithoutStringRefsHasEmptyMetadata() {
        ObjectNode root = DumpJson.mapper().createObjectNode();
        ObjectNode row = usesRow("alpha:one");
        row.putArray("usedBy").add(7);
        root.set("alpha:one", row);

        NdjsonScan<ObjectNode> scan = EdgeTable.scan(root);

        assertTrue(scan.metadata().isEmpty());
        ObjectNode transformed = scan.rowTransform().apply("alpha:one", row);
        assertEquals(7, transformed.get("usedBy").get(0).asInt());
    }
}
