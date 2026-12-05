package dev.tcgshop.client.screen;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.collection.BinderSlots;
import dev.tcgshop.network.GrabAnswerPayload;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.5 (table PvP, ante): the winner takes one card of the loser's deck. Choosing one pays a quarter of its price to the
 * loser. Closing the screen takes a random card for free (sent as index -1).
 */
public class GrabScreen extends Screen {
    private static final int PANEL_W = 240, ROW_H = 22, HEAD_H = 40;
    private final List<ItemStack> stacks = new ArrayList<>();
    private final List<Long> costs;
    private boolean answered;

    public GrabScreen(List<String> libs, List<Long> costs) {
        super(Component.translatable("tcgshop.duel.grab_title"));
        for (String lib : libs) stacks.add(BinderSlots.stackFor(lib, 1));
        this.costs = costs;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) { }

    private int panelH() { return HEAD_H + stacks.size() * ROW_H + 10; }
    private int px() { return (width - PANEL_W) / 2; }
    private int py() { return (height - panelH()) / 2; }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        int x = px(), y = py(), h = panelH();
        ctx.fill(x, y, x + PANEL_W, y + h, 0xF0202434);
        ctx.fill(x, y, x + PANEL_W, y + 22, 0xFF3A6FD8);
        ctx.drawCenteredString(font, title, x + PANEL_W / 2, y + 7, 0xFFFFFFFF);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.duel.grab_hint"), x + PANEL_W / 2, y + 27, 0xFFDDE3F0);
        for (int i = 0; i < stacks.size(); i++) {
            int ry = y + HEAD_H + i * ROW_H;
            boolean hot = in(mx, my, x + 8, ry, PANEL_W - 16, ROW_H - 2);
            ctx.fill(x + 8, ry, x + PANEL_W - 8, ry + ROW_H - 2, hot ? 0xFF3A4A6E : 0xFF1A1E2E);
            ItemStack st = stacks.get(i);
            ctx.renderItem(st, x + 12, ry + 1);
            ctx.drawString(font, st.getHoverName(), x + 34, ry + 6, 0xFFFFFFFF);
            String price = PriceService.format(costs.get(i));
            ctx.drawString(font, price, x + PANEL_W - 14 - font.width(price), ry + 6, 0xFFFFD86B);
        }
    }

    private void answer(int index) {
        answered = true;
        ClientPlatform.INSTANCE.send(new GrabAnswerPayload(index));
        onClose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        int x = px(), y = py();
        for (int i = 0; i < stacks.size(); i++) {
            if (in(mx, my, x + 8, y + HEAD_H + i * ROW_H, PANEL_W - 16, ROW_H - 2)) { answer(i); return true; }
        }
        return true;
    }

    @Override
    public void onClose() {
        if (!answered) { answered = true; ClientPlatform.INSTANCE.send(new GrabAnswerPayload(-1)); }
        super.onClose();
    }
}
