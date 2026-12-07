package dev.pocketcall.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pocketcall.common.Protocol;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Per-player settings, stored in config/pocketcall.json. Webcam is off until the player picks it. */
public final class ClientConfig {
    public int videoSource = Protocol.SOURCE_SELFIE; // NONE, GAME, WEBCAM or SELFIE
    public int configVersion = 0;
    public int maxFps = 12;
    public boolean showSelfPreview = true;
    public float hudScale = 1.0f;
    public boolean tilt = true; // slight inward lean (rotation only)
    public boolean ringtone = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("pocketcall.json"); }

    public static ClientConfig load() {
        try {
            Path p = path();
            if (Files.exists(p)) {
                ClientConfig c = GSON.fromJson(Files.readString(p), ClientConfig.class);
                if (c != null) {
                    if (c.configVersion < 3) { c.videoSource = Protocol.SOURCE_SELFIE; c.hudScale = 1.0f; c.tilt = false; c.configVersion = 3; c.save(); } // 0.3.0: selfie by default
                    if (c.configVersion < 4) { c.tilt = true; c.configVersion = 4; c.save(); } // 0.3.1: inward lean, no shear
                    return c;
                }
            }
        } catch (Exception ignored) {}
        ClientConfig c = new ClientConfig();
        c.configVersion = 4;
        c.save();
        return c;
    }

    public void save() {
        try { Files.writeString(path(), GSON.toJson(this)); } catch (Exception ignored) {}
    }
}
