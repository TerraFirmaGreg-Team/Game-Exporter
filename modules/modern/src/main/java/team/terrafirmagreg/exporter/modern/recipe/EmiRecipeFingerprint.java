package team.terrafirmagreg.exporter.modern.recipe;

import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import lombok.experimental.UtilityClass;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.Recipe;

@UtilityClass
class EmiRecipeFingerprint {

    static String of(EmiRecipe recipe) {
        StringBuilder out = new StringBuilder(256);
        out.append(recipe.getClass().getName()).append('\n');
        try {
            Recipe<?> backing = recipe.getBackingRecipe();
            if (backing != null && backing.getId() != null) {
                out.append("backing=").append(backing.getId()).append('\n');
            }
        } catch (Throwable ignored) {
        }
        append(out, "in", inputs(recipe));
        append(out, "cat", catalysts(recipe));
        append(out, "out", outputs(recipe));
        if (recipe instanceof EmiInfoTextAccess access) {
            EmiInfoText info = access.gameExporter$infoText();
            if (info != null) {
                for (Component paragraph : info.paragraphs()) {
                    if (paragraph != null) {
                        out.append("text=").append(paragraph.getString()).append('\n');
                    }
                }
            }
        }
        return sha256(out.toString());
    }

    private static final Field BASIC_INPUTS = basicField("inputs");
    private static final Field BASIC_CATALYSTS = basicField("catalysts");
    private static final Field BASIC_OUTPUTS = basicField("outputs");

    private static Field basicField(String name) {
        try {
            Field field = BasicEmiRecipe.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (Throwable t) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<? extends EmiIngredient> backing(Field field, EmiRecipe recipe) {
        if (field == null) {
            return null;
        }
        try {
            Object value = field.get(recipe);
            if (value instanceof List<?> list && !list.isEmpty()) {
                return (List<? extends EmiIngredient>) list;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static List<? extends EmiIngredient> inputs(EmiRecipe recipe) {
        List<? extends EmiIngredient> backing = backing(BASIC_INPUTS, recipe);
        if (backing != null) {
            return backing;
        }
        try {
            return recipe.getInputs();
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static List<? extends EmiIngredient> catalysts(EmiRecipe recipe) {
        List<? extends EmiIngredient> backing = backing(BASIC_CATALYSTS, recipe);
        if (backing != null) {
            return backing;
        }
        try {
            return recipe.getCatalysts();
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static List<? extends EmiIngredient> outputs(EmiRecipe recipe) {
        List<? extends EmiIngredient> backing = backing(BASIC_OUTPUTS, recipe);
        if (backing != null) {
            return backing;
        }
        try {
            return recipe.getOutputs();
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static void append(StringBuilder out, String role, List<? extends EmiIngredient> stacks) {
        if (stacks == null) {
            return;
        }
        for (EmiIngredient ingredient : stacks) {
            if (ingredient == null) {
                continue;
            }
            try {
                out.append(role).append('[');
                List<EmiStack> variants = ingredient.getEmiStacks();
                if (variants == null || variants.isEmpty()) {
                    out.append('?');
                } else {
                    for (int i = 0; i < variants.size(); i++) {
                        if (i > 0) {
                            out.append('|');
                        }
                        String id = EmiRecipeSource.stackId(variants.get(i));
                        out.append(id == null ? "?" : id);
                    }
                }
                long amount = ingredient.getAmount();
                if (amount > 1) {
                    out.append('x').append(amount);
                }
                float chance = ingredient.getChance();
                if (chance != 1f) {
                    out.append('%').append(chance);
                }
                out.append("]\n");
            } catch (Throwable t) {
                out.append(role).append("[?]\n");
            }
        }
    }

    private static String sha256(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
