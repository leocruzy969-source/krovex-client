package com.krovex.client.gui.kx.screens.pause;

import com.krovex.client.gui.deck.DeckAnim;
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
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.screens.KxHost;
import com.krovex.client.gui.kx.screens.KxSocialScreen;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.EditGameRulesScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.rule.GameRules;

import java.util.ArrayList;
import java.util.List;

import static com.krovex.client.gui.deck.DeckPauseKit.P_DARK;
import static com.krovex.client.gui.deck.DeckPauseKit.P_ICON;
import static com.krovex.client.gui.deck.DeckPauseKit.P_MUTED;
import static com.krovex.client.gui.deck.DeckPauseKit.P_TEXT;
import static com.krovex.client.gui.deck.DeckPauseKit.P_TEXT_2;

/**
 * The new pause screen, a copy of the reference pause screen with Krovex branding (design/pause-new/ref/ss12.png):
 * blurred world with a neutral darkening, a top bar (K logo + "KROVEX CLIENT", Social, Cosmetics / Settings icons, name and
 * head), a big player model at about 35% of the width whose lower body fades out, a small name card above its head,
 * see-through glass cards in the bottom-left corner (PauseWidgets) and the menu column on the right without a panel.
 * Neutral greys everywhere; only the theme accent (Back to Game, play button, progress, equaliser) follows the menu
 * theme, and the exit button is a fixed red. Drawing is the new menu's deck engine (gui.deck, Poppins on this screen
 * only); Kx draws the 3D model and the skin heads between the deck passes. The screen stays
 * {@link com.krovex.client.gui.kx.screens.KxPauseScreen} (vanilla's GameMenuScreen): every row presses the REAL
 * vanilla button through KxHost, so behaviour and keyboard / narrator stay vanilla.
 */
public final class PauseNew implements PauseLook {
    private final Screen screen;
    private boolean moreOpen;
    private float moreX, moreY, moreW, moreH;

    public PauseNew(Screen screen) {
        this.screen = screen;
        PauseWidgets.cancelSeek();
    }

    /** True when the pause look is drawn with the deck: New, Spotlight or Dock (not Krovex classic). */
    public static boolean enabled() { return !KxPrefs.STYLE_CLASSIC.equals(KxPrefs.get().pauseStyle); }

    /** Spotlight look: same menu, no blur and no drawn model; the camera turns round to look at your real player (PauseCam). */
    public static boolean spotlight() { return KxPrefs.STYLE_SPOTLIGHT.equals(KxPrefs.get().pauseStyle); }

    /** True while the More popup is open (a press anywhere then goes to the deck first, which closes it). */
    @Override public boolean moreOpen() { return moreOpen; }

    /** Escape: closes the More popup first. Returns true when it handled the key. */
    @Override public boolean escape() {
        if (moreOpen) { moreOpen = false; return true; }
        return false;
    }

    // ------------------------------------------------------------------ icons (24x24 SVG paths, stroke)

    private static final String I_PEOPLE = "M9 12a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7ZM2.5 20a6.5 6.5 0 0 1 13 0M16 5.3a3.5 3.5 0 0 1 0 6.4M18.5 14.6a6.5 6.5 0 0 1 3 5.4";
    static final String I_BRUSH = "M14.5 5.5l4 4M4 20l1.2-4.8L15.6 4.8a2.1 2.1 0 0 1 3 0l.6.6a2.1 2.1 0 0 1 0 3L8.8 18.8z";
    static final String I_SLIDERS = "M4 8h9M18 8h2M15.5 5.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5zM4 16h2M11 16h9M8.5 13.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z";
    private static final String I_GEAR = "M12 9a3 3 0 1 0 0 6a3 3 0 0 0 0-6zM12 2.5l1.6 2.6 3-.7.7 3 2.6 1.6-1.5 2.5 1.5 2.5-2.6 1.6-.7 3-3-.7L12 21.5l-1.6-2.6-3 .7-.7-3-2.6-1.6 1.5-2.5-1.5-2.5 2.6-1.6.7-3 3 .7z";
    static final String I_WORLD = "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM3 12h18M12 3c3.5 3.5 3.5 14.5 0 18M12 3c-3.5 3.5-3.5 14.5 0 18";
    private static final String I_HOST = "M4.5 10a10.5 10.5 0 0 1 15 0M7.8 13.5a6 6 0 0 1 8.4 0M11 17.2a1.5 1.5 0 0 1 2 0M12 19.5h.01";
    private static final String I_STAR = "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.8L12 16.8l-5.2 2.8 1-5.8-4.3-4.1 5.9-.8z";
    private static final String I_STATS = "M6 5h3.5v14H6zM14.5 5H18v14h-3.5z";
    static final String I_ESSENTIAL = "M12 3l2.4 6.6L21 12l-6.6 2.4L12 21l-2.4-6.6L3 12l6.6-2.4z";
    private static final String I_MORE = "M12 5.5h.01M12 12h.01M12 18.5h.01";
    private static final String I_EXIT = "M10 12h11M17.5 8.5L21 12l-3.5 3.5M14 5.3A8 8 0 1 0 14 18.7";

