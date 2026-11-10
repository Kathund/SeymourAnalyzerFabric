package schnerry.seymouranalyzer.mixin;

import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import schnerry.seymouranalyzer.gambling.GamblingScreen;

@Mixin(ItemInHandRenderer.class)
public class GamblingHandMixin {
    @Inject(method = "submitHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V",
        at = @At("HEAD"), cancellable = true)
    private void seymour$hideHandsDuringRoll(CallbackInfo ci) {
        if (GamblingScreen.isRollAnimationActive()) ci.cancel();
    }
}
