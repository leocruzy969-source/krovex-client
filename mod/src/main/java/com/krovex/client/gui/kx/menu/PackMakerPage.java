package com.krovex.client.gui.kx.menu;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.packmaker.PackBuilder;
import com.krovex.client.packmaker.PackMaker;
import com.krovex.client.packmaker.PmPic;
import com.krovex.client.packmaker.Px;
import com.krovex.client.packmaker.Recipe;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePackProfile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.krovex.client.packmaker.PackMaker.r;

/**
 * Pack Maker (Main.dc.html isPack): 11 steps on the left (step pills, the step's controls, Back / Reset to default /
 * Next), the preview on the right (cover card, line-up and enchant glint made from the exact pictures that go in the
 * zip, progress with Cancel, "Saved to resourcepacks" with Open folder, Make pack / Make and turn on / Try it) and the
 * "Replace &lt;name&gt;?" question. The settings, defaults and files are the web Pack Maker's (see packmaker/*).
 */
final class PackMakerPage implements Page {
    private static final String[][] STEPS = {{"Pack", "Name, type and colour"}, {"Start", "New pack, or recolor one you have"},
            {"Items", "What gets recolored"}, {"Animation", "Make items move"}, {"Held size", "How big items look in your hand"},
            {"HUD", "Hotbar, crosshair and bars"}, {"Inventory", "Clear screens"}, {"Sky", "Drawn in your pack colour"},
            {"Effects", "Glint, fire and outlines"}, {"Sounds", "Mute or swap sounds"}, {"Recipes", "Save and share these settings"}};
    private static final String[][] ITEMS = {{"Swords", "iSword"}, {"Spears", "iSpear"}, {"Mace", "iMace"}, {"Axes", "iAxe"}, {"Pickaxes", "iPick"},
            {"Armor icons", "iArmor"}, {"Worn armor", "iWorn"}, {"Totem", "iTotem"}, {"Ender pearl", "iPearl"}, {"Golden apples", "iApple"}, {"Steak", "iSteak"},
            {"Bow", "iBow"}, {"Crossbow", "iCrossbow"}, {"Trident", "iTrident"}, {"Arrows", "iArrow"}, {"Elytra", "iElytra"},
            {"End crystal", "iCrystal"}, {"Projectiles", "iProj"}, {"Shovels", "iShovel"}, {"Hoes", "iHoe"}, {"Shield", "iShield"}, {"Rod, shears", "iUtil"}};
    private static final Map<String, String> LABELS = Map.ofEntries(Map.entry("sword", "Sword"), Map.entry("spear", "Spear"), Map.entry("mace", "Mace"),
            Map.entry("axe", "Axe"), Map.entry("pickaxe", "Pickaxe"), Map.entry("bow", "Bow"), Map.entry("trident", "Trident"), Map.entry("helmet", "Helmet"),
            Map.entry("chestplate", "Chestplate"), Map.entry("totem", "Totem"), Map.entry("pearl", "Pearl"), Map.entry("apple", "Apple"), Map.entry("steak", "Steak"));
    private static final int OFF_BG = 0x14FFFFFF;

    private float ctlH = 400, rightH = 400;
    private List<ResourcePackProfile> packs = List.of();

    @Override public boolean modal() { return PackMaker.ask != null; }

    @Override
    public boolean escape() {
        if (PackMaker.ask != null) { PackMaker.ask = null; return true; }
        return false;
    }

    @Override
    public void shown() { scanPacks(); }

    private void scanPacks() {
        var mgr = MinecraftClient.getInstance().getResourcePackManager();
        mgr.scanPacks();
        Path dir = PackMaker.packDir();
        packs = mgr.getProfiles().stream().filter(p -> p.getId().startsWith("file/") && Files.exists(dir.resolve(p.getId().substring(5)))).toList();
    }

    void free() { PackMaker.freePreview(); }

    // ------------------------------------------------------------------ colours of the pack (pictures: never themed)

