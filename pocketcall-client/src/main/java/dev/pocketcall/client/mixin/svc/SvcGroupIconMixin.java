package dev.pocketcall.client.mixin.svc;

import dev.pocketcall.client.PocketCallClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Simple Voice Chat (optional): no "group" HUD icon during a PocketCall call (mic/mute icons stay). */
@Pseudo
@Mixin(targets = "de.maxhenkel.voicechat.voice.client.RenderEvents", remap = false)
public abstract class SvcGroupIconMixin {
    @Inject(method = "renderIcon", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void pocketcall$hideGroupIcon(GuiGraphicsExtractor g, Identifier icon, CallbackInfo ci) {
        if (PocketCallClient.hideVoiceGroupUi() && icon != null && icon.getPath().contains("group")) ci.cancel();
    }

    /** ...and no group icon above the other caller's head. */
    @Inject(method = "renderPlayerIcon", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void pocketcall$hideGroupNameIcon(java.util.UUID player, boolean sneaking, net.minecraft.network.chat.Component name, Identifier icon,
                                              com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector nodes, int light, CallbackInfo ci) {
        if (PocketCallClient.hideVoiceGroupUi() && icon != null && icon.getPath().contains("group")) ci.cancel();
    }
}
