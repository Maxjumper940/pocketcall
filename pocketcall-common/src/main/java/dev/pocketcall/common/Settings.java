package dev.pocketcall.common;

/** Server-side tunables, loaded from the platform's config file. */
public record Settings(boolean enabled, int maxFps, int quality, int width, int height,
                       int allowedSources, int ringTimeoutSeconds, int maxFrameBytes,
                       boolean requirePermission) {
    public static Settings defaults() {
        return new Settings(true, 12, 60, 320, 240,
                Protocol.bit(Protocol.SOURCE_GAME) | Protocol.bit(Protocol.SOURCE_WEBCAM), 30, 60000, false);
    }
    public Settings sanitized() {
        return new Settings(enabled, clamp(maxFps, 1, 30), clamp(quality, 10, 95), clamp(width, 80, 640),
                clamp(height, 60, 480), allowedSources, clamp(ringTimeoutSeconds, 5, 120),
                clamp(maxFrameBytes, 4000, Protocol.MAX_CHUNK_BYTES * Protocol.MAX_CHUNKS_PER_FRAME), requirePermission);
    }
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
