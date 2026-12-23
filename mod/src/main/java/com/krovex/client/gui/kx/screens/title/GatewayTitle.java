package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxPaint;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.KxUpdateScreen;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPresetStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.world.level.storage.LevelSummary;

/**
 * The Gateway title screen: the stone hall of {@link GatewayRenderer}, the wordmark and one column of buttons on the left.
 * The big row the mouse is on lights up and grows; Singleplayer also has Continue, which opens the world played last. Bottom
 * right: "Choose your sky", which switches the Krovex sky in the opening (and in the game). The other buttons do the same as on the
 * other Krovex titles.
 */
public final class GatewayTitle {
    private GatewayTitle() {}

    private static final String IC_WORLD = "M4 20l5-14 3 8 3-5 5 11z",
            IC_GLOBE = "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18",
            IC_REALMS = "M12 3l8 4v6c0 4-3.500 7-8 8c-4.500-1-8-4-8-8V7z",
            IC_MENU = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z",
            IC_OPTIONS = "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M16 4v4M10 10v4M18 16v4",
            IC_MODS = "M9 3h6v4h4v6h-4v4H9v-4H5V7h4z",
            IC_LANG = "M4 5h9M8.5 3v2M6 5c0 4 3 7 6 8M11 5c0 4-3 8-7 9M13 21l4-10 4 10M14.5 17h5",
            IC_ACCESS = "M12 6a2 2 0 1 0 0-4a2 2 0 0 0 0 4zM4 8l8 2 8-2M12 10v5l-3 6M12 15l3 6",
            IC_QUIT = "M12 3v8M6.3 6.3a8 8 0 1 0 11.4 0",
            IC_PLAY = "M8 5l11 7-11 7z",
            IC_SKY = "M20 14.5A8.5 8.5 0 1 1 9.500 4a7 7 0 0 0 10.500 10.500z";

