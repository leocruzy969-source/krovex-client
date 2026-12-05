package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Capes;
import com.krovex.client.features.Outfits;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;

/**
 * Cosmetics: Krovex capes (moved here out of Modules). The cape module ("capes") still stores the settings:
 * enabled = wear a cape, value "cape" = style, flag "online" = share it with / see other Krovex players,
 * flag "wavy" (default on) + value "wave" (0..2, default 1) = the ripple drawn by KrovexWavyCapeMixin.
 */
final class CosmeticsPage implements Page {
    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        var s = store.stateFor("capes");

        float total = 236 + 16 + 230 + 18 + 186 + 16 + 60;
        float scroll = Kx.beginScroll("cos-scroll", x - 4, y - 4, w + 8, h + 8, total);
        y -= scroll;
        Kx.enter(t, .5f, 12, .97f, x + w / 2, y + 60);
        float top = 236;
        Kx.glass(x, y, w, top, 22);
        Kx.head("Capes", x + 22, y + 20, 15, 500, 0xFFFFFFFF);
        float rw = Ui.pillW("Reset to default");
        if (Ui.smallPill("cos-reset", "Reset to default", x + w / 2 - rw / 2, y + 10, rw, 36))
            Kx.confirmReset("Your cosmetics go back to default: no cape, no wings, no hat, sharing on, wavy on at 100%.", () -> {
                s.setEnabled(false);
                s.setValue("cape", 0);
                s.setValue("wings", 0);
                s.setValue("hat", 0);
                s.setFlag("online", true);
                s.setFlag("wavy", true);
                s.setValue("wave", 1);
                store.save();
                Kx.toast("Reset to default");
            });
        Kx.text("Wear a Krovex cape", x + 22, y + 52, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean on = Kx.toggle("cos-capes", x + w - 22 - 56, y + 40, s.enabled());
        if (on != s.enabled()) { s.setEnabled(on); store.save(); }
        Kx.text("Share my cape and see other Krovex players' capes", x + 22, y + 92, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean share = Kx.toggle("cos-share", x + w - 22 - 56, y + 80, s.flag("online", true));
        if (share != s.flag("online", true)) { s.setFlag("online", share); store.save(); }
        Kx.text("Wavy cape", x + 22, y + 132, Kx.sz(13), 600, 0xFFFFFFFF);
        boolean wavy = Kx.toggle("cos-wavy", x + w - 22 - 56, y + 120, s.flag("wavy", true));
        if (wavy != s.flag("wavy", true)) { s.setFlag("wavy", wavy); store.save(); }
        float wave = (float) s.value("wave", 1);
        Kx.text("Wave strength", x + 22, y + 176, Kx.sz(13), 600, wavy ? 0xFFFFFFFF : Kx.SUB);
        String pct = Math.round(wave * 100) + "%";
        Kx.text(pct, x + w - 22 - Kx.textW(pct, 13, 700), y + 176, Kx.sz(13), 700, Kx.SUB);
        float sx = x + 22 + Kx.textW("Wave strength", 13, 600) + 24, sw = x + w - 22 - Kx.textW("200%", 13, 700) - 18 - sx;
        float nw = Kx.slider("cos-wave", sx, y + 168, sw, 32, 0, 2, .05f, wave);
        if (Math.abs(nw - wave) > 1e-4) { s.setValue("wave", nw); store.save(); }
        Kx.text("Less wavy", sx, y + 202, Kx.sz(11), 500, Kx.SUB2);
        Kx.textR("More wavy", sx + sw, y + 202, Kx.sz(11), 500, Kx.SUB2);
        Kx.endEnter();

        // cape cards: the back of each cape (what other players see), click to wear it
        Kx.enter(t - .06f, .5f, 12, .97f, x + w / 2, y + top + 140);
        float cy = y + top + 16;
        int n = Capes.NAMES.length;
        float gap = 14, cw = Math.min(150, (w - gap * (n - 1)) / n), ch = 230;
        float cx0 = x + (w - (cw * n + gap * (n - 1))) / 2;
        int cur = Capes.myStyle();
        for (int i = 0; i < n; i++) {
            float cx = cx0 + i * (cw + gap);
            boolean sel = s.enabled() && cur == i;
            Kx.glass(cx, cy, cw, ch, 18);
            float pw = Math.min(cw - 40, 90), ph = pw * 1.6f;
            drawCape(i, cx + (cw - pw) / 2, cy + 18, pw, ph);
            Kx.textC(Kx.fit(Capes.NAMES[i], cw - 16, 13, 700), cx + cw / 2, cy + ch - 34, 13, 700, 0xFFFFFFFF, Kx.Font.BODY);
            if (Kx.fade("cos-cape-" + i + "#s", sel, .15f) > 0) Kx.outline(cx, cy, cw, ch, 18, 2, 0xFFC4B5FD);
            if (Kx.area("cos-cape-" + i, cx, cy, cw, ch)) {
                s.setValue("cape", i);
                s.setEnabled(true);
                store.save();
            }
        }
        Kx.endEnter();

        // wings and hats: chip rows, picked index stored as module values "wings" / "hat"
        float oy = cy + ch + 18;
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
        float ny = oy + 186 + 16;
        Kx.para("Other Krovex players see your cape, wings and hat while sharing is on (you sign in once per game start through Mojang; "
                + "the cape server only keeps your Minecraft ID and what you picked). Players without Krovex see your normal cape.",
                x + 4, ny, w - 8, Kx.sz(12), 500, Kx.SUB, 1.5f);
        Kx.endEnter();
        Kx.endScroll();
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
