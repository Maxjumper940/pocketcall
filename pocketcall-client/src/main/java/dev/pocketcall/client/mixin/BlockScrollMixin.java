package dev.pocketcall.client.mixin;

import dev.pocketcall.client.PocketCallClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No hotbar scrolling while the phone is out and not focused (a focused phone gets the scroll itself). */
@Mixin(MouseHandler.class)
public abstract class BlockScrollMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void pocketcall$scroll(long window, double x, double y, CallbackInfo ci) {
        if (PocketCallClient.phoneBlocksWorld() && !PocketCallClient.isUsingPhone()) ci.cancel();
    }
}
