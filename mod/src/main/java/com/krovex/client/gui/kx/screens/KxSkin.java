package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxPrefs;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.screen.ProgressScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.world.LevelLoadingScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.network.DisconnectionInfo;
import net.minecraft.text.Text;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Krovex look for vanilla screens that must stay the SAME screen object because the game keeps talking to it
 * (ConnectScreen gets status updates from its connector thread, LevelLoadingScreen is re-used for every world entry,
 * ProgressScreen is the save/convert listener). Instead of swapping them, Krovex paints its design on top of them after
 * vanilla has drawn, and every click goes to Krovex, whose buttons press the vanilla buttons. Custom menu OFF = nothing
 * is painted (vanilla shows through, only the corner switch stays) - the switch is instant because nothing is rebuilt.
 */
public final class KxSkin {
    private KxSkin() {}

    public interface Ui { void draw(Screen s, float age); }

    private record Skin(Ui ui, Predicate<Screen> when) {}
    private static final Map<Class<? extends Screen>, Skin> SKINS = new HashMap<>();

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        SKINS.put(MessageScreen.class, new Skin(KxSkin::loading, s -> true));
        SKINS.put(ProgressScreen.class, new Skin(KxSkin::loading, s -> true));
        SKINS.put(ConnectScreen.class, new Skin(KxSkin::joining, s -> true));
        // portal travel keeps vanilla's portal picture; only joining a world gets the Krovex screen
        SKINS.put(LevelLoadingScreen.class, new Skin(KxSkin::joining, s -> reason(s) == LevelLoadingScreen.WorldEntryReason.OTHER));
        SKINS.put(DisconnectedScreen.class, new Skin(KxSkin::disconnected, s -> true));
        SKINS.put(net.minecraft.client.gui.screen.DeathScreen.class, new Skin(KxSkin::death, s -> true));
        // vanilla's pack screen keeps its organizer, folder watcher and file drop; data packs (Create World) stay vanilla
        SKINS.put(net.minecraft.client.gui.screen.pack.PackScreen.class, new Skin(KxSkin::resourcePacks, s -> true));     // resource AND data packs
        // CreateWorldScreen has a private constructor and keeps its creation callback: painted over, never swapped
        SKINS.put(net.minecraft.client.gui.screen.world.CreateWorldScreen.class, new Skin(KxSkin::createWorld, s -> true));

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            Skin found = SKINS.get(screen.getClass());
            if (found == null && KxFormSkin.handles(screen)) found = new Skin(KxFormSkin::draw, s -> true);
            if (found == null && KxStatsSkin.handles(screen)) found = new Skin(KxStatsSkin::draw, s -> true);
            if (found == null && KxAdvancementsSkin.handles(screen)) found = new Skin(KxAdvancementsSkin::draw, s -> true);
            if (found == null) return;
            final Skin skin = found;
            long opened = System.nanoTime();
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                boolean on = active(s, skin);
                ctx.createNewRootLayer();
                Kx.begin(ctx, mx, my, 900f);
                frameU = Kx.u; frameW = Kx.W; frameH = Kx.H;
                try {
                    if (on) skin.ui().draw(s, (System.nanoTime() - opened) / 1e9f);
                } finally { Kx.end(); }
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (!skin.when().test(s)) return true;
                Kx.mousePressed(click.x(), click.y(), click.button());
                boolean pass = !active(s, skin);
                if (!pass) KxHost.unfocusVanilla(s);       // a Krovex field click focuses it again on release
                return pass;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                if (!skin.when().test(s)) return true;
                Kx.mouseReleased(click.x(), click.y(), click.button());
                return !active(s, skin);
            });
            // the wheel scrolls Krovex lists (vanilla's lists underneath must not move)
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, sh, sv) -> {
                if (!active(s, skin)) return true;
                Kx.scrolled(sv);
                return false;
            });
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, input) -> {
                if (!active(s, skin) || input.key() == 256) return true;   // Escape keeps vanilla's meaning
                if (s.getFocused() instanceof net.minecraft.client.gui.widget.TextFieldWidget) return true;   // typing
                Kx.key(input.key(), input.modifiers());
                return false;
            });
        });
    }

    private static boolean active(Screen s, Skin skin) { return KxSwap.menusOn() && skin.when().test(s); }

    /** Units of the last skinned frame: clicks arrive between frames, when Kx.u may hold a later HUD / overlay frame's. */
    private static float frameU = 1, frameW, frameH;


    private static LevelLoadingScreen.WorldEntryReason reason(Screen s) {
        LevelLoadingScreen.WorldEntryReason r = KxHost.field(s, LevelLoadingScreen.WorldEntryReason.class);
        return r == null ? LevelLoadingScreen.WorldEntryReason.OTHER : r;
    }

    // ------------------------------------------------------------------ Loading.dc.html

    private static void loading(Screen s, float age) {
        String stage = s.getTitle().getString();
        int pct = -1;
        if (s instanceof ProgressScreen) {
            List<Text> texts = KxHost.fieldsOf(s, Text.class);         // title, task (ProgressScreen's own fields first)
            Text title = texts.size() > 0 ? texts.get(0) : null, task = texts.size() > 1 ? texts.get(1) : null;
            pct = progressInt(s);
            stage = (title != null ? title.getString() : "") + (task != null && pct > 0 ? " · " + task.getString() : "");
            if (stage.isBlank()) stage = Text.translatable("menu.working").getString();
        }
        if (com.krovex.client.gui.kx.screens.title.TitleStyle.landscape()) { sceneLoading(age, "Loading", stage, pct < 0 ? -1 : pct / 100f); return; }
        KxHost.background(0);
        column(age, "KROVEX", stage, pct < 0 ? -1 : pct / 100f, false);
    }

    private static int progressInt(Screen s) {
        for (var f : s.getClass().getDeclaredFields()) {
            if (f.getType() != int.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try { f.setAccessible(true); return f.getInt(s); } catch (ReflectiveOperationException | RuntimeException e) { return -1; }
        }
        return -1;
    }

    // ------------------------------------------------------------------ Joining.dc.html

    private static void joining(Screen s, float age) {
        MinecraftClient mc = MinecraftClient.getInstance();
        String name = "";
        if (mc.getServer() != null) name = mc.getServer().getSaveProperties().getLevelName();
        else if (mc.getCurrentServerEntry() != null) name = com.krovex.client.features.StreamerMode.place(mc.getCurrentServerEntry().name);
        String stage;
        float progress = -1;
        if (s instanceof LevelLoadingScreen) {
            stage = Text.translatable("multiplayer.downloadingTerrain").getString();
            Float p = floatField(s);
            if (p != null) { progress = p; stage += " · " + Math.round(p * 100) + "%"; }
        } else {
            List<Text> texts = KxHost.fieldsOf(s, Text.class);
            stage = texts.isEmpty() ? Text.translatable("connect.connecting").getString() : texts.get(0).getString();
        }
        if (com.krovex.client.gui.kx.screens.title.TitleStyle.landscape()) sceneLoading(age, name.isEmpty() ? "Joining world" : name, stage, progress);
        else {
            // Joining.dc.html: the backdrop gradient (follows the theme) under a dark veil
            Kx.rectRaw(0, 0, Kx.W, Kx.H, 0, Kx.backdrop());
            Kx.rect(0, 0, Kx.W, Kx.H, 0, 0x590A021E);
            column(age, "Joining world", name.isEmpty() ? stage : name + " · " + stage, progress, true);
        }
        // ConnectScreen keeps vanilla's Cancel button
        ClickableWidget cancel = KxHost.find(s, "gui.cancel");
        if (cancel != null) {
            boolean scene = com.krovex.client.gui.kx.screens.title.TitleStyle.landscape();
            float cxB = scene ? Kx.W - 72 - 220 : Kx.W / 2 - 110, cyB = scene ? Kx.H - 64 - 150 : 590;   // Scene: above the bar, right
            Kx.enter(age - .1f, .5f, 12, .97f, cxB + 110, cyB + 20);
            if (KxHost.btn("join-cancel", cancel.getMessage().getString(), cxB, cyB, 220, 48, false, KxHost.active(cancel))) KxHost.press(cancel);
            Kx.endEnter();
        }
    }

    private static Float floatField(Screen s) {
        for (var f : s.getClass().getDeclaredFields()) {
            if (f.getType() != float.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try { f.setAccessible(true); return f.getFloat(s); } catch (ReflectiveOperationException | RuntimeException e) { return null; }
        }
        return null;
    }

    /**
     * The Scene loading screen (title look "Scene"): your scene across the whole screen (the screenshot, or the
     * block world's picture if the title has already made it; nothing is built here), and at the bottom the heading,
     * the stage and a wide progress bar in colours taken from the scene you picked (time of day, tree kinds, weather;
     * ScenePhoto.palette). Without a picture, a sky gradient in the same colours.
     */
    private static void sceneLoading(float age, String heading, String stage, float progress) {
        var spec = com.krovex.client.gui.kx.screens.title.SceneSpec.current();
        int[] pal = com.krovex.client.gui.kx.screens.title.ScenePhoto.palette(spec);
        int light = pal[0], accent = pal[1], deep = pal[2];
        float W = Kx.W, H = Kx.H;
        Kx.rect(0, 0, W, H, 0, Kx.grad(180, 0xFF000000 | mixRgb(deep, accent, .55f), 0xFF000000 | deep));
        float in = Math.clamp(age / .6f, 0f, 1f);
        if (!com.krovex.client.gui.kx.screens.title.SceneSpec.photoStyle()
                || !com.krovex.client.gui.kx.screens.title.ScenePhoto.draw(Kx.c, Kx.px(W), Kx.px(H), Kx.px(W / 2), in))
            com.krovex.client.gui.kx.screens.title.SceneRenderer.drawFinished(Kx.c, Kx.px(W), Kx.px(H), in);
        // veil: dark at the bottom where the text sits, a touch of the scene's colour over all of it
        Kx.rect(0, 0, W, H, 0, 0x1A000000 | deep & 0xFFFFFF);
        Kx.rect(0, H * .45f, W, H * .55f, 0, Kx.grad(180, 0x00000000 | deep & 0xFFFFFF, 0xE6000000 | deep & 0xFFFFFF));

        float x = 72, bw = W - 144, by = H - 64;
        Kx.enter(age, .5f, 12, .99f, W / 2, by);
        // brand line, heading, stage
        Kx.text("KROVEX", x, by - 176, Kx.sz(13), 800, 0xFF000000 | light, Kx.Font.HEAD);
        float hs = 54, hw = KxBigText.width(heading, hs, .04f, true);
        if (hw > bw * .7f) { hs *= bw * .7f / hw; hw = bw * .7f; }
        KxBigText.drawCentered(heading, x + hw / 2, by - 150 + (54 - hs), hs, .04f, true, 0xFFFFFFFF);
        Kx.text(Kx.fit(stage, bw * .7f, 16, 700), x, by - 74, 16, 700, 0xF0FFFFFF, Kx.Font.BODY);
        // the scene chip on the right
        String what = com.krovex.client.gui.kx.screens.title.ScenePhoto.label(spec);
        float cw = Kx.chipW(what, 12);
        Kx.chip(what, x + bw - cw, by - 72, 0x8C000000 | deep & 0xFFFFFF, 12);
        // progress bar: the full width, in the scene's colours
        Kx.rect(x, by - 30, bw, 10, 5, 0x40FFFFFF);
        float f;
        if (progress >= 0) f = Math.clamp(progress, .02f, 1f);
        else {
            float t = (Kx.time() % 4.8f) / 2.4f;
            f = Kx.reduced() ? .5f : .08f + .86f * Kx.easeInOut(t <= 1 ? t : 2 - t);
        }
        Kx.shadow(x, by - 30, bw * f, 10, 5, 0, 16, 0x99000000 | accent & 0xFFFFFF);
        Kx.rect(x, by - 30, bw * f, 10, 5, Kx.grad(90, 0xFF000000 | accent, 0xFF000000 | light));
        String menuKey = com.krovex.client.gui.kx.KxBind.menuKey();
        String tip = menuKey.isEmpty() ? "Tip: set a key for the Krovex menu in Controls" : "Tip: " + menuKey + " opens the Krovex menu";
        Kx.text(tip, x, by, Kx.sz(12), 600, 0xB3FFFFFF);
        Kx.endEnter();
    }

    private static int mixRgb(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t), g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t),
                bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    /** The centred column of Loading / Joining: K tile, heading, stage line, progress bar, tip chip. */
    private static void column(float age, String heading, String stage, float progress, boolean joining) {
        float W = Kx.W, cx = W / 2, y = 250;
        Kx.enter(age, .5f, 12, .97f, cx, 450);
        // K tile 110 x 110, radius 16, gloss, accent gradient, shadow
        Kx.shadow(cx - 55, y, 110, 110, 16, 8, 20, 0x997C3AED);
        Kx.rect(cx - 55, y, 110, 110, 16, Kx.gradStops(145, new int[] {0xFFC4B5FD, 0xFF7C3AED, 0xFF5B21B6}, new double[] {0, .6, 1}));
        Kx.gloss(cx - 55, y, 110, 110, 16);
        Kx.textC("K", cx, y + 55 - 26, 52, 700, 0xFFFFFFFF, Kx.Font.HEAD);
        y += 110 + 22;
        KxBigText.drawCentered(heading, cx, y, 44, .06f, true, 0xFFFFFFFF);
        y += 54 + 22;
        Kx.textC(Kx.fit(stage, 900, 15, 700), cx, y, 15, 700, 0xFFF3EEFF, Kx.Font.BODY);
        y += 20 + 22;
        Kx.glass(cx - 280, y, 560, 18, 9);
        float f;
        if (progress >= 0) f = Math.clamp(progress, .02f, 1f);
        else {                                                       // @keyframes load: 8% -> 94%, 2.4 s ease-in-out, alternate
            float t = (Kx.time() % 4.8f) / 2.4f;
            float k = Kx.easeInOut(t <= 1 ? t : 2 - t);
            f = Kx.reduced() ? .5f : .08f + .86f * k;
        }
        Kx.rect(cx - 277, y + 3, 554 * f, 12, 6, Kx.grad(90, 0xFFC4B5FD, 0xFFFFFFFF));
        y += 18 + 22;
        String menuKey = com.krovex.client.gui.kx.KxBind.menuKey();
        String tip = menuKey.isEmpty() ? "Tip: set a key for the Krovex menu in Controls" : "Tip: " + menuKey + " opens the Krovex menu";
        Kx.chip(tip, cx - Kx.chipW(tip, 12) / 2, y, Kx.CHIP, 12);
        Kx.endEnter();
    }

    // ------------------------------------------------------------------ CreateWorld.dc.html

    private static void createWorld(Screen s, float age) {
        KxHost.background(.45f);
        List<ClickableWidget> ws = KxHost.widgets(s);
        List<net.minecraft.client.gui.tab.Tab> tabs = KxHost.tabs(s);
        var nameField = first(tabs.size() > 0 ? KxHost.fields(KxHost.tabWidgets(tabs.get(0))) : KxHost.fields(ws));
        var seedField = first(tabs.size() > 1 ? KxHost.fields(KxHost.tabWidgets(tabs.get(1))) : List.of());
        float pw = Math.max(320, Math.min(960, Kx.W - 48)), px = (Kx.W - pw) / 2;   // a narrow window: every button stays on screen
        float pad = 26, colH = 18 + 10 + 68 + 10 + 46 * 3 + 20;
        float ph = pad + 54 + 14 + colH + 14 + 18 + 14 + 52 + 14 + 52 + pad;
        float py = Math.min(120, (Kx.H - ph) / 2);
        Kx.enter(age, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, w = pw - 2 * pad, y = py + pad, cw = (w - 22) / 2;
        KxHost.title(s.getTitle().getString(), "Set it up, then jump in", x, y);
        y += 54 + 14;
        // Game column
        Kx.head("Game", x, y, 14, 500, 0xFFFFFFFF);
        float cy = y + 28;
        KxHost.vfield(s, nameField, "cw-name", "World Name", "New World", x, cy, cw);
        cy += 68 + 10;
        String[][] game = {{"selectWorld.gameMode", "Game Mode"}, {"options.difficulty", "Difficulty"}, {"selectWorld.allowCommands", "Allow Commands"}};
        for (String[] g : game) { cycle(ws, g[0], g[1], x, cy, cw); cy += 56; }
        // World column
        float wx = x + cw + 22;
        Kx.head("World", wx, y, 14, 500, 0xFFFFFFFF);
        cy = y + 28;
        KxHost.vfield(s, seedField, "cw-seed", "Seed for the world generator", "Leave blank for a random seed", wx, cy, cw);
        cy += 68 + 10;
        ClickableWidget customize = KxHost.find(ws, "selectWorld.customizeType");
        boolean canCustomize = customize != null && customize.visible;
        ClickableWidget type = KxHost.find(ws, "selectWorld.mapType");
        if (canCustomize && cw < 345 && type != null) {      // narrow: no room for name + value next to Customize, so just the value
            String tid = "cw-selectWorld.mapType";
            boolean on = KxHost.active(type);
            if (KxHost.optionRow(tid, Kx.fit(KxHost.valueOf(type), cw - 130 - 28, 14, 700), null, wx, cy, cw - 130, on)) KxHost.press(type);
            if (on && Kx.rightClickOn(tid, wx, cy, cw - 130, 46)) KxHost.press(type, true);
        } else cycle(ws, "selectWorld.mapType", "World Type", wx, cy, canCustomize ? cw - 130 : cw);
        if (canCustomize && KxHost.btn("cw-customize", customize.getMessage().getString(), wx + cw - 120, cy, 120, 46, false, customize.active)) KxHost.press(customize);
        cy += 56;
        cycle(ws, "selectWorld.mapFeatures", "Generate Structures", wx, cy, cw);
        cy += 56;
        cycle(ws, "selectWorld.bonusItems", "Bonus Chest", wx, cy, cw);
        y += colH + 14;
        // More
        Kx.head("More", x, y, 14, 500, 0xFFFFFFFF);
        y += 18 + 14;
        String[][] more = {{"selectWorld.gameRules", "Game Rules"}, {"selectWorld.experiments", "Experiments"}, {"selectWorld.dataPacks", "Data Packs"}};
        float bw3 = (w - 20) / 3;
        for (int i = 0; i < 3; i++) {
            ClickableWidget b = KxHost.find(ws, more[i][0]);
            if (KxHost.btn("cw-more-" + i, more[i][1], x + i * (bw3 + 10), y, bw3, 52, false, KxHost.active(b))) KxHost.press(b);
        }
        y += 52 + 14;
        float bw2 = (w - 10) / 2;
        ClickableWidget create = KxHost.find(ws, "selectWorld.create"), cancel = KxHost.find(ws, "gui.cancel");
        if (KxHost.btn("cw-create", "Create New World", x, y, bw2, 52, true, KxHost.active(create))) KxHost.press(create);
        if (KxHost.btn("cw-cancel", "Cancel", x + bw2 + 10, y, bw2, 52, false, KxHost.active(cancel))) KxHost.press(cancel);
        Kx.endEnter();
    }

    private static <T> T first(List<T> l) { return l.isEmpty() ? null : l.get(0); }

    /** One option row bound to a vanilla cycling button: click = next value, right click = previous value. */
    private static void cycle(List<ClickableWidget> ws, String key, String label, float x, float y, float w) {
        ClickableWidget b = KxHost.find(ws, key);
        if (b == null) return;
        boolean on = KxHost.active(b);
        if (KxHost.optionRow("cw-" + key, label, KxHost.valueOf(b), x, y, w, on)) KxHost.press(b);
        if (on && Kx.rightClickOn("cw-" + key, x, y, w, 46)) KxHost.press(b, true);
    }

    // ------------------------------------------------------------------ ResourcePacks.dc.html

    private static boolean isResourcePackScreen(Screen s) { return KxHost.keys(s.getTitle()).contains("resourcePack.title"); }

    private static void resourcePacks(Screen s, float age) {
        var org = KxHost.field(s, net.minecraft.client.gui.screen.pack.ResourcePackOrganizer.class);
        if (org == null) return;
        boolean inWorld = MinecraftClient.getInstance().world != null;
        if (inWorld) { Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xFF12072B); Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9); }
        else KxHost.background(.45f);
        float[] pr = KxHost.fitPanel(1040, 732);
        float px = pr[0], py = pr[1], pw = pr[2], ph = pr[3], pad = 26;   // recentred / shrunk at every Menu size
        Kx.enter(age, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        boolean resource = isResourcePackScreen(s);
        KxHost.title(resource ? "Resource Packs" : s.getTitle().getString(), resource ? "Move packs to Selected. The top pack wins." : "Move packs to Selected. Changes apply when you press Done.", x, y);
        // search: Krovex look over vanilla's own search box (typing goes to it, the lists below filter by its text)
        var search = KxHost.field(s, net.minecraft.client.gui.widget.TextFieldWidget.class);
        String query = search == null ? "" : search.getText().trim().toLowerCase(java.util.Locale.ROOT);
        float sw = Math.clamp(w - 390, 140f, 340f);                 // a narrow panel: the search box gives way to the title
        if (search != null) searchField(s, search, "rp-search", "Search packs", x + w - sw, y + 2, sw);
        y += 54 + 14;
        float colH = py + ph - pad - 52 - 14 - y, cw = (w - 14) / 2;
        packColumn(s, "Available", "Not in use", shown(org.getDisabledPacks().toList(), query), false, x, y, cw, colH);
        packColumn(s, "Selected", "In use, top first", shown(org.getEnabledPacks().toList(), query), true, x + cw + 14, y, cw, colH);
        List<ClickableWidget> ws = KxHost.widgets(s);
        ClickableWidget folder = KxHost.find(ws, "pack.openFolder"), done = KxHost.find(ws, "gui.done");
        float fy = py + ph - pad - 52;
        if (KxHost.btn("rp-folder", "Open Pack Folder", x, fy, cw, 52, false, KxHost.active(folder))) KxHost.press(folder);
        if (KxHost.btn("rp-done", "Done", x + cw + 14, fy, cw, 52, true, KxHost.active(done))) KxHost.press(done);
        Kx.endEnter();
    }

    /** Packs to list: never the ones other mods manage (Bauloo Styles), and only those matching the search text. */
    private static List<net.minecraft.client.gui.screen.pack.ResourcePackOrganizer.Pack> shown(
            List<net.minecraft.client.gui.screen.pack.ResourcePackOrganizer.Pack> packs, String query) {
        return packs.stream().filter(p -> {
            String name = p.getDisplayName().getString(), desc = p.getDecoratedDescription().getString();
            if (com.krovex.client.gui.kx.KxPacks.modManaged(p.getName(), name, p.getDescription().getString(), desc)) return false;
            return query.isEmpty() || name.toLowerCase(java.util.Locale.ROOT).contains(query) || desc.toLowerCase(java.util.Locale.ROOT).contains(query);
        }).toList();
    }

    /** A label-less Krovex text field drawn over a vanilla TextFieldWidget (focus + typing stay with vanilla). */
    private static void searchField(Screen s, net.minecraft.client.gui.widget.TextFieldWidget tf, String id, String placeholder, float x, float y, float w) {
        boolean focused = s.getFocused() == tf && tf.isFocused();
        Kx.glass(x, y, w, 44, 22);
        if (focused) Kx.outline(x - 2, y - 2, w + 4, 48, 24, 2, 0xCCC4B5FD);
        String text = tf.getText();
        Kx.clip(x + 16, y, w - 32, 44);
        if (text.isEmpty()) Kx.text(placeholder, x + 18, y + 14, 14, 500, 0x99D6CCF7);
        else Kx.text(text, x + 18, y + 14, 14, 600, 0xFFFFFFFF);
        if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
            float cx = x + 18 + Kx.textW(text.substring(0, Math.min(tf.getCursor(), text.length())), 14, 600);
            Kx.rect(cx, y + 12, 1.5f, 20, 0, 0xFFFFFFFF);
        }
        Kx.unclip();
        if (Kx.area(id, x, y, w, 44)) {
            if (s.getFocused() instanceof net.minecraft.client.gui.widget.TextFieldWidget old && old != tf) old.setFocused(false);
            s.setFocused(tf);
            tf.setFocused(true);
            tf.setCursorToEnd(false);
        }
    }

    private static void packColumn(Screen s, String title, String sub, List<net.minecraft.client.gui.screen.pack.ResourcePackOrganizer.Pack> packs,
                                   boolean selected, float x, float y, float w, float h) {
        Kx.glass(x, y, w, h, 24);
        Kx.head(title, x + 14, y + 14, 15, 500, 0xFFFFFFFF);
        Kx.textR(sub, x + w - 14, y + 16, 13, 500, 0xFFD6CCF7);
        float ly = y + 14 + 30, lh = h - 44 - 14, rowH = 72;
        if (packs.isEmpty()) Kx.textC(selected ? "No packs in use" : "No packs here. Use Open Pack Folder to add some.", x + w / 2, ly + 20, 13, 500, 0xFFD6CCF7, Kx.Font.BODY);
        float off = Kx.beginScroll("rp-" + title, x + 14, ly, w - 28, lh, packs.size() * (rowH + 8f));
        for (int i = 0; i < packs.size(); i++) {
            var p = packs.get(i);
            float ry = ly + i * (rowH + 8) - off, rx = x + 14, rw = w - 28;
            if (ry + rowH < ly || ry > ly + lh) continue;
            String id = "rp-" + p.getName();
            boolean over = Kx.hover(id, rx, ry, rw, rowH);
            Kx.glass(rx, ry, rw, rowH, 18);
            if (Kx.fade(id + "#h", over, .15f) > 0) Kx.rect(rx, ry, rw, rowH, 18, 0x14FFFFFF);
            boolean compatible = p.getCompatibility().isCompatible();
            if (!compatible) Kx.outline(rx, ry, rw, rowH, 18, 2, 0xFFF59E0B);
            // icon (a picture from the pack: never recoloured)
            Kx.rect(rx + 10, ry + 10, 52, 52, 12, Kx.grad(145, Kx.L2, Kx.ACC3));
            try {
                var m = Kx.c.getMatrices();
                m.pushMatrix();
                m.translate(Kx.px(rx + 10), Kx.px(ry + 10));
                m.scale(Kx.px(52) / 64f, Kx.px(52) / 64f);
                Kx.c.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, p.getIconId(), 0, 0, 0f, 0f, 64, 64, 64, 64, Kx.raw(0xFFFFFFFF));
                m.popMatrix();
            } catch (RuntimeException ignored) { }
            Kx.outline(rx + 10, ry + 10, 52, 52, 12, 1, 0x4DFFFFFF);
            int buttons = selected ? 3 : 1;
            float tx = rx + 10 + 52 + 14, tw = rw - (tx - rx) - buttons * 44 - 8;
            Kx.text(Kx.fit(p.getDisplayName().getString(), tw, 15, 800), tx, ry + 16, 15, 800, 0xFFFFFFFF);
            Kx.text(Kx.fit(p.getDecoratedDescription().getString().replace('\n', ' '), tw, 13, 500), tx, ry + 40, 13, 500, 0xFFD6CCF7);
            if (!compatible && over) Kx.tip(p.getCompatibility().getNotification().getString(), tx, ry, false);
            float bx = rx + rw - 10 - 36;
            if (selected) {
                if (chipButton(id + "-dn", "↓", bx, ry + 18, p.canMoveTowardEnd())) p.moveTowardEnd();
                bx -= 44;
                if (chipButton(id + "-up", "↑", bx, ry + 18, p.canMoveTowardStart())) p.moveTowardStart();
                bx -= 44;
                if (chipButton(id + "-off", "‹", bx, ry + 18, p.canBeDisabled())) p.disable();
            } else if (chipButton(id + "-on", "›", bx, ry + 18, p.canBeEnabled())) {
                if (compatible) p.enable();
                else Kx.confirm(p.getCompatibility().getConfirmMessage().getString(), net.minecraft.text.Text.translatable("pack.incompatible.confirm.title").getString(),
                        "Use it anyway", p::enable);
            }
        }
        Kx.endScroll();
    }

    private static boolean chipButton(String id, String label, float x, float y, boolean enabled) {
        boolean over = enabled && Kx.hover(id, x, y, 36, 36);
        Kx.pushAlpha(enabled ? 1 : .35f);
        Kx.box(x, y, 36, 36, 8, Kx.solid(over ? 0xE02A1560 : 0xB81A0B3D), 1, 0x33FFFFFF);
        Kx.textC(label, x + 18, y + 9, 16, 700, 0xFFFFFFFF, Kx.Font.BODY);
        Kx.popAlpha();
        return enabled && Kx.area(id, x, y, 36, 36);
    }

    // ------------------------------------------------------------------ Death.dc.html

    private static void death(Screen s, float age) {
        float W = Kx.W, H = Kx.H;
        Kx.rect(0, 0, W, H, 0, Kx.BG);
        Kx.blob(W / 2, H / 2 - 40, 420, 90, 0x59E879F9);
        Kx.rect(0, 0, W, H, 0, Kx.grad(180, 0x8C3C0528, 0xD1080218));
        List<Text> texts = KxHost.fieldsOf(s, Text.class);            // message (may be null -> skipped), scoreText, title
        String message = "", score = "";
        for (Text t : texts) {
            if (t == s.getTitle()) continue;
            List<String> k = KxHost.keys(t);
            if (k.contains("deathScreen.score.value")) score = t.getString();
            else if (message.isEmpty()) message = t.getString();
        }
        Kx.enter(age, .5f, 12, .97f, W / 2, 260);
        KxBigText.drawCentered(s.getTitle().getString(), W / 2, 190, 84, .04f, true, 0xFFFFFFFF);
        if (!message.isEmpty()) Kx.textC(Kx.fit(message, 1100, 18, 700), W / 2, 190 + 100 + 18, 18, 700, 0xFFF3EEFF, Kx.Font.BODY);
        if (!score.isEmpty()) Kx.textC(score, W / 2, 190 + 100 + 18 + 32, 15, 500, 0xFFE6DEFB, Kx.Font.BODY);
        Kx.endEnter();
        List<ClickableWidget> buttons = KxHost.widgets(s).stream().filter(w -> w instanceof net.minecraft.client.gui.widget.PressableWidget).toList();
        float px = 490 + KxHost.ox(), pw = 460, pad = 26;
        float ph = pad * 2 + buttons.size() * (52 + 14) - 14;
        Kx.enter(age - .08f, .5f, 12, .97f, px + pw / 2, 470 + ph / 2);
        KxHost.panel(px, 470, pw, ph);
        float y = 470 + pad;
        int i = 0;
        for (ClickableWidget b : buttons) {
            if (KxHost.btn("death-" + i, b.getMessage().getString(), px + pad, y, pw - 2 * pad, 52, i == 0, KxHost.active(b))) KxHost.press(b);
            y += 52 + 14;
            i++;
        }
        Kx.endEnter();
    }

    // ------------------------------------------------------------------ Disconnected.dc.html

    private static void disconnected(Screen s, float age) {
        KxHost.background(.45f);
        DisconnectionInfo info = KxHost.field(s, DisconnectionInfo.class);
        String title = s.getTitle().getString(), reason = info != null ? info.reason().getString() : "";
        List<ClickableWidget> buttons = KxHost.widgets(s).stream().filter(w -> w instanceof net.minecraft.client.gui.widget.PressableWidget).toList();
        boolean hasTitle = buttons.stream().anyMatch(b -> KxHost.keys(b.getMessage()).contains("gui.toTitle"));
        float x = 440 + KxHost.ox(), w = 560, pad = 26;
        List<String> lines = Kx.wrap(reason, w - 2 * pad, 15, 500);
        float h = pad + 26 + 14 + 36 + 8 + lines.size() * 22 + 14 + (buttons.size() + (hasTitle ? 0 : 1)) * (52 + 14) - 14 + pad;
        float y = Math.min(250, (Kx.H - h) / 2);
        Kx.enter(age, .5f, 12, .97f, x + w / 2, y + h / 2);
        KxHost.panel(x, y, w, h);
        float cy = y + pad;
        Kx.chip("Connection", x + w / 2 - Kx.chipW("Connection", 11) / 2, cy);
        cy += 26 + 14;
        Kx.textC(Kx.fit(title, w - 2 * pad, 28, 500), x + w / 2, cy, 28, 500, 0xFFFFFFFF, Kx.Font.HEAD);
        cy += 36 + 8;
        for (String l : lines) { Kx.textC(l, x + w / 2, cy, 15, 500, 0xFFD6CCF7, Kx.Font.BODY); cy += 22; }
        cy += 14;
        int i = 0;
        for (ClickableWidget b : buttons) {
            if (KxHost.btn("disc-" + i, b.getMessage().getString(), x + pad, cy, w - 2 * pad, 52, i == 0, KxHost.active(b))) KxHost.press(b);
            cy += 52 + 14;
            i++;
        }
        if (!hasTitle && KxHost.btn("disc-title", "Back to Title Screen", x + pad, cy, w - 2 * pad, 52, false, true))
            KxHost.later(() -> MinecraftClient.getInstance().setScreen(new TitleScreen()));
        Kx.endEnter();
    }
}
