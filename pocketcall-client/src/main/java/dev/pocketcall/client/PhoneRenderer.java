package dev.pocketcall.client;

import dev.pocketcall.common.Protocol;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.List;
import java.util.UUID;

/** Draws the red phone. Used both on the HUD (passive) and in {@link PhoneScreen} (clickable). */
public final class PhoneRenderer {
    public record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) { return mx >= x && my >= y && mx < x + w && my < y + h; }
    }

    static final int RED = 0xFFC8102E, RED_LIGHT = 0xFFE0283F, RED_DARK = 0xFF8E0B20;
    static final int BLACK = 0xFF0B0B0F, WHITE = 0xFFFFFFFF, GREY = 0xFFB8B8C0, GREEN = 0xFF34C759, END_RED = 0xFFFF3B30;

    private PhoneRenderer() {}

    public static PlayerSkin skin(UUID id) {
        Minecraft mc = Minecraft.getInstance();
        if (id != null && mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(id);
            if (info != null) return info.getSkin();
        }
        return id == null ? DefaultPlayerSkin.getDefaultSkin() : DefaultPlayerSkin.get(id);
    }

    static void roundRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        r = Math.min(r, Math.min(w, h) / 2);
        g.fill(x + r, y, x + w - r, y + h, color);
        for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
            g.fill(x + inset, y + i, x + r, y + i + 1, color);
            g.fill(x + w - r, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + r, y + h - i, color);
            g.fill(x + w - r, y + h - i - 1, x + w - inset, y + h - i, color);
        }
        g.fill(x, y + r, x + r, y + h - r, color);
        g.fill(x + w - r, y + r, x + w, y + h - r, color);
    }

    static void circleButton(GuiGraphicsExtractor g, Font font, int cx, int cy, int d, int bg, String label, List<Hit> hits, Runnable action) {
        roundRect(g, cx - d / 2, cy - d / 2, d, d, d / 2, bg);
        g.centeredText(font, label, cx, cy - 4, WHITE);
        if (hits != null && action != null) hits.add(new Hit(cx - d / 2, cy - d / 2, d, d, action));
    }

    /** Covers the rect with a texture, cropping to keep its aspect ratio. */
    static void cover(GuiGraphicsExtractor g, net.minecraft.resources.Identifier tex, int x, int y, int w, int h, int tw, int th) {
        float rx = (float) w / h, rt = (float) tw / th;
        float u0 = 0, u1 = 1, v0 = 0, v1 = 1;
        if (rt > rx) { float keep = rx / rt; u0 = (1 - keep) / 2; u1 = 1 - u0; }
        else { float keep = rt / rx; v0 = (1 - keep) / 2; v1 = 1 - v0; }
        g.blit(tex, x, y, x + w, y + h, u0, u1, v0, v1);
    }

    /**
     * Draws the phone with its top-left at (x, y). When {@code hits} is non-null, clickable regions are recorded.
     * {@code contactsScroll} is only used in the idle (contacts) view.
     */
    public static void draw(GuiGraphicsExtractor g, int x, int y, int w, int h, List<Hit> hits, int contactsScroll) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int bezel = Math.max(3, w / 24);
        // body + subtle edge highlight
        roundRect(g, x - 1, y - 1, w + 2, h + 2, w / 6 + 1, RED_DARK);
        roundRect(g, x, y, w, h, w / 6, RED);
        g.fill(x + w / 6, y + 1, x + w - w / 6, y + 2, RED_LIGHT);
        int sx = x + bezel, sy = y + bezel, sw = w - bezel * 2, sh = h - bezel * 2;
        roundRect(g, sx, sy, sw, sh, w / 8, BLACK);
        g.enableScissor(sx, sy, sx + sw, sy + sh);

        long now = System.currentTimeMillis();
        CallState.Phase phase = CallState.phase;
        switch (phase) {
            case ACTIVE -> drawActive(g, font, sx, sy, sw, sh, hits, now);
            case INCOMING, OUTGOING -> drawRinging(g, font, sx, sy, sw, sh, hits, now, phase == CallState.Phase.INCOMING);
            case IDLE -> drawIdle(g, font, sx, sy, sw, sh, hits, now, contactsScroll);
        }
        // dynamic island
        roundRect(g, sx + sw / 2 - sw / 6, sy + 3, sw / 3, 6, 3, BLACK);
        g.disableScissor();
    }

    private static void drawActive(GuiGraphicsExtractor g, Font font, int sx, int sy, int sw, int sh, List<Hit> hits, long now) {
        if (CallState.peerCamera && VideoReceiver.hasVideo()) {
            cover(g, VideoReceiver.REMOTE, sx, sy, sw, sh, VideoReceiver.frameW, VideoReceiver.frameH);
        } else {
            g.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF2B2B33, 0xFF101014);
            int face = Math.min(sw / 2, 48);
            PlayerFaceExtractor.extractRenderState(g, skin(CallState.peer), sx + sw / 2 - face / 2, sy + sh / 2 - face / 2 - 8, face);
            g.centeredText(font, CallState.peerCamera ? "Connecting video..." : "Camera off", sx + sw / 2, sy + sh / 2 + face / 2 - 2, GREY);
        }
        // top name + timer
        g.fillGradient(sx, sy, sx + sw, sy + 30, 0xAA000000, 0x00000000);
        g.centeredText(font, CallState.peerName, sx + sw / 2, sy + 11, WHITE);
        long secs = (now - CallState.phaseSince) / 1000;
        g.centeredText(font, String.format("%d:%02d%s", secs / 60, secs % 60, CallState.voice ? "  \u266A" : ""), sx + sw / 2, sy + 21, GREY);
        // self preview
        if (PocketCallClient.config.showSelfPreview && VideoSender.transmitting() && VideoSender.hasLocal()) {
            int pw = Math.max(24, sw / 4), ph = pw * 4 / 3;
            int px = sx + sw - pw - 4, py = sy + 32;
            roundRect(g, px - 1, py - 1, pw + 2, ph + 2, 3, 0xFF000000);
            cover(g, VideoSender.LOCAL, px, py, pw, ph, CallState.width, CallState.height);
        }
        // pill bar: camera, flip source, end
        int barH = 22, barW = Math.min(sw - 8, 92), bx = sx + (sw - barW) / 2, by = sy + sh - barH - 6;
        roundRect(g, bx, by, barW, barH, barH / 2, 0xCC2C2C2E);
        int d = 16, cy = by + barH / 2;
        circleButton(g, font, bx + barW / 6, cy, d, VideoSender.cameraEnabled() ? 0xFF48484A : 0xFFFFFFFF,
                VideoSender.cameraEnabled() ? "\u25A3" : "\u00D7", hits, VideoSender::toggleCamera);
        circleButton(g, font, bx + barW / 2, cy, d, 0xFF48484A, "\u21BB", hits, PocketCallClient::cycleSource);
        circleButton(g, font, bx + barW * 5 / 6, cy, d, END_RED, "\u2715", hits, CallState::hangup);
        if (VideoSender.webcamError != null && PocketCallClient.config.videoSource == Protocol.SOURCE_WEBCAM)
            g.centeredText(font, "Webcam unavailable", sx + sw / 2, by - 10, END_RED);
    }

    private static void drawRinging(GuiGraphicsExtractor g, Font font, int sx, int sy, int sw, int sh, List<Hit> hits, long now, boolean incoming) {
        g.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF3A3A48, 0xFF121218);
        int face = Math.min(sw / 2, 48);
        float pulse = (float) (0.5 + 0.5 * Math.sin(now / 250.0));
        int ring = face + 6 + (int) (pulse * 6);
        roundRect(g, sx + sw / 2 - ring / 2, sy + sh / 3 - ring / 2, ring, ring, ring / 2, 0x40FFFFFF);
        PlayerFaceExtractor.extractRenderState(g, skin(CallState.peer), sx + sw / 2 - face / 2, sy + sh / 3 - face / 2, face);
        g.centeredText(font, CallState.peerName, sx + sw / 2, sy + sh / 3 + face / 2 + 8, WHITE);
        String dots = ".".repeat((int) (now / 400 % 4));
        g.centeredText(font, incoming ? "PocketCall Video" : "Calling" + dots, sx + sw / 2, sy + sh / 3 + face / 2 + 19, GREY);
        int d = 24, cy = sy + sh - d - 4;
        if (incoming) {
            circleButton(g, font, sx + sw / 4, cy, d, END_RED, "\u2715", hits, CallState::decline);
            circleButton(g, font, sx + sw * 3 / 4, cy, d, GREEN, "\u2714", hits, CallState::accept);
            if (hits == null) g.centeredText(font, "Press " + PocketCallClient.keyName() + " to answer", sx + sw / 2, cy - d / 2 - 12, GREY);
        } else {
            circleButton(g, font, sx + sw / 2, cy, d, END_RED, "\u2715", hits, CallState::hangup);
        }
    }

    private static void drawIdle(GuiGraphicsExtractor g, Font font, int sx, int sy, int sw, int sh, List<Hit> hits, long now, int scroll) {
        g.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF1C1C1E, 0xFF000000);
        if (CallState.lastEnd != null && now - CallState.lastEndAt < 3000) {
            g.centeredText(font, CallState.endText(CallState.lastEnd), sx + sw / 2, sy + sh / 2 - 4, WHITE);
            if (hits == null) return;
        }
        if (hits == null) return; // HUD shows nothing when idle
        g.text(font, "Contacts", sx + 6, sy + 14, WHITE, false);
        if (!CallState.serverSupported) {
            g.textWithWordWrap(font, net.minecraft.network.chat.Component.literal("This server doesn't have PocketCall installed."), sx + 6, sy + 30, sw - 12, GREY, false);
            return;
        }
        if (!CallState.serverEnabled) {
            g.textWithWordWrap(font, net.minecraft.network.chat.Component.literal("Calls are disabled on this server."), sx + 6, sy + 30, sw - 12, GREY, false);
            return;
        }
        int rowH = 18, top = sy + 28, bottom = sy + sh - 28;
        List<CallState.Contact> list = CallState.contacts;
        if (list.isEmpty()) g.text(font, "No one else is online", sx + 6, top + 4, GREY, false);
        int y = top - scroll * rowH;
        for (CallState.Contact c : list) {
            if (y + rowH > top - 1 && y < bottom) {
                PlayerFaceExtractor.extractRenderState(g, skin(c.id()), sx + 6, y + 2, 12);
                String name = font.plainSubstrByWidth(c.name(), sw - 44);
                g.text(font, name, sx + 22, y + 2, c.hasMod() ? WHITE : GREY, false);
                if (!c.server().isEmpty()) g.text(font, font.plainSubstrByWidth(c.server(), sw - 44), sx + 22, y + 10, 0xFF7A7A80, false);
                if (c.hasMod()) circleButton(g, font, sx + sw - 13, y + rowH / 2, 14, GREEN, "\u260E", hits, () -> CallState.call(c.name()));
                else g.text(font, "-", sx + sw - 15, y + 5, 0xFF555555, false);
            }
            y += rowH;
        }
        // settings row: video source
        String src = switch (PocketCallClient.config.videoSource) {
            case Protocol.SOURCE_WEBCAM -> "Video: Webcam";
            case Protocol.SOURCE_GAME -> "Video: Game view";
            default -> "Video: Off";
        };
        int by = sy + sh - 22;
        roundRect(g, sx + 6, by, sw - 12, 14, 7, 0xFF2C2C2E);
        g.centeredText(font, src, sx + sw / 2, by + 3, WHITE);
        hits.add(new Hit(sx + 6, by, sw - 12, 14, PocketCallClient::cycleSource));
    }
}
