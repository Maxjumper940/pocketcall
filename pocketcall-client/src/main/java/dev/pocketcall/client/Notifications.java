package dev.pocketcall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;

import java.util.UUID;

/**
 * iOS-style banners at the top right of the game screen: incoming texts (slide down, stay ~4 s, slide up) and the
 * incoming FaceTime call while the phone is away (accept / decline by key, there is no cursor in game).
 */
public final class Notifications {
    record Note(UUID face, String title, String body, long at) {}
    static final long SHOW_MS = 4200, SLIDE_MS = 260;
    private static Note current;

    private Notifications() {}

    public static void message(UUID from, String name, String text) { current = new Note(from, name, text, System.currentTimeMillis()); }
    public static void clear() { current = null; }

    static void draw(GuiGraphicsExtractor g, Minecraft mc, int gw, int gh) {
        long now = System.currentTimeMillis();
        if (CallState.phase == CallState.Phase.INCOMING && !PhoneState.wantsOut()) {
            float e = ease((now - CallState.phaseSince) / (float) SLIDE_MS);
            banner(g, mc.font, gw, CallState.peer, CallState.peerName, "FaceTime Video", e, true, RingIndicator.shake());
            return;
        }
        if (current == null) return;
        long age = now - current.at();
        if (age > SHOW_MS) { current = null; return; }
        float e = Math.min(ease(age / (float) SLIDE_MS), ease((SHOW_MS - age) / (float) SLIDE_MS));
        banner(g, mc.font, gw, current.face(), current.title(), current.body(), e, false, 0);
    }

    private static float ease(float t) { t = Math.max(0, Math.min(1, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }

    private static void banner(GuiGraphicsExtractor g, Font f, int gw, UUID face, String title, String body, float e, boolean call, float shake) {
        int w = Math.min(190, gw - 16), h = call ? 34 : 30;
        int x = gw - w - 6 + Math.round(shake * 1.5f), y = Math.round(6 - (1 - e) * (h + 10));
        PhoneRenderer.roundRect(g, x - 1, y - 1, w + 2, h + 2, 11, 0x33000000);
        PhoneRenderer.roundRect(g, x, y, w, h, 10, 0xF8F7F7FA);
        int fs = 18;
        PlayerFaceExtractor.extractRenderState(g, PhoneRenderer.skin(face), x + 7, y + (h - fs) / 2, fs);
        int tx = x + 7 + fs + 7, textW = w - (tx - x) - (call ? 50 : 8);
        g.text(f, f.plainSubstrByWidth(title, textW), tx, y + (h / 2) - 9, 0xFF000000, false);
        var pose = g.pose();
        pose.pushMatrix(); pose.translate(tx, y + h / 2f + 2); pose.scale(0.8f, 0.8f);
        g.text(f, f.plainSubstrByWidth(body, (int) (textW / 0.8f)), 0, 0, 0xFF6E6E73, false);
        pose.popMatrix();
        if (call) {
            int cy = y + h / 2 - 3, gx = x + w - 15, rx = gx - 24;
            PhoneRenderer.circle(g, f, rx, cy, 18, PhoneRenderer.END_RED, "\u2715", 0xFFFFFFFF, null, null);
            PhoneRenderer.circle(g, f, gx, cy, 18, PhoneRenderer.GREEN, "\u260E", 0xFFFFFFFF, null, null);
            PhoneRenderer.small(g, f, PocketCallClient.DECLINE_KEY.getTranslatedKeyMessage().getString(), rx, cy + 11, 0xFF6E6E73);
            PhoneRenderer.small(g, f, PocketCallClient.PHONE_KEY.getTranslatedKeyMessage().getString(), gx, cy + 11, 0xFF6E6E73);
        }
    }
}
