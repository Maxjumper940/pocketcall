package dev.pocketcall.client;

/** Vibration while a call rings: short buzz bursts in step with the ringtone (used by the banner and the held phone). */
final class RingIndicator {
    private RingIndicator() {}

    /** Horizontal buzz offset (-1..1) during a buzz burst, 0 otherwise. */
    static float shake() {
        long now = System.currentTimeMillis();
        if (now % 3000 >= 1000) return 0;
        return (float) Math.sin(now / 18.0);
    }
}
