package dev.pocketcall.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.joml.Vector2f;

/**
 * Invisible input layer while you "use" the held phone: shows the cursor, maps clicks onto the phone
 * (which is drawn by the HUD in the player's hand) and takes typing for Messages. Esc = keep holding it and walk.
 */
public final class PhoneScreen extends net.minecraft.client.gui.screens.Screen {
    private long lastRefresh;

    public PhoneScreen() { super(Component.literal("Phone")); }

    @Override protected void init() { CallState.requestContacts(); lastRefresh = System.currentTimeMillis(); }

    @Override public void tick() {
        if (System.currentTimeMillis() - lastRefresh > 5000) { CallState.requestContacts(); lastRefresh = System.currentTimeMillis(); }
        if (!PhoneState.wantsOut()) onClose();
    }

    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) { /* world stays visible */ }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float d) { /* the HUD draws the phone */ }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        Vector2f p = PocketCallClient.toPhone(e.x(), e.y());
        if (p != null) {
            for (PhoneRenderer.Hit hit : java.util.List.copyOf(PocketCallClient.hits)) {
                if (hit.contains(p.x, p.y)) {
                    minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4f, 0.5f));
                    hit.action().run();
                    return true;
                }
            }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) {
        int max = Math.max(0, CallState.contacts.size() - 6);
        PhoneState.scroll = Math.max(0, Math.min(max, PhoneState.scroll - (int) Math.signum(sy)));
        return true;
    }

    private static boolean typing() { return PhoneState.app == PhoneState.App.THREAD && !(CallState.phase == CallState.Phase.ACTIVE && PhoneRenderer.inCallView && PhoneState.app == PhoneState.App.HOME); }

    @Override public boolean keyPressed(KeyEvent e) {
        int k = e.key();
        if (typing()) {
            if (k == InputConstants.KEY_BACKSPACE) { if (!PhoneState.input.isEmpty()) PhoneState.input.setLength(PhoneState.input.length() - 1); return true; }
            if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) { PocketCallClient.sendTyped(); return true; }
            if (k != InputConstants.KEY_ESCAPE) return true; // swallow (incl. P) while typing
        } else if (PocketCallClient.PHONE_KEY.matches(e)) {
            PhoneState.putAway();
            onClose();
            return true;
        }
        return super.keyPressed(e); // Esc closes the screen; the phone stays in hand
    }

    @Override public boolean charTyped(CharacterEvent e) {
        if (typing() && e.isAllowedChatCharacter() && PhoneState.input.length() < dev.pocketcall.common.Protocol.MAX_MESSAGE_CHARS) {
            PhoneState.input.append(e.codepointAsString());
        }
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
}
