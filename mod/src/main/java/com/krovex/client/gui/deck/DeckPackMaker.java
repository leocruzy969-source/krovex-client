package com.krovex.client.gui.deck;

import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.packmaker.PackBuilder;
import com.krovex.client.packmaker.PackMaker;
import com.krovex.client.packmaker.PackMix;
import com.krovex.client.packmaker.PmPic;
import com.krovex.client.packmaker.Px;
import com.krovex.client.packmaker.Recipe;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePackProfile;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The Pack Maker page of the new menu, drawn with the deck engine (the classic menu keeps {@code PackMakerPage}).
 * Six sections (Basics, Items, Screen, World, Sounds, Share) on the left, the live preview
 * and the Make buttons on the right. The settings and the files are {@link PackMaker}'s, shared with the classic page.
 * Preview pictures are GPU textures ({@link PmPic}), so they are queued while the deck frame is built and drawn with
 * Kx right after it ({@link #drawPictures}).
 */
final class DeckPackMaker {
    private DeckPackMaker() {}

    static final String PAGE = "Pack Maker";

    private static final float X = DeckMenuScreen.GRID_LEFT, RIGHT = DeckMenuScreen.RIGHT;
    private static final float ROW_Y = DeckMenuScreen.BODY_T + 14, ROW_H = 32;
    private static final float TOP = ROW_Y + ROW_H + 14, BOTTOM = DeckMenuScreen.FOOT_T - 8;
    private static final float RW = 400, RX = RIGHT - RW, LW = RX - 22 - X;
    private static final float PILL_H = 28, GAP = 18, TAB_GAP = 6;

    private static final String[] SECTIONS = {"Basics", "Items", "Screen", "World", "Sounds", "Share"};
    private static final String[] HINTS = {
            "Name it, pick a colour and press Make pack. Everything else is optional.",
            "Which items get your colour, and how big they look in your hand.",
            "Hotbar, crosshair, hearts, menu buttons and see-through screens.",
            "Sky, enchant glint, fire, block outline and particles.",
            "Mute a sound or swap it for your own .ogg file.",
            "Save these settings, or share them as a code."};
    private static final String[][] ITEMS = {{"Swords", "iSword", "sword"}, {"Spears", "iSpear", "spear"}, {"Mace", "iMace", "mace"},
            {"Axes", "iAxe", "axe"}, {"Pickaxes", "iPick", "pickaxe"}, {"Shovels", "iShovel", "shovel"}, {"Hoes", "iHoe", "hoe"},
            {"Armor icons", "iArmor", "helmet"}, {"Worn armor", "iWorn", "chestplate"}, {"Totem", "iTotem", "totem"},
            {"Ender pearl", "iPearl", "pearl"}, {"Golden apples", "iApple", "apple"}, {"Steak", "iSteak", "steak"},
            {"Bow", "iBow", "bow"}, {"Crossbow", "iCrossbow", "crossbow"}, {"Trident", "iTrident", "trident"},
            {"Arrows", "iArrow", "arrow"}, {"Elytra", "iElytra", "elytra"}, {"End crystal", "iCrystal", "crystal"},
            {"Wind charge, snowball", "iProj", "charge"}, {"Shield", "iShield", "shield"}, {"Rod, shears, flint", "iUtil", "rod"}};
    private static final Map<String, String> LABELS = Map.ofEntries(Map.entry("sword", "Sword"), Map.entry("spear", "Spear"),
            Map.entry("mace", "Mace"), Map.entry("axe", "Axe"), Map.entry("pickaxe", "Pickaxe"), Map.entry("bow", "Bow"),
            Map.entry("trident", "Trident"), Map.entry("helmet", "Helmet"), Map.entry("chestplate", "Chest"), Map.entry("totem", "Totem"),
            Map.entry("pearl", "Pearl"), Map.entry("apple", "Apple"), Map.entry("steak", "Steak"), Map.entry("shield", "Shield"),
            Map.entry("rod", "Rod"), Map.entry("crossbow", "Crossbow"), Map.entry("elytra", "Elytra"), Map.entry("crystal", "Crystal"),
            Map.entry("charge", "Charge"), Map.entry(PackMix.Part.ANCHOR.label, "Anchor"), Map.entry(PackMix.Part.HOTBAR.label, "Hotbar"),
            Map.entry(PackMix.Part.INVENTORY.label, "Screen"), Map.entry(PackMix.Part.CROSSHAIR.label, "Cross"), Map.entry(PackMix.Part.PARTICLES.label, "Hits"));

    private static int section;
    /** Eased scroll of the left column (controls) and the right column (preview); wheel / bar drag set the target. */
    private static final DeckAnim.Smooth SCROLL = new DeckAnim.Smooth(0), R_SCROLL = new DeckAnim.Smooth(0);
    private static final float SCROLL_MS = 260, WHEEL_STEP = 64;
    private static float scroll, maxScroll, rScroll, rMax;    // scroll / rScroll = the eased values drawn this frame
    private static float barGrab;                              // where the scroll bar thumb was grabbed (design px from its top)
    private static String focus;                 // the text box being typed in, or null
    private static final java.util.HashMap<String, String> HEX = new java.util.HashMap<>();
    private static List<ResourcePackProfile> packs = List.of();
    private static boolean scanned;
    private static String question;              // the deck question window (title), or null
    private static String questionText, questionYes;
    private static Runnable questionRun;

    /** A preview picture to draw after the deck frame: physical rect and physical clip. */
    private record Pic(PmPic pic, float x, float y, float w, float h, float cx, float cy, float cw, float ch) {}
    private static final List<Pic> PICS = new ArrayList<>();

    static void reset() {
        focus = null;
        question = null;
        closePicker();
        scanned = false;
        PICS.clear();
        if (DeckState.draggingId != null && DeckState.draggingId.startsWith("pm:")) DeckState.draggingId = null;
    }

    /** Forget what the page itself keeps about the old settings (typed hex text, remembered hues, drags, scroll). */
    private static void forgetUi() {
        focus = null;
        HEX.clear();
        HUE.clear();
        if (DeckState.draggingId != null && DeckState.draggingId.startsWith("pm:")) DeckState.draggingId = null;
    }

    /** Reset to default: a fresh Recipe in PackMaker, and the page shown as on a first open (Basics, top). */
    private static void resetAll() {
        PackMaker.reset();
        forgetUi();
        section = 0;
        SCROLL.snap(0);
        R_SCROLL.snap(0);
        scroll = rScroll = 0;
        scanned = false;
        Kx.toast("Reset to default");
    }

    /** True while keys belong to this page. */
    static boolean busy() { return focus != null || question != null || picking || PackMaker.ask != null; }

    // ------------------------------------------------------------------ drawing

    static void draw() {
        PICS.clear();
        if (!scanned) { scanned = true; scanPacks(); if (PackMaker.mix) PackMaker.scanMix(); }
        PackMaker.tickPreview();
        dragTick();

        // section tabs + reset, all inside the left column's width: the tabs give up padding before they could reach
        // the reset button, and the reset button drops to a short label when the long one does not leave room
        float textSum = 0;
        for (String s : SECTIONS) textSum += DeckType.width(Style.BUTTON, s);
        float gaps = TAB_GAP * (SECTIONS.length - 1);
        String rs = "Reset to default";
        float rw = DeckType.width(Style.BUTTON, rs) + 32;
        float pad = (LW - rw - 14 - textSum - gaps) / SECTIONS.length;
        if (pad < 18) {
            rs = "Reset";
            rw = DeckType.width(Style.BUTTON, rs) + 32;
            pad = (LW - rw - 14 - textSum - gaps) / SECTIONS.length;
        }
        pad = Math.clamp(pad, 8, 30);
        float tx = X;
        for (int i = 0; i < SECTIONS.length; i++) {
            final int k = i;
            tx = tab("pm:tab:" + i, SECTIONS[i], tx, ROW_Y, pad, i == section, () -> {
                if (section != k) { SCROLL.snap(0); scroll = 0; }
                section = k;
                focus = null;
            }) + TAB_GAP;
        }
        button("pm:reset", rs, Math.max(tx + 8, X + LW - rw), ROW_Y, ROW_H, () -> ask("Reset the Pack Maker?",
                "Every Pack Maker setting goes back to default. Packs you already made are not touched.", "Reset",
                DeckPackMaker::resetAll));

        // left: the section's controls (scrolls smoothly toward SCROLL's target)
        dragBar("pm:bar:l", SCROLL);
        scroll = SCROLL.step(SCROLL_MS);
        DeckGfx.clip(X - 8, TOP, LW + 16, BOTTOM - TOP);
        DeckHits.pushClip(X - 8, TOP, LW + 16, BOTTOM - TOP);
        float end;
        try {
            float y = TOP - scroll;
            String hint = section == 0 && PackMaker.mix ? "Name it, pick where each part comes from and press Make pack." : HINTS[section];
            for (String l : DeckType.wrap(Style.DESC, hint, LW)) { DeckType.draw(Style.DESC, l, X, y + 9, DeckTheme.TEXT_2); y += 20; }
            y += 12;
            if (PackMaker.recolor && section >= 1 && section <= 4)
                y = note("You are recoloring a pack. These settings only change packs made with New pack (Basics).", y) + 10;
            if (PackMaker.mix && section >= 1)
                y = note(section == 5 ? "A mix has no share code and can't be uploaded: it contains other people's work. Codes only hold New pack settings."
                        : "You are mixing packs. These settings only change packs made with New pack (Basics).", y) + 10;
            end = switch (section) {
                case 0 -> basics(y);
                case 1 -> items(y);
                case 2 -> screen(y);
                case 3 -> world(y);
                case 4 -> sounds(y);
                default -> share(y);
            };
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        maxScroll = Math.max(0, end + scroll + 16 - BOTTOM);
        SCROLL.target = Math.clamp(SCROLL.target, 0, maxScroll);
        if (maxScroll > 0) scrollBar("pm:bar:l", X + LW + 6, TOP, BOTTOM - TOP, SCROLL, scroll, maxScroll);

        right();
        if (PackMaker.ask != null) replaceWindow();
        else if (question != null) questionWindow();
        else if (picking) pickerWindow();
    }

    // ------------------------------------------------------------------ sections

    private static Recipe r() { return PackMaker.r; }

    private static float basics(float y) {
        Recipe r = r();
        y = head("Name", y);
        y = field("name", "Name your pack", X, y, LW) + GAP;
        if (!PackMaker.mix) {
            y = head("Colour", y);
            y = colours(y) + GAP;
        }
        y = head("Start from", y);
        y = pills("pm:base", new String[][] {{"new", "New pack"}, {"recolor", "Recolor a pack I have"}, {"mix", "Mix my packs"}}, PackMaker.start(),
                v -> { PackMaker.start(v); if (PackMaker.recolor) scanPacks(); }, y);
        if (PackMaker.mix) {
            y = mix(y + 8) + GAP;
            y = cover(y);
            y = head("Description", y);
            return field("desc", "Shown in the resource pack list, above the packs it came from", X, y, LW);
        }
        if (PackMaker.recolor) {
            y = note("Every texture in that pack's colour is shifted to your colour. Grey packs work too.", y + 8);
            if (packs.isEmpty()) y = note("Your resourcepacks folder has no packs yet. Put a pack there, then come back.", y + 4);
            y += 8;
            for (ResourcePackProfile p : packs) y = packRow(p, y) + 6;
            return totemSkin(y + 8) + GAP;
        }
        y += GAP;
        y = head("Pack type", y);
        y = choice("type", y) + GAP;
        y = toggle("animated", "Animated", "Light flows through the items.", y);
        if (r.b("animated")) {
            y += 8;
            y = choice("animStyle", y) + 6;
            y = choice("animSpeed", y);
        }
        y += GAP;
        y = cover(y);
        y = head("Description", y);
        y = field("desc", "Shown in the resource pack list", X, y, LW) + GAP;
        y = head("Minecraft version", y);
        y = choice("ver", y);
        return y;
    }

    private static float cover(float y) {
        y = head("Cover picture", y);
        y = choice("coverStyle", y) + 8;
        boolean has = PackMaker.logo != null;
        return actionRow("pm:logo", "Your own logo", has ? "Added. It replaces the cover." : "Any picture, cropped to a square.",
                has ? "Remove" : "Choose picture", y, () -> { if (PackMaker.logo != null) PackMaker.clearLogo(); else chooseLogo(); }) + GAP;
    }

    // ------------------------------------------------------------------ mix

    /** One card per part: its picture, and the pack it comes from. A click opens the list of packs that have it. */
    private static float mix(float y) {
        y = note("Pick a pack for each part. Default keeps Minecraft's own look. A mix is for your own use: it contains other people's work, so it has no share code.", y) + 8;
        List<PackMix.Pack> all = PackMaker.mixPacks;
        if (all.isEmpty()) {
            return note(PackMaker.lookingAtPacks() ? "Looking through your packs..." : "Your resourcepacks folder has no packs yet. Put some there, then come back.", y);
        }
        float bx = button("pm:mix:all", "Take everything from one pack", X, y, 30, () -> openPicker(null)) + 8;
        if (!PackMaker.mixParts.isEmpty()) button("pm:mix:none", "All to Default", bx, y, 30, PackMaker.mixParts::clear);
        y += 30 + 12;
        float cw = (LW - 10) / 2, ch = 52;
        PackMix.Part[] parts = PackMix.Part.values();
        for (int i = 0; i < parts.length; i++) mixCard(parts[i], X + i % 2 * (cw + 10), y + i / 2 * (ch + 8), cw, ch);
        return totemSkin(y + (parts.length + 1) / 2 * (ch + 8) + 4);
    }

    /** "Totem: my skin", in every way of making a pack. */
    private static float totemSkin(float y) {
        y = toggle("totemSkin", "Totem: my skin", PackMaker.mix ? "Your totem is a small figure of you, instead of the one picked above."
                : "Your totem is a small figure of you.", y);
        if (!r().b("totemSkin")) return y;
        return note(PackMaker.skin() == null ? "Your own skin is not loaded (offline account, or still loading), so the totem stays as it is without this."
                : "Made from the skin you wear now. The skin is only in the pack file, never in a share code.", y + 6);
    }

    private static void mixCard(PackMix.Part part, float x, float y, float w, float h) {
        boolean me = part == PackMix.Part.TOTEM && r().b("totemSkin") && PackMaker.skin() != null;
        Path from = me ? null : PackMaker.mixParts.get(part);
        boolean any = PackMaker.mixPacks.stream().anyMatch(p -> p.parts().contains(part));
        String id = "pm:mix:" + part;
        boolean over = any && DeckHits.isTop(id);
        if (from != null) DeckFx.activePill(x, y, w, h, 12);
        else DeckGfx.box(x, y, w, h, 12, DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .06 : .025)), DeckTheme.LINE, 0);
        PackMaker.Preview pv = PackMaker.preview;
        PmPic pic = pv == null ? null : from != null ? pv.parts.get(part) : pv.items.get(part.lineup);
        thumb(pic, part, x + 8, y + 8, X - 8, TOP, LW + 16, BOTTOM - TOP);
        String sub = me ? "Your skin" : from != null ? PackMix.nameOf(from) : any ? "Default" : "None of your packs has this";
        DeckType.draw(Style.NAME, DeckPauseKit.fit(Style.NAME, part.label, w - 84), x + 54, y + 17, any ? DeckTheme.TEXT : DeckTheme.MUTED);
        DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, sub, w - 84), x + 54, y + 36, from != null ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        if (!any) return;
        DeckGfx.icon("M9 6l6 6-6 6", x + w - 26, y + h / 2 - 7, 14, 2f, over || from != null ? DeckTheme.TEXT : DeckTheme.MUTED);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, () -> openPicker(part));
    }

    /** Drawn where a part has no picture (sounds, or Default). */
    private static String partIcon(PackMix.Part part) {
        return switch (part) {
            case SHIELD -> "M12 3l7 3v5c0 5-3 8-7 10-4-2-7-5-7-10V6l7-3Z";
            case ANCHOR -> DeckIcons.BOX;
            case POTIONS -> DeckIcons.POTIONS;
            case HOTBAR -> DeckIcons.HOTBAR;
            case INVENTORY -> DeckIcons.GRID;
            case CROSSHAIR -> DeckIcons.CROSSHAIR;
            case FIRE -> "M12 3c1 4 5 5 5 10a5 5 0 0 1-10 0c0-2 1-3 2-4 0 2 1 3 2 3 1-3 0-6 1-9Z";
            case SKY -> "M7 18h10a4 4 0 0 0 .5-8A6 6 0 0 0 6 9a4.5 4.5 0 0 0 1 9Z";
            case PARTICLES -> DeckIcons.DOTS;
            case SOUNDS -> "M4 9v6h4l5 4V5L8 9H4ZM16 9a4 4 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11";
            default -> DeckIcons.HELD;
        };
    }

    /** A 36 x 36 picture box; the picture keeps its shape. */
    private static void thumb(PmPic pic, PackMix.Part part, float x, float y, float cx, float cy, float cw, float ch) {
        DeckGfx.box(x, y, 36, 36, 9, DeckControls.solid(DeckTheme.a(0x000000, .28)), DeckTheme.LINE, 0);
        if (pic != null) queueFit(pic, x + 4, y + 4, 28, cx, cy, cw, ch);
        else DeckGfx.icon(partIcon(part), x + 9, y + 9, 18, 1.7f, DeckTheme.MUTED);
    }

    private static boolean picking;
    private static PackMix.Part pickPart;            // null = everything from one pack
    private static String pickQuery = "";
    private static final DeckAnim.Smooth P_SCROLL = new DeckAnim.Smooth(0);
    private static float pScroll, pMax;

    private static void openPicker(PackMix.Part part) {
        picking = true;
        pickPart = part;
        pickQuery = "";
        P_SCROLL.snap(0);
        focus = null;
    }

    private static void closePicker() {
        if (!picking) return;
        picking = false;
        focus = null;
        PackMaker.freeSamples();
    }

    /** The list of packs that have the part, with a picture each. */
    private static void pickerWindow() {
        PICS.clear();                                  // pictures are drawn last: only the window's own now
        PackMix.Part part = pickPart;
        List<PackMix.Pack> have = PackMaker.mixPacks.stream().filter(p -> part == null || p.parts().contains(part))
                .sorted(java.util.Comparator.comparingInt((PackMix.Pack p) -> part == null ? -p.parts().size() : 0)).toList();
        String q = pickQuery.strip().toLowerCase(java.util.Locale.ROOT);
        List<PackMix.Pack> shown = q.isEmpty() ? have : have.stream().filter(p -> p.name().toLowerCase(java.util.Locale.ROOT).contains(q)).toList();
        float[] win = DeckGfx.window();
        DeckGfx.rect(win[0], win[1], win[2], win[3], DeckTheme.a(DeckTheme.BG, .72));
        DeckHits.add("pm:dim", win[0], win[1], win[2], win[3], Cursor.ARROW, DeckPackMaker::closePicker);
        float w = 560, h = Math.min(600, win[3] - 60), x = win[0] + (win[2] - w) / 2, y = win[1] + (win[3] - h) / 2, ix = x + 24, iw = w - 48;
        DeckPauseKit.panel(x, y, w, h);
        DeckHits.add("pm:win", x, y, w, h, Cursor.ARROW, null);
        DeckType.draw(Style.PV_TITLE, part == null ? "Everything from one pack" : part.label, ix, y + 34, DeckTheme.TEXT);
        String sub = part == null ? "Sets every part the pack has. You can change single parts after that."
                : (part.hint.isEmpty() ? "" : part.hint + " \u00b7 ") + (have.size() == 1 ? "1 pack has it" : have.size() + " packs have it");
        DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, sub, iw - 40), ix, y + 57, DeckTheme.TEXT_2);
        DeckPauseKit.iconButton("pm:pick:close", "M6 6l12 12M18 6 6 18", x + w - 52, y + 18, 30, false, 14, 2f, DeckPackMaker::closePicker);
        field("pick", "Search your packs", ix, y + 76, iw);
        float ly = y + 124, lh = h - 124 - 20, rh = 52, step = rh + 6;
        dragBar("pm:bar:p", P_SCROLL);
        pScroll = P_SCROLL.step(SCROLL_MS);
        DeckGfx.clip(ix, ly, iw, lh);
        DeckHits.pushClip(ix, ly, iw, lh);
        float ry = ly - pScroll;
        try {
            if (part != null && q.isEmpty()) {
                pickRow("pm:pick:default", null, part, "Default", "Minecraft's own look", !PackMaker.mixParts.containsKey(part), ix, ry, iw - 12, rh, ly, lh,
                        () -> { PackMaker.mixParts.remove(part); if (part == PackMix.Part.TOTEM) r().set("totemSkin", false); closePicker(); });
                ry += step;
            }
            for (PackMix.Pack p : shown) {
                if (ry + rh > ly && ry < ly + lh) {
                    PackMix.Part first = part != null ? part : p.parts().iterator().next();
                    PmPic pic = PackMaker.sample(p.path(), first);
                    boolean on = part != null ? p.path().equals(PackMaker.mixParts.get(part))
                            : PackMaker.mixParts.keySet().containsAll(p.parts()) && p.parts().stream().allMatch(k -> p.path().equals(PackMaker.mixParts.get(k)));
                    pickRow("pm:pick:" + p.path(), pic, first, p.name(), p.parts().size() == 1 ? part == null ? "Only has: " + first.label : "Only has this part" : "Has " + p.parts().size() + " of " + PackMix.Part.values().length + " parts",
                            on, ix, ry, iw - 12, rh, ly, lh, () -> {
                                if (part != null) PackMaker.mixParts.put(part, p.path());
                                else for (PackMix.Part k : p.parts()) PackMaker.mixParts.put(k, p.path());
                                if (part == PackMix.Part.TOTEM) r().set("totemSkin", false);     // a picked totem is the one you want
                                closePicker();
                            });
                }
                ry += step;
            }
            if (shown.isEmpty()) DeckType.draw(Style.DESC, "No pack with that name.", ix, ry + 12, DeckTheme.MUTED);
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        pMax = Math.max(0, ry + pScroll - 6 - ly - lh);
        P_SCROLL.target = Math.clamp(P_SCROLL.target, 0, pMax);
        if (pMax > 0) scrollBar("pm:bar:p", ix + iw - 2, ly, lh, P_SCROLL, pScroll, pMax);
    }

    private static void pickRow(String id, PmPic pic, PackMix.Part part, String name, String sub, boolean on, float x, float y, float w, float h, float cy, float ch, Runnable press) {
        boolean over = DeckHits.isTop(id);
        if (on) DeckFx.activePill(x, y, w, h, 12);
        else DeckGfx.box(x, y, w, h, 12, DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .07 : .025)), over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .5) : DeckTheme.LINE, 0);
        thumb(pic, part, x + 8, y + 8, x, cy, w, ch);
        DeckType.draw(Style.NAME, DeckPauseKit.fit(Style.NAME, name, w - 130), x + 54, y + 17, DeckTheme.TEXT);
        DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, sub, w - 130), x + 54, y + 36, DeckTheme.TEXT_2);
        DeckType.drawRight(Style.LABEL, on ? "Picked" : "Pick", x + w - 16, y + h / 2, on ? DeckTheme.TEXT : DeckTheme.MUTED);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, press);
    }

    private static float items(float y) {
        Recipe r = r();
        y = head("Items in your colour", y);
        float cw = (LW - 16) / 3, ch = 40;
        PackMaker.Preview pv = PackMaker.preview;
        for (int i = 0; i < ITEMS.length; i++) {
            float cx = X + (i % 3) * (cw + 8), cy = y + (i / 3) * (ch + 8);
            String key = ITEMS[i][1], id = "pm:item:" + key;
            boolean on = r.b(key), over = DeckHits.isTop(id);
            if (on) DeckFx.activePill(cx, cy, cw, ch, 12);
            else DeckGfx.box(cx, cy, cw, ch, 12, DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .06 : .02)), DeckTheme.LINE, 0);
            PmPic pic = pv == null ? null : pv.items.get(ITEMS[i][2]);
            float lx = cx + 12;
            if (pic != null && on) { queue(pic, cx + 9, cy + 8, 24, 24); lx = cx + 40; }
            else { DeckGfx.box(cx + 12, cy + 14, 12, 12, 6, on ? DeckControls.solid(DeckTheme.palette().accentArgb()) : null, DeckTheme.LINE_2, 0); lx = cx + 32; }
            DeckType.draw(Style.LABEL, DeckPauseKit.fit(Style.LABEL, ITEMS[i][0], cx + cw - 10 - lx), lx, cy + ch / 2, on ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckHits.add(id, cx, cy, cw, ch, Cursor.HAND, () -> r().set(key, !r().b(key)));
        }
        y += ((ITEMS.length + 2) / 3) * (ch + 8) - 8;
        float bx = X;
        y += 10;
        bx = button("pm:all", "All on", bx, y, 28, () -> { for (String[] it : ITEMS) r().set(it[1], true); }) + 8;
        button("pm:none", "All off", bx, y, 28, () -> { for (String[] it : ITEMS) r().set(it[1], false); });
        y += 28 + 12;
        y = totemSkin(y) + GAP;
        y = head("Materials", y);
        y = choice("mats", y) + GAP;
        y = head("Handles", y);
        y = choice("handle", y) + GAP;
        y = head("Item outline", y);
        y = choice("edge", y) + GAP;
        y = head("Armor trims", y);
        y = choice("trims", y) + GAP;
        y = slider("hint", "Keep original colour", 0, 50, 5, "%", y) + GAP;
        y = head("Held size", y);
        y = slider("fp", "First person", 35, 100, 1, "%", y) + 8;
        y = slider("tp", "Third person", 35, 100, 1, "%", y);
        y = note("100% is the normal size. Swords, tools, the mace, spears, pearls, totems and food.", y + 6);
        return y;
    }

    private static float screen(float y) {
        y = head("Hotbar", y);
        y = choice("hotbar", y) + 6;
        y = choice("outline", y) + GAP;
        y = head("Selected slot", y);
        y = choice("sel", y) + GAP;
        y = head("Crosshair", y);
        y = choice("cross", y) + GAP;
        y = head("Text colour", y);
        y = choice("textTint", y);
        y = note("Colours Minecraft's own font: chat, names and item names. Coloured text from servers gets mixed with it.", y + 6) + GAP;
        y = head("Menu buttons", y);
        y = choice("buttons", y) + GAP;
        y = head("Bars in your colour", y);
        y = toggle("hearts", "Hearts", null, y) + 6;
        y = toggle("xp", "XP bar", null, y) + 6;
        y = toggle("armorBar", "Armor bar", null, y) + 6;
        y = toggle("foodBar", "Hunger bar", null, y) + GAP;
        y = head("See-through screens", y);
        y = toggle("inv", "Inventory", "Clear, with slot outlines", y) + 6;
        y = toggle("chest", "Chests", "Chests, barrels and the ender chest", y) + 6;
        y = toggle("stations", "Workstations", "Crafting table, furnaces, anvil, shulker box, hopper", y) + GAP;
        y = head("Clear overlays", y);
        y = toggle("pumpkin", "Pumpkin", "No pumpkin blur when you wear one", y) + 6;
        y = toggle("clearView", "Vignette, water and snow", "No dark screen edges, underwater tint or powder snow frost", y) + GAP;
        y = head("Title screen text", y);
        y = field("splash", "Your own yellow title screen text (optional)", X, y, LW);
        return y;
    }

    private static float world(float y) {
        Recipe r = r();
        y = head("Sky", y);
        y = choice("sky", y);
        if (!r.s("sky").equals("off")) {
            y = choice("skyRes", y + 6) + 6;
            y = choice("skyMove", y);
            y = note("Needs a sky mod such as Skyboxify, or OptiFine.", y + 6);
        }
        y += GAP;
        y = head("Enchant glint", y);
        y = toggle("glint", "Glint in your colour", "Armor and items", y);
        if (r.b("glint")) {
            y = choice("glintStyle", y + 8) + 8;
            y = slider("glintPct", "Glint brightness", 60, 200, 5, "%", y);
        }
        y += GAP;
        y = head("Fire", y);
        y = choice("fire", y) + GAP;
        y = head("Bedwars blocks", y);
        y = choice("bedwars", y);
        y = note("Wool, terracotta, end stone and glass. Clean keeps every team colour, an edge adds your colour around them.", y + 6) + GAP;
        y = head("Block outline", y);
        y = choice("blockLine", y);
        if (!r.s("ver").equals("75")) y = note("Only on 1.21.11. Not added for a version range.", y + 6);
        else if (!r.s("blockLine").equals("off")) y = slider("lineW", "Thickness", 1, 4, .5f, "x", y + 8);
        y += GAP;
        y = head("More", y);
        y = toggle("particles", "Hit particles in your colour", null, y) + 6;
        y = toggle("rain", "Hide rain", null, y);
        return y;
    }

    private static float sounds(float y) {
        for (String[] q : PackBuilder.SOUNDS) {
            String k = q[0];
            Path f = PackMaker.soundFiles.get(k);
            y = head(q[1], y);
            y = pills("pm:snd:" + k, Recipe.CHOICES.get("snd_" + k), r().s("snd_" + k), v -> {
                if (v.equals("file")) chooseSound(k); else r().set("snd_" + k, v);
            }, y);
            if (r().s("snd_" + k).equals("file"))
                y = note(f != null ? f.getFileName().toString() : "No file chosen yet: this sound stays vanilla.", y + 4);
            y += 14;
        }
        return note("Your own sound must be an .ogg file. Sound files are not kept in recipes.", y);
    }

    private static float share(float y) {
        y = head("Save these settings", y);
        float bx = X;
        bx = button("pm:savehere", "Save on this PC", bx, y, 32, PackMaker::saveHere) + 8;
        bx = button("pm:copy", "Copy code", bx, y, 32, () -> {
            String code = r().encode();
            PackMaker.code = code;
            MinecraftClient.getInstance().keyboard.setClipboard(code);
            Kx.toast("Recipe code copied");
        }) + 8;
        bx = button("pm:savefile", "Save file", bx, y, 32, DeckPackMaker::saveRecipeFile) + 8;
        button("pm:openfile", "Open file", bx, y, 32, DeckPackMaker::openRecipeFile);
        y += 32 + GAP;
        y = head("Paste a code", y);
        y = field("code", "Codes start with PM1:", X, y, LW - 92);
        button("pm:load", "Load", X + LW - 84, y - 36, 36, DeckPackMaker::loadCode);
        y = note("Send your code to a friend, or load it on another PC.", y + 6) + GAP;
        List<PackMaker.Saved> saved = PackMaker.saved();
        if (!saved.isEmpty()) {
            y = head("Saved on this PC", y);
            for (PackMaker.Saved s : saved) {
                DeckGfx.box(X, y, LW, 44, 12, DeckControls.solid(DeckTheme.INPUT_BG), DeckTheme.LINE_2, 0);
                DeckType.draw(Style.NAV, DeckPauseKit.fit(Style.NAV, s.name(), LW - 200), X + 14, y + 22, DeckTheme.TEXT);
                String delId = "pm:sv:del:" + s.file();
                DeckPauseKit.iconButton(delId, "M5 7h14M10 7V5h4v2M8 7l1 12h6l1-12", X + LW - 40, y + 7, 30, false, 15, 1.8f,
                        () -> ask("Delete " + s.name() + "?", "Only the saved settings are removed. Packs you made stay.", "Delete", () -> {
                            try { Files.deleteIfExists(s.file()); } catch (Exception ignored) { }
                        }));
                button("pm:sv:load:" + s.file(), "Load", X + LW - 112, y + 7, 30, () -> {
                    Kx.toast(PackMaker.load(s.file()) ? "Recipe loaded" : "That file is not a Pack Maker recipe.");
                    forgetUi();
                });
                y += 44 + 6;
            }
            y += GAP - 6;
        }
        return y;
    }

    // ------------------------------------------------------------------ controls

    private static float head(String text, float y) {
        DeckType.draw(Style.EYEBROW, text.toUpperCase(java.util.Locale.ROOT), X, y + 8, DeckTheme.MUTED);
        return y + 24;
    }

    private static float note(String s, float y) {
        for (String l : DeckType.wrap(Style.DESC, s, LW)) { DeckType.draw(Style.DESC, l, X, y + 10, DeckTheme.MUTED); y += 20; }
        return y;
    }

    private static float choice(String key, float y) {
        String cur = Recipe.DEF.get(key) instanceof Number ? Long.toString(Math.round(r().n(key))) : r().s(key);
        return pills("pm:c:" + key, Recipe.CHOICES.get(key), cur, v -> r().choose(key, v), y);
    }

    /** A row of choice pills (wraps); returns the y below it. */
    private static float pills(String idp, String[][] opts, String cur, Consumer<String> pick, float y) {
        float px = X;
        for (String[] o : opts) {
            float w = DeckType.width(Style.LABEL, o[1]) + 26;
            if (px + w > X + LW && px > X) { px = X; y += PILL_H + 6; }
            boolean active = o[0].equals(cur);
            String id = idp + ":" + o[0];
            boolean over = DeckHits.isTop(id);
            if (active) DeckFx.activePill(px, y, w, PILL_H, DeckTheme.pill(PILL_H));
            else DeckGfx.box(px, y, w, PILL_H, DeckTheme.pill(PILL_H), DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .07 : .02)),
                    over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .5) : DeckTheme.LINE, 0);
            DeckType.drawCentre(Style.LABEL, o[1], px + w / 2, y + PILL_H / 2, active || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
            DeckHits.add(id, px, y, w, PILL_H, Cursor.HAND, () -> pick.accept(o[0]));
            px += w + 6;
        }
        return y + PILL_H;
    }

    private static float toggle(String key, String label, String sub, float y) {
        float h = sub == null ? 44 : 54;
        String id = "pm:t:" + key;
        boolean on = r().b(key), over = DeckHits.isTop(id);
        DeckGfx.box(X, y, LW, h, 12, DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .05 : .025)), DeckTheme.LINE, 0);
        if (sub == null) DeckType.draw(Style.NAME, label, X + 16, y + h / 2, DeckTheme.TEXT);
        else {
            DeckType.draw(Style.NAME, label, X + 16, y + 18, DeckTheme.TEXT);
            DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, sub, LW - 90), X + 16, y + 37, DeckTheme.TEXT_2);
        }
        DeckControls.toggle(X + LW - 56, y + (h - 24) / 2, DeckAnim.smooth(id + ":a", on ? 1 : 0).to(on ? 1 : 0, 160));
        DeckHits.add(id, X, y, LW, h, Cursor.HAND, () -> r().set(key, !r().b(key)));
        return y + h;
    }

    private static float slider(String key, String label, float min, float max, float step, String unit, float y) {
        float h = 56, tx = X + 16, tw = LW - 32, ty = y + 34;
        String id = "pm:s:" + key;
        DeckGfx.box(X, y, LW, h, 12, DeckControls.solid(DeckTheme.a(0xFFFFFF, .025)), DeckTheme.LINE, 0);
        DeckType.draw(Style.NAME, label, X + 16, y + 17, DeckTheme.TEXT);
        DeckType.drawRight(Style.VALUE, Recipe.num(r().n(key)) + unit, X + LW - 16, y + 17, DeckTheme.TEXT);
        if (id.equals(DeckState.draggingId)) {
            float f = Math.clamp((DeckGfx.mouseX() - DeckGfx.offsetX() - tx) / tw, 0, 1);
            double v = Math.round((min + f * (max - min)) / step) * (double) step;
            if (Math.abs(v - r().n(key)) > 1e-9) r().set(key, Math.clamp(v, min, max));
        }
        float frac = (float) Math.clamp((r().n(key) - min) / (max - min), 0, 1);
        DeckGfx.box(tx, ty + 4.5f, tw, 7, DeckTheme.R_SLIDER, DeckFx.sliderTrack(), DeckTheme.SLIDER_BORDER, 0);
        float kx = tx + tw * frac;
        if (kx - tx > 1) {
            DeckGfx.clip(tx, ty, kx - tx, 16);
            DeckGfx.box(tx, ty + 4.5f, tw, 7, DeckTheme.R_SLIDER, DeckControls.solid(DeckTheme.palette().accentArgb()), 0, 0);
            DeckGfx.unclip();
        }
        float kr = id.equals(DeckState.draggingId) ? DeckTheme.R_THUMB_DRAG : DeckTheme.R_THUMB;
        DeckGfx.box(kx - kr, ty + 8 - kr, 2 * kr, 2 * kr, kr, DeckControls.solid(DeckTheme.palette().accentArgb()), 0, 0);
        DeckHits.add(id, X, ty - 6, LW, 28, Cursor.HAND, () -> DeckState.draggingId = id);
        return y + h;
    }

    private static float actionRow(String id, String label, String sub, String action, float y, Runnable run) {
        float h = 54;
        DeckGfx.box(X, y, LW, h, 12, DeckControls.solid(DeckTheme.a(0xFFFFFF, .025)), DeckTheme.LINE, 0);
        DeckType.draw(Style.NAME, label, X + 16, y + 18, DeckTheme.TEXT);
        DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, sub, LW - 200), X + 16, y + 37, DeckTheme.TEXT_2);
        float bw = DeckType.width(Style.BUTTON, action) + 32;
        button(id, action, X + LW - 12 - bw, y + 11, 32, run);
        return y + h;
    }

    private static float packRow(ResourcePackProfile p, float y) {
        Path path = PackMaker.packDir().resolve(p.getId().substring(5));
        boolean picked = path.equals(PackMaker.pick);
        String id = "pm:pack:" + p.getId();
        boolean over = DeckHits.isTop(id);
        float h = 50;
        if (picked) DeckFx.activePill(X, y, LW, h, 12);
        else DeckGfx.box(X, y, LW, h, 12, DeckControls.solid(DeckTheme.a(0xFFFFFF, over ? .06 : .025)), DeckTheme.LINE, 0);
        DeckType.draw(Style.NAME, DeckPauseKit.fit(Style.NAME, p.getDisplayName().getString(), LW - 140), X + 16, y + 17, DeckTheme.TEXT);
        DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, p.getDescription().getString(), LW - 140), X + 16, y + 35, DeckTheme.TEXT_2);
        DeckType.drawRight(Style.LABEL, picked ? "Picked" : "Pick", X + LW - 16, y + h / 2, picked ? DeckTheme.TEXT : DeckTheme.MUTED);
        DeckHits.add(id, X, y, LW, h, Cursor.HAND, () -> PackMaker.pick = path);
        return y + h;
    }

    private static float colours(float y) {
        Recipe r = r();
        float sx = X;
        for (int i = 0; i < Recipe.PRESETS.size(); i++) {
            Recipe.Preset p = Recipe.PRESETS.get(i);
            if (sx + 30 > X + LW) { sx = X; y += 38; }
            String id = "pm:sw:" + i;
            boolean on = r.s("c1").equalsIgnoreCase(p.c1()) && p.two() == r.b("two") && (!p.two() || r.s("c2").equalsIgnoreCase(p.c2()));
            if (on) {
                DeckGfx.box(sx - 3.5f, y - 3.5f, 37, 37, 18.5f, DeckFx.ringOuter(), 0, 0);
                DeckGfx.box(sx - 2, y - 2, 34, 34, 17, DeckFx.ringInner(), 0, 0);
            }
            DeckGfx.box(sx, y, 30, 30, 15, swatch(p.c1(), p.c2()), DeckTheme.LINE_2, 0);
            DeckHits.add(id, sx, y, 30, 30, Cursor.HAND, () -> {
                r().set("c1", p.c1());
                if (p.c2() != null) r().set("c2", p.c2());
                r().set("two", p.two());
                forgetUi();
            });
            sx += 38;
        }
        y += 30 + 14;
        float half = (LW - 14) / 2;
        float py = y;
        y = picker("c1", "Main colour", X, py, half);
        picker("c2", r.b("two") ? "Second colour" : "Second colour (turns on two-tone)", X + half + 14, py, half);
        y += 8;
        return toggle("two", "Two-tone", "Items fade from the main colour into the second one", y);
    }

    /** Hue bar + shade bar + hex box; returns the y below it. Dragging Second turns two-tone on. */
    private static float picker(String key, String label, float x, float y, float w) {
        Recipe r = r();
        DeckType.draw(Style.LABEL, label, x, y + 8, DeckTheme.TEXT_2);
        int rgb = Px.argb(Px.hexToRgb(r.s(key))) & 0xFFFFFF;
        float[] hsv = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        float by = y + 20, bh = 14;
        String hueId = "pm:hue:" + key, shadeId = "pm:shade:" + key;
        DeckGfx.image("pm:huebar", x, by, w, bh, 0xFFFFFFFF, false, (ww, hh) -> {
            int[] px = new int[ww * hh];
            for (int i = 0; i < ww; i++) { int c = 0xFF000000 | java.awt.Color.HSBtoRGB(i / (float) Math.max(1, ww - 1), 1, 1); for (int j = 0; j < hh; j++) px[j * ww + i] = c; }
            return px;
        });
        float hue = hueOf(key, hsv);
        DeckGfx.box(x + w * hue - 3, by - 2, 6, bh + 4, 3, null, 0xFFFFFFFF, 0);
        float sy = by + bh + 8;
        final float fh = hue;
        DeckGfx.image("pm:shade:" + Math.round(hue * 360), x, sy, w, bh, 0xFFFFFFFF, false, (ww, hh) -> {
            int[] px = new int[ww * hh];
            for (int i = 0; i < ww; i++) { int c = 0xFF000000 | shade(fh, i / (float) Math.max(1, ww - 1)); for (int j = 0; j < hh; j++) px[j * ww + i] = c; }
            return px;
        });
        float shade = shadeOf(hsv);
        DeckGfx.box(x + w * shade - 3, sy - 2, 6, bh + 4, 3, null, 0xFFFFFFFF, 0);
        // drag
        float mx = DeckGfx.mouseX() - DeckGfx.offsetX();
        float f = Math.clamp((mx - x) / w, 0, 1);
        if (hueId.equals(DeckState.draggingId)) { HUE.put(key, f); setColour(key, shade(f, shade)); }
        else if (shadeId.equals(DeckState.draggingId)) setColour(key, shade(hue, f));
        DeckHits.add(hueId, x, by - 4, w, bh + 8, Cursor.HAND, () -> DeckState.draggingId = hueId);
        DeckHits.add(shadeId, x, sy - 4, w, bh + 8, Cursor.HAND, () -> DeckState.draggingId = shadeId);
        // swatch + hex box
        float hy = sy + bh + 10;
        DeckGfx.box(x, hy, 32, 32, 9, DeckControls.solid(0xFF000000 | rgb), DeckTheme.LINE_2, 0);
        field("hex:" + key, "#rrggbb", x + 40, hy - 2, w - 40);
        return hy + 32;
    }

    private static final java.util.HashMap<String, Float> HUE = new java.util.HashMap<>();

    private static float hueOf(String key, float[] hsv) {
        if (hsv[1] > .05f && hsv[2] > .05f) { HUE.put(key, hsv[0]); return hsv[0]; }
        return HUE.getOrDefault(key, hsv[0]);
    }

    /** 0 = black, .5 = the full colour, 1 = white. */
    private static int shade(float hue, float t) {
        int c = java.awt.Color.HSBtoRGB(hue, 1, 1) & 0xFFFFFF;
        int[] base = {c >> 16 & 255, c >> 8 & 255, c & 255};
        int[] o = t < .5f ? Px.mix(Px.BLACK, base, t * 2) : Px.mix(base, Px.WHITE, (t - .5) * 2);
        return o[0] << 16 | o[1] << 8 | o[2];
    }

    private static float shadeOf(float[] hsv) {
        if (hsv[1] >= .999f || hsv[2] < .999f) return hsv[2] * .5f;                // darker than the full colour
        return .5f + (1 - hsv[1]) * .5f;                                           // lighter
    }

    private static void setColour(String key, int rgb) {
        String h = String.format("#%06x", rgb & 0xFFFFFF);
        if (!h.equalsIgnoreCase(r().s(key))) r().set(key, h);
        HEX.remove(key);
        if (key.equals("c2") && !r().b("two")) r().set("two", true);
    }

    /** A text box (click to type); returns the y below it. */
    private static float field(String key, String hint, float x, float y, float w) {
        String id = "pm:f:" + key;
        boolean focused = key.equals(focus);
        String text = text(key);
        float h = 36;
        DeckGfx.box(x, y, w, h, 12, DeckControls.solid(DeckTheme.INPUT_BG), focused ? DeckTheme.SEARCH_BORDER_ACTIVE : DeckTheme.LINE_2, 0);
        String shown = text.length() > 200 ? text.substring(text.length() - 200) : text;
        while (shown.length() > 1 && DeckType.width(Style.NAV, shown) > w - 30) shown = shown.substring(1);
        if (text.isEmpty()) DeckType.draw(Style.NAV, DeckPauseKit.fit(Style.NAV, hint, w - 28), x + 14, y + h / 2, DeckTheme.SEARCH_PLACEHOLDER);
        else DeckType.draw(Style.NAV, shown, x + 14, y + h / 2, DeckTheme.TEXT);
        if (focused && (DeckGfx.nowMs() / 500) % 2 == 0) {
            float tw = text.isEmpty() ? 0 : DeckType.width(Style.NAV, shown);
            DeckGfx.rect(x + 15 + tw, y + h / 2 - 8, 1, 16, DeckTheme.TEXT);
        }
        DeckHits.add(id, x, y, w, h, Cursor.IBEAM, () -> focus = key);
        return y + h;
    }

    private static String text(String key) {
        return switch (key) {
            case "code" -> PackMaker.code;
            case "pick" -> pickQuery;
            case "hex:c1", "hex:c2" -> HEX.getOrDefault(key.substring(4), r().s(key.substring(4)));
            default -> r().s(key);
        };
    }

    private static void setText(String key, String v) {
        switch (key) {
            case "code" -> PackMaker.code = v;
            case "pick" -> { pickQuery = v; P_SCROLL.snap(0); }
            case "hex:c1", "hex:c2" -> {
                String k = key.substring(4);
                if (v.length() > 7) return;
                HEX.put(k, v);
                String h = v.startsWith("#") ? v : "#" + v;
                if (Px.isHex(h)) { r().set(k, h.toLowerCase(java.util.Locale.ROOT)); if (k.equals("c2")) r().set("two", true); }
            }
            case "name", "desc", "splash" -> { if (v.length() <= (key.equals("name") ? 48 : 80)) r().set(key, v); }
            default -> { }
        }
    }

    private static float tab(String id, String label, float x, float y, float pad, boolean active, Runnable press) {
        float w = DeckType.width(Style.BUTTON, label) + pad;
        boolean over = DeckHits.isTop(id);
        if (active) DeckFx.activePill(x, y, w, ROW_H, DeckTheme.pill(ROW_H));
        else if (over) DeckGfx.box(x, y, w, ROW_H, DeckTheme.pill(ROW_H), DeckControls.solid(DeckTheme.a(0xFFFFFF, .07)), 0, 0);
        DeckType.drawCentre(Style.BUTTON, label, x + w / 2, y + ROW_H / 2, active || over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add(id, x, y, w, ROW_H, Cursor.HAND, press);
        return x + w;
    }

    /** A quiet outline button; returns its right edge. */
    private static float button(String id, String label, float x, float y, float h, Runnable press) {
        float w = DeckType.width(Style.BUTTON, label) + 32;
        boolean over = DeckHits.isTop(id);
        DeckGfx.box(x, y, w, h, DeckTheme.pill(h), DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.BUTTON, label, x + w / 2, y + h / 2, over ? DeckTheme.TEXT : DeckTheme.TEXT_2);
        DeckHits.add(id, x, y, w, h, Cursor.HAND, press);
        return x + w;
    }

    /** Last drawn geometry of each scroll bar: {track y, track h, thumb h, max scroll}. */
    private static final java.util.HashMap<String, float[]> BARS = new java.util.HashMap<>();

    /** A scroll bar that can be dragged: the thumb follows the mouse, a press on the track jumps there. */
    private static void scrollBar(String id, float x, float y, float h, DeckAnim.Smooth s, float at, float max) {
        float th = Math.max(30, h * h / (h + max)), room = h - th;
        BARS.put(id, new float[] {y, h, th, max});
        float ty = y + room * Math.clamp(at / max, 0, 1);
        boolean active = id.equals(DeckState.draggingId), over = active || DeckHits.isTop(id);
        float bw = DeckAnim.smooth(id + ":w", 4).to(over ? 6 : 4, 140);
        DeckGfx.box(x + 2 - bw / 2, ty, bw, th, bw / 2, DeckControls.solid(DeckTheme.a(0xFFFFFF, active ? .42 : over ? .32 : .22)), 0, 0);
        DeckHits.add(id, x - 5, y, 14, h, Cursor.HAND, () -> {
            float[] g = BARS.get(id);
            if (g == null || g[3] <= 0) return;
            float my = DeckGfx.mouseY(), gRoom = g[1] - g[2];
            float thumbY = g[0] + gRoom * Math.clamp(s.value / g[3], 0, 1);
            barGrab = my >= thumbY && my <= thumbY + g[2] ? my - thumbY : g[2] / 2;
            DeckState.draggingId = id;
            dragBar(id, s);
        });
    }

    /** While a scroll bar is held: its scroll follows the mouse at once (no easing, so the thumb stays under the pointer). */
    private static void dragBar(String id, DeckAnim.Smooth s) {
        if (!id.equals(DeckState.draggingId)) return;
        float[] g = BARS.get(id);
        if (g == null || g[3] <= 0) return;
        float room = g[1] - g[2];
        float my = DeckGfx.mouseY() - DeckGfx.offsetY();
        s.snap(room <= 0 ? 0 : Math.clamp((my - barGrab - g[0]) / room, 0, 1) * g[3]);
    }

    // ------------------------------------------------------------------ right: preview and Make

    private static void right() {
        Recipe r = r();
        PackMaker.Preview pv = PackMaker.preview;
        boolean busy = PackMaker.busy();
        float bottomH = busy ? 92 : 36 + 8 + 36;
        float madeH = !busy && PackMaker.made != null ? 58 + 10 : 0;
        float top = ROW_Y, areaB = BOTTOM - bottomH - madeH - 10;
        dragBar("pm:bar:r", R_SCROLL);
        rScroll = R_SCROLL.step(SCROLL_MS);

        DeckGfx.clip(RX - 4, top - 4, RW + 8, areaB - top + 4);
        DeckHits.pushClip(RX - 4, top - 4, RW + 8, areaB - top + 4);
        float y = top - rScroll, start = y;
        float clipY = top - 4, clipH = areaB - top + 4;
        try {
            // cover card
            int[] c1 = Px.hexToRgb(r.s("c1")), c2 = Px.hexToRgb(r.b("two") ? r.s("c2") : r.s("c1"));
            float ch = 104;
            DeckGfx.box(RX, y, RW, ch, 16, Grad.of(140, Px.argb(Px.mix(c1, Px.WHITE, .22)), Px.argb(c1), Px.argb(Px.mix(c2, Px.BLACK, .4))), DeckTheme.LINE_2, 0x33FFFFFF);
            DeckGfx.box(RX + 12, y + 12, 80, 80, 14, DeckControls.solid(0xFF0B0C11), 0x66FFFFFF, 0);
            if (pv != null && pv.cover != null) queueClipped(pv.cover, RX + 12, y + 12, 80, 80, RX - 4, clipY, RW + 8, clipH);
            boolean light = Px.lum(Px.mix(c1, Px.WHITE, .1)) > .62;
            int tc = light ? 0xFF1A0B3D : 0xFFFFFFFF;
            float nx = RX + 106, nw = RW - 118;
            DeckType.draw(Style.PV_TITLE, DeckPauseKit.fit(Style.PV_TITLE, r.name(), nw), nx, y + 40, tc);
            String sub = PackMaker.mix ? mixLine() : PackMaker.recolor ? "Recolor \u00b7 " + r.verLabel()
                    : r.label("type") + (r.b("animated") ? " \u00b7 animated" : "") + " \u00b7 " + r.verLabel();
            DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, sub, nw), nx, y + 64, tc & 0xD9FFFFFF);
            y += ch + 12;
            if (PackMaker.previewError != null) {
                for (String l : DeckType.wrap(Style.DESC, PackMaker.previewError, RW)) { DeckType.draw(Style.DESC, l, RX, y + 10, 0xFFFF9C9C); y += 20; }
                y += 6;
            }
            // line-up
            String chip = pv == null ? (PackMaker.recolor && PackMaker.pick == null ? "pick a pack" : "making preview") : pv.textures + " textures";
            DeckType.draw(Style.EYEBROW, "LINE-UP", RX, y + 8, DeckTheme.MUTED);
            DeckType.drawRight(Style.VALUE, chip, RX + RW, y + 8, DeckTheme.TEXT_2);
            y += 22;
            float ts = 56, tg = 8;
            int per = (int) ((RW + tg) / (ts + tg));
            List<String> keys = pv == null ? List.of() : new ArrayList<>(pv.items.keySet());
            int shown = Math.min(keys.size(), per * 2);
            for (int i = 0; i < shown; i++) {
                float tx = RX + (i % per) * (ts + tg), ty = y + (i / per) * (ts + tg);
                tile(pv.items.get(keys.get(i)), LABELS.getOrDefault(keys.get(i), keys.get(i)), tx, ty, ts, c1, c2, clipY, clipH);
            }
            if (pv != null && keys.isEmpty() && !PackMaker.recolor && !PackMaker.mix)
                DeckType.draw(Style.DESC, "No items are on. Turn some on in Items.", RX, y + 10, DeckTheme.MUTED);
            y += Math.max(1, (shown + per - 1) / per) * (ts + tg) + 4;
            // sky + glint
            boolean glintOn = PackMaker.recolor || PackMaker.mix ? pv != null && pv.hasGlint : r.b("glint");
            float half = (RW - 10) / 2;
            DeckType.draw(Style.EYEBROW, "SKY", RX, y + 8, DeckTheme.MUTED);
            DeckType.draw(Style.EYEBROW, "ENCHANT GLINT", RX + half + 10, y + 8, DeckTheme.MUTED);
            y += 22;
            DeckGfx.box(RX, y, half, 64, 12, Grad.of(180, 0xFF78A7FF, 0xFFB8D4FF), DeckTheme.LINE_2, 0);
            if (pv != null && pv.sky != null) queueClipped(pv.sky, RX + 1, y + 1, half - 2, 62, RX - 4, clipY, RW + 8, clipH);
            boolean noSky = PackMaker.mix ? !PackMaker.mixParts.containsKey(PackMix.Part.SKY) : r.s("sky").equals("off") && !PackMaker.recolor;
            if (noSky) DeckType.drawCentre(Style.LABEL, "Vanilla sky", RX + half / 2, y + 32, 0xFF1A2440);
            float gx = RX + half + 10;
            DeckGfx.box(gx, y, half, 64, 12, Grad.of(160, 0xFF0C061C, 0xFF1A0B3D), DeckTheme.LINE_2, 0);
            if (glintOn && pv != null && !pv.glint.isEmpty()) {
                int i = 0;
                for (var e : pv.glint.entrySet()) {
                    if (i >= 3) break;
                    queueClipped(e.getValue(), gx + 10 + i * 58, y + 8, 48, 48, RX - 4, clipY, RW + 8, clipH);
                    i++;
                }
            } else DeckType.drawCentre(Style.LABEL, glintOn ? "..." : "Vanilla glint", gx + half / 2, y + 32, DeckTheme.MUTED);
            y += 64 + 12;
            for (String l : DeckType.wrap(Style.DESC, "These are the exact textures that go in your pack. Try it shows them in game and lets you keep or undo it.", RW)) {
                DeckType.draw(Style.DESC, l, RX, y + 10, DeckTheme.MUTED);
                y += 20;
            }
        } finally {
            DeckHits.popClip();
            DeckGfx.unclip();
        }
        rMax = Math.max(0, y + rScroll - areaB);
        R_SCROLL.target = Math.clamp(R_SCROLL.target, 0, rMax);
        if (rMax > 0) scrollBar("pm:bar:r", RX + RW + 6, top, areaB - top, R_SCROLL, rScroll, rMax);

        // bottom: saved card, progress, buttons
        float by = BOTTOM - bottomH - madeH;
        if (madeH > 0) {
            DeckGfx.box(RX, by, RW, 58, 14, DeckControls.solid(DeckTheme.a(0xFFFFFF, .03)), DeckTheme.LINE_2, 0);
            DeckType.draw(Style.NAME, "Saved to resourcepacks", RX + 16, by + 19, DeckTheme.TEXT);
            DeckType.draw(Style.DESC, DeckPauseKit.fit(Style.DESC, PackMaker.made.text(), RW - 150), RX + 16, by + 39, DeckTheme.TEXT_2);
            float ow = DeckType.width(Style.BUTTON, "Open folder") + 32;
            button("pm:open", "Open folder", RX + RW - 12 - ow, by + 13, 32, PackMaker::openFolder);
            by += 58 + 10;
        }
        if (busy) {
            PackMaker.Job j = PackMaker.job;
            double pct = j == null ? 1 : j.pct;
            DeckGfx.box(RX, by, RW, bottomH, 14, DeckControls.solid(DeckTheme.a(0xFFFFFF, .03)), DeckTheme.LINE_2, 0);
            DeckType.draw(Style.NAME, DeckPauseKit.fit(Style.NAME, PackMaker.jobTitle(), RW - 90), RX + 16, by + 20, DeckTheme.TEXT);
            DeckType.drawRight(Style.VALUE, Math.max(1, (int) Math.round(pct * 100)) + "%", RX + RW - 16, by + 20, DeckTheme.TEXT);
            DeckPauseKit.progress(RX + 16, by + 38, RW - 32, 7, (float) pct);
            DeckType.draw(Style.DESC, "You can keep playing.", RX + 16, by + 68, DeckTheme.TEXT_2);
            float cw = DeckType.width(Style.BUTTON, "Cancel") + 32;
            button("pm:cancel", "Cancel", RX + RW - 12 - cw, by + 52, 30, PackMaker::cancel);
        } else {
            DeckPauseKit.primary("pm:make", "Make pack", RX, by, RW, 36, true, () -> PackMaker.make(false, false));
            float hw = (RW - 8) / 2;
            flat("pm:makeon", "Make and turn on", RX, by + 44, hw, () -> PackMaker.make(true, false));
            flat("pm:try", "Try it in game", RX + hw + 8, by + 44, hw, () -> PackMaker.make(true, true));
        }
    }

    private static void tile(PmPic pic, String label, float x, float y, float s, int[] c1, int[] c2, float clipY, float clipH) {
        DeckGfx.box(x, y, s, s, 12, Grad.of(145, Px.argb(Px.mix(c1, Px.WHITE, .25)), Px.argb(c1), Px.argb(Px.mix(c2, Px.BLACK, .45))), DeckTheme.LINE_2, 0);
        if (pic != null) queueFit(pic, x + 10, y + 4, s - 20, RX - 4, clipY, RW + 8, clipH);
        DeckType.drawCentre(Style.CHIP, DeckPauseKit.fit(Style.CHIP, label.toUpperCase(java.util.Locale.ROOT), s - 6), x + s / 2, y + s - 9, 0xFFFFFFFF);
    }

    /** "5 parts from 3 packs" */
    private static String mixLine() {
        int parts = PackMaker.mixParts.size(), from = (int) PackMaker.mixParts.values().stream().distinct().count();
        return "Mix \u00b7 " + (parts == 0 ? "nothing picked yet" : parts + (parts == 1 ? " part" : " parts") + " from " + from + (from == 1 ? " pack" : " packs"));
    }

    private static void flat(String id, String label, float x, float y, float w, Runnable press) {
        boolean over = DeckHits.isTop(id);
        DeckGfx.box(x, y, w, 36, DeckTheme.pill(36), DeckControls.solid(over ? DeckTheme.a(0xFFFFFF, .09) : DeckTheme.CHIP_BG),
                over ? DeckTheme.a(DeckTheme.palette().hoverBorder(), .70) : DeckTheme.LINE_2, 0);
        DeckType.drawCentre(Style.BUTTON, DeckPauseKit.fit(Style.BUTTON, label, w - 20), x + w / 2, y + 18, DeckTheme.TEXT);
        DeckHits.add(id, x, y, w, 36, Cursor.HAND, press);
    }

    private static Grad swatch(String c1, String c2) {
        int a = Px.argb(Px.hexToRgb(c1));
        return c2 == null ? DeckControls.solid(a) : Grad.of(135, a, Px.argb(Px.hexToRgb(c2)));
    }

    // ------------------------------------------------------------------ windows

    private static void ask(String title, String text, String yes, Runnable run) {
        focus = null;
        question = title;
        questionText = text;
        questionYes = yes;
        questionRun = run;
    }

    private static void questionWindow() {
        window(question, questionText, "Cancel", questionYes, true, () -> question = null, () -> { Runnable r = questionRun; question = null; r.run(); });
    }

    private static void replaceWindow() {
        PackMaker.Ask a = PackMaker.ask;
        window(a.title(), "A pack with this name is already in your resourcepacks folder. Replacing it cannot be undone.",
                "Keep the old one", "Replace", false, () -> PackMaker.ask = null, () -> { PackMaker.ask = null; a.yes().run(); });
    }

    private static void window(String title, String text, String no, String yes, boolean danger, Runnable onNo, Runnable onYes) {
        float[] win = DeckGfx.window();
        DeckGfx.rect(win[0], win[1], win[2], win[3], DeckTheme.a(DeckTheme.BG, .72));
        DeckHits.add("pm:dim", win[0], win[1], win[2], win[3], Cursor.ARROW, onNo);
        float w = 520, h = 190, x = win[0] + (win[2] - w) / 2, y = win[1] + (win[3] - h) / 2, ix = x + 28, iw = w - 56;
        DeckPauseKit.panel(x, y, w, h);
        DeckHits.add("pm:win", x, y, w, h, Cursor.ARROW, null);
        DeckType.draw(Style.PV_TITLE, DeckPauseKit.fit(Style.PV_TITLE, title, iw), ix, y + 36, DeckTheme.TEXT);
        float ty = y + 62;
        for (String l : DeckType.wrap(Style.DESC, text, iw)) { DeckType.draw(Style.DESC, l, ix, ty + 10, DeckTheme.TEXT_2); ty += 20; }
        float bw = (iw - 12) / 2;
        flat("pm:no", no, ix, y + h - 58, bw, onNo);
        if (danger) DeckPauseKit.danger("pm:yes", yes, null, ix + bw + 12, y + h - 58, bw, 36, true, onYes);
        else DeckPauseKit.primary("pm:yes", yes, ix + bw + 12, y + h - 58, bw, 36, true, onYes);
    }

    // ------------------------------------------------------------------ pictures (Kx, after the deck frame)

    private static void queue(PmPic pic, float x, float y, float w, float h) {
        queueClipped(pic, x, y, w, h, X - 8, TOP, LW + 16, BOTTOM - TOP);
    }

    /** Into a square, as big as its shape allows. */
    private static void queueFit(PmPic pic, float x, float y, float s, float cx, float cy, float cw, float ch) {
        float k = s / Math.max(pic.w, pic.h), w = pic.w * k, h = pic.h * k;
        queueClipped(pic, x + (s - w) / 2, y + (s - h) / 2, w, h, cx, cy, cw, ch);
    }

    private static void queueClipped(PmPic pic, float x, float y, float w, float h, float cx, float cy, float cw, float ch) {
        if (pic == null) return;
        if (y + h < cy || y > cy + ch) return;
        PICS.add(new Pic(pic, DeckGfx.physX(x), DeckGfx.physY(y), w * DeckGfx.s(), h * DeckGfx.s(),
                DeckGfx.physX(cx), DeckGfx.physY(cy), cw * DeckGfx.s(), ch * DeckGfx.s()));
    }

    /** Draws the queued preview pictures with Kx (call right after the deck frame ended). */
    static void drawPictures() {
        if (PICS.isEmpty() || PackMaker.ask != null || question != null) return;
        float u = Kx.u;
        double t = (System.nanoTime() / 1e9) % 3600;
        for (Pic p : PICS) {
            Kx.clip(p.cx() / u, p.cy() / u, p.cw() / u, p.ch() / u);
            try { p.pic().draw(p.x() / u, p.y() / u, p.w() / u, p.h() / u, t); }
            finally { Kx.unclip(); }
        }
    }

    // ------------------------------------------------------------------ input

    /** Every frame: a slider or colour bar follows the mouse while the left button is held. */
    private static void dragTick() {
        String d = DeckState.draggingId;
        if (d == null || !d.startsWith("pm:")) return;
        long handle = MinecraftClient.getInstance().getWindow().getHandle();
        if (GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) DeckState.draggingId = null;
    }

    /** Before a left press: clicking anywhere but the focused box stops typing. */
    static void pressed(String top) {
        if (focus != null && !("pm:f:" + focus).equals(top)) focus = null;
    }

    static void wheel(float amount) {
        if (picking && question == null && PackMaker.ask == null) {
            if (!"pm:bar:p".equals(DeckState.draggingId)) P_SCROLL.target = Math.clamp(P_SCROLL.target - amount * WHEEL_STEP, 0, pMax);
            return;
        }
        if (busy() && focus == null) return;
        if (DeckState.draggingId != null && DeckState.draggingId.startsWith("pm:bar:")) return;
        float mx = DeckGfx.mouseX() - DeckGfx.offsetX();
        if (mx >= RX - 10) R_SCROLL.target = Math.clamp(R_SCROLL.target - amount * WHEEL_STEP, 0, rMax);
        else SCROLL.target = Math.clamp(SCROLL.target - amount * WHEEL_STEP, 0, maxScroll);
    }

    static boolean key(int key, int modifiers) {
        if (PackMaker.ask != null || question != null) {
            if (key == 256) { PackMaker.ask = null; question = null; }
            else if (key == 257 || key == 335) {
                if (PackMaker.ask != null) { PackMaker.Ask a = PackMaker.ask; PackMaker.ask = null; a.yes().run(); }
                else { Runnable r = questionRun; question = null; r.run(); }
            }
            return true;
        }
        if (picking && (key == 256 || focus == null)) {
            if (key == 256) closePicker();
            return true;
        }
        if (focus == null) return false;
        String t = text(focus);
        if (key == 256 || key == 257 || key == 335) {
            if (focus.equals("code") && key != 256) loadCode();
            focus = null;
        } else if (key == 259) setText(focus, (modifiers & 2) != 0 || t.isEmpty() ? "" : t.substring(0, t.length() - 1));
        else if (key == 86 && (modifiers & 2) != 0) {
            String clip = MinecraftClient.getInstance().keyboard.getClipboard();
            if (clip != null) type(clip.strip());
        }
        return true;
    }

    static boolean type(String s) {
        if (focus == null) return false;
        String t = text(focus);
        StringBuilder b = new StringBuilder(t);
        for (char c : s.toCharArray()) if (!Character.isISOControl(c)) b.append(c);
        setText(focus, focus.equals("code") ? b.toString() : b.substring(0, Math.min(b.length(), 80)));
        return true;
    }

    // ------------------------------------------------------------------ actions

    private static void scanPacks() {
        var mgr = MinecraftClient.getInstance().getResourcePackManager();
        mgr.scanPacks();
        Path dir = PackMaker.packDir();
        packs = mgr.getProfiles().stream().filter(p -> p.getId().startsWith("file/") && Files.exists(dir.resolve(p.getId().substring(5)))).toList();
    }

    private static void loadCode() {
        try {
            PackMaker.apply(Recipe.decode(PackMaker.code));
            forgetUi();
            Kx.toast("Recipe loaded");
        } catch (IllegalArgumentException e) {
            Kx.toastFailed(e.getMessage());
        }
    }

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
            try (var in = Files.newInputStream(p)) { ogg = new String(in.readNBytes(4), StandardCharsets.ISO_8859_1).equals("OggS"); }
            catch (Exception e) { ogg = false; }
            boolean ok = ogg;
            MinecraftClient.getInstance().execute(() -> {
                if (!ok) { Kx.toastFailed("That file is not an .ogg sound. Minecraft only plays .ogg files."); return; }
                PackMaker.soundFiles.put(key, p);
                r().set("snd_" + key, "file");
            });
        });
    }

    private static void saveRecipeFile() {
        String name = r().fileName().replaceAll("\\.zip$", " recipe.json");
        String json = Recipe.jsonPretty(r().diff());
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
                Kx.toast(ok, ok ? "Recipe loaded" : "That file is not a Pack Maker recipe.");
                forgetUi();
            });
        });
    }
}
