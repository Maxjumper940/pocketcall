package dev.pocketcall.client;

import com.github.sarxos.webcam.Webcam;

import java.awt.Dimension;
import java.awt.image.BufferedImage;

/** Optional webcam capture (only touched after the player opts in). Runs on the encoder thread. */
final class WebcamGrabber {
    private static Webcam cam;
    private WebcamGrabber() {}

    static boolean isOpen() { return cam != null; }

    static byte[] grab(int w, int h) throws Exception {
        if (cam == null) {
            Webcam c = Webcam.getDefault(3000);
            if (c == null) throw new IllegalStateException("no webcam found");
            Dimension best = null;
            for (Dimension d : c.getViewSizes()) if (best == null || Math.abs(d.width - w) < Math.abs(best.width - w)) best = d;
            if (best != null) c.setViewSize(best);
            c.open();
            cam = c;
        }
        BufferedImage img = cam.getImage();
        if (img == null) return null;
        int sw = img.getWidth(), sh = img.getHeight();
        double aspect = (double) w / h;
        int cw = sw, ch = sh;
        if ((double) sw / sh > aspect) cw = (int) (sh * aspect); else ch = (int) (sw / aspect);
        int ox = (sw - cw) / 2, oy = (sh - ch) / 2;
        byte[] out = new byte[w * h * 3];
        int i = 0;
        for (int y = 0; y < h; y++) {
            int sy = oy + (int) ((y + 0.5) * ch / h);
            for (int x = 0; x < w; x++) {
                // mirror horizontally so it feels like a front camera
                int rgb = img.getRGB(ox + cw - 1 - (int) ((x + 0.5) * cw / w), sy);
                out[i++] = (byte) (rgb >> 16); out[i++] = (byte) (rgb >> 8); out[i++] = (byte) rgb;
            }
        }
        return out;
    }

    static void close() {
        if (cam != null) { try { cam.close(); } catch (Throwable ignored) {} cam = null; }
    }
}
