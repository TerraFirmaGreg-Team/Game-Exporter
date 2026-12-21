package team.terrafirmagreg.exporter.storage;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.terrafirmagreg.exporter.config.pack.Storage;
import team.terrafirmagreg.exporter.contract.dto.manifest.PackInfo;
import team.terrafirmagreg.exporter.contract.dto.storage.PublishedSnapshot;
import team.terrafirmagreg.exporter.contract.dto.storage.VersionsIndex;
import team.terrafirmagreg.exporter.dump.io.DumpJson;
import team.terrafirmagreg.exporter.engine.run.RunScope;
import team.terrafirmagreg.exporter.engine.spec.ExportSpec;
import team.terrafirmagreg.exporter.engine.spec.options.ProductOptions;
import team.terrafirmagreg.exporter.storage.local.LocalStorage;
import team.terrafirmagreg.konf.Configs;
import tools.jackson.databind.JsonNode;

class StoragePublishTest {

    @TempDir
    Path tmp;

    private static Storage storageConfig(Path dir, boolean allowVersionMismatch) {
        Storage storage = new Storage();
        var cfg = Configs.memory("json");
        storage.bind(cfg.section("storage"));
        storage.type.set("local");
        storage.dir.set(dir.toString());
        storage.allowVersionMismatch.set(allowVersionMismatch);
        cfg.verify();
        storage.validate();
        return storage;
    }

    private static ExportSpec request(String version) {
        return new ExportSpec(
                Path.of("."),
                Path.of("."),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                new ProductOptions(null, Map.of()),
                new ProductOptions(null, Map.of()),
                "packns",
                "",
                false,
                new PackInfo("pack", version));
    }

    private static Path dumpTree(Path root, String version) throws IOException {
        Files.createDirectories(root);
        Files.write(
                root.resolve("manifest.json"),
                ("{\"pack\":{\"id\":\"pack\",\"version\":\"" + version + "\"}}").getBytes(StandardCharsets.UTF_8));
        return root;
    }

    @Test
    void versionMismatchPropagatesAsPublishFailure() throws IOException {
        Path root = dumpTree(tmp.resolve("dump"), "1.0.0");
        Path store = tmp.resolve("store");
        Path receipt = tmp.resolve("publish.json");
        Storage storage = storageConfig(store, false);

        try (RunScope scope = new RunScope()) {
            assertThrows(
                    PackVersionMismatchException.class,
                    () -> StoragePublish.run(storage, request("2.0.0"), root, scope, receipt));
        }
        assertFalse(Files.exists(store.resolve("pack")));
        assertFalse(Files.exists(receipt));
    }

    @Test
    void allowedVersionMismatchPublishesThroughConfig() throws IOException {
        Path root = dumpTree(tmp.resolve("dump"), "1.0.0");
        Path store = tmp.resolve("store");
        Storage storage = storageConfig(store, true);

        try (RunScope scope = new RunScope()) {
            StoragePublish.run(storage, request("2.0.0"), root, scope);
        }
        assertNotNull(new LocalStorage(store).get("pack/" + StorageSync.VERSIONS));
    }

    @Test
    void publishesSnapshotReceiptAfterSync() throws IOException {
        Path first = dumpTree(tmp.resolve("dump-1"), "1.0.0");
        Path second = dumpTree(tmp.resolve("dump-2"), "2.0.0");
        Path store = tmp.resolve("store");
        Path firstReceipt = tmp.resolve("publish-1.json");
        Path secondReceipt = tmp.resolve("publish-2.json");
        Storage storage = storageConfig(store, false);
        storage.prefix.set("prefix");

        try (RunScope scope = new RunScope()) {
            StoragePublish.run(storage, request("1.0.0"), first, scope, firstReceipt);
        }

        VersionsIndex pointer =
                DumpJson.readValue(store.resolve("prefix/pack/" + StorageSync.VERSIONS), VersionsIndex.class);
        PublishedSnapshot published = pointer.snapshots().get("1.0.0");
        assertNotNull(published);
        assertEquals("1.0.0", pointer.latest());
        JsonNode receipt = DumpJson.readTree(firstReceipt);
        assertEquals("pack", receipt.get("id").asText());
        assertEquals("1.0.0", receipt.get("version").asText());
        assertEquals(published.revision(), receipt.get("revision").asText());
        assertEquals(published.index(), receipt.get("index").asText());
        assertNull(receipt.get("pin"));

        storage.updateLatest.set(false);
        try (RunScope scope = new RunScope()) {
            StoragePublish.run(storage, request("2.0.0"), second, scope, secondReceipt);
        }

        VersionsIndex merged =
                DumpJson.readValue(store.resolve("prefix/pack/" + StorageSync.VERSIONS), VersionsIndex.class);
        PublishedSnapshot pinned = merged.snapshots().get("2.0.0");
        assertNotNull(pinned);
        assertEquals("1.0.0", merged.latest());
        JsonNode pinReceipt = DumpJson.readTree(secondReceipt);
        assertEquals("pack", pinReceipt.get("id").asText());
        assertEquals("2.0.0", pinReceipt.get("version").asText());
        assertEquals(pinned.revision(), pinReceipt.get("revision").asText());
        assertEquals(pinned.index(), pinReceipt.get("index").asText());
        assertEquals("2.0.0", pinReceipt.get("pin").asText());
    }
}
