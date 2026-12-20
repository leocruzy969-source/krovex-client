package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.KxUpdateScreen;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The Scene title screen (Settings > Menu > Title screen "Scene"): a real Minecraft screenshot ({@link ScenePhoto}) or
 * a built block world ({@link SceneRenderer}), whichever style is picked in the editor, with a compact logo and one column
 * of buttons on the left, so most of the scene stays in view. Top right: the title switch, Customize (opens
 * {@link SceneEditor}) and the player card. Every vanilla title action is kept; the buttons call the same actions as the classic Krovex title.
 */
public final class SceneTitle {
    private SceneTitle() {}

    /** Open the scene editor the next time the scene title is drawn (Settings > Menu > Edit scene). */
    public static boolean editorOpen;

    private static final String IC_WORLD = "M4 20l5-14 3 8 3-5 5 11z",
            IC_GLOBE = "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18",
            IC_REALMS = "M12 3l8 4v6c0 4-3.500 7-8 8c-4.500-1-8-4-8-8V7z",
            IC_MENU = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z",
            IC_OPTIONS = "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M16 4v4M10 10v4M18 16v4",
            IC_MODS = "M9 3h6v4h4v6h-4v4H9v-4H5V7h4z",
            IC_LANG = "M4 5h9M8.5 3v2M6 5c0 4 3 7 6 8M11 5c0 4-3 8-7 9M13 21l4-10 4 10M14.5 17h5",
            IC_ACCESS = "M12 6a2 2 0 1 0 0-4a2 2 0 0 0 0 4zM4 8l8 2 8-2M12 10v5l-3 6M12 15l3 6",
            IC_QUIT = "M12 3v8M6.3 6.3a8 8 0 1 0 11.4 0",
            IC_BRUSH = "M14 4l6 6-9 9H5v-6zM12 6l6 6";

    /** Esc: closes the editor or the switch list first. Returns true when it handled the key. */
    public static boolean escape() {
        if (TitleStyle.pickerOpen()) { TitleStyle.closePicker(); return true; }
        if (editorOpen) { editorOpen = false; return true; }
        return false;
    }

