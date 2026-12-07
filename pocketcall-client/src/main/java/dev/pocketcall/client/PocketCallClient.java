package dev.pocketcall.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pocketcall.common.Protocol;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

public final class PocketCallClient implements ClientModInitializer {
    public static ClientConfig config;
    public static KeyMapping PHONE_KEY;
    private static int tickCounter;

    @Override public void onInitializeClient() {
        config = ClientConfig.load();
        PayloadTypeRegistry.serverboundPlay().register(PocketPayload.TYPE, PocketPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(PocketPayload.TYPE, PocketPayload.CODEC, 1 << 20);
        ClientPlayNetworking.registerGlobalReceiver(PocketPayload.TYPE, (payload, ctx) -> CallState.handle(payload.data()));

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("pocketcall", "pocketcall"));
        PHONE_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.pocketcall.phone", InputConstants.Type.KEYBOARD, InputConstants.KEY_P, category));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> { CallState.reset(); CallState.hello(); });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> CallState.reset());
        ClientTickEvents.END_CLIENT_TICK.register(PocketCallClient::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pocketcall", "phone"), PocketCallClient::renderHud);
    }

    public static String keyName() { return PHONE_KEY.getTranslatedKeyMessage().getString(); }

    private static void tick(Minecraft mc) {
        if (mc.player == null) return;
        while (PHONE_KEY.consumeClick()) {
            if (CallState.phase == CallState.Phase.INCOMING) CallState.accept();
            else if (!(mc.gui.screen() instanceof PhoneScreen)) mc.gui.setScreen(new PhoneScreen());
        }
        tickCounter++;
        if (config.ringtone) {
            if (CallState.phase == CallState.Phase.INCOMING && tickCounter % 20 == 0) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), (tickCounter / 20) % 2 == 0 ? 1.0f : 1.26f, 0.8f));
            } else if (CallState.phase == CallState.Phase.OUTGOING && tickCounter % 40 == 0) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.84f, 0.4f));
            }
        }
        VideoSender.tick(mc);
    }

    public static void cycleSource() {
        int s = config.videoSource;
        for (int i = 0; i < 3; i++) {
            s = (s + 1) % 3;
            if (CallState.allowedSources == 0 || CallState.sourceAllowed(s)) break;
        }
        config.videoSource = s;
        config.save();
        Minecraft mc = Minecraft.getInstance();
        if (s == Protocol.SOURCE_WEBCAM && mc.player != null)
            mc.player.sendSystemMessage(Component.literal("\u00A7c[PocketCall]\u00A7r Webcam selected. Your camera is only used during calls, and a red CAM dot shows whenever it is on."));
        if (CallState.phase == CallState.Phase.ACTIVE) CallState.sendMediaState();
    }

    private static void renderHud(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        // Always-visible capture indicator.
        int src = VideoSender.activeSource();
        if (src != Protocol.SOURCE_NONE) {
            String label = src == Protocol.SOURCE_WEBCAM ? "CAM" : "LIVE";
            int w = g.guiWidth();
            int tw = mc.font.width(label);
            PhoneRenderer.roundRect(g, w - tw - 18, 4, tw + 14, 11, 5, 0xAA000000);
            PhoneRenderer.roundRect(g, w - tw - 15, 7, 5, 5, 2, 0xFFFF3B30);
            g.text(mc.font, label, w - tw - 8, 6, 0xFFFFFFFF, false);
        }
        if (mc.gui.screen() instanceof PhoneScreen) return;
        boolean recentlyEnded = CallState.phase == CallState.Phase.IDLE && CallState.lastEnd != null && System.currentTimeMillis() - CallState.lastEndAt < 3000;
        if (CallState.phase == CallState.Phase.IDLE && !recentlyEnded) return;

        float scale = Math.max(0.5f, Math.min(2f, config.hudScale));
        int h = (int) (Math.min(150, g.guiHeight() * 0.45f) * scale), w = (int) (h * 0.52f);
        float t = (System.currentTimeMillis() % 100000) / 1000f;
        double speed = mc.player.getDeltaMovement().horizontalDistance();
        float walk = (float) Math.min(1.0, speed * 6);
        float bobX = (float) Math.sin(t * 9) * 1.5f * walk;
        float bobY = (float) Math.abs(Math.cos(t * 9)) * 2.5f * walk;
        int x = 10, y = g.guiHeight() - h - 10;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x + w / 2f + bobX, y + h / 2f + bobY);
        if (config.tilt) pose.rotate((float) Math.toRadians(-6));
        pose.translate(-w / 2f, -h / 2f);
        PhoneRenderer.draw(g, 0, 0, w, h, null, 0);
        pose.popMatrix();
    }
}