    private static int[] rgb(String hex) { return Px.hexToRgb(hex); }
    private static int[] c1() { return rgb(r.s("c1")); }
    private static int[] c2() { return rgb(r.b("two") ? r.s("c2") : r.s("c1")); }
    private static int[] lightC() { int[] c = c1(); return Px.lum(c) < 0.3 ? Px.mix(c, Px.WHITE, 0.45) : c; }
    private static int a(int[] c) { return Px.argb(c); }
    private static Gradient lin(double angle, int... argb) { return Gradient.of(angle, argb); }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        PackMaker.tickPreview();
        float lw = (w - 14) * 1.3f / 2.3f, rw = w - 14 - lw;
        Kx.enter(t, .5f, 12, .97f, x + lw / 2, y + h / 2);
        left(x, y, lw, h);
        Kx.endEnter();
        Kx.enter(t - .07f, .5f, 12, .97f, x + lw + 14 + rw / 2, y + h / 2);
        right(x + lw + 14, y, rw, h, t);
        Kx.endEnter();
        if (PackMaker.ask != null) askDialog(x, y, w, h);
    }

    // ------------------------------------------------------------------ left: steps

    private void left(float x, float y, float w, float h) {
        Kx.glass(x, y, w, h, 26);
        float px = x + 16, pw = w - 32, cy = y + 16;
        // step pills (an old step number past the last step, e.g. the removed "Line" step, falls back to the last one)
        if (PackMaker.step < 0 || PackMaker.step >= STEPS.length) PackMaker.step = Math.clamp(PackMaker.step, 0, STEPS.length - 1);
        float sx = px;
        for (int i = 0; i < STEPS.length; i++) {
            String label = (i + 1) + " " + STEPS[i][0];
            float bw = Kx.textW(label, Kx.sz(12), 700) + 22;
            if (sx + bw > px + pw) { sx = px; cy += 32 + 6; }
            boolean act = i == PackMaker.step;
            String id = "pm-step-" + i;
            boolean over = Kx.hover(id, sx, cy, bw, 32);
            Kx.box(sx, cy, bw, 32, 16, act ? Kx.on() : Kx.solid(OFF_BG), 1, 0x33FFFFFF);
            if (Kx.fade(id + "#h", over, .15f) > 0 && !act) Kx.rect(sx, cy, bw, 32, 16, 0x1EFFFFFF);
            Kx.textBoxC(label, sx + bw / 2, cy + (32 - Kx.sz(12)) / 2, Kx.sz(12), 700, 0xFFFFFFFF);
            if (Kx.area(id, sx, cy, bw, 32)) PackMaker.step = i;
            sx += bw + 6;
        }
        cy += 32 + 12;
        int si = PackMaker.step;
        Kx.head(STEPS[si][0], px, cy, 18, 500, 0xFFFFFFFF);
        Kx.text(STEPS[si][1], px, cy + 26, Kx.sz(13), 500, Kx.SUB);
        String chip = "Step " + (si + 1) + " of " + STEPS.length;
        Kx.chip(chip, px + pw - Kx.chipW(chip, 11), cy + 8);
        cy += 26 + 18 + 12;
        // the step's controls
        float bottomY = y + h - 16 - 44, areaH = bottomY - 12 - cy;
        float off = Kx.beginScroll("pm-ctls", px - 4, cy, pw + 8, areaH, ctlH);
        float ty = cy - off, start = ty;
        ty = controls(si, px, ty, pw - 6);
        ctlH = ty - start;
        Kx.endScroll();
        // Back | Reset to default | Next
        float bw = Ui.pillW("Back") + 8;
        Kx.pushAlpha(si == 0 ? .4f : 1);
        if (Kx.pill("pm-back", "Back", px, bottomY, bw, 44, Pill.GLASS) && si > 0) PackMaker.step = si - 1;
        Kx.popAlpha();
        String next = si == STEPS.length - 1 ? "Last step" : "Next: " + STEPS[si + 1][0];
        float nw = Kx.textW(next, Kx.sz(14), 700) + 44;
        if (Kx.pill("pm-next", next, px + pw - nw, bottomY, nw, 44, Pill.GLASS) && si < STEPS.length - 1) PackMaker.step = si + 1;
        float rsw = Ui.pillW("Reset to default");
        if (Ui.smallPill("pm-reset", "Reset to default", px + (pw - rsw) / 2, bottomY, rsw, 44))
            Kx.confirmReset("Every Pack Maker setting goes back to default. Packs you already made are not touched.", () -> {
                PackMaker.reset();
                hexText.clear();
                Kx.scrollTo("pm-ctls", 0);
                Kx.scrollTo("pm-right", 0);
                Kx.toast("Reset to default");
            });
    }

    /** Draws step {@code si}'s controls from y; returns the y below them. */
    private float controls(int si, float x, float y, float w) {
        float g = 10;
        if (PackMaker.recolor && si >= 2 && si <= 9)
            y = note("You are recoloring a pack. This step only changes packs made with New pack (step 2).", x, y, w) + g;
        switch (si) {
            case 0 -> {
                y = text("name", "Pack name", "Name your pack", 48, x, y, w) + g;
                y = text("desc", "Description", "Shown in the resource pack list", 80, x, y, w) + g;
                y = choice("type", "Pack type", "Sets the cover and which items are on", x, y, w) + g;
                y = colours(x, y, w) + g;
                y = choice("ver", "Minecraft version", "Ranges leave out the block outline. Spears only exist on 1.21.11.", x, y, w) + g;
                y = choice("coverStyle", "Cover style", null, x, y, w) + g;
                boolean has = PackMaker.logo != null;
                y = fileRow("pm-logo", "Your own logo", has ? "Logo added. It replaces the cover and is kept in recipes." : "Any picture, cropped to a square. Optional.",
                        has ? "Remove logo" : "Choose picture", x, y, w, () -> { if (PackMaker.logo != null) PackMaker.clearLogo(); else chooseLogo(); });
            }
            case 1 -> {
                y = choiceRaw("base", "Starting point", null, new String[][] {{"new", "New pack"}, {"recolor", "Recolor a pack"}},
                        PackMaker.recolor ? "recolor" : "new", v -> { PackMaker.start(v); if (PackMaker.recolor) scanPacks(); }, x, y, w) + g;
                y = note("Want parts from several of your packs in one? That is Mix, in the new menu's Pack Maker (Settings > Menu style).", x, y, w) + g;
                if (PackMaker.recolor) {
                    y = note("Packs in your resourcepacks folder. Every texture in the pack's colour is shifted to the new colour. Blocks, the shield and the crosshair stay as they are.", x, y, w) + g;
                    if (packs.isEmpty()) y = note("Your resourcepacks folder has no packs yet. Put a pack zip or folder there, then come back.", x, y, w) + g;
                    for (ResourcePackProfile p : packs) y = packRow(p, x, y, w) + 8;
                    y = totemSkin(x, y, w) + g;
                } else y = note("Built from Minecraft's own textures, recolored to your colour.", x, y, w);
            }
            case 2 -> {
                y = grid("Items", x, y, w) + g;
                y = totemSkin(x, y, w) + g;
                y = choice("mats", "Materials", null, x, y, w) + g;
                y = choice("handle", "Handles", null, x, y, w) + g;
                y = choice("edge", "Item outline", null, x, y, w) + g;
                y = choice("trims", "Armor trims", "Every trim material in your colour, shading kept", x, y, w) + g;
                y = slider("hint", "Keep original colour", 0, 50, 5, "%", "How much of the item's own colour shows through", x, y, w);
            }
            case 3 -> {
                y = toggle("animated", "Animated pack", "Light flows through the items. Armor only moves faintly.", x, y, w) + g;
                y = choice("animStyle", "Style", null, x, y, w) + g;
                y = choice("animSpeed", "Speed", "Normal is a 6.3 second loop", x, y, w);
            }
            case 4 -> {
                y = slider("fp", "First person", 35, 100, 1, "%", null, x, y, w) + g;
                y = slider("tp", "Third person", 35, 100, 1, "%", null, x, y, w) + g;
                y = note("Applies to everything you hold: swords, axes, tools, the mace, spears, pearls, totems and food. 100% is the normal size.", x, y, w);
            }
            case 5 -> {
                y = choice("hotbar", "Hotbar", null, x, y, w) + g;
                y = choice("outline", "Hotbar outline", null, x, y, w) + g;
                y = choice("sel", "Selected slot box", null, x, y, w) + g;
                y = choice("cross", "Crosshair", null, x, y, w) + g;
                y = toggle("hearts", "Hearts in pack colour", null, x, y, w) + g;
                y = toggle("xp", "XP bar in pack colour", null, x, y, w) + g;
                y = toggle("armorBar", "Armor bar in pack colour", null, x, y, w) + g;
                y = toggle("foodBar", "Hunger bar in pack colour", null, x, y, w) + g;
                y = choice("buttons", "Menu buttons", null, x, y, w) + g;
                y = choice("textTint", "Text colour", "Colours Minecraft's own font: chat, names and item names", x, y, w) + g;
                y = text("splash", "Title screen text", "Your own yellow title screen text (optional)", 80, x, y, w);
            }
            case 6 -> {
                y = toggle("inv", "Clear inventory", "See-through with slot outlines", x, y, w) + g;
                y = toggle("chest", "Clear chests", "Chests, barrels and the ender chest", x, y, w) + g;
                y = toggle("stations", "Clear workstations", "Crafting table, furnaces, anvil, shulker box, dispenser, hopper", x, y, w);
            }
            case 7 -> {
                y = choice("sky", "Skybox", null, x, y, w) + g;
                y = choice("skyRes", "Detail", null, x, y, w) + g;
                y = choice("skyMove", "Motion", null, x, y, w) + g;
                y = note("Seamless on every side and under the player. Needs a sky mod such as Skyboxify, or OptiFine.", x, y, w);
            }
            case 8 -> {
                y = toggle("glint", "Enchant glint in pack colour", "Armor and items", x, y, w) + g;
                y = choice("glintStyle", "Glint style", null, x, y, w) + g;
                y = slider("glintPct", "Glint brightness", 60, 200, 5, "%", null, x, y, w) + g;
                y = choice("fire", "Fire", null, x, y, w) + g;
                y = choice("bedwars", "Bedwars blocks", "Wool, terracotta, end stone and glass, team colours kept", x, y, w) + g;
                y = choice("blockLine", "Block outline", r.s("ver").equals("75") ? null : "Only on 1.21.11. Not added for a version range.", x, y, w) + g;
                y = slider("lineW", "Outline thickness", 1, 4, .5f, "x", null, x, y, w) + g;
                y = toggle("particles", "Themed hit particles", null, x, y, w) + g;
                y = toggle("pumpkin", "Clear pumpkin overlay", null, x, y, w) + g;
                y = toggle("rain", "Hide rain", null, x, y, w) + g;
                y = toggle("clearView", "Clear vignette, water and snow", "No dark screen edges, underwater tint or powder snow frost", x, y, w);
            }
            case 9 -> {
                for (String[] q : PackBuilder.SOUNDS) {
                    String k = q[0];
                    Path f = PackMaker.soundFiles.get(k);
                    String sub = r.s("snd_" + k).equals("file") ? (f != null ? f.getFileName().toString() : "No file chosen yet: this sound stays vanilla") : null;
                    y = choiceRaw("snd_" + k, q[1], sub, Recipe.CHOICES.get("snd_" + k), r.s("snd_" + k), v -> {
                        if (v.equals("file")) chooseSound(k); else r.set("snd_" + k, v);
                    }, x, y, w) + g;
                }
                y = note("Your own sound must be an .ogg file. Sound files are not kept in recipes.", x, y, w);
            }
            case 10 -> y = recipes(x, y, w, g);
            default -> { }
        }
        return y;
    }

    // ------------------------------------------------------------------ control kinds

    private float note(String s, float x, float y, float w) {
        return y + Kx.para(s, x + 4, y, w - 8, Kx.sz(13), 500, Kx.SUB, 1.5f);
    }

    private float text(String key, String label, String placeholder, int max, float x, float y, float w) {
        Kx.text(label, x, y, 14, 800, 0xFFFFFFFF);
        String nv = Kx.field("pm-" + key, r.s(key), placeholder, x, y + 24, w, 44, 14, null, max);
        if (!nv.equals(r.s(key))) r.set(key, nv);
        return y + 24 + 44;
    }

    private float labelSub(String label, String sub, float x, float y, float w) {
        Kx.text(label, x, y, 14, 800, 0xFFFFFFFF);
        float hh = 20;
        if (sub != null && !sub.isEmpty()) hh += Kx.para(sub, x, y + 20, w, Kx.sz(13), 500, Kx.SUB, 1.4f);
        return y + hh + 6;
    }

    private float choice(String key, String label, String sub, float x, float y, float w) {
        String cur = Recipe.DEF.get(key) instanceof Number ? Long.toString(Math.round(r.n(key))) : r.s(key);
        return choiceRaw(key, label, sub, Recipe.CHOICES.get(key), cur, v -> r.choose(key, v), x, y, w);
    }

    private float choiceRaw(String key, String label, String sub, String[][] opts, String cur, java.util.function.Consumer<String> pick, float x, float y, float w) {
        y = labelSub(label, sub, x, y, w);
        float ox = x;
        for (String[] o : opts) {
            Thumb th = thumb(key, o[0]);
            float bw = (th != null ? 6 + 40 + 8 : 12) + Kx.textW(o[1], Kx.sz(12), 700) + 12;
            if (ox + bw > x + w && ox > x) { ox = x; y += 40 + 6; }
            boolean act = o[0].equals(cur);
            String id = "pm-c-" + key + "-" + o[0];
            boolean over = Kx.hover(id, ox, y, bw, 40);
            Kx.box(ox, y, bw, 40, 14, act ? Kx.on() : Kx.solid(OFF_BG), 1, 0x33FFFFFF);
            if (Kx.fade(id + "#h", over, .15f) > 0 && !act) Kx.rect(ox, y, bw, 40, 14, 0x1EFFFFFF);
            float tx = ox + 12;
            if (th != null) { drawThumb(th, ox + 6, y + 6); tx = ox + 6 + 40 + 8; }
            Kx.textBox(o[1], tx, y + (40 - Kx.sz(12)) / 2, Kx.sz(12), 700, 0xFFFFFFFF);
            if (Kx.area(id, ox, y, bw, 40)) pick.accept(o[0]);
            ox += bw + 6;
        }
        return y + 40;
    }

    private float totemSkin(float x, float y, float w) {
        return toggle("totemSkin", "Totem: my skin", r.b("totemSkin") && PackMaker.skin() == null
                ? "Your own skin is not loaded (offline account, or still loading), so the totem stays as it is without this."
                : "Your totem is a small figure of you. The skin is only in the pack file, never in a share code.", x, y, w);
    }

    private float toggle(String key, String label, String sub, float x, float y, float w) {
        float maxW = w - 14 - 8 - 56 - 12;
        List<String> lines = sub == null ? List.of() : Kx.wrap(sub, maxW, Kx.sz(13), 500);
        float hh = Math.max(56, 12 + 20 + lines.size() * Kx.sz(13) * 1.35f + 12);
        Kx.glass(x, y, w, hh, 16);
        float ty = y + (hh - (20 + lines.size() * Kx.sz(13) * 1.35f)) / 2 + 1;
        Kx.text(label, x + 14, ty, 14, 800, 0xFFFFFFFF);
        for (int i = 0; i < lines.size(); i++) Kx.text(lines.get(i), x + 14, ty + 20 + i * Kx.sz(13) * 1.35f, Kx.sz(13), 500, Kx.SUB);
        boolean nv = Kx.toggle("pm-t-" + key, x + w - 8 - 56, y + (hh - 44) / 2, r.b(key));
        if (nv != r.b(key)) r.set(key, nv);
        return y + hh;
    }

    private float slider(String key, String label, float min, float max, float step, String unit, String sub, float x, float y, float w) {
        float hh = 10 + 24 + (sub != null ? 20 : 0) + 34 + 8;
        Kx.glass(x, y, w, hh, 16);
        Kx.text(label, x + 14, y + 14, 14, 800, 0xFFFFFFFF);
        String v = Recipe.num(r.n(key)) + unit;
        Kx.chip(v, x + w - 14 - Kx.chipW(v, 11), y + 10);
        float sy = y + 10 + 24;
        if (sub != null) { Kx.text(Kx.fit(sub, w - 28, Kx.sz(13), 500), x + 14, sy, Kx.sz(13), 500, Kx.SUB); sy += 20; }
        float nv = Kx.slider("pm-s-" + key, x + 14, sy, w - 28, 34, min, max, step, (float) r.n(key));
        if (Math.abs(nv - r.n(key)) > 1e-6) r.set(key, (double) Math.round(nv / step) * step);
        return y + hh;
    }

    private float fileRow(String id, String label, String sub, String action, float x, float y, float w, Runnable run) {
        float bw = Ui.pillW(action);
        float maxW = w - 14 - 8 - bw - 12;
        List<String> lines = Kx.wrap(sub, maxW, Kx.sz(13), 500);
        float hh = Math.max(60, 10 + 20 + lines.size() * Kx.sz(13) * 1.35f + 10);
        Kx.glass(x, y, w, hh, 16);
        float ty = y + (hh - (20 + lines.size() * Kx.sz(13) * 1.35f)) / 2 + 1;
        Kx.text(label, x + 14, ty, 14, 800, 0xFFFFFFFF);
        for (int i = 0; i < lines.size(); i++) Kx.text(lines.get(i), x + 14, ty + 20 + i * Kx.sz(13) * 1.35f, Kx.sz(13), 500, Kx.SUB);
        if (Ui.smallPill(id, action, x + w - 8 - bw, y + (hh - 44) / 2, bw, 44)) run.run();
        return y + hh;
    }

    private float colours(float x, float y, float w) {
        Kx.text("Colour", x, y, 14, 800, 0xFFFFFFFF);
        y += 24;
        float sx = x;
        for (int i = 0; i < Recipe.PRESETS.size(); i++) {
            Recipe.Preset p = Recipe.PRESETS.get(i);
            if (sx + 34 > x + w) { sx = x; y += 34 + 8; }
            String id = "pm-sw-" + i;
            boolean on = r.s("c1").equalsIgnoreCase(p.c1()) && p.two() == r.b("two");
            if (on) { Kx.rect(sx - 4, y - 4, 42, 42, 21, 0xFFFFFFFF); Kx.rect(sx - 2, y - 2, 38, 38, 19, Kx.DEEP); }
            else Kx.rect(sx - 1, y - 1, 36, 36, 18, 0x59FFFFFF);
            Kx.rectRaw(sx, y, 34, 34, 17, p.two() ? lin(135, a(rgb(p.c1())), a(rgb(p.c2()))) : Gradient.solid(a(rgb(p.c1()))));
            if (Kx.hover(id, sx, y, 34, 34)) Kx.tip(p.theme(), sx, y, false);
            if (Kx.area(id, sx, y, 34, 34)) {
                r.set("c1", p.c1());
                if (p.c2() != null) r.set("c2", p.c2());
                r.set("two", p.two());
            }
            sx += 34 + 8;
        }
        y += 34 + 10;
        float fw = Math.min(190, (w - 20) / 3);
        hexField("c1", "Main", x, y, fw);
        hexField("c2", "Second", x + fw + 10, y, fw);
        float tx = x + 2 * (fw + 10), tw = x + w - tx;
        Kx.glass(tx, y, tw, 44, 14);
        Kx.text(Kx.fit("Two-tone", tw - 80, 13, 700), tx + 14, y + 15, 13, 700, 0xFFFFFFFF);
        boolean nv = Kx.toggle("pm-two", tx + tw - 6 - 56, y, r.b("two"));
        if (nv != r.b("two")) r.set("two", nv);
        y += 44 + 10;
        // drag to pick, Main and Second side by side (the hex fields above stay in sync); dragging Second turns two-tone on
        float pw = (w - 10) / 2;
        picker("c1", "Main", x, y, pw);
        if (picker("c2", r.b("two") ? "Second" : "Second (turns on two-tone)", x + pw + 10, y, pw) && !r.b("two")) r.set("two", true);
        return y + 18 + Kx.PICKER_H;
    }

    private final java.util.Map<String, String> hexText = new java.util.HashMap<>();

    private boolean picker(String key, String label, float x, float y, float w) {
        Kx.text(label, x, y, 12, 700, Kx.SUB);
        int cur = Px.argb(rgb(r.s(key))) & 0xFFFFFF;
        int nv = Kx.colourPicker("pm-pick-" + key, cur, x, y + 18, w);
        if (nv != cur) { String h = String.format("#%06x", nv); r.set(key, h); hexText.put(key, h); return true; }
        return false;
    }

    private void hexField(String key, String label, float x, float y, float w) {
        Kx.glass(x, y, w, 44, 14);
        Kx.text(label, x + 14, y + 15, 13, 700, 0xFFFFFFFF);
        float lw = Kx.textW(label, 13, 700);
        float sx = x + 14 + lw + 8;
        Kx.rectRaw(sx, y + 11, 22, 22, 6, a(rgb(r.s(key))));
        String shown = hexText.get(key);
        if (shown == null || (!Kx.hasFocus() && !shown.equalsIgnoreCase(r.s(key)))) shown = r.s(key);
        float fx = sx + 28;
        String nv = Kx.field("pm-hex-" + key, shown, "#rrggbb", fx, y + 4, x + w - 4 - fx, 36, 12, Kx.solid(0x00FFFFFF), 7);
        hexText.put(key, nv);
        String h = nv.startsWith("#") ? nv : "#" + nv;
        if (Px.isHex(h) && !h.equalsIgnoreCase(r.s(key))) r.set(key, h.toLowerCase());
    }

    private float grid(String label, float x, float y, float w) {
        Kx.text(label, x, y, 14, 800, 0xFFFFFFFF);
        y += 24;
        float cw = (w - 12) / 3;
        for (int i = 0; i < ITEMS.length; i++) {
            float cx = x + (i % 3) * (cw + 6), cy = y + (i / 3) * (40 + 6);
            String key = ITEMS[i][1], id = "pm-i-" + key;
            boolean on = r.b(key);
            boolean over = Kx.hover(id, cx, cy, cw, 40);
            Kx.box(cx, cy, cw, 40, 14, on ? Kx.on() : Kx.solid(OFF_BG), 1, 0x33FFFFFF);
            if (Kx.fade(id + "#h", over, .15f) > 0 && !on) Kx.rect(cx, cy, cw, 40, 14, 0x1EFFFFFF);
            Kx.text(Kx.fit(ITEMS[i][0], cw - 24, Kx.sz(12), 700), cx + 12, cy + (40 - Kx.sz(12)) / 2, Kx.sz(12), 700, 0xFFFFFFFF);
            if (Kx.area(id, cx, cy, cw, 40)) r.set(key, !on);
        }
        return y + ((ITEMS.length + 2) / 3) * 46 - 6;
    }

    private float buttons(String[] labels, boolean[] primary, float x, float y, float w, java.util.function.IntConsumer click) {
        float bx = x;
        for (int i = 0; i < labels.length; i++) {
            float bw = Ui.pillW(labels[i]);
            if (bx + bw > x + w && bx > x) { bx = x; y += 44 + 8; }
            boolean hit = Kx.pill("pm-b-" + labels[i], "", bx, y, bw, 44, primary[i] ? Pill.PRIMARY : Pill.SOFT, 22, true);
            if (!primary[i]) Kx.outline(bx, y, bw, 44, 22, 1, 0x4DFFFFFF);
            Kx.textBoxC(labels[i], bx + bw / 2, y + (44 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF);
            if (hit) click.accept(i);
            bx += bw + 8;
        }
        return y + 44;
    }

    private float packRow(ResourcePackProfile p, float x, float y, float w) {
        Path path = PackMaker.packDir().resolve(p.getId().substring(5));
        boolean picked = path.equals(PackMaker.pick);
        String action = picked ? "Picked" : "Pick";
        float bw = Ui.pillW(action), hh = 56;
        Kx.glass(x, y, w, hh, 16);
        Kx.box(x + 10, y + 8, 40, 40, 10, Kx.grad(145, Kx.L2, Kx.ACC3), 1, 0x4DFFFFFF);
        float tw = w - 10 - 40 - 12 - bw - 18;
        Kx.text(Kx.fit(p.getDisplayName().getString(), tw, 14, 800), x + 62, y + 10, 14, 800, 0xFFFFFFFF);
        Kx.text(Kx.fit(p.getDescription().getString(), tw, Kx.sz(13), 500), x + 62, y + 30, Kx.sz(13), 500, Kx.SUB);
        String id = "pm-pick-" + p.getId();
        float bx = x + w - 8 - bw, by = y + (hh - 40) / 2;
        boolean hit = Kx.pill(id, "", bx, by, bw, 40, picked ? Pill.PRIMARY : Pill.SOFT, 20, true);
        if (!picked) Kx.outline(bx, by, bw, 40, 20, 1, 0x4DFFFFFF);
        Kx.textBoxC(action, bx + bw / 2, by + (40 - Kx.sz(13)) / 2, Kx.sz(13), 700, 0xFFFFFFFF);
        if (hit) PackMaker.pick = path;
        return y + hh;
    }

    private float recipes(float x, float y, float w, float g) {
        y = buttons(new String[] {"Save on this device", "Copy recipe code", "Save recipe file", "Open recipe file"}, new boolean[4], x, y, w, i -> {
            switch (i) {
                case 0 -> PackMaker.saveHere();
                case 1 -> {
                    String code = r.encode();
                    PackMaker.code = code;
                    MinecraftClient.getInstance().keyboard.setClipboard(code);
                    Kx.toast("Recipe code copied");
                }
                case 2 -> saveRecipeFile();
                default -> openRecipeFile();
            }
        }) + g;
        Kx.text("Paste a recipe code", x, y, 14, 800, 0xFFFFFFFF);
        PackMaker.code = Kx.field("pm-code", PackMaker.code, "Codes start with PM1:", x, y + 24, w, 44, 14, null, 400000);
        y += 24 + 44 + g;
        y = buttons(new String[] {"Load code"}, new boolean[1], x, y, w, i -> {
            try {
                PackMaker.apply(Recipe.decode(PackMaker.code));
                Kx.toast("Recipe loaded");
            } catch (IllegalArgumentException e) {
                Kx.toastFailed(e.getMessage());
            }
        }) + g;
        y = note("Send your recipe code to a friend, or load it on another PC.", x, y, w) + g;
        List<PackMaker.Saved> saved = PackMaker.saved();
        if (!saved.isEmpty()) {
            Ui.label("SAVED ON THIS DEVICE", x + 4, y);
            y += 22;
            for (PackMaker.Saved s : saved) {
                float hh = 52;
                Kx.glass(x, y, w, hh, 16);
                Kx.text(Kx.fit(s.name(), w - 200, 14, 800), x + 14, y + (hh - 14) / 2, 14, 800, 0xFFFFFFFF);
                float dw = 36, lw = Ui.pillW("Load");
                if (Ui.smallPill("pm-sv-del-" + s.file(), "✕", x + w - 8 - dw, y + 8, dw, 36))
                    Kx.confirmDanger("Delete " + s.name() + "?", "Only the saved recipe is removed. Packs you made stay in resourcepacks.", "Delete recipe", () -> {
                        try { Files.deleteIfExists(s.file()); } catch (Exception ignored) { }
                    });
                if (Ui.smallPill("pm-sv-load-" + s.file(), "Load", x + w - 8 - dw - 8 - lw, y + 8, lw, 36)) {
                    if (PackMaker.load(s.file())) Kx.toast("Recipe loaded"); else Kx.toastFailed("That file is not a recipe file from this page.");
                }
                y += hh + 8;
            }
        }
        return y;
    }

    // ------------------------------------------------------------------ files (native pickers, off the render thread)

    private static void chooser(String name, Runnable run) {
        Thread th = new Thread(run, name);
        th.setDaemon(true);
        th.start();
    }

    private static void chooseLogo() {
        chooser("krovex-pm-logo", () -> {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Choose a picture for your pack", null, null, "Pictures (*.png, *.jpg)", false);
            if (path == null) return;
            String err = PackMaker.setLogo(Path.of(path));
            MinecraftClient.getInstance().execute(() -> Kx.toast(err == null, err != null ? err : "Logo added"));
        });
    }

    private static void chooseSound(String key) {
        chooser("krovex-pm-sound", () -> {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Choose an .ogg sound", null, null, "Ogg sounds (*.ogg)", false);
            if (path == null) return;
            Path p = Path.of(path);
            boolean ogg;
            try (var in = Files.newInputStream(p)) { byte[] b = in.readNBytes(4); ogg = new String(b, StandardCharsets.ISO_8859_1).equals("OggS"); }
            catch (Exception e) { ogg = false; }
            boolean ok = ogg;
            MinecraftClient.getInstance().execute(() -> {
                if (!ok) { Kx.toastFailed("That file is not an .ogg sound. Minecraft only plays .ogg files."); return; }
                PackMaker.soundFiles.put(key, p);
                r.set("snd_" + key, "file");
            });
        });
    }

    private static void saveRecipeFile() {
        String name = r.fileName().replaceAll("\\.zip$", " recipe.json");
        String json = Recipe.jsonPretty(r.diff());
        chooser("krovex-pm-save", () -> {
            Path home = Path.of(System.getProperty("user.home"), "Downloads");
            String def = (Files.isDirectory(home) ? home : Path.of(System.getProperty("user.home"))).resolve(name).toString();
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_saveFileDialog("Save recipe file", def, null, "Recipe (*.json)");
            if (path == null) return;
            String msg;
            boolean saved = false;
            try { Files.writeString(Path.of(path), json, StandardCharsets.UTF_8); msg = "Saved " + name; saved = true; }
            catch (Exception e) { msg = "Could not save the recipe file"; }
            String m = msg;
            boolean ok = saved;
            MinecraftClient.getInstance().execute(() -> Kx.toast(ok, m));
        });
    }

    private static void openRecipeFile() {
        chooser("krovex-pm-open", () -> {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Open a recipe file", null, null, "Recipe (*.json)", false);
            if (path == null) return;
            MinecraftClient.getInstance().execute(() -> {
                boolean ok = PackMaker.load(Path.of(path));
                Kx.toast(ok, ok ? "Recipe loaded" : "That file is not a recipe file from this page.");
            });
        });
    }

    // ------------------------------------------------------------------ option thumbnails (the design's small swatches)

    private record Thumb(Gradient bg, String glyph, int glyphColor) {}

    private static Thumb thumb(String key, String v) {
        int[] c1 = c1(), c2 = c2(), lc = lightC();
        int lightA = a(lc), dark = a(Px.mix(c1, Px.BLACK, 0.6));
        return switch (key) {
            case "type" -> new Thumb(lin(180, lightA, dark), switch (v) { case "spearmace" -> "✕"; case "sword" -> "/"; case "axe" -> "ᚠ"; case "crystal" -> "◆"; case "mace" -> "●"; default -> "⛏"; }, 0xFFFFFFFF);
            case "coverStyle" -> new Thumb(v.equals("split") ? Gradient.stops(135, new int[] {a(Px.mix(c1, Px.BLACK, 0.5)), a(Px.mix(c1, Px.BLACK, 0.5)), a(c2), a(c2)}, new double[] {0, .5, .5, 1})
                    : lin(180, lightA, dark), v.equals("ring") ? "◯" : "✕", 0xFFFFFFFF);
            case "sky" -> new Thumb(switch (v) {
                case "stars" -> lin(180, a(Px.mix(c1, Px.BLACK, 0.8)), a(Px.mix(c1, Px.BLACK, 0.45)));
                case "clouds" -> lin(180, a(c1), a(Px.mix(c2, Px.WHITE, 0.6)));
                case "nebula" -> lin(135, lightA, a(c2), 0xFF0B0618);
                case "gradient" -> lin(180, a(Px.mix(c1, Px.BLACK, 0.4)), a(Px.mix(c2, Px.WHITE, 0.5)));
                case "aurora" -> lin(180, 0xFF05060C, a(Px.mix(c1, Px.WHITE, 0.3)), 0xFF0B0C18);
                case "sunset" -> lin(180, a(Px.mix(c2, Px.BLACK, 0.5)), 0xFFFFAA5A);
                default -> lin(180, 0xFF78A7FF, 0xFFB8D4FF);
            }, v.equals("stars") ? "·  ·" : "", 0xFFFFFFFF);
            case "cross" -> new Thumb(Gradient.solid(0xFF6F9A56), switch (v) { case "plus" -> "+"; case "dot" -> "•"; case "thin" -> "⁜"; case "ring" -> "◦"; case "x" -> "×"; case "corners" -> "⌜"; case "square" -> "□"; default -> "✚"; }, 0xFFFFFFFF);
            case "hotbar" -> new Thumb(v.equals("vanilla") ? lin(180, 0xFF8B8B8B, 0xFF4B4B4B) : Gradient.solid(v.equals("solid") ? 0xE60A0A0E : 0x590A0A0E), "▭", 0xFFFFFFFF);
            case "outline" -> new Thumb(Gradient.solid(0x800A0A0E), "▭", v.equals("pack") ? lightA : v.equals("white") ? 0xFFFFFFFF : 0xFFC8C8CD);
            case "sel" -> new Thumb(Gradient.solid(0x800A0A0E), "▢", v.equals("pack") ? lightA : 0xFFFFFFFF);
            case "handle" -> new Thumb(Gradient.solid(switch (v) { case "wood" -> 0xFF704F3A; case "dark" -> 0xFF2A2A33; case "white" -> 0xFFE6E6EE; default -> a(c1); }), "", 0);
            case "edge" -> new Thumb(Gradient.solid(lightA), "/", v.equals("black") ? 0xFF000000 : v.equals("light") ? 0xFFFFFFFF : a(Px.mix(c1, Px.BLACK, 0.7)));
            case "animStyle" -> new Thumb(Gradient.solid(a(c1)), switch (v) { case "lace" -> "∿"; case "shimmer" -> "⟋"; case "pulse" -> "◉"; default -> "✦"; }, 0xFFFFFFFF);
            case "glintStyle" -> new Thumb(Gradient.solid(a(Px.mix(c1, Px.BLACK, 0.5))), switch (v) { case "soft" -> "◌"; case "streak" -> "⟋"; case "vanilla" -> "≋"; case "sparkle" -> "✦"; default -> "∿"; }, lightA);
            case "fire" -> new Thumb(v.equals("pack") ? lin(0, a(c1), 0x00000000 | a(c1) & 0xFFFFFF, 0x00000000)
                    : v.equals("off") ? Gradient.stops(0, new int[] {0xFFF97316, 0xFFFDE047, 0x00FDE047}, new double[] {0, .6, 1})
                    : Gradient.stops(0, new int[] {0xFFF97316, 0x00F97316, 0x00F97316}, new double[] {0, .45, 1}), "", 0);
            case "buttons" -> new Thumb(v.equals("vanilla") ? lin(180, 0xFF8B8B8B, 0xFF4B4B4B) : v.equals("glass") ? Gradient.solid(0xE60A0A0E) : lin(180, lightA, dark), "▭", v.equals("glass") ? lightA : 0xFFFFFFFF);
            case "blockLine" -> new Thumb(Gradient.solid(0xFF86B866), "□", v.equals("pack") ? lightA : v.equals("white") ? 0xFFFFFFFF : 0xFF000000);
            default -> null;
        };
    }

    private static void drawThumb(Thumb th, float x, float y) {
        Kx.rect(x - 1, y - 1, 42, 30, 9, 0x4DFFFFFF);
        Kx.rectRaw(x, y, 40, 28, 8, th.bg());
        if (!th.glyph().isEmpty()) {
            float gw = Kx.textW(th.glyph(), 15, 800);
            Kx.textRaw(th.glyph(), x + (40 - gw) / 2, y + 6, 15, 800, th.glyphColor());
        }
    }

    // ------------------------------------------------------------------ right: preview

    private void right(float x, float y, float w, float h, float t) {
        double time = (System.nanoTime() / 1e9) % 3600;
        PackMaker.Preview pv = PackMaker.preview;
        boolean busy = PackMaker.busy();
        float bottomH = busy ? 108 : 44, madeH = !busy && PackMaker.made != null ? 64 + 10 : 0;
        float topH = h - bottomH - madeH - 10;
        float off = Kx.beginScroll("pm-right", x - 4, y - 4, w + 8, topH + 4, rightH);
        float cy = y - off, start = cy;
        // cover card
        int[] c1 = c1(), c2 = c2();
        int text = Px.lum(Px.mix(c1, Px.WHITE, 0.1)) > 0.62 ? 0xFF1A0B3D : 0xFFFFFFFF;
        Kx.shadow(x, cy, w, 112, 24, 18, 40, 0x730A021E);
        Kx.rectRaw(x, cy, w, 112, 24, Gradient.stops(140, new int[] {a(Px.mix(c1, Px.WHITE, 0.25)), a(c1), a(Px.mix(c2, Px.BLACK, 0.35))}, new double[] {0, .55, 1}));
        Kx.gloss(x, cy, w, 112, 24);
        Kx.outline(x, cy, w, 112, 24, 1, 0x59FFFFFF);
        float cvx = x + 14, cvy = cy + 14;
        Kx.rect(cvx - 2, cvy - 2, 88, 88, 20, 0xBFFFFFFF);
        Kx.rectRaw(cvx, cvy, 84, 84, 18, 0xFF0B0C11);
        if (pv != null && pv.cover != null) pv.cover.draw(cvx, cvy, 84, 84, time);
        else Kx.textC("…", cvx + 42, cvy + 34, 14, 800, 0xFFFFFFFF, Kx.Font.BODY);
        float tx = cvx + 84 + 14, tw = x + w - 14 - tx;
        List<String> title = Kx.wrap(r.name(), tw, 19, 500);
        float ty = cy + 56 - (title.size() * 24 + 22) / 2f;
        for (String l : title.subList(0, Math.min(2, title.size()))) { Kx.textRaw(l, tx, ty, 19, 700, text); ty += 24; }
        String type = r.label("type") + (r.b("animated") && !PackMaker.recolor ? " · animated" : "") + " · " + r.verLabel();
        if (PackMaker.recolor) type = "Recolor · " + r.verLabel();
        Kx.textRaw(Kx.fit(type, tw, 13, 600), tx, ty + 4, 13, 600, text & 0xD9FFFFFF);
        cy += 112 + 10;
        cy += Kx.para("These are the exact textures that go in your pack. Press Try it to see them in game.", x, cy, w, Kx.sz(13), 500, Kx.SUB, 1.45f) + 10;
        if (PackMaker.previewError != null) {
            cy += Kx.para(PackMaker.previewError, x, cy, w, Kx.sz(13), 700, 0xFFFCA5A5, 1.45f) + 10;
        }
        // line-up
        List<String> shown = pv == null ? List.of() : new ArrayList<>(pv.items.keySet()).subList(0, Math.min(8, pv.items.size()));
        float tilesW = w - 24;
        int perRow = Math.max(1, (int) ((tilesW + 6) / 54));
        int rows = 1;
        {   // rows: 48 tiles then a 104 wide sky tile
            float rx = 0;
            for (int i = 0; i < shown.size(); i++) { if (rx + 48 > tilesW) { rows++; rx = 0; } rx += 54; }
            if (rx + 104 > tilesW) rows++;
        }
        float luH = 12 + 26 + (pv == null && PackMaker.recolor && PackMaker.pick == null ? 20 : 0) + rows * 54 - 6 + 12;
        boolean noItems = pv != null && shown.isEmpty() && !PackMaker.recolor;
        if (noItems) luH += 22;
        Kx.glass(x, cy, w, luH, 20);
        Kx.text("Line-up", x + 12, cy + 16, 13, 800, 0xFFFFFFFF);
        String changed = pv == null ? (PackMaker.recolor && PackMaker.pick == null ? "Pick a pack" : "Making preview…") : pv.textures + " textures changed";
        Kx.chip(changed, x + w - 12 - Kx.chipW(changed, 11), cy + 12);
        float iy = cy + 12 + 26 + 6;
        if (noItems) { Kx.text("No items are switched on in Items.", x + 12, iy, Kx.sz(13), 500, Kx.SUB); iy += 22; }
        float ix = x + 12;
        for (String k : shown) {
            if (ix + 48 > x + 12 + tilesW) { ix = x + 12; iy += 54; }
            tile(pv.items.get(k), LABELS.getOrDefault(k, k), ix, iy, 48, time);
            ix += 54;
        }
        if (ix + 104 > x + 12 + tilesW) { ix = x + 12; iy += 54; }
        Kx.rect(ix - 1, iy - 1, 106, 50, 13, 0x4DFFFFFF);
        if (pv != null && pv.sky != null) { Kx.clip(ix, iy, 104, 48); pv.sky.draw(ix, iy, 104, 48, time); Kx.unclip(); }
        else Kx.rectRaw(ix, iy, 104, 48, 12, lin(180, 0xFF78A7FF, 0xFFB8D4FF));
        Kx.textC("Sky", ix + 52, iy + 48 - 13, 9, 800, 0xFFFFFFFF, Kx.Font.BODY);
        if (Kx.hover("pm-sky-tile", ix, iy, 104, 48)) Kx.tip(r.s("sky").equals("off") ? "Vanilla sky" : r.label("sky") + " sky in your colour", ix, iy, false);
        cy += luH + 10;
        // enchant glint
        boolean glintOn = PackMaker.recolor ? pv != null && pv.hasGlint : r.b("glint");
        int gn = pv == null ? 0 : pv.glint.size();
        int grows = Math.max(1, (int) Math.ceil(gn / (double) perRow));
        float gH = 12 + 26 + (glintOn ? grows * 54 - 6 : 20) + 12;
        Kx.glass(x, cy, w, gH, 20, Kx.grad(160, 0xB30C061C, 0xB31A0B3D));
        Kx.text("Enchant glint", x + 12, cy + 16, 13, 800, 0xFFFFFFFF);
        String gl = r.label("glintStyle") + " glint at " + Recipe.num(r.n("glintPct")) + "% brightness";
        Kx.chip(Kx.fit(gl, w - 140, 11, 700), x + w - 12 - Kx.chipW(Kx.fit(gl, w - 140, 11, 700), 11), cy + 12);
        float gy = cy + 12 + 26 + 6;
        if (glintOn && pv != null) {
            float gx = x + 12;
            for (var e : pv.glint.entrySet()) {
                if (gx + 48 > x + 12 + tilesW) { gx = x + 12; gy += 54; }
                tile(e.getValue(), LABELS.getOrDefault(e.getKey(), e.getKey()), gx, gy, 48, time);
                gx += 54;
            }
        } else if (!glintOn) Kx.text("Glint is left vanilla. Turn it on in Effects.", x + 12, gy, Kx.sz(13), 500, Kx.SUB);
        cy += gH;
        rightH = cy - start + 4;
        Kx.endScroll();

        // bottom: progress / saved card / buttons
        float by = y + h - bottomH - madeH;
        if (madeH > 0) {
            PackMaker.Made md = PackMaker.made;
            Kx.glass(x, by, w, 64, 20);
            float ow = Ui.pillW("Open folder");
            Kx.text("Saved to resourcepacks", x + 14, by + 14, 13, 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(md.text(), w - 14 - ow - 24, Kx.sz(13), 500), x + 14, by + 34, Kx.sz(13), 500, Kx.SUB);
            if (Ui.smallPill("pm-open", "Open folder", x + w - 10 - ow, by + 10, ow, 44)) PackMaker.openFolder();
            by += 64 + 10;
        }
        if (busy) {
            PackMaker.Job j = PackMaker.job;
            double pct = j == null ? 1 : j.pct;
            String pc = Math.max(1, (int) Math.round(pct * 100)) + "%";
            Kx.glass(x, by, w, bottomH, 20);
            Kx.text(Kx.fit(PackMaker.jobTitle(), w - 100, 13, 800), x + 14, by + 16, 13, 800, 0xFFFFFFFF);
            Kx.chip(pc, x + w - 14 - Kx.chipW(pc, 11), by + 12);
            Kx.rect(x + 14, by + 44, w - 28, 10, 5, 0xB31A0B3D);
            float fw = (float) ((w - 28) * Math.clamp(pct, 0, 1));
            if (fw > 1) Kx.box(x + 14, by + 44, Math.max(10, fw), 10, 5, Kx.grad(90, Kx.L1, Kx.ACC), 0, 0);
            float cw = Ui.pillW("Cancel");
            Kx.text(Kx.fit("You can keep playing. The game will not freeze.", w - 28 - cw - 10, Kx.sz(13), 500), x + 14, by + 74, Kx.sz(13), 500, Kx.SUB);
            if (Ui.smallPill("pm-cancel", "Cancel", x + w - 14 - cw, by + 58, cw, 40)) PackMaker.cancel();
        } else {
            float bw = (w - 16) / 3;
            if (Kx.pill("pm-make", "Make pack", x, by, bw, 44, Pill.PRIMARY)) PackMaker.make(false, false);
            if (Kx.pill("pm-make-on", "Make and turn on", x + bw + 8, by, bw, 44, Pill.GLASS)) PackMaker.make(true, false);
            if (Kx.pill("pm-try", "Try it", x + 2 * (bw + 8), by, bw, 44, Pill.GLASS)) PackMaker.make(true, true);
        }
    }

    /** A .pmi tile: 48 x 48, pack-colour gradient, the texture, the label at the bottom. */
    private static void tile(PmPic pic, String label, float x, float y, float s, double time) {
        int[] c1 = c1(), c2 = c2();
        Kx.rect(x - 1, y - 1, s + 2, s + 2, 13, 0x4DFFFFFF);
        Kx.rectRaw(x, y, s, s, 12, Gradient.stops(145, new int[] {a(Px.mix(c1, Px.WHITE, 0.25)), a(c1), a(Px.mix(c2, Px.BLACK, 0.45))}, new double[] {0, .55, 1}));
        if (pic != null) pic.draw(x + 8, y + 3, s - 16, s - 16, time);
        Kx.textFit(label, x + s / 2, y + s - 12, s - 4, 9, 800, 0xFFFFFFFF, true);
    }

    // ------------------------------------------------------------------ Replace <name>?

    private void askDialog(float x, float y, float w, float h) {
        PackMaker.Ask ask = PackMaker.ask;
        Kx.beginModal();
        Kx.rect(x, y, w, h, 26, 0x99080218);
        float dw = 460, pad = 24;
        List<String> tl = Kx.wrap(ask.title(), dw - 2 * pad, 20, 500);
        String sub = "A pack with this name is already in your resourcepacks folder. Replacing it can not be undone.";
        List<String> sl = Kx.wrap(sub, dw - 2 * pad, Kx.sz(14), 500);
        float dh = pad + tl.size() * 26 + 12 + sl.size() * Kx.sz(14) * 1.5f + 12 + 44 + pad;
        float dx = x + (w - dw) / 2, dy = y + (h - dh) / 2;
        Kx.glass(dx, dy, dw, dh, 26, Kx.grad(160, 0xF7401E8C, 0xFA1A0B3D));
        float ty = dy + pad;
        for (String l : tl) { Kx.head(l, dx + pad, ty, 20, 500, 0xFFFFFFFF); ty += 26; }
        ty += 12;
        for (String l : sl) { Kx.text(l, dx + pad, ty, Kx.sz(14), 500, Kx.SUB); ty += Kx.sz(14) * 1.5f; }
        ty += 12;
        float bw = (dw - 2 * pad - 8) / 2;
        boolean no = Kx.pill("pm-ask-no", "Keep the old one", dx + pad, ty, bw, 44, Pill.GLASS);
        boolean yes = Kx.pill("pm-ask-yes", "Replace", dx + pad + bw + 8, ty, bw, 44, Pill.PRIMARY);
        if (Kx.consumeKey(256)) no = true;
        if (Kx.consumeKey(257) || Kx.consumeKey(335)) yes = true;
        if (Kx.pressPending() && !(Kx.pressX() >= dx && Kx.pressY() >= dy && Kx.pressX() < dx + dw && Kx.pressY() < dy + dh)) no = true;
        Kx.endModal();
        if (no) PackMaker.ask = null;
        else if (yes) { PackMaker.ask = null; ask.yes().run(); }
    }

}
