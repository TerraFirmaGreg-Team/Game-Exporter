package team.terrafirmagreg.exporter.data.recipe;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.dump.io.NdjsonRows;
import team.terrafirmagreg.exporter.dump.io.NdjsonScan;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@UtilityClass
public class EdgeTable {
    public static final String FIELD = "$ids";

    private static final List<String> EDGE_FIELDS = List.of("usedBy", "producedBy");

    public static NdjsonScan<ObjectNode> scan(ObjectNode root) {
        Objects.requireNonNull(root, "root");
        return scan(NdjsonRows.objects(root));
    }

    public static NdjsonScan<ObjectNode> scan(List<Map.Entry<String, ObjectNode>> rows) {
        Objects.requireNonNull(rows, "rows");
        Map<String, Integer> ids = new LinkedHashMap<>();
        for (Map.Entry<String, ObjectNode> row : rows) {
            scanRow(row.getValue(), ids);
        }
        ObjectNode metadata = DumpJson.mapper().createObjectNode();
        if (!ids.isEmpty()) {
            ArrayNode table = DumpJson.mapper().createArrayNode();
            for (String id : ids.keySet()) {
                table.add(id);
            }
            metadata.set(FIELD, table);
        }
        Map<String, Integer> indexes = Collections.unmodifiableMap(new LinkedHashMap<>(ids));
        return new NdjsonScan<>(metadata, (key, row) -> transformRow(row, indexes));
    }

    private static void scanRow(ObjectNode row, Map<String, Integer> ids) {
        for (String field : EDGE_FIELDS) {
            if (!(row.get(field) instanceof ArrayNode array)) {
                continue;
            }
            for (JsonNode ref : array) {
                if (ref.isString()) {
                    ids.computeIfAbsent(ref.asString(), key -> ids.size());
                }
            }
        }
    }

    private static ObjectNode transformRow(ObjectNode row, Map<String, Integer> ids) {
        ObjectNode copy = DumpJson.mapper().createObjectNode();
        for (Map.Entry<String, JsonNode> property : row.properties()) {
            if (property.getValue() instanceof ArrayNode array && EDGE_FIELDS.contains(property.getKey())) {
                copy.set(property.getKey(), transformArray(array, ids));
            } else {
                copy.set(property.getKey(), property.getValue());
            }
        }
        return copy;
    }

    private static ArrayNode transformArray(ArrayNode array, Map<String, Integer> ids) {
        ArrayNode indexes = DumpJson.mapper().createArrayNode();
        boolean interned = false;
        for (JsonNode ref : array) {
            if (!ref.isString()) {
                indexes.add(ref.deepCopy());
                continue;
            }
            Integer index = ids.get(ref.asString());
            if (index == null) {
                throw new IllegalStateException("Edge id missing from scan: " + ref.asString());
            }
            interned = true;
            indexes.add(index.intValue());
        }
        return interned ? indexes : array;
    }
}
