package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.CapeSync;
import com.krovex.client.features.Capes;
import com.krovex.client.features.Emotes;
import com.krovex.client.features.Outfits;
import com.krovex.client.features.PartyDance;
import com.krovex.client.features.Pets;
import com.krovex.client.features.SavedOutfits;
import com.krovex.client.features.SkyCloth;
import com.krovex.client.features.Trails;
import com.krovex.client.gui.kx.Kx;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;

/**
 * Cosmetics: Krovex capes (moved here out of Modules). The cape module ("capes") still stores the settings:
 * enabled = wear a cape, value "cape" = style, value "capecolour" = 0xRRGGBB of the "Custom colour" cape, value "sky" = the sky
 * of the "Your sky" cape and wings (index into SkyCloth.KINDS), flag "online" = share it with / see other Krovex players,
 * flag "wavy" (default on) + value "wave" (0..2, default 1) = the ripple drawn by KrovexWavyCapeMixin.
 * Values "wings" / "hat" / "pet" / "trail" = picked index (0 = none) into the lists in Outfits / Pets / Trails.
 * Emotes: the card explains the emote wheel key; flag "emotecam" (default on) = show your own emote in third person; value "emoteview" 0 behind / 1 in front.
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
        float emotesH = 62 + 20 + 44 + emoteRows * 34 + 10 + 44 + 14;
        String note = CapeSync.accountNote();
        // cape cards wrap onto rows of equal length (19 cards: 7 + 7 + 5 on a wide page) instead of shrinking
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
        int saved = SavedOutfits.all().size();
        int ocols = Math.max(1, (int) ((w - 44 + OGAP) / (OCARD_W + OGAP)));
        int orows = (saved + ocols - 1) / ocols;
        float savedH = 62 + (saved == 0 ? 34 : orows * OCARD_H + (orows - 1) * OGAP) + 22;
        // the skies to choose from show under what wears one: the cape cards, or the wings when only those do
        int wings = Outfits.myWings(), hat = Outfits.myHat();
        int wingRows = rowsFor(Outfits.WING_NAMES, chipsW, true);
        float wingsH = 186 + (wingRows - 1) * 48;
        boolean skyCape = s.enabled() && cur == Capes.SKY, skyWings = !skyCape && wings == Outfits.WING_SKY;
        int skyCols = Math.max(1, (int) ((w - 44 + SKY_GAP) / (SKY_W + SKY_GAP)));
        int skyRows = (SkyCloth.KINDS.length + skyCols - 1) / skyCols;
        float skyH = 62 + skyRows * (SKY_H + SKY_GAP) - SKY_GAP + 22;
        if (skyCape) pickBlock = skyH + 14;
        float skyBlock = skyWings ? skyH + 16 : 0;
        float total = 290 + 16 + savedH + 16 + cardsH + pickBlock + 18 + wingsH + skyBlock + 16 + petsH + 16 + emotesH + 16 + 78 + (note.isEmpty() ? 0 : 44);
        float scroll = Kx.beginScroll("cos-scroll", x - 4, y - 4, w + 8, h + 8, total);
        y -= scroll;
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + 60);
        float top = 290;
        Kx.glass(x, y, w, top, 22);
        Kx.head("Capes", x + 22, y + 20, 15, 500, 0xFFFFFFFF);
        ConnChip.draw("cos-conn", x + w - 22, y + 12);
        float rw = Ui.pillW("Reset to default");
        if (Ui.smallPill("cos-reset", "Reset to default", x + w / 2 - rw / 2, y + 10, rw, 36))
            Kx.confirmReset("Your cosmetics go back to default: no cape, no wings, no hat, no pet, no trail, emote camera on, Aurora Ribbons as your sky, sharing on, wavy on at 100%, wet in the rain off.", () -> {
                s.setEnabled(false);
                s.setValue("cape", 0);
                s.setValue("capecolour", Capes.DEFAULT_COLOUR);
                s.setValue("sky", SkyCloth.DEFAULT);
                s.setValue("wings", 0);
                s.setValue("hat", 0);
                s.setValue("pet", 0);
                s.setValue("trail", 0);
                Emotes.stop();
                s.setFlag("emotecam", true);
                s.setValue("emoteview", 0);
                s.setFlag("online", true);
                s.setFlag("wavy", true);
                s.setValue("wave", 1);
                s.setFlag("wet", false);
                store.save();
                Kx.toast("Reset to default");
            });
        Kx.text("Wear a Krovex cape", x + 22, y + 66, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean on = Kx.toggle("cos-capes", x + w - 22 - 56, y + 54, s.enabled());
        if (on != s.enabled()) { s.setEnabled(on); store.save(); }
        Kx.text("Share mine and see other players' cosmetics and animations", x + 22, y + 106, Kx.sz(13), 600, 0xFFFFFFFF);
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
        Kx.text("Wet in the rain (darker, heavier cape)", x + 22, y + 256, Kx.sz(13), 600, wavy ? 0xFFFFFFFF : Kx.SUB);
        boolean wet = Kx.toggle("cos-wet", x + w - 22 - 56, y + 244, s.flag("wet", false));
        if (wet != s.flag("wet", false)) { s.setFlag("wet", wet); store.save(); }
        Kx.endEnter();

        // saved outfits: what you wear, saved under a name and worn again with one click
        float sy = y + top + 16;
        Kx.enter(t - .03f, .5f, 12, .97f, x + w / 2, sy + savedH / 2);
        savedOutfits(x, sy, w, savedH, ocols);
        Kx.endEnter();

        // cape cards: the back of each cape (what other players see), click to wear it
        Kx.enter(t - .06f, .5f, 12, .97f, x + w / 2, y + top + 140);
        float cy = sy + savedH + 16;
        for (int k = 0; k < n; k++) {
            int i = capeAt(k, n);                                       // k = place on the page, i = the saved cape index
            int row = k / cols, inRow = Math.min(cols, n - row * cols);
            float cx = x + (w - (cw * inRow + gap * (inRow - 1))) / 2 + (k - row * cols) * (cw + gap);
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
        if (skyCape) skyPicker(x, cy + cardsH + 14, w, skyH, skyCols);
        if (!Kx.dragging("cos-wave") && !Kx.dragging("cos-capecolour-hue") && !Kx.dragging("cos-capecolour-shade")) saveChanges();
        Kx.endEnter();

        // wings and hats: chip rows, picked index stored as module values "wings" / "hat"
        float oy = cy + cardsH + pickBlock + 18;
        Kx.enter(t - .12f, .5f, 12, .97f, x + w / 2, oy + 90);
        Kx.glass(x, oy, w, wingsH, 22);
        Kx.head("Wings and hats", x + 22, oy + 20, 15, 500, 0xFFFFFFFF);
        Kx.text("Wings", x + 22, oy + 74, Kx.sz(13), 600, 0xFFFFFFFF);
        int newWings = pickRow("cos-wing-", Outfits.WING_NAMES, wings, x + 110, oy + 62, chipsW);
        if (newWings >= 0) { s.setValue("wings", newWings); store.save(); }
        float hy = oy + wingsH - 68;
        Kx.text("Hat", x + 22, hy + 12, Kx.sz(13), 600, 0xFFFFFFFF);
        int newHat = pickRow("cos-hat-", Outfits.HAT_NAMES, hat, x + 110, hy, chipsW);
        if (newHat >= 0) { s.setValue("hat", newHat); store.save(); }
        if (skyWings) skyPicker(x, oy + wingsH + 16, w, skyH, skyCols);
        Kx.endEnter();

        // shoulder pets and trails: same chip rows, module values "pet" / "trail"
        float py = oy + wingsH + skyBlock + 16;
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
        String along = PartyDance.KEY == null || PartyDance.KEY.isUnbound() ? "Set the Dance along key in Controls."
                : "Players near you press " + PartyDance.KEY.getBoundKeyLocalizedText().getString() + " to join in.";
        Kx.text(Kx.fit("Groove, Shuffle, Robot and Disco are party dances. " + along,
                w - 44, Kx.sz(11), 500), x + 22, ey + 83, Kx.sz(11), 500, Kx.SUB2);
        float ex = x + 22, eyy = ey + 82 + 36;
        for (int i = 0; i < Emotes.count(); i++) {
            float cwid = Kx.chipW(Emotes.NAMES[i], 11);
            if (ex > x + 22 && ex + cwid > x + w - 22) { ex = x + 22; eyy += 34; }
            Kx.chip(Emotes.NAMES[i], ex, eyy);
            if (Kx.area("cos-emote-" + i, ex, eyy, cwid, 28)) Emotes.preview(i);     // plays on the preview model only
            ex += cwid + 8;
        }
        float cy2 = ey + 82 + 44 + emoteRows * 34 + 10;
        Kx.text("Show my emote in third person (F5)", x + 22, cy2 + 12, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean cam = Kx.toggle("cos-emotecam", x + w - 22 - 56, cy2, s.flag("emotecam", true));
        if (cam != s.flag("emotecam", true)) { s.setFlag("emotecam", cam); store.save(); }
        boolean front = s.value("emoteview", 0) >= .5;                    // camera behind you or in front of you
        float vx = x + w - 22 - 56 - 12 - 196;
        if (Kx.pill("cos-emoteview-back", "Behind", vx, cy2, 94, 30, front ? Kx.Pill.GHOST : Kx.Pill.PRIMARY) && front) {
            s.setValue("emoteview", 0); store.save();
        }
        if (Kx.pill("cos-emoteview-front", "In front", vx + 102, cy2, 94, 30, front ? Kx.Pill.PRIMARY : Kx.Pill.GHOST) && !front) {
            s.setValue("emoteview", 1); store.save();
        }
        Kx.endEnter();

        float ny = ey + emotesH + 16;
        if (!note.isEmpty()) {
            Kx.text(Kx.fit(note, w - 8, Kx.sz(12), 700), x + 4, ny, Kx.sz(12), 700, 0xFFFFFFFF);
            ny += 44;
        }
        Kx.para("While sharing is on, the Minecraft IDs of players near you are looked up on the Krovex cape server, so you see what they "
                + "wear, also when you wear nothing yourself. Other Krovex players see your cape, wings, hat, pet, trail, emotes and Player Animations (for that "
                + "you sign in once per game start through Mojang; the server keeps your Minecraft ID and what you picked). Players "
                + "without Krovex see your normal cape.",
                x + 4, ny, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
        Kx.endScroll();
    }

    private static final float SKY_W = 88, SKY_H = 55, SKY_GAP = 10;

    /** The 35 skies of the "Your sky" cape and wings: a click changes both. */
    private static void skyPicker(float x, float y, float w, float h, int cols) {
        Kx.glass(x, y, w, h, 22);
        Kx.head("Your sky", x + 22, y + 20, 15, 500, 0xFFFFFFFF);
        int cur = Capes.mySky(), shown = cur;
        float used = cols * SKY_W + (cols - 1) * SKY_GAP, gx = x + (w - used) / 2, gy = y + 62;
        for (int i = 0; i < SkyCloth.KINDS.length; i++) {
            float tx = gx + i % cols * (SKY_W + SKY_GAP), ty = gy + i / cols * (SKY_H + SKY_GAP);
            SkyCards.picture(SkyCloth.preset(i), tx, ty, SKY_W, SKY_H, 10);
            boolean over = Kx.hover("cos-sky-" + i, tx, ty, SKY_W, SKY_H);
            if (over) shown = i;
            if (i == cur) Kx.outline(tx - 2, ty - 2, SKY_W + 4, SKY_H + 4, 12, 2, 0xFFC4B5FD);
            else Kx.outline(tx, ty, SKY_W, SKY_H, 10, 1, over ? 0x99FFFFFF : 0x33FFFFFF);
            if (Kx.area("cos-sky-" + i, tx, ty, SKY_W, SKY_H)) Capes.skyKind(SkyCloth.KINDS[i]);
        }
        Kx.textR(SkyCloth.name(shown), x + w - 22, y + 22, Kx.sz(13), 700, Kx.SUB);
    }

    private static long prevNanos;
    private static float prevYaw, prevMx;
    private static boolean prevDrag;
    private static float walk, walkPhase;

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
        // with a trail picked the model walks in place (limbs only, it stays where it is) and the trail drifts off behind it;
        // an emote picked on the page plays standing still
        int trail = Outfits.myTrail();
        boolean walking = trail > 0 && !Emotes.previewing();
        walk = Math.clamp(walk + (walking ? dt : -dt) * 4f, 0f, 1f);
        if (walk > 0) {
            walkPhase += dt * 14f;
            ps.limbSwingAnimationProgress = walkPhase;
            ps.limbSwingAmplitude = .8f * walk;
        }
        TrailPreview.step(trail, walking);
        var q = VisualPreviews.view(yaw, -8);
        float mx = x + 16, my = y + 56, mw = w - 32, mh = h - 56 - 44;
        Kx.clip(x, y + 44, w, h - 44 - 40);
        try {
            TrailPreview.draw(ps, q, mx, my, mw, mh, 2.9f, true);
            VisualPreviews.model(ps, mx, my, mw, mh, 2.9f, q);
            TrailPreview.draw(ps, q, mx, my, mw, mh, 2.9f, false);
        } catch (RuntimeException ignored) {
            // the preview is only a picture
        } finally {
            Kx.unclip();
        }
        Kx.textC("Drag to turn \u00b7 click an emote to try it", x + w / 2, y + h - 32, Kx.sz(11), 500, Kx.SUB2, Kx.Font.BODY);
    }

    private static final float OCARD_W = 260, OCARD_H = 122, OGAP = 12;
    /** The outfit whose name is being edited (-1 = none) and the text typed so far. */
    private int renaming = -1;
    private String renameText = "";

    /** The Saved outfits card: Save current, then one card per outfit with Wear, Rename, Delete. */
    private void savedOutfits(float x, float y, float w, float h, int cols) {
        Kx.glass(x, y, w, h, 22);
        Kx.head("Saved outfits", x + 22, y + 20, 15, 500, 0xFFFFFFFF);
        var list = SavedOutfits.all();
        boolean full = list.size() >= SavedOutfits.MAX;
        String label = full ? "Full (" + SavedOutfits.MAX + " of " + SavedOutfits.MAX + ")" : "Save current";
        float bw = Ui.pillW(label);
        if (Kx.pill("cos-out-save", label, x + w - 22 - bw, y + 12, bw, 36, full ? Kx.Pill.GLASS : Kx.Pill.PRIMARY, 18, !full)
                && SavedOutfits.saveCurrent()) Kx.toast("Outfit saved");
        if (list.isEmpty()) {
            Kx.text(Kx.fit("Save what you wear now (cape, wings, hat, pet, trail) and put it back on with one click. Up to "
                    + SavedOutfits.MAX + " outfits.", w - 44, Kx.sz(12), 500), x + 22, y + 62, Kx.sz(12), 500, Kx.SUB2);
            return;
        }
        if (renaming >= list.size()) renaming = -1;
        float gx = x + 22, gy = y + 62;
        for (int i = 0; i < list.size(); i++) {
            var o = list.get(i);
            float cx = gx + (i % cols) * (OCARD_W + OGAP), cy = gy + (i / cols) * (OCARD_H + OGAP);
            boolean on = SavedOutfits.wearing(i);
            Kx.glass(cx, cy, OCARD_W, OCARD_H, 16);
            if (Kx.fade("cos-out-" + i + "#on", on, .15f) > 0) Kx.outline(cx, cy, OCARD_W, OCARD_H, 16, 2, 0xFFC4B5FD);
            // the cape on the left: its texture, or an empty slot for no cape
            int cape = SavedOutfits.capeIndex(o.cape());
            if (cape >= 0) drawCape(cape == Capes.CUSTOM ? Capes.CUSTOM_FLAG | (o.capeColour() & 0xFFFFFF)
                    : cape == Capes.SKY && SkyCloth.index(o.sky()) >= 0 ? Capes.SKY_FLAG | SkyCloth.index(o.sky()) : cape, cx + 14, cy + 14, 30, 48);
            else Kx.outline(cx + 14, cy + 14, 30, 48, 4, 1, 0x33FFFFFF);
            float tx = cx + 56, tw = OCARD_W - 56 - 12;
            String fid = "cos-out-name-" + i;
            if (renaming == i) {
                renameText = Kx.field(fid, renameText, "Outfit name", tx - 4, cy + 8, tw + 4, 32, 16, null, SavedOutfits.MAX_NAME);
                if (!Kx.focused(fid)) {                             // Enter, Esc or a click elsewhere: keep the new name
                    SavedOutfits.rename(i, renameText);
                    renaming = -1;
                }
            } else {
                Kx.text(Kx.fit(o.name(), tw, Kx.sz(14), 700), tx, cy + 16, Kx.sz(14), 700, 0xFFFFFFFF);
            }
            String capeLine = SavedOutfits.capeName(o.cape()) + (cape == Capes.CUSTOM ? String.format(" #%06X", o.capeColour() & 0xFFFFFF)
                    : cape == Capes.SKY && SkyCloth.index(o.sky()) >= 0 ? " \u00b7 " + SkyCloth.name(SkyCloth.index(o.sky())) : "");
            Kx.text(Kx.fit(capeLine, tw, Kx.sz(11), 500), tx, cy + 40, Kx.sz(11), 500, Kx.SUB);
            String rest = name(Outfits.WING_NAMES, Outfits.indexOf(Outfits.WING_KEYS, o.wings())) + " \u00b7 "
                    + name(Outfits.HAT_NAMES, Outfits.indexOf(Outfits.HAT_KEYS, o.hat())) + " \u00b7 "
                    + name(Pets.NAMES, Outfits.indexOf(Outfits.PET_KEYS, o.pet())) + " \u00b7 "
                    + name(Trails.NAMES, Outfits.indexOf(Outfits.TRAIL_KEYS, o.trail()));
            Kx.text(Kx.fit(rest, tw, Kx.sz(11), 500), tx, cy + 56, Kx.sz(11), 500, Kx.SUB2);
            float by = cy + OCARD_H - 14 - 30, bx = cx + 12;
            if (Kx.pill("cos-out-wear-" + i, on ? "Worn" : "Wear", bx, by, 70, 30, on ? Kx.Pill.GLASS : Kx.Pill.PRIMARY, 15, !on)) {
                SavedOutfits.wear(i);
                Kx.toast("Wearing " + o.name());
            }
            if (Kx.pill("cos-out-ren-" + i, "Rename", bx + 76, by, 80, 30, Kx.Pill.GHOST) && renaming != i) {
                renaming = i;
                renameText = o.name();
                Kx.setFocus(fid);
            }
            final int at = i;
            if (Kx.pill("cos-out-del-" + i, "Delete", bx + 162, by, 72, 30, Kx.Pill.GHOST))
                Kx.confirmDanger("Delete this outfit?", "\"" + o.name() + "\" is removed from your saved outfits. What you wear now does not change.",
                        "Yes, delete", () -> { renaming = -1; SavedOutfits.delete(at); });
        }
    }

    private static String name(String[] names, int i) { return i >= 0 && i < names.length ? names[i] : names[0]; }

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

    /** The cape index shown at place {@code k} of {@code n}: every cape in index order, but Custom colour last. */
    private static int capeAt(int k, int n) {
        if (k == n - 1) return Capes.CUSTOM;
        return k < Capes.CUSTOM ? k : k + 1;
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
