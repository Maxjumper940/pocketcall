package dev.pocketcall.client;

import dev.pocketcall.common.Msg;
import dev.pocketcall.common.Protocol;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

import java.util.*;

/** Client-side view of the call, driven by server messages. Accessed on the client thread only. */
public final class CallState {
    public enum Phase { IDLE, OUTGOING, INCOMING, ACTIVE }
    public record Contact(UUID id, String name, String server, boolean hasMod) {}

    // server capabilities (null until WELCOME)
    public static boolean serverSupported;
    public static boolean serverEnabled;
    public static int maxFps = 12, quality = 60, width = 320, height = 240, allowedSources, maxFrameBytes = 60000;

    public static Phase phase = Phase.IDLE;
    public static UUID peer;
    public static String peerName = "";
    public static boolean voice;
    public static long phaseSince;
    public static boolean peerCamera, peerMuted;
    public static int peerSource;
    public static String lastEnd; public static long lastEndAt;
    public static List<Contact> contacts = List.of();

    private CallState() {}

    public static void reset() {
        serverSupported = false;
        phase = Phase.IDLE; peer = null; peerName = ""; contacts = List.of();
        VideoReceiver.clear();
    }

    public static void send(byte[] data) {
        try { ClientPlayNetworking.send(new PocketPayload(data)); } catch (Exception ignored) {}
    }

    public static void hello() { send(Msg.write(Protocol.C_HELLO).i(Protocol.VERSION).str("0.3.3").done()); }
    public static void call(String name) { send(Msg.write(Protocol.C_CALL).str(name).done()); }
    public static void accept() { send(Msg.write(Protocol.C_ACCEPT).done()); }
    public static void decline() { send(Msg.write(Protocol.C_DECLINE).done()); }
    public static void hangup() { send(Msg.write(Protocol.C_HANGUP).done()); }
    public static void requestContacts() { send(Msg.write(Protocol.C_CONTACTS).done()); }
    public static void sendText(String to, String text) { send(Msg.write(Protocol.C_MSG).str(to).str(text).done()); }
    public static void sendMediaState() {
        int src = VideoSender.activeSource();
        send(Msg.write(Protocol.C_MEDIA).z(src != Protocol.SOURCE_NONE).z(muted).b(src).done());
    }

    /** Own microphone muted for the call (the server drops our voice packets while set). */
    public static boolean muted;
    public static void toggleMute() { muted = !muted; sendMediaState(); }

    public static boolean sourceAllowed(int source) { return source == Protocol.SOURCE_NONE || source == Protocol.SOURCE_SELFIE || (allowedSources & Protocol.bit(source)) != 0; }
    public static float peerYaw, peerPitch; // peer's selfie aim (S_POSE)
    public static void sendPose(float yaw, float pitch) { send(Msg.write(Protocol.C_POSE).i(Float.floatToIntBits(yaw)).i(Float.floatToIntBits(pitch)).done()); }

    static boolean outgoingCall; static Phase endedFrom = Phase.IDLE;

    private static void setPhase(Phase p) { phase = p; phaseSince = System.currentTimeMillis(); }

