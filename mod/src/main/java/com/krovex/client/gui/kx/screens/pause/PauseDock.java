package com.krovex.client.gui.kx.screens.pause;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHeads;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckPauseKit;
import com.krovex.client.gui.deck.DeckSocial;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.deck.DeckType;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.KxHost;
import com.krovex.client.gui.kx.screens.KxSceneLook;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.KxUpdateScreen;
import com.krovex.client.gui.kx.screens.pause.PauseNew.Pic;
import com.krovex.client.gui.kx.screens.title.SceneEditor;
import com.krovex.client.gui.kx.screens.title.SceneRenderer;
import com.krovex.client.gui.kx.screens.title.SceneTitle;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import com.krovex.client.music.SpotifyTrack;
import com.krovex.client.stats.KxStats;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.entity.player.SkinTextures;

import java.util.ArrayList;
import java.util.List;

/**
 * The "Dock" look of the pause and the title screen (design/pause-4/2-dock.png): the Scene landscape (or your world),
 * blurred, behind your waist-up player with the cosmetics you wear, the world name on the left, the song, FPS and your
 * session on the right, and every button in one bar at the bottom. Top right, as on every title: the look switch,
 * Social, Skins and Customize (the Scene editor; these three on the title only) and the player card with the account switcher.
 * All colours are the menu theme's (DeckTheme), so it follows every theme. Like PauseNew, each entry presses the REAL
 * vanilla button through KxHost; buttons that do not exist are left out and everything else sits in the More popup.
 *
 * <p>{@link #collect} reads the game, {@link #layout} places everything (design px, from the window size), then three
 * deck passes draw it: {@link #back} (darkening), the 3D model, {@link #front} (text, pills, dock), {@link #popup}.
 */
public final class PauseDock implements PauseLook {
    private final Screen screen;
    private boolean moreOpen;
    private long moreAt;

    /** {@code blur} = the screen's own applyBlur (blur mods hook that one). The title screen = the same look with its buttons. */
    public PauseDock(Screen screen, Runnable blur) {
        this.screen = screen;
        this.blur = blur;
        title = screen instanceof KxTitleScreen t ? t : null;
        if (title == null && enabled()) SceneRenderer.refreshPacks();
    }

    private final KxTitleScreen title;         // null = the pause screen
    private final Runnable blur;
    private boolean editor;

    /** The Scene editor is open (on the title the same flag as the Scene title's: Settings > Edit scene sets it). */
    private boolean editing() { return title != null ? SceneTitle.editorOpen : editor; }
    private void editing(boolean on) {
        if (title != null) SceneTitle.editorOpen = on; else editor = on;
        if (on) { moreOpen = false; TitleStyle.closePicker(); PauseStyle.close(); }
    }

    public static boolean enabled() { return KxPrefs.STYLE_DOCK.equals(KxPrefs.get().pauseStyle); }

    @Override public boolean moreOpen() { return moreOpen; }

    @Override public boolean escape() {
        if (moreOpen) { moreOpen = false; return true; }
        if (title == null && editor) { editor = false; return true; }
        return false;
    }

    // ------------------------------------------------------------------ icons (24 x 24 stroke paths)

    private static final String I_OPTIONS = "M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0a2 2 0 0 0-4 0M7 17a2 2 0 1 0 4 0a2 2 0 0 0-4 0";
    private static final String I_MODULES = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z";
    private static final String I_STAR = "M12 3l2.7 5.6 6.1.8-4.5 4.2 1.1 6.1L12 16.8l-5.4 2.9 1.1-6.1L3.2 9.4l6.1-.8z";
    private static final String I_STATS = "M5 20V11M12 20V4M19 20v-6";
    private static final String I_HOST = "M12 18h.01M8.5 14.5a5 5 0 0 1 7 0M5 11a10 10 0 0 1 14 0";
    private static final String I_MORE = "M5 12h.01M12 12h.01M19 12h.01";
    private static final String I_EXIT = "M10 4H5v16h5M15 8l4 4-4 4M19 12H9";

    // ------------------------------------------------------------------ what is shown

    /** One dock entry. */
    record Item(String id, String label, String icon, float stroke, boolean enabled, Runnable action) {}
    /** One row of the More popup. */
    record Extra(String label, boolean enabled, Runnable action) {}

