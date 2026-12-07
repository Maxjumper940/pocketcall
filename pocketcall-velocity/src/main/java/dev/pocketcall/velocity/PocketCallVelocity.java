package dev.pocketcall.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import dev.pocketcall.common.*;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.slf4j.Logger;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Plugin(id = "pocketcall", name = "PocketCall", version = "0.3.2+1.21.11",
        description = "Network-wide PocketCall video calls", authors = {"PocketCall"})
public final class PocketCallVelocity {

    private static final MinecraftChannelIdentifier MAIN = MinecraftChannelIdentifier.from(Protocol.CHANNEL);
    private static final MinecraftChannelIdentifier PROXY = MinecraftChannelIdentifier.from(Protocol.PROXY_CHANNEL);

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDir;
    private final Properties cfg = new Properties();
    private CallManager manager;

    @Inject
    public PocketCallVelocity(ProxyServer proxy, Logger logger, @DataDirectory Path dataDir) {
        this.proxy = proxy; this.logger = logger; this.dataDir = dataDir;
    }

    @Subscribe public void onInit(ProxyInitializeEvent e) {
        loadConfig();
        manager = new CallManager(new ProxyPlatform(), settings());
        proxy.getChannelRegistrar().register(MAIN, PROXY);
        for (String c : List.of("call", "accept", "decline", "hangup")) {
            proxy.getCommandManager().register(proxy.getCommandManager().metaBuilder(c).plugin(this).build(), new Cmd(c));
        }
        proxy.getScheduler().buildTask(this, manager::tick).repeat(1, TimeUnit.SECONDS).schedule();
        logger.info("PocketCall proxy add-on enabled. Set proxy-mode: true in each backend's PocketCall config.");
    }

    @Subscribe public void onShutdown(ProxyShutdownEvent e) { if (manager != null) manager.shutdown(); }

    @Subscribe public void onMessage(PluginMessageEvent e) {
        if (e.getIdentifier().equals(PROXY)) {
            // never let anyone (client or backend) inject proxy control messages
            e.setResult(PluginMessageEvent.ForwardResult.handled());
            return;
        }
        if (!e.getIdentifier().equals(MAIN)) return;
        e.setResult(PluginMessageEvent.ForwardResult.handled());
        if (e.getSource() instanceof Player p) manager.handle(p.getUniqueId(), e.getData());
    }

    @Subscribe public void onSwitch(ServerConnectedEvent e) {
        if (e.getPreviousServer().isPresent() && Boolean.parseBoolean(cfg.getProperty("end-call-on-server-switch", "true"))) {
            manager.endFor(e.getPlayer().getUniqueId(), "switched");
        }
        pushContactsSoon(); // joins and server switches show up live in everyone's contacts
    }

    @Subscribe public void onQuit(DisconnectEvent e) { manager.quit(e.getPlayer().getUniqueId()); pushContactsSoon(); }

    private void pushContactsSoon() {
        proxy.getScheduler().buildTask(this, () -> manager.pushContacts()).delay(300, TimeUnit.MILLISECONDS).schedule();
    }

    // ------------------------------------------------------------ config (simple .properties for zero deps)

    private void loadConfig() {
        try {
            Files.createDirectories(dataDir);
            Path f = dataDir.resolve("pocketcall.properties");
            if (!Files.exists(f)) {
                try (InputStream in = getClass().getResourceAsStream("/pocketcall.properties")) { Files.copy(in, f); }
            }
            try (Reader r = Files.newBufferedReader(f)) { cfg.load(r); }
        } catch (IOException ex) { logger.error("Could not load config, using defaults", ex); }
    }

    private int num(String k, int d) { try { return Integer.parseInt(cfg.getProperty(k, "" + d).trim()); } catch (NumberFormatException ex) { return d; } }
    private boolean bool(String k, boolean d) { return Boolean.parseBoolean(cfg.getProperty(k, "" + d).trim()); }

