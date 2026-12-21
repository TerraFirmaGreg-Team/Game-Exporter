package team.terrafirmagreg.exporter.data.registry.dump;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.terrafirmagreg.exporter.contract.dto.entry.ItemEntry;
import team.terrafirmagreg.exporter.contract.dto.entry.SpriteEntry;
import team.terrafirmagreg.exporter.contract.text.Display;
import team.terrafirmagreg.exporter.contract.text.DumpText;
import team.terrafirmagreg.exporter.data.registry.RegistryChannels;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.dump.io.NdjsonFiles;
import team.terrafirmagreg.exporter.engine.run.ExecutionOutputs;
import team.terrafirmagreg.exporter.engine.run.RunScope;
import tools.jackson.databind.node.ObjectNode;

class RegistryLinkStepTest {
    @TempDir
    Path root;

    @Test
    void writesUniformRegistryDocumentsAsV2Rows() throws Exception {
        ItemEntry item = ItemEntry.builder()
                .id("alpha:ingot")
                .maxCount(64)
                .display(Display.of("item.alpha.ingot", List.of(DumpText.text("Tooltip"))))
                .sprite(new SpriteEntry("assets/alpha/textures/atlas/items.webp", 1, 2, 16, 16, 128, 128, null, null))
                .usedBy(List.of("recipe/use"))
                .producedBy(List.of("recipe/produced"))
                .build();
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(RegistryChannels.ITEMS, List.of(item));

        try (RunScope scope = new RunScope()) {
            RegistryLinkStep.apply(new DumpLayout(root), outputs, scope);
        }

        Path shard = root.resolve("registry/items/alpha.ndjson");
        assertEquals(
                "{\"$v\":2,\"shape\":\"rows\"}", NdjsonFiles.rawLines(shard).getFirst());
        ObjectNode row = NdjsonFiles.rowMap(shard).get("alpha:ingot");
        assertNotNull(row);
        assertEquals(64, row.get("maxCount").asInt());
        assertNull(row.get("display"));
        assertNull(row.get("sprite"));
        assertNull(row.get("usedBy"));
        assertEquals("id", NdjsonFiles.fieldNames(row).getFirst());

        ObjectNode merged =
                NdjsonFiles.rowMap(root.resolve("registry/items.ndjson")).get("alpha:ingot");
        assertNotNull(merged);
        assertEquals(64, merged.get("maxCount").asInt());

        Path uses = root.resolve("registry/items/alpha.uses.ndjson");
        assertEquals(
                List.of("recipe/use", "recipe/produced"),
                NdjsonFiles.envelope(uses)
                        .get("$ids")
                        .valueStream()
                        .map(value -> value.asString())
                        .toList());
        ObjectNode useRow = NdjsonFiles.rowMap(uses).get("alpha:ingot");
        assertNotNull(useRow);
        assertEquals(0, useRow.get("usedBy").get(0).asInt());
        assertEquals(1, useRow.get("producedBy").get(0).asInt());

        Path icons = root.resolve("registry/items.icons.ndjson");
        ObjectNode page = (ObjectNode) NdjsonFiles.envelope(icons).get("$pages").get(0);
        assertEquals("assets/alpha/textures/atlas/items.webp", page.get("image").asString());
        assertEquals(128, page.get("pw").asInt());
        ObjectNode iconRow = NdjsonFiles.rowMap(icons).get("alpha:ingot");
        assertNotNull(iconRow);
        assertEquals("item.alpha.ingot", iconRow.get("display").get("name").asString());
        assertNull(iconRow.get("display").get("tooltip"));
        assertEquals(0, iconRow.get("sprite").get("p").asInt());
        assertEquals(1, iconRow.get("sprite").get("x").asInt());
        assertNull(iconRow.get("sprite").get("image"));

        ObjectNode tooltipRow = NdjsonFiles.rowMap(root.resolve("registry/items/alpha.tooltips.ndjson"))
                .get("alpha:ingot");
        assertNotNull(tooltipRow);
        assertEquals(
                "Tooltip",
                tooltipRow.get("display").get("tooltip").get(0).get("text").asString());
    }
}
