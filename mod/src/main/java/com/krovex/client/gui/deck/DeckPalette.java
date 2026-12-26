package com.krovex.client.gui.deck;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.features.FriendChat;
import com.krovex.client.features.Friends;
import com.krovex.client.features.StreamerMode;
import com.krovex.client.gui.QuickPopupScreen;
import com.krovex.client.gui.deck.DeckModules.Mod;
import com.krovex.client.gui.deck.DeckModules.Setting;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.menu.Pages;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.KxWaypointsScreen;
import com.krovex.client.gui.kx.screens.title.SceneTitle;
import com.krovex.client.hud.HudEditScreen;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyRenderer;
import com.krovex.theme.json.Json;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.option.GameOptionsScreen;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.ServerList;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * "Search everything" (Ctrl+K): what can be found and how well it matches. {@link DeckPaletteScreen} draws it.
 *
 * The key is a normal key binding (K), but a binding knows no Ctrl, so its own press is never used: the keyboard hook
 * asks {@link #globalKey} first, which acts only on Ctrl + that key and then swallows the press. A plain K goes on as if
 * Krovex had no such binding.
 */
public final class DeckPalette {
    private DeckPalette() {}

    static final String CALC = "Calculator", RECENT = "Recent", SUGGESTED = "Suggestions", MODULES = "Modules", SETTINGS = "Module settings",
            PAGES = "Krovex pages", THEMES = "Menu themes", SKIES = "Skies", FRIENDS = "Friends", SERVERS = "Servers", ACTIONS = "Actions";
    private static final int RECENTS = 8;

    private static KeyBinding key;
    private static final List<String> recent = new ArrayList<>();

    /** Once at start. */
    public static void register() {
        key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.palette", InputUtil.Type.KEYSYM,
                InputUtil.GLFW_KEY_K, KrovexClientMod.KROVEX_MENU_KEY.getCategory()));
        Path file = file();
        if (!Files.isRegularFile(file)) return;
        try {
            if (Json.parseObject(ConfigFiles.readText(file)).get("recent") instanceof List<?> l)
                for (Object o : l) if (o instanceof String s && recent.size() < RECENTS) recent.add(s);
        } catch (IOException | RuntimeException e) {
            ConfigFiles.keepBroken(file, e);
        }
    }

    private static Path file() { return KrovexConfigPaths.configDir().resolve("palette-recent.json"); }

    private static CompletableFuture<Void> saving = CompletableFuture.completedFuture(null);

    static void remember(String id) {
        if (id == null || !recent.isEmpty() && recent.get(0).equals(id)) return;
        recent.remove(id);
        recent.add(0, id);
        while (recent.size() > RECENTS) recent.remove(recent.size() - 1);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("recent", new ArrayList<Object>(recent));
        String text = Json.write(out, true);
        Path file = file();
        saving = saving.handleAsync((a, b) -> { ConfigFiles.save(file, text); return null; });
    }

    /** "Ctrl+K" with the key as it is bound now. */
    static String keyText() { return key == null || key.isUnbound() ? "Ctrl+K" : "Ctrl+" + key.getBoundKeyLocalizedText().getString(); }

    // ------------------------------------------------------------------------------------------------ the key

    /** From Keyboard.onKey, before the game and the screen. True = Ctrl + our key: nothing else may see it. */
    public static boolean globalKey(MinecraftClient mc, int action, KeyInput input) {
        if (action != 1 || key == null || !input.hasCtrl() || input.hasAlt() || !key.matchesKey(input)) return false;
        if (mc.getOverlay() != null || mc.options.debugModifierKey.isPressed()) return false;
        if (mc.currentScreen instanceof DeckPaletteScreen open) { open.close(); return true; }
        if (!allowed(mc, mc.currentScreen)) return false;
        mc.setScreen(new DeckPaletteScreen(mc.currentScreen));
        return true;
    }

    /** In game, in the Krovex menu, and on the title, pause and options screens; never while something is being typed. */
    private static boolean allowed(MinecraftClient mc, Screen s) {
        if (s == null) return mc.player != null && mc.world != null;
        if (Kx.confirmOpen() || KxBind.capturing()) return false;
        if (s.getFocused() instanceof TextFieldWidget t && t.isActive()) return false;
        if (s instanceof KxMenuScreen menu) {
            if (!menu.deckShell()) return !Kx.hasFocus() || Kx.focused("menu-search");
            if (DeckState.listeningId != null) return false;
            return DeckState.searchFocused || !Kx.hasFocus() && !DeckConfigs.busy();
        }
        boolean known = s instanceof KxTitleScreen || s instanceof TitleScreen || s instanceof GameMenuScreen || s instanceof OptionsScreen
                || s instanceof GameOptionsScreen && !(s instanceof KeybindsScreen) || s instanceof QuickPopupScreen;
        if (s instanceof KxTitleScreen t && t.lobbyBusy()) return false;
        return known && !Kx.hasFocus();
    }

    // ------------------------------------------------------------------------------------------------ entries

    /** One thing that can be found. */
    static final class Entry {
        final String id, group, title, sub, icon;
        /** Extra words it is found by. */
        String words = "";
        /** Its switch (shown in the row), or null. */
        BooleanSupplier on;
        /** "In use" / a setting's value / null. */
        Supplier<String> note;
        /** Opens its settings card (Tab or the gear), or null. */
        Runnable card;
        Runnable run;
        /** The box stays open after Enter (switches, themes, skies: you see the change behind it). */
        boolean stay;
        /** A colour dot (ARGB) or sky colours instead of the icon. */
        int dot;
        int[] sky;
        int weight;

        // result of the last search
        int score;
        long mark;                                            // bit i = character i of the title matched
        final String low, sublow;

        Entry(String id, String group, String title, String sub, String icon, int weight, Runnable run) {
            this.id = id;
            this.group = group;
            this.title = title;
            this.sub = sub == null ? "" : sub;
            this.icon = icon;
            this.weight = weight;
            this.run = run;
            low = title.toLowerCase(Locale.ROOT);
            sublow = this.sub.toLowerCase(Locale.ROOT);
        }
    }

    private static final String CALC_ICON = "M6 3h12v18H6zM9 7h6M9 12h.01M12 12h.01M15 12h.01M9 16h.01M12 16h.01M15 16h.01",
            FOLDER = "M3 6h6l2 2h10v11H3z", RELOAD = "M20 11a8 8 0 1 0-2.3 6M20 5v6h-6", SERVER = "M4 5h16v6H4zM4 13h16v6H4zM8 8h.01M8 16h.01",
            PIN = "M12 21s7-6.2 7-11a7 7 0 1 0-14 0c0 4.8 7 11 7 11ZM14.5 10a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0Z",
            PERSON = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM4 21a8 8 0 0 1 16 0", EDIT = "M4 20h4L19 9l-4-4L4 16z";

    /** Everything that can be found now. {@code from} = the screen the box was opened on (null = in game). */
    static List<Entry> entries(Screen from) {
        MinecraftClient mc = MinecraftClient.getInstance();
        List<Entry> l = new ArrayList<>(700);
        for (Mod m : DeckModules.all()) {
            String icon = m.icon() == null ? DeckIcons.CAT_UTILITY : m.icon();
            Runnable card = () -> menu(from, menu -> openCard(menu, m.id()));
            Entry e = new Entry("module:" + m.id(), MODULES, m.name(), m.description(), icon, 60, null);
            e.on = () -> DeckModules.enabled(m.id());
            e.run = () -> { Pages.setModule(m.id(), !DeckModules.enabled(m.id())); };
            e.card = card;
            e.stay = true;
            l.add(e);
            if (m.settings() == null) continue;
            int n = 0;
            for (Setting st : m.settings()) {
                n++;
                String label = switch (st) {
                    case DeckModules.Slider s -> s.label();
                    case DeckModules.Bool b -> b.label();
                    case DeckModules.Choice c -> c.label();
                    case DeckModules.Colour c -> c.label();
                    case DeckModules.Picker p -> p.label();
                    case DeckModules.Action a -> a.label();
                };
                if (label == null || label.equals("Reset settings") || label.equals("Position on screen")) continue;
                Entry s = new Entry("setting:" + m.id() + ":" + label, SETTINGS, label, m.name(), icon, -90 - Math.min(n, 20), card);
                s.card = card;
                if (st instanceof DeckModules.Bool b) {
                    s.on = b.get();
                    s.run = () -> b.set().accept(!b.get().getAsBoolean());
                    s.stay = true;
                } else if (st instanceof DeckModules.Slider sl && sl.format() != null) {
                    s.note = () -> sl.format().apply(sl.get().getAsDouble());
                } else if (st instanceof DeckModules.Choice c) {
                    s.note = () -> { int i = c.get().getAsInt(); return i >= 0 && i < c.options().length ? c.options()[i] : ""; };
                    s.words = String.join(" ", c.options()).toLowerCase(Locale.ROOT);
                }
                l.add(s);
            }
        }
        l.add(new Entry("page:Modules", PAGES, "Modules", "Every module and its settings", DeckIcons.page("Modules"), 50, () -> menu(from, m -> m.go("Modules"))));
        for (Mod p : DeckModules.searchPages()) {
            Entry e = new Entry("page:" + p.page(), PAGES, p.name(), p.description(), p.icon(), 50, () -> menu(from, m -> m.go(p.page())));
            e.words = p.page().toLowerCase(Locale.ROOT);
            l.add(e);
            for (String row : DeckModules.ALIASES.getOrDefault(p.page(), List.of())) {
                String tab = DeckModules.settingsTabOf(p.page(), row);
                String to = tab == null ? p.page() : p.page() + DeckModules.SUB_PAGE + tab;
                Entry r = new Entry("row:" + p.page() + ":" + row, PAGES, row, tab == null ? p.name() : p.name() + " > " + tab, p.icon(), -20,
                        () -> menu(from, m -> {
                            if (m.deckShell()) m.go(to);
                            else m.jump(p.page(), tab == null ? null : () -> m.settingsTab = tab);
                        }));
                r.words = DeckModules.ROW_WORDS.getOrDefault(row, "");
                l.add(r);
            }
        }
        for (int i = 0; i < Kx.themeCount() - 1; i++) {                 // the last one is Custom: your own mix, made on the Theme page
            String name = Kx.themeName(i);
            Entry e = new Entry("theme:" + name, THEMES, name, Kx.themeDescription(i), DeckIcons.page("Theme"), 0, () -> {
                KxPrefs p = KxPrefs.get();
                p.theme = name;
                p.save();
            });
            e.words = "theme colour color";
            e.dot = 0xFF000000 | Kx.accentSwatch(Kx.themeLook(i));
            e.note = () -> name.equals(KxPrefs.get().theme) ? "In use" : "";
            e.stay = true;
            l.add(e);
        }
        var skies = KrovexClientMod.skyPresetStore();
        if (skies != null) for (SkyPreset p : skies.all()) {
            Entry e = new Entry("sky:" + p.id(), SKIES, p.isVanilla() ? "Vanilla sky (off)" : p.name(), "Sky", DeckIcons.page("Sky"), 0, () -> Pages.pickSky(p.id()));
            e.words = "sky skies";
            e.sky = SkyRenderer.previewColors(p.kind());
            e.note = () -> {
                SkyPreset now = skies.active();
                boolean used = now != null && (skies.enabled() ? now.id().equals(p.id()) : p.isVanilla());
                return used ? "In use" : "";
            };
            e.stay = true;
            l.add(e);
        }
        if (Friends.on()) for (Friends.Friend f : Friends.friends()) {
            String at = FriendChat.joinOf(f);
            boolean join = f.online() && !at.isEmpty();
            String where = !f.online() ? "Offline" : !join ? "Online" : com.krovex.client.features.FriendWorld.isKey(at) ? "In their own world" : "Playing on " + StreamerMode.address(at);
            boolean visit = !join && LobbyTogether.ways(f.uuid(), f.mutual(), f.online()).visit();
            String lobby = f.online() ? LobbyTogether.line(f.uuid(), f.server()) : "";
            if (!lobby.isEmpty()) where = lobby;
            Entry e = new Entry("friend:" + f.uuid(), FRIENDS, f.name(), where, PERSON, 40,
                    join ? () -> FriendChat.askJoin(at, f.name(), false) : visit ? () -> LobbyTogether.menu(() -> LobbyTogether.visit(f.uuid(), f.name())) : () -> menu(from, m -> m.go("Friends")));
            e.words = "friend";
            if (join || visit) {
                e.card = () -> menu(from, m -> m.go("Friends"));
                e.note = () -> join ? "Join" : "Visit";
            }
            if (visit) e.words = "friend visit lobby";
            l.add(e);
        }
        actions(l, mc, from);
        return l;
    }

    private static void actions(List<Entry> l, MinecraftClient mc, Screen from) {
        Path game = mc.runDirectory.toPath();
        action(l, "shots", "Open screenshot folder", "Your pictures in File Explorer", FOLDER, () -> folder(game.resolve("screenshots")));
        action(l, "packs", "Open resource pack folder", "Drop packs in there", FOLDER, () -> folder(mc.getResourcePackDir()));
        action(l, "game", "Open game folder", "Mods, worlds, configs and logs", FOLDER, () -> folder(game));
        action(l, "reload", "Reload resources", "Loads packs and textures again (F3 + T)", RELOAD, () -> {
            mc.setScreen(from);
            mc.reloadResources();
        });
        if (Friends.on()) {
            boolean open = LobbyTogether.state() != com.krovex.client.lobby.live.LobbyLive.State.OFF, away = com.krovex.client.lobby.live.LobbyLive.visiting();
            action(l, "lobby", !open ? "Open my Lobby" : away ? "Leave this Lobby" : "Close my Lobby", open ? LobbyTogether.title() : "Friends can walk around in it with you", LobbyTogether.I_HOME,
                    open ? LobbyTogether::leave : () -> LobbyTogether.menu(LobbyTogether::open));
        }
        if (mc.world != null) {
            action(l, "waypoints", "Waypoints menu", "Set, rename and delete waypoints", PIN, () -> mc.setScreen(new KxWaypointsScreen(from)));
            if (KrovexClientMod.hudProfileStore() != null)
                action(l, "hud", "Edit HUD on the live game", "Move and resize with the game behind it", EDIT,
                        () -> mc.setScreen(new HudEditScreen(KrovexClientMod.hudProfileStore(), from)));
        } else {
            action(l, "scene", "Scene editor", "Change the title screen's scene", EDIT, () -> {
                SceneTitle.editorOpen = true;
                mc.setScreen(new KxTitleScreen());
            });
        }
    }

    private static void action(List<Entry> l, String id, String title, String sub, String icon, Runnable run) {
        l.add(new Entry("action:" + id, ACTIONS, title, sub, icon, 20, run));
    }

    private static void folder(Path p) {
        try {
            Files.createDirectories(p);
        } catch (IOException ignored) {
            // opening it says what is wrong
        }
        Util.getOperatingSystem().open(p);
    }

    /** The Krovex menu: the one the box was opened on, or a new one that goes back to where you were. */
    private static void menu(Screen from, Consumer<KxMenuScreen> then) {
        KxMenuScreen m = from instanceof KxMenuScreen k ? k : KxMenuScreen.open(from);
        MinecraftClient.getInstance().setScreen(m);
        then.accept(m);
    }

    private static void openCard(KxMenuScreen m, String id) {
        if (!m.showModuleCard(id)) m.jump("Modules", () -> Pages.openModule(m, id));
    }

    /** Your saved servers, read away from the game thread; {@code add} runs on it. */
    static void servers(Screen from, Consumer<List<Entry>> add) {
        MinecraftClient mc = MinecraftClient.getInstance();
        CompletableFuture.supplyAsync(() -> {
            ServerList list = new ServerList(mc);
            list.loadFile();
            return list;
        }).thenAcceptAsync(list -> {
            List<Entry> l = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                ServerInfo s = list.get(i);
                Entry e = new Entry("server:" + s.address, SERVERS, s.name, StreamerMode.address(s.address), SERVER, 30, () -> join(s, from));
                e.words = "server join";
                e.note = () -> "Join";
                l.add(e);
            }
            add.accept(l);
        }, mc);
    }

    private static void join(ServerInfo s, Screen from) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!ServerAddress.isValid(s.address)) { Kx.toastFailed("That server address can't be joined."); return; }
        if (mc.world == null) {
            ConnectScreen.connect(from == null ? new TitleScreen() : from, mc, ServerAddress.parse(s.address), s, false, null);
            return;
        }
        String leave = mc.isInSingleplayer() ? "You will leave the world you are in now." : "You will leave the server you are on now.";
        mc.setScreen(new ConfirmScreen(yes -> {
            if (!yes) { mc.setScreen(from); return; }
            mc.disconnect(ClientWorld.QUITTING_MULTIPLAYER_TEXT);       // the pause menu's Disconnect button
            ConnectScreen.connect(new TitleScreen(), mc, ServerAddress.parse(s.address), s, false, null);
        }, Text.literal("Join " + s.name + "?"), Text.literal(leave), Text.literal("Join"), Text.literal("Cancel")));
    }

    // ------------------------------------------------------------------------------------------------ searching

    /** The rows for what was typed: groups in order of their best hit, best hit first inside each. */
    static List<Entry> search(List<Entry> all, String typed) {
        String q = typed.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        List<Entry> out = new ArrayList<>();
        if (q.isEmpty()) {
            for (String id : recent) for (Entry e : all) if (e.id.equals(id)) { out.add(as(e, RECENT)); break; }
            for (String id : List.of("page:Modules", "page:HUD Editor", "page:Sky", "page:Theme", "page:Cosmetics", "action:waypoints", "action:shots"))
                if (!recent.contains(id)) for (Entry e : all) if (e.id.equals(id)) { out.add(as(e, SUGGESTED)); break; }
            return out;
        }
        Entry sum = calculator(typed);
        if (sum != null) out.add(sum);
        String[] words = q.split(" ");
        Map<String, List<Entry>> groups = new LinkedHashMap<>();
        for (Entry e : all) {
            e.mark = 0;
            int s = score(e, q, words);
            if (s <= 0) continue;
            e.score = s + e.weight - Math.min(30, e.title.length() / 2);
            groups.computeIfAbsent(e.group, g -> new ArrayList<>()).add(e);
        }
        Comparator<Entry> best = Comparator.comparingInt((Entry e) -> -e.score).thenComparing(e -> e.low);
        List<List<Entry>> order = new ArrayList<>(groups.values());
        for (List<Entry> g : order) g.sort(best);
        order.sort(Comparator.comparingInt(g -> -g.get(0).score));
        int top = order.isEmpty() ? 0 : order.get(0).get(0).score;
        for (List<Entry> g : order) {
            int n = 0;
            for (Entry e : g) {
                // next to a real hit, the loose guesses (typos, scattered letters) are only noise
                if (n++ >= 10 || top >= 600 && e.score < 330) break;
                out.add(e);
            }
        }
        return out;
    }

    private static Entry as(Entry e, String group) {
        Entry c = new Entry(e.id, group, e.title, e.sub, e.icon, 0, e.run);
        c.on = e.on;
        c.note = e.note;
        c.card = e.card;
        c.stay = e.stay;
        c.dot = e.dot;
        c.sky = e.sky;
        return c;
    }

    private static int score(Entry e, String q, String[] words) {
        String t = e.low;
        int at = wordStart(t, q);
        if (at >= 0) {
            mark(e, at, q.length());
            return t.length() == q.length() ? 1000 : at == 0 ? 900 : 800;
        }
        // "lowfire" finds "Low Fire"
        int[] map = new int[t.length()];
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.length(); i++) if (Character.isLetterOrDigit(t.charAt(i))) { map[b.length()] = i; b.append(t.charAt(i)); }
        String tight = b.toString(), qt = q.replaceAll("[^\\p{L}\\p{N}]", "");
        if (qt.length() >= 2) {
            at = tight.indexOf(qt);
            if (at >= 0 && starts(t, map[at])) {
                for (int i = at; i < at + qt.length(); i++) mark(e, map[i], 1);
                return 700;
            }
        }
        at = q.length() >= 2 ? t.indexOf(q) : -1;
        if (at >= 0) { mark(e, at, q.length()); return 620; }
        if (words.length > 1) {                                // every word somewhere: "zoom smooth"
            String hay = t + " " + e.sublow + " " + e.words;
            boolean every = true;
            for (String w : words) if (wordStart(hay, w) < 0) { every = false; break; }
            if (every) {
                for (String w : words) { int i = wordStart(t, w); if (i >= 0) mark(e, i, w.length()); }
                return 560;
            }
        }
        if (q.length() >= 2 && wordStart(e.words, q) >= 0) return 430;
        if (q.length() >= 3 && wordStart(e.sublow, q) >= 0) return 350;
        if (qt.length() < 2) return 0;
        int loose = scattered(e, t, qt);
        if (loose > 0) return loose;
        return qt.length() >= 4 ? typo(e, t, qt) : 0;
    }

    private static void mark(Entry e, int from, int n) {
        for (int i = from; i < from + n && i < 64; i++) e.mark |= 1L << i;
    }

    private static boolean starts(String t, int i) { return i == 0 || !Character.isLetterOrDigit(t.charAt(i - 1)); }

    /** Where {@code q} begins a word in t, or -1. */
    private static int wordStart(String t, String q) {
        for (int i = t.indexOf(q); i >= 0; i = t.indexOf(q, i + 1)) if (starts(t, i)) return i;
        return -1;
    }

    /** The letters in order, starting at a word: "lf" finds "Low Fire", "crhr" finds "Crosshair". Big jumps between them don't count. */
    private static int scattered(Entry e, String t, String q) {
        int best = 0;
        long bestMark = 0;
        for (int s = 0; s < t.length(); s++) {
            if (t.charAt(s) != q.charAt(0) || !starts(t, s)) continue;
            int i = s, jumps = 0;
            long m = 1L << Math.min(s, 63);
            boolean ok = true;
            for (int k = 1; k < q.length(); k++) {
                int next = -1;
                // the next letter of this run, else the start of a later word, else any later letter
                if (i + 1 < t.length() && t.charAt(i + 1) == q.charAt(k)) next = i + 1;
                else {
                    for (int j = i + 1; j < t.length(); j++) if (t.charAt(j) == q.charAt(k) && starts(t, j)) { next = j; jumps++; break; }
                    if (next < 0) { next = t.indexOf(q.charAt(k), i + 1); jumps += 3; }
                }
                if (next < 0) { ok = false; break; }
                i = next;
                if (i < 64) m |= 1L << i;
            }
            int score = ok && jumps <= q.length() + 1 ? 420 - jumps * 25 : 0;
            if (score > best) { best = score; bestMark = m; }
        }
        e.mark = bestMark;
        return best;
    }

    /** One or two wrong letters in a word ("spotifi", "corsshair"). */
    private static int typo(Entry e, String t, String q) {
        int allow = q.length() >= 7 ? 2 : 1;
        for (int s = 0; s < t.length(); s++) {
            if (!Character.isLetterOrDigit(t.charAt(s)) || !starts(t, s)) continue;
            if (t.charAt(s) != q.charAt(0)) continue;           // the first letter is nearly always right
            int end = s;
            while (end < t.length() && Character.isLetterOrDigit(t.charAt(end))) end++;
            String w = t.substring(s, end);
            for (int cut = Math.max(3, q.length() - 1); cut <= Math.min(w.length(), q.length() + 1); cut++) {
                int d = distance(q, w.substring(0, cut));
                if (d <= allow) { mark(e, s, cut); return 300 - d * 40; }
            }
        }
        return 0;
    }

    /** Edits between two short words; two swapped letters count as one. */
    private static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) for (int j = 1; j <= b.length(); j++) {
            int same = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
            d[i][j] = Math.min(Math.min(d[i - 1][j], d[i][j - 1]) + 1, d[i - 1][j - 1] + same);
            if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
        }
        return d[a.length()][b.length()];
    }

    // ------------------------------------------------------------------------------------------------ calculator

    private static Entry calculator(String typed) {
        Double v = calculate(typed);
        if (v == null) return null;
        String shown = number(v), sub = "Enter copies it";
        long n = Math.round(v);
        if (n == v && n >= 64 && n < 1_000_000_000L) {
            long stacks = n / 64, rest = n % 64;
            sub = stacks + (stacks == 1 ? " stack" : " stacks") + (rest == 0 ? "" : " + " + rest) + ", Enter copies the number";
        }
        Entry e = new Entry(null, CALC, "= " + shown, sub, CALC_ICON, 0, () -> {
            MinecraftClient.getInstance().keyboard.setClipboard(shown);
            Kx.toast("Copied " + shown);
        });
        e.stay = true;                                        // so "Copied" is seen
        return e;
    }

    private static String number(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return Long.toString((long) v);
        if (Math.abs(v) >= 1e15 || Math.abs(v) < 1e-6) return Double.toString(v);
        return BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** The result of a sum like {@code 64*27}, {@code (3s + 12) / 2} (s = stacks of 64, k = thousands), or null when it is not one. */
    static Double calculate(String text) {
        boolean digit = false, sum = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') digit = true;
            else if (" .()".indexOf(c) < 0) {
                if ("+-*/%^xXsSkK\u00d7\u00f7".indexOf(c) < 0) return null;
                sum = true;
            }
        }
        if (!digit || !sum) return null;
        Sum p = new Sum(text);
        double v = p.plus(0);
        return p.bad || p.left() || Double.isNaN(v) || Double.isInfinite(v) ? null : v;
    }

    /** A small recursive reader: + -, then * / %, then signs, then ^, then numbers and brackets. */
    private static final class Sum {
        final String s;
        int i;
        boolean bad;

        Sum(String s) { this.s = s; }

        char peek() {
            while (i < s.length() && s.charAt(i) == ' ') i++;
            return i < s.length() ? s.charAt(i) : 0;
        }

        boolean left() { return peek() != 0; }

        double plus(int deep) {
            if (deep > 30) { bad = true; return 0; }
            double v = times(deep);
            while (!bad) {
                char c = peek();
                if (c != '+' && c != '-') return v;
                i++;
                double r = times(deep);
                v = c == '+' ? v + r : v - r;
            }
            return v;
        }

        double times(int deep) {
            double v = sign(deep);
            while (!bad) {
                char c = peek();
                if ("*/%xX\u00d7\u00f7".indexOf(c) < 0 || c == 0) return v;
                i++;
                double r = sign(deep);
                v = switch (c) { case '/', '\u00f7' -> v / r; case '%' -> v % r; default -> v * r; };
            }
            return v;
        }

        double sign(int deep) {
            boolean minus = false;
            for (char c = peek(); c == '-' || c == '+'; c = peek()) { if (c == '-') minus = !minus; i++; }
            double v = power(deep);
            return minus ? -v : v;
        }

        double power(int deep) {
            if (deep > 30) { bad = true; return 0; }
            double v = atom(deep);
            if (peek() != '^') return v;
            i++;
            boolean minus = peek() == '-';
            if (minus) i++;
            double e = power(deep + 1);
            return Math.pow(v, minus ? -e : e);
        }

        double atom(int deep) {
            double v;
            if (peek() == '(') {
                i++;
                v = plus(deep + 1);
                if (peek() == ')') i++;
                else if (left()) bad = true;                      // "(2+3" while typing is fine
            } else {
                int from = i;
                while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
                try {
                    v = Double.parseDouble(s.substring(from, i));
                } catch (NumberFormatException e) {
                    bad = true;
                    return 0;
                }
            }
            char c = i < s.length() ? s.charAt(i) : 0;
            if (c == 's' || c == 'S') { i++; v *= 64; }
            else if (c == 'k' || c == 'K') { i++; v *= 1000; }
            return v;
        }
    }
}
