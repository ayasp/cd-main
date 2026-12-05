package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5 (table PvP): client -> server. Index in the offered list (bought), or -1 = the screen was closed (random, free). */
public record GrabAnswerPayload(int index) implements CustomPacketPayload {
    public static final Type<GrabAnswerPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "grab_answer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GrabAnswerPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GrabAnswerPayload::index,
            GrabAnswerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
