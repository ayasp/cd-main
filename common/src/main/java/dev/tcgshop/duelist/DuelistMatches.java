package dev.tcgshop.duelist;

import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.network.AcceptDuelistPayload;
import dev.masterball.api.platform.Net;
import dev.tcgshop.network.OpenDuelistPayload;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PlayTables;
import dev.tcgshop.ptcg.PtcgCards;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.TcgBlocks;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * 1.5 card duelists: 3 % of the customers who come in (only in a shop with a play table that has its chairs) stop
 * shopping, walk to that table and say they want a match. They wait 2 minutes. A player who uses them picks an ante
 * (1,000 to 10,000) and accepts; the match starts and the duelist goes home. Win: the ante is paid to the player.
 * Loss: the ante is paid by the player; what he cannot pay is covered by selling cards he used in that match
 * (25 % of their price).
 */
public final class DuelistMatches {
    public static final double CHANCE = 0.03;
    /** 2 minutes. */
    public static final int WAIT_TICKS = 2 * 60 * 20;
    /** Radius (blocks) in which the duelist looks for a play table, and how close the player must stand to use it. */
    private static final int SEARCH = 24, USE_RANGE = 8;
    public static final long[] ANTES = {1_000, 2_000, 5_000, 10_000};
    private static final Random RND = new Random();

    private DuelistMatches() {}

