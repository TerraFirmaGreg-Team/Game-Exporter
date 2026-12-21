package team.terrafirmagreg.exporter.modern.mixin;

import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.terrafirmagreg.exporter.contract.text.ConcatRecovery;

@Mixin(ClientLanguage.class)
public abstract class ClientLanguageConcatMixin {

    @Inject(method = "getOrDefault(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", at = @At("RETURN"))
    private void gameExporter$recordConcat(String key, String fallback, CallbackInfoReturnable<String> cir) {
        ConcatRecovery.recordTranslation(key, fallback, cir.getReturnValue());
    }
}
