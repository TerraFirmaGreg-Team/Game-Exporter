package team.terrafirmagreg.exporter.dump;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DumpLayoutTest {

    @Test
    void recipeImageSrcIsCanonicalTexturePath() {
        assertEquals("textures/recipe/bender/foo.webp", DumpLayout.recipeImageSrc("bender/foo"));
    }

    @Test
    void recipeImageSrcStripsJsonAndWebpExtensions() {
        assertEquals("textures/recipe/bender/foo.webp", DumpLayout.recipeImageSrc("bender/foo.json"));
        assertEquals("textures/recipe/bender/foo.webp", DumpLayout.recipeImageSrc("bender/foo.webp"));
        assertEquals("textures/recipe/bender/foo.webp", DumpLayout.recipeImageSrc("bender/foo.webp.json"));
    }

    @Test
    void recipeImageSrcNormalizesBackslashes() {
        assertEquals("textures/recipe/bender/foo.webp", DumpLayout.recipeImageSrc("bender\\foo"));
    }

    @Test
    void namespacedRecipeImageSrcHasSingleCanonicalPrefix() {
        assertEquals("assets/gtceu/textures/recipe/bender/foo.webp", DumpLayout.recipeImageSrc("gtceu", "bender/foo"));
    }

    @Test
    void namespacedRecipeImageSrcStripsExtensionsAndLowercasesNamespace() {
        assertEquals(
                "assets/gtceu/textures/recipe/bender/foo.webp", DumpLayout.recipeImageSrc("GTCEU", "bender/foo.json"));
    }

    @Test
    void recipeImageSrcRejectsTraversalAndBlank() {
        for (String bad : new String[] {"../evil", "a/../b", "/abs/path", "trailing/", "", "  "}) {
            assertThrows(IllegalArgumentException.class, () -> DumpLayout.recipeImageSrc(bad), bad);
            assertThrows(IllegalArgumentException.class, () -> DumpLayout.recipeImageSrc("gtceu", bad), bad);
        }
        assertThrows(IllegalArgumentException.class, () -> DumpLayout.recipeImageSrc(null));
        assertThrows(IllegalArgumentException.class, () -> DumpLayout.recipeImageSrc("gtceu", null));
    }

    @Test
    void recipeImageSrcRejectsUnsafeNamespaces() {
        for (String bad : new String[] {"", "a/b", "a\\b", "a:b", "a..b"}) {
            assertThrows(IllegalArgumentException.class, () -> DumpLayout.recipeImageSrc(bad, "bender/foo"), bad);
        }
    }

    @Test
    void recipeImageFileMatchesNamespacedSrc(@TempDir Path root) {
        DumpLayout layout = new DumpLayout(root);
        Path file = layout.recipeImage("gtceu", "bender/foo");
        String normalized = file.toString().replace('\\', '/');
        assertTrue(normalized.endsWith("assets/gtceu/textures/recipe/bender/foo.webp"), normalized);
        assertEquals(
                DumpLayout.recipeImageSrc("gtceu", "bender/foo"),
                layout.relative(file),
                "on-disk recipe image must round-trip to the same canonical src the dump references");
    }

    @Test
    void textureFromIdResolvesAssetsPrefixedForm(@TempDir Path root) {
        DumpLayout layout = new DumpLayout(root);
        Path file = layout.textureFromId("assets/gtceu/textures/foo/bar.png");
        assertTrue(file.toString().replace('\\', '/').endsWith("assets/gtceu/textures/foo/bar.webp"), file.toString());
    }

    @Test
    void textureFromIdResolvesNamespacedForm(@TempDir Path root) {
        DumpLayout layout = new DumpLayout(root);
        Path byId = layout.textureFromId("gtceu:foo/bar.png");
        Path byAssets = layout.textureFromId("assets/gtceu/textures/foo/bar.png");
        assertEquals(byAssets, byId);
        assertTrue(byId.toString().replace('\\', '/').endsWith("assets/gtceu/textures/foo/bar.webp"), byId.toString());
    }

    @Test
    void textureFromIdDefaultsToMinecraftNamespace(@TempDir Path root) {
        DumpLayout layout = new DumpLayout(root);
        Path file = layout.textureFromId("foo/bar.png");
        assertTrue(
                file.toString().replace('\\', '/').endsWith("assets/minecraft/textures/foo/bar.webp"), file.toString());
    }

    @Test
    void textureFromIdStripsRedundantTexturesPrefix(@TempDir Path root) {
        DumpLayout layout = new DumpLayout(root);
        assertEquals(layout.textureFromId("gtceu:foo/bar.png"), layout.textureFromId("gtceu:textures/foo/bar.png"));
    }

    @Test
    void textureFromIdKeepsWebpExtension(@TempDir Path root) {
        DumpLayout layout = new DumpLayout(root);
        Path file = layout.textureFromId("assets/gtceu/textures/foo/bar.webp");
        assertTrue(file.toString().replace('\\', '/').endsWith("assets/gtceu/textures/foo/bar.webp"), file.toString());
    }
}
