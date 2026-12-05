package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5 (card duelist): client -> server. The player accepts the match with this ante (1,000 to 10,000). */
public record AcceptDuelistPayload(int entityId, long ante) implements CustomPacketPayload {
    public static final Type<AcceptDuelistPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "accept_duelist"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AcceptDuelistPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AcceptDuelistPayload::entityId,
            ByteBufCodecs.VAR_LONG, AcceptDuelistPayload::ante,
            AcceptDuelistPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
