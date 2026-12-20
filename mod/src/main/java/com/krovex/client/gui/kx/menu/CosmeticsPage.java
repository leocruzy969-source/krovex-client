package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.CapeSync;
import com.krovex.client.features.Capes;
import com.krovex.client.features.Emotes;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.Pets;
import com.krovex.client.features.Trails;
import com.krovex.client.gui.kx.Kx;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;

/**
 * Cosmetics: Krovex capes (moved here out of Modules). The cape module ("capes") still stores the settings:
 * enabled = wear a cape, value "cape" = style, value "capecolour" = 0xRRGGBB of the "Custom colour" cape, flag "online" = share it with / see other Krovex players,
 * flag "wavy" (default on) + value "wave" (0..2, default 1) = the ripple drawn by KrovexWavyCapeMixin.
 * Values "wings" / "hat" / "pet" / "trail" = picked index (0 = none) into the lists in Outfits / Pets / Trails.
 * Emotes: the card explains the emote wheel key; flag "emotecam" (default on) = show your own emote from behind.
 */
final class CosmeticsPage implements Page {
    /** A slider or the colour picker changed a value that is not in the file yet: saved when the mouse lets go. */
    private boolean unsaved;

    private void changed(KxMenuScreen menu) {
        if (unsaved) return;
        unsaved = true;
        ScreenEvents.remove(menu).register(s -> saveChanges());      // the menu was closed in the middle of a drag
    }