    private Settings settings() {
        int sources = (bool("allow-game-view", true) ? Protocol.bit(Protocol.SOURCE_GAME) : 0)
                | (bool("allow-webcam", true) ? Protocol.bit(Protocol.SOURCE_WEBCAM) : 0);
        return new Settings(bool("enabled", true), num("max-fps", 12), num("quality", 60), num("width", 320), num("height", 240),
                sources, num("ring-timeout-seconds", 30), num("max-frame-bytes", 60000), bool("require-permission", false));
    }

    private void say(Player p, String key, Map<String, String> ph) {
        String t = cfg.getProperty("msg." + key, key);
        if (t.isEmpty()) return;
        t = t.replace("{url}", cfg.getProperty("download-url", "")).trim();
        for (var en : ph.entrySet()) t = t.replace("{" + en.getKey() + "}", en.getValue());
        p.sendMessage(LegacyComponentSerializer.legacyAmpersand().deserialize(cfg.getProperty("msg.prefix", "") + t));
    }

    // ------------------------------------------------------------ commands

    private final class Cmd implements SimpleCommand {
        private final String name;
        Cmd(String name) { this.name = name; }
        @Override public void execute(Invocation inv) {
            if (!(inv.source() instanceof Player p)) return;
            UUID id = p.getUniqueId();
            switch (name) {
                case "call" -> { if (inv.arguments().length < 1) say(p, "usage-call", Map.of()); else manager.call(id, inv.arguments()[0]); }
                case "accept" -> manager.accept(id);
                case "decline" -> manager.decline(id);
                case "hangup" -> manager.hangup(id);
            }
        }
        @Override public List<String> suggest(Invocation inv) {
            if (!name.equals("call") || inv.arguments().length > 1) return List.of();
            String pre = inv.arguments().length == 0 ? "" : inv.arguments()[0].toLowerCase(Locale.ROOT);
            return proxy.getAllPlayers().stream().map(Player::getUsername).filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pre)).toList();
        }
    }

    // ------------------------------------------------------------ platform

    private final class ProxyPlatform implements CallManager.Platform {
        @Override public void send(UUID player, byte[] payload) { proxy.getPlayer(player).ifPresent(p -> p.sendPluginMessage(MAIN, payload)); }
        @Override public void message(UUID player, String key, Map<String, String> ph) { proxy.getPlayer(player).ifPresent(p -> say(p, key, ph)); }
        @Override public UUID findOnline(String name) { return proxy.getPlayer(name).map(Player::getUniqueId).orElse(null); }
        @Override public String name(UUID player) { return proxy.getPlayer(player).map(Player::getUsername).orElse("?"); }
        @Override public boolean hasPermission(UUID player, String perm) { return proxy.getPlayer(player).map(p -> p.hasPermission(perm)).orElse(false); }
        @Override public List<CallManager.Contact> contacts(UUID viewer) {
            List<CallManager.Contact> out = new ArrayList<>();
            for (Player p : proxy.getAllPlayers()) {
                if (p.getUniqueId().equals(viewer)) continue;
                String server = p.getCurrentServer().map(s -> s.getServerInfo().getName()).orElse("");
                out.add(new CallManager.Contact(p.getUniqueId(), p.getUsername(), server, false));
            }
            return out;
        }
        /** Voice only works when both players are on the same backend (Simple Voice Chat is per-server). */
        @Override public boolean startVoice(CallManager.Call call) {
            if (!bool("voice", true)) return false;
            Optional<ServerConnection> a = proxy.getPlayer(call.caller).flatMap(Player::getCurrentServer);
            Optional<ServerConnection> b = proxy.getPlayer(call.callee).flatMap(Player::getCurrentServer);
            if (a.isEmpty() || b.isEmpty() || !a.get().getServerInfo().getName().equals(b.get().getServerInfo().getName())) return false;
            return a.get().sendPluginMessage(PROXY, Msg.write(Protocol.P_VOICE_START).l(call.id).uuid(call.caller).uuid(call.callee).done());
        }
        @Override public void endVoice(CallManager.Call call) {
            byte[] msg = Msg.write(Protocol.P_VOICE_END).l(call.id).done();
            for (UUID u : List.of(call.caller, call.callee)) {
                proxy.getPlayer(u).flatMap(Player::getCurrentServer).ifPresent(s -> s.sendPluginMessage(PROXY, msg));
            }
        }
    }
}
