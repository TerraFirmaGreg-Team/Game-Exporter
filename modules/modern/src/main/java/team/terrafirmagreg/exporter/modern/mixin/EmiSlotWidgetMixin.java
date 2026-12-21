package team.terrafirmagreg.exporter.modern.mixin;

import dev.emi.emi.api.widget.SlotWidget;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import team.terrafirmagreg.exporter.modern.model.SceneCapture;

@Mixin(value = SlotWidget.class, remap = false)
public abstract class EmiSlotWidgetMixin {

    @Inject(method = "drawStack", at = @At("HEAD"))
    private void gameExporter$standardStackRender(
            GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        SceneCapture.recordStandardStackRender();
    }
}
