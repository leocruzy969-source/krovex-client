package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

/**
 * Draws the skin changer of every title but the Lobby, laid out like the Lobby's Wardrobe: you in the middle over the title's
 * own background, in the skin you try on, and at the bottom the same shelf: your skins, other players' skins and saved outfits
 * ({@link LobbySkinShelf}), then Minecraft's capes and the Krovex cosmetics ({@link LobbyWearing}).
 * {@code gui.kx.screens.KxSkinsScreen} is the screen around it.
 */
public final class DeckSkins {
    /** The tabs: first those of the shelf as it counts them, then what is worn over the skin. */
    private static final String[] TABS = {"Skins", "Get a skin", "Outfits", "Minecraft capes", "Krovex capes", "Wings", "Hats", "Pets", "Trails"};
    private static final int WORN = 3, KROVEX_CAPES = 4;
    private static final float TURN_SECONDS = 16;
    /** In skin pixels: from the soles to the top of the highest hat, and from the middle to the tip of a wing. */
    private static final float TALL = 41, WIDE = 20;
    /** The biggest a skin pixel gets, and the room for the name under the feet. */
    private static final float BIGGEST = 13.5f, PLATE = 84;
    private static final String TURN = "skins:turn";

    private final LobbyCloset closet;
    final LobbySkinShelf shelf;
    final LobbyWearing wearing;
    private final Runnable cosmetics, close;
    private final SkinFigure figure = new SkinFigure();
    private int tab;
    private float yaw = 24, spin, lastX;
    private boolean turning;
    private long restUntil;                                            // turned by hand: it stays like that for a moment

    /** {@code accounts} / {@code cosmetics} open the account window / the Cosmetics page, {@code close} goes back to the title. */
    public DeckSkins(Runnable accounts, Runnable cosmetics, Runnable close) {
        this(new LobbyCloset.Live(new LobbyCloset.Figure() {                            // SkinFigure below reads what is tried on from the shelf
            @Override public void turn(float degrees) { }
            @Override public void turnBack() { }
            @Override public void poke() { }
            @Override public void emote(int index) { }
            @Override public void skin(LobbyCloset.Cloth pixels, boolean slim, net.minecraft.entity.player.SkinTextures textures) { }
            @Override public void accounts() { accounts.run(); }
        }), cosmetics, close);
    }

    DeckSkins(LobbyCloset closet, Runnable cosmetics, Runnable close) {
        this.closet = closet;
        this.cosmetics = cosmetics;
        this.close = close;
        shelf = new LobbySkinShelf(closet);
        wearing = new LobbyWearing(closet, shelf.skins, this::showBack);
    }

    public void open() {
        wearing.open();
        shelf.open();
        tab(tab);
    }

    /** {@code away} = it comes back soon: a skin that is tried on stays on. */
    public void closed(boolean away) {
        wearing.close();
        shelf.close(away);
        LobbyKit.closeAll();
        LobbyKit.held(false);
        turning = false;
    }

    private void tab(int i) {
        if (tab >= WORN && i < WORN) wearing.close();
        tab = i;
        if (i < WORN) shelf.tab(i);
        else {
            shelf.outfits.close();
            if (slot(i) <= LobbyWearing.WINGS && wearing.worn(slot(i), which(i))) showBack();
        }
    }

    private static int slot(int tab) { return tab <= KROVEX_CAPES ? LobbyWearing.CAPE : tab - KROVEX_CAPES; }
    private static int which(int tab) { return tab == WORN ? LobbyWearing.MINECRAFT : tab == KROVEX_CAPES ? LobbyWearing.KROVEX : LobbyWearing.BOTH; }

    /** Turns you so that a cape or wings can be seen, unless they can be already, and leaves you like that for a moment. */
    private void showBack() {
        float now = ((yaw + spin) % 360 + 360) % 360;
        if (Math.abs(now - 180) > 70) spin += (205 - now + 360) % 360;
        restUntil = System.nanoTime() + 6_000_000_000L;
    }

    // ------------------------------------------------------------------ drawing

