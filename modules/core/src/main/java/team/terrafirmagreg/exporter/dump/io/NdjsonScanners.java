package team.terrafirmagreg.exporter.dump.io;

import java.util.Objects;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

public final class NdjsonScanners {
    public static final String KIND_FIELD = "kind";
    public static final String STRINGS_KIND = "strings";
    public static final String PREPARED_KIND = "prepared";
    public static final String VALUE_FIELD = "v";

    private NdjsonScanners() {}

    public static NdjsonScanner<ObjectNode> rowObjects() {
        return rows -> new NdjsonScan<>(metadata(null), (key, row) -> row);
    }

    public static NdjsonScanner<String> strings() {
        return rows -> new NdjsonScan<>(metadata(STRINGS_KIND), (key, value) -> {
            ObjectNode row = DumpJson.mapper().createObjectNode();
            row.put(VALUE_FIELD, value);
            return row;
        });
    }

    public static <T> NdjsonScanner<T> treeObjects() {
        return treeObjects(null);
    }

    public static <T> NdjsonScanner<T> treeObjects(String kind) {
        return rows -> new NdjsonScan<>(metadata(kind), (key, value) -> treeObject(value));
    }

    private static ObjectNode metadata(String kind) {
        ObjectNode metadata = DumpJson.mapper().createObjectNode();
        if (kind != null && !kind.isBlank()) {
            metadata.put(KIND_FIELD, kind);
        }
        return metadata;
    }

    private static ObjectNode treeObject(Object value) {
        Objects.requireNonNull(value, "row value");
        JsonNode tree = DumpJson.valueToTree(value);
        if (!(tree instanceof ObjectNode object)) {
            throw new IllegalArgumentException("NDJSON row value must serialize as an object: "
                    + value.getClass().getName());
        }
        return object;
    }
}