    /** Called once for each customer: may turn it into a duelist waiting at a play table with its chairs. */
    public static void roll(CustomerEntity c) {
        if (c.getRandom().nextFloat() >= CHANCE) return;
        if (!(c.level() instanceof ServerLevel w)) return;
        BlockPos at = c.blockPosition();
        // 1.5: only a table inside the same shop as the customer (the shop's zone), not any table nearby
        ShopZones zones = ShopZones.get(w);
        ShopZones.Zone home = zones.at(at);
        if (home == null) return;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-SEARCH, -6, -SEARCH), at.offset(SEARCH, 6, SEARCH))) {
            if (!w.getBlockState(q).is(TcgBlocks.PLAY_TABLE)) continue;
            if (zones.at(q) != home) continue;
            if (!PlayTables.ready(w, q)) continue;
            c.becomeDuelist(q.immutable());
            return;
        }
    }

    /** Each tick while waiting: walk to the table, say it every few seconds, and go home when the time is up. */
    public static void tickWaiting(CustomerEntity c) {
        BlockPos t = c.duelTable();
        if (t == null || !(c.level() instanceof ServerLevel w) || !w.getBlockState(t).is(TcgBlocks.PLAY_TABLE)) {
            goHome(c);
            return;
        }
        double d2 = c.distanceToSqr(t.getX() + 0.5, t.getY(), t.getZ() + 0.5);
        if (d2 > 4.0 && (c.getNavigation().isDone() || c.tickCount % 40 == 0)) {
            c.getNavigation().moveTo(t.getX() + 0.5, t.getY(), t.getZ() + 0.5, 0.9);
        }
        if (c.tickCount % 60 == 0) NpcLines.speak(c, Component.translatable("tcgshop.duelist.want_match"));
        c.duelistTicksDown();
        if (c.duelistTicks() == 0) goHome(c);
    }

    private static void goHome(CustomerEntity c) {
        ShopLife.forget(c.getUUID());
        c.discard();
    }

    /** The player used the waiting duelist: the match screen. */
    public static void open(ServerPlayer sp, CustomerEntity c) {
        if (distance(sp, c) > USE_RANGE) { dev.tcgshop.phone.PhoneMessages.notice(sp, Component.translatable("tcgshop.duelist.too_far").withStyle(ChatFormatting.RED)); return; }
        ServerLevel w = sp.serverLevel();
        if (c.duelTable() == null || !PlayTables.ready(w, c.duelTable())) {
            dev.tcgshop.phone.PhoneMessages.notice(sp, Component.translatable("tcgshop.duelist.no_table").withStyle(ChatFormatting.RED));
            return;
        }
        Net.INSTANCE.send(sp, new OpenDuelistPayload(c.getId()));
    }

    private static double distance(ServerPlayer sp, CustomerEntity c) { return Math.sqrt(sp.distanceToSqr(c)); }

    /** The player accepted with an ante: the match starts, and the duelist goes home. */
    public static void accept(ServerPlayer sp, int entityId, long ante) {
        if (java.util.Arrays.stream(ANTES).noneMatch(a -> a == ante)) return;
        if (!(sp.serverLevel().getEntity(entityId) instanceof CustomerEntity c) || c.duelistTicks() < 0) return;
        if (distance(sp, c) > USE_RANGE) { dev.tcgshop.phone.PhoneMessages.notice(sp, Component.translatable("tcgshop.duelist.too_far").withStyle(ChatFormatting.RED)); return; }
        BlockPos table = c.duelTable();
        if (table == null || !PlayTables.ready(sp.serverLevel(), table)) return;
        if (PtcgDuels.busy(sp.getUUID())) {
            dev.tcgshop.phone.PhoneMessages.notice(sp, Component.translatable("tcgshop.duelist.busy").withStyle(ChatFormatting.RED));
            return;
        }
        MinecraftServer srv = sp.getServer();
        String name = c.getDisplayName().getString();
        PtcgDuels.startDuelist(sp, table, name, (u, outcome) -> settle(srv, u, outcome, ante));
        if (PtcgDuels.busy(sp.getUUID())) goHome(c); // started (not refused): the duelist leaves for the match
    }

    /** outcome: 1 = the player won, 0 = the player lost, -1 = the match was aborted (nothing changes). */
    private static void settle(MinecraftServer srv, java.util.UUID u, int outcome, long ante) {
        ServerPlayer hp = srv.getPlayerList().getPlayer(u);
        if (hp == null || outcome < 0 || !CobbleDollarsBridge.isAvailable()) return;
        if (outcome == 1) {
            CobbleDollarsBridge.add(hp, ante);
            dev.tcgshop.phone.PhoneMessages.notice(hp, Component.translatable("tcgshop.duelist.won", PriceService.format(ante)).withStyle(ChatFormatting.GOLD));
            return;
        }
        long balance = CobbleDollarsBridge.getBalance(hp);
        long paid = Math.min(balance, ante);
        if (paid > 0) CobbleDollarsBridge.add(hp, -paid);
        long short_ = ante - paid;
        long sold = short_ > 0 ? sellUsed(hp, PtcgDuels.lastDeck(u), short_) : 0;
        dev.tcgshop.phone.PhoneMessages.notice(hp, Component.translatable("tcgshop.duelist.lost", PriceService.format(paid), PriceService.format(sold)).withStyle(ChatFormatting.RED));
    }

    /** Sells cards the player used (in deck) at 25 % of their price until the shortfall is covered; returns the sale money. */
    private static long sellUsed(ServerPlayer hp, List<String> deck, long shortfall) {
        Map<String, Integer> have = CollectionService.carriedPlainCounts(hp);
        List<String> candidates = new ArrayList<>();
        for (String engine : deck) {
            for (Map.Entry<String, Integer> e : have.entrySet()) {
                if (PtcgCards.isBasicEnergy(e.getKey()) || !engine.equals(PtcgCards.engineName(e.getKey()))) continue;
                if (candidates.stream().filter(e.getKey()::equals).count() < e.getValue()) { candidates.add(e.getKey()); break; }
            }
        }
        Collections.shuffle(candidates, RND);
        long remaining = shortfall, money = 0;
        for (String id : candidates) {
            if (remaining <= 0) break;
            ItemStack card = CollectionService.takeOneForDisplay(hp, id);
            if (card.isEmpty()) continue;
            long part = PriceService.priceCd(card) / 4; // 25 %
            CobbleDollarsBridge.add(hp, part);
            money += part;
            long applied = Math.min(part, remaining);
            CobbleDollarsBridge.add(hp, -applied); // the sale money pays the shortfall
            remaining -= applied;
        }
        return money;
    }
}