    // ------------------------------------------------------------------ the real vanilla buttons

    /** The pause screen's vanilla buttons by meaning (null = not there); {@code rest} = every other vanilla or mod button. */
    record Buttons(ClickableWidget back, ClickableWidget exit, ClickableWidget options, ClickableWidget lan,
                   ClickableWidget adv, ClickableWidget stats, List<ClickableWidget> rest) {
        static Buttons of(Screen screen) {
            List<ClickableWidget> all = new ArrayList<>();
            for (ClickableWidget w : KxHost.widgets(screen)) {
                if (!(w instanceof PressableWidget) || !w.visible) continue;
                if (w.getMessage().getString().matches("<[A-Za-z0-9_.:-]+>")) continue;   // Essential placeholders
                all.add(w);
            }
            ClickableWidget back = KxHost.find(all, "menu.returnToGame");
            ClickableWidget exit = KxHost.find(all, "menu.returnToMenu");
            if (exit == null) exit = KxHost.find(all, "menu.disconnect");
            ClickableWidget options = KxHost.find(all, "menu.options");
            ClickableWidget lan = KxHost.find(all, "menu.shareToLan");
            ClickableWidget adv = KxHost.find(all, "gui.advancements");
            ClickableWidget stats = KxHost.find(all, "gui.stats");
            ClickableWidget essentialWidget = EssentialCompat.loaded() ? EssentialCompat.essentialWidget(all) : null;
            List<ClickableWidget> rest = new ArrayList<>();
            for (ClickableWidget w : all)
                if (w != back && w != exit && w != options && w != lan && w != adv && w != stats && w != essentialWidget) rest.add(w);
            return new Buttons(back, exit, options, lan, adv, stats, rest);
        }
    }

    // ------------------------------------------------------------------ deck helpers

    /** A picture drawn between the deck passes: design rect (offset baked in) and the same rect in Kx units. */
    static final class Pic {
        float dx, dy, dw, dh, r, kx, ky, kw, kh;
    }

    /** Records a picture rect (call inside a deck frame, with the current offset). */
    static Pic pic(float x, float y, float w, float h, float r) {
        Pic p = new Pic();
        p.dx = x + DeckGfx.offsetX();
        p.dy = y + DeckGfx.offsetY();
        p.dw = w;
        p.dh = h;
        p.r = r;
        float u = Math.max(1e-4f, Kx.u), s = DeckGfx.s();
        p.kx = DeckGfx.physX(x) / u;
        p.ky = DeckGfx.physY(y) / u;
        p.kw = w * s / u;
        p.kh = h * s / u;
        return p;
    }

    /** Entrance curve: 0 -> 1 over {@code dur} s from t = 0 (the deck's ease-out); 1 with Reduce animations. */
    static float ease(float t, float dur) {
        if (DeckPauseKit.reduced()) return 1;
        return DeckAnim.out(Math.max(0, Math.min(1, t / dur)));
    }

    private static int dark(double a) { return DeckTheme.a(P_DARK, a); }
    private static int white(double a) { return DeckTheme.a(0xFFFFFF, a); }

    // ------------------------------------------------------------------ frame

    /** Layout of this frame (design px), worked out in the first deck pass. */
    private float wx, wy, ww, wh, colX, colW, cardsX, cardsBottom, mCx, mTop, mK;
    private boolean showCards;
    /** Model placement in Kx units: anchor (head top centre + per block), clip box, drag area. */
    private Pic modelAnchor, modelBox, modelDrag;
    private Pic accountHead, brushPic, slidersPic, newsPic;
    private float moreAnchorX, moreAnchorY;