    public static void handle(byte[] data) {
        try {
            Msg.Reader r = Msg.read(data);
            switch (r.type) {
                case Protocol.S_WELCOME -> {
                    r.i(); // protocol version
                    maxFps = r.i(); quality = r.i(); width = r.i(); height = r.i(); allowedSources = r.i();
                    serverEnabled = r.z(); maxFrameBytes = r.i();
                    serverSupported = true;
                }
                case Protocol.S_CONTACTS -> {
                    int n = r.i();
                    List<Contact> list = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) list.add(new Contact(r.uuid(), r.str(), r.str(), r.z()));
                    list.sort(Comparator.comparing((Contact c) -> !c.hasMod()).thenComparing(c -> c.name().toLowerCase(Locale.ROOT)));
                    contacts = list;
                }
                case Protocol.S_INCOMING -> { peer = r.uuid(); peerName = r.str(); setPhase(Phase.INCOMING); outgoingCall = false; } // rings + vibrates; the player opens the phone with P
                case Protocol.S_RINGING -> { peer = r.uuid(); peerName = r.str(); setPhase(Phase.OUTGOING); outgoingCall = true; }
                case Protocol.S_STARTED -> {
                    peer = r.uuid(); peerName = r.str(); voice = r.z();
                    peerCamera = false; peerSource = 0; peerYaw = 0; peerPitch = 0; muted = false;
                    setPhase(Phase.ACTIVE);
                    PhoneRenderer.inCallView = true;
                    PhoneState.open(PhoneState.App.HOME);
                    VideoReceiver.clear();
                    sendMediaState();
                }
                case Protocol.S_ENDED -> {
                    lastEnd = r.str(); lastEndAt = System.currentTimeMillis();
                    endedFrom = phase;
                    PhoneState.addRecent(peer, peerName, phase == Phase.OUTGOING || (phase == Phase.ACTIVE && outgoingCall), phase == Phase.INCOMING);
                    setPhase(Phase.IDLE); muted = false;
                    VideoReceiver.clear();
                    PhoneState.banner = endText(lastEnd); PhoneState.bannerAt = System.currentTimeMillis();
                    PhoneState.putAwayAt = System.currentTimeMillis() + 1200; // hang up puts the phone away
                }
                case Protocol.S_FRAME -> VideoReceiver.onChunk(r);
                case Protocol.S_POSE -> { peerYaw = Float.intBitsToFloat(r.i()); peerPitch = Float.intBitsToFloat(r.i()); }
                case Protocol.S_PEER_MEDIA -> { peerCamera = r.z(); peerMuted = r.z(); peerSource = r.b(); if (!peerCamera) VideoReceiver.clear(); }
                case Protocol.S_MSG -> {
                    java.util.UUID from = r.uuid(); String name = r.str(); String text = r.str();
                    PhoneState.addText(from, name, false, text);
                    PhoneState.banner = "\u2709 " + name + ": " + text; PhoneState.bannerAt = System.currentTimeMillis();
                    if (!(PhoneState.wantsOut() && PhoneState.app == PhoneState.App.THREAD && from.equals(PhoneState.threadWith)))
                        Notifications.message(from, name, text);
                    mc().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.6f));
                }
                case Protocol.S_MSG_FAIL -> {
                    String who = r.str(), why = r.str();
                    PhoneState.notice("Not delivered to " + who + (why.equals("no-mod") ? " (can't receive)" : why.equals("slow-down") ? " (slow down)" : " (offline)"));
                }
                case Protocol.S_NOTICE -> { String key = r.str(), who = r.str(); String t = noticeText(key, who); if (t != null) PhoneState.notice(t); }
                default -> {}
            }
        } catch (Exception ignored) {}
    }

    /** Phone wording for server notices (the server sends keys, never chat, to players with the mod). */
    static String noticeText(String key, String who) {
        return switch (key) {
            case "disabled" -> "Calls are off on this server";
            case "no-permission" -> "You can't make calls here";
            case "not-found" -> who + " isn't online";
            case "self" -> "You can't call yourself";
            case "busy" -> who + " is on another call";
            case "you-busy" -> "You're already on a call";
            case "no-mod-target" -> who + " can't take calls";
            case "no-call" -> "No active call";
            case "no-incoming" -> "No incoming call";
            case "proxy-handled" -> "Calls are handled by the network";
            default -> null;
        };
    }

    public static String endText(String reason) {
        return switch (reason == null ? "" : reason) {
            case "declined" -> "Call declined";
            case "missed" -> "No answer";
            case "left" -> "Disconnected";
            case "switched" -> "Changed server";
            case "cancelled" -> "Cancelled";
            default -> "Call ended";
        };
    }

    public static Minecraft mc() { return Minecraft.getInstance(); }
}
