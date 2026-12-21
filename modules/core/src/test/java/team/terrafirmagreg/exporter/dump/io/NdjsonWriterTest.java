package team.terrafirmagreg.exporter.dump.io;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.dump.artifact.ArtifactAddress;
import team.terrafirmagreg.exporter.dump.artifact.ArtifactCatalogBuilder;
import team.terrafirmagreg.exporter.dump.transaction.ArtifactWriter;
import team.terrafirmagreg.exporter.dump.transaction.TransactionState;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class NdjsonWriterTest {

    private static NdjsonScan<ObjectNode> passThroughScan(List<Map.Entry<String, ObjectNode>> rows) {
        return new NdjsonScan<>(DumpJson.mapper().createObjectNode(), (key, row) -> row);
    }

    private static ObjectNode emptyRow() {
        return DumpJson.mapper().createObjectNode();
    }

    private static ObjectNode rowWithNested(String id, boolean reverse) {
        ObjectNode row = emptyRow();
        ObjectNode nested = emptyRow();
        if (reverse) {
            nested.put("a", 1);
            nested.put("b", 2);
            row.set("nested", nested);
            row.put("z", "last");
            row.put("id", id);
        } else {
            row.put("id", id);
            nested.put("b", 2);
            nested.put("a", 1);
            row.set("nested", nested);
            row.put("z", "last");
        }
        return row;
    }

    private static List<ObjectNode> readLines(byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes[bytes.length - 1] != '\n') {
            throw new IllegalArgumentException("Truncated NDJSON document");
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        String[] lines = text.split("\n", -1);
        List<ObjectNode> out = new ArrayList<>();
        for (int i = 0; i < lines.length - 1; i++) {
            JsonNode parsed = DumpJson.readTree(lines[i]);
            if (!(parsed instanceof ObjectNode object)) {
                throw new IllegalArgumentException("NDJSON line is not an object");
            }
            out.add(object);
        }
        return out;
    }

    private static List<String> fieldNames(ObjectNode object) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, JsonNode> field : object.properties()) {
            out.add(field.getKey());
        }
        return out;
    }

    private static byte[] writeOneRow() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (NdjsonWriter writer = NdjsonWriter.create(out)) {
            writer.writeEnvelope();
            ObjectNode row = emptyRow();
            row.put("id", "alpha:one");
            writer.writeRow(row.get("id").asString(), row);
        }
        return out.toByteArray();
    }

    @Test
    void envelopeIsFirstAndRowsRoundTripLineByLine() throws Exception {
        ObjectNode metadata = emptyRow();
        metadata.put("kind", "strings");
        metadata.putArray("$ids").add("recipe/b").add("recipe/a");
        ObjectNode row = emptyRow();
        row.put("z", "last");
        row.put("id", "alpha:one");
        row.putObject("nested").put("b", 2).put("a", 1);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (NdjsonWriter writer = NdjsonWriter.create(out)) {
            writer.writeEnvelope(metadata);
            writer.writeRow(row.get("id").asString(), row);
        }

        byte[] bytes = out.toByteArray();
        String written = new String(bytes, StandardCharsets.UTF_8);
        assertTrue(written.startsWith("{\"$v\":2,\"shape\":\"rows\""));
        assertTrue(written.endsWith("\n"));
        assertFalse(written.contains("\n "));
        List<ObjectNode> lines = readLines(bytes);
        assertEquals(2, lines.size());
        assertEquals(List.of("$v", "shape", "$ids", "kind"), fieldNames(lines.get(0)));
        assertEquals(2, lines.get(0).get("$v").asInt());
        assertEquals("rows", lines.get(0).get("shape").asString());
        assertEquals("recipe/b", lines.get(0).get("$ids").get(0).asString());
        assertEquals("alpha:one", lines.get(1).get("id").asString());
        assertEquals("last", lines.get(1).get("z").asString());
        assertEquals(1, lines.get(1).get("nested").get("a").asInt());
        assertEquals(List.of("id", "nested", "z"), fieldNames(lines.get(1)));
        assertTrue(written.contains("{\"a\":1,\"b\":2}"), "nested objects are canonicalized");
    }

    @Test
    void sortedRowsAndCanonicalFieldsProduceStableBytes() throws Exception {
        List<Map.Entry<String, ObjectNode>> first = List.of(
                Map.entry("alpha:z", rowWithNested("alpha:z", false)),
                Map.entry("alpha:a", rowWithNested("alpha:a", false)));
        List<Map.Entry<String, ObjectNode>> second = List.of(
                Map.entry("alpha:a", rowWithNested("alpha:a", true)),
                Map.entry("alpha:z", rowWithNested("alpha:z", true)));

        ByteArrayOutputStream firstOut = new ByteArrayOutputStream();
        ByteArrayOutputStream secondOut = new ByteArrayOutputStream();
        NdjsonWriter.writeRows(firstOut, first, NdjsonWriterTest::passThroughScan);
        NdjsonWriter.writeRows(secondOut, second, NdjsonWriterTest::passThroughScan);

        assertArrayEquals(firstOut.toByteArray(), secondOut.toByteArray());
        List<ObjectNode> lines = readLines(firstOut.toByteArray());
        assertEquals(
                List.of("alpha:a", "alpha:z"),
                List.of(
                        lines.get(1).get("id").asString(),
                        lines.get(2).get("id").asString()));
    }

    @Test
    void nonAsciiTextStaysUtf8AndControlNewlinesStayEscaped() throws Exception {
        ObjectNode row = emptyRow();
        row.put("id", "alpha:text");
        row.put("text", "雪 привет\nnewline");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (NdjsonWriter writer = NdjsonWriter.create(out)) {
            writer.writeEnvelope();
            writer.writeRow(row.get("id").asString(), row);
        }

        String written = new String(out.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(written.contains("雪 привет"));
        assertFalse(written.contains("\\u96ea"));
        List<ObjectNode> lines = readLines(out.toByteArray());
        assertEquals(2, lines.size(), "escaped string newlines do not split rows");
        assertEquals("雪 привет\nnewline", lines.get(1).get("text").asString());
    }

    @Test
    void missingFinalNewlineIsTruncation() throws Exception {
        byte[] complete = writeOneRow();
        assertTrue(complete[complete.length - 1] == '\n');
        assertDoesNotThrow(() -> readLines(complete));
        byte[] truncated = Arrays.copyOf(complete, complete.length - 1);
        assertThrows(IllegalArgumentException.class, () -> readLines(truncated));
    }

    @Test
    void rowsRequireEnvelopeAndSortedKeys() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NdjsonWriter writer = NdjsonWriter.create(out);
        assertThrows(IllegalStateException.class, () -> writer.writeRow("alpha:one", emptyRow()));
        writer.writeEnvelope();
        ObjectNode mismatch = emptyRow();
        mismatch.put("id", "alpha:other");
        assertThrows(IllegalArgumentException.class, () -> writer.writeRow("alpha:one", mismatch));
        writer.writeRow("alpha:one", emptyRow());
        assertThrows(IllegalArgumentException.class, () -> writer.writeRow("alpha:a", emptyRow()));
        assertThrows(IllegalArgumentException.class, () -> writer.writeRow("alpha:one", emptyRow()));
        writer.writeRow("alpha:z", emptyRow());
        writer.close();
    }

    @Test
    void envelopeIsSingleAndReservedFieldsAreRejected() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NdjsonWriter writer = NdjsonWriter.create(out);
        writer.writeEnvelope();
        assertThrows(IllegalStateException.class, () -> writer.writeEnvelope());
        writer.close();

        NdjsonWriter reserved = NdjsonWriter.create(new ByteArrayOutputStream());
        ObjectNode metadata = emptyRow();
        metadata.put("shape", "rows");
        assertThrows(IllegalArgumentException.class, () -> reserved.writeEnvelope(metadata));

        NdjsonWriter incomplete = NdjsonWriter.create(new ByteArrayOutputStream());
        assertThrows(IllegalStateException.class, incomplete::close);
    }

    @Test
    void duplicateSortedKeysAreRejected() {
        List<Map.Entry<String, ObjectNode>> rows =
                List.of(Map.entry("alpha:one", emptyRow()), Map.entry("alpha:one", emptyRow()));
        assertThrows(
                IllegalArgumentException.class,
                () -> NdjsonWriter.writeRows(new ByteArrayOutputStream(), rows, NdjsonWriterTest::passThroughScan));
    }

    @Test
    void rowsStreamWithoutMaterializingTheDocument() throws Exception {
        long[] count = {0};
        int[] largest = {0};
        OutputStream counting = new OutputStream() {
            @Override
            public void write(int b) {
                count[0]++;
            }

            @Override
            public void write(byte[] b, int offset, int length) {
                count[0] += length;
                largest[0] = Math.max(largest[0], length);
            }
        };
        try (NdjsonWriter writer = NdjsonWriter.create(counting)) {
            writer.writeEnvelope();
            for (int i = 0; i < 1_000; i++) {
                ObjectNode row = emptyRow();
                row.put("id", "alpha:" + String.format("%04d", i));
                row.put("text", "雪".repeat(500));
                writer.writeRow(row.get("id").asString(), row);
            }
        }
        assertTrue(count[0] > 1_000_000);
        assertTrue(largest[0] < 100_000);
    }

    @Test
    void layoutWritesStreamingNdjsonRows(@TempDir Path dir) throws Exception {
        DumpLayout layout = new DumpLayout(dir);
        ObjectNode row = emptyRow();
        row.put("value", "x");
        layout.writeNdjsonRows(
                new ArtifactAddress.Root("rows.ndjson"),
                List.of(Map.entry("alpha:one", row)),
                NdjsonWriterTest::passThroughScan);

        byte[] bytes = Files.readAllBytes(dir.resolve("rows.ndjson"));
        List<ObjectNode> lines = readLines(bytes);
        assertEquals(2, lines.size());
        assertEquals("alpha:one", lines.get(1).get("id").asString());
        assertEquals("x", lines.get(1).get("value").asString());
    }

    @Test
    void artifactWriterPathCatalogsStreamingRows(@TempDir Path dir) throws Exception {
        ArtifactCatalogBuilder catalog = new ArtifactCatalogBuilder();
        ArtifactWriter artifacts =
                new ArtifactWriter(new ArtifactAddressRenderer(dir), catalog, new TransactionState());
        DumpLayout layout = new DumpLayout(dir, DumpWriter.COMPACT, artifacts);
        ArtifactAddress address = new ArtifactAddress.Root("rows.ndjson");
        ObjectNode row = emptyRow();
        row.put("value", "x");

        layout.writeNdjsonRows(address, List.of(Map.entry("alpha:one", row)), NdjsonWriterTest::passThroughScan);

        byte[] bytes = Files.readAllBytes(dir.resolve("rows.ndjson"));
        assertEquals(bytes.length, catalog.snapshot().require(address).size());
        assertEquals(2, readLines(bytes).size());
    }
}
