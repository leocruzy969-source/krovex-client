package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.DiscordPresence;
import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.deck.LobbyKit.Entry;
import com.krovex.client.gui.deck.LobbyKit.Frame;
import com.krovex.client.gui.deck.LobbyKit.Rect;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.screens.KxAccountsScreen;
import com.krovex.client.gui.kx.screens.KxHost;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.KxUpdateScreen;
import com.krovex.client.gui.kx.screens.pause.EssentialCompat;
import com.krovex.client.gui.kx.screens.pause.PauseWidgets;
import com.krovex.client.lobby.LobbyStage;
import com.krovex.client.lobby.things.LobbyActions;
import com.krovex.client.sky.SkyPreviews;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.pack.PackScreen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

/**
 * The Lobby title screen: the 3D lobby ({@link LobbyStage}) and over it, in one deck frame, the rail on the left, the island
 * top right, the page that is open, the Play bar and the Social drawer. One of these belongs to a title screen and is kept
 * while another screen is open, so coming back shows the same page. How the parts lie: {@link LobbyKit#frame}.
 */
public final class LobbyShell {
    static final String PLAY = "play", SERVERS = "servers", WORLDS = "worlds", WARDROBE = "wardrobe", SOCIAL = "social", PROFILE = "profile";
    /** The rail; Social is a drawer over Play, not a page. Keys 1 to 4 and Tab go through the same list. */
    private static final String[] TABS = {PLAY, WARDROBE, SOCIAL, PROFILE}, TAB_NAMES = {"Play", "Wardrobe", "Social", "Profile"},
            TAB_ICONS = {LobbyKit.I_PLAY, LobbyKit.I_CAPE, LobbyKit.I_PEOPLE, LobbyKit.I_PERSON};
    private static final float ITEM = 60;

    /** The small panels of the shell itself; one at a time. YOU = the menu of your own figure, PEOPLE = who is in the Lobby you share, GAMES = the games to start there. */
    enum Pop { NONE, BELL, QUIT, SOUND, YOU, TITLE, PEOPLE, GAMES }

    private static LobbyShell open;
    private final KxTitleScreen title;
    private final Map<String, LobbyPage> pages = new HashMap<>();
    private String page = PLAY;
    private long pageAt = System.nanoTime(), popAt;
    private Pop pop = Pop.NONE;
    private float popX, popY;
    private boolean chooser, socialOpen;
    /** How far the drawer is in, 0..1. */
    private final DeckAnim.Smooth drawer = new DeckAnim.Smooth(0);
    /** The part of the window where the scene is free: right of the rail (or the Places), left of the drawer. */
    private float left, right;
    LobbySocial social;
    private final LobbyBell bell = new LobbyBell(new LobbyBell.Host() {
        @Override public void close() { LobbyShell.this.close(); }
        @Override public void social(UUID chat) { if (chat == null) LobbyShell.this.social(true); else message(chat); }
    });
    private final LobbyQuit quit = new LobbyQuit(this);

    public LobbyShell(KxTitleScreen title) {
        this.title = title;
        if (title == null) return;                                 // pictures outside the game
        social = new LobbySocial(new LobbySocial.Host() {
            @Override public void close() { LobbyShell.this.social(false); }
            @Override public void open(Screen s) { screen(s); }
        });
        LobbyStage.get().prepare();
    }

    /** The lobby on screen now, or null. */
    public static LobbyShell get() { return open; }

    KxTitleScreen title() { return title; }
    String page() { return page; }

    // ------------------------------------------------------------------ pages

    /** Shows a page. */
    void go(String to) {
        if (to.equals(SOCIAL)) { social(true); return; }
        close();
        chooser(false);
        social(false);
        if (to.equals(page)) return;
        LobbyPage old = shownPage();
        if (old != null) old.show(false);
        page = to;
        pageAt = System.nanoTime();
        LobbyPage now = shownPage();
        if (now != null) now.show(true);
    }

