package dev.tcgshop.entity;

import dev.tcgshop.EconomyConfig;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * 1.5: stealing from the Wandering Collector. The thief takes a random card from his stall and keeps it as an
 * ordinary card. The collector does not fight back and does not hunt. The thief pays a fine: the reputation of
 * the thief's shop x EconomyConfig.collectorFinePerRep (円). The thief pays what they can (no debt is kept), and the
 * shop loses EconomyConfig.collectorTheftRepLoss reputation.
 */
public final class CollectorTheft {
    /** Stealing reaches the collector only this close (blocks). */
    static final double STEAL_RANGE = 4.5;

    private CollectorTheft() {}

    public static void register() {
        // nothing to register any more (no hunting AI)
    }

    /** Takes one random card from his stall and applies the fine. */
    static void steal(TraderEntity t, ServerPlayer p) {
        if (!(t.level() instanceof ServerLevel w) || !t.isAlive() || p.isSpectator()) return;
        if (t.distanceToSqr(p) > STEAL_RANGE * STEAL_RANGE) {
            dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.collector_theft.too_far").withStyle(ChatFormatting.GRAY));
            return;
        }
        ItemStack card = t.takeRandomStock();
        if (card.isEmpty()) {
            dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.collector_theft.nothing").withStyle(ChatFormatting.GRAY));
            return;
        }
        Component name = card.getHoverName();
        p.getInventory().placeItemBackInInventory(card);
        dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.collector_theft.stolen", name, t.getDisplayName()).withStyle(ChatFormatting.RED));

        MinecraftServer server = w.getServer();
        long fine = fine(server, p.getUUID());
        if (fine > 0) {
            long pay = Math.min(Math.max(0, CobbleDollarsBridge.getBalance(p)), fine);
            if (pay > 0) CobbleDollarsBridge.tryCharge(p, pay); // no debt: what cannot be paid is not owed
            dev.tcgshop.phone.PhoneMessages.notice(p, Component.translatable("tcgshop.collector_theft.fine", pay, fine).withStyle(ChatFormatting.GOLD));
        }
        loseReputation(server, p.getUUID());
    }

    /** The fine: the highest reputation of the thief's shops x collectorFinePerRep (0 with no shop). */
    static long fine(MinecraftServer server, UUID thief) {
        int best = -1;
        for (ServerLevel sw : server.getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(sw).allAndDormant())
                if (z.owner.equals(thief)) best = Math.max(best, z.reputation);
        if (best < 0) return 0;
        return (long) best * Math.max(0, EconomyConfig.INSTANCE.collectorFinePerRep);
    }

    /** The thief's shops lose reputation. */
    static void loseReputation(MinecraftServer server, UUID thief) {
        int loss = Math.max(0, EconomyConfig.INSTANCE.collectorTheftRepLoss);
        for (ServerLevel sw : server.getAllLevels()) {
            ShopZones zs = ShopZones.get(sw);
            for (ShopZones.Zone z : zs.allAndDormant())
                if (z.owner.equals(thief)) {
                    z.reputation = Math.max(0, z.reputation - loss);
                    zs.setDirty();
                }
        }
    }
}
