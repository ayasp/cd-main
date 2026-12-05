package dev.tcgshop.client.screen;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.network.RulesAnswerPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.5: shown before a match that has something at stake: what happens on a win and on a loss. "Start" accepts;
 * "Cancel" (or closing the screen) starts nothing.
 */
public class RulesScreen extends Screen {
    private static final int PANEL_W = 270, BTN_H = 20;
    private final int token;
    private final List<String> lines;
    private boolean answered;

    public RulesScreen(int token, List<String> lines) {
        super(Component.translatable("tcgshop.rules.title"));
        this.token = token;
        this.lines = lines;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) { }

    private List<FormattedCharSequence> wrapped(Font f) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (String l : lines) out.addAll(f.split(Component.literal(l), PANEL_W - 30));
        return out;
    }

    /** Frame: a 2px gold outline around a dark panel, with an inner dark-blue line for depth. */
    private static void frame(GuiGraphics ctx, int x, int y, int w, int h) {
        ctx.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFFD4A017);      // gold outer edge
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF0E1222);      // dark keyline
        ctx.fill(x, y, x + w, y + h, 0xF0202434);                       // panel
        ctx.fill(x + 1, y + 1, x + w - 1, y + 2, 0x33FFFFFF);           // top highlight
    }

    /** Button with an outlined border, a light top edge and a darker bottom edge. */
    private static void button(GuiGraphics ctx, int x, int y, int w, int h, int base, boolean hot) {
        int edge = hot ? 0xFFFFE08A : 0xFF0E1222;
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, edge);
        ctx.fill(x, y, x + w, y + h, base);
        ctx.fill(x, y, x + w, y + 1, 0x55FFFFFF);
        ctx.fill(x, y + h - 2, x + w, y + h, 0x55000000);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void answer(boolean ok) {
        answered = true;
        ClientPlatform.INSTANCE.send(new RulesAnswerPayload(token, ok));
        onClose();
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        List<FormattedCharSequence> w = wrapped(font);
        int h = 30 + w.size() * 11 + 8 + BTN_H + 8;
        int x = (width - PANEL_W) / 2, y = (height - h) / 2;
        frame(ctx, x, y, PANEL_W, h);
        // header band: blue with a gold rule and the title centred with a shadow
        ctx.fill(x, y, x + PANEL_W, y + 22, 0xFF3A6FD8);
        ctx.fill(x, y + 22, x + PANEL_W, y + 23, 0xFFD4A017);
        ctx.drawCenteredString(font, title, x + PANEL_W / 2, y + 7, 0xFFFFFFFF);
        // rules: each rule starts with a gold diamond, wrapped lines are indented under it
        int ly = y + 30;
        int idx = 0;
        for (String l : lines) {
            List<FormattedCharSequence> seg = font.split(Component.literal(l), PANEL_W - 30);
            for (int i = 0; i < seg.size(); i++) {
                if (i == 0) ctx.drawString(font, "◆", x + 8, ly, 0xFFD4A017, false);
                ctx.drawString(font, seg.get(i), x + 20, ly, 0xFFE6E9F2, false);
                ly += 11;
                idx++;
            }
        }
        // divider above the buttons
        int by = y + h - BTN_H - 8;
        ctx.fill(x + 10, by - 5, x + PANEL_W - 10, by - 4, 0x66D4A017);
        // buttons
        boolean hotOk = in(mx, my, x + 14, by, 110, BTN_H), hotNo = in(mx, my, x + PANEL_W - 124, by, 110, BTN_H);
        button(ctx, x + 14, by, 110, BTN_H, hotOk ? 0xFF3FA65A : 0xFF2A6B3D, hotOk);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.rules.start"), x + 69, by + 6, 0xFFFFFFFF);
        button(ctx, x + PANEL_W - 124, by, 110, BTN_H, hotNo ? 0xFFB04444 : 0xFF6B2A2A, hotNo);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.rules.cancel"), x + PANEL_W - 69, by + 6, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        int h = 30 + wrapped(font).size() * 11 + 8 + BTN_H + 8;
        int x = (width - PANEL_W) / 2, by = (height - h) / 2 + h - BTN_H - 8;
        if (in(mx, my, x + 14, by, 110, BTN_H)) { answer(true); return true; }
        if (in(mx, my, x + PANEL_W - 124, by, 110, BTN_H)) { answer(false); return true; }
        return true;
    }

    @Override
    public void onClose() {
        if (!answered) { answered = true; ClientPlatform.INSTANCE.send(new RulesAnswerPayload(token, false)); }
        super.onClose();
    }
}
