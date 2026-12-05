package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** 1.5 (table PvP): server -> the winner only. The cards he may take (library ids) and the price of each (a quarter). */
public record GrabOfferPayload(List<String> libs, List<Long> costs) implements CustomPacketPayload {
    public static final Type<GrabOfferPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "grab_offer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GrabOfferPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), GrabOfferPayload::libs,
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()), GrabOfferPayload::costs,
            GrabOfferPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
