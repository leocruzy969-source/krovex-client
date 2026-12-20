package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.LanguageOptionsScreen;
import net.minecraft.client.gui.widget.AlwaysSelectedEntryListWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.resource.language.LanguageManager;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Krovex Language screen (design/fix-mockups/Language.dc.html). It IS vanilla's LanguageOptionsScreen: the same list,
 * selection and Done (which applies the language like vanilla), the Font Settings button (vanilla keeps "Force Unicode
 * Font" there) and the accuracy warning. Same parent = BACK RULE.
 */
public final class KxLanguageScreen extends LanguageOptionsScreen implements KxSwap.Custom {
    private final Screen back;
    private final GameOptions opts;
    private final LanguageManager langs;
    private final long openedAt = System.nanoTime();
    private String search = "";
    private Object lastClicked;
    private long lastClickAt;

    public KxLanguageScreen(Screen parent, GameOptions options, LanguageManager languages) {
        super(parent, options, languages);
        back = parent;
        opts = options;
        langs = languages;
    }

    @Override public Screen vanilla() { return new LanguageOptionsScreen(back, opts, langs); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client.world != null && !com.krovex.client.gui.kx.KxPrefs.get().reduceBlur) context.applyBlur();
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        if (client.world != null) { Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xCC12072B); Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9); }
        else KxHost.background(.45f);
        float[] pr = KxHost.fitPanel(760, 732);
        float px = pr[0], py = pr[1], pw = pr[2], ph = pr[3], pad = 26;   // recentred / shrunk at every Menu size
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        KxHost.title(getTitle().getString(), "Pick the game language", x, y);
        List<ClickableWidget> ws = KxVideoScreen.deep(this);
        ClickableWidget done = KxHost.find(ws, "gui.done");
        if (KxHost.btn("lang-done", "Done", x + w - 140, y + 4, 140, 46, true, KxHost.active(done))) KxHost.press(done);
        y += 54 + 14;
        search = Kx.field("lang-search", search, "Search languages", x, y, w, 46, 16, null, 40);
        y += 46 + 14;

        AlwaysSelectedEntryListWidget list = KxHost.field(this, AlwaysSelectedEntryListWidget.class);
        ClickableWidget font = KxHost.find(ws, "options.font");
        float footH = 58 + 8 + 20, listH = py + ph - pad - footH - 14 - y;
        List<Object[]> rows = new ArrayList<>();
        if (list != null) {
            String q = search.trim().toLowerCase(Locale.ROOT);
            for (Object e : list.children()) {
                Text name = KxHost.field(e, Text.class);
                String n = name == null ? "?" : name.getString();
                if (q.isEmpty() || n.toLowerCase(Locale.ROOT).contains(q)) rows.add(new Object[] {e, n});
            }
        }
        Object selected = list == null ? null : list.getSelectedOrNull();
        float off = Kx.beginScroll("lang-list", x, y, w, listH, rows.size() * 54f);
        float rowW = rows.size() * 54f > listH ? w - 8 : w;   // room for the scrollbar only when the list scrolls
        for (int i = 0; i < rows.size(); i++) {
            Object e = rows.get(i)[0];
            String n = (String) rows.get(i)[1];
            float ry = y + i * 54 - off;
            if (ry + 46 < y || ry > y + listH) continue;
            String id = "lang-" + i + n;
            boolean sel = e == selected, over = Kx.hover(id, x, ry, rowW, 46);
            Kx.glass(x, ry, rowW, 46, 14);
            if (Kx.fade(id + "#h", over, .15f) > 0 && !sel) Kx.rect(x, ry, rowW, 46, 14, 0x14FFFFFF);
            if (sel) { Kx.shadow(x, ry, rowW, 46, 14, 0, 14, 0x8CA78BFA); Kx.outline(x, ry, rowW, 46, 14, 1, 0xFFC4B5FD); }
            // language names are in their own script: Minecraft's font covers them (KrovexFontRegistry falls back by itself)
            Kx.textFit(n, x + 14, ry + 14, rowW - 28 - (sel ? 90 : 0), 14, 700, 0xFFFFFFFF, false);
            if (sel) Kx.chip("Selected", x + rowW - 14 - Kx.chipW("Selected", 11), ry + 12);
            if (Kx.area(id, x, ry, rowW, 46)) {
                long now = System.currentTimeMillis();
                boolean dbl = e == lastClicked && now - lastClickAt < 350;
                lastClicked = e;
                lastClickAt = now;
                list.setSelected((AlwaysSelectedEntryListWidget.Entry) e);
                if (dbl) KxHost.press(done);
            }
        }
        Kx.endScroll();
        float fy = py + ph - pad - footH;
        if (font != null) {
            Kx.glass(x, fy, w, 58, 16);
            Kx.text("Font Settings", x + 16, fy + 10, 14, 800, 0xFFFFFFFF);
            Kx.textFit("Force Unicode Font and other font options", x + 16, fy + 32, w - 190, 12, 500, 0xFFD6CCF7, false);
            if (KxHost.btn("lang-font", "Open", x + w - 12 - 130, fy + 8, 130, 42, false, KxHost.active(font))) KxHost.press(font);
        }
        Kx.textFit(Text.translatable("options.languageAccuracyWarning").getString(), x, fy + 58 + 10, w, 12, 500, 0xFFD6CCF7, false);
        Kx.endEnter();
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) { return KxHost.key(input, this::close); }
}
