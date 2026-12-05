package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5 (table PvP): server -> client. Both players choose ante or no ante before the match. table = BlockPos.asLong(). */
public record AgreePayload(long table, String opponent) implements CustomPacketPayload {
    public static final Type<AgreePayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "ante_agree"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AgreePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, AgreePayload::table,
            ByteBufCodecs.STRING_UTF8, AgreePayload::opponent,
            AgreePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
