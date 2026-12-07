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
        roundRect(g, cx - d / 2 - 1, cy - d / 2 - 1, d + 2, d + 2, d / 2 + 1, 0x66000000); // outline for contrast on any background
        roundRect(g, cx - d / 2, cy - d / 2, d, d, d / 2, bg);
        Icons.Icon icon = Icons.of(glyph);
        if (icon != null) Icons.draw(g, icon, cx, cy, d * 0.56f, fg);
        else g.centeredText(f, glyph, cx, cy - 4, fg);
        if (hits != null && a != null) hits.add(new Hit(cx - d / 2 - 2, cy - d / 2 - 2, d + 4, d + 4, a));
    }

    /** Readable label (3/4 size, with shadow). */
    static void label(GuiGraphicsExtractor g, Font f, String s, int cx, int y, int color) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, y);
        pose.scale(0.75f, 0.75f);
        g.centeredText(f, s, 0, 0, color);
        pose.popMatrix();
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
        scissorScreen(g);
        long now = System.currentTimeMillis();
        boolean ended = CallState.phase == CallState.Phase.IDLE && CallState.endedFrom != CallState.Phase.IDLE && now - CallState.lastEndAt < 1400;
        switch (CallState.phase) {
            case INCOMING -> incoming(g, f, hits, now);
            case OUTGOING -> outgoing(g, f, hits, now);
            case ACTIVE -> { if (PhoneState.app == PhoneState.App.HOME && inCallView) active(g, f, hits, now); else { slidApp(g, f, hits, now); returnBanner(g, f, hits); } }
            case IDLE -> { if (ended) ended(g, f, now); else slidApp(g, f, hits, now); }
        }
        boolean appShown = CallState.phase == CallState.Phase.IDLE ? !ended : CallState.phase == CallState.Phase.ACTIVE && !(PhoneState.app == PhoneState.App.HOME && inCallView);
        boolean light = appShown && (PhoneState.app == PhoneState.App.FACETIME || PhoneState.app == PhoneState.App.MESSAGES || PhoneState.app == PhoneState.App.THREAD);
        statusBar(g, f, now, light ? BLACK : WHITE);
        noticeToast(g, f, now);
        // home indicator
        roundRect(g, W / 2 - 20, H - 12, 40, 3, 1, light ? 0xDD000000 : 0xDDFFFFFF);
        if (hits != null) hits.add(new Hit(W / 2 - 30, H - 18, 60, 12, () -> {
            if (CallState.phase == CallState.Phase.ACTIVE) inCallView = false;
            PhoneState.open(PhoneState.App.HOME);
        }));
        g.disableScissor();
        bezel(g);
    }

    /** Short in-screen notice (errors like "isn't online"); the phone shows these instead of chat. */
    private static void noticeToast(GuiGraphicsExtractor g, Font f, long now) {
        if (PhoneState.notice == null || now - PhoneState.noticeAt > 3500) return;
        String t = f.plainSubstrByWidth(PhoneState.notice, (int) ((SW - 16) / 0.75f));
        int w = Math.min(SW - 8, (int) (f.width(t) * 0.75f) + 12);
        roundRect(g, W / 2 - w / 2, SY + 14, w, 12, 6, 0xEE1C1C1E);
        label(g, f, t, W / 2, SY + 17, WHITE);
    }

    /**
     * Repaints the bezel ring over the screen edges: the UI ends flush at the screen with rounded corners, and
     * nothing that reaches past the screen (tilt, big faces, outlines) ever shows on the body.
     */
    private static void bezel(GuiGraphicsExtractor g) {
        int outerR = 19, innerR = 15, prevL = -1, prevR = -1, prevO = -1, start = 0;
        for (int y = 0; y <= H; y++) {
            int o = y < H ? inset(y, H, outerR) : -1, l, r;
            if (y >= H) { l = -2; r = -2; }
            else if (y < SY || y >= SY + SH) { l = W; r = W; }          // full-width rows above/below the screen
            else { int i = inset(y - SY, SH, innerR); l = SX + i; r = SX + SW - i; }
            if (y == H || l != prevL || r != prevR || o != prevO) {
                if (y > start && prevO >= 0) {
                    if (prevL >= W) g.fill(prevO, start, W - prevO, y, RED);
                    else { g.fill(prevO, start, prevL, y, RED); g.fill(prevR, start, W - prevO, y, RED); }
                }
                start = y; prevL = l; prevR = r; prevO = o;
            }
        }
        g.fill(18, 1, W - 18, 2, 0x55FFFFFF);
    }

    /** Horizontal inset of a rounded rect (height h, radius r) at row y. */
    private static int inset(int y, int h, int r) {
        int k = y < r ? r - y : y >= h - r ? y - (h - r) + 1 : 0;
        if (k <= 0) return 0;
        double dy = k - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
    }

    /**
     * Clips to the phone screen. GuiGraphicsExtractor' scissor ignores rotation, so with the tilted phone we clip to the
     * screen-space bounding box of the rotated screen instead (nothing inside the screen gets cut off).
     */
    private static void scissorScreen(GuiGraphicsExtractor g) {
        var pose = g.pose();
        org.joml.Matrix3x2f m = new org.joml.Matrix3x2f(pose);
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            org.joml.Vector2f v = m.transformPosition(new org.joml.Vector2f(i % 2 == 0 ? SX : SX + SW, i < 2 ? SY : SY + SH));
            minX = Math.min(minX, v.x); maxX = Math.max(maxX, v.x); minY = Math.min(minY, v.y); maxY = Math.max(maxY, v.y);
        }
        pose.pushMatrix();
        pose.identity();
        g.enableScissor((int) Math.floor(minX), (int) Math.floor(minY), (int) Math.ceil(maxX), (int) Math.ceil(maxY));
        pose.popMatrix();
    }

    /** During an active call the call screen is shown unless the user went "home". */
    public static boolean inCallView = true;

    /** Ping to the server in ms (tab list latency), -1 if unknown. */
    static int ping() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return -1;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? -1 : info.getLatency();
    }

    /** 0..4 signal from ping. */
    static int bars(int ms) { return ms < 0 ? 0 : ms < 80 ? 4 : ms < 160 ? 3 : ms < 300 ? 2 : ms < 600 ? 1 : 0; }

    /** iOS status bar: time left; ping, signal bars (from ping), Wi-Fi and battery right; the island shows call name + timer. */
    private static void statusBar(GuiGraphicsExtractor g, Font f, long now, int c) {
        int dim = (c & 0xFFFFFF) | 0x55000000;
        String t = LocalDateTime.now().format(DateTimeFormatter.ofPattern("H:mm"));
        label(g, f, t, SX + 14, SY + 3, c);
        int ms = ping(), b = bars(ms);
        int y = SY + 3;
        String pl = ms < 0 ? "--" : Math.min(ms, 999) + "ms";
        small(g, f, pl, SX + 31, y + 1, dim | 0xAA000000);                                                             // ping
        int x = W - 38;
        for (int i = 0; i < 4; i++) g.fill(x + i * 2, y + 5 - (i + 1) * 5 / 4, x + i * 2 + 1, y + 6, i < b ? c : dim);   // signal
        x += 8;
        int wl = Math.min(3, b);                                                                                         // Wi-Fi
        for (int i = 0; i < 4; i++) Icons.draw(g, Icons.WIFI[i], x + 4f, y + 3f, 8, i <= wl ? c : dim);
        x += 10;
        roundRect(g, x, y, 10, 6, 2, dim);                                                                               // battery
        g.fill(x + 1, y + 1, x + 8, y + 5, c);
        g.fill(x + 10, y + 2, x + 11, y + 4, dim);
        if (CallState.phase == CallState.Phase.ACTIVE) {
            long s2 = (now - CallState.phaseSince) / 1000;
            String time = String.format("%d:%02d", s2 / 60, s2 % 60);
            String txt = f.plainSubstrByWidth(CallState.peerName, 64 - f.width(time) - 8) + " " + time;   // fits between clock and icons
            int pw = Math.min(42, f.width(txt) / 2 + 12);
            roundRect(g, W / 2 - pw / 2, SY + 1, pw, 9, 4, BLACK);
            roundRect(g, W / 2 - pw / 2 + 3, SY + 3, 4, 4, 2, GREEN);
            small(g, f, txt, W / 2 + 2, SY + 3, WHITE);
        } else {
            roundRect(g, W / 2 - 13, SY + 1, 26, 8, 4, BLACK); // dynamic island, tucked up under the bezel
        }
        if (VideoSender.transmitting()) roundRect(g, W / 2 + 8, SY + 3, 3, 3, 2, GREEN); // camera-on dot
    }

    private static void returnBanner(GuiGraphicsExtractor g, Font f, List<Hit> hits) {
        int y = SY + SH - 34; // above the home bar, clear of app titles
        roundRect(g, SX + 8, y, SW - 16, 13, 6, GREEN);
        label(g, f, "Return to call", W / 2, y + 3, WHITE);
        if (hits != null) hits.add(new Hit(SX + 8, y, SW - 16, 13, () -> { inCallView = true; PhoneState.open(PhoneState.App.HOME); }));
    }

    // ------------------------------------------------------------------ apps

    /** Apps fade in from black when opened (stays inside the screen, so it works with the tilted phone too). */
    private static void slidApp(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        app(g, f, hits, now);
        float e = PhoneState.appEase();
        if (e < 1f) g.fill(SX, SY, SX + SW, SY + SH, ((int) ((1 - e) * 230) << 24));
    }

    private static void app(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        switch (PhoneState.app) {
            case HOME -> home(g, f, hits, now);
            case PHONE -> contacts(g, f, hits, false);
            case MESSAGES -> messages(g, f, hits);
            case THREAD -> thread(g, f, hits, now);
            case SETTINGS -> settings(g, f, hits);
            case FACETIME -> facetime(g, f, hits);
        }
    }

    private static void home(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        Minecraft mc = Minecraft.getInstance();
        g.fillGradient(SX, SY, SX + SW, SY + SH, 0xFF1B2A6B, 0xFF5B1E5E);
        LocalDateTime dt = LocalDateTime.now();
        label(g, f, dt.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)), W / 2, SY + 22, 0xFFE0E0F0);
        var pose = g.pose();
        pose.pushMatrix(); pose.translate(W / 2f, SY + 32); pose.scale(2.2f, 2.2f);
        g.centeredText(f, dt.format(DateTimeFormatter.ofPattern("H:mm")), 0, 0, WHITE);
        pose.popMatrix();
        int unread = PhoneState.unread.size();
        icon(g, f, hits, 0, "Messages", "\u2709", GREEN, () -> { PhoneState.open(PhoneState.App.MESSAGES); CallState.requestContacts(); }, unread);
        icon(g, f, hits, 1, "FaceTime", "\u25A3", GREEN, () -> { PhoneState.open(PhoneState.App.FACETIME); CallState.requestContacts(); }, 0);
        icon(g, f, hits, 2, "Phone", "\u260E", GREEN, () -> { PhoneState.open(PhoneState.App.PHONE); CallState.requestContacts(); }, 0);
        icon(g, f, hits, 3, "Settings", "\u2699", 0xFF8E8E93, () -> PhoneState.open(PhoneState.App.SETTINGS), 0);
        if (!CallState.serverSupported) small(g, f, "No service", W / 2, SY + SH - 30, GREY);
    }

    /** iOS home grid: 2 x 2 big rounded-square icons. */
    private static void icon(GuiGraphicsExtractor g, Font f, List<Hit> hits, int i, String label, String glyph, int color, Runnable a, int badge) {
        int size = 34, gap = (SW - 2 * size) / 3;
        int x = SX + gap + (i % 2) * (size + gap), y = SY + 84 + (i / 2) * (size + 20);
        roundRect(g, x - 1, y - 1, size + 2, size + 2, 10, 0x55000000);
        roundRect(g, x, y, size, size, 9, color);
        g.fillGradient(x + 3, y + 1, x + size - 3, y + size / 2, 0x30FFFFFF, 0x00FFFFFF);
        Icons.draw(g, Icons.of(glyph), x + size / 2f, y + size / 2f, size * 0.58f, WHITE);
        label(g, f, label, x + size / 2, y + size + 3, WHITE);
        if (badge > 0) { roundRect(g, x + size - 9, y - 4, 13, 13, 6, END_RED); label(g, f, String.valueOf(Math.min(9, badge)), x + size - 2, y - 1, WHITE); }
        if (hits != null) hits.add(new Hit(x - 2, y - 2, size + 4, size + 14, a));
    }

    private static void header(GuiGraphicsExtractor g, Font f, List<Hit> hits, String title) {
        g.fill(SX, SY, SX + SW, SY + SH, 0xFF0C0C0E);
        backButton(g, f, hits, BLUE, PhoneState.App.HOME);
        bigTitle(g, f, title, WHITE);
    }

    private static void bigTitle(GuiGraphicsExtractor g, Font f, String title, int color) {
        var pose = g.pose();
        pose.pushMatrix(); pose.translate(SX + 7, SY + 23); pose.scale(1.4f, 1.4f);
        g.text(f, title, 0, 0, color, false);
        pose.popMatrix();
    }

    private static void backButton(GuiGraphicsExtractor g, Font f, List<Hit> hits, int color, PhoneState.App to) {
        Icons.draw(g, Icons.BACK, SX + 7, SY + 16, 7, color);
        if (hits != null) hits.add(new Hit(SX, SY + 11, 24, 11, () -> PhoneState.open(to)));
    }

    private static void contacts(GuiGraphicsExtractor g, Font f, List<Hit> hits, boolean messages) {
        header(g, f, hits, messages ? "Messages" : "Contacts");
        if (!CallState.serverSupported) { small(g, f, "No service", W / 2, SY + 46, GREY); return; }
        int rowH = 28, top = SY + 38, bottom = SY + SH - 20;
        List<CallState.Contact> list = CallState.contacts;
        if (list.isEmpty()) small(g, f, "No one else is online", W / 2, top + 6, GREY);
        int y = top - PhoneState.scroll * rowH;
        for (CallState.Contact c : list) {
            if (y + rowH > top && y < bottom) {
                PlayerFaceExtractor.extractRenderState(g, skin(c.id()), SX + 4, y + 5, 17);
                g.text(f, f.plainSubstrByWidth(c.name(), SW - 66), SX + 24, y + 5, c.hasMod() ? WHITE : DIM, false);
                String sub = messages ? lastLine(c.id()) : (c.server().isEmpty() ? (c.hasMod() ? "\u25CF Can call" : "Not available") : c.server());
                small(g, f, f.plainSubstrByWidth(sub, (SW - 66) * 2), SX + 24 + (SW - 66) / 2, y + 16, sub.startsWith("\u25CF") ? GREEN : GREY);
                if (messages && PhoneState.unread.contains(c.id())) roundRect(g, SX + 1, y + 8, 4, 4, 2, BLUE);
                if (c.hasMod()) {
                    if (messages) {
                        if (hits != null) hits.add(new Hit(SX, y, SW, rowH, () -> PhoneState.openThread(c.id(), c.name())));
                    } else {
                        circle(g, f, SX + SW - 32, y + rowH / 2, 19, GREEN, "\u260E", WHITE, hits, () -> CallState.call(c.name()));
                        circle(g, f, SX + SW - 11, y + rowH / 2, 19, BLUE, "\u2709", WHITE, hits, () -> PhoneState.openThread(c.id(), c.name()));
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

    static final int MSG_BG = 0xFFFFFFFF, MSG_LINE = 0xFFE5E5EA, MSG_GREY_BUBBLE = 0xFFE9E9EB, MSG_SUB = 0xFF8A8A8E;

    /** Messages: conversation list (name, last message, time; unread dot), compose button for a new chat. */
    private static void messages(GuiGraphicsExtractor g, Font f, List<Hit> hits) {
        g.fill(SX, SY, SX + SW, SY + SH, MSG_BG);
        backButton(g, f, hits, BLUE, PhoneState.App.HOME);
        bigTitle(g, f, PhoneState.composing ? "New Message" : "Messages", BLACK);
        circle(g, f, SX + SW - 11, SY + 27, 15, PhoneState.composing ? BLUE : 0xFFF2F2F7, PhoneState.composing ? "\u2715" : "\u270E", PhoneState.composing ? WHITE : BLUE, hits,
                () -> { PhoneState.composing = !PhoneState.composing; PhoneState.scroll = 0; CallState.requestContacts(); });
        if (!CallState.serverSupported) { small(g, f, "No service", W / 2, SY + 50, MSG_SUB); return; }
        List<CallState.Contact> rows = conversations();
        int rowH = 27, top = SY + 40, bottom = SY + SH - 18;
        if (rows.isEmpty()) small(g, f, PhoneState.composing ? "No one else is online" : "No messages yet", W / 2, top + 10, MSG_SUB);
        int y = top - PhoneState.scroll * rowH;
        for (CallState.Contact c : rows) {
            if (y + rowH > top && y < bottom) {
                boolean unread = PhoneState.unread.contains(c.id());
                if (unread) roundRect(g, SX + 2, y + 11, 5, 5, 2, BLUE);
                PlayerFaceExtractor.extractRenderState(g, skin(c.id()), SX + 9, y + 5, 17);
                PhoneState.Text last = lastText(c.id());
                String time = last == null ? "" : LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(last.at()), java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("H:mm"));
                int tw = (int) (f.width(time) * 0.5f);
                g.text(f, f.plainSubstrByWidth(c.name(), SW - 36 - tw), SX + 31, y + 4, c.hasMod() ? BLACK : MSG_SUB, false);
                if (!time.isEmpty()) small(g, f, time, SX + SW - 4 - tw / 2, y + 5, MSG_SUB);
                String sub = last == null ? (c.hasMod() ? "Tap to text" : "Not available") : (last.mine() ? "You: " : "") + last.body();
                leftSmall(g, f, f.plainSubstrByWidth(sub, (SW - 36) * 2), SX + 31, y + 15, unread ? BLACK : MSG_SUB);
                if (hits != null && c.hasMod()) hits.add(new Hit(SX, y, SW, rowH, () -> { PhoneState.composing = false; PhoneState.openThread(c.id(), c.name()); }));
                g.fill(SX + 31, y + rowH - 1, SX + SW, y + rowH, MSG_LINE);
            }
            y += rowH;
        }
    }

    /** Conversations first (newest on top); in compose mode, or with no chats yet, everyone online. */
    static List<CallState.Contact> conversations() {
        List<CallState.Contact> all = new java.util.ArrayList<>(CallState.contacts);
        for (UUID id : PhoneState.threads.keySet())  // chats with people who went offline stay listed
            if (all.stream().noneMatch(c -> c.id().equals(id)))
                all.add(new CallState.Contact(id, PhoneState.threadNames.getOrDefault(id, "?"), "", false));
        if (PhoneState.composing) return all;
        List<CallState.Contact> withChats = new java.util.ArrayList<>(all.stream().filter(c -> lastText(c.id()) != null).toList());
        withChats.sort((a, b) -> Long.compare(lastText(b.id()).at(), lastText(a.id()).at()));
        return withChats;
    }

    private static PhoneState.Text lastText(UUID id) {
        List<PhoneState.Text> l = PhoneState.threads.get(id);
        return l == null || l.isEmpty() ? null : l.get(l.size() - 1);
    }

    static void leftSmall(GuiGraphicsExtractor g, Font f, String s, int x, int y, int color) {
        var pose = g.pose();
        pose.pushMatrix(); pose.translate(x, y); pose.scale(0.5f, 0.5f);
        g.text(f, s, 0, 0, color, false);
        pose.popMatrix();
    }

    /** One conversation: header with face + FaceTime button, bubbles (blue mine, grey theirs), compose box. */
    private static void thread(GuiGraphicsExtractor g, Font f, List<Hit> hits, long now) {
        g.fill(SX, SY, SX + SW, SY + SH, MSG_BG);
        g.fill(SX, SY + 11, SX + SW, SY + 38, 0xFFF6F6F8);
        g.fill(SX, SY + 38, SX + SW, SY + 39, MSG_LINE);
        backButton(g, f, hits, BLUE, PhoneState.App.MESSAGES);
        PlayerFaceExtractor.extractRenderState(g, skin(PhoneState.threadWith), W / 2 - 7, SY + 13, 14);
        label(g, f, f.plainSubstrByWidth(PhoneState.threadName, 100), W / 2, SY + 29, BLACK);
        circle(g, f, SX + SW - 11, SY + 24, 15, 0xFFF2F2F7, "\u25A3", GREEN, hits, () -> CallState.call(PhoneState.threadName));
        int inputY = SY + SH - 30;
        List<PhoneState.Text> l = PhoneState.threads.getOrDefault(PhoneState.threadWith, List.of());
        int maxW = SW - 34, y = inputY - 3;
        if (l.isEmpty()) small(g, f, "iMessage", W / 2, SY + 50, MSG_SUB);
        for (int i = l.size() - 1; i >= 0 && y > SY + 44; i--) {
            PhoneState.Text t = l.get(i);
            List<FormattedCharSequence> lines = f.split(Component.literal(t.body()), maxW);
            int bw = 0; for (var ln : lines) bw = Math.max(bw, f.width(ln));
            int bh = lines.size() * 9 + 5;
            y -= bh + 3;
            int bx = t.mine() ? SX + SW - bw - 11 : SX + 4;
            roundRect(g, bx, y, bw + 7, bh, 6, t.mine() ? BLUE : MSG_GREY_BUBBLE);
            int ly = y + 3;
            for (var ln : lines) { g.text(f, ln, bx + 4, ly, t.mine() ? WHITE : BLACK, false); ly += 9; }
        }
        // compose box
        g.fill(SX, inputY, SX + SW, SY + SH, MSG_BG);
        roundRect(g, SX + 4, inputY + 2, SW - 26, 15, 7, 0xFFD1D1D6);
        roundRect(g, SX + 5, inputY + 3, SW - 28, 13, 6, WHITE);
        String in = PhoneState.input.toString();
        String shown = in.isEmpty() ? "iMessage" : f.plainSubstrByWidth(in, SW - 40, true);
        boolean caret = (now / 500) % 2 == 0 && PocketCallClient.isUsingPhone();
        g.text(f, shown + (caret && !in.isEmpty() ? "_" : ""), SX + 10, inputY + 6, in.isEmpty() ? MSG_SUB : BLACK, false);
        if (caret && in.isEmpty()) g.fill(SX + 9, inputY + 5, SX + 10, inputY + 14, BLUE);
        circle(g, f, SX + SW - 11, inputY + 9, 16, in.isBlank() ? 0xFFC7C7CC : BLUE, "\u2191", WHITE, hits, PocketCallClient::sendTyped);
    }

    /** FaceTime app: white, big title, "New FaceTime" and the recent calls list (tap a row to call back). */
    private static void facetime(GuiGraphicsExtractor g, Font f, List<Hit> hits) {
        g.fill(SX, SY, SX + SW, SY + SH, 0xFFFFFFFF);
        backButton(g, f, hits, GREEN, PhoneState.App.HOME);
        bigTitle(g, f, "FaceTime", BLACK);
        roundRect(g, SX + 7, SY + 38, SW - 14, 16, 6, GREEN);
        Icons.draw(g, Icons.CAMERA, SX + 18, SY + 46, 10, WHITE);
        label(g, f, "New FaceTime", W / 2 + 6, SY + 43, WHITE);
        if (hits != null) hits.add(new Hit(SX + 7, SY + 38, SW - 14, 16, () -> { PhoneState.open(PhoneState.App.PHONE); CallState.requestContacts(); }));
        small(g, f, "Recent", SX + 18, SY + 60, 0xFF8E8E93);
        int rowH = 26, top = SY + 66, bottom = SY + SH - 18;
        if (PhoneState.recents.isEmpty()) small(g, f, "No recent calls", W / 2, top + 10, 0xFF8E8E93);
        int y = top - PhoneState.scroll * rowH;
        for (PhoneState.Recent r : PhoneState.recents) {
            if (y + rowH > top && y < bottom) {
                PlayerFaceExtractor.extractRenderState(g, skin(r.id()), SX + 6, y + 5, 16);
                g.text(f, f.plainSubstrByWidth(r.name(), SW - 48), SX + 27, y + 4, r.missed() ? END_RED : BLACK, false);
                small(g, f, (r.outgoing() ? "\u2197 " : "") + "FaceTime Video", SX + 27 + 26, y + 15, 0xFF8E8E93);
                circle(g, f, SX + SW - 11, y + rowH / 2, 14, WHITE, "\u24D8", BLUE, null, null);
                if (hits != null) hits.add(new Hit(SX, y, SW, rowH, () -> CallState.call(r.name())));
                g.fill(SX + 27, y + rowH - 1, SX + SW, y + rowH, 0xFFE5E5EA);
            }
            y += rowH;
        }
    }

    /** Brief gray "call ended" card with the face and name. */
    private static void ended(GuiGraphicsExtractor g, Font f, long now) {
        g.fillGradient(SX, SY, SX + SW, SY + SH, 0xFF8E8E93, 0xFF5A5A60);
        bigFace(g, now, false);
        g.centeredText(f, CallState.peerName, W / 2, SY + 112, WHITE);
        label(g, f, CallState.endText(CallState.lastEnd), W / 2, SY + 124, 0xFFE5E5EA);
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
        small(g, f, "Webcam is only used during calls;", W / 2, SY + 112, GREY);
        small(g, f, "a red CAM dot shows while it is on.", W / 2, SY + 118, GREY);
        if (!PhoneState.notices.isEmpty()) {
            small(g, f, "Notices", SX + 18, SY + 132, GREY);
            int y = SY + 140;
            for (String n : PhoneState.notices) { leftSmall(g, f, f.plainSubstrByWidth(n, (SW - 12) * 2), SX + 6, y, WHITE); y += 7; }
        }
    }

    private static void row(GuiGraphicsExtractor g, Font f, List<Hit> hits, int i, String label, String value, Runnable a) {
        int y = SY + 40 + i * 22;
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
        // "blurred" backdrop: the caller's face blown up past the screen, then darkened
        var tex = skin(CallState.peer).body().texturePath();   // centre strip of the face, stretched to the screen
        float half = 4f * SW / SH;
        g.blit(tex, SX, SY, SX + SW, SY + SH, (12 - half) / 64f, (12 + half) / 64f, 8 / 64f, 16 / 64f);
        g.fill(SX, SY, SX + SW, SY + SH, 0x99000000);
        g.fillGradient(SX, SY + SH / 2, SX + SW, SY + SH, 0x00000000, 0xCC000000);
        bigFace(g, now, true);
        g.centeredText(f, CallState.peerName, W / 2, SY + 112, WHITE);
        label(g, f, "FaceTime Video", W / 2, SY + 124, 0xFFD1D1D6);
        int y = SY + SH - 50;
        circle(g, f, SX + 26, y, 36, END_RED, "\u2715", WHITE, hits, CallState::decline);
        circle(g, f, SX + SW - 26, y, 36, GREEN, "\u260E", WHITE, hits, CallState::accept);
        label(g, f, "Decline", SX + 26, y + 22, WHITE);
        label(g, f, "Accept", SX + SW - 26, y + 22, WHITE);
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
            Selfie.drawPeer(g, SX, SY, SW, SH);
        } else if (CallState.peerCamera && VideoReceiver.hasVideo()) {
            cover(g, VideoReceiver.REMOTE, SX, SY, SW, SH, VideoReceiver.frameW, VideoReceiver.frameH);
        } else {
            callBackground(g);
            bigFace(g, now, false);
            small(g, f, CallState.peerCamera ? "Connecting video..." : "Camera off", W / 2, SY + 112, GREY);
        }
        g.fillGradient(SX, SY, SX + SW, SY + 22, 0x77000000, 0x00000000);
        g.fillGradient(SX, SY + SH - 50, SX + SW, SY + SH, 0x00000000, 0x88000000);
        if (PocketCallClient.config.showSelfPreview && VideoSender.transmitting()) {
            int pw = 32, ph = 46, px = SX + SW - pw - 5, py = SY + 18;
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

    /** FaceTime controls: effects (camera on/off), mute, flip (selfie / game view), red end; like the reference clip. */
    private static void callButtons(GuiGraphicsExtractor g, Font f, List<Hit> hits) {
        int y = SY + SH - 30, d = 22, step = (SW - 4) / 4;
        boolean active = CallState.phase == CallState.Phase.ACTIVE;
        boolean camOff = !VideoSender.cameraEnabled();
        String[] glyph = {"\u2605", CallState.muted ? "\u2298" : "\u25CE", "\u21BB", "\u2715"};
        boolean[] on = {camOff, CallState.muted, false, false};
        Runnable[] act = {VideoSender::toggleCamera, CallState::toggleMute, PocketCallClient::cycleSource, CallState::hangup};
        for (int i = 0; i < 4; i++) {
            int cx = SX + 2 + step / 2 + i * step;
            int bg = i == 3 ? END_RED : on[i] ? WHITE : 0xCC48484A;
            circle(g, f, cx, y, d, bg, glyph[i], on[i] ? BLACK : WHITE, (active || i == 3) ? hits : null, act[i]);
        }
        if (VideoSender.webcamError != null && PocketCallClient.config.videoSource == Protocol.SOURCE_WEBCAM)
            small(g, f, "Webcam unavailable", W / 2, y - 20, END_RED);
    }
}