    public static void ui(KxTitleScreen screen, float t) {
        float W = Kx.W, H = Kx.H;
        // in a narrow window the editor lies over the buttons: while the mouse is on it, only the editor takes input
        float ex = W - 40 - SceneEditor.WIDTH, ey = 36, eh = H - 36 - 14 - 56 - 16 - ey;
        boolean onEditor = editorOpen && !Kx.confirmOpen() && (inside(ex, ey, SceneEditor.WIDTH, eh, Kx.mx, Kx.my)
                || Kx.pressPending() && inside(ex, ey, SceneEditor.WIDTH, eh, Kx.pressX(), Kx.pressY()));
        if (onEditor) Kx.modalComing();
        // ---------------- the landscape (fades up from the dark base at the start of the intro's hand-off)
        Kx.rect(0, 0, W, H, 0, Kx.BG);
        float sceneA = Math.clamp((t + .15f) / .8f, 0f, 1f);
        // Screenshot style: the picture of the chosen land, trees, time and weather, over the block world until it has faded
        // in. Block world style, and a picture that does not exist: the block world
        boolean photo = SceneSpec.photoStyle() && !ScenePhoto.missing(SceneSpec.current());
        if (!photo) ScenePhoto.forget();
        if (!photo || !ScenePhoto.covers()) SceneRenderer.draw(Kx.c, Kx.px(W), Kx.px(H), Kx.px(Kx.mx), sceneA);
        if (photo && ScenePhoto.draw(Kx.c, Kx.px(W), Kx.px(H), Kx.px(Kx.mx), sceneA)) {
            Kx.pushAlpha(ScenePhoto.covers() ? 1 : ScenePhoto.fade());
            Kx.box(0, 0, W * .55f, H, 0, Kx.grad(90, 0x8C05030D, 0x0005030D), 0, 0);   // the buttons stay readable
            Kx.box(0, H * .78f, W, H * .22f, 0, Kx.grad(180, 0x00000000, 0x59000000), 0, 0);
            Kx.popAlpha();
        }

        // ---------------- logo (top left)
        float lx = 72, ly = 76;
        enter(t, 0, lx + 150, ly + 50);
        float lw = KxBigText.width("KROVEX", 84, .06f, true);
        Kx.blob(lx + lw / 2, ly + 46, lw * .9f, 50, 0x66000000);
        KxBigText.drawCentered("KROVEX", lx + lw / 2, ly, 84, .06f, true, 0xFFFFFFFF);
        Kx.text("CLIENT  ·  MINECRAFT 1.21.11", lx + 4, ly + 84 + 14, Kx.sz(13), 800, 0xE6FFFFFF);
        Kx.endEnter();

        // ---------------- button column (left)
        boolean modMenu = FabricLoader.getInstance().isModLoaded("modmenu");
        float bx = 72, bw = 372, ph = 62, gap = 10;
        String[][] small = modMenu
                ? new String[][] {{"Krovex Menu", IC_MENU}, {"Options", IC_OPTIONS}, {"Mods", IC_MODS}, {"Language", IC_LANG}, {"Accessibility", IC_ACCESS}, {"Quit Game", IC_QUIT}}
                : new String[][] {{"Krovex Menu", IC_MENU}, {"Options", IC_OPTIONS}, {"Language", IC_LANG}, {"Accessibility", IC_ACCESS}, {"Quit Game", IC_QUIT}};
        float sh = 48, rowsSmall = (small.length + 1) / 2;
        float colH = 3 * ph + 2 * gap + 18 + rowsSmall * sh + (rowsSmall - 1) * gap;
        float by = Math.max(ly + 84 + 60, Math.min(H * .5f - colH / 2 + 40, H - 96 - colH));
        String[][] big = {{"Singleplayer", "Your worlds", IC_WORLD}, {"Multiplayer", "Servers and friends", IC_GLOBE},
                {"Minecraft Realms", "Private realms", IC_REALMS}};
        for (int i = 0; i < 3; i++) {
            float y = by + i * (ph + gap);
            enter(t, .06f * (i + 1), bx + bw / 2, y + ph / 2);
            if (big("scene-big-" + i, big[i], bx, y, bw, ph, i == 0)) screen.act(i);
            Kx.endEnter();
        }
        float sy = by + 3 * ph + 2 * gap + 18, sw = (bw - gap) / 2;
        enter(t, .26f, bx + bw / 2, sy + 60);
        int n = small.length;
        for (int i = 0; i < n; i++) {
            // with an odd count the first one (Krovex Menu) spans the whole row
            boolean full = n % 2 == 1 && i == 0;
            int slot = n % 2 == 1 ? i + 1 : i;
            float x = full ? bx : bx + (slot % 2) * (sw + gap), y = sy + (slot / 2) * (sh + gap);
            if (small("scene-small-" + i, small[i][0], small[i][1], x, y, full ? bw : sw, sh, i == 0)) screen.barAction(small[i][0]);
        }
        Kx.endEnter();

        // ---------------- top right: title switch, Customize, player card (the editor takes their place)
        if (!editorOpen) {
            enter(t, .1f, W - 260, 70);
            boolean online = KxAccount.online();
            String name = KxAccount.name(), status = online ? "Signed in" : "Offline";
            float cw = 10 + 40 + 12 + Math.max(Kx.textW(name, 14, 800), Kx.textW(status, 12, 500)) + 16;
            float px = W - 48 - cw;
            Kx.glass(px, 40, cw, 60, 20, Kx.grad(160, 0xB3170D33, 0xC70C0720));
            Kx.rect(px + 10 - 1, 49, 42, 42, 12, 0x66FFFFFF);
            KxAccount.face(px + 10, 50, 40);
            Kx.text(name, px + 62, 52, 14, 800, 0xFFFFFFFF);
            Kx.text(status, px + 62, 72, 12, 500, 0xFFE6DEFB);
            com.krovex.client.gui.kx.screens.KxAccountsScreen.card(screen, px, 40, cw, 60);
            float cuW = Kx.textW("Customize", Kx.sz(13), 700) + 14 + 18 + 8 + 16;
            float cuX = px - 12 - cuW;
            if (customize(cuX, 52, cuW, 36)) { editorOpen = true; TitleStyle.closePicker(); }
            // narrow window: no room between the logo and Customize, so the switch goes under the player card
            float pw = TitleStyle.pickerW(), pkX = cuX - 10 - pw;
            boolean below = pkX < lx + lw + 16;
            TitleStyle.picker(below ? W - 48 - pw : pkX, below ? 112 : 52, false);
            Kx.endEnter();
        } else {
            if (onEditor) Kx.beginModal();
            if (SceneEditor.draw(ex, ey, SceneEditor.WIDTH, eh)) editorOpen = false;
            if (onEditor) Kx.endModal();
        }

        // ---------------- version + credits (bottom left)
        String ver = KxUpdateScreen.label();
        float vy = H - 36 - 26;
        float vw = Kx.chip("Minecraft 1.21.11 · Fabric · Krovex " + ver, 48, vy, Kx.CHIP, 12);
        float crw = Kx.chipW("Credits", 12);
        if (Kx.hover("title-credits", 48 + vw + 8, vy, crw, 26)) Kx.tip("Copyright Mojang AB. Do not distribute! Credits and attribution", 48 + vw + 8, H - 62, false);
        Kx.chip("Credits", 48 + vw + 8, vy, Kx.CHIP, 12);
        if (Kx.area("title-credits", 48 + vw + 8, vy, crw, 26)) screen.openCredits();

    }

