package com.krovex.client.gui.deck;

import com.krovex.client.features.ServerNotes;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.List;

/** The note for one server (from the server list's note button): a text box with Save, Clear and Cancel. */
public final class DeckServerNoteScreen extends Screen {
    private final Screen back;
    private final String address, name;
    private final DeckLine line = new DeckLine(ServerNotes.MAX);
    private final boolean had;

    private DeckServerNoteScreen(Screen back, String address, String name) {
        super(Text.literal("Server note"));
        this.back = back;
        this.address = address;
        this.name = name;
        String note = ServerNotes.get(address);
        line.set(note);
        had = !note.isEmpty();
    }

    public static void open(String address, String name) {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.setScreen(new DeckServerNoteScreen(mc.currentScreen, address, name));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xB0000000);
        DeckTheme.refresh();
        DeckGfx.begin(context, mouseX, mouseY);
        try {
            DeckHits.begin();
            float[] win = DeckGfx.window();
            float w = 520, iw = w - 56, h = 300;
            float x = win[0] + (win[2] - w) / 2, y = win[1] + (win[3] - h) / 2, ix = x + 28;
            DeckPauseKit.panel(x, y, w, h);
            DeckType.draw(Style.PV_TITLE, "Server note", ix, y + 38, DeckTheme.TEXT);
            String who = StreamerMode.place(name == null || name.isBlank() ? StreamerMode.address(address) : name);
            DeckType.draw(Style.LABEL, DeckPauseKit.fit(Style.LABEL, "Only you see it, in chat, when you join " + who + ".", iw),
                    ix, y + 62, DeckTheme.TEXT_2);

            // the box: the note wrapped over up to four lines, caret at the end
            float by = y + 84, bh = 112;
            DeckGfx.box(ix, by, iw, bh, 12, DeckControls.solid(DeckTheme.INPUT_BG), DeckTheme.SEARCH_BORDER_ACTIVE, 0);
            String text = line.text();
            if (text.isEmpty()) DeckType.draw(Style.NAV, "e.g. join with the PvP config, the shop is at spawn", ix + 14, by + 20, DeckTheme.SEARCH_PLACEHOLDER);
            List<String> rows = text.isEmpty() ? List.of("") : DeckType.wrap(Style.NAV, text, iw - 30);
            int first = Math.max(0, rows.size() - 4);
            float ly = by + 20;
            for (int i = first; i < rows.size(); i++, ly += 22) {
                String r = rows.get(i);
                if (line.all()) DeckGfx.box(ix + 12, ly - 10, DeckType.width(Style.NAV, r) + 4, 20, 3,
                        DeckControls.solid(DeckTheme.a(DeckTheme.palette().accent(), .35)), 0, 0);
                if (!r.isEmpty()) DeckType.draw(Style.NAV, r, ix + 14, ly, DeckTheme.TEXT);
            }
            if (DeckLine.caretOn()) {
                String last = rows.get(rows.size() - 1);
                float cx = ix + 15 + (last.isEmpty() ? 0 : DeckType.width(Style.NAV, last));
                DeckGfx.rect(cx, ly - 22 - 8, 1, 16, DeckTheme.TEXT);
            }
            DeckHits.add("note:box", ix, by, iw, bh, Cursor.IBEAM, () -> {});
            String count = text.codePointCount(0, text.length()) + " / " + ServerNotes.MAX;
            DeckType.drawRight(Style.KEY_HINT, count, ix + iw, by + bh + 14, DeckTheme.MUTED);
            DeckType.draw(Style.KEY_HINT, "In game: /knote <note>", ix, by + bh + 14, DeckTheme.MUTED);

            // buttons: Cancel | Clear | Save
            float bY = y + h - 62, bH = 40, g = 10, small = 110;
            button("note:cancel", "Cancel", ix, bY, small, bH, true, this::close);
            button("note:clear", "Clear", ix + small + g, bY, small, bH, had || !text.isEmpty(), () -> { line.set(""); save(); });
            DeckPauseKit.primary("note:save", "Save", ix + 2 * (small + g), bY, iw - 2 * (small + g), bH, true, this::save);
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    /** A quiet outline button (the Configs page look). */
    private static void button(String id, String label, float x, float y, float w, float h, boolean enabled, Runnable press) {
        boolean over = enabled && DeckHits.isTop(id);
        float r = DeckTheme.pill(h);
        if (!enabled) DeckGfx.pushAlpha(.45f);
        try {
            DeckGfx.box(x, y, w, h, r, DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                    over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
            DeckType.drawCentre(Style.BUTTON, label, x + w / 2, y + h / 2, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        } finally {
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? Cursor.HAND : Cursor.ARROW, enabled ? press : null);
    }

    private void save() {
        ServerNotes.set(address, line.text());
        close();
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) DeckHits.press();
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == 256) close();                                   // Esc
        else if (input.key() == 257 || input.key() == 335) save();         // Enter
        else line.key(input);
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (input.isValidChar()) line.type(input.asString());
        return true;
    }

    @Override public void close() { if (client != null) client.setScreen(back); }
    @Override public boolean shouldPause() { return false; }
}
