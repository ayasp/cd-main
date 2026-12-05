package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.5 (binder -> display): server -> client. Opens the picker for an empty display slot. The cards are the plain
 * cards of the carried General Binder: ids[i] with counts[i] copies (the two lists are the same length).
 */
public record OpenBinderPickPayload(BlockPos pos, int slot, List<String> ids, List<Integer> counts) implements CustomPacketPayload {
    public static final Type<OpenBinderPickPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "open_binder_pick"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenBinderPickPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenBinderPickPayload::pos,
            ByteBufCodecs.VAR_INT, OpenBinderPickPayload::slot,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), OpenBinderPickPayload::ids,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), OpenBinderPickPayload::counts,
            OpenBinderPickPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
