package dev.pocketcall.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** Phone-like sounds: an incoming trill (ring, ring, pause) and a slow ringback while calling out. */
final class Ringer {
    static final int CYCLE = 60;       // ticks per ring cycle (3 s)
    static final int RING_TICKS = 20;  // trill length at the start of each cycle

    private Ringer() {}

    /** True during the "ring" part of the cycle (used by the vibrate animation too). */
    static boolean ringing(int tick) { return CallState.phase == CallState.Phase.INCOMING && tick % CYCLE < RING_TICKS; }

    static void tick(Minecraft mc, int tick) {
        if (!PocketCallClient.config.ringtone) return;
        if (CallState.phase == CallState.Phase.INCOMING) {
            int t = tick % CYCLE;
            if (t < RING_TICKS && t % 3 == 0)
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), (t / 3) % 2 == 0 ? 1.26f : 1.0f, 0.7f));
        } else if (CallState.phase == CallState.Phase.OUTGOING && tick % 50 == 0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.84f, 0.35f));
        }
    }
}