    /** Inside a deck frame. {@code name}, {@code line} = the account you play with; {@code age} = seconds since the window opened. */
    public void draw(String name, String line, float age) {
        closet.tick();
        LobbyKit.Frame f = LobbyKit.frame(age);
        float m = LobbyKit.MARGIN;
        var r = new LobbyKit.Rect(f.l() + m, f.b() - m - LobbyKit.SHELF_H, f.w() - 2 * m, LobbyKit.SHELF_H);
        float in = DeckAnim.reduced() ? 1 : DeckAnim.out(Math.clamp(age / .4f, 0, 1));
        DeckGfx.pushAlpha(in);
        try {
            you(name, line, f, r);
            top(f);
            DeckGfx.pushOffset(0, (1 - in) * 24);
            LobbyKit.Rect row = LobbyKit.shelf("skins", r, TABS, tab, this::tab);
            float end = LobbyWearing.marks(r, TABS, tab, i -> i >= WORN && wearing.worn(slot(i), which(i)));
            if (tab < WORN) shelf.row(row);
            else {
                wearing.row(slot(tab), which(tab), row);
                wearing.tools(r, end + 16);
                wearing.pop(r);
            }
            DeckGfx.popOffset();
        } finally {
            DeckGfx.popAlpha();
        }
        LobbyKit.overlays(f);
    }

    private void top(LobbyKit.Frame f) {
        float cy = f.t() + 38, x = f.r() - LobbyKit.MARGIN;
        LobbyKit.title("skins:back", "Skins", f.l() + LobbyKit.MARGIN + 6, cy, close);
        float bw = LobbyKit.buttonW("Done", null) + 14, cw = LobbyKit.buttonW("Cosmetics", LobbyKit.I_CAPE) + 6;
        LobbyKit.button("skins:done", "Done", null, x - bw, cy - 18, bw, 36, LobbyKit.Look.PRIMARY, close);
        LobbyKit.button("skins:cosmetics", "Cosmetics", LobbyKit.I_CAPE, x - bw - 10 - cw, cy - 18, cw, 36, LobbyKit.Look.GLASS, cosmetics);
    }

    private void you(String name, String line, LobbyKit.Frame f, LobbyKit.Rect r) {
        float cx = f.cx(), y = f.t() + 64, room = r.y() - y - PLATE, unit = Math.min(BIGGEST, Math.min(room / TALL, f.w() / 60)), feet = y + (room + TALL * unit) / 2;
        turn(r.x(), y, r.w(), r.y() - y);
        // light behind the figure, so dark skins stand out on dark titles too, and the ground it stands on
        DeckGfx.radial(cx, feet - 16 * unit, unit * 46, unit * 50, new int[] {LobbyKit.white(.16), LobbyKit.white(.055), LobbyKit.white(0)}, new double[] {0, .5, 1});
        DeckGfx.radial(cx, feet, unit * 22, unit * 4.4f, new int[] {DeckTheme.a(DeckTheme.INK, .62), DeckTheme.a(DeckTheme.INK, .25), DeckTheme.a(DeckTheme.INK, 0)}, new double[] {0, .55, 1});
        LobbySkins.Trying t = shelf.skins.trying;
        LobbyCloset.Me me = closet.me();
        // everything you wear stays on while a skin is tried on; no cape shows when the game would not show one either
        boolean shown = closet.capeShown();
        LobbyCloset.Look look = shown ? closet.look() : closet.look().cape(-1);
        LobbyCloset.Cloth cape = shown ? closet.minecraftCape() : null;
        if (t != null) figure.draw(closet, t.cloth(), t.slim(), look, cape, yaw, cx, feet, unit);
        else if (me != null) figure.draw(closet, me.skin(), me.slim(), look, cape, yaw, cx, feet, unit);
        plate(name, t == null ? line : "Trying on " + t.name(), t != null, cx, feet + 22 + unit);
        beside(cx, feet - 16 * unit, Math.max(190, (WIDE + 4) * unit));
    }

    /** Your name as in the Lobby: no box, a small K in front, a short accent line and the status under it. */
    private static void plate(String name, String line, boolean trying, float cx, float cy) {
        String shown = LobbyKit.fit(Style.L_TITLE, name, 360), under = LobbyKit.fit(Style.L_SUB, line, 360);
        float w = DeckType.width(Style.L_TITLE, shown), x = cx - (w + 24) / 2;
        // a soft dark patch instead of a box: the title behind may be bright
        DeckGfx.radial(cx, cy + 12, w + 190, 96, new int[] {DeckTheme.a(0x05060C, .5), DeckTheme.a(0x05060C, .3), DeckTheme.a(0x05060C, 0)}, new double[] {0, .5, 1});
        DeckPauseKit.logo(x, cy, 17);
        DeckType.draw(Style.L_TITLE, shown, x + 24, cy, LobbyKit.WHITE);
        DeckGfx.box(cx - 14, cy + 16, 28, 2, 1, DeckControls.solid(LobbyKit.accent()), 0, 0);
        DeckType.drawCentre(Style.L_SUB, under, cx, cy + 30, trying ? LobbyKit.WHITE : LobbyKit.TEXT_2);
    }

