package team.terrafirmagreg.exporter.dump.io;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class NdjsonWriter implements AutoCloseable {
    public static final String VERSION_FIELD = "$v";
    public static final String SHAPE_FIELD = "shape";
    public static final String ROWS_SHAPE = "rows";
    public static final String ID_FIELD = "id";
    public static final int WIRE_VERSION = 2;

    private final JsonGenerator generator;
    private boolean envelopeWritten;
    private boolean closed;
    private String lastRowKey;

    private NdjsonWriter(JsonGenerator generator) {
        this.generator = generator;
    }

    public static NdjsonWriter create(OutputStream out) {
        Objects.requireNonNull(out, "out");
        return new NdjsonWriter(DumpJson.compactMapper()
                .writer()
                .without(StreamWriteFeature.AUTO_CLOSE_TARGET)
                .withRootValueSeparator("")
                .createGenerator(out));
    }

    public static <T> void writeRows(
            OutputStream out, Iterable<? extends Map.Entry<String, T>> rows, NdjsonScanner<T> scanner)
            throws IOException {
        Objects.requireNonNull(scanner, "scanner");
        List<Map.Entry<String, T>> sorted = NdjsonRows.sorted(rows);
        NdjsonScan<T> scan = Objects.requireNonNull(scanner.scan(sorted), "scan");
        try (NdjsonWriter writer = create(out)) {
            writer.writeEnvelope(scan.metadata());
            for (Map.Entry<String, T> row : sorted) {
                writer.writeRow(row.getKey(), scan.rowTransform().apply(row.getKey(), row.getValue()));
            }
        }
    }

    public void writeEnvelope() throws IOException {
        writeEnvelope(null);
    }

    public void writeEnvelope(ObjectNode metadata) throws IOException {
        ensureWritable();
        if (envelopeWritten) {
            throw new IllegalStateException("NDJSON envelope is already written");
        }
        TreeMap<String, JsonNode> fields = new TreeMap<>();
        if (metadata != null) {
            for (Map.Entry<String, JsonNode> field : metadata.properties()) {
                if (VERSION_FIELD.equals(field.getKey()) || SHAPE_FIELD.equals(field.getKey())) {
                    throw new IllegalArgumentException("Reserved NDJSON envelope field: " + field.getKey());
                }
                fields.put(field.getKey(), field.getValue());
            }
        }
        generator.writeStartObject();
        generator.writeName(VERSION_FIELD);
        generator.writeNumber(WIRE_VERSION);
        generator.writeName(SHAPE_FIELD);
        generator.writeString(ROWS_SHAPE);
        for (Map.Entry<String, JsonNode> field : fields.entrySet()) {
            generator.writeName(field.getKey());
            writeCanonicalValue(field.getValue());
        }
        generator.writeEndObject();
        writeNewline();
        envelopeWritten = true;
    }

    public void writeRow(String key, ObjectNode row) throws IOException {
        ensureWritable();
        ensureEnvelope();
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(row, "row");
        if (key.isEmpty()) {
            throw new IllegalArgumentException("NDJSON row key must not be empty");
        }
        JsonNode existing = row.get(ID_FIELD);
        if (existing != null && (!existing.isString() || !key.equals(existing.asString()))) {
            throw new IllegalArgumentException("NDJSON row id does not match its key: " + key);
        }
        writeRowObject(key, row);
    }

    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        generator.close();
        if (!envelopeWritten) {
            throw new IllegalStateException("NDJSON envelope was not written");
        }
    }

    private void writeRowObject(String id, ObjectNode row) throws IOException {
        if (lastRowKey != null && id.compareTo(lastRowKey) <= 0) {
            throw new IllegalArgumentException("NDJSON row keys must be strictly sorted: " + id);
        }
        generator.writeStartObject();
        generator.writeName(ID_FIELD);
        generator.writeString(id);
        for (Map.Entry<String, JsonNode> field : sortedFields(row).entrySet()) {
            if (ID_FIELD.equals(field.getKey())) {
                continue;
            }
            generator.writeName(field.getKey());
            writeCanonicalValue(field.getValue());
        }
        generator.writeEndObject();
        writeNewline();
        lastRowKey = id;
    }

    private void writeCanonicalValue(JsonNode value) throws IOException {
        if (value == null) {
            generator.writeNull();
            return;
        }
        if (value instanceof ObjectNode object) {
            generator.writeStartObject();
            for (Map.Entry<String, JsonNode> field : sortedFields(object).entrySet()) {
                generator.writeName(field.getKey());
                writeCanonicalValue(field.getValue());
            }
            generator.writeEndObject();
            return;
        }
        if (value instanceof ArrayNode array) {
            generator.writeStartArray();
            for (JsonNode element : array) {
                writeCanonicalValue(element);
            }
            generator.writeEndArray();
            return;
        }
        generator.writeTree(value);
    }

    private static TreeMap<String, JsonNode> sortedFields(ObjectNode object) {
        TreeMap<String, JsonNode> fields = new TreeMap<>();
        for (Map.Entry<String, JsonNode> field : object.properties()) {
            fields.put(field.getKey(), field.getValue());
        }
        return fields;
    }

    private void writeNewline() throws IOException {
        generator.writeRaw('\n');
    }

    private void ensureWritable() {
        if (closed) {
            throw new IllegalStateException("NDJSON writer is closed");
        }
    }

    private void ensureEnvelope() {
        if (!envelopeWritten) {
            throw new IllegalStateException("NDJSON envelope must be written before rows");
        }
    }
}
