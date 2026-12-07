package dev.pocketcall.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import dev.pocketcall.common.Msg;
import dev.pocketcall.common.Protocol;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Captures the local video source during an active call, JPEG-encodes it off-thread and sends it in chunks
 * that fit the vanilla serverbound payload limit. Nothing is captured outside an active call.
 */
public final class VideoSender {
    public static final Identifier LOCAL = Identifier.fromNamespaceAndPath("pocketcall", "video/local");
    private static final ExecutorService ENCODER = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "PocketCall encoder"); t.setDaemon(true); return t; });

    private static volatile boolean busy;
    private static long busySince;
    private static long nextAt;
    private static int frameId;
    private static boolean cameraEnabled = true; // in-call camera toggle
    private static DynamicTexture localTex;
    public static volatile String webcamError;
    public static long lastSentBytes;

    private VideoSender() {}

    public static boolean cameraEnabled() { return cameraEnabled; }
    public static void toggleCamera() { cameraEnabled = !cameraEnabled; CallState.sendMediaState(); if (!cameraEnabled) stopWebcam(); }

    /** Source actually being transmitted right now. */
    public static int activeSource() {
        int s = PocketCallClient.config.videoSource;
        if (!cameraEnabled || CallState.phase != CallState.Phase.ACTIVE || !CallState.sourceAllowed(s)) return Protocol.SOURCE_NONE;
        return s;
    }

    public static boolean transmitting() { return activeSource() != Protocol.SOURCE_NONE; }

    public static void tick(Minecraft mc) {
        int src = activeSource();
        if (src != Protocol.SOURCE_WEBCAM) stopWebcam();
        if (src == Protocol.SOURCE_NONE) { clearLocal(mc); return; }
        long now = System.currentTimeMillis();
        if (src == Protocol.SOURCE_SELFIE) { // no pixels: send where the selfie camera is aimed
            clearLocal(mc);
            if (now >= nextAt && mc.player != null) { nextAt = now + 100; CallState.sendPose(Selfie.ownYaw(), Selfie.ownPitch()); }
            return;
        }
        int fps = Math.max(1, Math.min(CallState.maxFps, PocketCallClient.config.maxFps));
        if (busy && now - busySince > 2000) busy = false; // watchdog: a capture never completed
        if (now < nextAt || busy) return;
        busySince = now;
        nextAt = now + 1000 / fps;
        if (src == Protocol.SOURCE_GAME) captureGame(mc);
        else if (src == Protocol.SOURCE_WEBCAM) captureWebcam();
    }

    private static void captureGame(Minecraft mc) {
        RenderTarget target = mc.gameRenderer.mainRenderTarget();
        if (target == null) return;
        int factor = 1;
        for (int f = 4; f >= 2; f--) if (target.width % f == 0 && target.height % f == 0 && target.width / f >= CallState.width) { factor = f; break; }
        busy = true;
        try {
            Screenshot.takeScreenshot(target, factor, img -> {
                byte[] rgb;
                try { rgb = sample(img, CallState.width, CallState.height); }
                finally { img.close(); }
                submit(rgb, CallState.width, CallState.height);
            });
        } catch (Throwable t) {
            busy = false;
        }
    }

    private static void captureWebcam() {
        busy = true;
        ENCODER.execute(() -> {
            try {
                byte[] rgb = WebcamGrabber.grab(CallState.width, CallState.height);
                if (rgb == null) { busy = false; return; }
                webcamError = null;
                encodeAndSend(rgb, CallState.width, CallState.height);
            } catch (Throwable t) {
                webcamError = "Webcam unavailable: " + t.getClass().getSimpleName();
                busy = false;
            }
        });
    }

    private static void submit(byte[] rgb, int w, int h) {
        ENCODER.execute(() -> encodeAndSend(rgb, w, h));
    }

    private static void encodeAndSend(byte[] rgb, int w, int h) {
        try {
            int q = CallState.quality;
            byte[] jpeg = Jpeg.encode(rgb, w, h, q);
            while (jpeg != null && jpeg.length > CallState.maxFrameBytes && q > 15) { q -= 15; jpeg = Jpeg.encode(rgb, w, h, q); }
            if (jpeg == null || jpeg.length > Protocol.MAX_CHUNK_BYTES * Protocol.MAX_CHUNKS_PER_FRAME) return;
            byte[] fj = jpeg;
            Minecraft.getInstance().execute(() -> {
                if (activeSource() == Protocol.SOURCE_NONE) return;
                for (byte[] chunk : chunk(++frameId, fj)) CallState.send(chunk);
                lastSentBytes = fj.length;
                if (PocketCallClient.config.showSelfPreview) showLocal(rgb, w, h);
            });
        } finally {
            busy = false;
        }
    }

    /** Splits an encoded frame into serverbound-sized chunks. */
    public static java.util.List<byte[]> chunk(int id, byte[] jpeg) {
        int count = (jpeg.length + Protocol.MAX_CHUNK_BYTES - 1) / Protocol.MAX_CHUNK_BYTES;
        java.util.List<byte[]> out = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int off = i * Protocol.MAX_CHUNK_BYTES, len = Math.min(Protocol.MAX_CHUNK_BYTES, jpeg.length - off);
            out.add(Msg.frameChunk(true, id, i, count, jpeg, off, len));
        }
        return out;
    }

    /** Centre-crops to the target aspect ratio and nearest-samples to w x h packed RGB. */
    static byte[] sample(NativeImage img, int w, int h) {
        int sw = img.getWidth(), sh = img.getHeight();
        double targetAspect = (double) w / h;
        int cw = sw, ch = sh;
        if ((double) sw / sh > targetAspect) cw = (int) (sh * targetAspect); else ch = (int) (sw / targetAspect);
        int ox = (sw - cw) / 2, oy = (sh - ch) / 2;
        byte[] out = new byte[w * h * 3];
        int i = 0;
        for (int y = 0; y < h; y++) {
            int sy = oy + (int) ((y + 0.5) * ch / h);
            for (int x = 0; x < w; x++) {
                int argb = img.getPixel(ox + (int) ((x + 0.5) * cw / w), sy);
                out[i++] = (byte) (argb >> 16); out[i++] = (byte) (argb >> 8); out[i++] = (byte) argb;
            }
        }
        return out;
    }

    private static void showLocal(byte[] rgb, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        NativeImage img = new NativeImage(w, h, false);
        for (int y = 0, i = 0; y < h; y++) for (int x = 0; x < w; x++, i += 3)
            img.setPixelABGR(x, y, 0xFF000000 | ((rgb[i + 2] & 0xFF) << 16) | ((rgb[i + 1] & 0xFF) << 8) | (rgb[i] & 0xFF));
        if (localTex == null) {
            localTex = new DynamicTexture(() -> "pocketcall local preview", img);
            mc.getTextureManager().register(LOCAL, localTex);
        } else {
            localTex.setPixels(img);
        }
        localTex.upload();
    }

    public static boolean hasLocal() { return localTex != null; }

    private static void clearLocal(Minecraft mc) {
        if (localTex != null) { mc.getTextureManager().release(LOCAL); localTex = null; }
    }

    private static void stopWebcam() {
        if (WebcamGrabber.isOpen()) ENCODER.execute(WebcamGrabber::close);
    }
}
