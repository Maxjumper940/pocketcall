package dev.pocketcall.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Vector icons: each one is a shape in unit space (0..1), rasterised once into a 24x24 anti-aliased coverage mask
 * (4x4 supersampling) and drawn as merged horizontal runs. Sharp, readable at phone size, any colour.
 */
final class Icons {
    private Icons() {}

    interface Shape { boolean in(double x, double y); }
    static final int N = 24;

    /** Coverage 0..255 per cell. */
    record Icon(int[] a) {}

    static Icon make(Shape s) {
        int[] a = new int[N * N];
        for (int y = 0; y < N; y++)
            for (int x = 0; x < N; x++) {
                int c = 0;
                for (int sy = 0; sy < 4; sy++)
                    for (int sx = 0; sx < 4; sx++)
                        if (s.in((x + (sx + 0.5) / 4) / N, (y + (sy + 0.5) / 4) / N)) c++;
                a[y * N + x] = c * 255 / 16;
            }
        return new Icon(a);
    }

    // ---- shape helpers
    static Shape circle(double cx, double cy, double r) { return (x, y) -> (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r; }
    static Shape ring(double cx, double cy, double r0, double r1) {
        return (x, y) -> { double d = Math.hypot(x - cx, y - cy); return d >= r0 && d <= r1; };
    }
    static Shape rect(double x0, double y0, double x1, double y1) { return (x, y) -> x >= x0 && x <= x1 && y >= y0 && y <= y1; }
    static Shape rrect(double x0, double y0, double x1, double y1, double r) {
        return (x, y) -> {
            if (x < x0 || x > x1 || y < y0 || y > y1) return false;
            double dx = Math.max(Math.max(x0 + r - x, x - (x1 - r)), 0), dy = Math.max(Math.max(y0 + r - y, y - (y1 - r)), 0);
            return dx * dx + dy * dy <= r * r;
        };
    }
    /** Capsule (thick line with round caps). */
    static Shape seg(double x0, double y0, double x1, double y1, double w) {
        return (x, y) -> {
            double vx = x1 - x0, vy = y1 - y0, t = ((x - x0) * vx + (y - y0) * vy) / (vx * vx + vy * vy);
            t = Math.max(0, Math.min(1, t));
            double dx = x - (x0 + t * vx), dy = y - (y0 + t * vy);
            return dx * dx + dy * dy <= w * w;
        };
    }
    static Shape poly(double... p) {
        return (x, y) -> {
            boolean in = false;
            for (int i = 0, j = p.length / 2 - 1; i < p.length / 2; j = i++) {
                double xi = p[2 * i], yi = p[2 * i + 1], xj = p[2 * j], yj = p[2 * j + 1];
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) in = !in;
            }
            return in;
        };
    }
    static Shape or(Shape... s) { return (x, y) -> { for (Shape t : s) if (t.in(x, y)) return true; return false; }; }
    static Shape minus(Shape a, Shape b) { return (x, y) -> a.in(x, y) && !b.in(x, y); }
    static double ang(double x, double y, double cx, double cy) { return Math.toDegrees(Math.atan2(y - cy, x - cx)); }

