package dev.tcgshop.client.screen;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.duelist.DuelistMatches;
import dev.tcgshop.network.AcceptDuelistPayload;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 1.5 (card duelist): before the match, the player picks the ante (1,000 to 10,000) and accepts or declines. */
public class DuelistMatchScreen extends Screen {
    private static final int PANEL_W = 230, PANEL_H = 130;
    private final int entityId;
    private int chosen;

    public DuelistMatchScreen(int entityId) {
        super(Component.translatable("tcgshop.duelist.title"));
        this.entityId = entityId;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) { }

    private int px() { return (width - PANEL_W) / 2; }
    private int py() { return (height - PANEL_H) / 2; }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        int x = px(), y = py();
        ctx.fill(x, y, x + PANEL_W, y + PANEL_H, 0xF0202434);
        ctx.fill(x, y, x + PANEL_W, y + 22, 0xFF3A6FD8);
        ctx.drawCenteredString(font, title, x + PANEL_W / 2, y + 7, 0xFFFFFFFF);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.duelist.ante"), x + PANEL_W / 2, y + 28, 0xFFDDE3F0);
        for (int i = 0; i < DuelistMatches.ANTES.length; i++) {
            int bx = x + 10 + i * 54, by = y + 42;
            boolean sel = i == chosen, hot = in(mx, my, bx, by, 50, 18);
            ctx.fill(bx, by, bx + 50, by + 18, sel ? 0xFFD9A93A : hot ? 0xFF3A4A6E : 0xFF1A1E2E);
            String label = PriceService.format(DuelistMatches.ANTES[i]);
            ctx.drawCenteredString(font, label, bx + 25, by + 5, sel ? 0xFF000000 : 0xFFFFFFFF);
        }
        ctx.drawCenteredString(font, Component.translatable("tcgshop.duelist.tip_win"), x + PANEL_W / 2, y + 68, 0xFFB8F0C8);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.duelist.tip_loss"), x + PANEL_W / 2, y + 79, 0xFFF0B8B8);
        int ay = y + PANEL_H - 30;
        boolean hotA = in(mx, my, x + 14, ay, 96, 20), hotD = in(mx, my, x + PANEL_W - 110, ay, 96, 20);
        ctx.fill(x + 14, ay, x + 110, ay + 20, hotA ? 0xFF3FA65A : 0xFF2A6B3D);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.duelist.accept"), x + 62, ay + 6, 0xFFFFFFFF);
        ctx.fill(x + PANEL_W - 110, ay, x + PANEL_W - 14, ay + 20, hotD ? 0xFFB04444 : 0xFF6B2A2A);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.duelist.decline"), x + PANEL_W - 62, ay + 6, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        int x = px(), y = py();
        for (int i = 0; i < DuelistMatches.ANTES.length; i++) {
            if (in(mx, my, x + 10 + i * 54, y + 42, 50, 18)) { chosen = i; return true; }
        }
        int ay = y + PANEL_H - 30;
        if (in(mx, my, x + 14, ay, 96, 20)) {
            ClientPlatform.INSTANCE.send(new AcceptDuelistPayload(entityId, DuelistMatches.ANTES[chosen]));
            onClose();
            return true;
        }
        if (in(mx, my, x + PANEL_W - 110, ay, 96, 20)) { onClose(); return true; }
        if (!in(mx, my, x, y, PANEL_W, PANEL_H)) onClose();
        return true;
    }
}
