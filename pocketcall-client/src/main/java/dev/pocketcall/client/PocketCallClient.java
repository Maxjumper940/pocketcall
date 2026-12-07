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

        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> { CallState.reset(); PhoneState.reset(); tickCounter = 0; CallState.hello(); });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> { CallState.reset(); PhoneState.reset(); });
        ClientTickEvents.END_CLIENT_TICK.register(PocketCallClient::tick);
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> socialConflict(mc, screen));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("pocketcall", "phone"), PocketCallClient::renderHud);
    }

    public static String keyName() { return PHONE_KEY.getTranslatedKeyMessage().getString(); }
    public static boolean isUsingPhone() { return Minecraft.getInstance().gui.screen() instanceof PhoneScreen; }

    /** The phone is in the off hand: its normal first-person item is hidden while the phone is out (render only). */
    public static boolean hideOffhand() { return PhoneState.isOut(); }

    /** While the phone is out the world can't be attacked, mined, used or scrolled. */
    public static boolean phoneBlocksWorld() { Minecraft mc = Minecraft.getInstance(); return mc.player != null && PhoneState.wantsOut(); }

    /** Gives the phone the mouse (cursor appears; clicks and typing go to the phone). */
    public static void focusPhone() { Minecraft mc = Minecraft.getInstance(); if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(new PhoneScreen()); }

    private static void tick(Minecraft mc) {
        if (mc.player == null) return;
        while (PHONE_KEY.consumeClick()) onPhoneKey(mc); // (while focused, P is handled by PhoneScreen and puts the phone away)
        PhoneState.tick();
        if (PhoneState.wantsOut() && tickCounter % 60 == 0) CallState.requestContacts(); // live contact list while the phone is out
        // the server can only answer once our channel registration reached it; say hello again until it does
        if (!CallState.serverSupported && tickCounter % 40 == 0 && tickCounter < 20 * 60) CallState.hello();
        tickCounter++;
        if (config.ringtone) {
            if (CallState.phase == CallState.Phase.INCOMING && tickCounter % 20 == 0)
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), (tickCounter / 20) % 2 == 0 ? 1.0f : 1.26f, 0.8f));
            else if (CallState.phase == CallState.Phase.OUTGOING && tickCounter % 40 == 0)
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.84f, 0.4f));
        }
        VideoSender.tick(mc);
    }


    public static void sendTyped() {
        String text = PhoneState.input.toString().strip();
        if (text.isEmpty() || PhoneState.threadWith == null) return;
        CallState.sendText(PhoneState.threadName, text);
        PhoneState.addText(PhoneState.threadWith, PhoneState.threadName, true, text);
        PhoneState.input.setLength(0);
    }

    public static void cycleSource() {
        int[] order = {Protocol.SOURCE_SELFIE, Protocol.SOURCE_GAME, Protocol.SOURCE_WEBCAM, Protocol.SOURCE_NONE};
        int at = 0;
        for (int i = 0; i < order.length; i++) if (order[i] == config.videoSource) at = i;
        int s = config.videoSource;
        for (int i = 1; i <= order.length; i++) {
            s = order[(at + i) % order.length];
            if (CallState.allowedSources == 0 || CallState.sourceAllowed(s)) break;
        }
        config.videoSource = s;
        config.save();
        Minecraft mc = Minecraft.getInstance();
        if (s == Protocol.SOURCE_WEBCAM && mc.player != null)
            mc.player.sendSystemMessage(Component.literal("\u00A7c[PocketCall]\u00A7r Webcam selected. It is only used during calls; a red CAM dot shows whenever it is on."));
        if (CallState.phase == CallState.Phase.ACTIVE) CallState.sendMediaState();
    }

    static void onPhoneKey(Minecraft mc) {
        if (!PhoneState.wantsOut()) {
            PhoneState.pullOut();
            if (CallState.phase == CallState.Phase.ACTIVE) { PhoneRenderer.inCallView = true; PhoneState.open(PhoneState.App.HOME); }
        }
        focusPhone();
    }

    /**
     * Vanilla binds Social Interactions to P as well, and on a shared key only one mapping gets the press.
     * If that screen opens from the phone's key, swap it for the phone.
     */
    private static void socialConflict(Minecraft mc, net.minecraft.client.gui.screens.Screen screen) {
        if (!(screen instanceof net.minecraft.client.gui.screens.social.SocialInteractionsScreen) || mc.player == null) return;
        if (!mc.options.keySocialInteractions.same(PHONE_KEY)) return;
        mc.execute(() -> {
            if (!(mc.gui.screen() instanceof net.minecraft.client.gui.screens.social.SocialInteractionsScreen)) return;
            mc.gui.setScreen(null);
            onPhoneKey(mc);
        });
    }

    static Matrix3x2f phoneMatrix() { return phoneToScreen == null ? new Matrix3x2f() : new Matrix3x2f(phoneToScreen); }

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
        if (p <= 0.001f) {
            phoneToScreen = null;
            if (CallState.phase == CallState.Phase.ACTIVE) hint(g, mc, "\u25CF In call with " + CallState.peerName + "  \u2022  " + keyName() + " to open", gw, 0xFF34C759);
            return;
        }
        // the phone sits in the OFF hand, held out in front of you with the screen facing you (selfie style)
        boolean phoneRight = mc.options.mainHand().get() != HumanoidArm.RIGHT;
        float scale = (gh * 0.42f / PhoneRenderer.H) * Math.max(0.6f, Math.min(1.3f, config.hudScale));
        float pw = PhoneRenderer.W * scale, ph = PhoneRenderer.H * scale;
        float bottom = gh - 8;
        if (ph > bottom - 8) { scale = (bottom - 8) / PhoneRenderer.H; pw = PhoneRenderer.W * scale; ph = PhoneRenderer.H * scale; }
        float cx = phoneRight ? gw * 0.80f : gw * 0.20f;
        cx = Math.max(pw / 2 + 8, Math.min(gw - pw / 2 - 8, cx));
        float t = (System.currentTimeMillis() % 100000) / 1000f;
        double speed = mc.player.getDeltaMovement().horizontalDistance();
        float walk = (float) Math.min(1.0, speed * 6);
        float bobX = (float) Math.sin(t * 9) * 1.5f * walk, bobY = (float) Math.abs(Math.cos(t * 9)) * 2.0f * walk;
        float topY = bottom - ph + (1 - p) * (ph + 30);

        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx - pw / 2 + bobX, topY + bobY);
        pose.scale(scale, scale);
        if (config.tilt) {
            pose.translate(PhoneRenderer.W / 2f, PhoneRenderer.H);
            pose.rotate((float) Math.toRadians(phoneRight ? -4 : 4));
            pose.mul(new Matrix3x2f(1, phoneRight ? -0.04f : 0.04f, 0, 1, 0, 0)); // slight perspective-like shear
            pose.translate(-PhoneRenderer.W / 2f, -PhoneRenderer.H);
        }
        Matrix3x2f m = new Matrix3x2f(pose);
        pose.popMatrix();

        // the arm, stretched from below the screen edge up to the phone (drawn first, the phone covers the hand)
        Vector2f grip = m.transformPosition(new Vector2f(PhoneRenderer.W / 2f, PhoneRenderer.H * 0.70f));
        float shX = phoneRight ? gw + pw * 0.2f : -pw * 0.2f, shY = gh + ph * 0.55f;
        float dx = shX - grip.x, dy = shY - grip.y, len = (float) Math.sqrt(dx * dx + dy * dy);
        pose.pushMatrix();
        pose.translate(grip.x, grip.y);
        pose.rotate((float) Math.atan2(-dx, dy));
        PhoneRenderer.drawArm(g, phoneRight, pw * 0.55f, len + 10);
        pose.popMatrix();

        pose.pushMatrix();
        pose.set(m);
        phoneToScreen = new Matrix3x2f(m);
        hits.clear();
        PhoneRenderer.draw(g, hits);
        PhoneRenderer.drawFingers(g, phoneRight);
        pose.popMatrix();

        if (isUsingPhone() && PhoneState.app == PhoneState.App.THREAD)
            hint(g, mc, "Type a message  \u2022  Enter to send  \u2022  Esc to put away", gw, 0xFFFFFFFF);
        else if (!isUsingPhone() && PhoneState.wantsOut())
            hint(g, mc, "Press " + keyName() + " or click to use your phone", gw, 0xFFFFFFFF);
    }

    /** One-line hint at the top centre of the screen (never cut off by the hotbar or the screen edge). */
    private static void hint(GuiGraphicsExtractor g, Minecraft mc, String text, int gw, int color) {
        String s = mc.font.plainSubstrByWidth(text, gw - 24);
        int w = mc.font.width(s) + 12;
        int y = PhoneState.banner != null && System.currentTimeMillis() - PhoneState.bannerAt < 4000 ? 26 : 6;
        PhoneRenderer.roundRect(g, gw / 2 - w / 2, y, w, 13, 6, 0xB0000000);
        g.centeredText(mc.font, s, gw / 2, y + 3, color);
    }
}
