package dev.pocketcall.paper;

import dev.pocketcall.common.*;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.IOException;
import java.util.*;

public final class PocketCallPlugin extends JavaPlugin implements Listener, PluginMessageListener {

    private CallManager manager;
    private VoiceBridge voice; // null when Simple Voice Chat is absent or disabled
    private boolean proxyMode;
    private final Map<Long, Object> proxyVoiceGroups = new HashMap<>();

    @Override public void onEnable() {
        saveDefaultConfig();
        manager = new CallManager(new BukkitPlatform(), readSettings());
        proxyMode = getConfig().getBoolean("proxy-mode");
        if (getConfig().getBoolean("voice.enabled", true) && Bukkit.getPluginManager().getPlugin("voicechat") != null) {
            try {
                voice = new VoiceBridge(this, id -> manager != null && manager.isMuted(id));
                getLogger().info("Simple Voice Chat found: calls get private voice groups.");
            } catch (Throwable t) {
                getLogger().warning("Simple Voice Chat integration failed, video-only calls: " + t);
            }
        }
        Bukkit.getMessenger().registerOutgoingPluginChannel(this, Protocol.CHANNEL);
        Bukkit.getMessenger().registerIncomingPluginChannel(this, Protocol.CHANNEL, this);
        Bukkit.getMessenger().registerIncomingPluginChannel(this, Protocol.PROXY_CHANNEL, this);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, manager::tick, 20L, 20L);
        getLogger().info("PocketCall enabled" + (proxyMode ? " in proxy mode." : "."));
    }

    @Override public void onDisable() {
        if (manager != null) manager.shutdown();
    }

    Settings readSettings() {
        var c = getConfig();
        int sources = 0;
        if (c.getBoolean("video.allow-game-view", true)) sources |= Protocol.bit(Protocol.SOURCE_GAME);
        if (c.getBoolean("video.allow-webcam", true)) sources |= Protocol.bit(Protocol.SOURCE_WEBCAM);
        return new Settings(c.getBoolean("enabled", true), c.getInt("video.max-fps", 12), c.getInt("video.quality", 60),
                c.getInt("video.width", 320), c.getInt("video.height", 240), sources,
                c.getInt("ring-timeout-seconds", 30), c.getInt("video.max-frame-bytes", 60000),
                c.getBoolean("require-permission", false));
    }

    // ------------------------------------------------------------ messaging

    @Override public void onPluginMessageReceived(String channel, Player player, byte[] data) {
        if (Protocol.CHANNEL.equals(channel)) {
            if (!proxyMode) manager.handle(player.getUniqueId(), data);
        } else if (Protocol.PROXY_CHANNEL.equals(channel) && proxyMode) {
            handleProxy(data);
        }
    }

    private void handleProxy(byte[] data) {
        if (voice == null || data.length == 0) return;
        try {
            Msg.Reader r = Msg.read(data);
            if (r.type == Protocol.P_VOICE_START) {
                long id = r.l(); UUID a = r.uuid(), b = r.uuid();
                Object g = voice.start(id, a, b);
                if (g != null) proxyVoiceGroups.put(id, g);
            } else if (r.type == Protocol.P_VOICE_END) {
                long id = r.l();
                Object g = proxyVoiceGroups.remove(id);
                if (g != null) voice.end(g);
            }
        } catch (IOException ignored) {}
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) {
        if (proxyMode) return;
        manager.quit(e.getPlayer().getUniqueId());
        Bukkit.getScheduler().runTaskLater(this, () -> manager.pushContacts(), 2L); // after the player is really gone
    }

    // Death and respawn never end a call; just make sure the voice group membership survives.
    @EventHandler public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent e) { rejoinVoiceSoon(e.getPlayer().getUniqueId()); }
    @EventHandler public void onWorldChange(org.bukkit.event.player.PlayerChangedWorldEvent e) { rejoinVoiceSoon(e.getPlayer().getUniqueId()); }
    private void rejoinVoiceSoon(UUID id) {
        if (voice != null) Bukkit.getScheduler().runTaskLater(this, () -> voice.rejoin(id), 5L);
    }

    @EventHandler public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        if (!proxyMode) Bukkit.getScheduler().runTaskLater(this, () -> manager.pushContacts(), 10L);
    }

    // ------------------------------------------------------------ commands

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (name.equals("pocketcall")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                proxyMode = getConfig().getBoolean("proxy-mode");
                manager.settings(readSettings());
                send(sender, "reloaded", Map.of());
            } else {
                sender.sendMessage("PocketCall " + getPluginMeta().getVersion() + " - active calls: " + manager.activeCalls() + " - /pocketcall reload");
            }
            return true;
        }
        if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        if (proxyMode) { send(p, "proxy-handled", Map.of()); return true; }
        UUID id = p.getUniqueId();
        switch (name) {
            case "call" -> { if (args.length < 1) send(p, "usage-call", Map.of()); else manager.call(id, args[0]); }
            case "accept" -> manager.accept(id);
            case "decline" -> manager.decline(id);
            case "hangup" -> manager.hangup(id);
            default -> { return false; }
        }
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (cmd.getName().equalsIgnoreCase("call") && args.length == 1) {
            String pre = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) if (p != sender && p.getName().toLowerCase(Locale.ROOT).startsWith(pre)) out.add(p.getName());
            return out;
        }
        return List.of();
    }

    void send(CommandSender to, String key, Map<String, String> ph) {
        String text = getConfig().getString("messages." + key, key);
        if (text.isEmpty()) return;
        String url = getConfig().getString("download-url", "");
        text = text.replace("{url}", url == null ? "" : url).trim();
        for (var e : ph.entrySet()) text = text.replace("{" + e.getKey() + "}", e.getValue());
        String prefix = getConfig().getString("messages.prefix", "");
        to.sendMessage(LegacyComponentSerializer.legacyAmpersand().deserialize(prefix + text));
    }

    // ------------------------------------------------------------ platform

    private final class BukkitPlatform implements CallManager.Platform {
        @Override public void send(UUID player, byte[] payload) {
            Player p = Bukkit.getPlayer(player);
            if (p != null) p.sendPluginMessage(PocketCallPlugin.this, Protocol.CHANNEL, payload);
        }
        @Override public void message(UUID player, String key, Map<String, String> ph) {
            Player p = Bukkit.getPlayer(player);
            if (p != null) PocketCallPlugin.this.send(p, key, ph);
        }
        @Override public UUID findOnline(String name) {
            Player p = Bukkit.getPlayerExact(name);
            return p == null ? null : p.getUniqueId();
        }
        @Override public String name(UUID player) {
            Player p = Bukkit.getPlayer(player);
            return p != null ? p.getName() : Optional.ofNullable(Bukkit.getOfflinePlayer(player).getName()).orElse("?");
        }
        @Override public boolean hasPermission(UUID player, String perm) {
            Player p = Bukkit.getPlayer(player);
            return p != null && p.hasPermission(perm);
        }
        @Override public List<CallManager.Contact> contacts(UUID viewer) {
            Player v = Bukkit.getPlayer(viewer);
            List<CallManager.Contact> out = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getUniqueId().equals(viewer) || (v != null && !v.canSee(p))) continue;
                out.add(new CallManager.Contact(p.getUniqueId(), p.getName(), "", false));
            }
            return out;
        }
        private final Map<Long, Object> groups = new HashMap<>();
        @Override public boolean startVoice(CallManager.Call call) {
            if (voice == null) return false;
            Object g = voice.start(call.id, call.caller, call.callee);
            if (g == null) return false;
            groups.put(call.id, g);
            return voice.bothJoined(g);
        }
        @Override public void endVoice(CallManager.Call call) {
            Object g = groups.remove(call.id);
            if (g != null && voice != null) voice.end(g);
        }
    }
}
