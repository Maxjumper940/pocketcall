package dev.pocketcall.paper;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import org.bukkit.Bukkit;

import java.util.*;

/** Optional Simple Voice Chat integration. Only loaded when the voicechat plugin is present. */
final class VoiceBridge implements VoicechatPlugin {
    private volatile VoicechatServerApi api;
    private final Map<Object, UUID[]> members = new HashMap<>();

    VoiceBridge(PocketCallPlugin plugin) {
        BukkitVoicechatService service = Bukkit.getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) throw new IllegalStateException("voicechat service not available");
        service.registerPlugin(this);
    }

    @Override public String getPluginId() { return "pocketcall"; }

    @Override public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
    }

    /** Creates a hidden, isolated, password-protected group and moves both players in. Returns a handle or null. */
    Object start(long callId, UUID a, UUID b) {
        VoicechatServerApi api = this.api;
        if (api == null) return null;
        VoicechatConnection ca = api.getConnectionOf(a), cb = api.getConnectionOf(b);
        if (ca == null || cb == null || !ca.isInstalled() || !cb.isInstalled()) return null;
        Group group = api.groupBuilder()
                .setName("Call " + callId)
                .setPassword(UUID.randomUUID().toString())
                .setType(Group.Type.ISOLATED)
                .setHidden(true)
                .setPersistent(false)
                .build();
        ca.setGroup(group);
        cb.setGroup(group);
        members.put(group, new UUID[]{a, b});
        return group;
    }

    void end(Object handle) {
        VoicechatServerApi api = this.api;
        UUID[] who = members.remove(handle);
        if (api == null || who == null) return;
        for (UUID u : who) {
            VoicechatConnection c = api.getConnectionOf(u);
            if (c != null && c.getGroup() != null && c.getGroup().getId().equals(((Group) handle).getId())) c.setGroup(null);
        }
    }
}
