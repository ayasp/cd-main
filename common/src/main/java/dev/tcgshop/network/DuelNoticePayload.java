package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5: server -> client. A result message of a card match (rewards, limits, double-up): shown on the open TCG screen, else in chat. */
public record DuelNoticePayload(String text, boolean bad) implements CustomPacketPayload {
    public static final Type<DuelNoticePayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "duel_notice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DuelNoticePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, DuelNoticePayload::text,
            ByteBufCodecs.BOOL, DuelNoticePayload::bad,
            DuelNoticePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
