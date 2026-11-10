package schnerry.seymouranalyzer.mixin;

import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import schnerry.seymouranalyzer.gambling.GamblingScreen;

@Mixin(Hud.class)
public class GamblingHudMixin {
    @Inject(method = "extractItemHotbar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
        at = @At("HEAD"), cancellable = true)
    private void seymour$hideHotbarDuringRoll(CallbackInfo ci) {
        if (GamblingScreen.isRollAnimationActive()) ci.cancel();
    }

    @Inject(method = "extractSelectedItemName(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
        at = @At("HEAD"), cancellable = true)
    private void seymour$hideHeldItemNameDuringRoll(CallbackInfo ci) {
        if (GamblingScreen.isRollAnimationActive()) ci.cancel();
    }
}
