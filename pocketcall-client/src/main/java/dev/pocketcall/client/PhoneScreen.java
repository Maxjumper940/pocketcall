package dev.pocketcall.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/** Interactive phone: contacts, accept/decline, in-call controls. */
public final class PhoneScreen extends net.minecraft.client.gui.screens.Screen {
    private final List<PhoneRenderer.Hit> hits = new ArrayList<>();
    private int scroll;
    private long lastRefresh;

    public PhoneScreen() { super(Component.literal("PocketCall")); }

    @Override protected void init() { CallState.requestContacts(); lastRefresh = System.currentTimeMillis(); }

    @Override public void tick() {
        if (CallState.phase == CallState.Phase.IDLE && System.currentTimeMillis() - lastRefresh > 5000) {
            CallState.requestContacts();
            lastRefresh = System.currentTimeMillis();
        }
    }

    int phoneH() { return Math.min(230, height - 20); }
    int phoneW() { return (int) (phoneH() * 0.52f); }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        hits.clear();
        int h = phoneH(), w = phoneW();
        PhoneRenderer.draw(g, 12, height - h - 10, w, h, hits, scroll);
        g.text(font, "Esc to close", 12 + w + 8, height - 20, 0xFFAAAAAA, true);
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        for (PhoneRenderer.Hit hit : List.copyOf(hits)) {
            if (hit.contains(e.x(), e.y())) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                hit.action().run();
                return true;
            }
        }
        return super.mouseClicked(e, doubleClick);
    }

    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) {
        int max = Math.max(0, CallState.contacts.size() - 5);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(sy)));
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        if (PocketCallClient.PHONE_KEY.matches(e)) { onClose(); return true; }
        return super.keyPressed(e);
    }

    @Override public boolean isPauseScreen() { return false; }
}
