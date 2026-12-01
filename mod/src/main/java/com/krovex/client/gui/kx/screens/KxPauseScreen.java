package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

import java.util.ArrayList;
import java.util.List;

/**
 * Krovex pause screen (design/new-gui/Pause.dc.html). It IS vanilla's GameMenuScreen: every vanilla button (and the ones
 * other mods add, e.g. Mod Menu's "Mods", server dialogs, Player Reporting) is shown in the design's grid and pressed
 * through vanilla, so Back to Game, Options (returns here), Open to LAN and Save and Quit behave exactly like vanilla.
 */
public final class KxPauseScreen extends GameMenuScreen implements KxSwap.Custom {
    private final long openedAt = System.nanoTime();

    public KxPauseScreen() { super(true); }

    @Override public Screen vanilla() { return new GameMenuScreen(true); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (!KxPrefs.get().reduceBlur) context.applyBlur();
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private static String label(ClickableWidget w) { return w.getMessage().getString(); }

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f, W = Kx.W, H = Kx.H;
        if (KxPrefs.get().reduceBlur) Kx.rect(0, 0, W, H, 0, Kx.BG);
        Kx.blob(W / 2, H / 2 - 40, 420, 90, 0x59E879F9);
        Kx.rect(0, 0, W, H, 0, 0xB8080218);
        Kx.enter(t, .5f, 12, .97f, W / 2, 64);
        com.krovex.client.gui.kx.KxBigText.drawCentered("GAME PAUSED", W / 2, 56, 15, .4f, false, 0xFFE6DEFB);
        Kx.endEnter();

        // ---- sort vanilla's buttons into the design's order
        List<ClickableWidget> all = new ArrayList<>();
        for (ClickableWidget w : KxHost.widgets(this)) if (w instanceof PressableWidget && w.visible) all.add(w);
        ClickableWidget back = KxHost.find(all, "menu.returnToGame");
        ClickableWidget exit = KxHost.find(all, "menu.returnToMenu");
        if (exit == null) exit = KxHost.find(all, "menu.disconnect");
        List<ClickableWidget> top = new ArrayList<>(), rest = new ArrayList<>();
        for (String k : new String[] {"gui.advancements", "gui.stats", "menu.options", "menu.shareToLan", "menu.playerReporting"}) {
            ClickableWidget w = KxHost.find(all, k);
            if (w != null) top.add(w);
        }
        for (ClickableWidget w : all) if (w != back && w != exit && !top.contains(w)) rest.add(w);
        rest.sort((a, b) -> Integer.compare(order(a), order(b)));

        float px = 490 + KxHost.ox(), pw = 460, pad = 22, gap = 10, bh = 50, cw = (pw - 2 * pad - gap) / 2;
        int topRows = (top.size() + 1) / 2, restRows = (rest.size() + 1) / 2;
        float ph = pad + 88 + 12 + (bh + gap) * (1 + topRows + 1 + restRows) - gap + 12 + bh + pad;
        float py = Math.min(110, Math.max(80, (H - ph) / 2));
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        // player card
        Kx.glass(x, y, w, 88, 20);
        Kx.rect(x + 12 - 1, y + 12 - 1, 66, 66, 14, 0x66FFFFFF);
        KxAccount.face(x + 12, y + 12, 64);
        Kx.head(Kx.fit(KxAccount.name(), w - 110, 17, 500), x + 12 + 64 + 14, y + 22, 17, 500, 0xFFFFFFFF);
        Kx.text(Kx.fit(place(), w - 110, 13, 500), x + 12 + 64 + 14, y + 50, 13, 500, 0xFFD6CCF7);
        y += 88 + 12;
        // grid
        if (back != null && KxHost.btn("pause-back", label(back), x, y, w, bh, true, KxHost.active(back))) KxHost.press(back);
        y += bh + gap;
        y = pairs("pause-top-", top, x, y, cw, bh, gap);
        if (KxHost.btn("pause-krovex", "Krovex Menu", x, y, w, bh, false, true)) KxHost.later(() -> client.setScreen(new KxMenuScreen(this)));
        Kx.chip("R-SHIFT", x + w / 2 + Kx.textW("Krovex Menu", 14, 700) / 2 + 10, y + bh / 2 - 11);
        y += bh + gap;
        y = pairs("pause-rest-", rest, x, y, cw, bh, gap);
        y += 12 - gap;
        if (exit != null) {
            boolean on = KxHost.active(exit), over = on && Kx.hover("pause-exit", x, y, w, bh);
            float hv = Kx.fade("pause-exit#h", over, .15f);
            Kx.pushAlpha(on ? 1 : .5f);
            Kx.box(x, y, w, bh, 16, Kx.solid(0xFF1A0B3D), 1, 0x40FFFFFF);
            if (hv > 0) Kx.rect(x, y, w, bh, 16, (Math.round(hv * 0x1E) << 24) | 0xFFFFFF);
            Kx.textC(label(exit), x + w / 2, y + bh / 2 - 9, 15, 700, 0xFFFFFFFF, Kx.Font.BODY);
            Kx.popAlpha();
            if (on && Kx.area("pause-exit", x, y, w, bh)) KxHost.press(exit);
        }
        Kx.endEnter();
        String hint = "ESC to resume · RIGHT SHIFT for the Krovex menu";
        Kx.chip(hint, W / 2 - Kx.chipW(hint, 12) / 2, H - 40 - 26, Kx.CHIP, 12);
        KxCorner.draw(this);
    }

    /** Design order for the lower buttons: Mods, Report Bugs, Give Feedback, then anything else. */
    private static int order(ClickableWidget w) {
        List<String> k = KxHost.keys(w.getMessage());
        String s = w.getMessage().getString().toLowerCase(java.util.Locale.ROOT);
        if (s.equals("mods") || k.stream().anyMatch(x -> x.startsWith("modmenu"))) return 0;
        if (k.contains("menu.reportBugs")) return 1;
        if (k.contains("menu.sendFeedback") || k.contains("menu.feedback")) return 2;
        return 3;
    }

    /** Lays buttons out two per row; a lone last button spans both columns. */
    private float pairs(String id, List<ClickableWidget> ws, float x, float y, float cw, float bh, float gap) {
        for (int i = 0; i < ws.size(); i++) {
            ClickableWidget b = ws.get(i);
            boolean span = i == ws.size() - 1 && i % 2 == 0;
            float bx = i % 2 == 0 ? x : x + cw + gap, bw = span ? cw * 2 + gap : cw;
            if (KxHost.btn(id + i, label(b), bx, y, bw, bh, false, KxHost.active(b))) KxHost.press(b);
            if (i % 2 == 1 || span) y += bh + gap;
        }
        return y;
    }

    /** World name in singleplayer, server name in multiplayer. */
    private String place() {
        if (client.getServer() != null) return client.getServer().getSaveProperties().getLevelName();
        if (client.getCurrentServerEntry() != null) return client.getCurrentServerEntry().name;
        return "";
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) { return KxHost.key(input, this::close); }
}
