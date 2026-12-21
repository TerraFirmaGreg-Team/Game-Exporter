package team.terrafirmagreg.exporter.data.registry.dump;

import java.util.ArrayList;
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
class SpritePages {
    static final String FIELD = "$pages";

    private record PageKey(String image, int pw, int ph) {}

    static NdjsonScan<ObjectNode> scan(ObjectNode rowMap) {
        Objects.requireNonNull(rowMap, "rowMap");
        return scan(NdjsonRows.objects(rowMap));
    }

    static NdjsonScan<ObjectNode> scan(List<Map.Entry<String, ObjectNode>> rows) {
        Objects.requireNonNull(rows, "rows");
        List<PageKey> pages = new ArrayList<>();
        Map<PageKey, Integer> index = new LinkedHashMap<>();
        for (Map.Entry<String, ObjectNode> row : rows) {
            scanRow(row.getValue(), pages, index);
        }
        ObjectNode metadata = DumpJson.mapper().createObjectNode();
        if (!pages.isEmpty()) {
            ArrayNode table = DumpJson.mapper().createArrayNode();
            for (PageKey page : pages) {
                ObjectNode entry = DumpJson.mapper().createObjectNode();
                entry.put("image", page.image());
                entry.put("ph", page.ph());
                entry.put("pw", page.pw());
                table.add(entry);
            }
            metadata.set(FIELD, table);
        }
        Map<PageKey, Integer> indexes = Collections.unmodifiableMap(new LinkedHashMap<>(index));
        return new NdjsonScan<>(metadata, (key, row) -> transformRow(row, indexes));
    }

    private static void scanRow(ObjectNode row, List<PageKey> pages, Map<PageKey, Integer> index) {
        for (Map.Entry<String, JsonNode> property : row.properties()) {
            if ("sprite".equals(property.getKey()) && property.getValue() instanceof ObjectNode sprite) {
                scanSprite(sprite, pages, index);
            } else if ("variants".equals(property.getKey()) && property.getValue() instanceof ArrayNode variants) {
                for (JsonNode raw : variants) {
                    if (raw instanceof ObjectNode variant && variant.get("sprite") instanceof ObjectNode sprite) {
                        scanSprite(sprite, pages, index);
                    }
                }
            }
        }
    }

    private static void scanSprite(ObjectNode sprite, List<PageKey> pages, Map<PageKey, Integer> index) {
        PageKey key = pageKey(sprite);
        index.computeIfAbsent(key, ignored -> {
            pages.add(key);
            return pages.size() - 1;
        });
    }

    private static ObjectNode transformRow(ObjectNode row, Map<PageKey, Integer> index) {
        ObjectNode copy = DumpJson.mapper().createObjectNode();
        for (Map.Entry<String, JsonNode> property : row.properties()) {
            if ("sprite".equals(property.getKey()) && property.getValue() instanceof ObjectNode sprite) {
                copy.set("sprite", transformSprite(sprite, index));
            } else if ("variants".equals(property.getKey()) && property.getValue() instanceof ArrayNode variants) {
                copy.set("variants", transformVariants(variants, index));
            } else {
                copy.set(property.getKey(), property.getValue());
            }
        }
        return copy;
    }

    private static ArrayNode transformVariants(ArrayNode variants, Map<PageKey, Integer> index) {
        ArrayNode out = DumpJson.mapper().createArrayNode();
        for (JsonNode raw : variants) {
            if (!(raw instanceof ObjectNode variant) || !(variant.get("sprite") instanceof ObjectNode sprite)) {
                out.add(raw);
                continue;
            }
            ObjectNode copy = DumpJson.mapper().createObjectNode();
            for (Map.Entry<String, JsonNode> property : variant.properties()) {
                copy.set(
                        property.getKey(),
                        "sprite".equals(property.getKey()) ? transformSprite(sprite, index) : property.getValue());
            }
            out.add(copy);
        }
        return out;
    }

    private static ObjectNode transformSprite(ObjectNode sprite, Map<PageKey, Integer> index) {
        Integer page = index.get(pageKey(sprite));
        if (page == null) {
            throw new IllegalStateException("Sprite page missing from scan");
        }
        ObjectNode slim = DumpJson.mapper().createObjectNode();
        copyInt(slim, sprite, "h");
        slim.put("p", page.intValue());
        copyString(slim, sprite, "tint");
        copyString(slim, sprite, "tintColor");
        copyInt(slim, sprite, "w");
        copyInt(slim, sprite, "x");
        copyInt(slim, sprite, "y");
        return slim;
    }

    private static PageKey pageKey(ObjectNode sprite) {
        return new PageKey(
                sprite.path("image").asString(""),
                sprite.path("pw").asInt(0),
                sprite.path("ph").asInt(0));
    }

    private static void copyInt(ObjectNode target, ObjectNode source, String field) {
        JsonNode value = source.get(field);
        if (value != null && value.isNumber()) {
            target.put(field, value.asInt());
        }
    }

    private static void copyString(ObjectNode target, ObjectNode source, String field) {
        JsonNode value = source.get(field);
        if (value != null && value.isString()) {
            target.put(field, value.asString());
        }
    }
}
