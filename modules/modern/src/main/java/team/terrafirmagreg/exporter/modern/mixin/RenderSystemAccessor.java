package team.terrafirmagreg.exporter.modern.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderSystem.class)
public interface RenderSystemAccessor {
    @Accessor("shaderTextures")
    static int[] gameExporter$shaderTextures() {
        throw new AssertionError();
    }
}
