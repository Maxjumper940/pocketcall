package dev.pocketcall.common;

import java.io.*;
import java.util.UUID;

/** Tiny binary writer/reader for protocol messages. */
public final class Msg {
    private Msg() {}

    public static Writer write(byte type) { return new Writer(type); }
    public static Reader read(byte[] data) { return new Reader(data); }

    public static final class Writer {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream(64);
        private final DataOutputStream out = new DataOutputStream(bytes);
        private Writer(byte type) { bytes.write(type); }
        public Writer i(int v) { try { out.writeInt(v); } catch (IOException e) { throw new UncheckedIOException(e); } return this; }
        public Writer l(long v) { try { out.writeLong(v); } catch (IOException e) { throw new UncheckedIOException(e); } return this; }
        public Writer s(short v) { try { out.writeShort(v); } catch (IOException e) { throw new UncheckedIOException(e); } return this; }
        public Writer b(int v) { bytes.write(v); return this; }
        public Writer z(boolean v) { bytes.write(v ? 1 : 0); return this; }
        public Writer str(String v) { try { out.writeUTF(v == null ? "" : v); } catch (IOException e) { throw new UncheckedIOException(e); } return this; }
        public Writer uuid(UUID u) { return l(u.getMostSignificantBits()).l(u.getLeastSignificantBits()); }
        public Writer raw(byte[] d, int off, int len) { bytes.write(d, off, len); return this; }
        public byte[] done() { return bytes.toByteArray(); }
    }

    public static final class Reader {
        private final DataInputStream in;
        public final byte type;
        private Reader(byte[] data) {
            if (data == null || data.length == 0) throw new IllegalArgumentException("empty message");
            this.type = data[0];
            this.in = new DataInputStream(new ByteArrayInputStream(data, 1, data.length - 1));
        }
        public int i() throws IOException { return in.readInt(); }
        public long l() throws IOException { return in.readLong(); }
        public short s() throws IOException { return in.readShort(); }
        public int b() throws IOException { return in.readUnsignedByte(); }
        public boolean z() throws IOException { return in.readBoolean(); }
        public String str() throws IOException { return in.readUTF(); }
        public UUID uuid() throws IOException { return new UUID(in.readLong(), in.readLong()); }
        public byte[] bytes(int len) throws IOException { byte[] d = new byte[len]; in.readFully(d); return d; }
        public int remaining() throws IOException { return in.available(); }
    }

    /** Header size of a frame chunk: type + frameId + index + count + len. */
    public static final int FRAME_HEADER = 1 + 4 + 2 + 2 + 4;

    public static byte[] frameChunk(boolean serverbound, int frameId, int index, int count, byte[] data, int off, int len) {
        return write(serverbound ? Protocol.C_FRAME : Protocol.S_FRAME)
                .i(frameId).s((short) index).s((short) count).i(len).raw(data, off, len).done();
    }
}
