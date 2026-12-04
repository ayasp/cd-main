package dev.tcgshop.lategame.cards;

import com.mojang.serialization.Codec;
import dev.tcgshop.TcgShop;
import dev.tcgshop.grading.Grading;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3b items 43 and 52) the two value-changing marks a card can carry (plus the claim seal, {@link #CLAIM_SEAL}, which
 * does not change the value):
 * <ul>
 *   <li>tcgshop:slab_finish = "key|mult": a premium slab finish (gold-plated, holographic, black diamond) bought in the
 *       Empire app (SlabFinishes). It belongs to the slab: cracking the slab (Grading.plain) drops it. The slab's value
 *       is multiplied by mult.</li>
 *   <li>tcgshop:misprint = "type|mult|flat": an error card pulled from a premium pack (ErrorPacks). It belongs to the
 *       printed card and stays when the card is graded or cracked. Value = (normal value + flat) x mult.</li>
 * </ul>
 * Multiplier and fixed part are stored on the stack when it is made, so client and server always agree and a later
 * config change never re-prices cards that already exist. Both make the card a "special" binder entry (BinderData) with
 * its own signature suffix, so they never merge with plain copies. Value: {@link #adjustValue} (PriceService.priceCd).
 */
public final class CardExtras {
    private CardExtras() {}

    public static final DataComponentType<String> FINISH = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "slab_finish"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    public static final DataComponentType<String> MISPRINT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "misprint"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    /**
     * tcgshop:claim_seal = "kind=player;kind=player": the copies a one-time collection reward was claimed with
     * ({@link #SEAL_MASTER}: one copy of every print of a master set, MasterSets; {@link #SEAL_ULTIMATE}: the Grade 10
     * slabs of the ultimate challenge, UltimateChallenge). A sealed copy keeps its value and can be sold or traded, but
     * never counts for that reward again, for anyone. It belongs to the printed card: grading and cracking keep it.
     */
    // ---------------------------------------------------------------- shared

    private static double part(@Nullable String v, int idx, double def) {
        if (v == null) return def;
        String[] p = v.split("\\|");
        if (p.length <= idx) return def;
        try {
            double d = Double.parseDouble(p[idx]);
            return Double.isNaN(d) || Double.isInfinite(d) ? def : d;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** PriceService.priceCd: the card's value with its error and its finish. */
    public static long adjustValue(ItemStack st, long cd) {
        if (st.isEmpty() || (!st.has(MISPRINT) && !st.has(FINISH))) return cd;
        double v = cd;
        if (st.has(MISPRINT)) v = (v + misprintFlat(st)) * Math.max(1, misprintMult(st));
        if (st.has(FINISH) && Grading.isGraded(st)) v *= Math.max(1, finishMult(st));
        return v >= 9.0e18 ? Long.MAX_VALUE : Math.max(1, Math.round(v));
    }

    /** BinderData.isSpecial: an error card is kept as its own stack (a finished slab is graded, so special already). */
    public static boolean isSpecial(ItemStack st) {
        return isMisprint(st) || (!st.isEmpty() && st.has(FINISH))
                || dev.tcgshop.lategame.staff.Counterfeits.is(st); // 1.3 (C4b): a counterfeit is its own entry
    }

    /** BinderData.signature suffix ("" for every other card, so older keys never change). */
    public static String signatureSuffix(ItemStack st) {
        if (st.isEmpty()) return "";
        String s = "";
        String m = st.get(MISPRINT);
        if (m != null) s += "|e" + m;
        String f = st.get(FINISH);
        if (f != null) s += "|f" + f;
        s += dev.tcgshop.lategame.staff.Counterfeits.signatureSuffix(st); // 1.3 (C4b)
        return s;
    }

    /** Tooltip lines (after the grade lines): the error and the finish with their value multiplier. */
    public static void tooltip(ItemStack st, List<Component> lines) {
        int pos = Math.min(lines.size(), Grading.isGraded(st) ? 3 : 1);
        int e = misprint(st);
        if (e >= 0) {
            lines.add(pos++, Component.translatable("tcgshop.misprint.tooltip", Component.translatable("tcgshop.misprint.type." + ERRORS[e]),
                    mult(misprintMult(st))).withColor(ERROR_COLOR & 0xFFFFFF).withStyle(ChatFormatting.BOLD));
            lines.add(pos++, Component.translatable("tcgshop.misprint.desc." + ERRORS[e]).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
        int f = finish(st);
        if (f >= 0 && Grading.isGraded(st))
            lines.add(pos++, Component.translatable("tcgshop.finish.tooltip", Component.translatable("tcgshop.finish." + FINISHES[f]), mult(finishMult(st)))
                    .withColor(FINISH_COLORS[f] & 0xFFFFFF).withStyle(ChatFormatting.BOLD));
    }

    public static String mult(double m) {
        String s = String.format(Locale.ROOT, "%.2f", m);
        if (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return "x" + s;
    }
}