    /** Everything the picture needs, read from the game once per frame. */
    static final class View {
        String eyebrow = "", title = "", line = "", name = "", session = "", song = "", artist = "", back = "Back to Game", key = "Esc";
        boolean paused, perf, player, music, playing, backOn = true, exitOn = true;
        int fps;
        SkinTextures skin;
        List<String> exit = List.of();
        Runnable backPress, exitPress;
        List<Item> items = new ArrayList<>();
        List<Extra> rest = new ArrayList<>();
    }

    private static final String I_GLOBE = "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18";
    private static final String I_REALMS = "M12 3l8 4v6c0 4-3.5 7-8 8c-4.5-1-8-4-8-8V7z";
    private static final String I_PUZZLE = "M9 3h6v4h4v6h-4v4H9v-4H5V7h4z";

    /** The title screen's view: your name where the pause screen has the world, and every title button in the bar. */
    private View titleView() {
        View v = new View();
        v.eyebrow = KxAccount.online() ? "Ready to play" : "Ready to play \u00b7 Offline";
        v.title = KxAccount.name();
        v.line = "Minecraft 1.21.11, Krovex " + KxUpdateScreen.label() + ".";
        song(v);
        v.back = "Singleplayer";
        v.key = null;
        v.backPress = () -> KxHost.later(() -> title.act(0));
        v.exit = List.of("Quit Game");
        v.exitPress = () -> KxHost.later(() -> title.barAction("Quit Game"));
        v.items.add(new Item("multi", "Multiplayer", I_GLOBE, 1.8f, true, () -> KxHost.later(() -> title.act(1))));
        v.items.add(new Item("realms", "Realms", I_REALMS, 1.8f, true, () -> KxHost.later(() -> title.act(2))));
        v.items.add(new Item("mods", "Krovex Menu", I_MODULES, 1.8f, true, () -> KxHost.later(() -> title.barAction("Krovex Menu"))));
        v.items.add(new Item("options", "Options", I_OPTIONS, 1.8f, true, () -> KxHost.later(() -> title.barAction("Options"))));
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("modmenu"))
            v.items.add(new Item("modmenu", "Mods", I_PUZZLE, 1.8f, true, () -> KxHost.later(() -> title.barAction("Mods"))));
        for (String s : new String[] {"Language", "Accessibility"}) v.rest.add(new Extra(s, true, () -> KxHost.later(() -> title.barAction(s))));
        v.rest.add(new Extra("Credits", true, () -> KxHost.later(title::openCredits)));
        more(v);
        return v;
    }

    private void more(View v) {
        if (!v.rest.isEmpty()) v.items.add(new Item("more", "More", I_MORE, 3f, true, () -> {
            moreOpen = !moreOpen;
            if (moreOpen) editing(false);
            moreAt = System.nanoTime();
        }));
    }

    private static void song(View v) {
        SpotifyTrack track = KxPrefs.get().pauseMedia ? PauseWidgets.track() : null;
        if (track == null) return;
        v.music = true;
        v.playing = track.isPlaying();
        v.song = track.title() == null ? "" : track.title();
        v.artist = track.artist() == null ? "" : track.artist();
    }

    private View collect() {
        if (title != null) return titleView();
        MinecraftClient mc = MinecraftClient.getInstance();
        KxPrefs prefs = KxPrefs.get();
        PauseNew.Buttons b = PauseNew.Buttons.of(screen);
        View v = new View();

        boolean sp = mc.getServer() != null;
        v.paused = sp && !mc.getServer().isRemote();
        v.eyebrow = v.paused ? "Paused \u00b7 Singleplayer" : sp ? "Not paused \u00b7 " + (com.krovex.client.features.HostWorld.hosting() ? "Hosting" : "LAN") : "Not paused \u00b7 Multiplayer";
        v.title = PauseNew.worldName(mc);
        String line = sp ? worldLine(mc) : PauseNew.serverLine(mc).replace(" \u00b7 ", ", ");
        v.line = line.isEmpty() ? "" : line + ".";

        v.perf = prefs.pausePerf;
        v.fps = mc.getCurrentFps();
        v.player = prefs.pausePlayer;
        v.name = KxAccount.name();
        v.skin = mc.player != null ? mc.player.getSkin() : KxAccount.skin();
        v.session = duration(KxStats.sessionSeconds()) + " this session";
        song(v);

        if (b.back() != null) {
            v.back = b.back().getMessage().getString();
            v.backOn = KxHost.active(b.back());
            v.backPress = () -> KxHost.press(b.back());
        } else {
            v.backPress = () -> KxHost.later(() -> mc.setScreen(null));
        }
        if (b.exit() != null) {
            String s = b.exit().getMessage().getString();
            v.exit = List.of(s.equals("Save and Quit to Title") ? "Save and Quit" : s);
            v.exitOn = KxHost.active(b.exit());
            v.exitPress = () -> KxHost.press(b.exit());
        }

        vanilla(v, "options", "Options", I_OPTIONS, b.options());
        if (sp && PauseNew.worldOptionsAvailable(mc))
            v.items.add(new Item("world", "World options", PauseNew.I_WORLD, 1.8f, true, () -> KxHost.later(() -> PauseNew.openWorldOptions(screen, mc))));
        v.items.add(new Item("mods", "Modules", I_MODULES, 1.8f, true, () -> PauseNew.openMenu(screen, "Modules")));
        vanilla(v, "adv", "Advancements", I_STAR, b.adv());
        vanilla(v, "stats", "Statistics", I_STATS, b.stats());
        if (sp) v.items.add(new Item("lan", com.krovex.client.features.HostWorld.label(), I_HOST, 1.8f, true, () -> PauseNew.hostWorld(screen)));
        else vanilla(v, "lan", "Open to LAN", I_HOST, b.lan());
        if (EssentialCompat.loaded())
            v.items.add(new Item("essential", "Essential", PauseNew.I_ESSENTIAL, 1.8f, true, () -> KxHost.later(() -> EssentialCompat.open(screen))));
        for (ClickableWidget w : b.rest()) v.rest.add(new Extra(PauseNew.moreLabel(w), KxHost.active(w), () -> KxHost.press(w)));
        more(v);
        return v;
    }

    private static void vanilla(View v, String id, String label, String icon, ClickableWidget w) {
        if (w != null) v.items.add(new Item(id, label, icon, 1.8f, KxHost.active(w), () -> KxHost.press(w)));
    }

    /** "Creative, day 12" (the first day is day 1). */
    private static String worldLine(MinecraftClient mc) {
        String mode = PauseNew.modeLine(mc);
        int cut = mode.indexOf(" \u00b7 ");
        if (mode.endsWith("Hardcore")) mode = "Hardcore";
        else if (cut > 0) mode = mode.substring(0, cut);
        if (mc.world == null) return mode;
        String day = "day " + (mc.world.getTimeOfDay() / 24000L + 1);
        return mode.isEmpty() ? day : mode + ", " + day;
    }

    private static String duration(double seconds) {
        long m = Math.max(1, Math.round(seconds / 60));
        return m < 60 ? m + "m" : m / 60 + "h " + String.format("%02d", m % 60) + "m";
    }

    // ------------------------------------------------------------------ frame

    private Pic head, brushPic, gearPic, playerPic;

    @Override public void ui(float t) {
        // the scene editor, at the right like on the Scene title, ending above the dock: while the mouse is on it, nothing else takes input
        float ex = Kx.W - 40 - SceneEditor.WIDTH, ey = 36, eh = Math.max(360, (dockTop > 0 ? dockTop : Kx.H - 190) - 16 - ey);
        boolean onEditor = editing() && !Kx.confirmOpen() && (in(ex, ey, SceneEditor.WIDTH, eh, Kx.mx, Kx.my)
                || Kx.pressPending() && in(ex, ey, SceneEditor.WIDTH, eh, Kx.pressX(), Kx.pressY()));
        // the popup is a modal for the Kx parts (model drag, corner)
        if (moreOpen || onEditor) Kx.modalComing();
        background(t);
        View v = collect();
        if (v.rest.isEmpty()) moreOpen = false;

        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float gs = Math.max(1e-3f, Kx.guiScale());
        double gmx = Kx.mx * Kx.u / gs, gmy = Kx.my * Kx.u / gs;
        // nothing under the open look list or the editor lights up
        if (onEditor || (title != null ? TitleStyle.pickerOpen() && TitleStyle.coversGui(gmx, gmy) : PauseStyle.isOpen() && PauseStyle.coversGui(gmx, gmy)))
            gmx = gmy = -9999;
        head = brushPic = gearPic = playerPic = null;

        Pic anchor, box, drag;
        DeckGfx.begin(Kx.c, gmx, gmy);
        try {
            DeckSocial.titleHits();
            layout(v);
            dockTop = DeckGfx.physY(dockY) / Kx.u;
            back();
            float rise = 12 * (1 - PauseNew.ease(t, .4f));
            anchor = PauseNew.pic(mCx, mTop + rise, mK, mK, 0);
            float by = Math.max(wy, mTop - .2f * mK);
            box = PauseNew.pic(mCx - .85f * mK, by, 1.7f * mK, modelBottom() - by, 0);
            drag = PauseNew.pic(mCx - .5f * mK, mTop - .1f * mK, mK, dockY - 8 - (mTop - .1f * mK), 0);
        } finally {
            DeckGfx.end();
        }

        // the box grown to the sides for wings and upwards for a hat
        float side = .2f * anchor.kw, up = Math.min(Math.max(0, box.ky), .45f * anchor.kw);
        PauseModel.drawFigure(anchor.kx, anchor.ky, anchor.kw, box.kx - side, box.ky - up, box.kw + 2 * side, box.kh + up,
                drag.kx, drag.ky, drag.kw, drag.kh, !moreOpen && !onEditor, MODEL_SOLID);

        DeckGfx.begin(Kx.c, gmx, gmy);
        try {
            front(v, t);
        } finally {
            DeckGfx.end();
        }

        if (head != null) KxAccount.face(head.kx, head.ky, head.kw);
        if (!moreOpen && !onEditor) {
            tip("pause:brush", "Cosmetics", brushPic);
            tip("pause:sliders", "Krovex settings", gearPic);
            tip(PLAYER, "Open your stats", playerPic);
        }

        DeckGfx.begin(Kx.c, gmx, gmy);
        try {
            if (moreOpen) popup(v, PauseNew.ease((System.nanoTime() - moreAt) / 1e9f, .22f));
        } finally {
            DeckHits.applyCursor();
            DeckGfx.end();
        }

        // top right, in the same places as on every title: the look switch, Social, Skins, Customize, the player card (the pause screen has no Skins and Customize)
        if (editing()) {
            if (onEditor) Kx.beginModal();
            if (SceneEditor.draw(ex, ey, SceneEditor.WIDTH, eh, true, title == null)) editing(false);
            if (onEditor) Kx.endModal();
            return;
        }
        Kx.enter(t - .1f, .5f, 12, .97f, Kx.W - 260, 70);
        float[] at = TitleStyle.cards(screen, barEnd + 20, title != null ? TitleStyle.pickerW() : PauseStyle.width(),
                title != null ? () -> editing(true) : null);       // no Customize on the pause screen: it shows your game
        if (title != null) TitleStyle.picker(at[0], at[1], false); else PauseStyle.drawAt(at[0], at[1]);
        Kx.endEnter();
    }

    /** Top of the dock and the right end of the top bar's left group, in Kx units (the editor and the corner keep clear of them). */
    private float dockTop, barEnd;

    private static boolean in(float x, float y, float w, float h, float px, float py) { return px >= x && py >= y && px < x + w && py < y + h; }

    /** Your world is behind the Dock: always on the pause screen (blurred); the title keeps its Scene landscape. */
    private boolean world() { return title == null; }

    /** The Scene landscape, blurred or sharp, or the blurred world. Everything after this is drawn over the blur. */
    private void background(float t) {
        KxPrefs p = KxPrefs.get();
        if (!world()) {
            if (title != null) Kx.rect(0, 0, Kx.W, Kx.H, 0, Kx.BG);
            Kx.pushAlpha(title == null ? PauseNew.ease(t, .25f) : Math.clamp((t + .15f) / .8f, 0f, 1f));
            KxSceneLook.backdrop(0);
            Kx.popAlpha();
            if (!(title != null ? p.dockTitleBlur : p.dockBlur)) return;
        }
        if (p.reduceBlur) return;
        Kx.c.createNewRootLayer();                             // only finished layers are blurred
        blur.run();
    }

    private static void tip(String id, String text, Pic at) {
        if (at != null && DeckHits.isTop(id)) Kx.tip(text, at.kx, at.ky + at.kh + 4, false);
    }

    @Override public boolean mouseClicked() {
        if (moreOpen) {
            String top = DeckHits.top();
            if (top != null && top.startsWith("pause:more:")) DeckHits.press();
            else moreOpen = false;                     // a press outside the popup only closes it
            return true;
        }
        return DeckHits.press();
    }

    // ------------------------------------------------------------------ layout (design px; the frame is at least 1280 x 800)

    /** Share of the model's visible height that stays solid; the rest fades out behind the dock. */
    static final float MODEL_SOLID = .80f;
    private static final float PAD = 13.5f, R = 24, R_IN = 14.5f, GAP = 12, CELL_GAP = 6;

    float wx, wy, ww, wh, dockX, dockY, dockW, dockH, backW, exitW, cellX, cellW, mCx, mTop, mK;
    private boolean small;
    private Style label, info;

    void layout(View v) {
        float[] win = DeckGfx.window();
        wx = win[0]; wy = win[1]; ww = win[2]; wh = win[3];
        small = DeckGfx.s() < .75f;                  // a small window: bigger text, less margin
        int n = v.items.size();
        boolean full = n > 6;

        float m = small || full && ww < 1400 ? 36 : full ? Math.min(64, ww * .05f) : ww * .078f;
        dockW = Math.min(ww - 2 * m, full ? 1380 : 1230);
        dockX = wx + (ww - dockW) / 2;
        dockH = small ? 120 : 110;
        dockY = wy + wh - (small ? 28 : 43) - dockH;

        boolean exit = !v.exit.isEmpty();
        backW = full ? ww < 1400 ? 196 : 218 : 259;
        exitW = exit ? full ? ww < 1400 ? 120 : 130 : 141 : 0;
        cellX = dockX + PAD + backW + GAP;
        cellW = (dockX + dockW - PAD - (exit ? exitW + GAP : 0) - cellX - CELL_GAP * (n - 1)) / Math.max(1, n);
        // the biggest label size that fits every cell
        label = small ? Style.D_LABEL_L : Style.D_LABEL;
        for (Style s : new Style[] {label, Style.D_LABEL, Style.D_LABEL_S}) {
            label = s;
            boolean fits = true;
            for (Item i : v.items) fits &= DeckType.width(s, i.label) <= cellW - 4;
            if (fits) break;
        }
        info = small ? Style.D_LABEL_L : Style.D_LABEL;
        if (exit && v.exit.size() == 1 && DeckType.width(label, v.exit.get(0)) > exitW - 12) {
            List<String> l = DeckType.wrap(label, v.exit.get(0), exitW - 12);
            v.exit = l.size() <= 2 ? l : List.of(l.get(0), String.join(" ", l.subList(1, l.size())));
        }

        // the player: centred, its waist at the dock
        mCx = wx + ww / 2;
        mK = Math.min(.444f * wh, ww * .27f);
        mTop = dockY - 1.2f * mK;
        float minTop = wy + 96;
        if (mTop < minTop) mTop = minTop;
    }

    float modelBottom() { return Math.min(wy + wh, dockY + dockH * .45f); }

    // ------------------------------------------------------------------ pass 1: darkening

    void back() {
        // Reduce blur keeps the world sharp: darken it more so the text stays readable
        if (world() && KxPrefs.get().reduceBlur) DeckGfx.rect(wx, wy, ww, wh, DeckPauseKit.veil(.50));
        else if (!world()) DeckGfx.rect(wx, wy, ww, wh, DeckPauseKit.veil(.16));
        DeckGfx.glow(mCx, mTop + mK * .7f, mK * 2.6f, DeckPauseKit.panelGlow(.30));
        DeckGfx.rectGrad(wx, wy, ww, wh * .24f, Grad.of(180, DeckPauseKit.veil(.45), DeckPauseKit.veil(0)));
        DeckGfx.rectGrad(wx, wy + wh * .50f, ww, wh * .50f, Grad.of(180, DeckPauseKit.veil(0), DeckPauseKit.veil(.88)));
    }

    // ------------------------------------------------------------------ pass 2: everything on top of the player

    void front(View v, float t) {
        // the lower shade also covers the player's waist
        float sy = wy + wh * .66f;
        DeckGfx.rectGrad(wx, sy, ww, wy + wh - sy, Grad.stops(180,
                new int[] {DeckPauseKit.veil(0), DeckPauseKit.veil(.85), DeckPauseKit.veil(.85)}, new double[] {0, .76, 1}));

        float a = PauseNew.ease(t, .3f);
        enter(a, 0, -10);
        try { topBar(v); } finally { exit(); }
        a = PauseNew.ease(t - .05f, .35f);
        enter(a, -14, 0);
        try { world(v); } finally { exit(); }
        enter(a, 14, 0);
        // the More popup opens over this corner: no half-covered numbers beside it
        if (!moreOpen && !editing()) try { status(v); } finally { exit(); }
        else exit();
        a = PauseNew.ease(t, .4f);
        enter(a, 0, 26);
        try { dock(v); } finally { exit(); }
    }

    private static void enter(float a, float dx, float dy) {
        DeckGfx.pushAlpha(a);
        DeckGfx.pushOffset(dx * (1 - a), dy * (1 - a));
    }

    private static void exit() {
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    /** Text straight on the world: a dark copy under it keeps it readable on a bright sky. */
    private static void text(Style st, String s, float x, float cy, int argb) {
        DeckType.draw(st, s, x, cy + Math.max(1, st.size * .04f), DeckTheme.a(DeckTheme.INK, .45));
        DeckType.draw(st, s, x, cy, argb);
    }

    /** Soft dark haze behind a text block. */
    private static void haze(float x, float y, float w, float h) {
        DeckGfx.shadow(x, y, w, h, h / 2, 0, 2, 46, DeckTheme.a(DeckTheme.INK, .30));
    }

    // ------------------------------------------------------------------ top: logo, song, Cosmetics / Settings

    private void topBar(View v) {
        float cy = (70 * Kx.u - DeckGfx.physY(0)) / DeckGfx.s(), x = wx + 35;      // level with the corner's cards
        x += DeckPauseKit.logo(x, cy, 25) + 11;
        text(Style.WORD_B, "Krovex", x, cy, DeckTheme.TEXT);
        text(Style.WORD, "Client", x + DeckType.width(Style.WORD_B, "Krovex") + DeckType.space(Style.WORD_B), cy, DeckTheme.TEXT);

        x += DeckType.width(Style.WORD_B, "Krovex") + DeckType.space(Style.WORD_B) + DeckType.width(Style.WORD, "Client") + 20;
        float is = small ? 44 : 40;
        brushPic = icon("pause:brush", PauseNew.I_BRUSH, x, cy, is, "Cosmetics");
        gearPic = icon("pause:sliders", PauseNew.I_SLIDERS, x + is + 8, cy, is, "Settings");
        barEnd = DeckGfx.physX(x + 2 * is + 8) / Kx.u;
    }

    private Pic icon(String id, String path, float x, float cy, float size, String page) {
        DeckGfx.box(x, cy - size / 2, size, size, size / 2, Grad.solid(DeckPauseKit.veil(.45)), 0, 0);
        DeckPauseKit.iconButton(id, path, x, cy - size / 2, size, true, 17, 1.8f, () -> PauseNew.openMenu(screen, page));
        return PauseNew.pic(x, cy - size / 2, size, size, 0);
    }

    /** The song pill over the FPS, its right edge at {@code right}, at most {@code max} wide. */
    private void song(View v, float right, float cy, float max) {
        float h = small ? 50 : 46, cover = h - 13, ctl = 26;
        float room = Math.clamp(max - (7 + cover + 10 + 12 + 3 * ctl + 10), 90, 290);
        String title = DeckPauseKit.fit(info, v.song, Math.min(210, room));
        float tw = DeckType.width(info, title);
        String sub = v.artist.isBlank() || room - tw < 50 ? "" : DeckPauseKit.fit(info, "\u00b7 " + v.artist, room - tw - 5);
        float sw = sub.isEmpty() ? 0 : 5 + DeckType.width(info, sub);
        float w = 7 + cover + 10 + tw + sw + 12 + 3 * ctl + 10, x = right - w, y = cy - h / 2;
        DeckPauseKit.glassPanel(x, y, w, h, h / 2, .6);
        DeckHits.add("pause:w:media", x, y, w, h, DeckHits.Cursor.ARROW, null);
        float ax = x + 7, ay = cy - cover / 2;
        if (!PauseWidgets.cover(ax, ay, cover, cover / 2)) {
            DeckPauseKit.tile(ax, ay, cover, cover, cover / 2);
            DeckGfx.icon(PauseWidgets.NOTE, ax + cover * .28f, ay + cover * .28f, cover * .44f, 1.8f, DeckTheme.TEXT_2);
        }
        float tx = ax + cover + 10;
        DeckType.draw(info, title, tx, cy, DeckTheme.TEXT);
        if (!sub.isEmpty()) DeckType.draw(info, sub, tx + tw + 5, cy, DeckTheme.MUTED);
        float bx = x + w - 10 - 3 * ctl;
        control("pause:w:prev", PauseWidgets.PREV, bx, cy, ctl, 12, 2.2f, DeckTheme.TEXT_2, "previous");
        control("pause:w:play", v.playing ? PauseWidgets.PAUSE : PauseWidgets.PLAY, bx + ctl, cy, ctl, 17, v.playing ? 3f : 2.2f,
                DeckPauseKit.accent(1), "toggle");
        control("pause:w:next", PauseWidgets.NEXT, bx + 2 * ctl, cy, ctl, 12, 2.2f, DeckTheme.TEXT_2, "next");
    }

    private static void control(String id, String path, float x, float cy, float size, float is, float stroke, int argb, String action) {
        boolean over = DeckHits.isTop(id);
        if (over) DeckGfx.box(x, cy - size / 2, size, size, size / 2, Grad.solid(DeckTheme.a(0xFFFFFF, .10)), 0, 0);
        DeckGfx.icon(path, x + (size - is) / 2, cy - is / 2, is, stroke, over ? DeckTheme.TEXT : argb);
        DeckHits.add(id, x, cy - size / 2, size, size, DeckHits.Cursor.HAND, () -> KrovexClientMod.musicAction(action));
    }

    // ------------------------------------------------------------------ left: the world, right: FPS and session

    private void world(View v) {
        float x = dockX, max = Math.max(200, mCx - .47f * mK - 22 - x);
        float bottom = dockY - 20;
        Style ts = Style.D_TITLE_S;
        for (Style s : new Style[] {Style.D_TITLE, Style.D_TITLE_M, Style.D_TITLE_S}) if (DeckType.width(s, v.title) <= max) { ts = s; break; }
        String title = DeckPauseKit.fit(ts, v.title, max);
        Style es = small ? Style.D_EYEBROW_L : Style.D_EYEBROW;
        boolean sub = !v.line.isEmpty();
        float lineCy = bottom - 17, titleCy = (sub ? lineCy - 21 : bottom) - ts.size / 2, eyeCy = titleCy - ts.size / 2 - 11 - es.size / 2;
        haze(x + 10, eyeCy, Math.max(120, DeckType.width(ts, title) - 20), bottom - eyeCy);
        int dot = v.paused ? DeckTheme.WARN : DeckPauseKit.live();
        DeckGfx.box(x, eyeCy - 3.5f, 7, 7, 3.5f, Grad.solid(dot), 0, 0);
        text(es, DeckPauseKit.fit(es, v.eyebrow, max - 16), x + 15, eyeCy, DeckTheme.TEXT_2);
        text(ts, title, x - ts.size * .03f, titleCy, DeckTheme.TEXT);
        if (sub) text(Style.D_SERIF, DeckPauseKit.fit(Style.D_SERIF, v.line, max), x, lineCy, DeckTheme.lerp(DeckTheme.TEXT_2, DeckTheme.TEXT, .5));
    }

    private static final String PLAYER = "pause:w:player";

    private void status(View v) {
        if (!v.perf && !v.player && !v.music) return;
        float right = dockX + dockW, max = Math.max(200, right - (mCx + .47f * mK + 22)), cy = dockY - 31;
        if (v.perf || v.player) haze(right - 190, v.perf ? cy - 42 : cy - 10, 180, v.perf ? 50 : 20);
        if (v.player) {
            float hs = small ? 24 : 21;
            String s = DeckPauseKit.fit(info, v.name + " \u00b7 " + v.session, max - hs - 9);
            float tw = DeckType.width(info, s), x = right - tw - hs - 9;
            if (!DeckHeads.draw(v.skin, x, cy - hs / 2, hs)) head = PauseNew.pic(x, cy - hs / 2, hs, hs, 3);
            boolean over = DeckHits.isTop(PLAYER);
            text(info, s, right - tw, cy, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckHits.add(PLAYER, x - 6, cy - 15, right - x + 12, 30, DeckHits.Cursor.HAND, () -> PauseNew.openMenu(screen, "Profile"));
            playerPic = PauseNew.pic(x, cy - 15, right - x, 30, 0);
            cy -= 32;
        }
        if (v.perf) {
            float uw = DeckType.width(Style.D_FPS_UNIT, "FPS");
            String n = Integer.toString(v.fps);
            text(Style.D_FPS_UNIT, "FPS", right - uw, cy + 4.5f, DeckTheme.TEXT_2);
            text(Style.D_FPS, n, right - uw - 8 - DeckType.width(Style.D_FPS, n), cy, DeckTheme.TEXT);
            cy -= 32;
        }
        if (v.music) {
            float h = small ? 50 : 46;
            song(v, right, v.perf || v.player ? cy - h / 2 + 4 : dockY - 16 - h / 2, max);
        }
    }

    // ------------------------------------------------------------------ the dock

    private float moreCx;

    private void dock(View v) {
        boolean down = PauseWidgets.leftButtonDown();
        DeckPauseKit.glassPanel(dockX, dockY, dockW, dockH, R, 1);
        DeckHits.add("pause:dock", dockX, dockY, dockW, dockH, DeckHits.Cursor.ARROW, null);
        float y = dockY + PAD, h = dockH - 2 * PAD;
        DeckPauseKit.dockBack("pause:back", v.back, v.key, dockX + PAD, y, backW, h, R_IN, v.backOn, down, v.backPress);
        float x = cellX;
        for (Item i : v.items) {
            boolean more = i.id.equals("more");
            DeckPauseKit.dockCell("pause:row:" + i.id, i.label, label, i.icon, i.stroke, x, y, cellW, h, R_IN, i.enabled, more && moreOpen, down, i.action);
            if (more) moreCx = x + cellW / 2;
            x += cellW + CELL_GAP;
        }
        if (!v.exit.isEmpty())
            DeckPauseKit.dockExit("pause:exit", v.exit, label, I_EXIT, dockX + dockW - PAD - exitW, y, exitW, h, R_IN, v.exitOn, down, v.exitPress);
    }

    // ------------------------------------------------------------------ pass 3: the More popup, opening upwards

    void popup(View v, float a) {
        int n = v.rest.size();
        float rh = small ? 42 : 37, pad = 8, bottom = dockY - 10;
        int perCol = Math.max(1, (int) ((bottom - (wy + 16) - 2 * pad) / rh)), cols = (n + perCol - 1) / perCol;
        perCol = (n + cols - 1) / cols;
        float cw = Math.min(small ? 320 : 280, (ww - 32 - 2 * pad) / cols), w = cols * cw + 2 * pad, h = perCol * rh + 2 * pad;
        float x = Math.clamp(moreCx - w / 2, wx + 16, wx + ww - 16 - w), y = bottom - h;
        enter(a, 0, 10);
        try {
            // the glass may be see-through (strong glass): a solid base keeps the list readable over the player
            DeckGfx.box(x, y, w, h, 16, Grad.solid(DeckPauseKit.veil(.80)), 0, 0);
            DeckPauseKit.glassPanel(x, y, w, h, 16, .9);
            DeckHits.add("pause:more:bg", x, y, w, h, DeckHits.Cursor.ARROW, null);
            for (int i = 0; i < n; i++) {
                Extra e = v.rest.get(i);
                float rx = x + pad + i / perCol * cw, ry = y + pad + i % perCol * rh;
                String id = "pause:more:" + i;
                boolean over = e.enabled && DeckHits.isTop(id);
                if (!e.enabled) DeckGfx.pushAlpha(.45f);
                try {
                    if (over) DeckGfx.box(rx, ry, cw, rh, 10, Grad.solid(DeckTheme.a(0xFFFFFF, .09)), 0, 0);
                    DeckType.draw(info, DeckPauseKit.fit(info, e.label, cw - 26), rx + 13, ry + rh / 2, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
                } finally {
                    if (!e.enabled) DeckGfx.popAlpha();
                }
                DeckHits.add(id, rx, ry, cw, rh, e.enabled ? DeckHits.Cursor.HAND : DeckHits.Cursor.ARROW,
                        e.enabled ? () -> { moreOpen = false; e.action.run(); } : null);
            }
        } finally {
            exit();
        }
    }
}
