package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5 (card duelist): client -> server. The index (in the offered list) of the side card the winner copies. */
public record PrizePickChoicePayload(int index) implements CustomPacketPayload {
    public static final Type<PrizePickChoicePayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "prize_pick_choice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PrizePickChoicePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PrizePickChoicePayload::index,
            PrizePickChoicePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
