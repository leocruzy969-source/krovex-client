package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckMods;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.Kx.Pill;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxScreen;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Krovex menu (design/new-gui/Main.dc.html): glass panel, collapsible sidebar with the tabs and the Profile card,
 * header with the page title, search-everything, Edit HUD and Close, and the page area. Close / Escape return to
 * wherever the menu was opened from (BACK RULE).
 */
public class KxMenuScreen extends KxScreen {
    /** Sidebar icons: the design's SVG paths (24x24 viewBox, stroke 2). */
    public static final Map<String, String> ICONS = Map.ofEntries(
            Map.entry("Home", "M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z"),
            Map.entry("Modules", "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"),
            Map.entry("Sky", "M7 18a4 4 0 0 1 0-8a5 5 0 0 1 9.6-1.5A4.5 4.5 0 0 1 17 18z"),
            Map.entry("Music", "M9 18V5l11-2v13M9 18a3 3 0 1 1-6 0a3 3 0 0 1 6 0zM20 16a3 3 0 1 1-6 0a3 3 0 0 1 6 0z"),
            Map.entry("HUD Editor", "M3 5h18v12H3zM8 21h8M12 17v4"),
            Map.entry("Cosmetics", "M8 3l-4 3v4h3v11h10V10h3V6l-4-3c-1 2-2.5 3-4 3s-3-1-4-3z"),
            Map.entry("Theme", "M12 3a9 9 0 1 0 0 18c1.5 0 2-1 2-2s-.5-2 1-2h2a4 4 0 0 0 4-4c0-4.5-4-8-9-8z"),
            Map.entry("Profiles", "M12 12a4 4 0 1 0 0-8a4 4 0 0 0 0 8zM4 21a8 8 0 0 1 16 0"),
            Map.entry("Keybinds", "M3 7h18v10H3zM7 11h.01M11 11h.01M15 11h.01M8 14h8"),
            Map.entry("Color Grading", "M12 3c3.500 4.500 6 7.500 6 11a6 6 0 0 1-12 0c0-3.500 2.500-6.500 6-11z"),
            Map.entry("Textures", "M12 3l9 5-9 5-9-5zM3 13l9 5 9-5"),
            Map.entry("Shaders", "M12 3v2M12 19v2M4.2 4.2l1.4 1.4M18.4 18.4l1.4 1.4M3 12h2M19 12h2M4.2 19.8l1.4-1.4M18.4 5.6l1.4-1.4M12 8a4 4 0 1 0 0 8a4 4 0 0 0 0-8z"),
            Map.entry("Friends", "M9 11a4 4 0 1 0 0-8a4 4 0 0 0 0 8zM2 21a7 7 0 0 1 14 0M16 3.5a4 4 0 0 1 0 7.5M18 14a6 6 0 0 1 4 7"),
            Map.entry("Pack Maker", "M4 7l8-4 8 4v10l-8 4-8-4zM4 7l8 4 8-4M12 11v10"),
            Map.entry("Mods", "M9 3h6v4h4v6h-4v4H9v-4H5V7h4z"),
            Map.entry("Screenshots", "M4 7h4l2-3h4l2 3h4v12H4zM12 16a3 3 0 1 0 0-6a3 3 0 0 0 0 6z"),
            Map.entry("Settings", "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M16 4v4M10 10v4M18 16v4"),
            Map.entry("Contact", "M4 5h16v11H9l-5 4z"),
            Map.entry("What's new", "M12 3l2.5 5.5 6 .7-4.5 4.1 1.2 5.9L12 16.3l-5.2 2.9 1.2-5.9-4.5-4.1 6-.7z"),
            Map.entry("Menus", "M3 4h18v16H3zM3 9h18M9 9v11"),
            Map.entry("About", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM12 11v5M12 8h.01"));

    public static final Map<String, String> SUBTITLES = Map.ofEntries(
            Map.entry("Home", "Everything in Krovex, one click away"),
            Map.entry("Modules", "Right-click any module for its settings and keybind"),
            Map.entry("Sky", "Pick a sky to replace the vanilla one"),
            Map.entry("Music", "Now playing on your HUD and in the sky"),
            Map.entry("HUD Editor", "Arrange what you see in-game"),
            Map.entry("Cosmetics", "Capes, wings and hats other Krovex players can see"),
            Map.entry("Friends", "See where your Krovex friends are playing"),
            Map.entry("Shaders", "Pick an Iris shader pack"),
            Map.entry("Theme", "Change how the client looks"),
            Map.entry("Profiles", "Your saved setups: switch, share and import"),
            Map.entry("Keybinds", "Every bound key in one place"),
            Map.entry("Color Grading", "Saturation, brightness, contrast and tint for the world"),
            Map.entry("Textures", "Order your resource packs"),
            Map.entry("Pack Maker", "Make a resource pack from the game's own textures, in your colours"),
            Map.entry("Mods", "Every mod in this game, with its settings and links"),
            Map.entry("Screenshots", "Your in-game captures"),
            Map.entry("Settings", "Client-wide options"),
            Map.entry("Contact", "Get help or send feedback"),
            Map.entry("What's new", "Everything added in the latest version"),
            Map.entry("Menus", "Pause menu, menu style, quick popup and screens"),
            Map.entry("About", "What Krovex is"),
            Map.entry("Profile", "Your account, your skin and your time in Krovex"));

    public static final List<String> NAV_MAIN = List.of("Home", "Modules", "Sky", "Color Grading", "Keybinds", "Music", "HUD Editor", "Cosmetics", "Friends", "Theme", "Profiles");
    /** Pack Maker stays hidden until stage H ships it ({@link #PACK_MAKER_VISIBLE}). */
    public static boolean PACK_MAKER_VISIBLE = true;
    public static List<String> navMore() {
        // Textures is no longer listed (the vanilla Resource Packs screen is the way to order packs); the page class stays
        List<String> l = new ArrayList<>(List.of("Shaders", "Pack Maker", "Mods", "Screenshots", "Settings", "Contact", "About"));
        if (!PACK_MAKER_VISIBLE) l.remove("Pack Maker");
        return l;
    }

    protected final Map<String, Page> pages = new LinkedHashMap<>();
    protected String page = "Home", nextPage;
    protected Runnable nextExtra;
    protected long leavingAt, pageAt = System.nanoTime(), closingAt;
    protected boolean leaving, closing;
    protected String query = "";
    /** Settings sub-tab, set by search jumps ("General", "Privacy", "Accessibility"). */
    public String settingsTab = "General";

    public KxMenuScreen(Screen parent) { this(parent, "Home"); }

    public KxMenuScreen(Screen parent, String startPage) {
        super(Text.literal("Krovex"), parent);
        layoutHeight = 810f;
        this.page = startPage == null ? "Home" : startPage;
        pages.put("Home", new HomePage());
        DeckMods.reset();
    }

    /** What a page is called on screen. The page ids themselves are keys and never change. */
    static String shownName(String page) { return page.equals("Mods") ? "Mod Menu" : page; }

    /** Registers (or replaces) a page implementation. */
    public void put(String name, Page p) { pages.put(name, p); }

    public String page() { return page; }

    /** True for the new (deck) menu, which has its own Menus page for the menu options (Settings shows a link there). */
    public boolean deckShell() { return false; }

    /** The screen this menu returns to (BACK RULE); also used to reopen the menu in the other style. */
    public Screen parent() { return parent; }

    /**
     * Opens the Krovex menu in the style chosen in Settings: the new deck menu ({@code gui.deck.DeckMenuScreen}, loaded by
     * name so this works before that class exists) or this classic menu. Any failure falls back to the classic menu.
     */
    public static KxMenuScreen open(Screen parent) { return open(parent, "Home"); }

    public static KxMenuScreen open(Screen parent, String page) {
        if (!KxPrefs.STYLE_CLASSIC.equals(KxPrefs.get().menuStyle)) {
            try {
                Class<?> c = Class.forName("com.krovex.client.gui.deck.DeckMenuScreen");
                Object o = c.getConstructor(Screen.class, String.class).newInstance(parent, page);
                if (o instanceof KxMenuScreen m) return m;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
                // not built yet, or failed to start: the classic menu always works
            }
        }
        return new KxMenuScreen(parent, page);
    }

    protected Page pageFor(String name) {
        return pages.computeIfAbsent(name, n -> Pages.create(n));
    }

    public Page pageFor0(String name) { return pageFor(name); }

    /** "Back to modules" on a module's settings page. True = the menu goes back itself (the new menu: to its own cards). */
    public boolean leaveModule() { return false; }

    /** True = the menu shows this module as its own card, instead of the settings page (the new menu, crosshair modules). */
    public boolean showModuleCard(String id) { return false; }

    /** go(p): the current page fades out (.2 s) and {@code p} comes in with its stagger. */
    public void go(String p) { jump(p, null); }

    public void jump(String p, Runnable extra) {
        if (p.equals(page) && !leaving) { if (extra != null) extra.run(); return; }
        Kx.blip();
        nextPage = p;
        nextExtra = extra;
        leaving = true;
        leavingAt = System.nanoTime();
        if (Kx.reduced()) finishLeave();
    }

    protected void finishLeave() {
        leaving = false;
        page = nextPage;
        pageAt = System.nanoTime();
        query = "";
        if (nextExtra != null) nextExtra.run();
        nextExtra = null;
        pageFor(page).shown();
    }

    /** Close with the design's .22 s fade + scale(.95), then back to where the menu was opened from. */
    @Override
    public void close() {
        if (closing) return;
        closing = true;
        closingAt = System.nanoTime();
        if (Kx.reduced()) super.close();
    }

    /** Really leaves the menu (back to {@link #parent()}): what {@link #close()} does after its fade. */
    protected void finishClose() { super.close(); }

    public boolean closing() { return closing; }

    @Override
    protected boolean onEscape() {
        if (!query.isEmpty()) { query = ""; return true; }
        return pageFor(page).escape();
    }

    @Override
    protected void ui() {
        if (closing && (System.nanoTime() - closingAt) / 1e9f >= .22f) { super.close(); return; }
        if (leaving && (System.nanoTime() - leavingAt) / 1e9f >= .2f) finishLeave();
        if (!leaving && pageFor(page).modal()) Kx.modalComing();
        KxPrefs p = KxPrefs.get();
        boolean compact = p.sidebarCompact;
        float W = Kx.W, H = Kx.H;

        // the panel pops in (.45 s) and fades / shrinks on close
        float open = closing ? 1 - Kx.easeOut((System.nanoTime() - closingAt) / 1e9f / .2f) : 1;
        float s = closing ? .95f + .05f * open : 1;
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(W / 2), Kx.px(H / 2));
        m.scale(s, s);
        m.translate(-Kx.px(W / 2), -Kx.px(H / 2));
        Kx.pushAlpha(open * (p.backgroundOpacity / 100f * .35f + .65f));
        Kx.enter(age(), .45f, 0, .94f, W / 2, H / 2);

        float px = 32, py = 32, pw = W - 64, ph = H - 64;
        Kx.glass(px, py, pw, ph, 34, Kx.grad(160, alphaOf(0x8C28125A), alphaOf(0x9E160934)));
        Kx.popAlpha();
        Kx.pushAlpha(open);

        // ---------------------------------------------------------------- sidebar
        float navW = Kx.approach("nav-w", compact ? 76 : 232, .2f);
        float nx = px + 14, ny = py + 14, nh = ph - 28;
        Kx.glass(nx, ny, navW, nh, 26);
        boolean wide = navW > 150;
        float padX = compact ? 10 : 14, cy = ny + 16;
        float tileX = compact ? nx + (navW - 40) / 2 : nx + padX + 6;
        Kx.shadow(tileX, cy + 2, 40, 40, 13, 8, 20, 0x997C3AED);
        Kx.box(tileX, cy + 2, 40, 40, 13, Kx.gradStops(145, new int[] {Kx.L1, Kx.ACC, Kx.ACC3}, new double[] {0, .6, 1}), 0, 0);
        Kx.gloss(tileX, cy + 2, 40, 40, 13);
        Kx.textC("K", tileX + 20, cy + 2 + 10, 19, 700, 0xFFFFFFFF, Kx.Font.HEAD);
        if (wide) {
            Kx.head("KROVEX", tileX + 52, cy + 6, 15, 700, 0xFFFFFFFF);
            Kx.text("Client · 1.21.11", tileX + 52, cy + 25, 12, 500, Kx.SUB3);
        }
        cy += 2 + 40 + 8 + 3;
        if (wide) { Kx.text("CLIENT", nx + padX + 14, cy + 4, 11, 700, Kx.SUB2); cy += 21 + 3; }
        // expanded items shrink (36 -> min 28) when the window is too short to fit them all above the Profile card
        int count = NAV_MAIN.size() + navMore().size();
        float fixedH = (cy - ny) + (wide ? 28 : 6) + (compact ? 30 + 6 + 42 : 50) + 16 + 10;
        float itemH = Math.max(compact ? 26 : 28, Math.min(compact ? 34 : 36, (nh - fixedH) / count - 3));
        // the list sits between here and the Profile card; when it still does not fit at the smallest size it scrolls
        float listTop = cy, listBottom = ny + nh - 16 - (compact ? 30 + 6 + 42 : 50) - 8;
        float listH = count * (itemH + 3) + (wide ? 28 : 6);
        boolean scroll = listH > listBottom - listTop + 1;
        float navOff = 0;
        if (scroll) navOff = Kx.beginScroll("nav-list", nx, listTop, navW, listBottom - listTop, listH);
        cy -= navOff;
        for (String n : NAV_MAIN) { navItem(n, nx + padX, cy, navW - 2 * padX, itemH, compact); cy += itemH + 3; }
        if (wide) { Kx.text("GAME & MORE", nx + padX + 14, cy + 8, 11, 700, Kx.SUB2); cy += 25 + 3; }
        else cy += 6;
        for (String n : navMore()) { navItem(n, nx + padX, cy, navW - 2 * padX, itemH, compact); cy += itemH + 3; }
        if (scroll) Kx.endScroll();

        // Profile card + collapse button (bottom-left)
        float bottom = ny + nh - 16;
        if (!compact) {
            float acctW = navW - 2 * padX - 44 - 6;
            profileCard(nx + padX, bottom - 50, acctW, 50, false);
            collapseButton(nx + padX + acctW + 6, bottom - 50, 44, 50, false);
        } else {
            collapseButton(nx + padX, bottom - 30, navW - 2 * padX, 30, true);
            profileCard(nx + padX, bottom - 30 - 6 - 42, navW - 2 * padX, 42, true);
        }

        // ---------------------------------------------------------------- header
        float mx = nx + navW + 14 + 8, my = py + 22, mw = px + pw - 26 - mx, mh = ph - 44;
        String title = page.equals("Home") ? "Welcome back" : shownName(page);
        Kx.head(title, mx, my, 28, 500, 0xFFFFFFFF);
        Kx.text(SUBTITLES.getOrDefault(page, ""), mx, my + 39, 14, 500, Kx.SUB);
        float closeW = 18 + Kx.textW("Close", Kx.sz(14), 700) + 10 + Kx.chipW(com.krovex.client.gui.kx.KxBind.menuChip(), 11) + 18, editW = Kx.textW("Edit HUD", 14, 700) + 36;
        float rightX = mx + mw - closeW;
        float headerY = my + 7;
        if (Kx.pill("menu-close", "", rightX, headerY, closeW, 44, Pill.DARK)) close();
        Kx.text("Close", rightX + 18, headerY + 15, Kx.sz(14), 700, 0xFFFFFFFF);
        Kx.chip(com.krovex.client.gui.kx.KxBind.menuChip(), rightX + 18 + Kx.textW("Close", Kx.sz(14), 700) + 10, headerY + 11);
        float editX = rightX - 10 - editW;
        if (Kx.hover("menu-edit", editX, headerY, editW, 44)) Kx.tip("Move and resize HUD elements", editX, headerY, false);
        if (Kx.pill("menu-edit", "Edit HUD", editX, headerY, editW, 44, Pill.GLASS)) go("HUD Editor");
        // header row is justify-content: space-between: title | search (grows, max 330) | buttons, equal gaps
        float titleW = Math.max(Kx.textW(title, 28, 500, Kx.Font.HEAD), Kx.textW(SUBTITLES.getOrDefault(page, ""), 14, 500));
        float free = editX - (mx + titleW);
        float searchW = Math.min(330, free - 28);
        float gap = (free - searchW) / 2;
        if (searchW > 120) search(mx + titleW + gap, headerY, searchW);

        // ---------------------------------------------------------------- page
        float pgY = my + 58 + 18, pgH = py + ph - 22 - pgY;
        float leave = leaving ? Kx.easeOut((System.nanoTime() - leavingAt) / 1e9f / .2f) : 0;
        Kx.pushAlpha(1 - leave);
        m.pushMatrix();
        float ps = 1 - .015f * leave;
        m.translate(Kx.px(mx + mw / 2), Kx.px(pgY + pgH / 2));
        m.scale(ps, ps);
        m.translate(-Kx.px(mx + mw / 2), -Kx.px(pgY + pgH / 2));
        pageFor(page).draw(this, mx, pgY, mw, pgH, (System.nanoTime() - pageAt) / 1e9f);
        m.popMatrix();
        Kx.popAlpha();

        Kx.popAlpha();
        Kx.endEnter();
        m.popMatrix();
    }

    private int alphaOf(int argb) {
        int a = Math.round((argb >>> 24) * (KxPrefs.get().backgroundOpacity / 100f));
        return Math.max(a, 0x30) << 24 | argb & 0xFFFFFF;
    }

    private void navItem(String n, float x, float y, float w, float h, boolean compact) {
        boolean active = page.equals(n);
        String id = "nav-" + n;
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        if (active) {
            Kx.shadow(x, y, w, h, 14, 8, 22, 0x8C7C3AED);
            Kx.box(x, y, w, h, 14, Kx.navOn(), 0, 0);
            Kx.rect(x, y, w, 1.2f, 14, 0x80FFFFFF);
        } else if (hv > 0) Kx.rect(x, y, w, h, 14, (Math.round(hv * 0x24) << 24) | 0xFFFFFF);
        float ix = compact ? x + (w - 18) / 2 : x + 14;
        Kx.icon(ICONS.get(n), ix, y + (h - 18) / 2, 18, 0xFFFFFFFF);
        if (!compact) Kx.textBox(shownName(n), x + 14 + 18 + 12, y + (h - 14) / 2, 14, 600, 0xFFFFFFFF);
        if (n.equals("Friends")) FriendsPage.navBadge(x, y, w, h, compact);
        if (compact && over) Kx.tip(shownName(n), x + w + 12, y + h / 2, true);
        if (over && Kx.area(id, x, y, w, h)) go(n);
    }

    private void profileCard(float x, float y, float w, float h, boolean compact) {
        boolean active = page.equals("Profile");
        boolean online = KxAccount.online();
        String line = KxAccount.name() + " · " + (online ? "Online" : "Offline");
        String id = "nav-profile";
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        if (active) {
            Kx.shadow(x, y, w, h, 14, 8, 22, 0x8C7C3AED);
            Kx.box(x, y, w, h, 14, Kx.navOn(), 1, 0x2EFFFFFF);
        } else Kx.box(x, y, w, h, 14, Kx.solid(0x14FFFFFF), 1, 0x2EFFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, 14, (Math.round(hv * 0x24) << 24) | 0xFFFFFF);
        float fx = compact ? x + (w - 32) / 2 : x + 10, fy = y + (h - 32) / 2;
        Kx.rect(fx - 1, fy - 1, 34, 34, 9, 0x66FFFFFF);
        KxAccount.face(fx, fy, 32);
        Kx.rect(fx + 32 - 11 + 3 - 2, fy + 32 - 11 + 3 - 2, 15, 15, 7.5f, 0xFF2A1260);
        Kx.rectRaw(fx + 32 - 11 + 3, fy + 32 - 11 + 3, 11, 11, 5.5f, online ? 0xFF34D399 : 0xFF9CA3AF);
        if (!compact) {
            Kx.text("Profile", fx + 32 + 10, y + h / 2 - 16, 14, 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(line, Math.min(120, w - 54), 11, 600), fx + 32 + 10, y + h / 2 + 2, 11, 600, Kx.SUB);
        } else if (over) Kx.tip("Profile · " + line, x + w + 12, y + h / 2, true);
        if (Kx.area(id, x, y, w, h)) go("Profile");
    }

    private void collapseButton(float x, float y, float w, float h, boolean compact) {
        String id = "nav-collapse";
        boolean over = Kx.hover(id, x, y, w, h);
        float hv = Kx.fade(id + "#h", over, .15f);
        Kx.rect(x, y, w, h, 14, 0x14FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, h, 14, (Math.round(hv * 0x24) << 24) | 0xFFFFFF);
        Kx.icon(compact ? "M9 6l6 6-6 6" : "M15 6l-6 6 6 6", x + (w - 18) / 2, y + (h - 18) / 2, 18, 0xFFFFFFFF);
        if (over) Kx.tip(compact ? "Expand sidebar" : "Collapse sidebar", x + w + 12, y + h / 2, true);
        if (Kx.area(id, x, y, w, h)) { KxPrefs pr = KxPrefs.get(); pr.sidebarCompact = !pr.sidebarCompact; pr.save(); }
    }

    // ---------------------------------------------------------------- search everything

    public record Result(String label, String kind, Runnable pick) {}

    private void search(float x, float y, float w) {
        query = Kx.field("menu-search", query, "Search modules, skies, settings", x, y, w, 44, 22, null, 60);
        String q = query.trim().toLowerCase();
        if (q.isEmpty()) return;
        List<Result> results = results(q);
        if (results.isEmpty()) return;
        float rh = 8 + results.size() * (40 + 4) - 4 + 8;
        Kx.occlude(x, y + 52, w, rh);
        Kx.overlay(() -> {
            Kx.glass(x, y + 52, w, rh, 18, Kx.grad(160, 0xF7401E8C, 0xFA1A0B3D));
            float ry = y + 52 + 8;
            for (int i = 0; i < results.size(); i++) {
                Result r = results.get(i);
                String id = "sr-" + i;
                boolean over = Kx.over(x + 8, ry, w - 16, 40);
                if (over) Kx.rect(x + 8, ry, w - 16, 40, 14, 0x24FFFFFF);
                Kx.text(Kx.fit(r.label(), w - 120, 14, 600), x + 22, ry + 13, 14, 600, 0xFFFFFFFF);
                float cw = Kx.chipW(r.kind(), 11);
                Kx.chip(r.kind(), x + w - 22 - cw, ry + 10);
                ry += 44;
            }
        });
        // clicks on results (checked against the same rectangles; the overlay itself only draws)
        float ry = y + 52 + 8;
        for (int i = 0; i < results.size(); i++) {
            if (clickedResult("sr-" + i, x + 8, ry, w - 16, 40)) { results.get(i).pick().run(); query = ""; Kx.clearFocus(); return; }
            ry += 44;
        }
    }

    /** The result rows sit in an occluded overlay: test them ignoring that overlay's own occluder. */
    private boolean clickedResult(String id, float x, float y, float w, float h) {
        boolean hit = Kx.clickedTop(id, x, y, w, h);
        if (hit) Kx.blip();
        return hit;
    }

    protected List<Result> results(String q) {
        List<Result> pool = new ArrayList<>();
        for (ModuleDefinition d : ModuleRegistry.all()) {
            if (d.id().equals("capes")) { pool.add(new Result(d.displayName(), "Cosmetics", () -> go("Cosmetics"))); continue; }
            if (d.id().equals("auto-update")) { pool.add(new Result(d.displayName(), "Settings", () -> go("Settings"))); continue; }
            pool.add(new Result(d.displayName(), "Module", () -> jump("Modules", () -> Pages.openModule(this, d.id()))));
        }
        var skies = KrovexClientMod.skyPresetStore();
        if (skies != null) for (var sp : skies.all())
            pool.add(new Result(sp.name(), "Sky", () -> jump("Sky", () -> Pages.pickSky(sp.id()))));
        for (String n : List.of("Modules", "Sky", "Color Grading", "Keybinds", "Music", "HUD Editor", "Cosmetics", "Friends", "Theme", "Profiles", "Shaders",
                "Pack Maker", "Mods", "Screenshots", "Settings", "Contact", "About", "Profile")) {
            if (n.equals("Pack Maker") && !PACK_MAKER_VISIBLE) continue;
            pool.add(new Result(n.equals("Profiles") ? "Configs" : shownName(n), "Page", () -> go(n)));
        }
        for (String[] t : new String[][] {{"Playtime and stats", "Profile"}, {"Skin", "Profile"}, {"Account", "Profile"}, {"Installed mods", "Mods"}})
            pool.add(new Result(t[0], shownName(t[1]), () -> go(t[1])));
        String[][] settings = {{"Quick popup", "Settings"}, {"Custom Pause Appearance", "Settings"}, {"Menu key", "Settings"},
                {"Click sounds", "Settings"}, {"Play launch intro", "Settings"}, {"Loading screen", "Settings"}, {"Custom menu", "Settings"}, {"Custom chat", "Settings"},
                {"Reduce animations", "Settings"}, {"Reduce blur", "Settings"}, {"Share code", "Profiles"},
                {"Menu size", "Settings", "Accessibility"}, {"Larger text", "Settings", "Accessibility"},
                {"High contrast", "Settings", "Accessibility"}, {"Adaptive HUD text", "Settings", "Accessibility"}, {"Colour-blind friendly", "Settings", "Accessibility"},
                {"Appear offline", "Settings", "Privacy"}, {"Take friend requests", "Settings", "Privacy"}, {"Take message requests", "Settings", "Privacy"},
                {"Blocked players", "Settings", "Privacy"}, {"Show my server to friends", "Settings", "Privacy"}, {"Delete my Krovex data", "Settings", "Privacy"},
                {"Notifications", "Settings", "Notifications"}, {"Privacy", "Settings", "Privacy"}, {"Party sky", "Friends"}, {"Lobby together", "Friends"}, {"Friends can walk in", "Settings", "Privacy"},
                {"Reset everything", "Settings"}, {"Menu style", "Settings"}, {"New menu colour", "Settings"}, {"Strong glass", "Settings"}, {"Sidebar", "Settings"}, {"Font", "Theme"}, {"RGB wave", "Theme"}, {"Bubbly", "Theme"},
                {"Accent hue", "Theme"}, {"HUD lyrics", "Music"}, {"Sky lyrics", "Music"}, {"Spotify", "Music"}, {"Music app", "Music"}, {"Apple Music", "Music"}, {"YouTube Music", "Music"}};
        for (String[] t : settings) {
            String tab = t.length > 2 ? t[2] : "General";
            pool.add(new Result(t[0], t[1], () -> jump(t[1], t[1].equals("Settings") ? () -> settingsTab = tab : null)));
        }
        if (PACK_MAKER_VISIBLE) pool.add(new Result("Make a resource pack", "Pack Maker", () -> go("Pack Maker")));
        List<Result> out = new ArrayList<>();
        for (Result r : pool) if (r.label().toLowerCase().contains(q)) { out.add(r); if (out.size() == 7) break; }
        return out;
    }

    // ---------------------------------------------------------------- the Mod Menu page (drawn with the deck engine, also in this menu)

    /** Is that page showing in this classic menu, with nothing of the menu's own in front of it? (The new menu passes input on itself.) */
    private boolean modsHere() { return !deckShell() && page.equals("Mods") && !leaving && !closing && query.isEmpty() && !Kx.confirmOpen(); }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (modsHere() && click.button() == 0) {
            String top = DeckHits.top();
            DeckMods.pressed(top);
            if (top != null) {
                Kx.clearFocus();
                DeckHits.press();
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseReleased(Click click) {
        DeckMods.released();
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return modsHere() && DeckMods.wheel((float) vertical) || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        return modsHere() && !Kx.hasFocus() && DeckMods.key(input) || super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (!modsHere() || Kx.hasFocus()) return super.charTyped(input);
        if (input.isValidChar()) DeckMods.type(input.asString());
        return true;
    }

    /** Mod files dropped on the window while the Mod Menu page shows (in both menus). */
    @Override
    public void onFilesDropped(List<Path> files) {
        if (page.equals("Mods")) DeckMods.dropped(files);
    }

    /** Frees what pages loaded (screenshot thumbnails) when the menu goes away. */
    @Override
    public void removed() {
        com.krovex.client.sky.SkyPreviews.dropPixels();          // the pictures themselves stay cached, only the raw copies go
        super.removed();
        for (Page p : pages.values()) {
            if (p instanceof ScreenshotsPage s) s.free();
            if (p instanceof PackMakerPage pm) pm.free();
            if (p instanceof HudEditorPage hud) hud.closed();
        }
    }

    /** True while a menu page is shown on top of the world. */
    @Override
    public boolean shouldPause() {
        if (com.krovex.client.features.Stage.active()) return false;       // a preview is acting out in the world
        return parent == null ? false : parent.shouldPause();
    }
}
