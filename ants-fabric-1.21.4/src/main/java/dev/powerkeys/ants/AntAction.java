package dev.powerkeys.ants;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server: a key pressed while riding a giant ant ("low", "sugar"). */
public record AntAction(String action) implements CustomPacketPayload {
    public static final Type<AntAction> TYPE = new Type<>(AntsMod.id("action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AntAction> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, AntAction::action, AntAction::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
