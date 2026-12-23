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

    public KxPauseScreen() { super(true); com.krovex.client.gui.kx.screens.pause.PauseStyle.close(); }

    /** True while the Krovex pause screen is the open screen (other mods that decorate the pause screen skip it). */
    public static boolean showing() {
        Screen now = net.minecraft.client.MinecraftClient.getInstance().currentScreen;
        if (now instanceof KxSocialScreen s) now = s.title();      // Social over it: it is still drawn
        return now instanceof KxPauseScreen && KxPrefs.get().customMenu;
    }

    /** Is this a pause menu, the Krovex one or Minecraft's own (not the F3+Esc pause without a menu)? */
    public static boolean pauseMenu(Screen s) {
        return s instanceof KxPauseScreen || s != null && s.getClass() == GameMenuScreen.class && ((GameMenuScreen) s).shouldShowMenu();
    }

    /** Closes the More popup: something else opens over this screen. */
    void closePopup() { if (newLook != null && newLook.moreOpen()) newLook.escape(); }

    private float angle = 25f, lastMx;
    private static final boolean OTHER_PAUSE_MOD = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("essential");

    @Override public Screen vanilla() { return new GameMenuScreen(true); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // the Dock blurs by itself: its landscape has to be drawn first
        if (!com.krovex.client.gui.kx.screens.pause.PauseDock.enabled() && !KxPrefs.get().reduceBlur && !com.krovex.client.gui.kx.screens.pause.PauseNew.spotlight()) applyBlur(context);   // Screen.applyBlur: blur mods (MidnightDust "Blur") hook this, not DrawContext.applyBlur
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private static String label(ClickableWidget w) { return w.getMessage().getString(); }

    /** The deck look in use (New and Spotlight = PauseNew, Dock = PauseDock); null until first drawn. */
    private com.krovex.client.gui.kx.screens.pause.PauseLook newLook;

    private boolean leaving;

    private void ui() {
        boolean vanilla = com.krovex.client.gui.kx.screens.pause.PauseStyle.vanilla();
        // the look can change in Settings while this screen is underneath: the camera only stays out for Spotlight, and
        // "Vanilla" (or Krovex screens turned off) shows Minecraft's own pause screen now
        if (vanilla || !com.krovex.client.gui.kx.screens.pause.PauseNew.spotlight()) com.krovex.client.features.PauseCam.letGo();
        if (vanilla) {
            if (!leaving) client.send(() -> { leaving = false; if (client.currentScreen == this) client.setScreen(new GameMenuScreen(true)); });
            leaving = true;
            return;
        }
        float t = (System.nanoTime() - openedAt) / 1e9f, W = Kx.W, H = Kx.H;
        if (com.krovex.client.gui.kx.screens.pause.PauseNew.enabled()) {
            // the look can change while the screen is open (corner switch, Settings)
            boolean dock = com.krovex.client.gui.kx.screens.pause.PauseDock.enabled();
            if (newLook == null || dock != newLook instanceof com.krovex.client.gui.kx.screens.pause.PauseDock)
                newLook = dock ? new com.krovex.client.gui.kx.screens.pause.PauseDock(this, () -> applyBlur(Kx.c)) : new com.krovex.client.gui.kx.screens.pause.PauseNew(this);
            newLook.ui(t);
            return;
        }
        if (KxPrefs.get().reduceBlur) Kx.rect(0, 0, W, H, 0, Kx.BG);
        Kx.blob(W / 2, H / 2 - 40, 420, 90, 0x59E879F9);
        Kx.rect(0, 0, W, H, 0, 0xB8080218);
        Kx.enter(t, .5f, 12, .97f, W / 2, 64);
        com.krovex.client.gui.kx.KxBigText.drawCentered("GAME PAUSED", W / 2, 56, 15, .4f, false, 0xFFE6DEFB);
        Kx.endEnter();

        // ---- sort vanilla's buttons into the design's order
        List<ClickableWidget> all = new ArrayList<>();
        for (ClickableWidget w : KxHost.widgets(this)) {
            if (!(w instanceof PressableWidget) || !w.visible) continue;
            // other mods' placeholder proxies (Essential: "<essential_social>" ...) are not real buttons
            if (w.getMessage().getString().matches("<[A-Za-z0-9_.:-]+>")) continue;
            all.add(w);
        }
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

        // PauseWithSkin.dc.html: skin card (300) | menu card (460) | "Other mods" note (300, only when such a mod is loaded)
        float pw = 460, pad = 22, gap = 10, bh = 50, cw = (pw - 2 * pad - gap) / 2;
        float total = 300 + 40 + pw + (OTHER_PAUSE_MOD ? 40 + 300 : 0);
        float sx = (W - total) / 2, px = sx + 300 + 40;
        int topRows = (top.size() + 1) / 2, restRows = (rest.size() + 1) / 2;
        float ph = pad + 66 + 12 + (bh + gap) * (1 + topRows + 1 + restRows) - gap + 12 + bh + pad;
        float py = Math.min(130, Math.max(80, (H - ph) / 2));
        skinCard(sx, py, 300, Math.max(ph, 520), t);
        if (OTHER_PAUSE_MOD) otherMods(px + pw + 40, py, t);
        Kx.enter(t - .07f, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        // player card: name, world and game mode, FPS chip
        Kx.glass(x, y, w, 66, 20);
        String fps = client.getCurrentFps() + " FPS";
        float fw = Kx.chipW(fps, 11);
        Kx.head(Kx.fit(KxAccount.name(), w - 32 - fw - 12, 17, 500), x + 16, y + 13, 17, 500, 0xFFFFFFFF);
        Kx.text(Kx.fit(place(), w - 32 - fw - 12, 13, 500), x + 16, y + 40, 13, 500, 0xFFD6CCF7);
        Kx.chip(fps, x + w - 16 - fw, y + 66 / 2f - 11);
        y += 66 + 12;
        // grid
        if (back != null && KxHost.btn("pause-back", label(back), x, y, w, bh, true, KxHost.active(back))) KxHost.press(back);
        y += bh + gap;
        y = pairs("pause-top-", top, x, y, cw, bh, gap);
        if (KxHost.btn("pause-krovex", "", x, y, w, bh, false, true)) KxHost.later(() -> client.setScreen(KxMenuScreen.open(this)));
        {   // label and key chip centred together
            String key = com.krovex.client.gui.kx.KxBind.menuChip();
            float ts = Kx.sz(14), lw = Kx.textW("Krovex Menu", ts, 700), gx = x + (w - lw - 10 - Kx.chipW(key, 11)) / 2;
            Kx.textBox("Krovex Menu", gx, y + (bh - ts) / 2, ts, 700, 0xFFFFFFFF);
            Kx.chip(key, gx + lw + 10, y + (bh - (Kx.sz(11) + 10)) / 2);
        }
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
        String menuKey = com.krovex.client.gui.kx.KxBind.menuKey().toUpperCase(java.util.Locale.ROOT);
        String hint = menuKey.isEmpty() ? "ESC to resume" : "ESC to resume · " + menuKey + " for the Krovex menu";
        Kx.chip(hint, W / 2 - Kx.chipW(hint, 12) / 2, H - 40 - 26, Kx.CHIP, 12);
        com.krovex.client.gui.kx.screens.title.TitleStyle.social(this);
        com.krovex.client.gui.kx.screens.pause.PauseStyle.draw();   // replaces the Custom menu corner switch here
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

    /** World name (singleplayer) or server name, then the game mode: "New World · Survival". */
    private String place() {
        String where = "";
        if (client.getServer() != null) where = client.getServer().getSaveProperties().getLevelName();
        else if (client.getCurrentServerEntry() != null) where = com.krovex.client.features.StreamerMode.place(client.getCurrentServerEntry().name);
        String mode = "";
        if (client.interactionManager != null && client.interactionManager.getCurrentGameMode() != null) {
            String n = client.interactionManager.getCurrentGameMode().getId();
            mode = n.isEmpty() ? "" : Character.toUpperCase(n.charAt(0)) + n.substring(1);
        }
        return where.isEmpty() ? mode : mode.isEmpty() ? where : where + " \u00B7 " + mode;
    }

    /** The tall glass card with the player's own skin (drag to turn), name and Singleplayer / Multiplayer chip. */
    private void skinCard(float x, float y, float w, float h, float t) {
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + h / 2);
        KxHost.panel(x, y, w, h);
        String name = KxAccount.name();
        String mode = client.isInSingleplayer() ? "Singleplayer" : "Multiplayer";
        float nw = Kx.chipW(name, 13), mw = Kx.chipW(mode, 11);
        float cx0 = x + (w - nw - 8 - mw) / 2;
        Kx.chip(Kx.fit(name, w - 60 - mw, 13, 700), cx0, y + 22, Kx.CHIP, 13);
        Kx.chip(mode, cx0 + nw + 8, y + 24, 0x3334D399, 11);
        float ay = y + 22 + 30 + 8, ah = h - (ay - y) - 22 - 20 - 8;
        Kx.blob(x + w / 2, ay + ah / 2, 240, 70, 0x66A78BFA);
        // drag to turn
        String id = "pause-skin";
        Kx.hover(id, x, ay, w, ah);
        Kx.clicked(id, x, ay, w, ah);
        if (Kx.dragging(id)) angle += (Kx.mx - lastMx) * .9f;
        lastMx = Kx.mx;
        var skin = client.player != null ? client.player.getSkin() : KxAccount.skin();
        float mh = Math.min(ah - 10, 420), mwid = mh * .5f;
        KxAccount.drawModel(skin, x + (w - mwid) / 2, ay + (ah - mh) / 2, mwid, mh, angle);
        Kx.textC("Drag to turn your skin", x + w / 2, y + h - 22 - 14, 12, 500, 0xFFD6CCF7, Kx.Font.BODY);
        Kx.endEnter();
    }

    /** The design's note card: another mod's pause skin / side panel is not drawn on this screen. */
    private void otherMods(float x, float y, float t) {
        float w = 300, pad = 18;
        String body = "With the custom menu on, a skin or side panel from another mod (like Essential) is not drawn here. "
                + "Krovex shows your skin on the left instead. Pick \"Pause: Vanilla\" in the bottom-right corner and the other mod's own screen comes back.";
        var lines = Kx.wrap(body, w - 2 * pad, 12, 500);
        float h = pad + 18 + 10 + lines.size() * 18 + pad;
        Kx.enter(t - .14f, .5f, 12, .97f, x + w / 2, y + h / 2);
        Kx.glass(x, y, w, h, 26, Kx.grad(160, 0x477C3AED, 0x8028125A));
        Kx.text("Other mods", x + pad, y + pad, 14, 800, 0xFFFFFFFF);
        Kx.para(body, x + pad, y + pad + 18 + 10, w - 2 * pad, 12, 500, 0xFFD6CCF7, 1.5f);
        Kx.endEnter();
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (KxSocialScreen.justLeft()) return true;
        // the "Pause:" drop-down sits above both looks. With its list open, a press outside only closes it (no button
        // under it fires, and the list is never left open behind a sub-screen); a press on it goes to Kx, unless the new
        // look's More popup is open (the deck closes that first)
        if (click.button() == 0) {
            boolean onPicker = com.krovex.client.gui.kx.screens.pause.PauseStyle.coversGui(click.x(), click.y());
            if (com.krovex.client.gui.kx.screens.pause.PauseStyle.isOpen() && !onPicker) {
                com.krovex.client.gui.kx.screens.pause.PauseStyle.close();
                return true;
            }
            boolean more = newLook != null && com.krovex.client.gui.kx.screens.pause.PauseNew.enabled() && newLook.moreOpen();
            if (onPicker && !more) return KxHost.click(click);
        }
        // the new look is deck drawing: its buttons answer through DeckHits; a press on no deck part goes on to Kx
        // (model drag, corner switch)
        if (click.button() == 0 && newLook != null && com.krovex.client.gui.kx.screens.pause.PauseNew.enabled()
                && !Kx.confirmOpen() && newLook.mouseClicked()) return true;
        return KxHost.click(click);
    }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }
    @Override public boolean keyPressed(KeyInput input) {
        if (input.key() == 256 && KxSocialScreen.justLeft()) return true;
        return KxHost.key(input, () -> {
            if (com.krovex.client.gui.kx.screens.pause.PauseStyle.isOpen()) { com.krovex.client.gui.kx.screens.pause.PauseStyle.close(); return; }
            // the new look closes its More popup first
            if (newLook != null && com.krovex.client.gui.kx.screens.pause.PauseNew.enabled() && newLook.escape()) return;
            close();
        });
    }
}
