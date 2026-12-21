package team.terrafirmagreg.exporter.contract.schema;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class DumpSchemasTest {

    private static final Set<String> DOCUMENTED = Set.of(
            "manifest",
            "meta/report",
            "registry/items",
            "registry/items/icons",
            "registry/items/tooltips",
            "registry/items/uses",
            "registry/blocks",
            "registry/blocks/icons",
            "registry/blocks/tooltips",
            "registry/blocks/uses",
            "registry/fluids",
            "registry/fluids/icons",
            "registry/fluids/tooltips",
            "registry/fluids/uses",
            "registry/entities",
            "registry/entities/tooltips",
            "registry/entities/uses",
            "registry/tabs",
            "registry/tags",
            "registry/recipe_categories",
            "registry/groups",
            "registry/recipes",
            "registry/catalog",
            "assets/models/model",
            "data/recipes/recipe",
            "data/index/recipes",
            "data/quests/data",
            "data/quests/chapter_groups",
            "data/quests/chapter",
            "data/guides/book",
            "data/guides/category",
            "data/guides/entry",
            "keybinds",
            "lang/bucket");

    @Test
    void coversEveryDocumentedSchemaPath() {
        Set<String> emitted = DumpSchemas.all().stream().map(DumpSchema::id).collect(Collectors.toSet());
        assertEquals(DOCUMENTED, emitted);
    }

    @Test
    void idsAreUnique() {
        long distinct =
                DumpSchemas.all().stream().map(DumpSchema::id).distinct().count();
        assertEquals(DumpSchemas.all().size(), distinct);
    }

    @Test
    void generatesForEverySchema() {
        SchemaGenerator generator = new SchemaGenerator();
        for (DumpSchema schema : DumpSchemas.all()) {
            assertNotNull(generator.generate(schema), schema.id());
        }
    }

    @Test
    void ndjsonSchemasExposeEnvelopeAndRowModels() {
        SchemaGenerator generator = new SchemaGenerator();
        DumpSchema items = DumpSchemas.all().stream()
                .filter(schema -> schema.id().equals("registry/items"))
                .findFirst()
                .orElseThrow();
        JsonNode generated = generator.generate(items);
        JsonNode properties = generated.get("properties");
        assertNotNull(properties.get("envelope"));
        assertNotNull(properties.get("rows"));
        JsonNode envelopeProperties =
                resolve(generated, properties.get("envelope")).get("properties");
        assertNotNull(envelopeProperties.get("$v"), generated::toString);
        assertEquals(2, envelopeProperties.get("$v").get("const").asInt());
        assertNotNull(envelopeProperties.get("shape"));
        assertEquals("rows", envelopeProperties.get("shape").get("const").asString());
        JsonNode rowItems = resolve(generated, properties.get("rows").get("items"));
        assertNotNull(rowItems.get("properties").get("id"), generated::toString);
        assertNull(properties.get("schema"));
    }

    private static JsonNode resolve(JsonNode root, JsonNode node) {
        JsonNode ref = node == null ? null : node.get("$ref");
        if (ref == null || !ref.isString() || !ref.asString().startsWith("#/$defs/")) {
            return node;
        }
        return root.get("$defs").get(ref.asString().substring("#/$defs/".length()));
    }
}
