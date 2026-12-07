package dev.pocketcall.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import java.util.UUID;

/**
 * The "front camera": renders a player model facing the viewer, head-and-shoulders, aimed by where that player
 * is looking. Nothing is captured or uploaded for this; only two angles travel over the network (C_POSE).
 */
public final class Selfie {
    private static RemotePlayer stand; // stand-in for a peer whose entity isn't loaded (other server / far away)
    private static float smoothYaw, smoothPitch;

    private Selfie() {}

    /** Head turn relative to the body (how you aim the phone with the mouse). */
    public static float ownYaw() {
        Player p = Minecraft.getInstance().player;
        return p == null ? 0 : Mth.clamp(Mth.wrapDegrees(p.getYHeadRot() - p.yBodyRot), -28f, 28f);
    }

    public static float ownPitch() {
        Player p = Minecraft.getInstance().player;
        return p == null ? 0 : Mth.clamp(p.getXRot() * 0.6f, -25f, 25f);
    }

    static LivingEntity peerEntity() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || CallState.peer == null) return null;
        Player loaded = mc.level.getPlayerByUUID(CallState.peer);
        if (loaded != null) return loaded;
        if (stand == null || !stand.getUUID().equals(CallState.peer) || stand.level() != mc.level)
            stand = new RemotePlayer(mc.level, new GameProfile(CallState.peer, CallState.peerName == null ? "?" : CallState.peerName));
        return stand;
    }

    /** Own selfie (mirrored, like a front camera preview), in phone-local coordinates. */
    public static void drawOwn(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) draw(g, mc.player, x, y, w, h, -ownYaw(), ownPitch());
    }

    public static void drawPeer(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        LivingEntity e = peerEntity();
        smoothYaw += (CallState.peerYaw - smoothYaw) * 0.25f;
        smoothPitch += (CallState.peerPitch - smoothPitch) * 0.25f;
        if (e != null) draw(g, e, x, y, w, h, smoothYaw, smoothPitch);
    }

    /** Draws {@code e} facing the viewer inside a phone-local rect; the rect is mapped to screen space first. */
    static void draw(GuiGraphicsExtractor g, LivingEntity e, int x, int y, int w, int h, float yaw, float pitch) {
        var pose = g.pose();
        Matrix3x2f m = new Matrix3x2f(pose);
        Vector2f a = m.transformPosition(new Vector2f(x, y)), b = m.transformPosition(new Vector2f(x + w, y + h));
        Vector2f c = m.transformPosition(new Vector2f(x + w, y)), d = m.transformPosition(new Vector2f(x, y + h));
        // largest upright box inside the (possibly tilted) rect, so the model never spills past the phone screen
        int x0 = Math.round(Math.max(a.x, d.x)), y0 = Math.round(Math.max(a.y, c.y));
        int x1 = Math.round(Math.min(b.x, c.x)), y1 = Math.round(Math.min(b.y, d.y));
        if (x1 - x0 < 4 || y1 - y0 < 4) return;
        // inverse of InventoryScreen's mouse -> angle mapping: yRot = atan(dx/40)*20, xRot = -atan(dy/40)*20
        yaw = Mth.clamp(yaw, -28f, 28f); pitch = Mth.clamp(pitch, -25f, 25f);
        float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f;
        float mouseX = cx - 40f * (float) Math.tan(yaw / 20f);
        float mouseY = cy + 40f * (float) Math.tan(pitch / 20f);
        int scale = Math.max(4, Math.round((y1 - y0) / 1.45f)); // head + shoulders
        pose.pushMatrix();
        pose.identity();
        g.enableScissor(x0, y0, x1, y1); // the model is framed bigger than the box (head + shoulders); clip it here
        InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, scale, 0.42f, mouseX, mouseY, e);
        g.disableScissor();
        pose.popMatrix();
    }
}
