package team.terrafirmagreg.exporter.data.recipe.spool;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeEntry;
import team.terrafirmagreg.exporter.data.recipe.spool.SpoolSlicer.BlockBatch;
import team.terrafirmagreg.exporter.data.recipe.spool.SpoolSlicer.SpooledRecipe;
import team.terrafirmagreg.exporter.dump.io.DumpJson;

class RecipeSpoolTest {
    private static final String ENTRY_A =
            "{\"category\":\"test:crafting\",\"order\":5,\"slots\":{\"in0\":{\"type\":\"input\",\"x\":10,\"y\":5,\"ref\":{\"kind\":\"item\",\"id\":\"test:iron\"}}},\"widgets\":[]}";
    private static final String ENTRY_B =
            "{\"category\":\"test:crafting\",\"order\":3,\"slots\":{\"out0\":{\"type\":\"output\",\"x\":90,\"y\":5,\"ref\":{\"kind\":\"item\",\"id\":\"test:steel\"}}},\"widgets\":[]}";

    @Test
    void roundTripPreservesRecords(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        byte[] key = "test:crafting|test:one".getBytes(StandardCharsets.UTF_8);
        byte[] meta = "{\"o\":5}".getBytes(StandardCharsets.UTF_8);
        byte[] entry = "{\"category\":\"test:crafting\"}".getBytes(StandardCharsets.UTF_8);
        spool.write("data/test/recipes/test/crafting", key, meta, entry);
        spool.write("data/test/recipes/test/crafting", key, meta, entry);
        spool.close();

        assertEquals(List.of("data/test/recipes/test/crafting"), spool.partitions());
        List<RecipeSpool.SpooledRecord> records = spool.read("data/test/recipes/test/crafting");
        assertEquals(2, records.size());
        assertArrayEquals(key, records.get(0).key());
        assertArrayEquals(meta, records.get(0).meta());
        assertArrayEquals(entry, records.get(0).entry());
    }

    @Test
    void evictedStreamsReopenWithAppend(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot, 2);
        int partitions = 6;
        int rounds = 3;
        for (int round = 0; round < rounds; round++) {
            for (int p = 0; p < partitions; p++) {
                String partition = "data/test/recipes/test/cat" + p;
                byte[] key = ("test:cat" + p + "|test:r" + round).getBytes(StandardCharsets.UTF_8);
                spool.write(partition, key, meta(round), ENTRY_A.getBytes(StandardCharsets.UTF_8));
            }
        }
        spool.close();

