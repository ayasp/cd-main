package dev.tcgshop.client.screen;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.ptcg.PtcgCards;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 1.5 (engine cards): a card the duel engine does not know yet (no mapping) can be collected and sold, but not played.
 * It gets a small red "!" mark on its face and the line "Cannot be used in duels" in the card zoom.
 * Nothing is marked while the mapping is not loaded, so a card is never flagged by mistake.
 */
public final class UnplayableMark {
    private static final int RED = 0xFFD9342B, BORDER = 0xFF000000, WHITE = 0xFFFFFFFF;

    private UnplayableMark() {}

    /** True for a card (not a Basic Energy, which is free in every deck) that has no engine mapping. */
    public static boolean applies(ItemStack st) {
        if (st == null || st.isEmpty() || !CardInfo.isCard(st)) return false;
        if (PtcgCards.mapped() == 0) return false; // mapping not loaded yet: flag nothing
        String id = CardInfo.id(st).toString();
        if (PtcgCards.isBasicEnergy(id)) return false;
        return PtcgCards.engineName(id) == null;
    }

    public static Component line() {
        return Component.translatable("tcgshop.unplayable.short");
    }

    /** The small "!" icon in the top-left corner of a card face, sized to the card width w. */
    public static void draw(GuiGraphics ctx, ItemStack st, int x, int y, int w) {
        if (!applies(st)) return;
        Font font = Minecraft.getInstance().font;
        int s = Math.max(9, Math.min(14, w / 6));
        int x0 = x + 2, y0 = y + 2;
        ctx.fill(x0 - 1, y0 - 1, x0 + s + 1, y0 + s + 1, BORDER);
        ctx.fill(x0, y0, x0 + s, y0 + s, RED);
        int fw = font.width("!");
        ctx.drawString(font, "!", x0 + (s - fw) / 2 + 1, y0 + (s - 8) / 2 + 1, WHITE, false);
    }
}
