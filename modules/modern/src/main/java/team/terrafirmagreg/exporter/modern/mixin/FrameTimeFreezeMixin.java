package team.terrafirmagreg.exporter.modern.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.terrafirmagreg.exporter.modern.texture.RenderFreeze;

@Mixin(Minecraft.class)
public abstract class FrameTimeFreezeMixin {

    @Inject(method = "getFrameTime", at = @At("HEAD"), cancellable = true, require = 0)
    private void gameExporter$freezeFrameTime(CallbackInfoReturnable<Float> cir) {
        if (RenderFreeze.active()) {
            cir.setReturnValue(0f);
        }
    }

    @Inject(method = "getDeltaFrameTime", at = @At("HEAD"), cancellable = true, require = 0)
    private void gameExporter$freezeDeltaFrameTime(CallbackInfoReturnable<Float> cir) {
        if (RenderFreeze.active()) {
            cir.setReturnValue(0f);
        }
    }
}