    /** Round buttons on both sides of you, the same as in the Wardrobe. */
    private void beside(float cx, float cy, float d) {
        LobbyCloset.Look l = closet.look();
        boolean share = closet.flag("online", true), bare = l.cape() < 0 && l.wings() + l.hat() + l.pet() + l.trail() == 0;
        LobbyKit.roundButton("skins:round", LobbyKit.I_TURN, cx - d, cy - 28, 42, "Turn around", false, () -> { spin = 180; restUntil = System.nanoTime() + 4_000_000_000L; });
        LobbyKit.roundButton("skins:none", LobbyThumbs.I_NONE, cx - d, cy + 28, 42, bare ? "You wear no cosmetics" : "Take all cosmetics off", false,
                bare ? null : () -> closet.wear(new LobbyCloset.Look(-1, l.colour(), 0, 0, 0, 0, l.sky()), true));
        LobbyKit.roundButton("skins:share", LobbyKit.I_SHARE, cx + d, cy - 28, 42, share ? "Other Krovex players see your cosmetics" : "Only you see your cosmetics", share, () -> closet.flag("online", true, !share));
        LobbyKit.roundButton("skins:save", LobbyKit.I_SAVE, cx + d, cy + 28, 42, "Save this look", false, () -> { if (closet.saveOutfit()) LobbyKit.toast("Saved in Outfits"); });
    }

    /** The figure turns by itself; dragging anywhere around it turns it by hand. */
    private void turn(float x, float y, float w, float h) {
        float mx = DeckGfx.mouseX(), dt = DeckGfx.dtMs() / 1000;
        long now = System.nanoTime();
        if (turning && !LobbyKit.held()) { turning = false; restUntil = now + 2_500_000_000L; }
        if (turning) {
            yaw += (mx - lastX) * .6f;
            spin = 0;
        } else if (spin > 0) {
            float step = DeckAnim.reduced() ? spin : Math.min(spin, Math.max(spin * 9, 20) * dt);
            yaw += step;
            spin -= step;
        } else if (now > restUntil && !DeckAnim.reduced()) yaw += dt * 360 / TURN_SECONDS;
        yaw %= 360;
        lastX = mx;
        DeckHits.add(TURN, x, y, w, h, Cursor.HAND, () -> {
            if (wearing.popped()) { wearing.back(); return; }          // a click beside the small panel only closes it
            turning = true;
            lastX = DeckGfx.mouseX();
        });
    }

    // ------------------------------------------------------------------ input

    /** A left press. */
    public void press() {
        LobbyKit.held(true);
        if (DeckHits.live() && !TURN.equals(DeckHits.top())) Kx.blip();
        DeckHits.press();
    }

    /** The left button was let go. */
    public void release() { LobbyKit.held(false); }

    public void wheel(float amount) {
        if (LobbyKit.blocked()) return;
        if (tab < WORN) shelf.wheel(DeckGfx.mouseX(), DeckGfx.mouseY(), amount);
        else wearing.wheel(DeckGfx.mouseX(), DeckGfx.mouseY(), amount);
    }

    public void key(KeyInput in) {
        if (LobbyKit.key(in) || LobbyKit.blocked() || tab < WORN && shelf.key(in)) return;
        if (in.key() == 256 && !(tab < WORN ? shelf.back() : wearing.back() || untry())) close.run();
    }

    private boolean untry() {
        if (shelf.skins.trying == null) return false;
        shelf.skins.stopTrying();
        return true;
    }

    public void type(CharInput in) {
        if (tab < WORN && !LobbyKit.blocked() && in.isValidChar()) shelf.type(in);
    }

    /** Files dropped on the window: a PNG goes to the skins. */
    public void dropped(List<Path> files) {
        for (Path p : files) if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
            tab(0);
            shelf.skins.add(p);
            return;
        }
    }
}
