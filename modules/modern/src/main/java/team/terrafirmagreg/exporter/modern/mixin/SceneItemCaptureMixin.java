package team.terrafirmagreg.exporter.modern.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;

@Mixin(GuiGraphics.class)
public abstract class SceneItemCaptureMixin {

    @Inject(
            method =
                    "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V",
            at = @At("HEAD"),
            cancellable = true)
    private void gameExporter$sceneItem(
            LivingEntity entity,
            Level level,
            ItemStack stack,
            int x,
            int y,
            int seed,
            int blitOffset,
            CallbackInfo ci) {
        GuiGraphics self = (GuiGraphics) (Object) this;
        Matrix4f pose = self.pose().last().pose();
        int itemX = Math.round(x * pose.m00() + pose.m30());
        int itemY = Math.round(y * pose.m11() + pose.m31());
        SceneCapture.recordItem(stack, itemX, itemY);
        if (!SceneCapture.nestedItemRender() && SceneCapture.suppressItemAt(itemX + 8.0, itemY + 8.0)) {
            SceneCapture.recordSuppressedContent(itemX, itemY, 16.0 * pose.m00(), 16.0 * pose.m11());
            ci.cancel();
        }
    }

    @Inject(
            method =
                    "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void gameExporter$sceneDecorations(Font font, ItemStack stack, int x, int y, String text, CallbackInfo ci) {
        if (!SceneCapture.suppressed()) {
            return;
        }
        ci.cancel();
    }
}
