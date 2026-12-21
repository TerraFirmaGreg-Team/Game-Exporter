package team.terrafirmagreg.exporter.dump.io;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

public final class NdjsonRows {
    private NdjsonRows() {}

    public static <T> List<Map.Entry<String, T>> sorted(Iterable<? extends Map.Entry<String, T>> rows) {
        Objects.requireNonNull(rows, "rows");
        List<Map.Entry<String, T>> copy = new ArrayList<>();
        for (Map.Entry<String, T> entry : rows) {
            Objects.requireNonNull(entry, "row entry");
            Objects.requireNonNull(entry.getKey(), "row key");
            Objects.requireNonNull(entry.getValue(), "row value");
            copy.add(new AbstractMap.SimpleImmutableEntry<>(entry));
        }
        copy.sort((left, right) -> left.getKey().compareTo(right.getKey()));
        for (int i = 1; i < copy.size(); i++) {
            if (copy.get(i - 1).getKey().equals(copy.get(i).getKey())) {
                throw new IllegalArgumentException(
                        "Duplicate NDJSON row key: " + copy.get(i).getKey());
            }
        }
        return Collections.unmodifiableList(copy);
    }

    public static <T> List<Map.Entry<String, T>> sorted(Map<String, T> rows) {
        Objects.requireNonNull(rows, "rows");
        return sorted(rows.entrySet());
    }

    public static List<Map.Entry<String, ObjectNode>> objects(
            Iterable<? extends Map.Entry<String, ? extends JsonNode>> rows) {
        Objects.requireNonNull(rows, "rows");
        List<Map.Entry<String, ObjectNode>> out = new ArrayList<>();
        for (Map.Entry<String, ? extends JsonNode> entry : rows) {
            Objects.requireNonNull(entry, "row entry");
            String key = Objects.requireNonNull(entry.getKey(), "row key");
            if (key.startsWith("$")) {
                continue;
            }
            if (!(entry.getValue() instanceof ObjectNode row)) {
                throw new IllegalArgumentException("NDJSON row must be an object: " + key);
            }
            out.add(new AbstractMap.SimpleImmutableEntry<>(key, row));
        }
        return Collections.unmodifiableList(out);
    }

    public static List<Map.Entry<String, ObjectNode>> objects(ObjectNode rowMap) {
        Objects.requireNonNull(rowMap, "rowMap");
        return objects(rowMap.properties());
    }
}
