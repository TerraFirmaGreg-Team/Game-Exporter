package team.terrafirmagreg.exporter.modern.mixin;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "mezz.jei.library.ingredients.itemStacks.TypedItemStack", remap = false)
public abstract class TypedItemStackMixin {

    @Shadow
    protected abstract ItemStack createItemStackUncached();

    @Inject(method = "getIngredient()Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
    private void gameExporter$bypassSharedCache(CallbackInfoReturnable<ItemStack> cir) {
        cir.setReturnValue(createItemStackUncached());
    }
}