    // ---- the icons
    static final Icon PHONE = make(or(
            (x, y) -> { double d = Math.hypot(x - 0.70, y - 0.30), a = ang(x, y, 0.70, 0.30); return d >= 0.30 && d <= 0.45 && a >= 92 && a <= 178; },
            seg(0.27, 0.30, 0.20, 0.17, 0.115), seg(0.70, 0.73, 0.83, 0.80, 0.115)));
    static final Icon MESSAGE = make(or(
            (x, y) -> { double dx = (x - 0.5) / 0.42, dy = (y - 0.45) / 0.33; return dx * dx + dy * dy <= 1; },
            poly(0.24, 0.60, 0.12, 0.88, 0.44, 0.74)));
    static final Icon CAMERA = make(or(rrect(0.06, 0.27, 0.64, 0.73, 0.10), poly(0.62, 0.46, 0.94, 0.28, 0.94, 0.72, 0.62, 0.54)));
    static final Icon GEAR = make((x, y) -> {
        double d = Math.hypot(x - 0.5, y - 0.5), a = Math.atan2(y - 0.5, x - 0.5);
        double outer = Math.cos(8 * a) > -0.1 ? 0.45 : 0.35;
        return d <= outer && d >= 0.15;
    });
    static final Icon CLOSE = make(or(seg(0.24, 0.24, 0.76, 0.76, 0.085), seg(0.76, 0.24, 0.24, 0.76, 0.085)));
    static final Icon FLIP = make(or(
            (x, y) -> { double d = Math.hypot(x - 0.5, y - 0.5), a = ang(x, y, 0.5, 0.5); return d >= 0.24 && d <= 0.33 && !(a > -75 && a < -5); },
            poly(0.62, 0.10, 0.90, 0.30, 0.60, 0.40)));
    static final Icon HOME = make(or(poly(0.5, 0.12, 0.92, 0.50, 0.08, 0.50), rect(0.20, 0.48, 0.80, 0.88)));
    static final Icon SEND = make(poly(0.5, 0.12, 0.84, 0.48, 0.61, 0.48, 0.61, 0.88, 0.39, 0.88, 0.39, 0.48, 0.16, 0.48));
    static final Icon STAR = make(star());
    static final Icon MIC = make(mic());
    static final Icon MIC_OFF = make(or(minus(mic(), seg(0.16, 0.12, 0.84, 0.88, 0.12)), seg(0.16, 0.12, 0.84, 0.88, 0.055)));
    static final Icon INFO = make(or(ring(0.5, 0.5, 0.37, 0.46), circle(0.5, 0.31, 0.065), rect(0.455, 0.43, 0.545, 0.72)));
    static final Icon BACK = make(or(seg(0.64, 0.18, 0.34, 0.5, 0.075), seg(0.34, 0.5, 0.64, 0.82, 0.075)));
    static final Icon PENCIL = make(or(seg(0.30, 0.70, 0.76, 0.24, 0.10), poly(0.16, 0.84, 0.22, 0.62, 0.38, 0.78)));
    static final Icon VIDEO = CAMERA;
    /** Wi-Fi: dot + three arcs, drawn separately so inactive arcs can be dimmed. */
    static final Icon[] WIFI = {
            make(circle(0.5, 0.80, 0.09)),
            make(wifiBand(0.24, 0.36)), make(wifiBand(0.46, 0.58)), make(wifiBand(0.68, 0.80))};

    private static Shape wifiBand(double r0, double r1) {
        return (x, y) -> { double d = Math.hypot(x - 0.5, y - 0.80); return d >= r0 && d <= r1 && y < 0.80 && Math.abs(x - 0.5) <= (0.80 - y) * 1.05; };
    }
    private static Shape mic() {
        return or(seg(0.5, 0.22, 0.5, 0.44, 0.135),
                (x, y) -> { double d = Math.hypot(x - 0.5, y - 0.44); return y >= 0.44 && d >= 0.22 && d <= 0.285; },
                rect(0.465, 0.70, 0.535, 0.84), rrect(0.33, 0.82, 0.67, 0.89, 0.03));
    }
    private static Shape star() {
        double[] p = new double[20];
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? 0.46 : 0.19, a = Math.toRadians(-90 + i * 36);
            p[2 * i] = 0.5 + r * Math.cos(a); p[2 * i + 1] = 0.54 + r * Math.sin(a);
        }
        return poly(p);
    }

    /** Maps the glyph characters used by the UI code to icons; null = draw the text as-is. */
    static Icon of(String glyph) {
        return switch (glyph) {
            case "\u260E" -> PHONE;
            case "\u2709" -> MESSAGE;
            case "\u2699" -> GEAR;
            case "\u2715" -> CLOSE;
            case "\u25A3" -> CAMERA;
            case "\u21BB" -> FLIP;
            case "\u2302" -> HOME;
            case "\u2191" -> SEND;
            case "\u2605" -> STAR;
            case "\u25CE" -> MIC;
            case "\u2298" -> MIC_OFF;
            case "\u24D8" -> INFO;
            case "\u2190" -> BACK;
            case "\u270E" -> PENCIL;
            default -> null;
        };
    }

    static void draw(GuiGraphicsExtractor g, Icon icon, float cx, float cy, float size, int color) {
        if (icon == null) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx - size / 2f, cy - size / 2f);
        pose.scale(size / N, size / N);
        int baseA = (color >>> 24), rgb = color & 0xFFFFFF;
        int[] a = icon.a();
        for (int y = 0; y < N; y++) {
            int x = 0;
            while (x < N) {
                int v = a[y * N + x];
                // quantise so neighbouring cells merge into one fill
                int q = v < 16 ? 0 : v > 239 ? 255 : (v / 32) * 32 + 16;
                int x1 = x + 1;
                while (x1 < N) {
                    int w = a[y * N + x1];
                    int q2 = w < 16 ? 0 : w > 239 ? 255 : (w / 32) * 32 + 16;
                    if (q2 != q) break;
                    x1++;
                }
                if (q > 0) g.fill(x, y, x1, y + 1, ((q * baseA / 255) << 24) | rgb);
                x = x1;
            }
        }
        pose.popMatrix();
    }
}