        for (int p = 0; p < partitions; p++) {
            List<RecipeSpool.SpooledRecord> records = spool.read("data/test/recipes/test/cat" + p);
            assertEquals(rounds, records.size(), "partition cat" + p + " lost records on eviction");
            for (int round = 0; round < rounds; round++) {
                assertEquals(
                        "test:cat" + p + "|test:r" + round,
                        new String(records.get(round).key(), StandardCharsets.UTF_8));
            }
        }
    }

    @Test
    void dedupKeepsLastValue(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        String key = "test:crafting|test:dup";
        writeEntry(spool, partition, key, meta(1), ENTRY_A);
        writeEntry(spool, partition, key, meta(2), ENTRY_B);
        spool.close();

        SpoolSlicer slicer = new SpoolSlicer(spool, null);
        List<SpooledRecipe> recipes = slicer.readPartition(partition);
        assertEquals(1, recipes.size());
        assertEquals(2, recipes.get(0).order);
    }

    @Test
    void assembledBlockMatchesCanonicalSerialization(@TempDir Path root) throws Exception {
        RecipeEntry entryA = DumpJson.readValue(new StringReader(ENTRY_A), RecipeEntry.class);
        RecipeEntry entryB = DumpJson.readValue(new StringReader(ENTRY_B), RecipeEntry.class);
        byte[] canonicalA = DumpJson.toCanonicalJsonBytes(entryA);
        byte[] canonicalB = DumpJson.toCanonicalJsonBytes(entryB);

        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";

        writeEntry(spool, partition, "test:crafting|test:zeta", meta(3), canonicalB, ENTRY_B);
        writeEntry(spool, partition, "test:crafting|test:alpha", meta(5), canonicalA, ENTRY_A);
        spool.close();

        SpoolSlicer slicer = new SpoolSlicer(spool, null);
        List<SpooledRecipe> sorted = slicer.readPartition(partition);
        List<BlockBatch> batches = slicer.slice(partition, sorted);
        assertEquals(1, batches.size());
        byte[] assembled = SpoolSlicer.assembleBlock(batches.get(0).entries);

        Map<String, RecipeEntry> expected = new LinkedHashMap<>();
        expected.put("test:zeta", entryB);
        expected.put("test:alpha", entryA);
        byte[] reference = DumpJson.toCanonicalJsonBytes(expected);
        assertEquals(new String(reference, StandardCharsets.UTF_8), new String(assembled, StandardCharsets.UTF_8));
    }

    @Test
    void blockSplittingRespectsRowLimit(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        for (int i = 0; i < 10; i++) {
            writeEntry(spool, partition, "test:crafting|test:r" + i, meta(i), ENTRY_A);
        }
        spool.close();

        SpoolSlicer slicer = new SpoolSlicer(spool, null, 4, Integer.MAX_VALUE);
        List<SpooledRecipe> sorted = slicer.readPartition(partition);
        List<BlockBatch> batches = slicer.slice(partition, sorted);
        assertEquals(3, batches.size());
        assertEquals(4, batches.get(0).entries.size());
        assertEquals(4, batches.get(1).entries.size());
        assertEquals(2, batches.get(2).entries.size());
        assertEquals(partition + "/blocks/0.json", batches.get(0).path);
        assertEquals(partition + "/blocks/2.json", batches.get(2).path);

        assertEquals("test:r0", batches.get(0).entries.get(0).bareId);
        assertEquals(partition + "/blocks/0.json", batches.get(0).entries.get(0).bucket);
        assertEquals(partition + "/blocks/2.json", batches.get(2).entries.get(0).bucket);
    }

    @Test
    void spoolerWritesParseableMeta(@TempDir Path root) throws Exception {
        RecipeEntry entry = DumpJson.readValue(new StringReader(ENTRY_A), RecipeEntry.class);
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        RecipeSpooler spooler = new RecipeSpooler(spool);
        spooler.accept("test:crafting|test:one", entry, null);
        spool.close();
        assertEquals(1, spooler.written());
        assertTrue(spooler.demand().itemIds().contains("test:iron"));

        SpoolSlicer slicer = new SpoolSlicer(spool, null);
        List<SpooledRecipe> recipes = slicer.readPartition("data/test/recipes/test/crafting");
        assertEquals(1, recipes.size());
        SpooledRecipe recipe = recipes.get(0);
        assertEquals("test:one", recipe.bareId);
        assertEquals("test:crafting", recipe.category);
        assertEquals(List.of("test:iron"), recipe.rowInputs);
        assertEquals(List.of("test:iron"), recipe.demandItems);
    }

    @Test
    void spoolerCanonicalizesSlashyIds(@TempDir Path root) throws Exception {
        RecipeEntry entry = DumpJson.readValue(new StringReader(ENTRY_A), RecipeEntry.class);
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        RecipeSpooler spooler = new RecipeSpooler(spool);
        spooler.accept("test:crafting|test:/dup//nested/", entry, null);
        spool.close();
        assertEquals(1, spooler.written());

        SpoolSlicer slicer = new SpoolSlicer(spool, null);
        List<SpooledRecipe> recipes = slicer.readPartition("data/test/recipes/test/crafting");
        assertEquals(1, recipes.size());
        assertEquals("test:dup/nested", recipes.get(0).bareId);
        assertEquals("test:crafting|test:dup/nested", recipes.get(0).scopedKey);
    }

    @Test
    void emptySpoolFileReadsAsNoRecords(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        writeRaw(spoolRoot, partition, new byte[0]);
        assertEquals(List.of(), spool.read(partition));
        spool.close();
    }

    @Test
    void singleByteKeyAndEmptyMetaRoundTrip(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        spool.write(partition, new byte[] {'k'}, new byte[0], new byte[] {'x'});
        spool.close();

        List<RecipeSpool.SpooledRecord> records = spool.read(partition);
        assertEquals(1, records.size());
        assertArrayEquals(new byte[] {'k'}, records.get(0).key());
        assertArrayEquals(new byte[0], records.get(0).meta());
        assertArrayEquals(new byte[] {'x'}, records.get(0).entry());
    }

    @Test
    void handcraftedRecordEndingExactlyAtEofReadsCleanly(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        byte[] key = "test:crafting|test:one".getBytes(StandardCharsets.UTF_8);
        byte[] meta = meta(7);
        byte[] entry = ENTRY_A.getBytes(StandardCharsets.UTF_8);
        writeRaw(spoolRoot, partition, concat(recordBytes(key, meta, entry), recordBytes(key, meta, entry)));
        spool.close();

        List<RecipeSpool.SpooledRecord> records = spool.read(partition);
        assertEquals(2, records.size(), "honest EOF exactly at a record boundary must end the read cleanly");
        assertArrayEquals(key, records.get(1).key());
    }

    @Test
    void multibyteVarintLengthsRoundTrip(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        byte[] key = new byte[300];
        byte[] meta = new byte[2000];
        byte[] entry = new byte[16384];
        Arrays.fill(key, (byte) 'k');
        Arrays.fill(meta, (byte) 'm');
        Arrays.fill(entry, (byte) 'e');
        spool.write(partition, key, meta, entry);
        spool.close();

        List<RecipeSpool.SpooledRecord> records = spool.read(partition);
        assertEquals(1, records.size());
        assertArrayEquals(key, records.get(0).key());
        assertArrayEquals(meta, records.get(0).meta());
        assertArrayEquals(entry, records.get(0).entry());
    }

    @Test
    void truncatedVarintAfterCompleteRecordFails(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        byte[] valid = recordBytes(
                "test:crafting|test:one".getBytes(StandardCharsets.UTF_8),
                meta(1),
                ENTRY_A.getBytes(StandardCharsets.UTF_8));
        // a lone continuation byte after a complete record: the next length varint is cut off mid-encoding
        writeRaw(spoolRoot, partition, concat(valid, new byte[] {(byte) 0x80}));
        spool.close();

        assertThrows(EOFException.class, () -> spool.read(partition));
    }

    @Test
    void truncatedKeyPayloadFails(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        // keyLen = 3 but the file ends after a single key byte
        writeRaw(spoolRoot, partition, new byte[] {0x03, 'a'});
        spool.close();

        assertThrows(EOFException.class, () -> spool.read(partition));
    }

    @Test
    void truncatedMetaPayloadFails(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        // keyLen = 1 'a', metaLen = 4 but only two meta bytes present
        writeRaw(spoolRoot, partition, new byte[] {0x01, 'a', 0x04, 'm', 'm'});
        spool.close();

        assertThrows(EOFException.class, () -> spool.read(partition));
    }

    @Test
    void truncatedEntryPayloadFailsWithTruncationError(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        // keyLen = 1 'a', metaLen = 0, entryLen = 5 but only two entry bytes present:
        // all three lengths decode, so the length-mismatch truncation check must fire
        writeRaw(spoolRoot, partition, new byte[] {0x01, 'a', 0x00, 0x05, 'e', 'e'});
        spool.close();

        EOFException failure = assertThrows(EOFException.class, () -> spool.read(partition));
        assertTrue(
                failure.getMessage() != null && failure.getMessage().contains("Truncated"),
                "truncated payload must surface as a truncation error, got: " + failure.getMessage());
    }

    @Test
    void overlongVarintFails(@TempDir Path root) throws Exception {
        Path spoolRoot = root.resolve("spool");
        RecipeSpool spool = RecipeSpool.open(spoolRoot);
        String partition = "data/test/recipes/test/crafting";
        writeRaw(spoolRoot, partition, new byte[] {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0x01
        });
        spool.close();

        IOException failure = assertThrows(IOException.class, () -> spool.read(partition));
        assertTrue(
                failure.getMessage() != null && failure.getMessage().contains("Varint too long"),
                "overlong varint must be rejected, got: " + failure.getMessage());
    }

    private static Path spoolFile(Path root, String partition) {
        Path file = root;
        for (String segment : partition.split("/")) {
            file = file.resolve(segment);
        }
        return file.resolveSibling(file.getFileName() + ".spool");
    }

    private static void writeRaw(Path root, String partition, byte[] bytes) throws IOException {
        Path file = spoolFile(root, partition);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
    }

    private static byte[] recordBytes(byte[] key, byte[] meta, byte[] entry) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarint(out, key.length);
        out.writeBytes(key);
        writeVarint(out, meta.length);
        out.writeBytes(meta);
        writeVarint(out, entry.length);
        out.writeBytes(entry);
        return out.toByteArray();
    }

    private static void writeVarint(ByteArrayOutputStream out, int value) {
        int v = value;
        while ((v & ~0x7F) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v);
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] out = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, out, first.length, second.length);
        return out;
    }

    private static byte[] meta(int order) {
        return ("{\"o\":" + order + "}").getBytes(StandardCharsets.UTF_8);
    }

    private static void writeEntry(RecipeSpool spool, String partition, String key, byte[] meta, String entryJson)
            throws Exception {
        RecipeEntry parsed = DumpJson.readValue(new StringReader(entryJson), RecipeEntry.class);
        spool.write(partition, key.getBytes(StandardCharsets.UTF_8), meta, DumpJson.toCanonicalJsonBytes(parsed));
    }

    private static void writeEntry(
            RecipeSpool spool, String partition, String key, byte[] meta, byte[] canonical, String entryJson)
            throws Exception {
        spool.write(partition, key.getBytes(StandardCharsets.UTF_8), meta, canonical);
    }
}
