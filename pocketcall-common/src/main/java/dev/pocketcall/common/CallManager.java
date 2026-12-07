package dev.pocketcall.common;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Platform-neutral call state machine and frame relay. All public methods are synchronized,
 * so it is safe to call from Paper's main thread or Velocity's async event threads.
 * Video frames are relayed only to the other participant of an active call and are never stored.
 */
public final class CallManager {

    public record Contact(UUID id, String name, String server, boolean hasMod) {}

    public interface Platform {
        /** Send a raw payload on {@link Protocol#CHANNEL} to a player. */
        void send(UUID player, byte[] payload);
        /** Send a translated chat message (key from the messages section, {placeholders} replaced). */
        void message(UUID player, String key, Map<String, String> placeholders);
        UUID findOnline(String name);
        String name(UUID player);
        boolean hasPermission(UUID player, String permission);
        List<Contact> contacts(UUID viewer);
        /** Return true if a voice channel was set up for this call. */
        boolean startVoice(Call call);
        void endVoice(Call call);
        default long now() { return System.currentTimeMillis(); }
    }

    public enum State { RINGING, ACTIVE }

    public static final class Call {
        private static final AtomicLong IDS = new AtomicLong(1);
        public final long id = IDS.getAndIncrement();
        public final UUID caller, callee;
        public final long createdAt;
        State state = State.RINGING;
        boolean voice;
        Call(UUID caller, UUID callee, long now) { this.caller = caller; this.callee = callee; this.createdAt = now; }
        public UUID other(UUID p) { return p.equals(caller) ? callee : caller; }
        public State state() { return state; }
    }

    public static final String PERMISSION = "pocketcall.call";

    private final Platform platform;
    private volatile Settings settings;
    private final Map<UUID, Call> calls = new HashMap<>();
    private final Set<UUID> modded = new HashSet<>();
    private final Map<UUID, int[]> rate = new HashMap<>(); // [chunks, bytes] this second
    private final Map<UUID, Long> lastText = new HashMap<>();
    private final Map<UUID, Long> lastPose = new HashMap<>();
    private long rateWindowStart;

    public CallManager(Platform platform, Settings settings) {
        this.platform = platform;
        this.settings = settings.sanitized();
    }

    public void settings(Settings s) { this.settings = s.sanitized(); }
    public Settings settings() { return settings; }
    public synchronized boolean hasMod(UUID p) { return modded.contains(p); }
    public synchronized Call callOf(UUID p) { return calls.get(p); }
    public synchronized int activeCalls() { return (int) calls.values().stream().distinct().count(); }

    // ---------------------------------------------------------------- incoming payloads

    /** Handle a raw payload received from a player's client on {@link Protocol#CHANNEL}. */
    public synchronized void handle(UUID player, byte[] data) {
        if (data == null || data.length == 0) return;
        try {
            Msg.Reader r = Msg.read(data);
            switch (r.type) {
                case Protocol.C_HELLO -> hello(player, r.i());
                case Protocol.C_CALL -> call(player, r.str());
                case Protocol.C_ACCEPT -> accept(player);
                case Protocol.C_DECLINE -> decline(player);
                case Protocol.C_HANGUP -> hangup(player);
                case Protocol.C_FRAME -> frame(player, data);
                case Protocol.C_CONTACTS -> sendContacts(player);
                case Protocol.C_MEDIA -> media(player, data);
                case Protocol.C_MSG -> text(player, r.str(), r.str());
                case Protocol.C_POSE -> pose(player, data);
                default -> { /* ignore unknown */ }
            }
        } catch (IOException | RuntimeException ignored) {
            // malformed payloads are dropped silently
        }
    }

    public synchronized void hello(UUID player, int clientVersion) {
        modded.add(player);
        Settings s = settings;
        platform.send(player, Msg.write(Protocol.S_WELCOME).i(Protocol.VERSION).i(s.maxFps()).i(s.quality())
                .i(s.width()).i(s.height()).i(s.allowedSources()).z(s.enabled()).i(s.maxFrameBytes()).done());
        Call c = calls.get(player);
        if (c != null) end(c, "reconnected"); // stale state after a reconnect
        pushContacts();
    }

    /** Sends a fresh contact list to every modded player (call on join/quit so lists update live). */
    public synchronized void pushContacts() {
        for (UUID p : new ArrayList<>(modded)) sendContacts(p);
    }