    private static boolean inside(float x, float y, float w, float h, float px, float py) {
        return px >= x && py >= y && px < x + w && py < y + h;
    }

    private static void enter(float t, float delay, float cx, float cy) {
        Kx.enter(t - delay, .5f, 12, .97f, cx, cy);
    }

    /** A big button: icon tile, title and a line under it. The first one is filled with the accent. */
    private static boolean big(String id, String[] c, float x, float y, float w, float h, boolean primary) {
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        boolean down = Kx.isActive(id) && over;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        float s = down ? .98f : 1f;
        m.translate(Kx.px(x + w / 2), Kx.px(y + h / 2 - 2 * hv));
        m.scale(s, s);
        m.translate(-Kx.px(x + w / 2), -Kx.px(y + h / 2));
        float r = 18;
        if (primary) {
            Kx.shadow(x, y, w, h, r, 8, 24, 0x997C3AED);
            Kx.box(x, y, w, h, r, Kx.navOn(), 1, 0x59FFFFFF);
            Kx.gloss(x, y, w, h, r);
        } else {
            Kx.shadow(x, y, w, h, r, 8, 22, 0x59000000);
            Kx.box(x, y, w, h, r, Kx.grad(160, 0xC21A1036, 0xD10E0820), 1, over ? 0x80C4B5FD : 0x33FFFFFF);
        }
        if (hv > 0) Kx.rect(x, y, w, h, r, (Math.round(hv * (primary ? 0x26 : 0x1A)) << 24) | 0xFFFFFF);
        float tile = 40;
        Kx.box(x + 11, y + (h - tile) / 2, tile, tile, 12, Kx.solid(primary ? 0x40FFFFFF : 0x29FFFFFF), 0, 0);
        Kx.icon(c[2], x + 11 + 10, y + (h - 20) / 2, 20, 2f, 0xFFFFFFFF);
        float tx = x + 11 + tile + 14, ts = Kx.sz(16), ss = Kx.sz(12);
        // title and line as one block, centred on the button
        float block = ts + 4 + ss, top = y + (h - block) / 2 - 1;
        Kx.text(c[0], tx, top, ts, 800, 0xFFFFFFFF);
        Kx.text(c[1], tx, top + ts + 4, ss, 500, primary ? 0xF0FFFFFF : 0xCCE9E2FF);
        Kx.icon("M9 6l6 6-6 6", x + w - 16 - 16, y + (h - 16) / 2, 16, 2.2f, primary ? 0xE6FFFFFF : 0x99FFFFFF);
        m.popMatrix();
        return Kx.area(id, x, y, w, h);
    }

    /** A small button: icon and label. {@code accent}: a thin accent edge (Krovex Menu, with its key). */
    private static boolean small(String id, String label, String icon, float x, float y, float w, float h, boolean accent) {
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        boolean down = Kx.isActive(id) && over;
        var m = Kx.c.getMatrices();
        if (down) { m.pushMatrix(); m.translate(Kx.px(x + w / 2), Kx.px(y + h / 2)); m.scale(.97f, .97f); m.translate(-Kx.px(x + w / 2), -Kx.px(y + h / 2)); }
        float r = 14;
        Kx.box(x, y, w, h, r, Kx.grad(160, 0xB8180F33, 0xC70D0720), 1, accent ? 0x80A78BFA : over ? 0x66FFFFFF : 0x2EFFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, r, (Math.round(hv * 0x1F) << 24) | 0xFFFFFF);
        float ts = Kx.sz(14);
        Kx.icon(icon, x + 16, y + (h - 18) / 2, 18, 2f, 0xFFFFFFFF);
        Kx.text(label, x + 16 + 18 + 12, y + (h - ts) / 2, ts, 700, 0xFFFFFFFF);
        if (accent && w > 250) {
            String chip = KxBind.menuChip();
            float cw = Kx.chipW(chip, 11);
            Kx.chip(chip, x + w - 14 - cw, y + (h - Kx.sz(11) - 10) / 2);
        }
        if (down) m.popMatrix();
        return Kx.area(id, x, y, w, h);
    }

    private static boolean customize(float x, float y, float w, float h) {
        boolean over = Kx.hover("scene-customize", x, y, w, h);
        float hv = Kx.fade("scene-customize#h", over, .15f);
        Kx.shadow(x, y, w, h, h / 2, 6, 18, 0x807C3AED);
        Kx.box(x, y, w, h, h / 2, Kx.navOn(), 1, 0x59FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, h / 2, (Math.round(hv * 0x2E) << 24) | 0xFFFFFF);
        float ts = Kx.sz(13);
        Kx.icon(IC_BRUSH, x + 14, y + (h - 16) / 2, 16, 2f, 0xFFFFFFFF);
        Kx.text("Customize", x + 14 + 18 + 8, y + (h - ts) / 2, ts, 700, 0xFFFFFFFF);
        return Kx.area("scene-customize", x, y, w, h);
    }
}
