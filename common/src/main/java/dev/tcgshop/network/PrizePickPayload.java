package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** 1.5 (card duelist): server -> client, sent to the winner only. The library ids of his remaining side cards (no energy). */
public record PrizePickPayload(List<String> libs) implements CustomPacketPayload {
    public static final Type<PrizePickPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "prize_pick"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PrizePickPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), PrizePickPayload::libs,
            PrizePickPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
