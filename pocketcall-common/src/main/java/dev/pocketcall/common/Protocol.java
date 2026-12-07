package dev.pocketcall.common;

/**
 * Wire protocol shared by the client mod, the Paper plugin and the Velocity add-on.
 * Every message is a raw plugin-message payload: first byte = message type, then fields
 * written with {@link java.io.DataOutputStream} semantics.
 */
public final class Protocol {
    private Protocol() {}

    public static final String CHANNEL = "pocketcall:main";
    /** Proxy -> backend control channel (only honoured when the backend runs in proxy mode). */
    public static final String PROXY_CHANNEL = "pocketcall:proxy";
    public static final int VERSION = 1;

    /** Vanilla limits serverbound custom payloads to 32767 bytes; keep chunks well below that. */
    public static final int MAX_CHUNK_BYTES = 30000;
    public static final int MAX_CHUNKS_PER_FRAME = 8;

    // client -> server
    public static final byte C_HELLO = 1;     // int protocolVersion, utf modVersion
    public static final byte C_CALL = 2;      // utf targetName
    public static final byte C_ACCEPT = 3;
    public static final byte C_DECLINE = 4;
    public static final byte C_HANGUP = 5;
    public static final byte C_FRAME = 6;     // int frameId, short index, short count, int len, bytes
    public static final byte C_CONTACTS = 7;
    public static final byte C_MEDIA = 8;     // bool cameraOn, bool muted, byte source
    public static final byte C_MSG = 9;       // utf targetName, utf text
    public static final byte C_POSE = 10;     // float headYaw, float pitch (selfie camera aim, relayed to the peer)

    // server -> client
    public static final byte S_WELCOME = 1;   // int protocolVersion, int maxFps, int quality, int width, int height, int allowedSources, bool enabled, int maxFrameBytes
    public static final byte S_CONTACTS = 2;  // int n, n * (long msb, long lsb, utf name, utf server, bool hasMod)
    public static final byte S_INCOMING = 3;  // long msb, long lsb, utf name
    public static final byte S_RINGING = 4;   // long msb, long lsb, utf name
    public static final byte S_STARTED = 5;   // long msb, long lsb, utf name, bool voice
    public static final byte S_ENDED = 6;     // utf reason
    public static final byte S_FRAME = 7;     // same layout as C_FRAME
    public static final byte S_PEER_MEDIA = 8;// bool cameraOn, bool muted, byte source
    public static final byte S_MSG = 9;       // uuid from, utf fromName, utf text  (relayed, never stored)
    public static final byte S_MSG_FAIL = 10; // utf targetName, utf reason
    public static final byte S_POSE = 11;     // float headYaw, float pitch (peer's selfie aim)
    public static final byte S_NOTICE = 12;   // utf key, utf player  (shown on the phone instead of chat)

    public static final int MAX_MESSAGE_CHARS = 256;

    // proxy -> backend (PROXY_CHANNEL)
    public static final byte P_VOICE_START = 1; // long callId, uuid a, uuid b
    public static final byte P_VOICE_END = 2;   // long callId

    public static final int SOURCE_NONE = 0;
    public static final int SOURCE_GAME = 1;
    public static final int SOURCE_WEBCAM = 2;
    /** Selfie: no pixels are sent; the peer renders your player model facing them, aimed by C_POSE. */
    public static final int SOURCE_SELFIE = 3;
    /** Bitmask helpers for allowedSources. */
    public static int bit(int source) { return 1 << source; }
}
