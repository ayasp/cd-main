package dev.tcgshop.client.screen;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.network.AgreeAnswerPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 1.5 (table PvP): both players pick ante or no ante. Closing the screen without a choice is leaving. */
public class AgreeScreen extends Screen {
    private static final int PANEL_W = 240, PANEL_H = 118;
    private final long table;
    private final String opponent;
    private boolean answered;

    public AgreeScreen(long table, String opponent) {
        super(Component.translatable("tcgshop.duel.agree_title", opponent));
        this.table = table;
        this.opponent = opponent;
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

    private void answer(int choice) {
        answered = true;
        ClientPlatform.INSTANCE.send(new AgreeAnswerPayload(table, choice));
        onClose();
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        int x = px(), y = py();
        ctx.fill(x, y, x + PANEL_W, y + PANEL_H, 0xF0202434);
        ctx.fill(x, y, x + PANEL_W, y + 22, 0xFF3A6FD8);
        ctx.drawCenteredString(font, title, x + PANEL_W / 2, y + 7, 0xFFFFFFFF);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.duel.agree_hint"), x + PANEL_W / 2, y + 27, 0xFFDDE3F0);
        drawRow(ctx, mx, my, x, y + 42, 0xFF2A6B3D, Component.translatable("tcgshop.duel.agree_ante"));
        drawRow(ctx, mx, my, x, y + 64, 0xFF3A4A6E, Component.translatable("tcgshop.duel.agree_none"));
        drawRow(ctx, mx, my, x, y + 92, 0xFF6B2A2A, Component.translatable("tcgshop.duel.agree_leave"));
    }

    private void drawRow(GuiGraphics ctx, int mx, int my, int x, int ry, int color, Component label) {
        boolean hot = in(mx, my, x + 10, ry, PANEL_W - 20, 18);
        ctx.fill(x + 10, ry, x + PANEL_W - 10, ry + 18, hot ? brighten(color) : color);
        ctx.drawCenteredString(font, label, x + PANEL_W / 2, ry + 5, 0xFFFFFFFF);
    }

    private static int brighten(int c) { return c | 0x00202020; }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        int x = px(), y = py();
        if (in(mx, my, x + 10, y + 42, PANEL_W - 20, 18)) { answer(1); return true; }
        if (in(mx, my, x + 10, y + 64, PANEL_W - 20, 18)) { answer(0); return true; }
        if (in(mx, my, x + 10, y + 92, PANEL_W - 20, 18)) { answer(2); return true; }
        return true;
    }

    @Override
    public void onClose() {
        if (!answered) { answered = true; ClientPlatform.INSTANCE.send(new AgreeAnswerPayload(table, 2)); }
        super.onClose();
    }
}
