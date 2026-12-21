package team.terrafirmagreg.exporter.dump.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

public final class NdjsonFiles {
    private NdjsonFiles() {}

    public static List<String> rawLines(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        if (bytes.length == 0 || bytes[bytes.length - 1] != '\n') {
            throw new IllegalArgumentException("Truncated NDJSON document: " + file);
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        String[] lines = text.split("\n", -1);
        List<String> out = new ArrayList<>(lines.length - 1);
        for (int i = 0; i < lines.length - 1; i++) {
            out.add(lines[i]);
        }
        return List.copyOf(out);
    }

    public static List<ObjectNode> lines(Path file) throws IOException {
        List<ObjectNode> out = new ArrayList<>();
        for (String line : rawLines(file)) {
            JsonNode parsed = DumpJson.readTree(line);
            if (!(parsed instanceof ObjectNode object)) {
                throw new IllegalArgumentException("NDJSON line is not an object: " + file);
            }
            out.add(object);
        }
        return List.copyOf(out);
    }

    public static ObjectNode envelope(Path file) throws IOException {
        List<ObjectNode> lines = lines(file);
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("Empty NDJSON document: " + file);
        }
        return lines.getFirst();
    }

    public static List<ObjectNode> rows(Path file) throws IOException {
        List<ObjectNode> lines = lines(file);
        if (lines.size() < 2) {
            return List.of();
        }
        return List.copyOf(lines.subList(1, lines.size()));
    }

    public static Map<String, ObjectNode> rowMap(Path file) throws IOException {
        Map<String, ObjectNode> out = new TreeMap<>();
        for (ObjectNode row : rows(file)) {
            JsonNode id = row.get(NdjsonWriter.ID_FIELD);
            if (id == null || !id.isString() || id.asString().isEmpty()) {
                throw new IllegalArgumentException("NDJSON row id missing: " + file);
            }
            if (out.put(id.asString(), row) != null) {
                throw new IllegalArgumentException("Duplicate NDJSON row id: " + id.asString());
            }
        }
        return out;
    }

    public static ObjectNode document(Path file) throws IOException {
        ObjectNode envelope = envelope(file);
        JsonNode version = envelope.get(NdjsonWriter.VERSION_FIELD);
        if (version == null || version.asInt() != NdjsonWriter.WIRE_VERSION) {
            throw new IllegalArgumentException("v1 dump, re-export required: " + file);
        }
        JsonNode shape = envelope.get(NdjsonWriter.SHAPE_FIELD);
        if (shape == null || !NdjsonWriter.ROWS_SHAPE.equals(shape.asString())) {
            throw new IllegalArgumentException("Unsupported NDJSON shape: " + file);
        }
        String kind = envelope.path(NdjsonScanners.KIND_FIELD).asString("");
        boolean strings = NdjsonScanners.STRINGS_KIND.equals(kind);
        boolean resolve = envelope.has(RecipeResolveFields.BUCKETS) || envelope.has(RecipeResolveFields.CATEGORIES);
        ObjectNode out = DumpJson.mapper().createObjectNode();
        for (Map.Entry<String, JsonNode> field : envelope.properties()) {
            boolean metadata = field.getKey().startsWith("$") || NdjsonScanners.KIND_FIELD.equals(field.getKey());
            if (metadata && !NdjsonWriter.VERSION_FIELD.equals(field.getKey())) {
                out.set(field.getKey(), field.getValue());
            }
        }
        for (ObjectNode row : rows(file)) {
            JsonNode id = row.get(NdjsonWriter.ID_FIELD);
            if (id == null || !id.isString() || id.asString().isEmpty()) {
                throw new IllegalArgumentException("NDJSON row id missing: " + file);
            }
            JsonNode value = row;
            if (strings) {
                value = row.get(NdjsonScanners.VALUE_FIELD);
                if (value == null || !value.isString()) {
                    throw new IllegalArgumentException("NDJSON string row invalid: " + file);
                }
            } else if (resolve) {
                value = row.get(RecipeResolveFields.ROWS);
                if (value == null || !value.isArray()) {
                    throw new IllegalArgumentException("NDJSON resolve row invalid: " + file);
                }
            }
            if (out.has(id.asString())) {
                throw new IllegalArgumentException("Duplicate NDJSON row id: " + id.asString());
            }
            out.set(id.asString(), value);
        }
        return out;
    }

    private static final class RecipeResolveFields {
        private static final String BUCKETS = "$buckets";
        private static final String CATEGORIES = "$categories";
        private static final String ROWS = "rows";
    }

    public static Map<String, String> strings(Path file) throws IOException {
        JsonNode kind = envelope(file).get(NdjsonScanners.KIND_FIELD);
        if (kind == null || !NdjsonScanners.STRINGS_KIND.equals(kind.asString())) {
            throw new IllegalArgumentException("NDJSON document is not a string map: " + file);
        }
        Map<String, String> out = new TreeMap<>();
        for (ObjectNode row : rows(file)) {
            out.put(
                    row.get(NdjsonWriter.ID_FIELD).asString(),
                    row.get(NdjsonScanners.VALUE_FIELD).asString());
        }
        return out;
    }

    public static List<String> fieldNames(ObjectNode object) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, JsonNode> field : object.properties()) {
            out.add(field.getKey());
        }
        return out;
    }
}