    public static void ui(KxTitleScreen screen, float t) {
        float W = Kx.W, H = Kx.H;
        // ---------------- the hall, faded up from the dark base
        Kx.rect(0, 0, W, H, 0, Kx.BG);
        boolean drawn = GatewayRenderer.draw(GatewayRenderer.sky(), Kx.px(W), Kx.px(H));
        float up = Kx.approach("gateway-up", drawn ? 1 : 0, .5f) * Math.clamp((t + .15f) / .8f, 0f, 1f);
        if (drawn) {
            if (up < 1) Kx.rectRaw(0, 0, W, H, 0, Math.round((1 - up) * 255) << 24 | 0x05060A);
            Kx.box(0, 0, W * .42f, H, 0, KxPaint.Gradient.of(90, 0x9906070C, 0x0006070C), 0, 0);      // the buttons stay readable on bright skies
            Kx.box(0, H * .86f, W, H * .14f, 0, KxPaint.Gradient.of(180, 0x00000000, 0x80000000), 0, 0);
        } else if (GatewayRenderer.broken()) {
            Kx.rectRaw(0, 0, W, H, 0, Kx.backdrop());
        }

        // ---------------- the column on the left
        boolean modMenu = FabricLoader.getInstance().isModLoaded("modmenu");
        String[][] big = {{"Singleplayer", "Your worlds", IC_WORLD}, {"Multiplayer", "Servers and friends", IC_GLOBE}, {"Minecraft Realms", "Private realms", IC_REALMS}};
        String[][] small = modMenu
                ? new String[][] {{"Krovex Menu", IC_MENU}, {"Options", IC_OPTIONS}, {"Mods", IC_MODS}, {"Language", IC_LANG}, {"Accessibility", IC_ACCESS}, {"Quit Game", IC_QUIT}}
                : new String[][] {{"Krovex Menu", IC_MENU}, {"Options", IC_OPTIONS}, {"Language", IC_LANG}, {"Accessibility", IC_ACCESS}, {"Quit Game", IC_QUIT}};
        float x = 72, w = 396, row = 70, more = 13, gap = 12, sh = 52;
        int lines = (small.length + 1) / 2;
        float colH = 3 * row + more + 2 * gap + 22 + lines * sh + (lines - 1) * gap;
        float y = Math.max(76 + 108, Math.min((H - colH) / 2 + 42, H - 84 - colH));

        enter(t, 0, x + 150, y - 80);
        float lw = KxBigText.width("KROVEX", 64, .01f, true);
        Kx.blob(x + lw / 2, y - 80, lw * .9f, 50, 0x59000000);
        KxBigText.drawCentered("KROVEX", x + lw / 2, y - 124, 64, .01f, true, 0xFFFFFFFF);
        Kx.text("CLIENT  ·  MINECRAFT 1.21.11", x + 3, y - 44, Kx.sz(13), 800, 0xE6FFFFFF);
        Kx.endEnter();

        // which row is lit: the one under the mouse, otherwise Singleplayer
        for (int i = 0; i < 3; i++) if (Kx.hover("gate-big-" + i, rowBox[i][0], rowBox[i][1], rowBox[i][2], rowBox[i][3])) lit = i;
        if (!Kx.hover("gate-col", x, y - 6, w + 70, 3 * row + more + 2 * gap + 12)) lit = 0;
        float ry = y;
        for (int i = 0; i < 3; i++) {
            float heat = Kx.approach("gate-heat-" + i, lit == i ? 1 : 0, .16f), rw = w + 64 * heat, rh = row + more * heat;
            rowBox[i] = new float[] {x, ry, rw, rh};
            enter(t, .06f * (i + 1), x + w / 2, ry + rh / 2);
            if (big(screen, i, big[i], x, ry, rw, rh, heat)) screen.act(i);
            Kx.endEnter();
            ry += rh + gap;
        }
        float sy = y + 3 * row + more + 2 * gap + 22, sw = (w - gap) / 2;
        enter(t, .26f, x + w / 2, sy + 60);
        int n = small.length;
        for (int i = 0; i < n; i++) {
            boolean full = n % 2 == 1 && i == 0;             // an odd number: Krovex Menu takes a whole line
            int slot = n % 2 == 1 ? i + 1 : i;
            float bx = full ? x : x + (slot % 2) * (sw + gap), by = sy + (slot / 2) * (sh + gap);
            if (small("gate-small-" + i, small[i][0], small[i][1], bx, by, full ? w : sw, sh, i == 0)) screen.barAction(small[i][0]);
        }
        Kx.endEnter();

        // ---------------- version + credits (bottom left), the sky (bottom right), the corner (top right)
        float vy = H - 36 - 26, vw = Kx.chip("Minecraft 1.21.11 · Fabric · Krovex " + KxUpdateScreen.label(), 48, vy, Kx.CHIP, 12), cw = Kx.chipW("Credits", 12);
        if (Kx.hover("title-credits", 48 + vw + 8, vy, cw, 26)) Kx.tip("Copyright Mojang AB. Do not distribute! Credits and attribution", 48 + vw + 8, H - 62, false);
        Kx.chip("Credits", 48 + vw + 8, vy, Kx.CHIP, 12);
        if (Kx.area("title-credits", 48 + vw + 8, vy, cw, 26)) screen.openCredits();
        enter(t, .2f, W - 200, H - 60);
        skies(screen, W - 48 - 268, H - 36 - 46, 268, 46);
        Kx.endEnter();
        enter(t, .1f, W - 260, 70);
        TitleStyle.corner(screen);
        Kx.endEnter();
        GatewayMusicCard.draw(t);                            // the song playing, under the corner (deck pass of its own)
    }

    private static final float[][] rowBox = new float[3][4];
    private static int lit;

    private static void enter(float t, float delay, float cx, float cy) { Kx.enter(t - delay, .5f, 12, .97f, cx, cy); }

