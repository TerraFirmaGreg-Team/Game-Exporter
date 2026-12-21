package team.terrafirmagreg.exporter.data.recipe;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import team.terrafirmagreg.exporter.contract.dto.recipe.PreparedRecipeRow;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.dump.io.NdjsonScan;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class RecipeResolveMap {
    public static final String BUCKETS = "$buckets";
    public static final String CATEGORIES = "$categories";
    public static final String ROWS_FIELD = "rows";

    private RecipeResolveMap() {}

    public static NdjsonScan<List<PreparedRecipeRow>> scan(Map<String, List<PreparedRecipeRow>> locationIndex) {
        Objects.requireNonNull(locationIndex, "locationIndex");
        return scan(locationIndex.entrySet());
    }

    public static NdjsonScan<List<PreparedRecipeRow>> scan(
            Iterable<Map.Entry<String, List<PreparedRecipeRow>>> locationIndex) {
        Objects.requireNonNull(locationIndex, "locationIndex");
        Map<String, Integer> bucketIndex = new LinkedHashMap<>();
        Map<String, Integer> categoryIndex = new LinkedHashMap<>();
        for (Map.Entry<String, List<PreparedRecipeRow>> entry : locationIndex) {
            for (PreparedRecipeRow row : entry.getValue()) {
                intern(bucketIndex, row.bucket());
                intern(categoryIndex, row.category());
            }
        }
        ObjectNode metadata = DumpJson.mapper().createObjectNode();
        metadata.set(BUCKETS, keys(bucketIndex));
        metadata.set(CATEGORIES, keys(categoryIndex));
        Map<String, Integer> buckets = Collections.unmodifiableMap(new LinkedHashMap<>(bucketIndex));
        Map<String, Integer> categories = Collections.unmodifiableMap(new LinkedHashMap<>(categoryIndex));
        return new NdjsonScan<>(metadata, (key, rows) -> transformRows(rows, buckets, categories));
    }

    private static ObjectNode transformRows(
            List<PreparedRecipeRow> rows, Map<String, Integer> bucketIndex, Map<String, Integer> categoryIndex) {
        ObjectNode out = DumpJson.mapper().createObjectNode();
        ArrayNode list = DumpJson.mapper().createArrayNode();
        for (PreparedRecipeRow row : rows) {
            ArrayNode cells = DumpJson.mapper().createArrayNode();
            cells.add(index(bucketIndex, row.bucket()));
            cells.add(index(categoryIndex, row.category()));
            if (row.w() == null) {
                cells.addNull();
            } else {
                cells.add(row.w().intValue());
            }
            if (row.h() == null) {
                cells.addNull();
            } else {
                cells.add(row.h().intValue());
            }
            list.add(cells);
        }
        out.set(ROWS_FIELD, list);
        return out;
    }

    private static int intern(Map<String, Integer> index, String value) {
        return index.computeIfAbsent(value, key -> index.size());
    }

    private static int index(Map<String, Integer> index, String value) {
        Integer resolved = index.get(value);
        if (resolved == null) {
            throw new IllegalStateException("Recipe resolve value missing from scan: " + value);
        }
        return resolved;
    }

    private static ArrayNode keys(Map<String, Integer> index) {
        ArrayNode out = DumpJson.mapper().createArrayNode();
        for (String key : index.keySet()) {
            out.add(key);
        }
        return out;
    }
}
