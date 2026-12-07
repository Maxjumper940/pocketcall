package dev.pocketcall.client.mixin;

import dev.pocketcall.client.PocketCallClient;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the phone is out, the normal first-person hand + held item are not drawn (nothing in the inventory changes). */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HideHandsMixin {
    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void pocketcall$hideWhilePhoneOut(CallbackInfo ci) {
        if (PocketCallClient.hideVanillaHands()) ci.cancel();
    }
}