    /** A big row. {@code heat} 0 = black glass, 1 = filled with the accent. */
    private static boolean big(KxTitleScreen screen, int i, String[] c, float x, float y, float w, float h, float heat) {
        String id = "gate-big-" + i;
        boolean down = Kx.isActive(id);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        float s = down ? .985f : 1f, r = 20;
        m.translate(Kx.px(x + w / 2), Kx.px(y + h / 2));
        m.scale(s, s);
        m.translate(-Kx.px(x + w / 2), -Kx.px(y + h / 2));
        Kx.shadow(x, y, w, h, r, 8, 22, 0x59000000);
        if (heat < 1) Kx.box(x, y, w, h, r, Kx.grad(160, 0xD1130C28, 0xDB0A0618), 1, 0x2EFFFFFF);
        if (heat > 0) {
            Kx.pushAlpha(heat);
            Kx.shadow(x, y, w, h, r, 8, 26, 0x997C3AED);
            Kx.box(x, y, w, h, r, Kx.navOn(), 1, 0x66FFFFFF);
            Kx.gloss(x, y, w, h, r);
            Kx.popAlpha();
        }
        float tile = 46 + 6 * heat, tx = x + 12, ic = 22 + 2 * heat;
        Kx.box(tx, y + (h - tile) / 2, tile, tile, 14, Kx.solid(0x29FFFFFF), 0, 0);
        Kx.icon(c[2], tx + (tile - ic) / 2, y + (h - ic) / 2, ic, 2f, 0xFFFFFFFF);
        float lx = tx + tile + 16, ts = Kx.sz(18), ss = Kx.sz(13), top = y + (h - ts - 5 - ss) / 2 - 1;
        Kx.text(c[0], lx, top, ts, 800, 0xFFFFFFFF);
        Kx.text(c[1], lx, top + ts + 5, ss, 500, 0xE0FFFFFF);
        LevelSummary world = i == 0 ? last : null;
        boolean go = false;
        if (world != null && heat > .02f) {
            // Continue: a white button inside the row
            float gw = 150, gh = h - 26, gx = x + w - 14 - gw, gy = y + 13;
            Kx.pushAlpha(heat);
            float hv = Kx.fade("gate-continue#h", Kx.hover("gate-continue", gx, gy, gw, gh), .12f);
            Kx.rectRaw(gx, gy, gw, gh, 14, 0xFFF4F6FB);
            if (hv > 0) Kx.rectRaw(gx, gy, gw, gh, 14, Math.round(hv * 0x1F) << 24 | 0x1B2340);
            KxPaint.icon(Kx.c, IC_PLAY, Kx.px(gx + 14), Kx.px(gy + (gh - 17) / 2), Kx.px(17), 2.4f, Kx.raw(0xFF131726));
            float cs = Kx.sz(14), ns = Kx.sz(12), ct = gy + (gh - cs - 3 - ns) / 2;
            Kx.textRaw("Continue", gx + 41, ct, cs, 800, 0xFF131726);
            Kx.textRaw(Kx.fit(world.getDisplayName(), gw - 41 - 12, ns, 600), gx + 41, ct + cs + 3, ns, 600, 0xFF515872);
            Kx.popAlpha();
            go = heat > .6f && Kx.area("gate-continue", gx, gy, gw, gh);
        } else {
            Kx.icon("M9 6l6 6-6 6", x + w - 18 - 17, y + (h - 17) / 2, 17, 2.2f, 0xB3FFFFFF);
        }
        m.popMatrix();
        if (go) { play(screen, world); return false; }
        return Kx.area(id, x, y, w, h);
    }

    private static boolean small(String id, String label, String icon, float x, float y, float w, float h, boolean accent) {
        float hv = Kx.fade(id + "#h", Kx.hover(id, x, y, w, h), .15f);
        Kx.shadow(x, y, w, h, 16, 6, 16, 0x40000000);
        Kx.box(x, y, w, h, 16, Kx.grad(160, 0xD1130C28, 0xDB0A0618), 1, accent ? 0x99A78BFA : 0x2EFFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, 16, (Math.round(hv * 0x1F) << 24) | 0xFFFFFF);
        float ts = Kx.sz(15);
        Kx.icon(icon, x + 17, y + (h - 20) / 2, 20, 2f, 0xFFFFFFFF);
        Kx.text(label, x + 17 + 20 + 14, y + (h - ts) / 2, ts, 700, 0xFFFFFFFF);
        return Kx.area(id, x, y, w, h);
    }

    // ------------------------------------------------------------------ choosing the sky

