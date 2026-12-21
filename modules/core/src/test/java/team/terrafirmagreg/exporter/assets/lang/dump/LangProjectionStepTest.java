package team.terrafirmagreg.exporter.assets.lang.dump;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.terrafirmagreg.exporter.assets.lang.LangChannels;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.dump.io.NdjsonFiles;
import team.terrafirmagreg.exporter.engine.run.ExecutionOutputs;
import team.terrafirmagreg.exporter.engine.run.RunScope;

class LangProjectionStepTest {
    @TempDir
    Path root;

    @Test
    void writesOwnOnlyOverlayWithoutEnglishFallback() throws Exception {
        Files.createDirectories(root.resolve("registry"));
        Files.writeString(root.resolve("registry/items.json"), "{\"name\":\"item.test.title\"}");
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(
                LangChannels.LANGS,
                Map.of(
                        "en_us", Map.of("item.test.title", "Title"),
                        "fr_fr", Map.of("item.test.title", "Titre")));
        try (RunScope scope = new RunScope()) {
            LangProjectionStep.apply(new DumpLayout(root), outputs, scope);
        }
        assertEquals(Map.of("item.test.title", "Titre"), read("fr_fr/names"));
        assertEquals(Map.of("item.test.title", "Title"), read("en_us/names"));
        List<String> lines = NdjsonFiles.rawLines(root.resolve("lang/fr_fr/names.ndjson"));
        assertEquals("{\"$v\":2,\"shape\":\"rows\",\"kind\":\"strings\"}", lines.getFirst());
        assertEquals("{\"id\":\"item.test.title\",\"v\":\"Titre\"}", lines.get(1));
    }

    @Test
    void postLineRegistryRowsRemainScannable() throws Exception {
        Files.createDirectories(root.resolve("registry"));
        Files.writeString(
                root.resolve("registry/items.ndjson"),
                "{\"$v\":2,\"shape\":\"rows\"}\n"
                        + "{\"id\":\"test:item\",\"display\":{\"name\":{\"translate\":\"item.test.title\"}}}\n");
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(LangChannels.LANGS, Map.of("en_us", Map.of("item.test.title", "Title")));
        try (RunScope scope = new RunScope()) {
            LangProjectionStep.apply(new DumpLayout(root), outputs, scope);
        }
        assertEquals(Map.of("item.test.title", "Title"), read("en_us/names"));
    }

    @Test
    void untranslatedKeysAreAbsentNotCopiedFromEnglish() throws Exception {
        Files.createDirectories(root.resolve("registry"));
        Files.writeString(root.resolve("registry/items.json"), "{\"a\":\"item.test.title\",\"b\":\"item.test.other\"}");
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(
                LangChannels.LANGS,
                Map.of(
                        "en_us", Map.of("item.test.title", "Title", "item.test.other", "Other"),
                        "fr_fr", Map.of("item.test.title", "Titre")));
        try (RunScope scope = new RunScope()) {
            LangProjectionStep.apply(new DumpLayout(root), outputs, scope);
        }
        Map<String, String> fr = read("fr_fr/names");
        assertEquals(Map.of("item.test.title", "Titre"), fr);
        assertFalse(fr.containsKey("item.test.other"));
        assertFalse(Files.exists(root.resolve("lang/fr_fr/names.missing.json")));
        assertFalse(Files.exists(root.resolve("lang/en_us/names.missing.json")));
    }

    @Test
    void recipeBucketExcludesNamesCoveredKeys() throws Exception {
        Files.createDirectories(root.resolve("registry"));
        Files.writeString(root.resolve("registry/items.json"), "{\"name\":\"item.test.title\"}");
        Files.createDirectories(root.resolve("data/test/recipes"));
        Files.writeString(
                root.resolve("data/test/recipes/craft.json"),
                "{\"name\":\"recipe.test.title\",\"item\":\"item.test.title\"}");
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(
                LangChannels.LANGS,
                Map.of(
                        "en_us",
                        Map.of(
                                "item.test.title", "Title",
                                "recipe.test.title", "Recipe")));
        try (RunScope scope = new RunScope()) {
            LangProjectionStep.apply(new DumpLayout(root), outputs, scope);
        }
        assertEquals(Map.of("recipe.test.title", "Recipe"), read("en_us/recipe"));
        assertEquals(Map.of("item.test.title", "Title"), read("en_us/names"));
    }

    @Test
    void questAndGuideScanIntoPluralBuckets() throws Exception {
        Files.createDirectories(root.resolve("data/test/quests"));
        Files.writeString(root.resolve("data/test/quests/data.json"), "{\"title\":\"quest.test.title\"}");
        Files.createDirectories(root.resolve("data/test/guides/book"));
        Files.writeString(root.resolve("data/test/guides/book/page.json"), "{\"title\":\"guide.test.title\"}");
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(
                LangChannels.LANGS,
                Map.of(
                        "en_us",
                        Map.of(
                                "quest.test.title", "Quest",
                                "guide.test.title", "Guide")));
        try (RunScope scope = new RunScope()) {
            LangProjectionStep.apply(new DumpLayout(root), outputs, scope);
        }
        assertEquals(Map.of("quest.test.title", "Quest"), read("en_us/quests"));
        assertEquals(Map.of("guide.test.title", "Guide"), read("en_us/guides"));
    }

    @Test
    void emptyBucketsAreNotWritten() throws Exception {
        Files.createDirectories(root.resolve("registry"));
        Files.writeString(root.resolve("registry/items.json"), "{\"name\":\"item.test.title\"}");
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(LangChannels.LANGS, Map.of("en_us", Map.of("item.test.title", "Title")));
        try (RunScope scope = new RunScope()) {
            LangProjectionStep.apply(new DumpLayout(root), outputs, scope);
        }
        for (String bucket : List.of("recipe", "quests", "guides")) {
            assertFalse(Files.exists(root.resolve("lang/en_us/" + bucket + ".ndjson")), bucket);
        }
        assertTrue(Files.exists(root.resolve("lang/en_us/names.ndjson")));
    }

    @Test
    void escapedSequencesDoNotSwallowFollowingKeys() throws Exception {
        Files.createDirectories(root.resolve("data/test/recipes"));
        Files.writeString(
                root.resolve("data/test/recipes/info.json"),
                "{\"text\":\"first line\nsecond line\",\"component\":{\"extra\":[{\"translate\":\"recipe.test.keyed\"}]},"
                        + "\"other\":{\"translate\":\"recipe.test.later\"}}");
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(
                LangChannels.LANGS,
                Map.of(
                        "en_us",
                        Map.of(
                                "recipe.test.keyed", "Keyed",
                                "recipe.test.later", "Later")));
        try (RunScope scope = new RunScope()) {
            LangProjectionStep.apply(new DumpLayout(root), outputs, scope);
        }
        assertEquals(Map.of("recipe.test.keyed", "Keyed", "recipe.test.later", "Later"), read("en_us/recipe"));
    }

    @Test
    void requiredSourceReadFailurePropagatesIOException() throws Exception {
        var scan = LangProjectionStep.class.getDeclaredMethod("scanFiles", List.class, Set.class, Set.class);
        scan.setAccessible(true);
        InvocationTargetException error = assertThrows(
                InvocationTargetException.class,
                () -> scan.invoke(null, List.of(root.resolve("missing.json")), Set.of("key"), new HashSet<String>()));
        assertInstanceOf(IOException.class, error.getCause());
    }

    private Map<String, String> read(String part) throws Exception {
        return NdjsonFiles.strings(root.resolve("lang/" + part + ".ndjson"));
    }
}
