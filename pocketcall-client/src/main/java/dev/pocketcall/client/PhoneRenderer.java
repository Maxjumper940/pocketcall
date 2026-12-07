package dev.pocketcall.client;

import dev.pocketcall.common.Protocol;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Draws the hand-held phone in its own local coordinate space (W x H). The caller sets up the transform
 * (position in the hand, tilt, bob) so the same code serves both the passive HUD and the clickable screen.
 */
public final class PhoneRenderer {
    public static final int W = 120, H = 250;
    public record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) { return mx >= x && my >= y && mx < x + w && my < y + h; }
    }

    static final int RED = 0xFFC8102E, RED_DARK = 0xFF7E0A1C, BLACK = 0xFF000000, WHITE = 0xFFFFFFFF,
            GREY = 0xFFA1A1AA, DIM = 0xFF6B6B73, GREEN = 0xFF34C759, END_RED = 0xFFFF3B30, BLUE = 0xFF0A84FF,
            BUBBLE_GREY = 0xFF3A3A3C, BTN = 0xCC3A3A3C;
    static final int SX = 5, SY = 5, SW = W - 10, SH = H - 10; // screen area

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

    static void circle(GuiGraphicsExtractor g, Font f, int cx, int cy, int d, int bg, String glyph, int fg, List<Hit> hits, Runnable a) {
        roundRect(g, cx - d / 2, cy - d / 2, d, d, d / 2, bg);
        g.centeredText(f, glyph, cx, cy - 4, fg);
        if (hits != null && a != null) hits.add(new Hit(cx - d / 2, cy - d / 2, d, d, a));
    }

    static void small(GuiGraphicsExtractor g, Font f, String s, int cx, int y, int color) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, y);
        pose.scale(0.5f, 0.5f);
        g.centeredText(f, s, 0, 0, color);
        pose.popMatrix();
    }

    static void cover(GuiGraphicsExtractor g, net.minecraft.resources.Identifier tex, int x, int y, int w, int h, int tw, int th) {
        float rx = (float) w / h, rt = (float) tw / th;
        float u0 = 0, u1 = 1, v0 = 0, v1 = 1;
        if (rt > rx) { float keep = rx / rt; u0 = (1 - keep) / 2; u1 = 1 - u0; }
        else { float keep = rt / rx; v0 = (1 - keep) / 2; v1 = 1 - v0; }
        g.blit(tex, x, y, x + w, y + h, u0, u1, v0, v1);
    }

    /** Skin texture faces of one arm: {front u, v, side u, v, sleeve-front u, v, sleeve-side u, v}. */
    private static int[] armUv(boolean right) {
        return right ? new int[]{44, 20, 40, 20, 44, 36, 40, 36} : new int[]{36, 52, 32, 52, 52, 52, 48, 52};
    }

    /**
     * The outstretched arm, drawn in its own frame: +y runs from the hand (y=0, at the phone) down to the shoulder
     * (y=len). Front face plus a darker side face for depth, sleeve layer on top, hand end at the phone.
     */
    public static void drawArm(GuiGraphicsExtractor g, boolean rightArm, float width, float len) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        PlayerSkin s = skin(mc.player.getUUID());
        var tex = s.body().texturePath();
        int aw = s.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM ? 3 : 4;
        int[] uv = armUv(rightArm);
        int fw = Math.round(width * 0.78f), sw = Math.round(width) - fw, l = Math.round(len);
        int fx0 = rightArm ? -Math.round(width) / 2 + sw : -Math.round(width) / 2, sx0 = rightArm ? -Math.round(width) / 2 : fx0 + fw;
        // v runs hand (v+12) -> shoulder (v): flipped so the hand is at the phone
        g.blit(tex, fx0, 0, fx0 + fw, l, uv[0] / 64f, (uv[0] + aw) / 64f, (uv[1] + 12) / 64f, uv[1] / 64f);
        g.blit(tex, sx0, 0, sx0 + sw, l, uv[2] / 64f, (uv[2] + 4) / 64f, (uv[3] + 12) / 64f, uv[3] / 64f);
        g.fill(sx0, 0, sx0 + sw, l, 0x66000000); // side face in shadow
        g.blit(tex, fx0, 0, fx0 + fw, l, uv[4] / 64f, (uv[4] + aw) / 64f, (uv[5] + 12) / 64f, uv[5] / 64f);
        g.blit(tex, sx0, 0, sx0 + sw, l, uv[6] / 64f, (uv[6] + 4) / 64f, (uv[7] + 12) / 64f, uv[7] / 64f);
        g.fillGradient(Math.min(fx0, sx0), Math.round(len * 0.55f), Math.max(fx0 + fw, sx0 + sw), l, 0x00000000, 0x77000000); // fades toward the shoulder
    }

    /** Thumb and finger tips wrapped around the phone's edges (phone-local), cut from the skin's hand pixels. */
    public static void drawFingers(GuiGraphicsExtractor g, boolean rightArm) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        PlayerSkin s = skin(mc.player.getUUID());
        var tex = s.body().texturePath();
        int[] uv = armUv(rightArm);
        float u0 = (uv[0] + 1) / 64f, u1 = (uv[0] + 3) / 64f, v0 = (uv[1] + 10) / 64f, v1 = (uv[1] + 12) / 64f;
        int thumbX = rightArm ? W - 6 : -6, fingX = rightArm ? -5 : W - 5;
        g.blit(tex, thumbX, H - 92, thumbX + 12, H - 70, u0, u1, v0, v1);           // thumb
        g.fill(thumbX, H - 92, thumbX + 12, H - 91, 0x40FFFFFF);
        for (int i = 0; i < 3; i++) {                                               // finger tips
            int y = H - 120 + i * 17;
            g.blit(tex, fingX, y, fingX + 11, y + 14, u0, u1, v0, v1);
            g.fill(fingX, y + 13, fingX + 11, y + 14, 0x55000000);
        }
    }

    public static void draw(GuiGraphicsExtractor g, List<Hit> hits) {
        Minecraft mc = Minecraft.getInstance();
        Font f = mc.font;
        // body
        roundRect(g, -1, -1, W + 2, H + 2, 20, RED_DARK);
        roundRect(g, 0, 0, W, H, 19, RED);
        g.fill(18, 1, W - 18, 2, 0x55FFFFFF);
        roundRect(g, SX, SY, SW, SH, 15, BLACK);
        g.enableScissor(SX, SY, SX + SW, SY + SH);
        long now = System.currentTimeMillis();
        switch (CallState.phase) {
            case INCOMING -> incoming(g, f, hits, now);
            case OUTGOING -> outgoing(g, f, hits, now);
            case ACTIVE -> { if (PhoneState.app == PhoneState.App.HOME && inCallView) active(g, f, hits, now); else { app(g, f, hits, now); returnBanner(g, f, hits); } }
            case IDLE -> app(g, f, hits, now);
        }
        statusBar(g, f, now);
        // home indicator
        roundRect(g, W / 2 - 20, H - 12, 40, 3, 1, 0xDDFFFFFF);
        if (hits != null) hits.add(new Hit(W / 2 - 30, H - 18, 60, 12, () -> {
            if (CallState.phase == CallState.Phase.ACTIVE) inCallView = false;
            PhoneState.open(PhoneState.App.HOME);
        }));
        g.disableScissor();
    }

    /** During an active call the call screen is shown unless the user went "home". */
    public static boolean inCallView = true;

    private static void statusBar(GuiGraphicsExtractor g, Font f, long now) {
        String t = LocalDateTime.now().format(DateTimeFormatter.ofPattern("H:mm"));
        small(g, f, t, SX + 18, SY + 6, WHITE);
        roundRect(g, W / 2 - 16, SY + 4, 32, 8, 4, BLACK); // dynamic island
        g.fill(W - 26, SY + 6, W - 15, SY + 10, WHITE);   // battery
        g.fill(W - 15, SY + 7, W - 14, SY + 9, WHITE);
        if (VideoSender.transmitting()) roundRect(g, W / 2 + 9, SY + 6, 4, 4, 2, GREEN); // camera-on dot
    }

    private static void returnBanner(GuiGraphicsExtractor g, Font f, List<Hit> hits) {
        roundRect(g, SX + 8, SY + 15, SW - 16, 12, 6, GREEN);
        small(g, f, "Tap to return to call", W / 2, SY + 19, WHITE);
        if (hits != null) hits.add(new Hit(SX + 8, SY + 15, SW - 16, 12, () -> { inCallView = true; PhoneState.open(PhoneState.App.HOME); }));
    }

    // ------------------------------------------------------------------ apps

    private static void app(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        switch (PhoneState.app) {
            case HOME -> home(g, f, hits, now);
            case PHONE -> contacts(g, f, hits, false);
            case MESSAGES -> contacts(g, f, hits, true);
            case THREAD -> thread(g, f, hits, now);
            case SETTINGS -> settings(g, f, hits);
        }
    }

    private static void home(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        Minecraft mc = Minecraft.getInstance();
        g.fillGradient(SX, SY, SX + SW, SY + SH, 0xFF1B2A6B, 0xFF5B1E5E);
        LocalDateTime dt = LocalDateTime.now();
        small(g, f, dt.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)), W / 2, SY + 24, 0xFFE0E0F0);
        var pose = g.pose();
        pose.pushMatrix(); pose.translate(W / 2f, SY + 32); pose.scale(2.2f, 2.2f);
        g.centeredText(f, dt.format(DateTimeFormatter.ofPattern("H:mm")), 0, 0, WHITE);
        pose.popMatrix();
        String me = mc.player != null ? mc.player.getGameProfile().name() : "";
        if (mc.player != null) PlayerFaceExtractor.extractRenderState(g, skin(mc.player.getUUID()), W / 2 - 10, SY + 60, 20);
        g.centeredText(f, me, W / 2, SY + 84, WHITE);
        if (!CallState.serverSupported) small(g, f, "No PocketCall on this server", W / 2, SY + 96, GREY);
        int unread = PhoneState.unread.size();
        icon(g, f, hits, 0, "Phone", "\u260E", GREEN, () -> { PhoneState.open(PhoneState.App.PHONE); CallState.requestContacts(); }, 0);
        icon(g, f, hits, 1, "Messages", "\u2709", GREEN, () -> { PhoneState.open(PhoneState.App.MESSAGES); CallState.requestContacts(); }, unread);
        icon(g, f, hits, 2, "Settings", "\u2699", 0xFF8E8E93, () -> PhoneState.open(PhoneState.App.SETTINGS), 0);
        // dock hint
        roundRect(g, SX + 6, SY + SH - 44, SW - 12, 26, 9, 0x44FFFFFF);
        small(g, f, "P or Esc: put away", W / 2, SY + SH - 34, 0xFFEFEFF5);
    }

    private static void icon(GuiGraphicsExtractor g, Font f, List<Hit> hits, int i, String label, String glyph, int color, Runnable a, int badge) {
        int size = 20, gap = (SW - 3 * size) / 4;
        int x = SX + gap + i * (size + gap), y = SY + SH - 82;
        roundRect(g, x, y, size, size, 7, color);
        var pose = g.pose();
        pose.pushMatrix(); pose.translate(x + size / 2f, y + size / 2f - 4.5f); pose.scale(1.1f, 1.1f);
        g.centeredText(f, glyph, 0, 0, WHITE);
        pose.popMatrix();
        small(g, f, label, x + size / 2, y + size + 3, WHITE);
        if (badge > 0) { roundRect(g, x + size - 7, y - 3, 10, 10, 5, END_RED); small(g, f, String.valueOf(Math.min(9, badge)), x + size - 2, y, WHITE); }
        if (hits != null) hits.add(new Hit(x, y, size, size + 8, a));
    }

    private static void header(GuiGraphicsExtractor g, Font f, List<Hit> hits, String title) {
        g.fill(SX, SY, SX + SW, SY + SH, 0xFF0C0C0E);
        g.text(f, title, SX + 7, SY + 20, WHITE, false);
        small(g, f, "< Home", SX + SW - 18, SY + 22, BLUE);
        if (hits != null) hits.add(new Hit(SX + SW - 34, SY + 17, 32, 12, () -> PhoneState.open(PhoneState.App.HOME)));
    }

    private static void contacts(GuiGraphicsExtractor g, Font f, List<Hit> hits, boolean messages) {
        header(g, f, hits, messages ? "Messages" : "Contacts");
        if (!CallState.serverSupported) { small(g, f, "This server doesn't have PocketCall.", W / 2, SY + 46, GREY); return; }
        int rowH = 22, top = SY + 34, bottom = SY + SH - 20;
        List<CallState.Contact> list = CallState.contacts;
        if (list.isEmpty()) small(g, f, "No one else is online", W / 2, top + 6, GREY);
        int y = top - PhoneState.scroll * rowH;
        for (CallState.Contact c : list) {
            if (y + rowH > top && y < bottom) {
                PlayerFaceExtractor.extractRenderState(g, skin(c.id()), SX + 6, y + 3, 14);
                g.text(f, f.plainSubstrByWidth(c.name(), SW - 52), SX + 24, y + 3, c.hasMod() ? WHITE : DIM, false);
                String sub = messages ? lastLine(c.id()) : (c.server().isEmpty() ? (c.hasMod() ? "\u25CF Can call" : "No PocketCall") : c.server());
                small(g, f, f.plainSubstrByWidth(sub, (SW - 52) * 2), SX + 24 + (SW - 52) / 2, y + 13, GREY);
                if (messages && PhoneState.unread.contains(c.id())) roundRect(g, SX + 1, y + 8, 4, 4, 2, BLUE);
                if (c.hasMod()) {
                    if (messages) {
                        if (hits != null) hits.add(new Hit(SX, y, SW, rowH, () -> PhoneState.openThread(c.id(), c.name())));
                    } else {
                        circle(g, f, SX + SW - 26, y + rowH / 2, 14, GREEN, "\u260E", WHITE, hits, () -> CallState.call(c.name()));
                        circle(g, f, SX + SW - 10, y + rowH / 2, 14, BLUE, "\u2709", WHITE, hits, () -> PhoneState.openThread(c.id(), c.name()));
                    }
                }
                g.fill(SX + 24, y + rowH - 1, SX + SW, y + rowH, 0xFF1F1F22);
            }
            y += rowH;
        }
    }

    private static String lastLine(UUID id) {
        List<PhoneState.Text> l = PhoneState.threads.get(id);
        if (l == null || l.isEmpty()) return "Tap to text";
        PhoneState.Text t = l.get(l.size() - 1);
        return (t.mine() ? "You: " : "") + t.body();
    }

    private static void thread(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        g.fill(SX, SY, SX + SW, SY + SH, 0xFF000000);
        g.fill(SX, SY + 14, SX + SW, SY + 40, 0xFF161618);
        PlayerFaceExtractor.extractRenderState(g, skin(PhoneState.threadWith), W / 2 - 6, SY + 15, 12);
        small(g, f, PhoneState.threadName, W / 2, SY + 30, WHITE);
        small(g, f, "< Back", SX + 14, SY + 22, BLUE);
        if (hits != null) hits.add(new Hit(SX, SY + 15, 30, 14, () -> PhoneState.open(PhoneState.App.MESSAGES)));
        circle(g, f, SX + SW - 10, SY + 26, 12, GREEN, "\u260E", WHITE, hits, () -> CallState.call(PhoneState.threadName));
        // bubbles, newest at the bottom
        int inputY = SY + SH - 32;
        List<PhoneState.Text> l = PhoneState.threads.getOrDefault(PhoneState.threadWith, List.of());
        int maxW = SW - 30, y = inputY - 4;
        for (int i = l.size() - 1; i >= 0 && y > SY + 44; i--) {
            PhoneState.Text t = l.get(i);
            List<FormattedCharSequence> lines = f.split(Component.literal(t.body()), maxW);
            int bw = 0; for (var ln : lines) bw = Math.max(bw, f.width(ln));
            int bh = lines.size() * 9 + 5;
            y -= bh + 3;
            int bx = t.mine() ? SX + SW - bw - 10 : SX + 4;
            roundRect(g, bx, y, bw + 7, bh, 5, t.mine() ? BLUE : BUBBLE_GREY);
            int ly = y + 3;
            for (var ln : lines) { g.text(f, ln, bx + 4, ly, WHITE, false); ly += 9; }
        }
        // input bar
        g.fill(SX, inputY, SX + SW, SY + SH, 0xFF000000);
        roundRect(g, SX + 4, inputY + 2, SW - 26, 14, 7, 0xFF1C1C1E);
        String in = PhoneState.input.toString();
        String shown = in.isEmpty() ? "iMessage" : f.plainSubstrByWidth(in, SW - 38, true);
        boolean caret = (now / 500) % 2 == 0 && PocketCallClient.isUsingPhone();
        g.text(f, shown + (caret && !in.isEmpty() ? "_" : ""), SX + 9, inputY + 5, in.isEmpty() ? DIM : WHITE, false);
        circle(g, f, SX + SW - 11, inputY + 9, 14, in.isBlank() ? 0xFF3A3A3C : BLUE, "\u2191", WHITE, hits, PocketCallClient::sendTyped);
    }

    private static void settings(GuiGraphicsExtractor g, Font f, List<Hit> hits) {
        header(g, f, hits, "Settings");
        String src = switch (PocketCallClient.config.videoSource) {
            case Protocol.SOURCE_WEBCAM -> "Webcam";
            case Protocol.SOURCE_GAME -> "Game view";
            case Protocol.SOURCE_SELFIE -> "Selfie";
            default -> "Off";
        };
        row(g, f, hits, 0, "Video", src, PocketCallClient::cycleSource);
        row(g, f, hits, 1, "Self preview", PocketCallClient.config.showSelfPreview ? "On" : "Off",
                () -> { PocketCallClient.config.showSelfPreview = !PocketCallClient.config.showSelfPreview; PocketCallClient.config.save(); });
        row(g, f, hits, 2, "Ringtone", PocketCallClient.config.ringtone ? "On" : "Off",
                () -> { PocketCallClient.config.ringtone = !PocketCallClient.config.ringtone; PocketCallClient.config.save(); });
        small(g, f, "Webcam is only used during calls.", W / 2, SY + 120, GREY);
    }

    private static void row(GuiGraphicsExtractor g, Font f, List<Hit> hits, int i, String label, String value, Runnable a) {
        int y = SY + 36 + i * 22;
        roundRect(g, SX + 5, y, SW - 10, 18, 5, 0xFF1C1C1E);
        g.text(f, label, SX + 10, y + 5, WHITE, false);
        g.text(f, value, SX + SW - 10 - f.width(value), y + 5, GREY, false);
        if (hits != null) hits.add(new Hit(SX + 5, y, SW - 10, 18, a));
    }

    // ------------------------------------------------------------------ call screens (FaceTime style)

    private static void selfieBackground(GuiGraphicsExtractor g) {
        g.fillGradient(SX, SY, SX + SW, SY + SH, 0xFF8FB8E8, 0xFF3D5A80); // soft "sky" behind a selfie
    }

    private static void callBackground(GuiGraphicsExtractor g) {
        g.fillGradient(SX, SY, SX + SW, SY + SH, 0xFF3C3C44, 0xFF141418);
    }

    private static void incoming(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        callBackground(g);
        bigFace(g, now, true);
        g.centeredText(f, CallState.peerName, W / 2, SY + 112, WHITE);
        small(g, f, "PocketCall Video...", W / 2, SY + 124, GREY);
        int y = SY + SH - 40;
        circle(g, f, SX + 26, y, 24, END_RED, "\u2715", WHITE, hits, CallState::decline);
        circle(g, f, SX + SW - 26, y, 24, GREEN, "\u260E", WHITE, hits, CallState::accept);
        small(g, f, "Decline", SX + 26, y + 15, WHITE);
        small(g, f, "Accept", SX + SW - 26, y + 15, WHITE);
    }

    private static void outgoing(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        selfieBackground(g);
        if (PocketCallClient.config.videoSource == Protocol.SOURCE_SELFIE) Selfie.drawOwn(g, SX, SY + 20, SW, SH - 90);
        else bigFace(g, now, true);
        g.fillGradient(SX, SY, SX + SW, SY + 50, 0x99000000, 0x00000000);
        g.centeredText(f, CallState.peerName, W / 2, SY + 20, WHITE);
        small(g, f, "Calling" + ".".repeat((int) (now / 400 % 4)), W / 2, SY + 32, GREY);
        callButtons(g, f, hits);
    }

    private static void bigFace(GuiGraphicsExtractor g, long now, boolean pulse) {
        int face = 44;
        if (pulse) {
            int ring = face + 6 + (int) (6 * (0.5 + 0.5 * Math.sin(now / 250.0)));
            roundRect(g, W / 2 - ring / 2, SY + 82 - ring / 2, ring, ring, ring / 2, 0x33FFFFFF);
        }
        PlayerFaceExtractor.extractRenderState(g, skin(CallState.peer), W / 2 - face / 2, SY + 82 - face / 2, face);
    }

    private static void active(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        if (CallState.peerCamera && CallState.peerSource == Protocol.SOURCE_SELFIE) {
            selfieBackground(g);
            Selfie.drawPeer(g, SX, SY + 16, SW, SH - 100);
        } else if (CallState.peerCamera && VideoReceiver.hasVideo()) {
            cover(g, VideoReceiver.REMOTE, SX, SY, SW, SH, VideoReceiver.frameW, VideoReceiver.frameH);
        } else {
            callBackground(g);
            bigFace(g, now, false);
            small(g, f, CallState.peerCamera ? "Connecting video..." : "Camera off", W / 2, SY + 112, GREY);
        }
        g.fillGradient(SX, SY, SX + SW, SY + 40, 0x99000000, 0x00000000);
        g.centeredText(f, CallState.peerName, W / 2, SY + 18, WHITE);
        long s = (now - CallState.phaseSince) / 1000;
        small(g, f, String.format("%d:%02d%s", s / 60, s % 60, CallState.voice ? "  \u266A voice" : ""), W / 2, SY + 29, 0xFFE5E5EA);
        if (PocketCallClient.config.showSelfPreview && VideoSender.transmitting()) {
            int pw = 30, ph = 40, px = SX + SW - pw - 5, py = SY + 36;
            if (VideoSender.activeSource() == Protocol.SOURCE_SELFIE) {
                roundRect(g, px - 1, py - 1, pw + 2, ph + 2, 4, 0xFF000000);
                g.fillGradient(px, py, px + pw, py + ph, 0xFF8FB8E8, 0xFF3D5A80);
                Selfie.drawOwn(g, px, py, pw, ph);
            } else if (VideoSender.hasLocal()) {
                roundRect(g, px - 1, py - 1, pw + 2, ph + 2, 4, 0xFF000000);
                cover(g, VideoSender.LOCAL, px, py, pw, ph, CallState.width, CallState.height);
            }
        }
        callButtons(g, f, hits);
    }

    /** FaceTime-style control row + red end button, like the reference clip. */
    private static void callButtons(GuiGraphicsExtractor g, Font f, List<Hit> hits) {
        int y = SY + SH - 62, d = 16, step = (SW - 20) / 4;
        String[] glyph = {"\u25A3", "\u21BB", "\u2709", "\u2302"};
        String[] label = {VideoSender.cameraEnabled() ? "camera" : "cam off", "flip", "message", "home"};
        Runnable[] act = {VideoSender::toggleCamera, PocketCallClient::cycleSource,
                () -> { if (CallState.peer != null) { inCallView = false; PhoneState.openThread(CallState.peer, CallState.peerName); } },
                () -> { inCallView = false; PhoneState.open(PhoneState.App.HOME); }};
        boolean active = CallState.phase == CallState.Phase.ACTIVE;
        for (int i = 0; i < 4; i++) {
            int cx = SX + 10 + step / 2 + i * step;
            boolean on = i == 0 && !VideoSender.cameraEnabled();
            circle(g, f, cx, y, d, on ? WHITE : BTN, glyph[i], on ? BLACK : WHITE, active ? hits : null, act[i]);
            small(g, f, label[i], cx, y + 10, 0xFFE5E5EA);
        }
        circle(g, f, W / 2, SY + SH - 28, 22, END_RED, "\u2715", WHITE, hits, CallState::hangup);
        if (VideoSender.webcamError != null && PocketCallClient.config.videoSource == Protocol.SOURCE_WEBCAM)
            small(g, f, "Webcam unavailable", W / 2, y - 14, END_RED);
    }
}
