package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** 1.5: server -> client. Before a match with something at stake: its rules (win / loss), the player accepts or not. */
public record RulesPayload(int token, List<String> lines) implements CustomPacketPayload {
    public static final Type<RulesPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "match_rules"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RulesPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RulesPayload::token,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), RulesPayload::lines,
            RulesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
