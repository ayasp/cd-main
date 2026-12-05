package dev.tcgshop.client.screen.league;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tcgshop.client.binder.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * A dropdown of the player's saved decks. The button shows the active deck (name cut to fit), a click opens the list with
 * every name, a click on a row picks that deck. The list is drawn last (drawList) so it sits over everything else; a click
 * outside closes it, Esc is handled by the caller through {@link #hide()}.
 */
public final class DeckPicker {
    public record Row(String id, String name, int count, boolean active) {}

    private static final int ROW = 13, VISIBLE = 8, LIST_MIN_W = 230;

    private final List<Row> rows = new ArrayList<>();
    private boolean open;
    private int scroll;
    private long lastDraw;
    private int bx, by, bw, bh = 13;
    private int lx, ly, lw, lh;

    /** Reads the saved decks from the league state the server sent ("decks" array). */
    public static List<Row> rowsOf(JsonObject league) {
        List<Row> out = new ArrayList<>();
        if (league == null || !league.has("decks") || !league.get("decks").isJsonArray()) return out;
        JsonArray arr = league.getAsJsonArray("decks");
        for (JsonElement el : arr) {
            JsonObject d = el.getAsJsonObject();
            out.add(new Row(d.get("id").getAsString(), d.get("name").getAsString(), d.get("count").getAsInt(),
                    d.has("active") && d.get("active").getAsBoolean()));
        }
        return out;
    }

    /** Draws the button at (x, y) with the given width, and remembers its place for the clicks. */
    public void drawButton(GuiGraphics ctx, JsonObject league, int x, int y, int w, int mx, int my) {
        rows.clear();
        rows.addAll(rowsOf(league));
        lastDraw = System.currentTimeMillis();
        Row active = null;
        for (Row r : rows) if (r.active()) active = r;
        String label = active == null ? Component.translatable("tcgshop.decks.none").getString()
                : active.name() + " (" + active.count() + ")";
        bx = x;
        by = y;
        bw = w;
        Font font = Minecraft.getInstance().font;
        Ui.button(ctx, bx, by, bw, bh, Component.literal(Ui.ellipsis(label + "  \u25BE", bw - 8)), mx, my, true, 0xFF2A3446);
        if (!open) scroll = 0;
    }

    /** The open list, over everything the tab drew. The bounds keep it on the phone screen. */
    public void drawList(GuiGraphics ctx, int mx, int my, int left, int top, int right, int bottom) {
        if (!open || !shown()) return;
        Font font = Minecraft.getInstance().font;
        int visible = Math.min(Math.max(1, rows.size()), VISIBLE);
        lw = Math.min(Math.max(bw, LIST_MIN_W), Math.max(40, right - left));
        lh = visible * ROW + 4;
        lx = Mth.clamp(bx, left, Math.max(left, right - lw));
        ly = by + bh + 1;
        if (ly + lh > bottom) ly = Math.max(top, by - lh - 1); // no room below: open upwards
        int maxScroll = Math.max(0, rows.size() - visible);
        scroll = Mth.clamp(scroll, 0, maxScroll);

        PoseStack m = ctx.pose();
        m.pushPose();
        m.translate(0, 0, 600); // above the phone's other layers, like the deck editor's list
        Ui.rounded(ctx, lx, ly, lw, lh, 4, 0xF2121826);
        Ui.roundedOutline(ctx, lx, ly, lw, lh, 4, 0xFF5A6A90);
        if (rows.isEmpty()) {
            ctx.drawString(font, Component.translatable("tcgshop.decks.none"), lx + 4, ly + 4, 0xFF9AA6C0, false);
        }
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            Row r = rows.get(scroll + i);
            int ry = ly + 2 + i * ROW;
            boolean hov = Ui.in(mx, my, lx + 2, ry, lw - 4, ROW);
            if (r.active()) ctx.fill(lx + 2, ry, lx + lw - 2, ry + ROW, 0x663C8A4A);
            else if (hov) ctx.fill(lx + 2, ry, lx + lw - 2, ry + ROW, 0x553A4A6A);
            String cnt = String.valueOf(r.count());
            int nameW = lw - 4 - font.width(cnt) - 14;
            ctx.drawString(font, Ui.ellipsis(r.name(), nameW), lx + 6, ry + 3, r.active() ? 0xFFFFFFFF : 0xFFDDE3F0, false);
            ctx.drawString(font, cnt, lx + lw - 6 - font.width(cnt), ry + 3, 0xFFFFD34D, false);
        }
        m.popPose();
    }

    /**
     * Clicks for the button and the open list. Returns true when the click was used here. A row click closes the list and
     * hands the deck id to {@code pick}.
     */
    public boolean mouseClicked(double mx, double my, int button, Consumer<String> pick) {
        if (!shown()) return false;
        if (Ui.in(mx, my, bx, by, bw, bh)) {
            if (button == 0) open = !open;
            return true;
        }
        if (open && Ui.in(mx, my, lx, ly, lw, lh)) {
            int idx = scroll + (int) ((my - ly - 2) / ROW);
            if (button == 0 && idx >= 0 && idx < rows.size()) {
                open = false;
                pick.accept(rows.get(idx).id());
            }
            return true;
        }
        if (open) open = false; // a click elsewhere closes the list and is handled by the screen as usual
        return false;
    }

    /** Wheel over the open list scrolls it. */
    public boolean mouseScrolled(double mx, double my, double v) {
        if (!open || !shown() || !Ui.in(mx, my, lx, ly, lw, lh)) return false;
        scroll += v > 0 ? -1 : 1;
        return true;
    }

    /** Closes the list (Esc, or the tab was left). */
    public void hide() {
        open = false;
    }

    public boolean isOpen() {
        return open && shown();
    }

    /** Drawn in the last few frames (the tab stops drawing it when another tab is shown). */
    private boolean shown() {
        return System.currentTimeMillis() - lastDraw < 250;
    }

    /** Label colour helper, kept here so the picker looks the same wherever it is used. */
    public static Component label(String key) {
        return Component.translatable(key).withStyle(ChatFormatting.BOLD);
    }
}
