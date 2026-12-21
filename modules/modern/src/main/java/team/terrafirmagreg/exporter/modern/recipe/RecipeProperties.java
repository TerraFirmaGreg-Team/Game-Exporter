package team.terrafirmagreg.exporter.modern.recipe;

import dev.emi.emi.api.recipe.EmiRecipe;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import lombok.experimental.UtilityClass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;

@UtilityClass
class RecipeProperties {
    static Map<String, Object> recipeProperties(EmiRecipe recipe) {
        Map<String, Object> properties = new LinkedHashMap<>();
        try {
            if (!recipe.supportsRecipeTree()) {
                properties.put("recipeTree", false);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (recipe.hideCraftable()) {
                properties.put("hideCraftable", true);
            }
        } catch (Throwable ignored) {
        }
        try {
            Recipe<?> backing = recipe.getBackingRecipe();
            if (backing != null) {
                Map<String, Object> meta = new LinkedHashMap<>();
                ResourceLocation type = ForgeRegistries.RECIPE_TYPES.getKey(backing.getType());
                if (type != null) {
                    meta.put("type", type.toString());
                }
                ResourceLocation serializer = ForgeRegistries.RECIPE_SERIALIZERS.getKey(backing.getSerializer());
                if (serializer != null) {
                    meta.put("serializer", serializer.toString());
                }
                if (!backing.getGroup().isEmpty()) {
                    meta.put("group", backing.getGroup());
                }
                if (!meta.isEmpty()) {
                    properties.put("backing", meta);
                }
            }
        } catch (Throwable ignored) {
        }
        return properties;
    }

    static String categorySlug(String category) {
        String raw = category == null ? "" : category.toLowerCase(Locale.ROOT).replace(':', '_');
        StringBuilder slug = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            slug.append(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '-' || c == '/' ? c : '_');
        }
        return slug.length() == 0 ? "unknown" : slug.toString();
    }
}