    public synchronized void sendContacts(UUID player) {
        List<Contact> list = platform.contacts(player);
        Msg.Writer w = Msg.write(Protocol.S_CONTACTS).i(list.size());
        for (Contact c : list) w.uuid(c.id()).str(c.name()).str(c.server() == null ? "" : c.server()).z(c.hasMod() || modded.contains(c.id()));
        platform.send(player, w.done());
    }

    // ---------------------------------------------------------------- commands

    public synchronized void call(UUID caller, String targetName) {
        Settings s = settings;
        if (!s.enabled()) { msg(caller, "disabled", null); return; }
        if (s.requirePermission() && !platform.hasPermission(caller, PERMISSION)) { msg(caller, "no-permission", null); return; }
        if (!modded.contains(caller)) { msg(caller, "no-mod-self", null); return; }
        UUID target = platform.findOnline(targetName);
        if (target == null) { msg(caller, "not-found", targetName); return; }
        String tName = platform.name(target);
        if (target.equals(caller)) { msg(caller, "self", null); return; }
        if (calls.containsKey(caller)) { msg(caller, "you-busy", null); return; }
        if (!modded.contains(target)) {
            msg(caller, "no-mod-target", tName);
            msg(target, "hint-install", platform.name(caller));
            return;
        }
        if (calls.containsKey(target)) { msg(caller, "busy", tName); return; }
        Call c = new Call(caller, target, platform.now());
        calls.put(caller, c);
        calls.put(target, c);
        platform.send(caller, Msg.write(Protocol.S_RINGING).uuid(target).str(tName).done());
        platform.send(target, Msg.write(Protocol.S_INCOMING).uuid(caller).str(platform.name(caller)).done());
        msg(caller, "calling", tName);
        msg(target, "incoming", platform.name(caller));
    }

    public synchronized void accept(UUID player) {
        Call c = calls.get(player);
        if (c == null || c.state != State.RINGING || !c.callee.equals(player)) { msg(player, "no-incoming", null); return; }
        c.state = State.ACTIVE;
        c.voice = platform.startVoice(c);
        String a = platform.name(c.caller), b = platform.name(c.callee);
        platform.send(c.caller, Msg.write(Protocol.S_STARTED).uuid(c.callee).str(b).z(c.voice).done());
        platform.send(c.callee, Msg.write(Protocol.S_STARTED).uuid(c.caller).str(a).z(c.voice).done());
        msg(c.caller, "started", b);
        msg(c.callee, "started", a);
    }

    public synchronized void decline(UUID player) {
        Call c = calls.get(player);
        if (c == null || c.state != State.RINGING) { msg(player, "no-incoming", null); return; }
        if (c.callee.equals(player)) {
            msg(c.caller, "declined", platform.name(c.callee));
            end(c, "declined");
        } else {
            end(c, "cancelled");
        }
    }

    public synchronized void hangup(UUID player) {
        Call c = calls.get(player);
        if (c == null) { msg(player, "no-call", null); return; }
        if (c.state == State.RINGING) { decline(player); return; }
        end(c, "hangup");
    }

    /** Relays a short text message to one player. Nothing is stored server-side. */
    public synchronized void text(UUID sender, String targetName, String text) {
        if (!settings.enabled() || !modded.contains(sender)) return;
        UUID target = platform.findOnline(targetName);
        String clean = text == null ? "" : text.replaceAll("[\\p{Cntrl}\u00A7]", "").strip();
        if (clean.isEmpty()) return;
        if (clean.length() > Protocol.MAX_MESSAGE_CHARS) clean = clean.substring(0, Protocol.MAX_MESSAGE_CHARS);
        if (target == null || target.equals(sender)) { platform.send(sender, Msg.write(Protocol.S_MSG_FAIL).str(targetName).str("offline").done()); return; }
        if (!modded.contains(target)) { platform.send(sender, Msg.write(Protocol.S_MSG_FAIL).str(platform.name(target)).str("no-mod").done()); return; }
        long now = platform.now();
        Long last = lastText.get(sender);
        if (last != null && now - last < 400) { platform.send(sender, Msg.write(Protocol.S_MSG_FAIL).str(platform.name(target)).str("slow-down").done()); return; }
        lastText.put(sender, now);
        platform.send(target, Msg.write(Protocol.S_MSG).uuid(sender).str(platform.name(sender)).str(clean).done());
    }

    /** Player left the server/network. */
    public synchronized void quit(UUID player) {
        modded.remove(player);
        rate.remove(player);
        lastText.remove(player);
        lastPose.remove(player);
        Call c = calls.get(player);
        if (c != null) {
            msg(c.other(player), "left", platform.name(player));
            end(c, "left");
        }
        pushContacts();
    }

