package team.terrafirmagreg.exporter.data.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.terrafirmagreg.exporter.data.recipe.capture.RecipeCardImage;
import team.terrafirmagreg.exporter.dump.DumpLayout;
import team.terrafirmagreg.exporter.engine.run.RunScope;

class StreamingCardSinkTest {

    private static RecipeCardImage card(int width, int height, int argb) {
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, argb);
        return new RecipeCardImage(pixels, width, height);
    }

    @Test
    void distinctContentKeepsOwnCanonicalImagePerRecipe(@TempDir Path root) throws Exception {
        DumpLayout layout = new DumpLayout(root);
        try (RunScope scope = new RunScope()) {
            StreamingCardSink sink = new StreamingCardSink(scope, layout);
            sink.accept("test:one", "test:crafting", card(4, 4, 0xFF112233));
            sink.accept("test:two", "test:crafting", card(4, 4, 0xFF445566));
            Map<String, String> srcs = sink.imageSrcs();

            assertEquals("assets/test/textures/recipe/one.webp", srcs.get("test:one"));
            assertEquals("assets/test/textures/recipe/two.webp", srcs.get("test:two"));
            assertTrue(Files.exists(layout.recipeImage("test", "one")));
            assertTrue(Files.exists(layout.recipeImage("test", "two")));
        }
    }

    @Test
    void identicalContentInSameCategoryDedupesToSharedImage(@TempDir Path root) throws Exception {
        DumpLayout layout = new DumpLayout(root);
        try (RunScope scope = new RunScope()) {
            StreamingCardSink sink = new StreamingCardSink(scope, layout);
            sink.accept("test:one", "test:crafting", card(4, 4, 0xFF112233));
            sink.accept("test:two", "test:crafting", card(4, 4, 0xFF112233));
            Map<String, String> srcs = sink.imageSrcs();

            String shared = srcs.get("test:one");
            assertEquals(shared, srcs.get("test:two"), "identical card content must share one image");
            assertTrue(
                    shared.startsWith("assets/test/textures/recipe_category/crafting~") && shared.endsWith(".webp"),
                    shared);
            assertTrue(Files.exists(layout.textureFromId(shared)), shared);
            assertFalse(
                    Files.exists(layout.recipeImage("test", "one")),
                    "the first claimer's own file must be discarded once the card moves to the shared image");
            assertFalse(Files.exists(layout.recipeImage("test", "two")));
        }
    }

    @Test
    void identicalContentInDifferentCategoriesNeverShares(@TempDir Path root) throws Exception {
        DumpLayout layout = new DumpLayout(root);
        try (RunScope scope = new RunScope()) {
            StreamingCardSink sink = new StreamingCardSink(scope, layout);
            sink.accept("test:one", "test:crafting", card(4, 4, 0xFF112233));
            sink.accept("test:two", "test:smelting", card(4, 4, 0xFF112233));
            Map<String, String> srcs = sink.imageSrcs();

            assertEquals("assets/test/textures/recipe/one.webp", srcs.get("test:one"));
            assertEquals("assets/test/textures/recipe/two.webp", srcs.get("test:two"));
            assertTrue(Files.exists(layout.recipeImage("test", "one")));
            assertTrue(Files.exists(layout.recipeImage("test", "two")));
        }
    }

    @Test
    void missingCategoryNeverDedupes(@TempDir Path root) throws Exception {
        DumpLayout layout = new DumpLayout(root);
        try (RunScope scope = new RunScope()) {
            StreamingCardSink sink = new StreamingCardSink(scope, layout);
            sink.accept("test:one", card(4, 4, 0xFF112233));
            sink.accept("test:two", card(4, 4, 0xFF112233));
            Map<String, String> srcs = sink.imageSrcs();

            assertEquals("assets/test/textures/recipe/one.webp", srcs.get("test:one"));
            assertEquals("assets/test/textures/recipe/two.webp", srcs.get("test:two"));
            assertTrue(Files.exists(layout.recipeImage("test", "one")));
            assertTrue(Files.exists(layout.recipeImage("test", "two")));
        }
    }

    @Test
    void thirdIdenticalCardReusesSharedImageWithoutExtraFiles(@TempDir Path root) throws Exception {
        DumpLayout layout = new DumpLayout(root);
        try (RunScope scope = new RunScope()) {
            StreamingCardSink sink = new StreamingCardSink(scope, layout);
            sink.accept("test:one", "test:crafting", card(4, 4, 0xFF112233));
            sink.accept("test:two", "test:crafting", card(4, 4, 0xFF112233));
            sink.accept("test:three", "test:crafting", card(4, 4, 0xFF112233));
            Map<String, String> srcs = sink.imageSrcs();

            String shared = srcs.get("test:one");
            assertEquals(shared, srcs.get("test:two"));
            assertEquals(shared, srcs.get("test:three"));
            assertTrue(Files.exists(layout.textureFromId(shared)), shared);
            assertFalse(Files.exists(layout.recipeImage("test", "one")));
            assertFalse(Files.exists(layout.recipeImage("test", "two")));
            assertFalse(Files.exists(layout.recipeImage("test", "three")));
        }
    }
}
