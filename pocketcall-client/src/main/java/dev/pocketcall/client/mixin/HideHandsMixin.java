package dev.pocketcall.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.pocketcall.client.PocketCallClient;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the phone is out, the off-hand's normal first-person item is not drawn (the phone is in that hand). Render only. */
@Mixin(ItemInHandRenderer.class)
public abstract class HideHandsMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void pocketcall$hideOffhand(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing,
                                        ItemStack stack, float equip, PoseStack pose, SubmitNodeCollector nodes, int light, CallbackInfo ci) {
        if (hand == InteractionHand.OFF_HAND && PocketCallClient.hideOffhand()) ci.cancel();
    }
}