    /** The open page; null = Play, which the shell draws itself. */
    private LobbyPage shownPage() {
        return page.equals(PLAY) ? null : pages.computeIfAbsent(page, p -> switch (p) {
            case SERVERS -> new LobbyServers();
            case WORLDS -> new LobbyWorlds();
            case WARDROBE -> new LobbyWardrobe();
            default -> new LobbyProfile();
        });
    }

    /** The Wardrobe with its skins open. */
    void skins() {
        go(WARDROBE);
        if (shownPage() instanceof LobbyWardrobe w) w.skins();
    }

    /** The server list with the form for a new server. */
    void addServer() {
        go(SERVERS);
        if (shownPage() instanceof LobbyServers s) s.add();
    }

    /** The Social drawer in or out; it lies over Play. */
    void social(boolean on) {
        if (on) social.home();                                     // message() and profile() go on from there
        if (on == socialOpen) return;
        if (on) go(PLAY);
        else close();
        socialOpen = on;
        social.show(on);
    }

    boolean social() { return socialOpen; }

    /** Social with the conversation of this player open. */
    public void message(UUID friend) {
        close();
        social(true);
        social.message(friend);
    }

    /** Social with this friend's profile open. */
    void profile(UUID friend) {
        close();
        social(true);
        social.profile(friend);
    }

    /** Leaves for another screen; coming back shows the lobby on the same page. */
    void screen(Screen s) { MinecraftClient.getInstance().send(() -> MinecraftClient.getInstance().setScreen(s)); }

    float left() { return left; }
    float right() { return right; }

    // ------------------------------------------------------------------ small panels

    Pop pop() { return pop; }

    void pop(Pop p, float x, float y) {
        close();
        pop = p;
        popX = x;
        popY = y;
        popAt = System.nanoTime();
    }

    void close() {
        if (pop == Pop.TITLE) LobbyTitles.drop();
        pop = Pop.NONE;
        LobbyCards.drop();
    }

    /** The panel with the title screens, open or closed; it hangs under the island. */
    void titles() {
        if (!once("title")) return;
        if (pop == Pop.TITLE) close();
        else pop(Pop.TITLE, 0, 0);
    }

    /** A question, a menu, or somebody typing: nothing else may open over the lobby now. */
    public boolean busy() { LobbyPage p = shownPage(); return LobbyKit.blocked() || socialOpen && social.typing() || p != null && p.typing(); }

