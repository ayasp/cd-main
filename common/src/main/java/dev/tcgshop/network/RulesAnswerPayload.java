package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 1.5: client -> server. The answer to {@link RulesPayload}: ok = start the match (pay the fee), otherwise nothing happens. */
public record RulesAnswerPayload(int token, boolean ok) implements CustomPacketPayload {
    public static final Type<RulesAnswerPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "match_rules_answer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RulesAnswerPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RulesAnswerPayload::token,
            ByteBufCodecs.BOOL, RulesAnswerPayload::ok,
            RulesAnswerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
