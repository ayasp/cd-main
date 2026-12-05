package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5 (binder -> display): client -> server. Put one copy of cardId from the carried General Binder into an empty slot. */
public record PlaceFromBinderPayload(BlockPos pos, int slot, String cardId) implements CustomPacketPayload {
    public static final Type<PlaceFromBinderPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "place_from_binder"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlaceFromBinderPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PlaceFromBinderPayload::pos,
            ByteBufCodecs.VAR_INT, PlaceFromBinderPayload::slot,
            ByteBufCodecs.STRING_UTF8, PlaceFromBinderPayload::cardId,
            PlaceFromBinderPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