    /** "Choose your sky" over a pill with arrows; the name in the middle opens the Sky page. */
    private static void skies(KxTitleScreen screen, float x, float y, float w, float h) {
        SkyPresetStore store = KrovexClientMod.skyPresetStore();
        if (store == null) return;
        List<SkyPreset> list = new ArrayList<>(store.all());
        if (list.stream().noneMatch(SkyPreset::isVanilla)) list.addFirst(SkyPreset.vanilla());
        SkyPreset active = store.enabled() ? store.active() : null;
        int at = 0;
        for (int i = 0; i < list.size(); i++) if (active == null ? list.get(i).isVanilla() : list.get(i).id().equals(active.id())) at = i;

        String title = "Choose your sky";
        float ts = Kx.sz(15), tw = Kx.textW(title, ts, 800), tx = x + (w - tw - 26) / 2, ty = y - 14 - ts;
        Kx.blob(x + w / 2, ty + ts / 2, w * .8f, 26, 0x66000000);
        Kx.icon(IC_SKY, tx, ty + (ts - 18) / 2, 18, 2f, 0xFFFFFFFF);
        Kx.text(title, tx + 26, ty, ts, 800, 0xFFFFFFFF);

        Kx.shadow(x, y, w, h, h / 2, 6, 18, 0x66000000);
        Kx.box(x, y, w, h, h / 2, Kx.grad(160, 0xDB130C28, 0xE60A0618), 1, 0x40FFFFFF);
        int step = 0;
        if (arrow("gate-sky-prev", "M15 6l-6 6 6 6", x + 5, y + 5, h - 10)) step = -1;
        if (arrow("gate-sky-next", "M9 6l6 6-6 6", x + w - 5 - (h - 10), y + 5, h - 10)) step = 1;
        float nx = x + h, nw = w - 2 * h, ns = Kx.sz(15);
        boolean over = Kx.hover("gate-sky-name", nx, y, nw, h);
        Kx.textC(Kx.fit(list.get(at).isVanilla() ? "Vanilla" : list.get(at).name(), nw, ns, 700), x + w / 2, y + (h - ns) / 2, ns, 700, over ? 0xFFFFFFFF : 0xEBFFFFFF, Kx.Font.BODY);
        if (over) Kx.tip("See all skies. Your sky also shows in your worlds", nx, y - 14 - ts - 8, false);
        if (Kx.area("gate-sky-name", nx, y, nw, h)) openSkies(screen);
        if (step != 0) {
            SkyPreset to = list.get(Math.floorMod(at + step, list.size()));
            SkyPresetStore.pick(to.isVanilla() ? "vanilla" : to.id());
        }
    }

    private static boolean arrow(String id, String icon, float x, float y, float size) {
        float hv = Kx.fade(id + "#h", Kx.hover(id, x, y, size, size), .12f);
        Kx.rect(x, y, size, size, size / 2, (0x14 + Math.round(hv * 0x2B)) << 24 | 0xFFFFFF);
        Kx.icon(icon, x + (size - 18) / 2, y + (size - 18) / 2, 18, 2.2f, 0xFFFFFFFF);
        return Kx.area(id, x, y, size, size);
    }

    static void openSkies(Screen parent) { MinecraftClient.getInstance().setScreen(KxMenuScreen.open(parent, "Sky")); }

    // ------------------------------------------------------------------ Continue

    /** The world played last that opens without any question (locked, broken and older worlds are left to the world list). */
    private static volatile LevelSummary last;

    /** Looks for it again (off the render thread); called each time the title screen comes up. */
    public static void findLastWorld() {
        var storage = MinecraftClient.getInstance().getLevelStorage();
        CompletableFuture.supplyAsync(() -> {
            try { return storage.getLevelList(); }
            catch (Exception e) { throw new java.util.concurrent.CompletionException(e); }
        }).thenCompose(storage::loadSummaries).whenComplete((worlds, e) -> {
            LevelSummary best = null;
            if (worlds != null) for (LevelSummary s : worlds)
                if (s.getLastPlayed() > 0 && s.isImmediatelyLoadable() && (best == null || s.getLastPlayed() > best.getLastPlayed())) best = s;
            last = best;
        });
    }

    private static void play(KxTitleScreen screen, LevelSummary world) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!mc.getLevelStorage().levelExists(world.getName())) { findLastWorld(); Kx.toastFailed("That world is not there any more"); return; }
        mc.send(() -> {                                      // not in the middle of drawing this screen
            mc.setScreenAndRender(new MessageScreen(Text.translatable("selectWorld.data_read")));
            mc.createIntegratedServerLoader().start(world.getName(), () -> mc.setScreen(screen));
        });
    }
}
