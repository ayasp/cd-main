package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5 (table PvP): client -> server. choice: 0 = no ante, 1 = ante, 2 = leave. */
public record AgreeAnswerPayload(long table, int choice) implements CustomPacketPayload {
    public static final Type<AgreeAnswerPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "ante_agree_answer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AgreeAnswerPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, AgreeAnswerPayload::table,
            ByteBufCodecs.VAR_INT, AgreeAnswerPayload::choice,
            AgreeAnswerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
