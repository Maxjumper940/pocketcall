package dev.pocketcall.client.mixin.svc;

import dev.pocketcall.client.PocketCallClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Simple Voice Chat (optional): no group member list on the HUD while a PocketCall call uses its private group. */
@Pseudo
@Mixin(targets = "de.maxhenkel.voicechat.voice.client.GroupChatManager", remap = false)
public abstract class SvcGroupHudMixin {
    @Inject(method = "renderIcons", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void pocketcall$hideGroupList(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (PocketCallClient.hideVoiceGroupUi()) ci.cancel();
    }
}
