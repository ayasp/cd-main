package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5 (card duelist): server -> client. Opens the match screen (the antes) for the waiting duelist with this entity id. */
public record OpenDuelistPayload(int entityId) implements CustomPacketPayload {
    public static final Type<OpenDuelistPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "open_duelist"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenDuelistPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, OpenDuelistPayload::entityId, OpenDuelistPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