    /** 0..1 while the open panel comes in. */
    float popIn() { return DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp((System.nanoTime() - popAt) / 1.8e8f, 0, 1)); }

    boolean chooser() { return chooser; }

    void chooser(boolean on) {
        if (chooser && !on) SkyPreviews.dropPixels();
        if (on) go(PLAY);
        chooser = on;
        if (on) LobbyChooser.opened();
    }

    // ------------------------------------------------------------------ what the title screen passes on

    /** The title came (back) on screen. */
    public void shown() {
        LobbyKit.held(false);
        ticked = true;
        LobbyStage.get().actions(actions);
        PauseWidgets.cancelSeek();
        LobbyGames.refresh();
        LobbyPage p = shownPage();
        if (p != null) p.show(true);
        if (socialOpen) social.show(true);
    }

    /** Another screen opened over it. */
    public void hidden() {
        close();
        lifted = null;
        LobbyKit.closeAll();
        LobbyPage p = shownPage();
        if (p != null) p.show(false);
        if (socialOpen) social.show(false);
    }

    /** Another title look was picked: nothing of the lobby stays on the graphics card. */
    public void gone() {
        hidden();
        chooser(false);
        if (open == this) open = null;
        LobbyStage.get().release();
    }

    public void tick() {
        if (!ticked) {                                             // the look was picked while the title was already open
            ticked = true;
            LobbyStage.get().actions(actions);
            LobbyGames.refresh();
        }
        LobbyGames.tick();
    }
    private boolean ticked;

    /** What the things in the lobby may ask for. */
    private final LobbyActions actions = new LobbyActions() {
        @Override public void wardrobe() { go(WARDROBE); }
        @Override public void social() { LobbyShell.this.social(true); }
        @Override public void servers() { go(SERVERS); }
        @Override public int news() { return LobbyNotes.count(); }
        @Override public void music() {
            if (PauseWidgets.track() == null) screen(KxMenuScreen.open(title, "Music"));
            else KrovexClientMod.musicAction("toggle");
        }
        @Override public boolean musicPlaying() { var t = PauseWidgets.track(); return t != null && t.isPlaying(); }
    };

    /** The left button went down; {@code run} = a double click or Shift. Parts of the pages come first, then the scene. */
    public void press(boolean run) {
        LobbyKit.held(true);
        lifted = null;
        String top = DeckHits.top();
        if (DeckHits.live() && !LobbyPlates.isPlate(top)) Kx.blip();   // things make their own sounds, people answer later
        this.run = run;
        if (DeckHits.press()) return;
        close();
        if (shownPage() == null) scene();
    }
    private boolean run;

    /** The press belongs to the 3D lobby: walking, looking around, using a thing. */
    void scene() { LobbyStage.get().press(DeckGfx.physX(DeckGfx.mouseX()), DeckGfx.physY(DeckGfx.mouseY()), run); }

    /** A press on a person: a click when the button comes up in place; moving first looks around, as everywhere in the scene. */
    void whenLifted(Runnable click) {
        lifted = click;
        liftX = DeckGfx.mouseX();
        liftY = DeckGfx.mouseY();
    }
    private Runnable lifted;
    private float liftX, liftY;

    /** Every frame: the mouse left the person it was pressed on, so the press goes to the scene from where it began. */
    private void drags() {
        if (lifted == null || Math.hypot(DeckGfx.mouseX() - liftX, DeckGfx.mouseY() - liftY) < 8) return;
        lifted = null;
        LobbyStage.get().press(DeckGfx.physX(liftX), DeckGfx.physY(liftY), false);
    }

    public void release() {
        LobbyKit.held(false);
        Runnable click = lifted;
        lifted = null;
        if (click != null) {
            Kx.blip();
            click.run();
        }
        LobbyStage.get().letGo();
        LobbyPage p = shownPage();
        if (p != null) p.release();
    }

    /** A right click puts back what is being dragged. */
    public void rightPress() {
        LobbyPage p = shownPage();
        if (p != null && p.dragging()) p.back();
    }

    /** Files dropped on the window: a skin PNG for the Wardrobe. */
    public void dropped(java.util.List<java.nio.file.Path> files) {
        if (shownPage() instanceof LobbyWardrobe w) w.dropped(files);
    }

    public void wheel(float amount) {
        float x = DeckGfx.mouseX(), y = DeckGfx.mouseY();
        if (LobbyKit.blocked()) return;
        if (pop == Pop.BELL && bell.wheel(x, y, amount) || pop != Pop.NONE) return;
        if (chooser && LobbyChooser.wheel(x, y, amount)) return;
        if (socialOpen && social.wheel(x, y, amount)) return;
        LobbyPage p = shownPage();
        if (p != null) p.wheel(x, y, amount);
        else if (DeckHits.top() == null || LobbyPlates.isPlate(DeckHits.top())) LobbyStage.get().zoom(amount);
    }

    public void typed(CharInput in) {
        if (LobbyKit.blocked() || pop != Pop.NONE) return;
        if (socialOpen && social.chr(in)) return;
        LobbyPage p = shownPage();
        if (p != null && p.chr(in)) return;
        int c = in.codepoint();
        if (c >= '1' && c <= '4') go(TABS[c - '1']);               // here and not in key(): a page that is typed into comes first
    }

    public void key(KeyInput in) {
        int k = in.key();
        boolean enter = k == 257 || k == 335;
        if (LobbyKit.key(in)) return;
        if (pop != Pop.NONE) {
            if (k == 256) close();
            else if (enter && pop == Pop.QUIT) quit.quit();
            return;
        }
        LobbyPage p = shownPage();
        if (k == 256) {
            if (socialOpen) { if (!social.back()) social(false); }
            else if (chooser) chooser(false);
            else if (p != null && !p.back()) go(PLAY);
            return;
        }
        if (socialOpen && (social.key(in) || social.typing())) return;
        if (p != null && (p.key(in) || p.typing())) return;
        if (KrovexClientMod.KROVEX_MENU_KEY != null && KrovexClientMod.KROVEX_MENU_KEY.matchesKey(in)) screen(KxMenuScreen.open(title));
        else if (k == 258) go(TABS[Math.floorMod(tab() + (in.hasShift() ? -1 : 1), TABS.length)]);
        else if (enter && p == null) social(true);
    }

    // ------------------------------------------------------------------ frame

    /** Inside the title's Kx frame; {@code since} = seconds since the title appeared (below 0 while the intro still covers it). */
    public void ui(float since) {
        open = this;
        LobbyStage stage = LobbyStage.get();
        LobbyPage p = shownPage();
        stage.view(p == null ? LobbyStage.View.PLAY : p.view());
        Frame f = LobbyKit.frame(0, socialOpen ? 1 : 0, false);
        stage.aside(chooser ? LobbyChooser.W * .7f / f.w() : (f.midX() - f.cx()) / (f.w() / 2));
        drags();
        String top = DeckHits.top();                               // of the frame before
        stage.input(top == null || top.equals(LobbyPlates.THING), p == null && !socialOpen && !busy() && pop == Pop.NONE && !Kx.confirmOpen());
        Kx.rect(0, 0, Kx.W, Kx.H, 0, Kx.BG);
        boolean scene = stage.draw(Kx.c, Kx.mx * Kx.u, Kx.my * Kx.u);
        if (!scene) Kx.rectRaw(0, 0, Kx.W, Kx.H, 0, Kx.backdrop());
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float g = Math.max(1e-3f, Kx.guiScale());
        DeckGfx.begin(Kx.c, Kx.mx * Kx.u / g, Kx.my * Kx.u / g);
        try {
            DeckHits.begin();
            draw(LobbyState.live(scene, chooser), LobbyPlay.live(), since);
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    /** Everything over the 3D picture. */
    void draw(LobbyState s, LobbyPlay.View play, float since) {
        float age = (System.nanoTime() - pageAt) / 1e9f, in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(age / .28f, 0, 1));
        LobbyPage p = shownPage();
        float open = drawer.to(socialOpen ? 1 : 0, DeckAnim.reduced() ? 1 : 260);
        Frame f = LobbyKit.frame(age, open, p != null && p.bar());
        Rect d = f.drawer();
        float slid = d.x() + (1 - open) * (d.w() + 30);            // the drawer's left edge now
        left = chooser ? f.page().x() + LobbyChooser.W + 12 : f.l() + LobbyKit.RAIL_X + LobbyKit.RAIL_W + 10;
        right = Math.min(f.r() - 10, slid - 12);
        DeckGfx.pushAlpha(DeckAnim.reduced() ? 1 : Math.clamp((since + .05f) / .45f, 0, 1));
        DeckGfx.rectGrad(f.l(), f.t(), f.w(), 110, Grad.of(180, 0xBF05060C, 0x0005060C));
        DeckGfx.rectGrad(f.l(), f.b() - 220, f.w(), 220, Grad.of(180, 0x0005060C, 0xA005060C));
        DeckGfx.pushAlpha(s.shown);
        boolean seen = s.shown >= .05f;                            // what cannot be seen while a place loads takes no clicks either
        if (!seen) { }
        else if (p == null) LobbyPlates.draw(this, f, s, left, right);
        else {
            DeckGfx.pushAlpha(in);
            DeckGfx.pushOffset(0, 10 * (1 - in));
            p.draw(f);
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }
        if (!seen) { }
        else if (chooser && s.places != null) LobbyChooser.draw(this, new Rect(f.page().x(), f.page().y(), LobbyChooser.W, f.page().h()), s.places);
        else if (p == null || p.bar()) {
            if (p == null && LobbyTogether.showing()) LobbyTogether.bar(this, f);
            if (p == null) LobbyMatchHud.draw(this, f);
            LobbyPlay.draw(this, f, play);
        }
        footer(f, s, Math.min(f.r() - LobbyKit.MARGIN, slid - 14));
        DeckGfx.popAlpha();
        rail(f, s);
        bar(f, s);
        LobbyCards.song(f, Math.min(f.cx(), island.x() - 12 - LobbyCards.SONG_W / 2), s.song);          // in the middle, or further left when the island needs the room
        if (open > .002f) social.draw(new Rect(slid, d.y(), d.w(), d.h()));
        panels(f, s);
        LobbyTogether.arrivals();
        LobbyMatchHud.news(p != null || chooser);
        String bad = LobbyTogether.news();
        if (!bad.isEmpty() && (p != null || chooser)) LobbyKit.toastFailed(bad);       // else the line stands above the Play bar
        LobbyKit.overlays(f);
        if (p != null && p.dragging()) DeckHits.add("lb:hold", f.l(), f.t(), f.w(), f.h(), Cursor.HAND, null);
        DeckGfx.popAlpha();
    }

    private void panels(Frame f, LobbyState s) {
        if ((pop == Pop.PEOPLE || pop == Pop.GAMES) && !com.krovex.client.lobby.live.LobbyLive.on()) close();     // it ended just now
        if (pop == Pop.NONE) return;
        DeckHits.add("lb:out", f.l(), f.t(), f.w(), f.h(), Cursor.ARROW, this::close);
        float a = popIn();
        DeckGfx.pushAlpha(a);
        DeckGfx.pushOffset(0, (pop == Pop.SOUND || pop == Pop.PEOPLE || pop == Pop.GAMES ? 8 : -8) * (1 - a));
        switch (pop) {
            case BELL -> bell.draw(f, s.notes, s.friendsOn, popX, popY);
            case QUIT -> quit.draw(f, s, popY);
            case SOUND -> LobbyCards.sound(s, popX, popY);
            case PEOPLE -> LobbyTogether.list(this, f, popX, popY);
            case GAMES -> LobbyMatchHud.pick(this, f, popX, popY);
            case YOU -> LobbyPlates.you(this, f, s, popX, popY);
            case TITLE -> LobbyTitles.draw(island.x(), island.y() + island.h() + 8, island.w(), this::close);
            default -> { }
        }
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
        if (pop == Pop.TITLE) DeckHits.add("lb:title", titleAt.x(), titleAt.y(), titleAt.w(), titleAt.h(), Cursor.HAND, this::titles);   // over "lb:out": its own second click
    }

    /** One quiet line at the bottom; its right part ends at {@code edge}, beside an open drawer. */
    private static void footer(Frame f, LobbyState s, float edge) {
        float cy = f.b() - 17, x = f.l() + LobbyKit.MARGIN;
        int ink = 0xB3E2E4EC;
        x += DeckPauseKit.logo(x, cy, 11) + 7;
        String friends = s.friendsOnline <= 0 ? "" : s.friendsOnline == 1 ? " \u00b7 1 friend online" : " \u00b7 " + s.friendsOnline + " friends online";
        DeckType.draw(Style.L_SMALL, "Krovex " + s.version + " \u00b7 Minecraft 1.21.11 \u00b7 Fabric" + friends, x, cy, ink);
        String mojang = "Copyright Mojang AB. Do not distribute!";
        DeckType.drawRight(Style.L_SMALL, mojang, edge, cy, ink);
        if (s.fps > 0) DeckType.drawRight(Style.L_SMALL, s.fps + " FPS \u00b7 ", edge - DeckType.width(Style.L_SMALL, mojang), cy, ink);   // on its own: the number changes, the rest stands still
    }

    // ------------------------------------------------------------------ rail and top bar

    /** The entry that is lit: Servers and Worlds belong to Play. */
    private int tab() {
        if (socialOpen) return 2;
        for (int i = 1; i < TABS.length; i++) if (TABS[i].equals(page)) return i;
        return 0;
    }

    private String toggled = "";
    private long toggledAt;

    /** False for the second press of a double click on an entry that opens and closes: it would close at once what the first one opened. */
    private boolean once(String entry) {
        long now = System.nanoTime();
        if (entry.equals(toggled) && now - toggledAt < 300_000_000L) return false;
        toggled = entry;
        toggledAt = now;
        return true;
    }

    private void rail(Frame f, LobbyState s) {
        float w = LobbyKit.RAIL_W, h = 6 * ITEM + 12 + 13, x = f.l() + LobbyKit.RAIL_X, y = f.t() + (f.h() - h) / 2, iy = y + 6;
        LobbyKit.panel(x, y, w, h, 20);
        DeckHits.add("lb:rail", x, y, w, h, Cursor.ARROW, null);
        int at = tab();
        for (int i = 0; i < TABS.length; i++, iy += ITEM) {
            String to = TABS[i];
            boolean soc = to.equals(SOCIAL);
            LobbyKit.railButton("lb:tab" + i, TAB_ICONS[i], TAB_NAMES[i], x + 6, iy, w - 12, ITEM - 4, i == at && !chooser && pop != Pop.SOUND, soc ? s.news : 0, soc ? () -> { if (once(SOCIAL)) social(!socialOpen); } : () -> go(to));
        }
        DeckGfx.rect(x + 16, iy + 4, w - 32, 1, LobbyKit.white(.14));
        iy += 13;
        LobbyKit.railButton("lb:look", LobbyKit.I_PIN, "Places", x + 6, iy, w - 12, ITEM - 4, chooser, 0, () -> { if (once("places")) chooser(!chooser); });
        float sy = iy + ITEM, bottom = sy + ITEM - 4;
        LobbyKit.railButton("lb:sound", s.master <= 0 ? LobbyKit.I_MUTE : LobbyKit.I_SOUND, "Sound", x + 6, sy, w - 12, ITEM - 4, pop == Pop.SOUND, 0, () -> pop(Pop.SOUND, x + w + 10, bottom));
    }

    /** The island and the title switch in it, where they were drawn last. */
    private Rect island = new Rect(0, 0, 0, 0), titleAt = island;

    /** The logo on the left and the island on the right: the title switch, icons, you, fullscreen and quit in one pill. */
    private void bar(Frame f, LobbyState s) {
        float cy = f.t() + 34, h = 44, lx = f.l() + LobbyKit.MARGIN, lw = DeckPauseKit.logo(lx, cy, 24), step = 35;
        DeckType.draw(Style.P_WORD, "KROVEX CLIENT", lx + lw + 12, cy, LobbyKit.WHITE);

        float name = Math.min(110, DeckType.width(Style.L_ROW, s.name)), you = 26 + 9 + name + 16, rest = 9 + 5 * step + 9 + you + 9 + 2 * step + 6, word = LobbyTitles.wordW(), top = cy + h / 2 + 8;
        boolean wide = 4 + word + rest < f.w() / 2 - LobbyKit.MARGIN - LobbyCards.SONG_W / 2 + 72;       // its word may push the song a little to the left, not more
        float tw = wide ? word : 34, lead = wide ? 4 : 8, w = lead + tw + rest, x = f.r() - LobbyKit.MARGIN - w;
        island = new Rect(x, cy - h / 2, w, h);
        titleAt = new Rect(x + lead, cy - h / 2 + 4, tw, h - 8);
        LobbyKit.island(x, cy - h / 2, w, h);
        LobbyTitles.button(x + lead, cy, wide, pop == Pop.TITLE, this::titles);
        x += lead + tw + 4;
        DeckGfx.rect(x, cy - 10, 1, 20, LobbyKit.white(.18));
        x += 5;
        float ix = x + step / 2;
        float bellX = ix, discordX = ix + step, moreX = ix + 4 * step;
        LobbyKit.icon("lb:bell", LobbyKit.I_BELL, bellX, cy, 34, s.notes.isEmpty() ? "Nothing new" : "Requests and messages", pop == Pop.BELL, s.news, () -> pop(Pop.BELL, bellX + 17, top));
        float hv = LobbyKit.hover("lb:discord");
        boolean dOn = LobbyKit.menuOpen() && menuFor == 'd';
        if (hv > 0 || dOn) DeckGfx.box(discordX - 17, cy - 17, 34, 34, 11, DeckControls.solid(dOn ? LobbyKit.accent(.28) : LobbyKit.white(.11 * hv)), 0, 0);
        DeckGfx.iconFilled(DeckIcons.DISCORD, discordX - 9.5f, cy - 9.5f, 19, hv > .5f ? LobbyKit.WHITE : 0xFFE2E4EC);
        DeckHits.add("lb:discord", discordX - 17, cy - 17, 34, 34, Cursor.HAND, () -> { menuFor = 'd'; LobbyKit.menu(discordX + 17, top, discord(s)); });
        if (DeckHits.isTop("lb:discord")) LobbyKit.tip("Discord", discordX, cy + 17);
        LobbyKit.icon("lb:menu", LobbyKit.I_SLIDERS, ix + 2 * step, cy, 34, s.menuKey.isEmpty() ? "Krovex Menu" : "Krovex Menu (" + s.menuKey + ")", false, 0, () -> title.barAction("Krovex Menu"));
        LobbyKit.icon("lb:gear", LobbyKit.I_GEAR, ix + 3 * step, cy, 34, "Options", false, 0, () -> title.barAction("Options"));
        LobbyKit.icon("lb:more", I_DOTS, moreX, cy, 34, "More", LobbyKit.menuOpen() && menuFor == 'm', 0, () -> { menuFor = 'm'; LobbyKit.menu(moreX + 17, top, more(s)); });

        float ax = x + 5 * step + 4;
        DeckGfx.rect(ax, cy - 10, 1, 20, LobbyKit.white(.18));
        account(s, ax + 5, cy, you, name);
        ax += 5 + you + 4;
        DeckGfx.rect(ax, cy - 10, 1, 20, LobbyKit.white(.18));
        LobbyKit.icon("lb:full", s.fullscreen ? I_WINDOWED : LobbyKit.I_FULL, ax + 4 + step / 2, cy, 34, s.fullscreen ? "Leave fullscreen" : "Fullscreen", false, 0, LobbyShell::fullscreen);
        LobbyKit.icon("lb:x", LobbyKit.I_CLOSE, ax + 4 + step * 1.5f, cy, 34, "Quit Game", pop == Pop.QUIT, 0, () -> quit.ask(top));
    }

    private static final String I_DOTS = "M12 5.700a.700.700 0 1 0 0-1.400.700.700 0 0 0 0 1.400ZM12 12.700a.700.700 0 1 0 0-1.400.700.700 0 0 0 0 1.400ZM12 19.700a.700.700 0 1 0 0-1.400.700.700 0 0 0 0 1.400Z";
    private static final String I_WINDOWED = "M9 4v5H4M15 4v5h5M9 20v-5H4M15 20v-5h5", I_WORLDS = "M4 5h16v14H4zM4 10h16M9 10v9", I_LANG = "M4 5h9M8.500 3v2M6 5c0 4 3 7 6 8M11 5c0 4-3 8-7 9M13 21l4-10 4 10M14.500 17h5",
            I_ACCESS = "M12 6a2 2 0 1 0 0-4a2 2 0 0 0 0 4zM4 8l8 2 8-2M12 10v5l-3 6M12 15l3 6", I_REALMS = "M12 3l8 4v6c0 4-3.500 7-8 8c-4.500-1-8-4-8-8V7z", I_BOX = "M12 3l8 4.500v9L12 21l-8-4.500v-9zM4 7.500l8 4.500 8-4.500M12 12v9";
    private static final String DISCORD = "https://discord.gg/HZk2wXyQRu";
    /** Whose menu is open: 'm' the three dots, 'd' Discord. */
    private char menuFor;

    /** Face and name; opens the account window. */
    private void account(LobbyState s, float x, float cy, float w, float name) {
        float hv = LobbyKit.hover("lb:account");
        if (hv > 0) DeckGfx.box(x, cy - 18, w, 36, 12, DeckControls.solid(LobbyKit.white(.11 * hv)), 0, 0);
        LobbyKit.roundFace(s.skin, s.name, x + 6 + 13, cy, 26, s.online ? LobbyKit.GREEN : LobbyKit.MUTED, 0);
        LobbyKit.text(Style.L_ROW, s.name, x + 6 + 26 + 9, cy, name, LobbyKit.WHITE);
        DeckHits.add("lb:account", x, cy - 18, w, 36, Cursor.HAND, () -> screen(new KxAccountsScreen(title)));
        if (DeckHits.isTop("lb:account")) LobbyKit.tip(s.online ? "Accounts" : "Accounts (you are offline)", x + w / 2, cy + 18);
    }

    private static void fullscreen() {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.getWindow().toggleFullscreen();                         // as the F11 key does
        mc.options.getFullscreen().setValue(mc.getWindow().isFullscreen());
        mc.options.write();
    }

    private List<Entry> more(LobbyState s) {
        MinecraftClient mc = MinecraftClient.getInstance();
        List<Entry> l = new ArrayList<>();
        l.add(new Entry("What's new", LobbyKit.I_LIST, false, () -> screen(new KxUpdateScreen(KxUpdateScreen.State.UPDATED, title))));
        if (s.essential) l.add(new Entry("Essential", LobbyKit.I_ESSENTIAL, false, () -> KxHost.later(() -> EssentialCompat.open(title))));
        l.add(new Entry("Realms", I_REALMS, false, () -> title.act(2)));
        l.add(new Entry("Mods", I_BOX, false, () -> screen(KxMenuScreen.open(title, "Mods"))));
        l.add(new Entry("Resource Packs", I_WORLDS, false, () -> screen(new PackScreen(mc.getResourcePackManager(), m -> {
            mc.options.refreshResourcePacks(m);
            mc.setScreen(title);
        }, mc.getResourcePackDir(), Text.translatable("resourcePack.title")))));
        l.add(new Entry("Language", I_LANG, false, () -> title.barAction("Language")));
        l.add(new Entry("Accessibility", I_ACCESS, false, () -> title.barAction("Accessibility")));
        l.add(new Entry("Credits", LobbyKit.I_STAR, false, () -> title.openCredits()));
        if (!KxPrefs.get().lobbyQuitAsk) l.add(new Entry("Ask before quitting", LobbyKit.I_CHECK, false, () -> {
            KxPrefs.get().lobbyQuitAsk = true;
            KxPrefs.get().save();
            LobbyKit.toast("Krovex asks before it quits again");
        }));
        return l;
    }

    private static List<Entry> discord(LobbyState s) {
        List<Entry> l = new ArrayList<>();
        l.add(new Entry("Join the Krovex Discord", LobbyKit.I_PEOPLE, false, () -> Util.getOperatingSystem().open(URI.create(DISCORD))));
        boolean on = s.discord == DiscordPresence.Link.SHOWN || s.discord == DiscordPresence.Link.WAITING;
        if (s.discord == DiscordPresence.Link.OFF_IN_LAUNCHER)
            l.add(new Entry("Show what I play: off", LobbyKit.I_CLOSE, false, () -> LobbyKit.toast("Turned off in the Krovex launcher's settings")));
        else if (s.discord != DiscordPresence.Link.UNAVAILABLE)
            l.add(new Entry(on ? "Show what I play: on" : "Show what I play: off", on ? LobbyKit.I_CHECK : LobbyKit.I_CLOSE, false, () -> {
                var modules = KrovexClientMod.moduleStateStore();
                modules.stateFor(DiscordPresence.ID).setEnabled(!on);
                modules.save();
                LobbyKit.toast(on ? "Discord no longer shows what you play" : "Discord shows what you play");
            }));
        return l;
    }
}
