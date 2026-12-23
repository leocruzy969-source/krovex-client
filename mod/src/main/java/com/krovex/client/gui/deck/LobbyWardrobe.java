package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.screens.KxAccountsScreen;
import com.krovex.client.lobby.LobbyStage;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.entity.player.SkinTextures;

/**
 * You in the middle of the scene, round buttons beside you, and at the bottom one shelf: cosmetics, emotes, skins and saved
 * outfits, each a row of cards. Dragging the scene turns you.
 */
final class LobbyWardrobe implements LobbyPage {
    /** The tabs: first the slots of {@link LobbyWearing}, then those of {@link LobbySkinShelf}. */
    private static final String[] TABS = {"Cape", "Wings", "Hat", "Pet", "Trail", "Emotes", "Skins", "Get a skin", "Outfits"};
    private static final int SKINS = 6;
    private static final String TURN = "wr:turn";

    private final LobbyCloset closet;
    final LobbyWearing wearing;
    final LobbySkinShelf shelf;
    private int tab;
    /** {@code turned} = you know by now that dragging turns you. */
    private boolean turning, turned, moved;
    private float lastX;
    /** How far you are turned away from the camera, in degrees. */
    private float facing;

    LobbyWardrobe() { this(new LobbyCloset.Live(new You())); }

    LobbyWardrobe(LobbyCloset closet) {
        this.closet = closet;
        shelf = new LobbySkinShelf(closet);
        wearing = new LobbyWearing(closet, shelf.skins, this::showBack);
    }

    /** You, standing in the lobby. */
    private static final class You implements LobbyCloset.Figure {
        @Override public void turn(float degrees) { LobbyStage.get().people().turn(degrees); }
        @Override public void turnBack() { LobbyStage.get().people().turnBack(); }
        @Override public void poke() { LobbyStage.get().people().poke(); }
        @Override public void emote(int index) { LobbyStage.get().people().emote(index); }
        @Override public void skin(LobbyCloset.Cloth pixels, boolean slim, SkinTextures textures) { LobbyStage.get().people().trySkin(textures); }
        @Override public void accounts() {
            LobbyShell shell = LobbyShell.get();
            if (shell != null) shell.screen(new KxAccountsScreen(shell.title()));
        }
    }

    @Override public LobbyStage.View view() { return LobbyStage.View.WARDROBE; }

    @Override public void show(boolean on) {
        turning = false;
        facing = 0;
        if (on) {
            wearing.open();
            shelf.open();
        } else {
            wearing.close();
            shelf.close();
            closet.tryOn(null, false);
            closet.turnBack();
        }
    }

    @Override public void draw(LobbyKit.Frame f) {
        closet.tick();
        LobbyKit.Rect r = f.shelf();
        turn(r.x(), f.page().y(), r.w(), r.y() - f.page().y());
        beside(f.cx(), (f.page().y() + r.y()) / 2);
        float in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(f.age() / .45f, 0, 1));
        DeckGfx.pushAlpha(in);
        DeckGfx.pushOffset(0, (1 - in) * 24);
        LobbyKit.Rect row = LobbyKit.shelf("wardrobe", r, TABS, tab, this::tab);
        float end = LobbyWearing.marks(r, TABS, tab, i -> i < SKINS && wearing.worn(i, LobbyWearing.BOTH));
        if (tab < SKINS) {
            wearing.row(tab, row);
            wearing.tools(r, end + 16);
            wearing.pop(r);
        } else shelf.row(row);
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    void tab(int i) {
        if (tab < SKINS && i >= SKINS) wearing.close();
        if (i >= SKINS && facing != 0) { facing = 0; closet.turnBack(); }      // faces are what one looks at there
        tab = i;
        if (i >= SKINS) shelf.tab(i - SKINS);
        else shelf.outfits.close();
    }

    /** The Skins tab. */
    void skins() { tab(SKINS); }

    private void turnBy(float degrees) {
        facing += degrees;
        closet.turn(degrees);
    }

    /** Turns you so that a cape or wings can be seen, unless they can be already. */
    private void showBack() {
        float now = facing - 360 * Math.round(facing / 360);
        if (Math.abs(now) < 100) turnBy((now < 0 ? -155 : 155) - now);
    }

    /** Round buttons on both sides of you. */
    private void beside(float cx, float cy) {
        float d = 224, s = 44, up = cy - 29, low = cy + 29;
        LobbyCloset.Look l = closet.look();
        boolean share = closet.flag("online", true), bare = l.cape() < 0 && l.wings() + l.hat() + l.pet() + l.trail() == 0;
        LobbyKit.roundButton("wr:round", LobbyKit.I_TURN, cx - d, up, s, "Turn around", false, () -> turnBy(180));
        LobbyKit.roundButton("wr:none", LobbyThumbs.I_NONE, cx - d, low, s, bare ? "You wear nothing from here" : "Take everything off", false,
                bare ? null : () -> closet.wear(new LobbyCloset.Look(-1, l.colour(), 0, 0, 0, 0, l.sky()), true));
        LobbyKit.roundButton("wr:share", LobbyKit.I_SHARE, cx + d, up, s, share ? "Other Krovex players see your look" : "Only you see your look", share, () -> closet.flag("online", true, !share));
        LobbyKit.roundButton("wr:save", LobbyKit.I_SAVE, cx + d, low, s, "Save this look", false, shelf.outfits::save);

        float hint = LobbyKit.ease("wr:hint", !turned, 400);
        if (hint < .02f) return;
        String t = "Drag to turn";
        float tw = DeckType.width(Style.L_SUB, t) + 24;
        DeckGfx.pushAlpha(hint);
        DeckGfx.box(cx - d - tw / 2, low + 34, tw, 26, 13, DeckControls.solid(DeckTheme.a(0x05070F, .62)), LobbyKit.white(.12), 0);
        DeckType.drawCentre(Style.L_SUB, t, cx - d, low + 47, LobbyKit.TEXT_2);
        DeckGfx.popAlpha();
    }

    /** The free middle: dragging turns you, a click makes you wave. */
    private void turn(float x, float y, float w, float h) {
        float mx = DeckGfx.mouseX();
        if (turning) {
            if (closet.pressed()) {
                if (mx != lastX) { turnBy((mx - lastX) * .6f); turned = moved = true; }
            } else {
                turning = false;
                if (!moved) closet.poke();
            }
        }
        lastX = mx;
        DeckHits.add(TURN, x, y, w, h, Cursor.HAND, () -> {
            if (wearing.popped()) { wearing.back(); return; }          // a click beside the small panel only closes it
            turning = true;
            moved = false;
            lastX = DeckGfx.mouseX();
        });
    }

    /** Files dropped on the window: a PNG goes to the skins. */
    boolean dropped(List<Path> files) {
        for (Path p : files) if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
            skins();
            shelf.skins.add(p);
            return true;
        }
        return false;
    }

    @Override public boolean dragging() { return turning && moved || wearing.dragging(); }
    @Override public boolean key(KeyInput in) { return tab >= SKINS && shelf.key(in); }
    @Override public boolean typing() { return tab >= SKINS && shelf.typing(); }
    @Override public boolean chr(CharInput in) { return tab >= SKINS && shelf.type(in); }

    @Override public boolean wheel(float mx, float my, float amount) {
        return tab < SKINS ? wearing.wheel(mx, my, amount) : shelf.wheel(mx, my, amount);
    }

    @Override public boolean back() {
        if (turning) { turning = false; return true; }
        return tab < SKINS ? wearing.back() : shelf.back();
    }
}