    /** Ends a player's call with a reason (e.g. "switched" on a network server switch). */
    public synchronized void endFor(UUID player, String reason) {
        Call c = calls.get(player);
        if (c != null) end(c, reason);
    }

    /** Call once per second: ring timeouts. */
    public synchronized void tick() {
        long now = platform.now();
        long timeout = settings.ringTimeoutSeconds() * 1000L;
        for (Call c : new HashSet<>(calls.values())) {
            if (c.state == State.RINGING && now - c.createdAt >= timeout) {
                msg(c.callee, "missed", platform.name(c.caller));
                msg(c.caller, "no-answer", platform.name(c.callee));
                end(c, "missed");
            }
        }
    }

    public synchronized void shutdown() {
        for (Call c : new HashSet<>(calls.values())) end(c, "shutdown");
    }

    // ---------------------------------------------------------------- media relay

    private void frame(UUID player, byte[] data) {
        Call c = calls.get(player);
        if (c == null || c.state != State.ACTIVE) return;
        if (data.length < Msg.FRAME_HEADER || data.length > Msg.FRAME_HEADER + Protocol.MAX_CHUNK_BYTES) return;
        Settings s = settings;
        long now = platform.now();
        if (now - rateWindowStart >= 1000) { rate.clear(); rateWindowStart = now; }
        int[] r = rate.computeIfAbsent(player, k -> new int[2]);
        int maxChunks = s.maxFps() * Protocol.MAX_CHUNKS_PER_FRAME;
        long maxBytes = (long) s.maxFps() * s.maxFrameBytes();
        if (r[0] + 1 > maxChunks || r[1] + data.length > maxBytes) return; // drop: over budget
        r[0]++;
        r[1] += data.length;
        byte[] out = data.clone();
        out[0] = Protocol.S_FRAME;
        platform.send(c.other(player), out);
    }

    /** Selfie aim (two floats), relayed to the peer of an active call, at most 20 per second. */
    private void pose(UUID player, byte[] data) {
        Call c = calls.get(player);
        if (c == null || c.state != State.ACTIVE || data.length != 9) return;
        long now = platform.now();
        Long last = lastPose.get(player);
        if (last != null && now - last < 50) return;
        lastPose.put(player, now);
        byte[] out = data.clone();
        out[0] = Protocol.S_POSE;
        platform.send(c.other(player), out);
    }

    /** Players who muted their mic in an active call (voice integrations drop their audio). Thread-safe. */
    private final Set<UUID> muted = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public boolean isMuted(UUID player) { return muted.contains(player); }

    /** The call partner of a player, or null. */
    public UUID partnerOf(UUID player) { Call c = calls.get(player); return c == null ? null : c.other(player); }

    private void media(UUID player, byte[] data) {
        Call c = calls.get(player);
        if (c == null || data.length != 4) return;
        if (data[2] != 0) muted.add(player); else muted.remove(player);
        byte[] out = data.clone();
        out[0] = Protocol.S_PEER_MEDIA;
        platform.send(c.other(player), out);
    }

    // ---------------------------------------------------------------- helpers

    private void end(Call c, String reason) {
        muted.remove(c.caller); muted.remove(c.callee);
        calls.remove(c.caller, c);
        calls.remove(c.callee, c);
        if (c.voice) { try { platform.endVoice(c); } catch (RuntimeException ignored) {} }
        byte[] ended = Msg.write(Protocol.S_ENDED).str(reason).done();
        platform.send(c.caller, ended);
        platform.send(c.callee, ended);
        if (c.state == State.ACTIVE && (reason.equals("hangup"))) {
            msg(c.caller, "ended", platform.name(c.callee));
            msg(c.callee, "ended", platform.name(c.caller));
        }
    }

    /**
     * Players with the mod never get chat lines: the phone shows everything itself. Call-flow events are already
     * visible on the phone; anything else (errors like "not online") goes to the phone as an S_NOTICE.
     */
    private static final Set<String> CALL_FLOW = Set.of("calling", "incoming", "started", "declined", "missed", "no-answer", "ended", "left");

    private void msg(UUID p, String key, String player) {
        if (modded.contains(p)) {
            if (!CALL_FLOW.contains(key)) platform.send(p, Msg.write(Protocol.S_NOTICE).str(key).str(player == null ? "" : player).done());
            return;
        }
        platform.message(p, key, player == null ? Map.of() : Map.of("player", player));
    }
}
