package com.krovex.client.gui;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxScreen;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.menu.Pages;
import com.krovex.client.gui.kx.menu.SkyCardsBridge;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.sky.SkyPreset;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * The quick popup (design/new-gui/Popup.dc.html): favourite module switches, the sky with previous / next, Open full
 * menu and Edit HUD. It is Krovex's own screen (not part of Custom menu). Behaviour unchanged: the menu key opens it when
 * "Quick popup" is on in Settings, the key again or Escape closes it back to the game.
 */
public final class QuickPopupScreen extends KxScreen {
    public QuickPopupScreen() {
        super(Text.literal("Krovex Client"), null);
        layoutHeight = 900f;
    }

    @Override public boolean shouldPause() { return false; }
    public void handleKrovexKeyPressedWhileOpen() { close(); }

    /** The new menu's look (gui.deck), made on first use; null while the classic style is chosen. */
    private com.krovex.client.gui.deck.DeckQuickPopup deck;

    /** True when Settings > Menu style is the new menu (anything but "classic", like KxMenuScreen.open). */
    private static boolean newStyle() { return !KxPrefs.STYLE_CLASSIC.equals(KxPrefs.get().menuStyle); }

    private com.krovex.client.gui.deck.DeckQuickPopup deck() {
        if (deck == null) deck = new com.krovex.client.gui.deck.DeckQuickPopup(this, QuickPopupScreen::stepSky);
        return deck;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (newStyle()) return deck().mouseClicked(click.button());
        return super.mouseClicked(click, doubled);
    }

