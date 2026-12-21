package team.terrafirmagreg.exporter.modern.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;

@Mixin(ItemRenderer.class)
public abstract class SceneItemModelMixin {

    private static final String RENDER =
            "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V";

    @Inject(method = RENDER, at = @At("HEAD"), cancellable = true)
    private void gameExporter$sceneItemModel(
            ItemStack stack,
            ItemDisplayContext context,
            boolean leftHand,
            PoseStack pose,
            MultiBufferSource buffer,
            int light,
            int overlay,
            BakedModel model,
            CallbackInfo ci) {
        double x = pose.last().pose().m30();
        double y = pose.last().pose().m31();
        if (!SceneCapture.enterItemRenderAt(x, y)) {
            SceneCapture.recordSuppressedContent();
            ci.cancel();
        }
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private void gameExporter$sceneItemModelEnd(
            ItemStack stack,
            ItemDisplayContext context,
            boolean leftHand,
            PoseStack pose,
            MultiBufferSource buffer,
            int light,
            int overlay,
            BakedModel model,
            CallbackInfo ci) {
        SceneCapture.exitItemRender();
    }

    @Inject(
            method =
                    "renderModelLists(Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/item/ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void gameExporter$sceneModelLists(
            BakedModel model,
            ItemStack stack,
            int light,
            int overlay,
            PoseStack pose,
            VertexConsumer consumer,
            CallbackInfo ci) {
        if (SceneCapture.suppressDirectItemAt(
                pose.last().pose().m30(), pose.last().pose().m31())) {
            SceneCapture.recordSuppressedContent();
            ci.cancel();
        }
    }

    @Inject(
            method =
                    "renderQuadList(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Ljava/util/List;Lnet/minecraft/world/item/ItemStack;II)V",
            at = @At("HEAD"),
            cancellable = true)
    private void gameExporter$sceneQuadList(
            PoseStack pose,
            VertexConsumer consumer,
            List<BakedQuad> quads,
            ItemStack stack,
            int light,
            int overlay,
            CallbackInfo ci) {
        if (SceneCapture.suppressDirectItemAt(
                pose.last().pose().m30(), pose.last().pose().m31())) {
            SceneCapture.recordSuppressedContent();
            ci.cancel();
        }
    }
}
