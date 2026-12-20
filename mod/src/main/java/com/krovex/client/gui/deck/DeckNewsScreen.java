package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.screens.KxUpdateScreen;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** "What's new" (More tab): the change log bundled in the mod, as a scrolling list in the new menu's look. */
final class DeckNewsScreen extends Screen {
    private static final String[][] SECTIONS = {{"new", "NEW"}, {"improved", "IMPROVED"}, {"fixed", "FIXED"}};
    private final Screen back;
    private float scroll, max;

    /** One drawn text of the list: x from the list's left edge, y from its top. */
    private record Row(Style style, String text, float x, float y, int argb) { }
    private final List<Row> rows = new ArrayList<>();
    private Map<String, Object> laidOutLog;      // the log and width the rows were made for
    private float laidOutWidth, rowsHeight;
    private String header = "";

    DeckNewsScreen(Screen back) {
        super(Text.literal("What's new"));
        this.back = back;
    }

    /** Wraps the change log into rows; only again when the width changes (or the log could be read after all). */
    private void layout(Map<String, Object> log, float iw) {
        if (log == laidOutLog && iw == laidOutWidth) return;
        laidOutLog = log;
        laidOutWidth = iw;
        header = ("Krovex " + KxUpdateScreen.label() + "  " + (log.get("date") instanceof String d ? d : "")).trim();
        rows.clear();
        float cy = 0;
        for (String[] s : SECTIONS) {
            if (!(log.get(s[0]) instanceof List<?> items) || items.isEmpty()) continue;
            rows.add(new Row(Style.EYEBROW, s[1], 0, cy + 8, 0x99FFFFFF));
            cy += 30;
            for (Object item : items) {
                rows.add(new Row(Style.DESC, "\u2022", 2, cy, 0xFFFFFFFF));
                for (String line : DeckType.wrap(Style.DESC, String.valueOf(item), iw - 24)) {
                    rows.add(new Row(Style.DESC, line, 18, cy, 0xFFFFFFFF));
                    cy += 20;
                }
                cy += 6;
            }
            cy += 12;
        }
        rowsHeight = cy;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xB0000000);
        DeckTheme.refresh();
        DeckGfx.begin(context, mouseX, mouseY);
        try {
            DeckHits.begin();
            float[] win = DeckGfx.window();
            float w = Math.min(640, win[2] - 40), h = Math.min(620, win[3] - 40);
            float x = win[0] + (win[2] - w) / 2, y = win[1] + (win[3] - h) / 2;
            DeckPauseKit.panel(x, y, w, h);
            float ix = x + 28, iw = w - 56;
            DeckType.draw(Style.HEADING, "What's new", ix, y + 40, 0xFFFFFFFF);
            layout(KxUpdateScreen.changelog(), iw);
            DeckType.draw(Style.LABEL, header, ix, y + 72, 0xB3FFFFFF);
            float top = y + 94, view = h - 94 - 80;
            float cy = top + 10 - scroll;
            DeckGfx.clip(ix, top, iw, view);
            try {
                for (Row r : rows) DeckType.draw(r.style(), r.text(), ix + r.x(), cy + r.y(), r.argb());
            } finally {
                DeckGfx.unclip();
            }
            max = Math.max(0, 10 + rowsHeight - view);
            scroll = Math.min(scroll, max);
            DeckPauseKit.primary("news:done", "Done", ix, y + h - 62, iw, 40, true, this::close);
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) DeckHits.press();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll = (float) Math.clamp(scroll - vertical * 40, 0, max);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == 256) close();
        return true;
    }

    @Override public void close() { if (client != null) client.setScreen(back); }
    @Override public boolean shouldPause() { return false; }
}
