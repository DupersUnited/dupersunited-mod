package wtf.dupers.dupersunited.mixin.glitcha;

import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.modules.exploit.AutoSignModule;
import wtf.dupers.dupersunited.modules.exploit.AnySignModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractSignEditScreen.class)
public class AbstractSignEditScreenMixin {
    @Shadow @Final private String[] messages;

    @Inject(method = "init", at = @At("TAIL"))
    private void dupersunited$writeSign(CallbackInfo ci) {
        if (!MainClient.MODULE_MANAGER.isEnabled(AutoSignModule.class)) return;

        String[] lines = MainClient.MODULE_MANAGER.getModule(AutoSignModule.class).getLines();
        System.arraycopy(lines, 0, messages, 0, Math.min(lines.length, messages.length));
    }

    @Inject(method = "lambda$init$2", at = @At("HEAD"), cancellable = true)
    private void dupersunited$allowAnySignText(String s, CallbackInfoReturnable<Boolean> cir) {
        if (MainClient.MODULE_MANAGER.isEnabled(AnySignModule.class)) {
            cir.setReturnValue(true);
        }
    }
}