    /**
     * One frame, inside Kx.begin / Kx.end (KxHost.render). Deck pass 1 (darkening, layout), the Kx model, deck pass 2
     * (fade over the model's lower body, name card, top bar, cards, menu column), the Kx pictures (skin heads,
     * tooltips), deck pass 3 (the More popup on top of everything), and last the Kx corner switch.
     */
    @Override public void ui(float t) {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean spot = spotlight();
        if (spot) com.krovex.client.features.PauseCam.keepAlive();

        // the More popup is a modal: while it is open the Kx parts (model drag, corner switch) take no input
        if (moreOpen) Kx.modalComing();

        // ---- vanilla buttons, sorted into rows
        Buttons sorted = Buttons.of(screen);
        ClickableWidget back = sorted.back, exit = sorted.exit, options = sorted.options, lan = sorted.lan, adv = sorted.adv, stats = sorted.stats;
        List<ClickableWidget> rest = sorted.rest;
        if (rest.isEmpty()) moreOpen = false;

        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float gs = Math.max(1e-3f, Kx.guiScale());
        double gmx = Kx.mx * Kx.u / gs, gmy = Kx.my * Kx.u / gs;
        modelAnchor = modelBox = modelDrag = null;
        accountHead = brushPic = slidersPic = newsPic = null;

        // ---- deck pass 1: darkening + layout
        DeckGfx.begin(Kx.c, gmx, gmy);
        try {
            DeckSocial.titleHits();
            backdrop(t);
        } finally {
            DeckGfx.end();
        }

        // ---- Kx: the big player model (above the darkening, below everything else)
        if (modelAnchor != null) {
            PauseModel.drawModel(modelAnchor.kx, modelAnchor.ky, modelAnchor.kw,
                    modelBox.kx, modelBox.ky, modelBox.kw, modelBox.kh,
                    modelDrag.kx, modelDrag.ky, modelDrag.kw, modelDrag.kh, !moreOpen);
        }

        // ---- deck pass 2: fade, name card, top bar, cards, column
        DeckGfx.begin(Kx.c, gmx, gmy);
        try {
            front(mc, t, back, exit, options, lan, adv, stats, rest);
        } finally {
            DeckGfx.end();
        }

        // ---- Kx: skin heads (textures) and tooltips
        if (accountHead != null) KxAccount.face(accountHead.kx, accountHead.ky, accountHead.kw);
        if (newsPic != null) {
            Kx.pushAlpha(ease(t, .3f));
            TitleStyle.news(newsPic.kx, newsPic.ky);
            Kx.popAlpha();
        }
        PauseWidgets.drawPictures();
        if (!moreOpen) {
            if (brushPic != null && DeckHits.isTop("pause:brush")) Kx.tip("Cosmetics", brushPic.kx, brushPic.ky + brushPic.kh + 4, false);
            if (slidersPic != null && DeckHits.isTop("pause:sliders")) Kx.tip("Krovex settings", slidersPic.kx, slidersPic.ky + slidersPic.kh + 4, false);
            PauseWidgets.tips();
        }

        // ---- deck pass 3: the More popup on top of everything
        DeckGfx.begin(Kx.c, gmx, gmy);
        try {
            if (moreOpen) more(rest);
        } finally {
            DeckHits.applyCursor();
            DeckGfx.end();
        }

        PauseStyle.draw();   // replaces the Custom menu corner switch here
    }

    /** Left button press (from the screen, between frames). True when the deck took it (it then never reaches Kx). */
    @Override public boolean mouseClicked() {
        String top = DeckHits.top();
        if (moreOpen) {
            if (top != null && top.startsWith("pause:more:")) DeckHits.press();
            else moreOpen = false;                     // a press outside the popup only closes it
            return true;
        }
        return DeckHits.press();
    }

    // ------------------------------------------------------------------ pass 1: background + layout

    private void backdrop(float t) {
        // the deck frame always covers the whole window: at least 1280 wide and 800 high
        float[] win = DeckGfx.window();
        wx = win[0]; wy = win[1]; ww = win[2]; wh = win[3];
        float wr = wx + ww, wb = wy + wh;
        KxPrefs prefs = KxPrefs.get();

        boolean spot = spotlight();
        if (spot) {
            // Spotlight: the world stays sharp; only a soft shade where the text and cards are
            DeckGfx.rect(wx, wy, ww, wh, dark(.08));
            DeckGfx.rectGrad(wx + ww * .45f, wy, ww * .55f, wh, Grad.of(90, dark(0), dark(.62)));
            DeckGfx.rectGrad(wx, wy, ww, 110, Grad.of(180, dark(.42), dark(0)));
            DeckGfx.rectGrad(wx, wb - 300, ww * .45f, 300, Grad.of(180, dark(0), dark(.40)));
        } else {
        // neutral darkening over the blurred world (no theme tint), a little more behind the column
        DeckGfx.rect(wx, wy, ww, wh, dark(prefs.reduceBlur ? .86 : .34));
        DeckGfx.rectGrad(wx + ww * .5f, wy, ww * .5f, wh, Grad.of(90, dark(0), dark(.28)));
        DeckGfx.rectGrad(wx, wy, ww, 90, Grad.of(180, dark(.30), dark(0)));
        }

        // column on the right (no panel), cards in the bottom-left corner
        float colMargin = ww >= 1400 ? 64 : 44;
        colW = Math.clamp(ww * .245f, 300, 360);
        colX = wr - colMargin - colW;
        cardsX = wx + 22;
        cardsBottom = wb - 23;
        showCards = PauseWidgets.neededHeight() > 0;
        if (spot) {
            // no drawn model: the name card floats above your real player's head
            mK = 0;
            mCx = wx + .30f * ww; mTop = wy + .24f * wh;
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player != null) {
                var e = mc.player;
                float[] o = new float[2];
                if (com.krovex.client.visuals.Puddles.project(e.getX(), e.getY() + e.getHeight() + .62, e.getZ(), o)
                        && o[0] > -.2f && o[0] < 1.2f && o[1] > -.2f && o[1] < 1.2f) {
                    float px = o[0] * Kx.W * Kx.u, py = o[1] * Kx.H * Kx.u;     // window pixels
                    mCx = (px - DeckGfx.physX(0)) / DeckGfx.s();
                    mTop = (py - DeckGfx.physY(0)) / DeckGfx.s();
                }
            }
            mCx = Math.clamp(mCx, wx + 120, colX - 120);
            mTop = Math.clamp(mTop, wy + 110, wb - 120);
            return;
        }

