package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.menu.Pages;
import com.krovex.client.gui.kx.menu.SkyCardsBridge;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.sky.SkyPreset;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * The quick popup in the new menu's look (used by {@code QuickPopupScreen} while the new menu style is on): a centred
 * glass panel like the deck menu's, header (K logo, "Krovex Quick popup", menu key chip), favourite modules as small
 * cards with the deck switch, the sky row (preview picture, name, previous / next) and the Open full menu / Edit HUD
 * buttons. Same content and store calls as the classic popup; everything deck-drawn is in design px of the 1280 x 800
 * frame. The sky picture is the classic Kx drawing ({@link SkyCardsBridge#picture}), drawn between two deck passes.
 */
public final class DeckQuickPopup {
    // layout (design px of the 1280 x 800 frame, no sidebar extra width)
    static final float PW = 520, PAD = 24, IW = PW - 2 * PAD;
    static final float HEAD_H = 32, LOGO_W = 30, LOGO_H = 28, LOGO_GLOW_D = 46, NAME_DX = 40;
    static final float KEY_H = 22.52f, KEY_PAD = 8;
    static final float GAP = 16, DIV_GAP = 18;
    static final float EYEBROW_H = 14.52f, EYEBROW_GAP = 10;
    static final float FAV_H = 64, FAV_GAP = 10, FAV_R = 16, FAV_IN = 16, FAVS_H = 2 * FAV_H + FAV_GAP;
    static final float SKY_H = 104, PIC_IN = 10, PIC_W = 150, PIC_H = 84, PIC_R = 12;
    static final float STEP = 36, STEP_GAP = 8, STEP_R = 10, STEP_ICON = 18;
    static final float BTN_H = 44, BTN_GAP = 10;
    static final float HINT_GAP = 14, HINT_H = 16, BOTTOM_PAD = 20;
    static final float PH = PAD + HEAD_H + GAP + 1 + DIV_GAP + EYEBROW_H + EYEBROW_GAP + FAVS_H + GAP + SKY_H + GAP + BTN_H
            + HINT_GAP + HINT_H + BOTTOM_PAD;
    static final float PX = (1280 - PW) / 2, PY = (800 - PH) / 2;
    static final float RISE_PX = 18;
    /** The classic popup's dim over the (blurred) world, drawn the same way. */
    static final int DIM = 0x4D0A021E;

    static final String EMPTY = "No favourites yet. Star a module in Modules and it shows up here.";
    public static final String HINT = "Turn off the quick popup in Settings > General to open the full menu directly.";
    static final String CHEVRON_LEFT = "M15 6l-6 6 6 6", CHEVRON_RIGHT = "M9 6l6 6-6 6";
    static final int MAX_FAVS = 4;

    /** One favourite card's stable ids and press action (built once per module id). */
    private static final class Fav {
        final String hit, hover, knob;
        final Runnable press;

        Fav(String id) {
            hit = "qp:fav:" + id;
            hover = "qp:fav:" + id + ":h";
            knob = "qp:fav:" + id + ":k";
            press = () -> {
                var store = KrovexClientMod.moduleStateStore();
                Pages.setModule(id, !store.stateFor(id).switchedOn());
            };
        }
    }

    private static final Map<String, Fav> FAVS = new HashMap<>();
    private static List<String> emptyLines;

    private final Runnable openFull, editHud, prevSky, nextSky;
    private final ModuleDefinition[] favs = new ModuleDefinition[MAX_FAVS];
    /** Design rect of the sky picture {x, y, w, h} worked out in the first pass (with the rise offset). */
    private final float[] pic = new float[4];
    /** The same rect in Kx units {x, y, w, h, radius}. */
    private final float[] kxPic = new float[5];
    private SkyPreset picSky;

    /**
     * @param owner the popup screen (parent of the full menu it opens)
     * @param stepSky previous (-1) / next (+1) sky preset, the classic popup's own logic
     */
    public DeckQuickPopup(Screen owner, IntConsumer stepSky) {
        openFull = () -> MinecraftClient.getInstance().setScreen(KxMenuScreen.open(owner));
        editHud = () -> MinecraftClient.getInstance().setScreen(KxMenuScreen.open(owner, "HUD Editor"));
        prevSky = () -> stepSky.accept(-1);
        nextSky = () -> stepSky.accept(1);
        DeckState.openedAtMs = System.currentTimeMillis();   // the rise of this popup counts from now
    }

    // ------------------------------------------------------------------ frame

    /** Draws the popup; called from the screen's ui(), i.e. between Kx.begin and Kx.end. */
    public void ui() {
        DeckTheme.refresh();
        Kx.rect(0, 0, Kx.W, Kx.H, 0, DIM);
        DeckGfx.setFrameExtraLeft(0);
        float rise = DeckAnim.rise(0);
        float gs = Math.max(1e-3f, Kx.guiScale());
        double gmx = Kx.mx * Kx.u / gs, gmy = Kx.my * Kx.u / gs;
        float[] kxPic = this.kxPic;
        DeckGfx.begin(Kx.c, gmx, gmy);
        DeckGfx.pushAlpha(rise);
        DeckGfx.pushOffset(0, RISE_PX * (1 - rise));
        try {
            DeckHits.begin();
            draw();
            float u = Kx.u;
            kxPic[0] = DeckGfx.physX(pic[0]) / u;
            kxPic[1] = DeckGfx.physY(pic[1]) / u;
            kxPic[2] = pic[2] * DeckGfx.s() / u;
            kxPic[3] = pic[3] * DeckGfx.s() / u;
            kxPic[4] = PIC_R * DeckGfx.s() / u;
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
            DeckHits.applyCursor();
            DeckGfx.end();
        }
        // the sky picture is Kx drawing: outside the deck frame, then its ring on top in a second deck pass
        Kx.pushAlpha(rise);
        try {
            SkyCardsBridge.picture(picSky, kxPic[0], kxPic[1], kxPic[2], kxPic[3], kxPic[4]);
        } finally {
            Kx.popAlpha();
        }
        DeckGfx.begin(Kx.c, gmx, gmy);
        DeckGfx.pushAlpha(rise);
        DeckGfx.pushOffset(0, RISE_PX * (1 - rise));
        try {
            DeckGfx.ring(pic[0], pic[1], pic[2], pic[3], PIC_R, DeckTheme.LINE_2);
        } finally {
            DeckGfx.popOffset();
            DeckGfx.popAlpha();
            DeckGfx.end();
        }
    }

    /** Left button only: runs the hit under the mouse. */
    public boolean mouseClicked(int button) {
        if (button == 0) DeckHits.press();
        return true;
    }

    // ------------------------------------------------------------------ parts

    private void draw() {
        float px = PX, py = PY;
        DeckMenuScreen.panelAt(px, py, PW, PH);
        DeckHits.add("qp:bg", px, py, PW, PH, Cursor.ARROW, null);
        float x = px + PAD, w = IW, y = py + PAD;

        header(x, y, w);
        y += HEAD_H + GAP;
        DeckGfx.rect(px + 1, y, PW - 2, 1, DeckTheme.LINE);
        y += 1 + DIV_GAP;

        DeckType.draw(Style.EYEBROW, "FAVOURITES", x, y + EYEBROW_H / 2, DeckTheme.MUTED);
        y += EYEBROW_H + EYEBROW_GAP;
        favourites(x, y, w);
        y += FAVS_H + GAP;

        sky(x, y, w);
        y += SKY_H + GAP;

        buttons(x, y, w);
        y += BTN_H + HINT_GAP;

        DeckType.drawCentre(Style.FOOT, HINT, x + w / 2, y + HINT_H / 2, DeckTheme.MUTED);
    }

    private static void header(float x, float y, float w) {
        DeckTheme.Palette pal = DeckTheme.palette();
        float cy = y + HEAD_H / 2;
        DeckGfx.glow(x + 17, cy, LOGO_GLOW_D, DeckTheme.a(pal.logoGlow(), .22));
        DeckGfx.image("deck-k-logo", x, cy - LOGO_H / 2, LOGO_W, LOGO_H, 0xFFFFFFFF, false, DeckMenuScreen::kLogo);
        float nx = x + NAME_DX;
        DeckType.draw(Style.WORD_B, "Krovex", nx, cy, DeckTheme.TEXT);
        nx += DeckType.width(Style.WORD_B, "Krovex") + DeckType.space(Style.WORD_B);
        DeckType.draw(Style.WORD, "Quick popup", nx, cy, DeckTheme.MUTED);

        String key = DeckMenuScreen.menuKeyShort();
        float kw = DeckType.width(Style.KEY_HINT, key) + 2 * KEY_PAD;
        float kx = x + w - kw;
        DeckGfx.box(kx, cy - KEY_H / 2, kw, KEY_H, DeckTheme.R_KEY_HINT, null, DeckTheme.LINE_2, 0);
        DeckType.draw(Style.KEY_HINT, key, kx + KEY_PAD, cy, DeckTheme.MUTED);
    }

    private void favourites(float x, float y, float w) {
        var store = KrovexClientMod.moduleStateStore();
        int n = 0;
        for (ModuleDefinition d : ModuleRegistry.all()) {
            if (n >= MAX_FAVS) break;
            if (store.stateFor(d.id()).favorite()) favs[n++] = d;
        }
        if (n == 0) {
            DeckGfx.box(x, y, w, FAVS_H, DeckTheme.R_CARD, DeckFx.cardFill(), DeckTheme.LINE, DeckTheme.CARD_INSET);
            if (emptyLines == null) emptyLines = DeckType.wrap(Style.NOTE, EMPTY, w - 48);
            float lh = DeckType.lineHeight(Style.NOTE);
            float top = y + (FAVS_H - lh * emptyLines.size()) / 2;
            for (int i = 0; i < emptyLines.size(); i++)
                DeckType.drawCentre(Style.NOTE, emptyLines.get(i), x + w / 2, top + lh * (i + .5f), DeckTheme.MUTED);
            return;
        }
        float cw = (w - FAV_GAP) / 2;
        for (int i = 0; i < n; i++) {
            ModuleDefinition d = favs[i];
            favs[i] = null;
            favCard(d, store.stateFor(d.id()).switchedOn(), x + (i % 2) * (cw + FAV_GAP), y + (i / 2) * (FAV_H + FAV_GAP), cw);
        }
    }

    private static void favCard(ModuleDefinition d, boolean on, float cx, float cy, float cw) {
        Fav f = FAVS.computeIfAbsent(d.id(), Fav::new);
        DeckTheme.Palette p = DeckTheme.palette();
        boolean hovered = DeckHits.isTop(f.hit);
        float hover = DeckAnim.smooth(f.hover, 0).to(hovered ? 1 : 0, 400);
        float knob = DeckAnim.smooth(f.knob, on ? 1 : 0).to(on ? 1 : 0, 350);
        float restA = .45f * (1 - hover);
        if (restA > 0) DeckGfx.shadow(cx, cy, cw, FAV_H, FAV_R, 0, 12, 30, DeckTheme.a(DeckTheme.INK, restA));
        if (hover > 0) {
            DeckGfx.shadow(cx, cy, cw, FAV_H, FAV_R, 0, 18, 40, DeckTheme.a(DeckTheme.INK, .60f * hover));
            DeckGfx.shadow(cx, cy, cw, FAV_H, FAV_R, 0, 0, 36, DeckTheme.a(p.cardGlow(), .08f * hover));
        }
        DeckGfx.box(cx, cy, cw, FAV_H, FAV_R, DeckFx.cardFill(), DeckTheme.LINE, DeckTheme.CARD_INSET);
        if (hover > 0) DeckGfx.ring(cx, cy, cw, FAV_H, FAV_R, DeckTheme.a(p.hoverBorder(), .28f * hover));

        float swX = cx + cw - FAV_IN - 40;
        float textW = swX - 12 - (cx + FAV_IN);
        DeckType.draw(Style.NAME, DeckControls.ellipsize(Style.NAME, d.displayName(), textW), cx + FAV_IN, cy + 24, DeckTheme.TEXT);
        DeckType.draw(Style.KEY_HINT, DeckControls.ellipsize(Style.KEY_HINT, Pages.keyName(d.id()), textW), cx + FAV_IN, cy + 44, DeckTheme.MUTED);
        DeckControls.toggle(swX, cy + (FAV_H - 24) / 2, knob);
        DeckHits.add(f.hit, cx, cy, cw, FAV_H, Cursor.HAND, f.press);
    }

    private void sky(float x, float y, float w) {
        DeckGfx.box(x, y, w, SKY_H, DeckTheme.R_CARD, DeckFx.cardFill(), DeckTheme.LINE, DeckTheme.CARD_INSET);
        var skies = KrovexClientMod.skyPresetStore();
        SkyPreset active = skies == null || !skies.enabled() ? null : skies.active();
        picSky = active;
        pic[0] = x + PIC_IN;
        pic[1] = y + PIC_IN;
        pic[2] = PIC_W;
        pic[3] = PIC_H;

        float nextX = x + w - 14 - STEP, prevX = nextX - STEP_GAP - STEP, by = y + (SKY_H - STEP) / 2;
        float tx = x + PIC_IN + PIC_W + 18;
        DeckType.draw(Style.EYEBROW, "SKY", tx, y + 38, DeckTheme.MUTED);
        String name = active == null || active.isVanilla() ? "Vanilla (off)" : active.name();
        DeckType.draw(Style.PV_TITLE, DeckControls.ellipsize(Style.PV_TITLE, name, prevX - 12 - tx), tx, y + 62, DeckTheme.TEXT);
        stepButton("qp:sky:prev", CHEVRON_LEFT, prevX, by, skies != null, prevSky);
        stepButton("qp:sky:next", CHEVRON_RIGHT, nextX, by, skies != null, nextSky);
    }

    /** Square chevron button in the keybind-button look: 1px border, a brighter border on hover. */
    private static void stepButton(String id, String path, float bx, float by, boolean enabled, Runnable press) {
        boolean over = enabled && DeckHits.isTop(id);
        if (!enabled) DeckGfx.pushAlpha(.4f);
        try {
            boolean glossy = DeckFx.strong() && over;
            if (glossy) DeckGfx.box(bx, by, STEP, STEP, STEP_R, DeckControls.solid(DeckTheme.CHIP_BG), 0, 0);
            int border = over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2;
            DeckGfx.box(bx, by, STEP, STEP, STEP_R, null, border, 0);
            if (glossy) DeckFx.gloss(bx, by, STEP, STEP, STEP_R);
            float io = (STEP - STEP_ICON) / 2;
            DeckGfx.icon(path, bx + io, by + io, STEP_ICON, 2, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        } finally {
            if (!enabled) DeckGfx.popAlpha();
        }
        if (enabled) DeckHits.add(id, bx, by, STEP, STEP, Cursor.HAND, press);
    }

    private void buttons(float x, float y, float w) {
        DeckTheme.Palette pal = DeckTheme.palette();
        boolean st = DeckFx.strong();
        float r = DeckTheme.pill(BTN_H);

        // Open full menu: the Save button look
        float bw = (w - BTN_GAP) * 2 / 3;
        boolean overF = DeckHits.isTop("qp:full");
        DeckGfx.shadow(x, y, bw, BTN_H, r, 0, st ? 8 : 0, 28,
                DeckTheme.a(pal.buttonGlow(), st ? (overF ? .62 : .45) : (overF ? .38 : .25)));
        DeckGfx.box(x, y, bw, BTN_H, r, DeckFx.saveFill(), DeckTheme.SAVE_BORDER, DeckTheme.SAVE_BORDER);
        if (st) DeckFx.gloss(x, y, bw, BTN_H, r);
        DeckType.drawCentre(Style.BUTTON, "Open full menu", x + bw / 2, y + BTN_H / 2, DeckTheme.SAVE_TEXT);
        DeckHits.add("qp:full", x, y, bw, BTN_H, Cursor.HAND, openFull);

        // Edit HUD: secondary
        float hx = x + bw + BTN_GAP, hw = w - bw - BTN_GAP;
        boolean overH = DeckHits.isTop("qp:hud");
        int border = overH ? DeckTheme.a(pal.hoverBorder(), .70) : DeckTheme.LINE_2;
        DeckGfx.box(hx, y, hw, BTN_H, r, DeckControls.solid(DeckTheme.CHIP_BG), border, 0);
        if (st && overH) DeckFx.gloss(hx, y, hw, BTN_H, r);
        DeckType.drawCentre(Style.NAV, "Edit HUD", hx + hw / 2, y + BTN_H / 2, overH ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add("qp:hud", hx, y, hw, BTN_H, Cursor.HAND, editHud);
    }
}