    private void saveChanges() {
        if (!unsaved) return;
        unsaved = false;
        KrovexClientMod.moduleStateStore().save();
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        var s = store.stateFor("capes");
        // live preview on the right (stays put while the page scrolls): your own player, slowly turning
        if (w >= 860) {
            float pw = 280;
            w -= pw + 16;
            preview(x + w + 16, y, pw, Math.min(h, 500));
        }

        // pets + trails card and emotes card: chip rows wrap, so their heights depend on the width
        float chipsW = w - 110 - 22;
        int petRows = rowsFor(Pets.NAMES, chipsW, true), trailRows = rowsFor(Trails.NAMES, chipsW, true);
        int emoteRows = rowsFor(Emotes.NAMES, w - 44, false);
        float petsH = 62 + (petRows + trailRows) * 48 + 8 + 28;
        float emotesH = 62 + 44 + emoteRows * 34 + 10 + 44 + 14;
        String note = CapeSync.accountNote();
        // cape cards wrap onto rows of equal length (13 cards: 7 + 6 on a wide page) instead of shrinking
        int n = Capes.NAMES.length;
        float gap = 14, ch = 230;
        int fit = Math.max(1, Math.min(n, (int) ((w + gap) / (120 + gap))));
        int cardRows = (n + fit - 1) / fit;
        int cols = (n + cardRows - 1) / cardRows;
        float cw = Math.min(150, (w - gap * (cols - 1)) / cols);
        float cardsH = cardRows * ch + (cardRows - 1) * gap;
        int cur = Capes.myStyle();
        boolean picking = s.enabled() && cur == Capes.CUSTOM;          // the colour picker card shows under the cards
        float pickH = picking ? 14 + 52 + Kx.PICKER_H + 18 : 0;
        float pickBlock = picking ? pickH + 14 : 0;
        float total = 250 + 16 + cardsH + pickBlock + 18 + 186 + 16 + petsH + 16 + emotesH + 16 + 60 + (note.isEmpty() ? 0 : 44);
        float scroll = Kx.beginScroll("cos-scroll", x - 4, y - 4, w + 8, h + 8, total);
        y -= scroll;
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + 60);
        float top = 250;
        Kx.glass(x, y, w, top, 22);
        Kx.head("Capes", x + 22, y + 20, 15, 500, 0xFFFFFFFF);
        ConnChip.draw("cos-conn", x + w - 22, y + 12);
        float rw = Ui.pillW("Reset to default");
        if (Ui.smallPill("cos-reset", "Reset to default", x + w / 2 - rw / 2, y + 10, rw, 36))
            Kx.confirmReset("Your cosmetics go back to default: no cape, no wings, no hat, no pet, no trail, emote camera on, sharing on, wavy on at 100%.", () -> {
                s.setEnabled(false);
                s.setValue("cape", 0);
                s.setValue("capecolour", Capes.DEFAULT_COLOUR);
                s.setValue("wings", 0);
                s.setValue("hat", 0);
                s.setValue("pet", 0);
                s.setValue("trail", 0);
                Emotes.stop();
                s.setFlag("emotecam", true);
                s.setFlag("online", true);
                s.setFlag("wavy", true);
                s.setValue("wave", 1);
                store.save();
                Kx.toast("Reset to default");
            });
        Kx.text("Wear a Krovex cape", x + 22, y + 66, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean on = Kx.toggle("cos-capes", x + w - 22 - 56, y + 54, s.enabled());
        if (on != s.enabled()) { s.setEnabled(on); store.save(); }
        Kx.text("Share my cape and see other Krovex players' capes", x + 22, y + 106, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean share = Kx.toggle("cos-share", x + w - 22 - 56, y + 94, s.flag("online", true));
        if (share != s.flag("online", true)) { s.setFlag("online", share); store.save(); }
        Kx.text("Wavy cape", x + 22, y + 146, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean wavy = Kx.toggle("cos-wavy", x + w - 22 - 56, y + 134, s.flag("wavy", true));
        if (wavy != s.flag("wavy", true)) { s.setFlag("wavy", wavy); store.save(); }
        float wave = (float) s.value("wave", 1);
        Kx.text("Wave strength", x + 22, y + 190, Kx.sz(13), 600, wavy ? 0xFFFFFFFF : Kx.SUB);
        String pct = Math.round(wave * 100) + "%";
        Kx.text(pct, x + w - 22 - Kx.textW(pct, 13, 700), y + 190, Kx.sz(13), 700, Kx.SUB);
        float sx = x + 22 + Kx.textW("Wave strength", 13, 600) + 24, sw = x + w - 22 - Kx.textW("200%", 13, 700) - 18 - sx;
        float nw = Kx.slider("cos-wave", sx, y + 182, sw, 32, 0, 2, .05f, wave);
        if (Math.abs(nw - wave) > 1e-4) { s.setValue("wave", nw); changed(menu); }
        Kx.text("Less wavy", sx, y + 216, Kx.sz(11), 500, Kx.SUB2);
        Kx.textR("More wavy", sx + sw, y + 216, Kx.sz(11), 500, Kx.SUB2);
        Kx.endEnter();

        // cape cards: the back of each cape (what other players see), click to wear it
        Kx.enter(t - .06f, .5f, 12, .97f, x + w / 2, y + top + 140);
        float cy = y + top + 16;
        for (int i = 0; i < n; i++) {
            int row = i / cols, inRow = Math.min(cols, n - row * cols);
            float cx = x + (w - (cw * inRow + gap * (inRow - 1))) / 2 + (i - row * cols) * (cw + gap);
            float ry = cy + row * (ch + gap);
            boolean sel = s.enabled() && cur == i;
            Kx.glass(cx, ry, cw, ch, 18);
            float pw = Math.min(cw - 40, 90), ph = pw * 1.6f;
            drawCape(i, cx + (cw - pw) / 2, ry + 18, pw, ph);
            Kx.textC(Kx.fit(Capes.NAMES[i], cw - 16, 13, 700), cx + cw / 2, ry + ch - 34, 13, 700, 0xFFFFFFFF, Kx.Font.BODY);
            if (Kx.fade("cos-cape-" + i + "#s", sel, .15f) > 0) Kx.outline(cx, ry, cw, ch, 18, 2, 0xFFC4B5FD);
            if (Kx.area("cos-cape-" + i, cx, ry, cw, ch)) {
                s.setValue("cape", i);
                s.setEnabled(true);
                store.save();
            }
        }
        // custom cape colour: hue bar + shade bar, stored as module value "capecolour" (0xRRGGBB)
        if (picking) {
            float gy = cy + cardsH + 14;
            Kx.glass(x, gy, w, pickH, 22);
            int colour = Capes.myColour();
            Kx.text("Custom cape colour", x + 22, gy + 26, Kx.sz(13), 600, 0xFFFFFFFF);
            Kx.textR(String.format("#%06X", colour), x + w - 22, gy + 26, Kx.sz(13), 700, Kx.SUB);
            int picked = Kx.colourPicker("cos-capecolour", colour, x + 22, gy + 14 + 52, w - 44);
            if (picked != colour) { s.setValue("capecolour", picked); changed(menu); }
        }
        if (!Kx.dragging("cos-wave") && !Kx.dragging("cos-capecolour-hue") && !Kx.dragging("cos-capecolour-shade")) saveChanges();
        Kx.endEnter();

        // wings and hats: chip rows, picked index stored as module values "wings" / "hat"
        float oy = cy + cardsH + pickBlock + 18;
        Kx.enter(t - .12f, .5f, 12, .97f, x + w / 2, oy + 90);
        Kx.glass(x, oy, w, 186, 22);
        Kx.head("Wings and hats", x + 22, oy + 20, 15, 500, 0xFFFFFFFF);
        int wings = Outfits.myWings(), hat = Outfits.myHat();
        Kx.text("Wings", x + 22, oy + 74, Kx.sz(13), 600, 0xFFFFFFFF);
        float px = x + 110;
        for (int i = 0; i < Outfits.WING_NAMES.length; i++) {
            if (Ui.tabPill("cos-wing-" + i, Outfits.WING_NAMES[i], px, oy + 62, 40, wings == i)) { s.setValue("wings", i); store.save(); }
            px += Ui.pillW(Outfits.WING_NAMES[i]) + 8;
        }
        Kx.text("Hat", x + 22, oy + 130, Kx.sz(13), 600, 0xFFFFFFFF);
        px = x + 110;
        for (int i = 0; i < Outfits.HAT_NAMES.length; i++) {
            if (Ui.tabPill("cos-hat-" + i, Outfits.HAT_NAMES[i], px, oy + 118, 40, hat == i)) { s.setValue("hat", i); store.save(); }
            px += Ui.pillW(Outfits.HAT_NAMES[i]) + 8;
        }
        Kx.endEnter();

        // shoulder pets and trails: same chip rows, module values "pet" / "trail"
        float py = oy + 186 + 16;
        Kx.enter(t - .18f, .5f, 12, .97f, x + w / 2, py + 90);
        Kx.glass(x, py, w, petsH, 22);
        Kx.head("Pets and trails", x + 22, py + 20, 15, 500, 0xFFFFFFFF);
        Kx.text("Pet", x + 22, py + 74, Kx.sz(13), 600, 0xFFFFFFFF);
        int pet = pickRow("cos-pet-", Pets.NAMES, Outfits.myPet(), x + 110, py + 62, chipsW);
        if (pet >= 0) { s.setValue("pet", pet); store.save(); }
        float ty = py + 62 + petRows * 48 + 8;
        Kx.text("Trail", x + 22, ty + 12, Kx.sz(13), 600, 0xFFFFFFFF);
        int trail = pickRow("cos-trail-", Trails.NAMES, Outfits.myTrail(), x + 110, ty, chipsW);
        if (trail >= 0) { s.setValue("trail", trail); store.save(); }
        Kx.text("A pet sits on your shoulder. A trail shows behind you while you move (you see your own in F5).",
                x + 22, ty + trailRows * 48 + 2, Kx.sz(11), 500, Kx.SUB2);
        Kx.endEnter();

        // emotes: the card says how to use the wheel, plus the emote camera switch
        float ey = py + petsH + 16;
        Kx.enter(t - .24f, .5f, 12, .97f, x + w / 2, ey + 70);
        Kx.glass(x, ey, w, emotesH, 22);
        Kx.head("Emotes", x + 22, ey + 20, 15, 500, 0xFFFFFFFF);
        String key = Emotes.KEY == null ? "Y" : Emotes.KEY.getBoundKeyLocalizedText().getString();
        Kx.text(Kx.fit("Hold " + key + " in game, move the mouse to an emote and let go. Moving or being hit stops it. "
                + "Change the key in Controls.", w - 44, Kx.sz(13), 600), x + 22, ey + 62, Kx.sz(13), 600, 0xFFFFFFFF);
        float ex = x + 22, eyy = ey + 62 + 36;
        for (int i = 0; i < Emotes.count(); i++) {
            float cwid = Kx.chipW(Emotes.NAMES[i], 11);
            if (ex > x + 22 && ex + cwid > x + w - 22) { ex = x + 22; eyy += 34; }
            Kx.chip(Emotes.NAMES[i], ex, eyy);
            if (Kx.area("cos-emote-" + i, ex, eyy, cwid, 28)) Emotes.preview(i);     // plays on the preview model only
            ex += cwid + 8;
        }
        float cy2 = ey + 62 + 44 + emoteRows * 34 + 10;
        Kx.text("Show my emote from behind (F5)", x + 22, cy2 + 12, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean cam = Kx.toggle("cos-emotecam", x + w - 22 - 56, cy2, s.flag("emotecam", true));
        if (cam != s.flag("emotecam", true)) { s.setFlag("emotecam", cam); store.save(); }
        Kx.endEnter();

        float ny = ey + emotesH + 16;
        if (!note.isEmpty()) {
            Kx.text(Kx.fit(note, w - 8, Kx.sz(12), 700), x + 4, ny, Kx.sz(12), 700, 0xFFFFFFFF);
            ny += 44;
        }
        Kx.para("Other Krovex players see your cape, wings, hat, pet, trail and emotes while sharing is on (you sign in once per game "
                + "start through Mojang; the cape server only keeps your Minecraft ID and what you picked). Players without Krovex "
                + "see your normal cape.",
                x + 4, ny, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
        Kx.endScroll();
    }

    private static long prevNanos;
    private static float prevYaw, prevMx;
    private static boolean prevDrag;

    /** Your player with what you picked (cape, wings, hat, pet), turning; a hint outside a world. */
    private static void preview(float x, float y, float w, float h) {
        Kx.glass(x, y, w, h, 22);
        Kx.head("Preview", x + 22, y + 20, 15, 500, 0xFFFFFFFF);
        var ps = VisualPreviews.playerState();
        if (ps == null) {
            float ty = y + h / 2 - 20;
            for (String line : Kx.wrap("Join a world to see yourself here with your cape, wings, hat and pet.", w - 44, Kx.sz(13), 500)) {
                Kx.textC(line, x + w / 2, ty, Kx.sz(13), 500, Kx.SUB, Kx.Font.BODY);
                ty += 22;
            }
            return;
        }
        // turns by itself (one turn in 10 s); drag sideways to turn it by hand
        long now = System.nanoTime();
        float dt = prevNanos == 0 ? 0 : Math.min(.1f, (now - prevNanos) / 1e9f);
        prevNanos = now;
        Kx.clicked("cos-preview", x, y + 44, w, h - 44);
        if (Kx.dragging("cos-preview")) {
            if (prevDrag) prevYaw += (Kx.mx - prevMx) * .9f;
            prevDrag = true;
            prevMx = Kx.mx;
        } else {
            prevDrag = false;
            prevYaw += dt * 36f;
        }
        float yaw = ((prevYaw % 360f) + 360f) % 360f;
        Emotes.previewState(ps);
        try {
            VisualPreviews.model(ps, x + 16, y + 56, w - 32, h - 56 - 44, 2.9f, VisualPreviews.view(yaw, -8));
        } catch (RuntimeException ignored) {
            // the preview is only a picture
        }
        Kx.textC("Drag to turn \u00b7 click an emote to try it", x + w / 2, y + h - 32, Kx.sz(11), 500, Kx.SUB2, Kx.Font.BODY);
    }

    /** How many rows a wrapping row of pills (or small chips) needs in {@code avail} design units. */
    private static int rowsFor(String[] names, float avail, boolean pills) {
        int rows = 1;
        float px = 0;
        for (String n : names) {
            float pw = pills ? Ui.pillW(n) : Kx.chipW(n, 11);
            if (px > 0 && px + pw > avail) { rows++; px = 0; }
            px += pw + 8;
        }
        return rows;
    }

    /** A wrapping row of pick pills (48 per row); returns the clicked index or -1. */
    private static int pickRow(String id, String[] names, int current, float x, float y, float avail) {
        int hit = -1;
        float px = 0;
        for (int i = 0; i < names.length; i++) {
            float pw = Ui.pillW(names[i]);
            if (px > 0 && px + pw > avail) { px = 0; y += 48; }
            if (Ui.tabPill(id + i, names[i], x + px, y, 40, current == i)) hit = i;
            px += pw + 8;
        }
        return hit;
    }

    /** The outside face of the cape texture (10 x 16 at 1,1, what players behind you see) scaled into (x, y, w, h). */
    private static void drawCape(int style, float x, float y, float w, float h) {
        Identifier id = Capes.texture(style);
        if (id == null) return;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(x), Kx.px(y));
        m.scale(Kx.px(w) / 10f, Kx.px(h) / 16f);
        Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, id, 0, 0, 1f, 1f, 10, 16, 64, 32, Kx.raw(0xFFFFFFFF));
        m.popMatrix();
    }
}
