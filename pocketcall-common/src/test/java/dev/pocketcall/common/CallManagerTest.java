package dev.pocketcall.common;

import org.junit.jupiter.api.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CallManagerTest {
    final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID(), D = UUID.randomUUID();
    final Map<UUID, String> names = Map.of(A, "Alice", B, "Bob", C, "Carol", D, "Dave");
    final Map<UUID, List<byte[]>> sent = new HashMap<>();
    final Map<UUID, List<String>> chat = new HashMap<>();
    long now = 0; int voiceStarts, voiceEnds;
    CallManager m;

    @BeforeEach void setup() {
        m = new CallManager(new CallManager.Platform() {
            public void send(UUID p, byte[] d) { sent.computeIfAbsent(p, k -> new ArrayList<>()).add(d); }
            public void message(UUID p, String key, Map<String, String> ph) { chat.computeIfAbsent(p, k -> new ArrayList<>()).add(key); }
            public UUID findOnline(String n) { return names.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(n)).map(Map.Entry::getKey).findFirst().orElse(null); }
            public String name(UUID p) { return names.get(p); }
            public boolean hasPermission(UUID p, String perm) { return true; }
            public List<CallManager.Contact> contacts(UUID v) { return names.keySet().stream().filter(u -> !u.equals(v)).map(u -> new CallManager.Contact(u, names.get(u), "", false)).toList(); }
            public boolean startVoice(CallManager.Call c) { voiceStarts++; return true; }
            public void endVoice(CallManager.Call c) { voiceEnds++; }
            public long now() { return now; }
        }, Settings.defaults());
        for (UUID u : List.of(A, B, C)) m.handle(u, Msg.write(Protocol.C_HELLO).i(Protocol.VERSION).str("test").done());
    }

    byte last(UUID p) { List<byte[]> l = sent.get(p); return l.get(l.size() - 1)[0]; }
    /** Key of the last S_NOTICE sent to a modded player (they get notices on the phone instead of chat). */
    String lastNotice(UUID p) {
        List<byte[]> l = sent.get(p);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i)[0] == Protocol.S_NOTICE) try { return Msg.read(l.get(i)).str(); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        return null;
    }
    String lastChat(UUID p) { List<String> l = chat.get(p); return l.get(l.size() - 1); }

    @Test void welcomeOnHello() { assertEquals(Protocol.S_WELCOME, sent.get(A).get(0)[0]); }

    @Test void fullCallFlowAndRelay() throws Exception {
        m.handle(A, Msg.write(Protocol.C_CALL).str("bob").done());
        assertEquals(Protocol.S_RINGING, last(A));
        assertEquals(Protocol.S_INCOMING, last(B));
        // frames are NOT relayed while ringing
        byte[] jpeg = new byte[20000]; new Random(1).nextBytes(jpeg);
        int before = sent.get(B).size();
        m.handle(A, Msg.frameChunk(true, 1, 0, 1, jpeg, 0, jpeg.length));
        assertEquals(before, sent.get(B).size());
        m.handle(B, Msg.write(Protocol.C_ACCEPT).done());
        assertEquals(Protocol.S_STARTED, last(A));
        assertEquals(Protocol.S_STARTED, last(B));
        assertEquals(1, voiceStarts);
        // relay to peer only, byte-identical except the type byte
        byte[] chunk = Msg.frameChunk(true, 2, 0, 1, jpeg, 0, jpeg.length);
        m.handle(A, chunk);
        byte[] got = sent.get(B).get(sent.get(B).size() - 1);
        assertEquals(Protocol.S_FRAME, got[0]);
        assertArrayEquals(Arrays.copyOfRange(chunk, 1, chunk.length), Arrays.copyOfRange(got, 1, got.length));
        assertTrue(chunk.length < 32767, "serverbound chunk must fit vanilla payload limit: " + chunk.length);
        assertFalse(sent.getOrDefault(C, List.of()).stream().anyMatch(d -> d[0] == Protocol.S_FRAME), "third party must never get frames");
        // peer media state
        m.handle(B, Msg.write(Protocol.C_MEDIA).z(true).z(false).b(Protocol.SOURCE_WEBCAM).done());
        assertEquals(Protocol.S_PEER_MEDIA, last(A));
        // hang up
        m.handle(B, Msg.write(Protocol.C_HANGUP).done());
        assertEquals(Protocol.S_ENDED, last(A));
        assertEquals(Protocol.S_ENDED, last(B));
        assertEquals(1, voiceEnds);
        assertNull(m.callOf(A)); assertNull(m.callOf(B));
        // frames after hangup are dropped
        int n = sent.get(B).size();
        m.handle(A, chunk);
        assertEquals(n, sent.get(B).size());
    }

    @Test void busyAndDeclineAndTimeout() {
        m.call(A, "Bob");
        m.call(C, "Bob");
        assertEquals("busy", lastNotice(C));
        m.call(A, "Carol");
        assertEquals("you-busy", lastNotice(A));
        m.decline(B);
        assertEquals(Protocol.S_ENDED, last(A));
        assertFalse(chat.getOrDefault(A, List.of()).contains("declined")); // modded: the phone shows it, no chat line
        m.call(A, "Bob");
        now += 29_000; m.tick(); assertNotNull(m.callOf(A));
        now += 1_000; m.tick();
        assertNull(m.callOf(A));
        assertFalse(chat.getOrDefault(B, List.of()).contains("missed"));
        assertFalse(chat.getOrDefault(A, List.of()).contains("no-answer"));
    }

    @Test void noModAndSelfAndMissing() {
        m.call(A, "Dave");
        assertEquals("no-mod-target", lastNotice(A));
        assertEquals("hint-install", lastChat(D));
        m.call(D, "Alice");
        assertEquals("no-mod-self", lastChat(D));
        m.call(A, "Alice");
        assertEquals("self", lastNotice(A));
        m.call(A, "Nobody");
        assertEquals("not-found", lastNotice(A));
        assertNull(chat.get(A)); // a modded player never gets a chat line
    }

    @Test void quitEndsCall() {
        m.call(A, "Bob"); m.accept(B);
        m.quit(B);
        List<byte[]> l = sent.get(A);
        assertEquals(Protocol.S_ENDED, l.get(l.size() - 2)[0]);
        assertEquals(Protocol.S_CONTACTS, last(A)); // live contact list update after a quit
        assertFalse(chat.getOrDefault(A, List.of()).contains("left"));
        assertNull(m.callOf(A));
    }

    @Test void selfiePoseRelayedOnlyInActiveCall() {
        m.call(A, "Bob");
        byte[] pose = new byte[]{Protocol.C_POSE, 0, 0, 0, 0, 0, 0, 0, 0};
        int before = sent.get(B).size();
        m.handle(A, pose);
        assertEquals(before, sent.get(B).size()); // ringing: dropped
        m.accept(B);
        m.handle(A, pose);
        assertEquals(Protocol.S_POSE, last(B));
    }

    @Test void rateLimitDropsFlood() {
        m.call(A, "Bob"); m.accept(B);
        byte[] small = new byte[1000];
        int before = sent.get(B).size();
        for (int i = 0; i < 500; i++) m.handle(A, Msg.frameChunk(true, i, 0, 1, small, 0, small.length));
        int relayed = sent.get(B).size() - before;
        assertEquals(Settings.defaults().maxFps() * Protocol.MAX_CHUNKS_PER_FRAME, relayed);
        now += 1000;
        m.handle(A, Msg.frameChunk(true, 999, 0, 1, small, 0, small.length));
        assertEquals(relayed + 1, sent.get(B).size() - before);
    }

    @Test void oversizedChunkDropped() {
        m.call(A, "Bob"); m.accept(B);
        byte[] big = new byte[Protocol.MAX_CHUNK_BYTES + 1];
        int before = sent.get(B).size();
        m.handle(A, Msg.frameChunk(true, 1, 0, 1, big, 0, big.length));
        assertEquals(before, sent.get(B).size());
    }

    @Test void textMessagesRelayedOnlyToTarget() {
        m.handle(A, Msg.write(Protocol.C_MSG).str("bob").str("hey \u00A7cthere").done());
        byte[] got = sent.get(B).get(sent.get(B).size() - 1);
        assertEquals(Protocol.S_MSG, got[0]);
        assertTrue(new String(got).contains("hey cthere"));
        assertFalse(sent.getOrDefault(C, List.of()).stream().anyMatch(d -> d[0] == Protocol.S_MSG));
        m.handle(A, Msg.write(Protocol.C_MSG).str("bob").str("again").done()); // too fast
        assertEquals(Protocol.S_MSG_FAIL, last(A));
        now += 1000;
        m.handle(A, Msg.write(Protocol.C_MSG).str("dave").str("hi").done()); // no mod
        assertEquals(Protocol.S_MSG_FAIL, last(A));
        now += 1000;
        m.handle(A, Msg.write(Protocol.C_MSG).str("bob").str("x".repeat(1000)).done());
        assertTrue(sent.get(B).get(sent.get(B).size() - 1).length < 300 + 40);
    }

    @Test void malformedIgnored() {
        m.handle(A, new byte[]{Protocol.C_CALL});
        m.handle(A, new byte[]{99, 1, 2});
        m.handle(A, new byte[0]);
    }

    @Test void muteTrackedForActiveCallOnly() {
        m.call(A, "Bob"); m.accept(B);
        m.handle(A, new byte[]{Protocol.C_MEDIA, 1, 1, Protocol.SOURCE_SELFIE});
        assertTrue(m.isMuted(A)); assertFalse(m.isMuted(B));
        m.handle(A, new byte[]{Protocol.C_MEDIA, 1, 0, Protocol.SOURCE_SELFIE});
        assertFalse(m.isMuted(A));
        m.handle(A, new byte[]{Protocol.C_MEDIA, 1, 1, Protocol.SOURCE_SELFIE});
        m.hangup(A);
        assertFalse(m.isMuted(A)); // cleared when the call ends
    }
}
