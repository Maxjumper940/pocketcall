package dev.pocketcall.client;

import dev.pocketcall.common.Protocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Raw-bytes payload on the pocketcall:main channel (format defined in {@link Protocol}). */
public record PocketPayload(byte[] data) implements CustomPacketPayload {
    public static final Type<PocketPayload> TYPE = new Type<>(Identifier.parse(Protocol.CHANNEL));
    public static final StreamCodec<RegistryFriendlyByteBuf, PocketPayload> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeBytes(p.data),
            buf -> { byte[] b = new byte[buf.readableBytes()]; buf.readBytes(b); return new PocketPayload(b); });
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
