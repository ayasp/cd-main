package dev.tcgshop.ptcg;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.EconomyConfig;
import dev.tcgshop.compat.CobbleFurniesCompat;
import dev.tcgshop.shop.ShopSeats;
import dev.tcgshop.shop.TcgBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.Half;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Play table rules (ROADMAP "TCG table"): a play table needs {@code tableChairsRequired} chairs (CobbleFurnies, or any
 * modded seat such as Cozyhome's) within {@code tableChairRadius} blocks before anyone can play at it. Without
 * CobbleFurnies/Cozyhome installed, bottom-half stairs count as chairs ({@code tableStairsWithoutFurnitureMods}) so the
 * table never becomes useless.
 *
 * Customer-driven matches (challenges and exhibitions) were removed: a table is only used by players.
 */
public final class PlayTables {
    private PlayTables() {}

    // ------------------------------------------------------------------ configuration (EconomyConfig, clamped here)

    private static int chairsRequired() { return Math.max(0, Math.min(8, EconomyConfig.INSTANCE.tableChairsRequired)); }

    private static int radius() { return Math.max(1, Math.min(4, EconomyConfig.INSTANCE.tableChairRadius)); }

    private static boolean stairsCount() {
        return EconomyConfig.INSTANCE.tableStairsWithoutFurnitureMods
                && !Platform.INSTANCE.isModLoaded(CobbleFurniesCompat.FURNIES)
                && !Platform.INSTANCE.isModLoaded(CobbleFurniesCompat.COZYHOME);
    }

    // ------------------------------------------------------------------ chairs

    /** Chairs around the table (closest first): modded seats by registry name and, without furniture mods, stair benches. */
    public static List<BlockPos> chairs(ServerLevel w, BlockPos table) {
        int r = radius();
        boolean stairs = stairsCount();
        List<BlockPos> out = new ArrayList<>();
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    BlockPos q = table.offset(dx, dy, dz);
                    if (!w.hasChunkAt(q)) continue;
                    var s = w.getBlockState(q);
                    if (ShopSeats.isFurnitureSeat(s) || (stairs && s.getBlock() instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.BOTTOM))
                        out.add(q.immutable());
                }
        out.sort(Comparator.comparingDouble(q -> q.distSqr(table)));
        return out;
    }

    /** Does the table have enough chairs to be played at? */
    public static boolean ready(ServerLevel w, BlockPos table) {
        int need = chairsRequired();
        return need <= 0 || chairs(w, table).size() >= need;
    }

    /**
     * Called by PtcgDuels.useTable before anything else. true = the click was handled here (the table lacks chairs, and
     * the player was told how many).
     */
    public static boolean intercept(ServerPlayer p, BlockPos table) {
        ServerLevel w = p.serverLevel();
        int need = chairsRequired();
        if (need > 0) {
            int have = chairs(w, table).size();
            if (have < need) {
                dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable(stairsCount() ? "tcgshop.table.need_seats" : "tcgshop.table.need_chairs", need, radius(), have)
                        .withStyle(ChatFormatting.GOLD));
                p.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.6f, 1f);
                return true;
            }
        }
        return false;
    }

    /** 1.2 (tournaments): the block is a play table and its chairs requirement is met. */
    public static boolean availableForPlayers(ServerLevel w, BlockPos table) {
        return w.getBlockState(table).is(TcgBlocks.PLAY_TABLE) && ready(w, table);
    }
}
