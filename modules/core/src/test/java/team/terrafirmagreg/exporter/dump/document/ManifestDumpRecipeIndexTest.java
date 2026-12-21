package team.terrafirmagreg.exporter.dump.document;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.terrafirmagreg.exporter.contract.dto.manifest.DumpManifest;
import team.terrafirmagreg.exporter.contract.dto.manifest.PackInfo;
import team.terrafirmagreg.exporter.contract.dto.recipe.RecipeEntry;
import team.terrafirmagreg.exporter.data.recipe.RecipeChannels;
import team.terrafirmagreg.exporter.data.recipe.RecipeProjection;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.dump.artifact.ArtifactCatalogBuilder;
import team.terrafirmagreg.exporter.dump.io.NdjsonFiles;
import team.terrafirmagreg.exporter.engine.run.ExecutionOutputs;
import team.terrafirmagreg.exporter.engine.spec.ExportSpec;
import team.terrafirmagreg.exporter.engine.spec.ProductId;
import team.terrafirmagreg.exporter.engine.spec.options.ProductOptions;
import tools.jackson.databind.node.ObjectNode;

class ManifestDumpRecipeIndexTest {
    @TempDir
    Path root;

    private static RecipeProjection projection() {
        Map<String, RecipeEntry> recipes = new LinkedHashMap<>();
        recipes.put(
                "r:zulu",
                RecipeEntry.builder().category("a:craft").order(0).w(10).h(20).build());
        recipes.put(
                "r:alpha",
                RecipeEntry.builder().category("a:craft").order(1).w(30).h(40).build());
        return RecipeProjection.build(recipes, Map.of());
    }

    @Test
    void rowsArrayWritesSortedPreparedNdjsonRows() throws Exception {
        RecipeProjection projection = projection();

        ManifestDump.writeRecipeIndexes(new DumpLayout(root), projection);

        String relative = RecipeProjection.rowsPath("a:craft");
        assertEquals("data/a/index/recipes/craft.ndjson", relative);
        assertFalse(Files.exists(root.resolve("data/a/index/recipes/craft.json")));
        Path file = root.resolve(relative);
        List<String> lines = NdjsonFiles.rawLines(file);
        assertEquals("{\"$v\":2,\"shape\":\"rows\",\"kind\":\"prepared\"}", lines.getFirst());
        assertEquals(
                "{\"id\":\"r:alpha\",\"bucket\":\"data/r/recipes/a/craft/blocks/0.json\","
                        + "\"category\":\"a:craft\",\"h\":40,\"inputs\":[],\"order\":1,\"outputs\":[],\"w\":30}",
                lines.get(1));
        assertEquals(
                "{\"id\":\"r:zulu\",\"bucket\":\"data/r/recipes/a/craft/blocks/0.json\","
                        + "\"category\":\"a:craft\",\"h\":20,\"inputs\":[],\"order\":0,\"outputs\":[],\"w\":10}",
                lines.get(2));
        Map<String, ObjectNode> rows = NdjsonFiles.rowMap(file);
        assertEquals(List.of("r:alpha", "r:zulu"), rows.keySet().stream().toList());
        assertEquals("id", NdjsonFiles.fieldNames(rows.get("r:alpha")).getFirst());
    }

    @Test
    void resolveIndexWritesEnvelopeTablesAndCompressedRows() throws Exception {
        ManifestDump.writeRecipeIndexes(new DumpLayout(root), projection());

        List<String> lines = NdjsonFiles.rawLines(root.resolve("registry/recipes.ndjson"));
        assertEquals(
                "{\"$v\":2,\"shape\":\"rows\",\"$buckets\":[\"data/r/recipes/a/craft/blocks/0.json\"],"
                        + "\"$categories\":[\"a:craft\"]}",
                lines.getFirst());
        assertEquals("{\"id\":\"r:alpha\",\"rows\":[[0,0,30,40]]}", lines.get(1));
        assertEquals("{\"id\":\"r:zulu\",\"rows\":[[0,0,10,20]]}", lines.get(2));
    }

    @Test
    void supportingManifestTypesPointAtNdjsonRows() throws Exception {
        ExecutionOutputs outputs = new ExecutionOutputs();
        outputs.contribute(RecipeChannels.PROJECTION, projection());
        ExportSpec spec = new ExportSpec(
                root,
                root,
                List.of(),
                List.of(),
                List.of(),
                List.of("en_us"),
                ProductOptions.defaults(ProductId.ASSETS),
                ProductOptions.defaults(ProductId.DATA),
                "",
                "test",
                false,
                new PackInfo("test", "1"));

        DumpManifest manifest = ManifestDump.writeSupporting(
                new DumpLayout(root),
                "test",
                "test",
                spec,
                Map.of(),
                outputs,
                new ArtifactCatalogBuilder().snapshot(),
                null,
                "test-generation",
                Map.of());

        assertEquals(1, manifest.indexes().recipes().types().size());
        assertEquals(
                "data/a/index/recipes/craft.ndjson",
                manifest.indexes().recipes().types().getFirst().rows());
        assertTrue(Files.exists(root.resolve("data/a/index/recipes/craft.ndjson")));
    }
}