    @Override
    protected void ui() {
        if (newStyle()) { deck().ui(); return; }
        float W = Kx.W, H = Kx.H, t = age();
        Kx.blob(W / 2, H / 2 - 40, 420, 90, 0x59E879F9);
        Kx.rect(0, 0, W, H, 0, 0x4D0A021E);
        float pw = 580, px = (W - pw) / 2, pad = 24, w = pw - 2 * pad;
        float ph = pad + 42 + 16 + (24 + 2 * 60 + 10) + 16 + 108 + 16 + 52 + 16 + 18 + pad;
        float py = Math.max(20, Math.min(170, (H - ph) / 2));
        Kx.enter(t, .45f, 0, .94f, px + pw / 2, py + ph / 2);
        Kx.glass(px, py, pw, ph, 34, Kx.grad(160, 0x9928125A, 0xAD160934));
        Kx.gloss(px, py, pw, ph, 34);
        float x = px + pad, y = py + pad;
        // header: K tile, KROVEX, Quick popup, R-SHIFT
        Kx.shadow(x, y, 42, 42, 16, 8, 20, 0x997C3AED);
        Kx.rect(x, y, 42, 42, 16, Kx.gradStops(145, new int[] {0xFFC4B5FD, 0xFF7C3AED, 0xFF5B21B6}, new double[] {0, .6, 1}));
        Kx.gloss(x, y, 42, 42, 16);
        Kx.textC("K", x + 21, y + 21 - 11, 20, 700, 0xFFFFFFFF, Kx.Font.HEAD);
        Kx.head("KROVEX", x + 54, y + 2, 17, 700, 0xFFFFFFFF);
        Kx.text("Quick popup", x + 54, y + 25, 13, 500, 0xFFD6CCF7);
        String key = KrovexClientMod.KROVEX_MENU_KEY.getBoundKeyLocalizedText().getString().toUpperCase(java.util.Locale.ROOT);
        Kx.chip(key, x + w - Kx.chipW(key, 11), y + 10);
        y += 42 + 16;

        // favourites (starred modules; the first ones that are on when nothing is starred)
        Kx.head("Favourites", x, y, 14, 500, 0xFFFFFFFF);
        y += 24;
        var store = KrovexClientMod.moduleStateStore();
        List<ModuleDefinition> favs = new ArrayList<>();
        for (ModuleDefinition d : ModuleRegistry.all()) if (store.stateFor(d.id()).favorite() && favs.size() < 4) favs.add(d);
        float cw = (w - 10) / 2;
        if (favs.isEmpty()) {
            Kx.outline(x, y, w, 2 * 60 + 10, 16, 1, 0x59FFFFFF);
            Kx.textC("No favourites yet. Star a module in Modules and it shows up here.", x + w / 2, y + 65 - 9, 14, 500, 0xFFD6CCF7, Kx.Font.BODY);
        }
        for (int i = 0; i < favs.size(); i++) {
            ModuleDefinition d = favs.get(i);
            float cx = x + (i % 2) * (cw + 10), cy = y + (i / 2) * 70;
            Kx.glass(cx, cy, cw, 60, 16);
            Kx.text(Kx.fit(d.displayName(), cw - 100, 15, 800), cx + 14, cy + 12, 15, 800, 0xFFFFFFFF);
            Kx.text(Pages.keyName(d.id()), cx + 14, cy + 33, 12, 500, 0xFFD6CCF7);
            boolean on = store.stateFor(d.id()).enabled();
            boolean nv = Kx.toggle("pop-fav-" + d.id(), cx + cw - 14 - 56, cy + 8, on);
            if (nv != on) Pages.setModule(d.id(), nv);
        }
        y += 2 * 60 + 10 + 16;

        // sky
        Kx.glass(x, y, w, 108, 20);
        var skies = KrovexClientMod.skyPresetStore();
        SkyPreset active = skies == null || !skies.enabled() ? null : skies.active();
        SkyCardsBridge.picture(active, x + 12, y + 12, 150, 84, 14);   // a picture of the sky: never themed
        Kx.outline(x + 12, y + 12, 150, 84, 14, 1, 0x4DFFFFFF);
        Kx.text("Sky", x + 12 + 150 + 14, y + 34, 13, 500, 0xFFD6CCF7);
        Kx.text(Kx.fit(active == null || active.isVanilla() ? "Vanilla (off)" : active.name(), w - 150 - 14 - 130, 16, 800), x + 12 + 150 + 14, y + 52, 16, 800, 0xFFFFFFFF);
        if (Kx.pill("pop-sky-prev", "‹", x + w - 12 - 44 - 8 - 44, y + 32, 44, 44, Kx.Pill.GLASS, 16, skies != null)) stepSky(-1);
        if (Kx.pill("pop-sky-next", "›", x + w - 12 - 44, y + 32, 44, 44, Kx.Pill.GLASS, 16, skies != null)) stepSky(1);
        y += 108 + 16;

        float bw = (w - 10) * 2 / 3;
        if (Kx.pill("pop-full", "Open full menu", x, y, bw, 52, Kx.Pill.PRIMARY, 16, true)) client.setScreen(KxMenuScreen.open(this));
        if (Kx.pill("pop-hud", "Edit HUD", x + bw + 10, y, w - bw - 10, 52, Kx.Pill.GLASS, 16, true)) client.setScreen(KxMenuScreen.open(this, "HUD Editor"));
        y += 52 + 16;
        Kx.textC(com.krovex.client.gui.deck.DeckQuickPopup.HINT, x + w / 2, y, 13, 500, 0xFFD6CCF7, Kx.Font.BODY);
        Kx.endEnter();
    }

    /** Previous / next sky preset (Vanilla counts as one step: the sky turned off). */
    private static void stepSky(int dir) {
        var store = KrovexClientMod.skyPresetStore();
        if (store == null) return;
        List<SkyPreset> all = new ArrayList<>();
        for (SkyPreset p : store.all()) if (!p.isVanilla()) all.add(p);
        if (all.isEmpty()) return;
        int i = store.enabled() && store.active() != null ? all.indexOf(store.active()) : -1;   // -1 = vanilla
        int n = Math.floorMod(i + 1 + dir, all.size() + 1) - 1;
        if (n < 0) store.setEnabled(false);
        else { store.setActive(all.get(n).id()); store.setEnabled(true); }
        store.save();
    }

    @Override
    protected void drawBackdrop(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) {
        if (client != null && client.world != null) {
            if (!KxPrefs.get().reduceBlur) context.applyBlur();
        } else super.drawBackdrop(context, mouseX, mouseY, delta);
    }
}
