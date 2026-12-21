package team.terrafirmagreg.exporter.modern.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;
import team.terrafirmagreg.exporter.modern.texture.BlitCapture;

@Mixin(BufferUploader.class)
public abstract class BlitUploadMixin {

    @Inject(
            method =
                    "upload(Lcom/mojang/blaze3d/vertex/BufferBuilder$RenderedBuffer;)Lcom/mojang/blaze3d/vertex/VertexBuffer;",
            at = @At("HEAD"),
            cancellable = true)
    private static void gameExporter$blitUpload(
            BufferBuilder.RenderedBuffer buffer, CallbackInfoReturnable<VertexBuffer> cir) {
        if (BlitCapture.suppressSlotFluid(buffer.drawState().format())) {
            SceneCapture.recordSuppressedContent();
            buffer.release();
            cir.setReturnValue(null);
            return;
        }
        if (!BlitCapture.active()) {
            return;
        }
        if (BlitCapture.onUpload(buffer)) {
            buffer.release();
            cir.setReturnValue(null);
        }
    }
}
