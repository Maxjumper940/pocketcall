package dev.pocketcall.client;

import com.mojang.blaze3d.platform.NativeImage;
import org.lwjgl.stb.STBIWriteCallback;
import org.lwjgl.stb.STBImage;
import org.lwjgl.stb.STBImageWrite;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** JPEG encode/decode through the stb libraries Minecraft already ships with (no AWT needed). */
public final class Jpeg {
    private Jpeg() {}

    /** Encodes packed RGB bytes (w*h*3). */
    public static byte[] encode(byte[] rgb, int w, int h, int quality) {
        ByteBuffer in = MemoryUtil.memAlloc(rgb.length);
        ByteArrayOutputStream out = new ByteArrayOutputStream(24 * 1024);
        try (STBIWriteCallback cb = STBIWriteCallback.create((ctx, data, size) -> {
            ByteBuffer chunk = STBIWriteCallback.getData(data, size);
            byte[] tmp = new byte[size];
            chunk.get(tmp);
            out.write(tmp, 0, size);
        })) {
            in.put(rgb).flip();
            if (STBImageWrite.stbi_write_jpg_to_func(cb, 0L, w, h, 3, in, quality) == 0) return null;
        } finally {
            MemoryUtil.memFree(in);
        }
        return out.toByteArray();
    }

    /** Decodes a JPEG into a new NativeImage (caller owns it), or null. */
    public static NativeImage decode(byte[] jpeg) {
        ByteBuffer in = MemoryUtil.memAlloc(jpeg.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            in.put(jpeg).flip();
            IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), c = stack.mallocInt(1);
            ByteBuffer px = STBImage.stbi_load_from_memory(in, w, h, c, 4);
            if (px == null) return null;
            try {
                int W = w.get(0), H = h.get(0);
                if (W <= 0 || H <= 0 || W > 1024 || H > 1024) return null;
                NativeImage img = new NativeImage(W, H, false);
                for (int y = 0; y < H; y++) {
                    for (int x = 0; x < W; x++) {
                        int i = (y * W + x) * 4;
                        int r = px.get(i) & 0xFF, g = px.get(i + 1) & 0xFF, b = px.get(i + 2) & 0xFF;
                        img.setPixelABGR(x, y, 0xFF000000 | (b << 16) | (g << 8) | r);
                    }
                }
                return img;
            } finally {
                STBImage.stbi_image_free(px);
            }
        } finally {
            MemoryUtil.memFree(in);
        }
    }
}
