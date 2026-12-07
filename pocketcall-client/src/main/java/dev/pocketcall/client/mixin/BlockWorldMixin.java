package dev.pocketcall.client.mixin;

import dev.pocketcall.client.PocketCallClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While the phone is out you are "on your phone": no attacking, mining, using/placing or picking blocks. A click focuses the phone instead. */
@Mixin(Minecraft.class)
public abstract class BlockWorldMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void pocketcall$attack(CallbackInfoReturnable<Boolean> cir) {
        if (PocketCallClient.phoneBlocksWorld()) { PocketCallClient.focusPhone(); cir.setReturnValue(false); }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void pocketcall$use(CallbackInfo ci) {
        if (PocketCallClient.phoneBlocksWorld()) { PocketCallClient.focusPhone(); ci.cancel(); }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void pocketcall$mine(boolean leftDown, CallbackInfo ci) {
        if (PocketCallClient.phoneBlocksWorld()) ci.cancel();
    }

    @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
    private void pocketcall$pick(CallbackInfo ci) {
        if (PocketCallClient.phoneBlocksWorld()) ci.cancel();
    }
}
