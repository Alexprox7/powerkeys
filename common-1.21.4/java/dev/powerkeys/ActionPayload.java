package dev.powerkeys;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: "the player pressed the key for {@code action}" with an optional argument (projectile id, mob id). */
public record ActionPayload(String action, String arg) implements CustomPacketPayload {
    public static final Type<ActionPayload> TYPE = new Type<>(PowerKeys.id("action"));
    public static final StreamCodec<ByteBuf, ActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), ActionPayload::action,
            ByteBufCodecs.stringUtf8(2048), ActionPayload::arg,
            ActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
