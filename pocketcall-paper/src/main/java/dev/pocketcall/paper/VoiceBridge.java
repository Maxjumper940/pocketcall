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
    private final java.util.logging.Logger log;

    VoiceBridge(PocketCallPlugin plugin) {
        this.log = plugin.getLogger();
        BukkitVoicechatService service = Bukkit.getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) throw new IllegalStateException("voicechat service not available");
        service.registerPlugin(this);
    }

    @Override public String getPluginId() { return "pocketcall"; }

    @Override public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
        // Someone in a call (re)connects their voice chat later: put them into their call's group.
        registration.registerEvent(de.maxhenkel.voicechat.api.events.PlayerConnectedEvent.class, e -> {
            VoicechatConnection c = e.getConnection();
            if (c == null || c.getPlayer() == null) return;
            UUID id = c.getPlayer().getUuid();
            synchronized (members) {
                for (var m : members.entrySet()) {
                    if (m.getValue()[0].equals(id) || m.getValue()[1].equals(id)) {
                        c.setGroup((Group) m.getKey());
                        log.info("Voice: " + id + " connected late and joined call group " + ((Group) m.getKey()).getName());
                    }
                }
            }
        });
    }

    /** True when both call members are currently in the call's voice group. */
    boolean bothJoined(Object handle) {
        VoicechatServerApi api = this.api;
        UUID[] who;
        synchronized (members) { who = members.get(handle); }
        if (api == null || who == null) return false;
        for (UUID u : who) {
            VoicechatConnection c = api.getConnectionOf(u);
            if (c == null || c.getGroup() == null || !c.getGroup().getId().equals(((Group) handle).getId())) return false;
        }
        return true;
    }

    /** Creates a hidden, isolated, password-protected group and moves both players in. Returns a handle or null. */
    Object start(long callId, UUID a, UUID b) {
        VoicechatServerApi api = this.api;
        if (api == null) return null;
        VoicechatConnection ca = api.getConnectionOf(a), cb = api.getConnectionOf(b);
        Group group = api.groupBuilder()
                .setName("Call " + callId)
                .setPassword(UUID.randomUUID().toString())
                .setType(Group.Type.ISOLATED)
                .setHidden(true)
                .setPersistent(false)
                .build();
        boolean ja = join(ca, group), jb = join(cb, group);
        synchronized (members) { members.put(group, new UUID[]{a, b}); }
        log.info("Voice: call " + callId + " group created; caller " + (ja ? "joined" : "has no voice chat mod connected yet")
                + ", callee " + (jb ? "joined" : "has no voice chat mod connected yet") + ".");
        return group;
    }

    private static boolean join(VoicechatConnection c, Group group) {
        if (c == null || !c.isInstalled()) return false; // no Simple Voice Chat mod (yet); PlayerConnectedEvent joins them later
        c.setGroup(group);
        return true;
    }

    void end(Object handle) {
        VoicechatServerApi api = this.api;
        UUID[] who;
        synchronized (members) { who = members.remove(handle); }
        if (api == null || who == null) return;
        for (UUID u : who) {
            VoicechatConnection c = api.getConnectionOf(u);
            if (c != null && c.getGroup() != null && c.getGroup().getId().equals(((Group) handle).getId())) c.setGroup(null);
        }
    }
}
