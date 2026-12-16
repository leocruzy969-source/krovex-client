package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.CombatVisuals;
import com.krovex.client.features.Features;
import com.krovex.client.features.HitColour;
import com.krovex.client.features.ModuleColour;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.modules.ModuleState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * Live sketches for every module that has no real preview of its own (its HUD widget, the crosshair, or one of
 * {@link VisualPreviews}). Each one is a small "screen" (sky over grass) with the module's effect drawn on it, and it
 * reacts to the module's settings, so moving a slider or picking a colour shows at once. Shared by the classic settings
 * page and the new menu's preview aside ({@link ModulesPage#drawRealPreview}).
 *
 * <p>Scenes are laid out on a 320 x 200 design canvas scaled to fit ({@code u} = design units per canvas unit). Fixed
 * parts use cached rounded rectangles; everything that moves is drawn with plain fills, so no new rasters are made per
 * frame. Modules without a sketch get the generic fallback: their icon, large, and a one-line description.
 */
final class ModulePreviews {
    private ModulePreviews() {}

    private static final ItemStack SWORD = new ItemStack(Items.DIAMOND_SWORD), PEARL = new ItemStack(Items.ENDER_PEARL),
            TNT = new ItemStack(Items.TNT), WIND = new ItemStack(Items.WIND_CHARGE), MACE = new ItemStack(Items.MACE),
            TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING), APPLE = new ItemStack(Items.GOLDEN_APPLE), BEEF = new ItemStack(Items.COOKED_BEEF),
            ARROW = new ItemStack(Items.ARROW), BLOCK = new ItemStack(Items.GRASS_BLOCK), BOX = new ItemStack(Items.PURPLE_SHULKER_BOX),
            PICK = new ItemStack(Items.DIAMOND_PICKAXE), BOW = new ItemStack(Items.BOW), POTION = new ItemStack(Items.SPLASH_POTION);
    private static final ItemStack[] HOTBAR = {SWORD, PICK, BOW, ARROW, PEARL, APPLE, TOTEM, BLOCK, BEEF};

    /** Canvas origin and scale of the scene being drawn. */
    private static float ox, oy, u;

    /** Modules this class draws a sketch for (the rest get the generic fallback). */
    static boolean sketched(String id) {
        return switch (id) {
            case "clear-inventory", "particle-controls", "motion-controls", "weather-audio", "dynamic-hud", "keybind-conflicts",
                 "puddles", "player-outline", "block-outline", "small-held-items", "background-fps", "discord-rpc", "zoom",
                 "own-nametag", "hit-colour", "screenshot-tools", "waypoints", "better-tab", "scoreboard", "weather-changer",
                 "projectile-trails", "custom-hotbar", "chat-heads", "kill-effects", "glint-colour", "motion-blur", "time-changer",
                 "boss-titles", "freelook", "clear-view", "shulker-preview", "borderless-fullscreen", "hit-particles",
                 "block-overlay", "item-physics", "chat-plus", "toggle-sprint", "saturation" -> true;
            default -> false;
        };
    }

    /** Draws the sketch (or the generic fallback) for {@code id} centred on (cx, cy) inside maxW x maxH. Always draws. */
    static boolean draw(String id, ModuleState s, float cx, float cy, float maxW, float maxH) {
        if (!sketched(id)) { generic(id, cx, cy, maxW, maxH); return true; }
        float sw = Math.min(maxW, maxH * 1.6f), sh = sw / 1.6f;
        float sx = cx - sw / 2, sy = cy - sh / 2;
        ox = sx; oy = sy; u = sw / 320f;
        double t = System.nanoTime() / 1e9;
        // the "screen": sky over grass (Time Changer and Weather Changer paint their own sky)
        if (!id.equals("time-changer") && !id.equals("weather-changer")) {
            Kx.rectRaw(sx, sy, sw, sh, 14, Kx.grad(180, 0xFF2A3F66, 0xFF4F6E9C));
            Kx.rectRaw(sx, sy + sh * .62f, sw, sh * .38f, 0, Kx.grad(180, 0xFF3E7A35, 0xFF2C5A26));
        }
        int x1 = (int) Kx.px(sx), y1 = (int) Kx.px(sy), x2 = (int) Math.ceil(Kx.px(sx + sw)), y2 = (int) Math.ceil(Kx.px(sy + sh));
        Kx.c.enableScissor(x1, y1, x2, y2);
        try {
            scene(id, s == null ? new ModuleState(id) : s, t);
        } catch (RuntimeException e) {
            // a sketch must never break the menu
        } finally {
            Kx.c.disableScissor();
        }
        Kx.outline(sx, sy, sw, sh, 14, 1, 0x40FFFFFF);
        return true;
    }

    // ------------------------------------------------------------------ helpers (canvas units, 320 x 200)

    /** Plain fill (no cached raster: fine for anything that moves). */
    private static void r(float x, float y, float w, float h, int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) return;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(ox + x * u), Kx.px(oy + y * u));
        m.scale(Kx.px(w * u) / 1000f, Kx.px(h * u) / 1000f);
        Kx.c.fill(0, 0, 1000, 1000, Kx.raw(argb));
        m.popMatrix();
    }

    /** A line from (x1, y1) to (x2, y2), {@code width} canvas units thick. */
    private static void ln(float x1, float y1, float x2, float y2, float width, int argb) {
        float dx = x2 - x1, dy = y2 - y1, len = (float) Math.hypot(dx, dy);
        if (len < .01f) return;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(ox + x1 * u), Kx.px(oy + y1 * u));
        m.rotate((float) Math.atan2(dy, dx));
        m.scale(Kx.px(len * u) / 1000f, Kx.px(width * u) / 1000f);
        Kx.c.fill(0, -500, 1000, 500, Kx.raw(argb));
        m.popMatrix();
    }

    /** Rectangle outline. */
    private static void frame(float x, float y, float w, float h, float t, int argb) {
        r(x, y, w, t, argb); r(x, y + h - t, w, t, argb); r(x, y + t, t, h - 2 * t, argb); r(x + w - t, y + t, t, h - 2 * t, argb);
    }

    /** Cached rounded panel (use for parts that do not move or change size). */
    private static void panel(float x, float y, float w, float h, float rad, int argb) {
        Kx.rectRaw(ox + x * u, oy + y * u, w * u, h * u, rad * u, argb);
    }

    private static void txt(String s, float x, float y, float size, int weight, int argb) {
        Kx.textRaw(s, ox + x * u, oy + y * u, Math.max(6, size * u), weight, argb);
    }

    private static float txtW(String s, float size, int weight) { return Kx.textW(s, Math.max(6, size * u), weight) / u; }

    private static void txtC(String s, float cx, float y, float size, int weight, int argb) { txt(s, cx - txtW(s, size, weight) / 2, y, size, weight, argb); }

    /** An item centred on (cx, cy), {@code size} canvas units, turned by {@code deg}. */
    private static void item(ItemStack stack, float cx, float cy, float size, float deg) {
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(ox + cx * u), Kx.px(oy + cy * u));
        if (deg != 0) m.rotate((float) Math.toRadians(deg));
        float k = Kx.px(size * u) / 16f;
        m.scale(k, k);
        Kx.c.drawItem(stack, -8, -8);
        m.popMatrix();
    }

    /** A chip with the setting's state in the top-left corner. */
    private static void tag(String text) {
        float w = txtW(text, 10, 700) + 14;
        panel(8, 8, w, 18, 6, 0xCC14101F);
        txt(text, 15, 12, 10, 700, 0xFFFFFFFF);
    }

    /** A blocky player seen from the front: feet at (cx, feetY), {@code hgt} tall. */
    private static void figure(float cx, float feetY, float hgt, int skin, int shirt, int legs) {
        float k = hgt / 32f;
        r(cx - 4 * k, feetY - 32 * k, 8 * k, 8 * k, skin);                // head
        r(cx - 4 * k, feetY - 24 * k, 8 * k, 12 * k, shirt);              // body
        r(cx - 8 * k, feetY - 24 * k, 4 * k, 12 * k, shirt);              // arms
        r(cx + 4 * k, feetY - 24 * k, 4 * k, 12 * k, shirt);
        r(cx - 4 * k, feetY - 12 * k, 8 * k, 12 * k, legs);               // legs
        r(cx - 2 * k, feetY - 29 * k, 1.2f * k, 1.2f * k, 0xFF2A2140);    // eyes
        r(cx + .8f * k, feetY - 29 * k, 1.2f * k, 1.2f * k, 0xFF2A2140);
    }

    private static void steve(float cx, float feetY, float hgt) { figure(cx, feetY, hgt, 0xFFC69680, 0xFF2BA6A6, 0xFF3A3A9E); }

    private static float smooth(double v) { float x = (float) Math.clamp(v, 0, 1); return x * x * (3 - 2 * x); }

    private static int a(int rgb, float alpha) { return Math.round(Math.clamp(alpha, 0f, 1f) * 255) << 24 | rgb & 0xFFFFFF; }

    private static int accent(String id) { return ModuleColour.accent(id, Features.accent()) | 0xFF000000; }

    private static boolean flag(ModuleState s, String k, boolean d) { return s.flag(k, d); }

    private static double val(ModuleState s, String k, double d) { return s.value(k, d); }

    /** A hotbar of 9 slots at the bottom of the canvas. */
    private static void hotbar(float alpha) {
        float w = 9 * 18 + 4, x = 160 - w / 2, y = 200 - 26;
        panel(x, y, w, 22, 3, a(0x101018, .7f * alpha));
        for (int i = 0; i < 9; i++) item(HOTBAR[i], x + 2 + 9 + i * 18, y + 11, 14, 0);
    }

    /** Text chat lines bottom-left. */
    private static void chatBox(float y, float h, int bg) { r(6, y, 200, h, bg); }

    // ------------------------------------------------------------------ the scenes

    private static void scene(String id, ModuleState s, double t) {
        switch (id) {
            case "clear-inventory" -> {
                boolean on = s.enabled();
                if (!on) panel(70, 30, 180, 140, 4, 0xFFC6C6C6);
                for (int row = 0; row < 4; row++) for (int col = 0; col < 9; col++) {
                    float x = 78 + col * 18.5f, y = 40 + row * (row == 3 ? 21 : 19) + (row == 3 ? 12 : 0);
                    r(x, y, 16, 16, on ? 0x8C101018 : 0xFF8B8B8B);
                    if ((row * 9 + col) % 4 == 1) item(HOTBAR[(row + col) % 9], x + 8, y + 8, 13, 0);
                }
                tag(on ? "See-through inventory" : "Vanilla inventory");
            }
            case "particle-controls" -> {
                String[] keys = {"explosion", "wind", "mace", "totem"};
                String[] names = {"Explosion", "Wind charge", "Mace smash", "Totem"};
                ItemStack[] icons = {TNT, WIND, MACE, TOTEM};
                for (int i = 0; i < 4; i++) {
                    boolean shown = flag(s, keys[i], true);
                    float x = 22 + i * 72;
                    panel(x, 54, 60, 84, 8, 0xB314101F);
                    item(icons[i], x + 30, 80, 26, 0);
                    if (shown) for (int p = 0; p < 6; p++) {
                        double ang = t * 2 + p * 1.05 + i;
                        float rr = 16 + (float) ((t * 14 + p * 5) % 12);
                        r(x + 30 + (float) Math.cos(ang) * rr - 1.5f, 80 + (float) Math.sin(ang) * rr - 1.5f, 3, 3, 0xCCFFFFFF);
                    } else ln(x + 12, 64, x + 48, 98, 2.5f, 0xFFFF5A5A);
                    txtC(names[i], x + 30, 108, 8.5f, 700, 0xFFFFFFFF);
                    txtC(shown ? "Shown" : "Hidden", x + 30, 121, 8, 600, shown ? 0xB3FFFFFF : 0xFFFF8A8A);
                }
                tag("Burst limit " + Math.round(val(s, "burst", 128)));
            }
            case "motion-controls" -> {
                boolean bob = !flag(s, "bob", true);
                float dy = bob ? (float) Math.sin(t * 6) * 5 : 0, dx = bob ? (float) Math.sin(t * 3) * 3 : 0;
                r(0, 124 + dy, 320, 2, 0x66FFFFFF);
                item(SWORD, 250 + dx, 160 + dy, 60, -20);
                r(158, 98, 4, 4, 0xCCFFFFFF);
                tag(bob ? "Camera bob on" : "Camera bob off");
                String[] k = {"shake", "fov", "portal"}, n = {"Hurt shake", "Sprint FOV", "Portal wobble"};
                boolean[] d = {true, false, false};
                for (int i = 0; i < 3; i++) {
                    boolean off = flag(s, k[i], d[i]);
                    txt(n[i] + (off ? ": off" : ": on"), 12, 36 + i * 13, 8.5f, 600, off ? 0xFFB9F5C2 : 0xB3FFFFFF);
                }
            }
            case "weather-audio" -> {
                for (int i = 0; i < 40; i++) {
                    float x = (float) ((i * 37 + t * 120) % 340) - 10, y = (float) ((i * 53 + t * 260) % 220) - 10;
                    ln(x, y, x - 3, y + 10, 1.2f, 0x80B5D3FF);
                }
                float rain = (float) val(s, "rain", 1), thunder = (float) val(s, "thunder", 1);
                panel(96, 70, 128, 66, 10, 0xD914101F);
                txt("Rain", 108, 82, 10, 700, 0xFFFFFFFF);
                txt("Thunder", 108, 108, 10, 700, 0xFFFFFFFF);
                for (int b = 0; b < 8; b++) {
                    r(160 + b * 7, 92 - b * 1.2f, 5, 4 + b * 1.2f, b < rain * 8 - .01f ? 0xFF7FC8FF : 0x33FFFFFF);
                    r(160 + b * 7, 118 - b * 1.2f, 5, 4 + b * 1.2f, b < thunder * 8 - .01f ? 0xFFFFE27A : 0x33FFFFFF);
                }
                tag(Math.round(rain * 100) + "% rain, " + Math.round(thunder * 100) + "% thunder");
            }
            case "dynamic-hud" -> {
                double timeout = val(s, "timeout", 5), fade = val(s, "fade", .6), floor = val(s, "floor", 0);
                double cycle = timeout + fade + 2.5, p = t % cycle;
                float alpha = p < timeout ? 1 : (float) (1 - (1 - floor) * smooth((p - timeout) / fade));
                panel(110, 84, 100, 32, 10, a(0x14101F, .85f * alpha));
                txt("144", 126, 93, 14, 800, a(0xFFFFFF, alpha));
                txt("FPS", 166, 96, 9, 700, a(0xFFFFFF, .62f * alpha));
                tag(p < timeout ? "Something changed: shown" : "Idle: fading out");
            }
            case "keybind-conflicts" -> {
                int n = com.krovex.client.features.KeybindConflicts.current().size();
                for (int i = 0; i < 2; i++) {
                    float x = 74 + i * 100;
                    panel(x, 66, 72, 46, 8, 0xFF2A2440);
                    txtC("R", x + 36, 80, 16, 800, 0xFFFFFFFF);
                    txtC(i == 0 ? "Krovex menu" : "Another mod", x + 36, 120, 8.5f, 600, 0xCCFFFFFF);
                }
                txtC("=", 160, 82, 14, 800, n > 0 ? 0xFFFBBF24 : 0x80FFFFFF);
                tag(n == 0 ? "No shared keys" : n + (n == 1 ? " shared key" : " shared keys"));
            }
            case "puddles" -> {
                float sky = (float) val(s, "sky", .35), reflect = (float) val(s, "reflect", .85), dens = (float) val(s, "density", .55);
                float haze = (float) val(s, "haze", 1), glow = (float) val(s, "glow", .65);
                r(0, 0, 320, 124, a(0x05060A, .55f * (1 - sky)));
                int count = Math.round(2 + dens * 8);
                for (int i = 0; i < count; i++) {
                    float x = 20 + (i * 71) % 280, y = 132 + (i * 29) % 56, w = 30 + (i * 13) % 34;
                    r(x, y, w, 6 + (i % 3) * 2, a(0x6E8FC4, .25f + .55f * reflect));
                    r(x + 4, y + 1, w * .5f, 1.5f, a(0xFFFFFF, .35f * reflect));
                }
                if (s.flag("rain", false)) for (int i = 0; i < 24; i++) {
                    float x = (float) ((i * 41 + t * 90) % 330), y = (float) ((i * 67 + t * 230) % 210);
                    ln(x, y, x - 2, y + 8, 1, 0x66C8DCFF);
                }
                r(0, 90, 320, 60, a(0xA8B4C4, .35f * haze));
                r(230, 40, 40, 30, a(0xFFF2C8, .25f * glow));
                tag("Storm Shader");
            }
            case "player-outline" -> {
                int col = Features.playerOutlineColour();
                float th = (float) Math.clamp(val(s, "thickness", 4), 1, 8) * .5f;
                boolean soft = s.flag("softglow", false);
                float cx = 160, feet = 168, hgt = 120, k = hgt / 32f;
                if (soft) for (int g = 3; g >= 1; g--) {
                    float e = th * g * 1.2f;
                    r(cx - 8 * k - e, feet - 32 * k - e, 16 * k + 2 * e, 32 * k + 2 * e, a(col, .08f));
                }
                float e = th;
                r(cx - 4 * k - e, feet - 32 * k - e, 8 * k + 2 * e, 8 * k + e, col);
                r(cx - 8 * k - e, feet - 24 * k - e, 16 * k + 2 * e, 12 * k + 2 * e, col);
                r(cx - 4 * k - e, feet - 12 * k, 8 * k + 2 * e, 12 * k + e, col);
                steve(cx, feet, hgt);
                tag(soft ? "Soft glow outline" : "Crisp outline");
            }
            case "block-outline", "block-overlay" -> {
                float bx = 112, by = 52, bs = 96;
                panel(bx, by, bs, bs, 0, 0xFF6B4A2E);
                r(bx, by, bs, 18, 0xFF5DA040);
                for (int i = 0; i < 6; i++) r(bx + 8 + i * 15, by + 30 + (i * 23) % 50, 6, 6, 0x33000000);
                if (id.equals("block-overlay")) {
                    int c = com.krovex.client.features.BlockOverlay.colour();
                    r(bx, by, bs, bs, c);
                    frame(bx, by, bs, bs, 1.5f, 0x99000000);
                    tag(Math.round(((c >>> 24) / 255f) * 100) + "% fill");
                } else {
                    int c = Features.blockOutlineColour();
                    float th = (float) Math.clamp(val(s, "thickness", 4), 1, 10) * .6f;
                    frame(bx - th / 2, by - th / 2, bs + th, bs + th, th, c);
                    tag(String.format(java.util.Locale.ROOT, "%.1f px outline", val(s, "thickness", 4)));
                }
            }
            case "small-held-items" -> {
                boolean on = s.enabled();
                r(232, 120, 22, 80, 0xFFC69680);
                if (!on) item(SWORD, 236, 116, 92, -30);
                else item(SWORD, 248, 140, 52, -30);
                tag(on ? "Small held items" : "Vanilla size");
            }
            case "background-fps" -> {
                int fps = (int) Math.round(val(s, "fps", 15));
                for (int i = 0; i < 2; i++) {
                    float x = 30 + i * 136;
                    panel(x, 52, 124, 86, 8, i == 0 ? 0xE614101F : 0x9914101F);
                    r(x, 52, 124, 12, i == 0 ? 0xFF3A2F5C : 0xFF2A2438);
                    txtC(i == 0 ? "Playing" : "In the background", x + 62, 76, 9, 700, 0xCCFFFFFF);
                    txtC(i == 0 ? "144 FPS" : fps + " FPS", x + 62, 98, 16, 800, i == 0 ? 0xFFFFFFFF : 0xFFB9F5C2);
                }
                tag("Saves power while tabbed out");
            }
            case "discord-rpc" -> {
                panel(60, 46, 200, 108, 10, 0xFF2B2D31);
                panel(74, 62, 52, 52, 10, 0xFF7C3AED);
                txtC("K", 100, 78, 22, 900, 0xFFFFFFFF);
                txt("Krovex Client", 136, 64, 11, 800, 0xFFFFFFFF);
                txt(s.flag("server", false) ? "Playing on play.example.net" : "Playing Multiplayer", 136, 80, 9, 600, 0xFFDBDEE1);
                txt("On Minecraft 1.21.11", 136, 93, 9, 600, 0xFFB5BAC1);
                if (s.flag("time", true)) {
                    int secs = (int) (t % 3600);
                    txt(String.format(java.util.Locale.ROOT, "%02d:%02d elapsed", secs / 60, secs % 60), 136, 106, 9, 600, 0xFFB5BAC1);
                }
                tag("Your Discord status");
            }
            case "zoom" -> {
                double level = Math.clamp(val(s, "level", 4), 1.5, 10);
                double cyc = t % 4, zin = smooth(cyc / .6) * (1 - smooth((cyc - 2.6) / .6));
                float k = (float) (1 + (level - 1) * zin * .35);
                float tx = 160, ty = 116;
                r(tx - 30 * k, ty - 10 * k, 60 * k, 40 * k, 0xFFB08B5A);
                r(tx - 36 * k, ty - 26 * k, 72 * k, 16 * k, 0xFF8E3B2E);
                r(tx - 8 * k, ty + 6 * k, 16 * k, 24 * k, 0xFF5A3A22);
                r(tx + 34 * k + 20, ty - 40 * k, 14 * k, 70 * k, 0xFF5B3B1F);
                r(tx + 34 * k + 6, ty - 64 * k, 42 * k, 34 * k, 0xFF3F8F3A);
                tag(zin > .5 ? String.format(java.util.Locale.ROOT, "Zoomed %.1fx", level) : "Hold U to zoom");
            }
            case "own-nametag" -> {
                steve(160, 172, 110);
                String name = MinecraftClient.getInstance().getSession() == null ? "You" : MinecraftClient.getInstance().getSession().getUsername();
                float w = txtW(name, 11, 700) + 12;
                r(160 - w / 2, 40, w, 16, 0x66000000);
                txtC(name, 160, 44, 11, 700, accent(id));
                tag("Your own nametag in F5");
            }
            case "hit-colour" -> {
                int c = HitColour.colourFor("hit-colour", (int) Math.round(val(s, "colour", 0)));
                float strength = (float) Math.clamp(val(s, "strength", .7), .1, 1);
                float flash = (float) Math.max(0, 1 - (t % 1.4) / .5);
                r(116, 66, 88, 60, 0xFFE59AB4);
                r(116, 126, 16, 30, 0xFFD58AA4); r(188, 126, 16, 30, 0xFFD58AA4);
                r(186, 80, 30, 26, 0xFFF0B5C8);
                r(196, 88, 4, 4, 0xFF2A2140);
                r(116, 66, 100, 90, a(c, strength * flash * .85f));
                tag(flash > 0 ? "Hit!" : "Hurt flash colour");
            }
            case "screenshot-tools" -> {
                if (s.flag("card", true)) {
                    panel(204, 12, 106, 72, 8, 0xE614101F);
                    panel(210, 18, 94, 46, 4, 0xFF5577AA);
                    r(210, 46, 94, 18, 0xFF3E7A35);
                    txt("Saved screenshot", 211, 69, 8, 700, 0xFFFFFFFF);
                }
                chatBox(140, 34, 0x66000000);
                txt("Saved as 2026-12-14_18.30.png", 12, 145, 8.5f, 600, 0xFFFFFFFF);
                if (s.flag("buttons", true)) {
                    String[] b = {"[Open]", "[Copy]", "[Delete]", "[Folder]"};
                    float x = 12;
                    for (String bb : b) { txt(bb, x, 159, 8.5f, 700, 0xFF7FD8FF); x += txtW(bb, 8.5f, 700) + 6; }
                }
                tag("F2 to take one");
            }
            case "waypoints" -> {
                String[] names = {"Base", "Nether portal", "Mine"};
                int[] dist = {128, 41, 905};
                float[] xs = {70, 170, 262}, ys = {84, 100, 76};
                for (int i = 0; i < 3; i++) {
                    int c = i == 0 ? accent(id) : 0xFF000000 | com.krovex.client.features.Waypoints.COLOURS[i == 1 ? 4 : 2];
                    float x = xs[i], y = ys[i];
                    ln(x, y - 6, x + 6, y, 2, c); ln(x + 6, y, x, y + 6, 2, c); ln(x, y + 6, x - 6, y, 2, c); ln(x - 6, y, x, y - 6, 2, c);
                    txtC(names[i], x, y + 10, 9, 700, 0xFFFFFFFF);
                    if (s.flag("distance", true)) txtC(dist[i] + " m", x, y + 22, 8, 600, 0xB3FFFFFF);
                }
                tag("Press B for the waypoints menu");
            }
            case "better-tab" -> {
                panel(70, 30, 180, 120, 4, 0xB3000000);
                String[] names = {"Tridentsz", "Steve", "Alex", "Notch", "jeb_"};
                int[] ping = {24, 61, 112, 180, 340};
                for (int i = 0; i < 5; i++) {
                    float y = 40 + i * 21;
                    r(76, y, 168, 16, 0x33FFFFFF);
                    txt(names[i], 82, y + 4, 9, 600, 0xFFFFFFFF);
                    int col = !s.flag("colour", true) ? 0xFFFFFFFF : ping[i] < 65 ? 0xFF6EE77A : ping[i] < 150 ? 0xFFFFE15A : 0xFFFF5A5A;
                    if (s.flag("ms", true)) txt(ping[i] + "ms", 238 - txtW(ping[i] + "ms", 8, 700), y + 4, 8, 700, col);
                    else for (int b = 0; b < 4; b++) r(220 + b * 4, y + 12 - b * 2.5f, 3, 2 + b * 2.5f, b < 4 - i * .8f ? col : 0x40FFFFFF);
                }
                tag("Tab list");
            }
            case "scoreboard" -> {
                float k = (float) Math.clamp(val(s, "scale", 1), .5, 1.5), off = (float) val(s, "offset", 0) * .3f;
                float bg = (float) Math.clamp(val(s, "bg", 1), 0, 1);
                float w = 92 * k, h = 98 * k, x = 316 - w, y = 100 - h / 2 - off;
                r(x, y, w, 12 * k, a(0x000000, .4f * bg));
                r(x, y + 12 * k, w, h - 12 * k, a(0x000000, .3f * bg));
                txtC("Bedwars", x + w / 2, y + 2 * k, 9 * k, 800, 0xFFFFE15A);
                String[] lines = {"Kills: 7", "Beds: 2", "Team: Red", "Coins: 410", "play.example.net"};
                for (int i = 0; i < lines.length; i++) {
                    float ly = y + 16 * k + i * 15 * k;
                    txt(lines[i], x + 3 * k, ly, 8 * k, 600, 0xFFFFFFFF);
                    if (!s.flag("hidenums", true)) txt(Integer.toString(5 - i), x + w - 8 * k, ly, 8 * k, 600, 0xFFFF5555);
                }
                tag(Math.round(k * 100) + "% size");
            }
            case "weather-changer" -> {
                int w = (int) Math.clamp(Math.round(val(s, "weather", 0)), 0, 3);
                int top = w == 0 ? 0xFF3C6FC0 : w == 3 ? 0xFF8A96A8 : 0xFF3A4250, bot = w == 0 ? 0xFF8EB8EA : w == 3 ? 0xFFC4CCD8 : 0xFF5A6474;
                Kx.rectRaw(ox, oy, 320 * u, 200 * u, 14, Kx.grad(180, top, bot));
                Kx.rectRaw(ox, oy + 124 * u, 320 * u, 76 * u, 0, w == 3 ? Kx.grad(180, 0xFFEFF3F8, 0xFFD5DCE6) : Kx.grad(180, 0xFF3E7A35, 0xFF2C5A26));
                if (w == 0) { r(240, 30, 28, 28, 0xFFFFE27A); r(236, 26, 36, 36, 0x33FFE27A); }
                if (w == 1 || w == 2) for (int i = 0; i < 46; i++) {
                    float x = (float) ((i * 37 + t * 110) % 340) - 10, y = (float) ((i * 53 + t * 260) % 220) - 10;
                    ln(x, y, x - 3, y + 10, 1.2f, 0x99B5D3FF);
                }
                if (w == 2 && (t % 3) < .12) r(0, 0, 320, 200, 0x66FFFFFF);
                if (w == 3) for (int i = 0; i < 50; i++) {
                    float x = (float) ((i * 37 + Math.sin(t + i) * 6 + 400) % 320), y = (float) ((i * 53 + t * 30) % 210) - 6;
                    r(x, y, 2.5f, 2.5f, 0xE6FFFFFF);
                }
                tag(com.krovex.client.features.WeatherChanger.NAMES[w]);
            }
            case "projectile-trails" -> {
                int style = (int) Math.clamp(Math.round(val(s, "style", 0)), 0, com.krovex.client.features.ProjectileTrails.NAMES.length - 1);
                int[] cols = {Features.accentBright(), 0xFFFF8A2A, 0xFFFFFFFF, 0xFF5AE0F0, 0xFFE6F2FF, 0xFFFF4F6E, 0xFF6EE77A,
                        0xFF000000 | ModuleColour.custom("projectile-trails")};
                int col = cols[Math.min(style, cols.length - 1)];
                float amount = (float) Math.clamp(val(s, "amount", 1), .1, 1);
                double p = (t % 2.2) / 2.2;
                int dots = Math.round(4 + amount * 26);
                for (int i = 0; i < dots; i++) {
                    double q = p - i * .02;
                    if (q < 0) break;
                    float x = (float) (30 + q * 260), y = (float) (150 - Math.sin(q * Math.PI) * 100);
                    float sz = 4 * (1 - i / (float) dots) + 1;
                    r(x - sz / 2, y - sz / 2, sz, sz, a(col, 1 - i / (float) dots));
                }
                item(PEARL, (float) (30 + p * 260), (float) (150 - Math.sin(p * Math.PI) * 100), 16, 0);
                tag(com.krovex.client.features.ProjectileTrails.NAMES[style]);
            }
            case "custom-hotbar" -> {
                float op = (float) Math.clamp(val(s, "opacity", .6), 0, 1);
                float w = 9 * 22 + 4, x = 160 - w / 2, y = 150;
                if (op > 0) panel(x, y, w, 26, 6, a(0x14101F, .2f + .8f * op));
                frame(x, y, w, 26, 1, 0x66FFFFFF);
                int sel = (int) (t / 1.2 % 9);
                int line = s.flag("accent", true) ? accent(id) : 0xD9FFFFFF;
                frame(x + 2 + sel * 22, y + 2, 22, 22, 1.5f, line);
                for (int i = 0; i < 9; i++) item(HOTBAR[i], x + 2 + 11 + i * 22, y + 13, 16, 0);
                tag(Math.round(op * 100) + "% background");
            }
            case "chat-heads" -> {
                chatBox(110, 64, 0x66000000);
                String[] who = {"Steve", "Alex", "Tridentsz"}, msg = {"gg", "anyone got pearls?", "on my way"};
                int[] skin = {0xFFC69680, 0xFFE8B98F, 0xFFB98A70}, hair = {0xFF3A2414, 0xFFC8682C, 0xFF2A2A2A};
                for (int i = 0; i < 3; i++) {
                    float y = 116 + i * 18;
                    r(12, y, 11, 11, skin[i]);
                    r(12, y, 11, 3, hair[i]);
                    if (s.flag("hat", true)) frame(11, y - 1, 13, 13, 1, 0x66000000);
                    txt("<" + who[i] + "> " + msg[i], 28, y + 2, 9, 600, 0xFFFFFFFF);
                }
                tag("Faces next to names");
            }
            case "kill-effects" -> {
                int effect = (int) Math.clamp(Math.round(val(s, "effect", 0)), 0, com.krovex.client.features.KillEffects.NAMES.length - 1);
                float size = (float) Math.clamp(val(s, "size", 1.25), .5, 2.5), amount = (float) Math.clamp(val(s, "amount", 1), .1, 1);
                double p = (t % 2.4) / 2.4;
                float cx = 160, gy = 160;
                if (p < .25) steve(cx, gy, 70);
                else {
                    double q = (p - .25) / .75;
                    int[] cols = {0xFFDDE8FF, accent(id), 0xFFFFB347, 0xFFFF7A1A, 0xFFFF5A8A, 0xFF5AE0F0, accent(id), 0xFFCFEFFF};
                    int col = cols[Math.min(effect, cols.length - 1)];
                    if (effect == 0 && q < .2) { ln(cx + 10, 0, cx - 6, 70, 3, 0xFFFFFFFF); ln(cx - 6, 70, cx + 4, gy, 3, 0xFFFFFFFF); }
                    int n = Math.round(8 + 28 * amount);
                    for (int i = 0; i < n; i++) {
                        double ang = i * 2.399, rr = q * 70 * size * (.4 + (i % 5) * .15);
                        float x = cx + (float) (Math.cos(ang) * rr), y = gy - 40 + (float) (Math.sin(ang) * rr * .7) - (float) q * 20;
                        r(x - 2, y - 2, 4, 4, a(col, (float) (1 - q)));
                    }
                }
                tag(com.krovex.client.features.KillEffects.NAMES[effect]);
            }
            case "glint-colour" -> {
                int c = HitColour.colourFor("glint-colour", (int) Math.round(val(s, "colour", 0)));
                float k = (float) Math.clamp(val(s, "strength", 1), .3, 2);
                item(SWORD, 160, 100, 110, 0);
                float p = (float) ((t * 60) % 200) - 40;
                for (int i = 0; i < 10; i++) ln(110 + p + i * 3, 160, 150 + p + i * 3, 40, 2.4f, a(c, Math.min(1, .07f * k * (i < 5 ? i + 1 : 10 - i))));
                tag("Enchant glint");
            }
            case "motion-blur" -> {
                float strength = (float) Math.clamp(val(s, "strength", .5), .05, 1);
                float x = (float) (40 + (Math.sin(t * 2) * .5 + .5) * 220);
                int ghosts = Math.round(1 + strength * 8);
                for (int i = ghosts; i >= 1; i--) {
                    float gx = x - (float) Math.cos(t * 2) * i * 6 * strength * 2;
                    r(gx - 14, 90, 28, 28, a(0xFFE27A, .5f / (i + 1)));
                }
                r(x - 14, 90, 28, 28, 0xFFFFE27A);
                tag(Math.round(strength * 100) + "% blur");
            }
            case "time-changer" -> {
                double hour = Math.clamp(val(s, "hour", 12), 0, 24);
                double day = Math.sin((hour - 6) / 24 * Math.PI * 2);
                float d = (float) Math.clamp(day * .5 + .5, 0, 1);
                int top = lerp(0xFF070A1C, 0xFF3C6FC0, d), bot = lerp(0xFF1A1F3C, 0xFF9CC4EE, d);
                Kx.rectRaw(ox, oy, 320 * u, 200 * u, 14, Kx.grad(180, top, bot));
                Kx.rectRaw(ox, oy + 124 * u, 320 * u, 76 * u, 0, Kx.grad(180, 0xFF3E7A35, 0xFF2C5A26));
                double ang = (hour - 6) / 24 * Math.PI * 2;
                float sx2 = 160 - (float) Math.cos(ang) * 120, sy2 = 124 - (float) Math.sin(ang) * 100;
                r(sx2 - 10, sy2 - 10, 20, 20, 0xFFFFE27A);
                r(320 - sx2 - 8, 248 - sy2 - 8, 16, 16, 0xFFE6ECF8);
                r(0, 124, 320, 76, a(0x000000, (1 - d) * .55f));
                int m = (int) Math.round(hour * 60) % 1440;
                tag(String.format(java.util.Locale.ROOT, "%02d:%02d", m / 60, m % 60));
            }
            case "boss-titles" -> {
                if (!s.flag("hidebar", false)) {
                    float k = (float) Math.clamp(val(s, "barsize", 1), .5, 1.5), dy = (float) val(s, "bary", 0) * .4f;
                    txtC("Ender Dragon", 160, 12 + dy, 8 * k, 700, 0xFFFFFFFF);
                    r(160 - 91 * k, 23 + dy, 182 * k, 5 * k, 0xFF3A1A4A);
                    r(160 - 91 * k, 23 + dy, 182 * k * .64f, 5 * k, 0xFFE060E8);
                }
                if (!s.flag("hidetitle", false)) {
                    float k = (float) Math.clamp(val(s, "titlesize", .6), .25, 1);
                    txtC("VICTORY", 160, 84 - 12 * k, 40 * k, 900, 0xFFFFE15A);
                    txtC("You won the game", 160, 90 + 26 * k, 14 * k, 600, 0xFFFFFFFF);
                }
                tag("Boss bar and titles");
            }
            case "freelook" -> {
                double ang = Math.sin(t * .8) * 1.1;
                steve(160, 170, 90);
                float ex = 160 + (float) Math.sin(ang) * 100, ey = 70 - (float) Math.cos(ang) * 30;
                r(ex - 9, ey - 6, 18, 12, 0xFF3A3450);
                r(ex - 3, ey - 3, 6, 6, 0xFF8EC5FF);
                ln(ex, ey, 160, 100, 1.2f, 0x66FFFFFF);
                ln(160, 98, 160, 60, 2, 0xFF7FD8FF);
                tag(s.flag("hold", true) ? "Hold Left Alt to look around" : "Tap Left Alt to look around");
            }
            case "clear-view" -> {
                boolean pumpkinShown = !s.flag("pumpkin", true);
                if (pumpkinShown) {
                    r(0, 0, 320, 40, 0xE61A0E02); r(0, 160, 320, 40, 0xE61A0E02);
                    r(0, 40, 70, 120, 0xE61A0E02); r(250, 40, 70, 120, 0xE61A0E02);
                    r(70, 40, 180, 120, 0x40FF8A1A);
                }
                if (!s.flag("vignette", false)) { r(0, 0, 320, 14, 0x40000000); r(0, 186, 320, 14, 0x40000000); }
                String[] k = {"pumpkin", "frost", "portal", "nausea", "water", "vignette", "spyglass"};
                String[] n = {"Pumpkin", "Frost", "Portal", "Nausea", "Water", "Vignette", "Spyglass"};
                boolean[] d = {true, true, true, true, false, false, false};
                int hidden = 0;
                for (int i = 0; i < k.length; i++) if (s.flag(k[i], d[i])) hidden++;
                tag(hidden + " of 7 overlays hidden");
                for (int i = 0; i < k.length; i++) {
                    boolean h = s.flag(k[i], d[i]);
                    txt(n[i] + (h ? ": hidden" : ": shown"), 12, 40 + i * 13, 8.5f, 600, h ? 0xFFB9F5C2 : 0xB3FFFFFF);
                }
            }
            case "shulker-preview" -> {
                boolean coloured = s.flag("colour", true);
                int frameCol = coloured ? 0xFF8E6A97 : 0xFF2A0F55;
                panel(76, 42, 168, 92, 4, 0xF0100010);
                frame(76, 42, 168, 92, 1.5f, frameCol);
                txt("Purple Shulker Box", 84, 48, 9, 700, 0xFFFFFFFF);
                for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) {
                    float x = 84 + col * 17.5f, y = 62 + row * 22;
                    r(x, y, 16, 16, coloured ? 0xFF6E4E78 : 0xFF8B8B8B);
                    if ((row * 9 + col) % 3 != 2) item(HOTBAR[(row * 4 + col) % 9], x + 8, y + 8, 13, 0);
                }
                item(BOX, 60, 150, 24, 0);
                tag(s.flag("shift", false) ? "Hold Shift to see inside" : "Hover a box to see inside");
            }
            case "borderless-fullscreen" -> {
                panel(40, 26, 240, 140, 6, 0xFF0C0C12);
                r(46, 32, 228, 128, 0xFF3C6FC0);
                r(46, 110, 228, 50, 0xFF3E7A35);
                r(140, 166, 40, 10, 0xFF22222C);
                r(110, 176, 100, 6, 0xFF22222C);
                tag(s.enabled() ? "Borderless: alt-tab instantly" : "Exclusive fullscreen");
            }
            case "hit-particles" -> {
                String[] modes = com.krovex.client.features.HitParticles.MODES;
                int crit = (int) Math.clamp(Math.round(val(s, "crit", 0)), 0, modes.length - 1);
                int own = (int) Math.round(val(s, "colour", 0));
                int col = crit == 0 ? 0xFFB0B0B0 : crit == 1 ? Features.accentBright()
                        : ModuleColour.isCustom(com.krovex.client.features.HitParticles.COLOURS, own) ? 0xFF000000 | ModuleColour.custom(id)
                        : new int[] {0xFFFF3B3B, 0xFFFF7A1A, 0xFFFFE03B, 0xFF3BFF6E, 0xFF3BE8FF, 0xFF3B6BFF, 0xFFFF4FC3, 0xFFFFFFFF}[Math.clamp(own, 0, 7)];
                r(130, 70, 60, 60, 0xFFE59AB4);
                r(140, 84, 6, 6, 0xFF2A2140); r(174, 84, 6, 6, 0xFF2A2140);
                if (crit != 3) {
                    float amount = (float) Math.clamp(val(s, "amount", 1), .5, 5);
                    double q = (t % 1.2) / 1.2;
                    int n = Math.round(6 * amount);
                    for (int i = 0; i < n; i++) {
                        double ang = i * 2.399;
                        float rr = (float) (q * 60);
                        float x = 160 + (float) Math.cos(ang) * rr, y = 100 + (float) Math.sin(ang) * rr;
                        ln(x - 3, y, x + 3, y, 1.5f, a(col, (float) (1 - q)));
                        ln(x, y - 3, x, y + 3, 1.5f, a(col, (float) (1 - q)));
                    }
                }
                tag("Crit: " + modes[crit]);
            }
            case "item-physics" -> {
                boolean spin = s.flag("spin", true);
                double p = (t % 2.5) / 2.5;
                float y = p < .5 ? (float) (40 + p * 2 * 104) : 144;
                float deg = p < .5 && spin ? (float) (p * 2 * 360) : 90;
                item(SWORD, 160, y, 40, deg);
                r(140, 150, 40, 3, 0x40000000);
                tag(p < .5 ? (spin ? "Spins while falling" : "Falls") : "Lies flat on the ground");
            }
            case "chat-plus" -> {
                boolean time = s.flag("time", true), secs = s.flag("seconds", false), stack = s.flag("stack", true), tint = s.flag("tint", true);
                chatBox(96, 78, tint ? a(accent(id), .18f) : 0x66000000);
                if (tint) r(6, 96, 2, 78, accent(id));
                String[] lines = {"<Alex> anyone up for a duel?", "<Steve> gg", "Server restarting soon"};
                for (int i = 0; i < 3; i++) {
                    String stamp = time ? (secs ? "[18:30:0" + (5 + i) + "] " : "[18:3" + i + "] ") : "";
                    String tail = i == 2 && stack ? "  x3" : "";
                    float alpha = i == 2 && s.flag("fade", true) ? (float) Math.min(1, (t % 3) / .5) : 1;
                    txt(stamp + lines[i] + tail, 12, 102 + i * 22, 9, 600, a(0xFFFFFF, alpha));
                }
                tag("Better chat");
            }
            case "toggle-sprint" -> {
                steve(160, 168, 90);
                for (int i = 0; i < 3; i++) r(110 - i * 16, 150 - i * 6, 10, 2, 0x80FFFFFF);
                if (s.flag("label", true)) {
                    panel(8, 172, 140, 20, 6, 0xCC14101F);
                    txt("Sprinting (Toggled)", 16, 177, 9, 700, accent(id));
                }
                tag(s.flag("sneak", false) ? "Toggle sprint + sneak" : "Toggle sprint");
            }
            case "saturation" -> {
                for (int i = 0; i < 10; i++) {
                    float x = 300 - (i + 1) * 20, y = 160;
                    item(BEEF, x + 9, y + 9, 16, 0);
                    if (i < 6) frame(x + 1, y + 1, 16, 16, 1.2f, 0xFFFFD21F);
                }
                hotbar(1);
                tag("Saturation on the hunger bar");
            }
            default -> { }
        }
    }

    private static int lerp(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    // ------------------------------------------------------------------ generic fallback

    /** The module's icon, large, and its description in one line. */
    private static void generic(String id, float cx, float cy, float maxW, float maxH) {
        String path = com.krovex.client.gui.deck.DeckIcons.module(id);
        float size = Math.min(72, maxH * .45f);
        float top = cy - (size + 14 + 16) / 2;
        Kx.rect(cx - size / 2 - 14, top - 14, size + 28, size + 28, 22, Kx.ACC & 0x33FFFFFF);
        if (path != null) Kx.icon(path, cx - size / 2, top, size, 2f, 0xFFFFFFFF);
        else Kx.textC(id.substring(0, 1).toUpperCase(java.util.Locale.ROOT), cx, top + size * .2f, size * .6f, 800, 0xFFFFFFFF, Kx.Font.BODY);
        ModuleDefinition d = ModuleRegistry.byId(id);
        String desc = d == null ? "" : d.description();
        if (!desc.isEmpty()) {
            String line = Kx.fit(desc, maxW - 16, Kx.sz(12), 600);
            Kx.text(line, cx - Kx.textW(line, Kx.sz(12), 600) / 2, top + size + 22, Kx.sz(12), 600, 0xCCFFFFFF);
        }
    }
}
