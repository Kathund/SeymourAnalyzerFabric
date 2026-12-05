package schnerry.seymouranalyzer.mixin;

import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import schnerry.seymouranalyzer.gambling.GamblingScreen;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public class GamblingHandMixin {
    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void seymour$hideHandsDuringRoll(CallbackInfo ci) {
        if (GamblingScreen.isRollAnimationActive()) ci.cancel();
    }
}
