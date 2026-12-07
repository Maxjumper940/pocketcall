package dev.pocketcall.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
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

    public PhoneScreen() { super(Component.literal("Phone")); }

    @Override protected void init() { CallState.requestContacts(); }

    @Override public void tick() {
        if (!PhoneState.wantsOut()) super.onClose();
    }

    /** Closing the phone screen (Esc) puts the phone away. A call keeps going; press P to get back to it. */
    @Override public void onClose() {
        PhoneState.putAway();
        super.onClose();
    }

    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) { /* world stays visible */ }

    /** The HUD draws the phone; this only adds tap feedback: the button under the mouse lights up, plus a small pointer. */
    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float d) {
        Vector2f p = PocketCallClient.toPhone(mx, my);
        if (p != null) {
            for (PhoneRenderer.Hit hit : java.util.List.copyOf(PocketCallClient.hits)) {
                if (hit.contains(p.x, p.y)) {
                    var pose = g.pose();
                    pose.pushMatrix();
                    pose.set(PocketCallClient.phoneMatrix());
                    g.fill(hit.x(), hit.y(), hit.x() + hit.w(), hit.y() + hit.h(), 0x30FFFFFF);
                    pose.popMatrix();
                    break;
                }
            }
        }
        // pointer (some setups hide the system cursor in game; this one is always visible)
        g.fill(mx, my, mx + 1, my + 7, 0xFF000000);
        for (int i = 0; i < 5; i++) g.fill(mx + 1, my + 1 + i, mx + 2 + i, my + 2 + i, 0xFFFFFFFF);
        g.fill(mx + 1, my + 6, mx + 3, my + 7, 0xFFFFFFFF);
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        PocketCallClient.clickPhone(e.x(), e.y());
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) {
        int max = Math.max(0, (PhoneState.app == PhoneState.App.FACETIME ? PhoneState.recents.size() : CallState.contacts.size()) - 5);
        PhoneState.scroll = Math.max(0, Math.min(max, PhoneState.scroll - (int) Math.signum(sy)));
        return true;
    }

    private static boolean typing() { return PhoneState.app == PhoneState.App.THREAD && !(CallState.phase == CallState.Phase.ACTIVE && PhoneRenderer.inCallView && PhoneState.app == PhoneState.App.HOME); }

    /** Walking keys keep working while the phone is focused (the cursor stays free; no mouse-look). */
    private KeyMapping movementKey(KeyEvent e) {
        var o = minecraft.options;
        for (KeyMapping k : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint})
            if (k.matches(e)) return k;
        return null;
    }

    @Override public boolean keyReleased(KeyEvent e) {
        KeyMapping m = movementKey(e);
        if (m != null) { m.setDown(false); return true; }
        return super.keyReleased(e);
    }

    @Override public void removed() {
        var o = minecraft.options; // don't leave the player walking after the phone closes
        for (KeyMapping k : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint}) k.setDown(false);
        super.removed();
    }

    @Override public boolean keyPressed(KeyEvent e) {
        int k = e.key();
        if (!typing()) {
            KeyMapping m = movementKey(e);
            if (m != null) { m.setDown(true); return true; }
        }
        if (typing()) {
            if (k == InputConstants.KEY_BACKSPACE) { if (!PhoneState.input.isEmpty()) PhoneState.input.setLength(PhoneState.input.length() - 1); return true; }
            if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) { PocketCallClient.sendTyped(); return true; }
            if (k != InputConstants.KEY_ESCAPE) return true; // swallow (incl. P) while typing
        } else if (PocketCallClient.PHONE_KEY.matches(e)) {
            onClose();
            return true;
        }
        return super.keyPressed(e); // Esc closes the screen and puts the phone away
    }

    @Override public boolean charTyped(CharacterEvent e) {
        if (typing() && e.isAllowedChatCharacter() && PhoneState.input.length() < dev.pocketcall.common.Protocol.MAX_MESSAGE_CHARS) {
            PhoneState.input.append(e.codepointAsString());
        }
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
}
