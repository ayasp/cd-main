package dev.tcgshop.client.screen;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.collection.BinderSlots;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.network.OpenBinderPickPayload;
import dev.tcgshop.network.PlaceFromBinderPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 1.5 (binder -> display): the cards of your carried General Binder, to put one on an empty display slot.
 * Clicking a card sends it to the server, which checks everything (stock, price, owner) like a card held in hand.
 */
public class BinderPickScreen extends Screen {
    private static final int ROW_H = 18, PANEL_W = 220, MAX_ROWS = 9;

    private final BlockPos pos;
    private final int slot;
    private final List<String> ids = new ArrayList<>();
    private final List<Integer> counts = new ArrayList<>();
    private int scroll;

    public BinderPickScreen(OpenBinderPickPayload p) {
        super(Component.translatable("tcgshop.binder_pick.title"));
        this.pos = p.pos();
        this.slot = p.slot();
        this.ids.addAll(p.ids());
        this.counts.addAll(p.counts());
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        // no dark background: the display stays visible behind the list
    }

    private int panelH() {
        int rows = Math.max(1, Math.min(MAX_ROWS, ids.size()));
        return 34 + rows * ROW_H + 10;
    }

    private int panelX() { return (width - PANEL_W) / 2; }

    private int panelY() { return (height - panelH()) / 2; }

    private int maxScroll() { return Math.max(0, ids.size() - MAX_ROWS); }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        int x = panelX(), y = panelY(), h = panelH();
        ctx.fill(x + 3, y + 4, x + PANEL_W + 3, y + h + 4, 0x55000000);
        Ui.roundGradient(ctx, x, y, PANEL_W, h, 0xF023273A, 0xF012141F);
        Ui.roundGradient(ctx, x, y, PANEL_W, 22, 0xFF3A6FD8, 0xFF2A4FA0);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.binder_pick.title").withStyle(ChatFormatting.BOLD),
                x + PANEL_W / 2, y + 7, 0xFFFFFFFF);

        if (ids.isEmpty()) {
            ctx.drawCenteredString(font, Component.translatable("tcgshop.binder_pick.empty"), x + PANEL_W / 2, y + 34, 0xFFDDE3F0);
            return;
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
        int top = y + 30;
        for (int i = 0; i < MAX_ROWS; i++) {
            int idx = scroll + i;
            if (idx >= ids.size()) break;
            int ry = top + i * ROW_H;
            boolean hot = inside(mx, my, x + 6, ry, PANEL_W - 12, ROW_H - 2);
            ctx.fill(x + 6, ry, x + PANEL_W - 6, ry + ROW_H - 2, hot ? 0xFF3A4A6E : 0xFF1A1E2E);
            String name = BinderSlots.stackFor(ids.get(idx), 1).getHoverName().getString(); // the card's real name, not its id
            ctx.drawString(font, Component.literal(Ui.ellipsis(name, PANEL_W - 60)), x + 12, ry + 4, 0xFFFFFFFF, false);
            String n = "x" + counts.get(idx);
            ctx.drawString(font, Component.literal(n), x + PANEL_W - 12 - font.width(n), ry + 4, 0xFFFFC233, false);
        }
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        int x = panelX(), y = panelY(), h = panelH();
        if (!inside(mx, my, x, y, PANEL_W, h)) {
            onClose();
            return true;
        }
        for (int i = 0; i < MAX_ROWS; i++) {
            int idx = scroll + i;
            if (idx >= ids.size()) break;
            int ry = y + 30 + i * ROW_H;
            if (inside(mx, my, x + 6, ry, PANEL_W - 12, ROW_H - 2)) {
                ClientPlatform.INSTANCE.send(new PlaceFromBinderPayload(pos, slot, ids.get(idx)));
                onClose();
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll = Mth.clamp(scroll - (int) Math.signum(v), 0, maxScroll());
        return true;
    }
}
