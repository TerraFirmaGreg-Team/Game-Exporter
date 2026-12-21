package team.terrafirmagreg.exporter.data.registry.dump;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.terrafirmagreg.exporter.contract.dto.group.StackGroupValue;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeCategory;
import team.terrafirmagreg.exporter.contract.dto.tab.TabEntry;
import team.terrafirmagreg.exporter.contract.dto.tag.TagEntry;
import team.terrafirmagreg.exporter.contract.text.Display;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.dump.io.NdjsonFiles;
import tools.jackson.databind.node.ObjectNode;

class RegistryWritesTest {

    private static ObjectNode row(String id, boolean sprite) {
        ObjectNode row = DumpJson.mapper().createObjectNode();
        row.put("id", id);
        ObjectNode display = row.putObject("display");
        display.put("name", "item." + id.replace(':', '.'));
        display.put("tooltip", "heavy tooltip data");
        if (sprite) {
            ObjectNode s = row.putObject("sprite");
            s.put("image", "textures/atlas/items/page-0.webp");
            s.put("x", 0).put("y", 0).put("w", 16).put("h", 16);
            s.put("pw", 512).put("ph", 512);
        }
        row.putArray("tags").add("tfc:some_tag");
        row.putArray("usedBy").add("tfc:recipe/1");
        return row;
    }

    @Test
    void shardsSplitByNamespace() {
        ObjectNode root = DumpJson.mapper().createObjectNode();
        root.set("tfc:rock", row("tfc:rock", true));
        root.set("tfc:wood", row("tfc:wood", false));
        root.set("minecraft:stone", row("minecraft:stone", true));

        var shards = RegistryWrites.shards(root);

        assertEquals(2, shards.size());
        assertEquals(2, shards.get("tfc").size());
        assertEquals(1, shards.get("minecraft").size());
        assertTrue(shards.get("tfc").has("tfc:rock"));
        assertTrue(shards.get("minecraft").has("minecraft:stone"));
    }

    @Test
    void iconsRootKeepsOnlyIconFields() {
        ObjectNode shard = DumpJson.mapper().createObjectNode();
        shard.set("tfc:rock", row("tfc:rock", true));
        shard.set("tfc:wood", row("tfc:wood", false));

        ObjectNode icons = RegistryWrites.iconsRoot(shard);

        assertNotNull(icons);
        var slim = icons.get("tfc:rock");
        assertNotNull(slim.get("sprite"));
        assertEquals("item.tfc.rock", slim.get("display").get("name").asString());
        assertNull(slim.get("tags"), "heavy fields are stripped");
        assertNull(slim.get("usedBy"), "edge fields are stripped");
        assertNull(slim.get("display").get("tooltip"));
        var wood = icons.get("tfc:wood");
        assertNotNull(wood.get("display"), "display name keeps spriteless rows resolvable");
        assertNull(wood.get("sprite"));
        assertNull(wood.get("tags"));
    }

    @Test
    void iconsRootNullWhenNoIconData() {
        ObjectNode shard = DumpJson.mapper().createObjectNode();
        ObjectNode bare = DumpJson.mapper().createObjectNode();
        bare.put("id", "tfc:wood");
        shard.set("tfc:wood", bare);

        assertNull(RegistryWrites.iconsRoot(shard));
    }

    @Test
    void tabsWritePlainV2Rows(@TempDir Path dir) throws Exception {
        RegistryWrites.writeTabs(
                new DumpLayout(dir),
                List.of(
                        TabEntry.builder()
                                .id("alpha:z")
                                .order(2)
                                .display(Display.of("tab.alpha.z"))
                                .icon("minecraft:stone")
                                .items(List.of("minecraft:stone"))
                                .build(),
                        TabEntry.builder()
                                .id("alpha:a")
                                .order(1)
                                .display(Display.of("tab.alpha.a"))
                                .build()));

        Path file = dir.resolve("registry/tabs.ndjson");
        assertEquals("{\"$v\":2,\"shape\":\"rows\"}", NdjsonFiles.rawLines(file).getFirst());
        List<ObjectNode> rows = NdjsonFiles.rows(file);
        assertEquals(
                List.of("alpha:a", "alpha:z"),
                rows.stream().map(row -> row.get("id").asString()).toList());
        assertEquals("id", NdjsonFiles.fieldNames(rows.getFirst()).getFirst());
        assertEquals(1, rows.getFirst().get("order").asInt());
        assertEquals("tab.alpha.a", rows.getFirst().get("display").get("name").asString());
    }

    @Test
    void categoriesWritePlainV2RowsWithWriterInjectedIds(@TempDir Path dir) throws Exception {
        RegistryWrites.writeCategories(
                new DumpLayout(dir),
                List.of(RecipeCategory.builder()
                        .id("alpha:craft")
                        .order(3)
                        .display(Display.of("recipe.alpha.craft"))
                        .icon("minecraft:crafting_table")
                        .build()));

        Map<String, ObjectNode> rows = NdjsonFiles.rowMap(dir.resolve("registry/recipe_categories.ndjson"));
        ObjectNode row = rows.get("alpha:craft");
        assertNotNull(row);
        assertEquals(3, row.get("order").asInt());
        assertEquals("recipe.alpha.craft", row.get("display").get("name").asString());
        assertEquals("id", NdjsonFiles.fieldNames(row).getFirst());
    }

    @Test
    void groupsWritePlainV2RowsWithWriterInjectedIds(@TempDir Path dir) throws Exception {
        RegistryWrites.writeGroups(
                new DumpLayout(dir),
                Map.of("items", Map.of("alpha:group", new StackGroupValue(null, List.of("alpha:one", "alpha:two")))));

        Map<String, ObjectNode> rows = NdjsonFiles.rowMap(dir.resolve("registry/groups.ndjson"));
        ObjectNode row = rows.get("alpha:group");
        assertNotNull(row);
        assertEquals(
                List.of("alpha:one", "alpha:two"),
                row.get("members").valueStream().map(value -> value.asString()).toList());
        assertEquals("id", NdjsonFiles.fieldNames(row).getFirst());
    }

    @Test
    void tagsWriteEdgeV2Rows(@TempDir Path dir) throws Exception {
        TagEntry tag = new TagEntry(
                "alpha:ingots/iron",
                "items",
                false,
                List.of("alpha:iron_ingot"),
                List.of("recipe/use"),
                List.of("recipe/produced"));
        RegistryWrites.writeTags(new DumpLayout(dir), List.of(tag));

        Path file = dir.resolve("registry/tags.ndjson");
        ObjectNode envelope = NdjsonFiles.envelope(file);
        assertEquals(
                List.of("recipe/use", "recipe/produced"),
                envelope.get("$ids")
                        .valueStream()
                        .map(value -> value.asString())
                        .toList());
        Map<String, ObjectNode> rows = NdjsonFiles.rowMap(file);
        ObjectNode row = rows.get("alpha:items/ingots/iron");
        assertNotNull(row);
        assertEquals("alpha:items/ingots/iron", row.get("id").asString());
        assertEquals("items", row.get("registry").asString());
        assertEquals(0, row.get("usedBy").get(0).asInt());
        assertEquals(1, row.get("producedBy").get(0).asInt());
        assertEquals("alpha:iron_ingot", row.get("members").get(0).asString());
    }
}
