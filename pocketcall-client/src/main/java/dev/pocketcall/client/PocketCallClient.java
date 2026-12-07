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
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import java.util.ArrayList;
import java.util.List;

public final class PocketCallClient implements ClientModInitializer {
    public static ClientConfig config;
    public static KeyMapping PHONE_KEY;
    private static int tickCounter;
    static final List<PhoneRenderer.Hit> hits = new ArrayList<>();
    private static Matrix3x2f phoneToScreen;

    @Override public void onInitializeClient() {
        config = ClientConfig.load();
        PayloadTypeRegistry.serverboundPlay().register(PocketPayload.TYPE, PocketPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().registerLarge(PocketPayload.TYPE, PocketPayload.CODEC, 1 << 20);
        ClientPlayNetworking.registerGlobalReceiver(PocketPayload.TYPE, (payload, ctx) -> CallState.handle(payload.data()));

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("pocketcall", "pocketcall"));
        PHONE_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.pocketcall.phone", InputConstants.Type.KEYBOARD, InputConstants.KEY_P, category));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> { CallState.reset(); PhoneState.reset(); CallState.hello(); });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> { CallState.reset(); PhoneState.reset(); });
        ClientTickEvents.END_CLIENT_TICK.register(PocketCallClient::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pocketcall", "phone"), PocketCallClient::renderHud);
    }

    public static String keyName() { return PHONE_KEY.getTranslatedKeyMessage().getString(); }
    public static boolean isUsingPhone() { return Minecraft.getInstance().gui.screen() instanceof PhoneScreen; }

    /** Hides the vanilla first-person hands/items while the phone is held (render only, inventory untouched). */
    public static boolean hideVanillaHands() { return PhoneState.isOut(); }

    private static void tick(Minecraft mc) {
        if (mc.player == null) return;
        while (PHONE_KEY.consumeClick()) {
            if (!PhoneState.wantsOut()) { PhoneState.pullOut(); use(mc); }
            else if (CallState.phase == CallState.Phase.INCOMING) use(mc);
            else if (!isUsingPhone()) use(mc);
        }
        PhoneState.tick();
        tickCounter++;
        if (config.ringtone) {
            if (CallState.phase == CallState.Phase.INCOMING && tickCounter % 20 == 0)
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), (tickCounter / 20) % 2 == 0 ? 1.0f : 1.26f, 0.8f));
            else if (CallState.phase == CallState.Phase.OUTGOING && tickCounter % 40 == 0)
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.84f, 0.4f));
        }
        VideoSender.tick(mc);
    }

    static void use(Minecraft mc) { if (!isUsingPhone()) mc.gui.setScreen(new PhoneScreen()); }

    public static void sendTyped() {
        String text = PhoneState.input.toString().strip();
        if (text.isEmpty() || PhoneState.threadWith == null) return;
        CallState.sendText(PhoneState.threadName, text);
        PhoneState.addText(PhoneState.threadWith, PhoneState.threadName, true, text);
        PhoneState.input.setLength(0);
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
            mc.player.sendSystemMessage(Component.literal("\u00A7c[PocketCall]\u00A7r Webcam selected. It is only used during calls; a red CAM dot shows whenever it is on."));
        if (CallState.phase == CallState.Phase.ACTIVE) CallState.sendMediaState();
    }

    /** Maps GUI coordinates to phone-local coordinates (null if the phone isn't shown). */
    static Vector2f toPhone(double x, double y) {
        if (phoneToScreen == null) return null;
        Matrix3x2f inv = new Matrix3x2f(phoneToScreen).invert();
        return inv.transformPosition(new Vector2f((float) x, (float) y));
    }

    private static void renderHud(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int gw = g.guiWidth(), gh = g.guiHeight();
        int src = VideoSender.activeSource();
        if (src != Protocol.SOURCE_NONE) { // always-visible capture indicator
            String label = src == Protocol.SOURCE_WEBCAM ? "CAM" : "LIVE";
            int tw = mc.font.width(label);
            PhoneRenderer.roundRect(g, gw - tw - 18, 4, tw + 14, 11, 5, 0xAA000000);
            PhoneRenderer.roundRect(g, gw - tw - 15, 7, 5, 5, 2, 0xFFFF3B30);
            g.text(mc.font, label, gw - tw - 8, 6, 0xFFFFFFFF, false);
        }
        if (PhoneState.banner != null && System.currentTimeMillis() - PhoneState.bannerAt < 4000 && !isUsingPhone()) {
            int bw = Math.min(gw - 20, mc.font.width(PhoneState.banner) + 16);
            PhoneRenderer.roundRect(g, gw / 2 - bw / 2, 6, bw, 16, 8, 0xE01C1C1E);
            g.centeredText(mc.font, mc.font.plainSubstrByWidth(PhoneState.banner, bw - 10), gw / 2, 10, 0xFFFFFFFF);
        }
        float p = PhoneState.progress();
        if (p <= 0.001f) { phoneToScreen = null; return; }

        boolean right = mc.options.mainHand().get() == HumanoidArm.RIGHT;
        float scale = (gh * 0.66f / PhoneRenderer.H) * Math.max(0.5f, Math.min(1.6f, config.hudScale));
        float pw = PhoneRenderer.W * scale;
        float t = (System.currentTimeMillis() % 100000) / 1000f;
        double speed = mc.player.getDeltaMovement().horizontalDistance();
        float walk = (float) Math.min(1.0, speed * 6);
        float bobX = (float) Math.sin(t * 9) * 2.0f * walk, bobY = (float) Math.abs(Math.cos(t * 9)) * 3.0f * walk;
        float cx = right ? gw * 0.64f : gw * 0.36f;
        float topY = gh - PhoneRenderer.H * scale * 0.93f + (1 - p) * gh * 0.8f;

        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx - pw / 2 + bobX, topY + bobY);
        pose.scale(scale, scale);
        if (config.tilt) {
            pose.translate(PhoneRenderer.W / 2f, PhoneRenderer.H);
            pose.rotate((float) Math.toRadians(right ? -6 : 6));
            pose.mul(new Matrix3x2f(1, right ? -0.06f : 0.06f, 0, 1, 0, 0)); // slight perspective-like shear
            pose.translate(-PhoneRenderer.W / 2f, -PhoneRenderer.H);
        }
        phoneToScreen = new Matrix3x2f(pose);
        hits.clear();
        PhoneRenderer.draw(g, hits);
        PhoneRenderer.drawArm(g, right);
        pose.popMatrix();
        if (isUsingPhone() && PhoneState.app == PhoneState.App.THREAD)
            g.centeredText(mc.font, "Type to text \u2022 Enter to send \u2022 Esc to walk", gw / 2, gh - 12, 0xFFDDDDDD);
    }
}