        // model: about 35% of the width, a block = .54 of the height; it shrinks first, then the cards drop
        float k0 = .54f * wh, hi = colX - 28;
        float lo = showCards ? cardsX + PauseWidgets.CARD_W + 12 : wx + 30;
        // the figure (arms + outer layer) is about .88 of a block wide
        float k = Math.min(k0, (hi - lo) / .88f);
        if (showCards && k < .30f * wh) {
            showCards = false;
            lo = wx + 30;
            k = Math.min(k0, (hi - lo) / .88f);
        }
        k = Math.max(k, 80);
        float minC = lo + .44f * k, maxC = hi - .44f * k;
        float cx = wx + .35f * ww;
        cx = minC <= maxC ? Math.clamp(cx, minC, maxC) : (lo + hi) / 2;
        float top = wy + .22f * wh;
        mCx = cx; mTop = top; mK = k;

        float rise = 10 * (1 - ease(t, .4f));
        float bx = Math.max(wx, cx - .85f * k), br = Math.min(wr, cx + .85f * k);
        float by = Math.max(wy, top - .2f * k);
        modelAnchor = pic(cx, top + rise, k, k, 0);
        modelBox = pic(bx, by, br - bx, wb - by, 0);
        float dTop = top - .1f * k, dBottom = Math.min(wb, top + 1.6f * k);
        modelDrag = pic(cx - .5f * k, dTop, k, dBottom - dTop, 0);
    }

    // ------------------------------------------------------------------ pass 2

    private void front(MinecraftClient mc, float t, ClickableWidget back, ClickableWidget exit, ClickableWidget options,
                       ClickableWidget lan, ClickableWidget adv, ClickableWidget stats, List<ClickableWidget> rest) {
        float wr = wx + ww, wb = wy + wh;

        // (the model's lower body fades out for real: PauseFade, no overlay here)

        // name card above the head
        float ma = ease(t, .35f);
        DeckGfx.pushAlpha(ma);
        DeckGfx.pushOffset(0, 8 * (1 - ma));
        try {
            nameCard(mc, mCx, mTop - 22 - .14f * mK);  // head top rises above mTop when the model is turned
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }

        // top bar
        float a = ease(t, .3f);
        DeckGfx.pushAlpha(a);
        DeckGfx.pushOffset(0, -8 * (1 - a));
        try {
            topBar(wx, wy, ww);
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }

        // cards (bottom-left corner)
        if (showCards) PauseWidgets.drawDeck(this, cardsX, cardsBottom, PauseWidgets.CARD_W, wh - 60 - 23, t);

        // column: above the Kx corner switch (bottom right, 70 Kx units high incl. its margin)
        float cornerTop = ((Kx.H - 70) * Kx.u - DeckGfx.physY(0)) / DeckGfx.s();
        float colBottom = Math.min(wb - 24, cornerTop - 12);
        float ca = ease(t, .3f);
        DeckGfx.pushAlpha(ca);
        DeckGfx.pushOffset(24 * (1 - ca), 0);
        try {
            column(mc, colX, colW, wy + 64, colBottom, back, exit, options, lan, adv, stats, rest);
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
        }
    }

    // ------------------------------------------------------------------ top bar

    private void topBar(float wx, float wy, float ww) {
        float cy = wy + 24, wr = wx + ww;
        // left: K mark + "KROVEX CLIENT" wordmark
        float lx = wx + 25;
        float lw = DeckPauseKit.logo(lx, cy, 20);
        DeckType.draw(Style.P_WORD, "Krovex Client", lx + lw + 11, cy, P_TEXT);

        // right: Social, brush (Cosmetics), sliders (Settings), username, square skin head
        String name = KxAccount.name();
        float hs = 32, rx = wr - 22;
        // rounded head drawn by the deck from the skin's pixels; the square Kx head only when they can't be read
        if (!DeckHeads.draw(KxAccount.skin(), rx - hs, cy - hs / 2, hs)) accountHead = pic(rx - hs, cy - hs / 2, hs, hs, 3);
        String shown = DeckPauseKit.fit(Style.P_TOPNAME, name, 200);
        float nameW = DeckType.width(Style.P_TOPNAME, shown);
        float nx = rx - hs - 9 - nameW;
        DeckType.draw(Style.P_TOPNAME, shown, nx, cy, P_TEXT);
        float is = 15;
        float sx = nx - 22 - is;
        slidersPic = topIcon("pause:sliders", I_SLIDERS, sx, cy, is, () -> openMenu("Settings"));
        float bx = sx - 22 - is;
        brushPic = topIcon("pause:brush", I_BRUSH, bx, cy, is, () -> openMenu("Cosmetics"));
        // Social: icon, word and the number of new things
        String id = "pause:social", word = "Social";
        float ww1 = DeckType.width(Style.P_TOPNAME, word), nw = TitleStyle.newsW() * Kx.u / DeckGfx.s(), w = is + 8 + ww1 + (nw > 0 ? 8 + nw : 0);
        float x = bx - 22 - w;
        int ink = DeckHits.isTop(id) ? P_TEXT : white(.72);
        DeckGfx.icon(I_PEOPLE, x, cy - is / 2, is, 1.8f, ink);
        DeckType.draw(Style.P_TOPNAME, word, x + is + 8, cy, ink);
        if (nw > 0) newsPic = pic(x + w - nw / 2, cy, 0, 0, 0);
        DeckHits.add(id, x - 7, cy - is / 2 - 7, w + 14, is + 14, DeckHits.Cursor.HAND, () -> KxHost.later(() -> KxSocialScreen.open(screen, null)));
        TitleStyle.cornerAt(DeckGfx.physX(x));
    }

    /** A bare top-bar icon (no button shape, it only brightens on hover) with a padded hit area. */
    private static Pic topIcon(String id, String path, float x, float cy, float size, Runnable press) {
        boolean over = DeckHits.isTop(id);
        DeckGfx.icon(path, x, cy - size / 2, size, 1.8f, over ? P_TEXT : white(.72));
        DeckHits.add(id, x - 7, cy - size / 2 - 7, size + 14, size + 14, DeckHits.Cursor.HAND, press);
        return pic(x - 7, cy - size / 2 - 7, size + 14, size + 14, 0);
    }

    private void openMenu(String page) { openMenu(screen, page); }

    /** Opens a page of the Krovex menu; Back returns to the pause screen. */
    static void openMenu(Screen screen, String page) {
        KxHost.later(() -> MinecraftClient.getInstance().setScreen(KxMenuScreen.open(screen, page)));
    }

    // ------------------------------------------------------------------ name card above the model

    /** Small grey glass: "<name>  You" and the world / server under it, centred on cx, bottom edge at bottomY. */
    private static void nameCard(MinecraftClient mc, float cx, float bottomY) {
        String name = KxAccount.name();
        String line = worldName(mc);
        float you = DeckType.width(Style.P_NC_SUB, "You");
        String shownName = DeckPauseKit.fit(Style.P_NC_NAME, name, 220);
        float nw = DeckType.width(Style.P_NC_NAME, shownName);
        String shownLine = DeckPauseKit.fit(Style.P_NC_SUB, line, 260);
        float inner = Math.max(nw + 8 + you, DeckType.width(Style.P_NC_SUB, shownLine));
        float w = inner + 24, h = 44, x = cx - w / 2, y = bottomY - h;
        DeckGfx.shadow(x, y, w, h, 6, 0, 4, 16, DeckTheme.a(0x000000, .22));
        DeckGfx.box(x, y, w, h, 6, Grad.solid(DeckTheme.a(0x2A2A30, .72)), white(.22), white(.06));
        DeckHits.add("pause:namecard", x, y, w, h, DeckHits.Cursor.ARROW, null);
        float rx = cx - (nw + 8 + you) / 2;
        DeckType.draw(Style.P_NC_NAME, shownName, rx, y + 14.5f, P_TEXT);
        DeckType.draw(Style.P_NC_SUB, "You", rx + nw + 8, y + 14.5f, P_TEXT_2);
        DeckType.drawCentre(Style.P_NC_SUB, shownLine, cx, y + 31.5f, P_TEXT_2);
    }

    // ------------------------------------------------------------------ right column (no panel)

    private void column(MinecraftClient mc, float x, float w, float minTop, float bottom,
                        ClickableWidget back, ClickableWidget exit, ClickableWidget options, ClickableWidget lan,
                        ClickableWidget adv, ClickableWidget stats, List<ClickableWidget> rest) {
        boolean sp = mc.getServer() != null;
        boolean worldOpts = sp && worldOptionsAvailable(mc);
        boolean essential = EssentialCompat.loaded();
        // rows in the reference's order; a row whose vanilla button is missing is hidden
        List<Row> rows = new ArrayList<>();
        if (options != null) rows.add(new Row("options", "Options", I_GEAR, KxHost.active(options), () -> KxHost.press(options)));
        if (worldOpts) rows.add(new Row("world", "World options", I_WORLD, true, () -> KxHost.later(() -> openWorldOptions(screen, mc))));
        if (sp) rows.add(new Row("lan", com.krovex.client.features.HostWorld.label(), I_HOST, true, () -> hostWorld(screen)));
        else if (lan != null) rows.add(new Row("lan", "Open to LAN", I_HOST, KxHost.active(lan), () -> KxHost.press(lan)));
        if (adv != null) rows.add(new Row("adv", "Advancements", I_STAR, KxHost.active(adv), () -> KxHost.press(adv)));
        if (stats != null) rows.add(new Row("stats", "Statistics", I_STATS, KxHost.active(stats), () -> KxHost.press(stats)));
        rows.add(new Row("mods", "Modules", I_SLIDERS, true, () -> openMenu("Modules")));
        if (essential) rows.add(new Row("essential", "Essential", I_ESSENTIAL, true, () -> KxHost.later(() -> EssentialCompat.open(screen))));
        if (!rest.isEmpty()) rows.add(new Row("more", "More", I_MORE, true, () -> moreOpen = !moreOpen));

        // offsets from the label's centre line (reference at 2000 x 1094 / 1.3675)
        float rowP = 39.5f, backH = 53, exitH = 39;
        float fTitle = 28.5f, fSub = 55.6f, fStatus = 78, fBack = 103, gRows = 11.3f, gDiv = 5.6f, gExit = 6.4f;
        float total = 6 + fBack + backH + gRows + rows.size() * rowP + gDiv + 1 + gExit + exitH;
        float startY = Math.min(wy + .255f * wh, bottom - total + 6);
        float k = 1;
        if (startY < minTop) {
            startY = minTop;
            k = Math.clamp((bottom - startY + 6) / total, .62f, 1f);
        }
        rowP *= k; backH *= k; exitH *= k; fTitle *= k; fSub *= k; fStatus *= k; fBack *= k;
        gRows *= k; gDiv *= k; gExit *= k;
        float y0 = startY;

        // header: label, title, sub-line, status
        DeckType.draw(Style.P_EYEBROW, sp ? "Singleplayer" : "Multiplayer", x, y0, P_MUTED);
        String title = worldName(mc);
        DeckType.draw(Style.P_TITLE, DeckPauseKit.fit(Style.P_TITLE, title, w), x, y0 + fTitle, P_TEXT);
        String sub = sp ? modeLine(mc) : serverLine(mc);
        if (!sub.isEmpty()) DeckType.draw(Style.P_SUB, DeckPauseKit.fit(Style.P_SUB, sub, w), x, y0 + fSub, P_TEXT_2);
        boolean paused = sp && !mc.getServer().isRemote();
        String bold = paused ? "Paused" : "Not paused";
        String kind = !sp ? "Multiplayer" : paused ? "Singleplayer" : com.krovex.client.features.HostWorld.hosting() ? "Hosting for friends" : "LAN";
        float sy = y0 + fStatus;
        int dot = paused ? 0xFFF5B942 : 0xFF3DD68C;
        DeckGfx.box(x, sy - 3, 6, 6, 3, Grad.solid(dot), 0, 0);
        DeckType.draw(Style.P_STATUS_B, bold, x + 12, sy, P_TEXT);
        DeckType.draw(Style.P_STATUS, kind, x + 12 + DeckType.width(Style.P_STATUS_B, bold) + 5, sy, P_TEXT_2);

        // Back to Game: solid accent, small radius, big text
        float y = y0 + fBack;
        if (back != null) {
            backButton(back.getMessage().getString(), x, y, w, backH, KxHost.active(back), () -> KxHost.press(back));
        } else {
            backButton("Back to Game", x, y, w, backH, true, () -> KxHost.later(() -> MinecraftClient.getInstance().setScreen(null)));
        }
        y += backH + gRows;

        // rows: icon + label
        for (Row r : rows) {
            boolean isMore = r.id.equals("more");
            row("pause:row:" + r.id, r.label, r.icon, x, y, w, rowP, r.enabled, isMore && moreOpen, r.action);
            if (isMore) { moreAnchorX = x - 10 + DeckGfx.offsetX(); moreAnchorY = y + DeckGfx.offsetY(); }
            y += rowP;
        }
        y += gDiv;
        DeckGfx.rect(x, y, w, 1, white(.10));
        y += 1 + gExit;

        // exit: dark red glass, red border, red icon + text on the left (fixed red, not the theme)
        if (exit != null) {
            ClickableWidget ex = exit;
            exitButton(ex.getMessage().getString(), x, y, w, exitH, KxHost.active(ex), () -> KxHost.press(ex));
        }
    }

    private record Row(String id, String label, String icon, boolean enabled, Runnable action) {}

    private static void backButton(String label, float x, float y, float w, float h, boolean enabled, Runnable press) {
        String id = "pause:back";
        boolean over = enabled && DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over ? 1 : 0, 240);
        int accent = DeckPauseKit.accentRgb();
        if (!enabled) DeckGfx.pushAlpha(.5f);
        try {
            DeckGfx.shadow(x, y, w, h, 7, 0, 4, 22, DeckTheme.a(accent, .22 + .18 * hv));
            DeckGfx.box(x, y, w, h, 7, Grad.solid(DeckTheme.a(accent, 1)), 0, 0);
            DeckGfx.box(x, y, w, h, 7, null, white(.16 + .10 * hv), white(.12));
            if (hv > 0) DeckGfx.box(x, y, w, h, 7, Grad.solid(white(.08 * hv)), 0, 0);
            DeckType.drawCentre(Style.P_BACK, DeckPauseKit.fit(Style.P_BACK, label, w - 24), x + w / 2, y + h / 2, DeckPauseKit.onAccent());
        } finally {
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? DeckHits.Cursor.HAND : DeckHits.Cursor.ARROW, enabled ? press : null);
    }

    private static void row(String id, String label, String icon, float x, float y, float w, float h, boolean enabled,
                            boolean selected, Runnable press) {
        boolean over = enabled && DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over || selected ? 1 : 0, 240);
        float hx = x - 6, hw = w + 6, hy = y + 2, hh = h - 4;
        if (!enabled) DeckGfx.pushAlpha(.45f);
        try {
            if (hv > 0) DeckGfx.box(hx, hy, hw, hh, 7, Grad.solid(white(.07 * hv)), white(.08 * hv), 0);
            float is = Math.min(15, h * .4f), cy = y + h / 2;
            if (icon != null) DeckGfx.icon(icon, x + 18.5f - is / 2, cy - is / 2, is, 1.9f, P_ICON);
            DeckType.draw(Style.P_ROW, DeckPauseKit.fit(Style.P_ROW, label, w - 50), x + 38, cy, P_TEXT);
        } finally {
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, hx, hy, hw, hh, enabled ? DeckHits.Cursor.HAND : DeckHits.Cursor.ARROW, enabled ? press : null);
    }

    private static void exitButton(String label, float x, float y, float w, float h, boolean enabled, Runnable press) {
        String id = "pause:exit";
        boolean over = enabled && DeckHits.isTop(id);
        float hv = DeckAnim.smooth(id + ":h", 0).to(over ? 1 : 0, 240);
        if (!enabled) DeckGfx.pushAlpha(.5f);
        try {
            DeckGfx.box(x, y, w, h, 7, Grad.solid(DeckPauseKit.P_EXIT_FILL), DeckPauseKit.P_EXIT_LINE, 0);
            if (hv > 0) DeckGfx.box(x, y, w, h, 7, Grad.solid(DeckTheme.a(DeckPauseKit.RED_FILL, .12 * hv)), 0, 0);
            float is = Math.min(15, h * .42f), cy = y + h / 2;
            DeckGfx.icon(I_EXIT, x + 18.5f - is / 2, cy - is / 2, is, 1.9f, DeckPauseKit.P_EXIT_TEXT);
            DeckType.draw(Style.P_ROW, DeckPauseKit.fit(Style.P_ROW, label, w - 50), x + 38, cy, DeckPauseKit.P_EXIT_TEXT);
        } finally {
            if (!enabled) DeckGfx.popAlpha();
        }
        DeckHits.add(id, x, y, w, h, enabled ? DeckHits.Cursor.HAND : DeckHits.Cursor.ARROW, enabled ? press : null);
    }

    // ------------------------------------------------------------------ More popup (deck pass 3: covers the model)

    private void more(List<ClickableWidget> rest) {
        float[] win = DeckGfx.window();
        float rh = 36, pad = 7;
        moreW = 280;
        moreH = pad * 2 + rest.size() * rh;
        moreX = Math.max(win[0] + 8, moreAnchorX - moreW);
        moreY = Math.min(moreAnchorY, win[1] + win[3] - 16 - moreH);
        moreY = Math.max(win[1] + 16, moreY);
        DeckGfx.shadow(moreX, moreY, moreW, moreH, 10, 0, 10, 30, DeckTheme.a(0x000000, .40));
        DeckGfx.box(moreX, moreY, moreW, moreH, 10, Grad.solid(DeckTheme.a(0x1E1E24, .94)), white(.16), white(.06));
        DeckHits.add("pause:more:bg", moreX, moreY, moreW, moreH, DeckHits.Cursor.ARROW, null);
        float y = moreY + pad;
        for (int i = 0; i < rest.size(); i++) {
            ClickableWidget b = rest.get(i);
            String id = "pause:more:" + i;
            boolean on = KxHost.active(b), over = on && DeckHits.isTop(id);
            float hx = moreX + pad, hw = moreW - 2 * pad;
            if (!on) DeckGfx.pushAlpha(.45f);
            try {
                if (over) DeckGfx.box(hx, y, hw, rh, 7, Grad.solid(white(.08)), 0, 0);
                DeckType.draw(Style.P_CARD_T, DeckPauseKit.fit(Style.P_CARD_T, moreLabel(b), hw - 24), hx + 12, y + rh / 2, P_TEXT);
            } finally {
                if (!on) DeckGfx.popAlpha();
            }
            DeckHits.add(id, hx, y, hw, rh, on ? DeckHits.Cursor.HAND : DeckHits.Cursor.ARROW,
                    on ? () -> { moreOpen = false; KxHost.press(b); } : null);
            y += rh;
        }
    }

    /** The Host World card over this pause screen; its small button does what Minecraft's own "Open to LAN" does. */
    static void hostWorld(Screen pause) { KxHost.later(() -> com.krovex.client.gui.kx.screens.KxHostWorldScreen.open(pause)); }

    /** Labels in the More popup (the Krovex row is "Modules", so Mod Menu's own "Mods" keeps its plain name). */
    static String moreLabel(ClickableWidget w) {
        return w.getMessage().getString();
    }

    // ------------------------------------------------------------------ text helpers

    /** World name (singleplayer), server name or address (multiplayer). */
    static String worldName(MinecraftClient mc) {
        if (mc.getServer() != null) {
            try { return mc.getServer().getSaveProperties().getLevelName(); } catch (RuntimeException ignored) { }
        }
        var entry = mc.getCurrentServerEntry();
        if (entry != null) {
            if (entry.name != null && !entry.name.isBlank()) return com.krovex.client.features.StreamerMode.place(entry.name);
            if (entry.address != null && !entry.address.isBlank()) return com.krovex.client.features.StreamerMode.address(entry.address);
        }
        return mc.isConnectedToLocalServer() ? "LAN world" : "Multiplayer";
    }

    /** "88 online · 58 ms": players in the tab list and your own ping; parts that are not known are left out. */
    static String serverLine(MinecraftClient mc) {
        var net = mc.getNetworkHandler();
        if (net == null) return "";
        String online = "", ping = "";
        try {
            online = net.getPlayerList().size() + " online";
            if (mc.player != null) {
                PlayerListEntry me = net.getPlayerListEntry(mc.player.getUuid());
                if (me != null && me.getLatency() > 0) ping = me.getLatency() + " ms";
            }
        } catch (RuntimeException ignored) {
            // the line is only information
        }
        if (online.isEmpty()) return ping;
        return ping.isEmpty() ? online : online + " · " + ping;
    }

    /** "Survival · Hard" (game mode and difficulty), "Hardcore" for hardcore worlds. */
    static String modeLine(MinecraftClient mc) {
        String mode = "";
        if (mc.interactionManager != null && mc.interactionManager.getCurrentGameMode() != null)
            mode = mc.interactionManager.getCurrentGameMode().getSimpleTranslatableName().getString();
        String diff = "";
        if (mc.world != null) {
            var p = mc.world.getLevelProperties();
            diff = p.isHardcore() ? "Hardcore" : p.getDifficulty().getTranslatableName().getString();
        }
        if (mode.isEmpty()) return diff;
        return diff.isEmpty() ? mode : mode + " · " + diff;
    }

    // ------------------------------------------------------------------ World options (vanilla game rules screen)

    /**
     * Vanilla 1.21.11 offers no world settings from the pause screen; its game rules screen (EditGameRulesScreen) is
     * only reachable from Create World. It is offered here only in singleplayer with cheats allowed, where the player
     * could change every rule with /gamerule anyway, so it gives no advantage.
     */
    static boolean worldOptionsAvailable(MinecraftClient mc) {
        IntegratedServer s = mc.getServer();
        if (s == null) return false;
        // singleplayer cheats live in the world's save properties (the player-manager flag is the LAN one)
        try { return s.getSaveProperties().areCommandsAllowed() || (s.getPlayerManager() != null && s.getPlayerManager().areCheatsAllowed()); }
        catch (RuntimeException e) { return false; }
    }

    static void openWorldOptions(Screen screen, MinecraftClient mc) {
        IntegratedServer server = mc.getServer();
        if (server == null || !worldOptionsAvailable(mc)) return;
        try {
            GameRules live = server.getSaveProperties().getGameRules();
            GameRules copy = new GameRules(server.getSaveProperties().getEnabledFeatures());
            copy.copyFrom(live, null);
            mc.setScreen(new EditGameRulesScreen(copy, result -> {
                result.ifPresent(edited -> server.execute(() -> {
                    try { live.copyFrom(edited, server); } catch (RuntimeException ignored) { }
                }));
                mc.setScreen(screen);
            }));
        } catch (RuntimeException e) {
            Kx.toastFailed("World options are not available here");
        }
    }
}
