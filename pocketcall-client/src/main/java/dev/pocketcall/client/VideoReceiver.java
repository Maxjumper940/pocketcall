package dev.pocketcall.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.pocketcall.common.Msg;
import dev.pocketcall.common.Protocol;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reassembles chunked JPEG frames from the peer and shows the newest one. Frames are never written to disk. */
public final class VideoReceiver {
    public static final Identifier REMOTE = Identifier.fromNamespaceAndPath("pocketcall", "video/remote");
    private static final ExecutorService DECODER = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "PocketCall decoder"); t.setDaemon(true); return t; });

    private static int curId = Integer.MIN_VALUE, curCount, received;
    private static byte[][] parts;
    private static volatile boolean decoding;
    private static DynamicTexture texture;
    public static int frameW, frameH;
    public static long lastFrameAt;

    private VideoReceiver() {}

    static void onChunk(Msg.Reader r) throws java.io.IOException {
        int id = r.i(), idx = r.s(), count = r.s(), len = r.i();
        if (count < 1 || count > Protocol.MAX_CHUNKS_PER_FRAME || idx < 0 || idx >= count || len < 0 || len > Protocol.MAX_CHUNK_BYTES) return;
        byte[] data = r.bytes(len);
        if (id != curId) { curId = id; curCount = count; received = 0; parts = new byte[count][]; }
        if (parts[idx] == null) { parts[idx] = data; received++; }
        if (received == curCount) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            for (byte[] p : parts) all.write(p, 0, p.length);
            parts = null; curId = Integer.MIN_VALUE;
            if (decoding) return; // drop frame if still decoding the previous one
            decoding = true;
            byte[] jpeg = all.toByteArray();
            DECODER.execute(() -> {
                NativeImage img = null;
                try { img = Jpeg.decode(jpeg); } catch (Throwable ignored) {}
                NativeImage fimg = img;
                Minecraft.getInstance().execute(() -> { decoding = false; if (fimg != null) show(fimg); });
            });
        }
    }

    private static void show(NativeImage img) {
        if (CallState.phase != CallState.Phase.ACTIVE) { img.close(); return; }
        Minecraft mc = Minecraft.getInstance();
        if (texture == null || frameW != img.getWidth() || frameH != img.getHeight()) {
            if (texture != null) mc.getTextureManager().release(REMOTE);
            texture = new DynamicTexture(() -> "pocketcall remote video", img);
            mc.getTextureManager().register(REMOTE, texture);
            frameW = img.getWidth(); frameH = img.getHeight();
        } else {
            texture.setPixels(img); // closes the previous image
        }
        texture.upload();
        lastFrameAt = System.currentTimeMillis();
    }

    public static boolean hasVideo() { return texture != null && System.currentTimeMillis() - lastFrameAt < 3000; }

    public static void clear() {
        parts = null; curId = Integer.MIN_VALUE;
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(REMOTE);
            texture = null;
        }
        frameW = frameH = 0;
    }
}
