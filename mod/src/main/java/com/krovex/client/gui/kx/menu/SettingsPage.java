package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.PopupPreference;
import com.krovex.client.features.CapeSync;
import com.krovex.client.features.Features;
import com.krovex.client.features.Friends;
import com.krovex.client.features.Privacy;
import com.krovex.client.gui.deck.LobbyTogether;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.intro.FilmPreviewScreen;
import com.krovex.client.gui.kx.screens.intro.IntroStyle;
import com.krovex.client.gui.kx.screens.title.SceneTitle;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import com.krovex.client.gui.kx.KxProfiles;
import com.krovex.client.gui.kx.KxSnapshot;
import com.krovex.client.modules.ModuleStateStore;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Settings, laid out like Essential's settings screen: a flat category list with a search box on the left,
 * and a scrollable list of flat rows (title, one-line description, one control) on the right.
 *
 * <p>Every row is declared once in {@link #buildRows} and drawn by one loop. The selected category lives in
 * {@link KxMenuScreen#settingsTab} so other code can deep-link to it.
 *
 * <p>The share dialog statics ({@link #share}, {@link #openShare}, {@link #drawShareWindow}) are also used by
 * ModulesPage and ProfilesPage and must keep their signatures.
 */
final class SettingsPage implements Page {
    static final String GENERAL = "General";
    static final String MENU = "Menu";
    static final String PAUSE = "Pause";
    static final String PRIVACY = "Privacy";
    static final String NOTIFICATIONS = "Notifications";
    static final String ACCESSIBILITY = "Accessibility";
    static final String SHARE = "Share";

    private static final List<Cat> CATS = List.of(
        new Cat(GENERAL, "General", "Menu key, popup, game screens and updates", SettingsUi.IC_GENERAL),
        new Cat(MENU, "Menu", "How the Krovex menu looks", SettingsUi.IC_MENU),
        new Cat(PAUSE, "Pause", "What you see when you pause the game", SettingsUi.IC_PAUSE),
        new Cat(PRIVACY, "Privacy", "What other players see of you and who can write to you", SettingsUi.IC_PRIVACY),
        new Cat(NOTIFICATIONS, "Notifications", "Cards and chat lines about your friends", SettingsUi.IC_BELL),
        new Cat(ACCESSIBILITY, "Accessibility", "Size, contrast and motion", SettingsUi.IC_ACCESS)
    );
    private static final String NOT_AVAILABLE = "Not available right now";
    private static final String FRIENDS_FIRST = "Turn on Krovex friends first";
    private static final String MESSAGE_REQUESTS = "Players who added you can send " + Friends.MESSAGE_REQUESTS + " messages before you accept them";
    private static final String SEARCH_ID = "set2-search";
    /** The row that stands for the list of blocked players ({@link #allRows}). */
    private static final String BLOCKED = "blocked";

    static String share;
    static String shareName = "";
    private static String shareCode = "";
    private static List<String> shareChips = List.of();
    static String shareText = "";
    static KxSnapshot.Parsed shareRes;
    static boolean fileError;
    private static long shareAt;

    /** Menu size while its slider is dragged; committed on release because changing the scale mid-drag breaks hit testing. */
    private int pending = -1;
    private String query = "";
    private List<Row> rows;
    private KxMenuScreen rowsFor;
    /** {@link #rows} with one row per blocked player, and the list and the rows it was made from. */
    private List<Row> shownRows;
    private List<Privacy.Blocked> blocked = List.of(), shownBlocked;
    /** When "Delete my Krovex data" was sent, 0 = no answer is awaited. */
    private static long deletingAt;
    private String shownCat;
    private long catAt = System.nanoTime();
    /** Open dropdown: the row it belongs to, its box this frame, and its option list from the last frame. */
    private Row openDrop;
    private boolean dropSeen;
    private final float[] dropBox = new float[4];
    private float[] dropList;
    /** Width of the rows this frame, and how much taller a {@link #stacked} row is. */
    private float rowW;
    private static final float STACK_H = SettingsUi.CONTROL_H + 6.0F;

    // ---------------------------------------------------------------- row model

    private record Cat(String id, String title, String desc, String icon) {
    }

    /**
     * One setting. {@code unavailable} returns null when the row applies, otherwise the reason shown instead of
     * the description (the row is then dimmed and inert).
     */
    private record Row(String cat, String section, String id, String label, String desc, String keywords, Control control, Supplier<String> unavailable) {
        String reason() {
            return this.unavailable == null ? null : this.unavailable.get();
        }

        boolean searchable() {
            return !(this.control instanceof Note);
        }
    }

    private sealed interface Control permits Toggle, Choice, Slide, Buttons, Note {
    }

    private record Toggle(BooleanSupplier get, Consumer<Boolean> set) implements Control {
    }

    /** {@code side} = a small button left of the list, or null. */
    private record Choice(String[] options, IntSupplier get, IntConsumer set, Btn side) implements Control {
        Choice(String[] options, IntSupplier get, IntConsumer set) {
            this(options, get, set, null);
        }
    }

    /** {@code drag} runs while dragging; {@code release} once when the drag ends (save there). */
    private record Slide(int min, int max, int step, String unit, IntSupplier get, IntConsumer drag, Runnable release) implements Control {
    }

    private record Buttons(List<Btn> list) implements Control {
    }

    private record Btn(Supplier<String> label, SettingsUi.Style style, Runnable run) {
    }

    private record Note() implements Control {
    }

    /** A laid-out list entry: a row, or a small uppercase header when {@code row} is null. */
    private record Item(Row row, String header, float height) {
    }

    private List<Row> buildRows(KxMenuScreen menu) {
        List<Row> l = new ArrayList<>();
        Supplier<String> newMenuOnly = () -> menu.deckShell() ? null : "Only for the new menu style";
        Supplier<String> classicOnly = () -> menu.deckShell() ? "Only for the classic menu style" : null;
        Supplier<String> newPauseOnly = () -> KxPrefs.pauseChoice() == 0 || KxPrefs.pauseChoice() == 4 ? null : "Only for the New and Dock pause screens";

        // General
        l.add(new Row(GENERAL, null, "menu-key", "Menu key", "Opens and closes this menu", "keybind shortcut hotkey open bind",
            buttons(new Btn(SettingsPage::menuKeyLabel, SettingsUi.Style.NORMAL, () -> KxBind.start(KrovexClientMod.KROVEX_MENU_KEY, "Menu key"))),
            () -> KrovexClientMod.KROVEX_MENU_KEY == null ? NOT_AVAILABLE : null));
        l.add(new Row(GENERAL, null, "quick-popup", "Quick popup", "The menu key opens a small popup first, not the full menu", "popup shortcut quick menu",
            new Toggle(() -> {
                PopupPreference pp = KrovexClientMod.popupPreference();
                return pp != null && pp.showQuickPopup();
            }, v -> {
                PopupPreference pp = KrovexClientMod.popupPreference();
                if (pp != null) {
                    pp.setShowQuickPopup(v);
                    pp.save(KrovexConfigPaths.popupPreferenceFile());
                }
            }),
            () -> KrovexClientMod.popupPreference() == null ? NOT_AVAILABLE : null));
        l.add(new Row(GENERAL, null, "screens", "Krovex screens", "Use Krovex's own title, options and other screens", "custom menu title screen options vanilla minecraft",
            pref(p -> p.customMenu, (p, v) -> p.customMenu = v), null));
        l.add(new Row(GENERAL, null, "chat", "Custom chat", "Use the Krovex chat instead of Minecraft's own", "chat messages vanilla",
            pref(p -> p.customChat, (p, v) -> p.customChat = v), null));
        l.add(new Row(GENERAL, null, "intro", "Play launch intro", "Show the Krovex loading screen when the game starts", "intro logo startup splash animation",
            pref(p -> p.playIntro, (p, v) -> p.playIntro = v), null));
        l.add(new Row(GENERAL, null, "intro-style", "Loading screen", "Plays while the game starts",
            "loading screen intro startup start splash animation film video logo blocks mace gate classic old watch preview " + String.join(" ", IntroStyle.LABELS),
            new Choice(IntroStyle.LABELS, IntroStyle::choice, IntroStyle::setChoice,
                new Btn(() -> "Watch", SettingsUi.Style.NORMAL, () -> watchIntro(menu))),
            () -> !KxPrefs.get().customMenu ? "Turn on Krovex screens first" : !KxPrefs.get().playIntro ? "Turn on Play launch intro first" : null));
        l.add(new Row(GENERAL, null, "sounds", "Click sounds", "Soft sound on clicks and switches", "sound audio click ui",
            pref(p -> p.clickSounds, (p, v) -> p.clickSounds = v), null));
        l.add(new Row(GENERAL, null, "auto-update", "Auto-update", "Gets new versions by itself. They install when you close the game", "update version download",
            new Toggle(() -> {
                ModuleStateStore mods = KrovexClientMod.moduleStateStore();
                return mods != null && mods.stateFor("auto-update").enabled();
            }, v -> {
                ModuleStateStore mods = KrovexClientMod.moduleStateStore();
                if (mods != null) {
                    mods.stateFor("auto-update").setEnabled(v);
                    mods.save();
                }
            }),
            () -> KrovexClientMod.moduleStateStore() == null ? NOT_AVAILABLE : null));
        l.add(new Row(GENERAL, "Danger zone", "reset", "Reset everything", "Modules, keys, sky, theme and HUD go back to default", "reset default restore clear",
            buttons(new Btn(() -> "Reset", SettingsUi.Style.DANGER, () -> Kx.confirmReset(
                "Everything in Krovex goes back to default: modules, keys, sky, theme and HUD.", () -> {
                    ResetAll.run();
                    menu.settingsTab = GENERAL;
                }))),
            null));

        // Menu
        l.add(new Row(MENU, null, "menu-style", "Menu style", "The new card menu, or the classic menu with a sidebar", "classic new layout look",
            new Choice(new String[]{"New", "Classic"}, () -> "classic".equals(KxPrefs.get().menuStyle) ? 1 : 0, i -> setMenuStyle(menu, i)), null));
        l.add(new Row(MENU, null, "theme", "Theme and colours", "Themes, accent colour, fonts and HUD colours", "theme colour color accent font hud look",
            buttons(new Btn(() -> "Open", SettingsUi.Style.NORMAL, () -> menu.go("Theme"))), null));
        l.add(new Row(MENU, "New menu", "deck-sidebar", "Sidebar instead of tabs", "Show every page in a list on the left", "sidebar tabs navigation layout",
            pref(p -> p.deckSidebar, (p, v) -> p.deckSidebar = v), newMenuOnly));
        l.add(new Row(MENU, "New menu", "deck-accent", "Accent", "Highlight colour of the new menu. Used with the Purple Glass theme", "accent colour color violet blue purple",
            new Choice(new String[]{"Violet", "Blue"}, () -> "blue".equals(KxPrefs.get().deckAccent) ? 1 : 0, i -> {
                KxPrefs p = KxPrefs.get();
                p.deckAccent = i == 1 ? "blue" : "violet";
                p.save();
            }), newMenuOnly));
        l.add(new Row(MENU, "New menu", "deck-strong", "Strong glass", "Brighter see-through glass and shiny buttons", "glass glossy transparent shiny",
            pref(p -> p.deckStrongGlass, (p, v) -> p.deckStrongGlass = v), newMenuOnly));
        l.add(new Row(MENU, "Classic menu", "classic-opacity", "Classic menu opacity", "How solid the classic menu background is", "opacity background transparent see-through",
            new Slide(0, 100, 1, "%", () -> KxPrefs.get().backgroundOpacity, v -> KxPrefs.get().backgroundOpacity = v, () -> KxPrefs.get().save()), classicOnly));
        l.add(new Row(MENU, "Title screen", "title-style", "Title screen", "Lobby is a 3D place where you stand with your friends under your sky, Scene a Minecraft landscape you can change, Gateway a stone hall that opens onto your sky, Dock your player with the buttons in a bar. Or the classic Krovex title, or Minecraft's own",
            "title main menu start screen lobby friends campfire scene gateway dock bar player hall landscape background vanilla classic",
            new Choice(TitleStyle.LABELS, TitleStyle::choice, TitleStyle::setChoice),
            () -> KxPrefs.get().customMenu ? null : "Turn on Krovex screens in General first"));
        l.add(new Row(MENU, "Title screen", "title-scene", "Edit scene", "A real screenshot or a block world: land, trees, time of day and weather", "scene screenshot photo block world style landscape trees time day night weather sunset background customize",
            buttons(new Btn(() -> "Open", SettingsUi.Style.NORMAL, SettingsPage::openSceneEditor)),
            () -> !KxPrefs.get().customMenu || !TitleStyle.landscape() ? "Only for the Scene and Dock title screens"
                : MinecraftClient.getInstance().world != null ? "Open it from the title screen" : null));
        l.add(new Row(MENU, "Title screen", "lobby-servers", "Save server spawns for the Lobby", "The spawn of a server you join becomes a place of the Lobby title. Only its blocks, only on this PC, for your last 24 servers", "lobby server spawn place multiplayer world",
            pref(p -> p.lobbyServers, (p, v) -> p.lobbyServers = v), null));
        l.add(new Row(MENU, "Title screen", "lobby-sounds", "Lobby sounds", "Quiet sounds of steps and things in the Lobby", "lobby sound volume quiet mute",
            pref(p -> p.lobbySounds, (p, v) -> p.lobbySounds = v), null));

        // Pause
        l.add(new Row(PAUSE, null, "pause-style", "Pause screen", "New, the classic Krovex one, Minecraft's own, Spotlight or Dock", "pause escape menu vanilla spotlight camera dock bar custom pause appearance",
            new Choice(com.krovex.client.gui.kx.screens.pause.PauseStyle.LABELS, KxPrefs::pauseChoice, KxPrefs::setPauseChoice), null));
        l.add(new Row(PAUSE, "Parts of the New and Dock pause screens", "pause-media", "Media card", "The song that is playing, with play, pause and skip", "music spotify song media",
            pref(p -> p.pauseMedia, (p, v) -> p.pauseMedia = v), newPauseOnly));
        l.add(new Row(PAUSE, "Parts of the New and Dock pause screens", "pause-perf", "Performance card", "FPS and CPU use", "fps cpu performance",
            pref(p -> p.pausePerf, (p, v) -> p.pausePerf = v), newPauseOnly));
        l.add(new Row(PAUSE, "Parts of the New and Dock pause screens", "pause-player", "Player card", "Your head and name. Click it for your stats", "player skin head stats",
            pref(p -> p.pausePlayer, (p, v) -> p.pausePlayer = v), newPauseOnly));

        // Privacy
        Supplier<String> friendsOnly = () -> Friends.on() ? null : FRIENDS_FIRST;
        l.add(new Row(PRIVACY, null, "friends-on", "Krovex friends", "Add players by name, see when they are online, chat and play together", "friends social party chat online turn off",
            new Toggle(Friends::on, v -> {
                setFlag("friends", v);
                if (v) {
                    Friends.refresh();
                }
            }), () -> KrovexClientMod.moduleStateStore() == null ? NOT_AVAILABLE : null));
        l.add(new Row(PRIVACY, null, "appear-offline", "Appear offline", "Friends see you as offline. Chat and parties keep working", "invisible hidden hide status online privacy friends",
            choice(Privacy.Choice.APPEAR_OFFLINE), SettingsPage::serverReason));
        l.add(new Row(PRIVACY, null, "show-server", "Show my server to friends", "Friends who added you back see which server you play on", "server address where playing privacy friends",
            flag("friendsServer", true), friendsOnly));
        l.add(new Row(PRIVACY, null, "lobby-walk-in", LobbyTogether.WALK_IN, "Friends come into your open Lobby without an invite", "lobby together visit walk in invite open friends privacy",
            new Toggle(com.krovex.client.lobby.live.LobbyLive::walkIn, LobbyTogether::walkIn), friendsOnly));
        l.add(new Row(PRIVACY, null, "share-cosmetics", "Share my cosmetics and see others'", "Krovex players see your cape, wings, hat, pet and animations, and you see theirs", "cosmetics cape wings hat pet emote animations online share privacy",
            flag("online", true), () -> KrovexClientMod.moduleStateStore() == null ? NOT_AVAILABLE : null));
        l.add(new Row(PRIVACY, "Who can ask you", "take-requests", "Take friend requests", "Off: players you have not added can't send you a request", "friend request add stranger privacy",
            choice(Privacy.Choice.FRIEND_REQUESTS), SettingsPage::serverReason));
        l.add(new Row(PRIVACY, "Who can ask you", "take-messages", "Take message requests", MESSAGE_REQUESTS, "message request chat stranger dm privacy",
            choice(Privacy.Choice.MESSAGE_REQUESTS), SettingsPage::serverReason));
        l.add(new Row(PRIVACY, "Blocked players", BLOCKED, "Blocked players", "Nobody is blocked. To block somebody, open their profile on the Friends page", "block blocked unblock list ban privacy",
            buttons(), () -> {
                String no = serverReason();
                return no != null ? no : Privacy.blockedKnown() ? null : "Loading...";
            }));
        l.add(new Row(PRIVACY, "Your data", "delete-data", "Delete my Krovex data", "Removes what the Krovex server keeps about this account", "delete remove erase data account privacy gdpr forget",
            buttons(new Btn(() -> "Delete", SettingsUi.Style.DANGER, SettingsPage::askDelete)),
            () -> deleting() ? "Deleting..." : CapeSync.localOnly() ? "This account is not on the Krovex server" : null));

        // Notifications
        l.add(new Row(NOTIFICATIONS, null, "note-friends", "Friend comes online or writes", "A card in the corner when a friend comes online or sends you a message", "notification toast card friend online message",
            flag("friendsNotify", true), friendsOnly));
        l.add(new Row(NOTIFICATIONS, null, "note-chat", "Friend messages in chat", "Messages and invites from friends also show as a chat line. Only you see it", "notification chat line message friend",
            flag("friendsChat", true), friendsOnly));
        l.add(new Row(NOTIFICATIONS, "Requests", "note-asks", "Friend requests", "A card when somebody wants to be your friend, or accepts your request", "notification toast card friend request accepted",
            flag("friendsAskNotify", true), friendsOnly));
        l.add(new Row(NOTIFICATIONS, "Requests", "note-messages", "Message requests", "A card when somebody writes to you with their friend request", "notification toast card message request",
            flag("friendsRequestNotify", true), friendsOnly));
        l.add(new Row(NOTIFICATIONS, "Requests", "note-take-messages", "Take message requests", MESSAGE_REQUESTS, "message request chat stranger dm turn off",
            choice(Privacy.Choice.MESSAGE_REQUESTS), SettingsPage::serverReason));

        // Accessibility
        l.add(new Row(ACCESSIBILITY, null, "menu-size", "Menu size", "Scales the menu and every Krovex screen. Applies when you let go", "scale size zoom ui gui bigger smaller",
            new Slide(80, 130, 5, "%", this::pendingScale, v -> this.pending = v, this::commitScale), null));
        l.add(new Row(ACCESSIBILITY, null, "larger-text", "Larger text", "Bigger descriptions and buttons everywhere", "text font size readable",
            pref(p -> p.largerText, (p, v) -> p.largerText = v), null));
        l.add(new Row(ACCESSIBILITY, null, "contrast", "High contrast", "Stronger borders and darker panels", "contrast borders visibility",
            pref(p -> p.highContrast, (p, v) -> p.highContrast = v), null));
        l.add(new Row(ACCESSIBILITY, null, "adaptive-text", "Adaptive HUD text", "HUD text turns dark over bright blocks and light over dark ones",
            "hud text colour color contrast readable snow sky bright dark black white fps ping",
            pref(p -> p.hudAdaptiveText, (p, v) -> p.hudAdaptiveText = v), null));
        l.add(new Row(ACCESSIBILITY, null, "colour-blind", "Colour-blind friendly", "ON and OFF text on switches, and a mark on key conflicts", "color colour blind on off",
            pref(p -> p.colourBlind, (p, v) -> p.colourBlind = v), null));
        l.add(new Row(ACCESSIBILITY, null, "reduce-anim", "Reduce animations", "Turn off menu motion and fades", "motion animation fade sensitivity",
            pref(p -> p.reduceAnimations, (p, v) -> p.reduceAnimations = v), null));
        // Minecraft's own option, not a second one: Features.noFlashing() reads the same value
        l.add(new Row(ACCESSIBILITY, null, "no-flashing", "No flashing", "No lightning flashes. Same as Minecraft's Hide Sky Flashes",
            "flash flashing lightning thunder strobe epilepsy photosensitive hide",
            new Toggle(com.krovex.client.features.Features::noFlashing, v -> {
                var options = MinecraftClient.getInstance().options;
                options.getHideLightningFlashes().setValue(v);
                options.write();
            }), null));
        l.add(new Row(ACCESSIBILITY, null, "reduce-blur", "Reduce blur", "Solid panels instead of glass blur. Better FPS on slower PCs", "blur glass fps performance solid",
            pref(p -> p.reduceBlur, (p, v) -> p.reduceBlur = v), null));

        return l;
    }

    private static Toggle pref(Predicate<KxPrefs> get, BiConsumer<KxPrefs, Boolean> set) {
        return new Toggle(() -> get.test(KxPrefs.get()), v -> {
            KxPrefs p = KxPrefs.get();
            set.accept(p, v);
            p.save();
        });
    }

    /** A switch of the "capes" module state (friends and cosmetics live there). */
    private static Toggle flag(String key, boolean normal) {
        return new Toggle(() -> Features.flag("capes", key, normal), v -> setFlag(key, v));
    }

    private static void setFlag(String key, boolean on) {
        ModuleStateStore mods = KrovexClientMod.moduleStateStore();
        if (mods != null) {
            mods.stateFor("capes").setFlag(key, on);
            mods.save();
        }
    }

    /** A switch the Krovex server keeps, so it counts in every instance. */
    private static Toggle choice(Privacy.Choice c) {
        return new Toggle(() -> Privacy.get(c), v -> Privacy.set(c, v));
    }

    /** Why the choices the server keeps can't be changed now, null = they can. */
    private static String serverReason() {
        if (!Friends.on()) {
            return FRIENDS_FIRST;
        } else if (Privacy.known()) {
            return null;
        } else if (CapeSync.localOnly()) {
            return "This account is not on the Krovex server";
        } else {
            return CapeSync.connection() == CapeSync.Conn.NOT_CONNECTED ? "Not connected to the Krovex server right now" : "Waiting for the Krovex server...";
        }
    }

    private static boolean deleting() {
        return deletingAt != 0L && System.nanoTime() - deletingAt < 60_000_000_000L;
    }

    private static void askDelete() {
        Kx.confirmDanger("Delete your Krovex data?",
            "The Krovex server forgets this account: your name, friends, messages, cosmetics, blocked players, privacy choices and when you were last online. "
                + "Friends and sharing cosmetics are turned off here. Your friends are not told. Who you let into a world you hosted stays saved until you host again. This can't be undone.",
            "Yes, delete", () -> {
                deletingAt = System.nanoTime();
                Privacy.deleteMyData(problem -> {
                    deletingAt = 0L;
                    if (problem == null || problem.isEmpty()) {
                        Kx.toast("Your Krovex data is deleted");
                    } else {
                        Kx.toastFailed(problem);
                    }
                });
            });
    }

    /** The rows of every category, with the blocked players in place of their row. {@code ask} = the list is on screen. */
    private List<Row> allRows(boolean ask) {
        if (ask && Friends.on()) {
            if (!Privacy.known()) {
                Friends.pageOpen();             // the choices come with the friends list
            }

            this.blocked = Privacy.blocked();
        } else if (!Friends.on()) {
            this.blocked = List.of();
        }

        if (this.shownRows != null && this.blocked.equals(this.shownBlocked)) {
            return this.shownRows;
        }

        List<Row> out = new ArrayList<>();
        for (Row r : this.rows) {
            if (!r.id().equals(BLOCKED) || this.blocked.isEmpty()) {
                out.add(r);
                continue;
            }

            for (Privacy.Blocked b : this.blocked) {
                out.add(new Row(r.cat(), r.section(), BLOCKED + "-" + b.uuid(), b.name(), "Can't add you or write to you. They are not told", r.keywords(),
                    buttons(new Btn(() -> "Unblock", SettingsUi.Style.NORMAL, () -> {
                        Privacy.unblock(b.uuid());
                        Kx.toast(b.name() + " is no longer blocked", b.uuid());
                    })), SettingsPage::serverReason));
            }
        }

        this.shownBlocked = List.copyOf(this.blocked);
        this.shownRows = out;
        return out;
    }

    private static Buttons buttons(Btn... list) {
        return new Buttons(List.of(list));
    }

    private static String menuKeyLabel() {
        KeyBinding key = KrovexClientMod.KROVEX_MENU_KEY;
        return KxBind.capturing(key) && key != null ? "Press a key…" : KxBind.name(key);
    }

    private static void setMenuStyle(KxMenuScreen menu, int i) {
        KxPrefs p = KxPrefs.get();
        String next = i == 1 ? "classic" : "new";
        if (next.equals(p.menuStyle)) {
            return;
        }

        p.menuStyle = next;
        p.save();
        Screen parent = menu.parent();
        MinecraftClient.getInstance().send(() -> {
            KxMenuScreen reopened = KxMenuScreen.open(parent, "Settings");
            reopened.settingsTab = MENU;
            MinecraftClient.getInstance().setScreen(reopened);
        });
    }

    private int pendingScale() {
        return this.pending > 0 ? this.pending : KxPrefs.get().menuScale;
    }

    private void commitScale() {
        KxPrefs p = KxPrefs.get();
        if (this.pending > 0) {
            p.menuScale = this.pending;
        }

        this.pending = -1;
        p.save();
    }

    // ---------------------------------------------------------------- Page

    /** "import" = the paste box; "export" = the settings in use right now, sent under {@code name}. */
    static void openShare(String kind, String name) {
        openShare(kind, name, "export".equals(kind) ? KxSnapshot.capture(name == null || name.isEmpty() ? "My setup" : name, true) : null);
    }

    /** Share a config from its card: its own contents, also when it is not the active one. */
    static void openShareConfig(String name) {
        openShare("export", name, KxProfiles.shared(name));
    }

    private static void openShare(String kind, String name, Map<String, Object> snap) {
        shareCode = snap == null ? "" : KxSnapshot.encode(snap);       // once here: the window is drawn every frame
        shareChips = snap == null ? List.of() : KxSnapshot.chips(snap);
        share = kind;
        shareName = name == null ? "" : name;
        shareText = "";
        shareRes = null;
        fileError = false;
        shareAt = System.nanoTime();
    }

    @Override
    public boolean modal() {
        return share != null;
    }

    @Override
    public boolean escape() {
        if (share != null) {
            share = null;
            return true;
        } else if (this.openDrop != null) {
            this.closeDrop();
            return true;
        } else if (!this.query.isEmpty()) {
            this.query = "";
            return true;
        } else {
            return false;
        }
    }

    @Override
    public void shown() {
        this.closeDrop();
    }

    private static String category(String tab) {
        for (Cat c : CATS) {
            if (c.id().equals(tab)) {
                return c.id();
            }
        }

        return GENERAL;
    }

    private static Cat cat(String id) {
        for (Cat c : CATS) {
            if (c.id().equals(id)) {
                return c;
            }
        }

        return CATS.get(0);
    }

    private void closeDrop() {
        this.openDrop = null;
        this.dropList = null;
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        if (this.rows == null || this.rowsFor != menu) {
            this.rows = this.buildRows(menu);
            this.rowsFor = menu;
            this.shownRows = null;
        }

        boolean deck = menu.deckShell();
        String cat = category(menu.settingsTab);
        if (!cat.equals(menu.settingsTab)) {
            menu.settingsTab = cat;
        }

        if (!cat.equals(this.shownCat)) {
            if (this.shownCat != null) {
                this.catAt = System.nanoTime();
            }

            this.shownCat = cat;
            this.closeDrop();
        }

        if (share != null) {
            this.closeDrop();
        }

        // A press anywhere but the open list closes it. The page is occluded while the list is open, so that press does nothing else.
        if (this.openDrop != null && Kx.pressPending() && !this.inDropList(Kx.pressX(), Kx.pressY())) {
            this.closeDrop();
        }

        this.dropSeen = false;
        float colW = w < 560.0F ? Math.max(120.0F, w * 0.28F) : Math.max(150.0F, Math.min(200.0F, w * 0.2F));
        float gap = w < 640.0F ? 12.0F : 18.0F;
        this.drawSidebar(menu, x, y, colW, h, cat, deck);
        this.drawContent(x + colW + gap, y, w - colW - gap, h, t, cat, deck);
        this.dropdownLayer(x, y, w, h);
        if (this.openDrop != null) {
            Kx.occlude(x, y, w, h);
        }

        if (share != null) {
            Kx.overlay(() -> drawShareWindow(menu));
        }
    }

    private boolean inDropList(float px, float py) {
        float[] r = this.dropList;
        return r != null && px >= r[0] && py >= r[1] && px < r[0] + r[2] && py < r[1] + r[3];
    }

    // ---------------------------------------------------------------- left column

    private void drawSidebar(KxMenuScreen menu, float x, float y, float w, float h, String cat, boolean deck) {
        SettingsUi.panel(x, y, w, h);
        float pad = 10.0F;
        float fx = x + pad;
        float fy = y + pad;
        float fw = w - 2.0F * pad;
        float fh = Math.max(32.0F, Kx.sz(14.0F) + 16.0F);
        boolean hasText = !this.query.isEmpty();
        // The clear button is hit-tested before the field so it wins the press; it is drawn after it.
        boolean clear = hasText && Kx.area("set2-search-clear", fx + fw - fh, fy, fh, fh);
        String before = this.query;
        this.query = Kx.field(SEARCH_ID, this.query, "Search settings", fx, fy, fw, fh, 8.0F, Kx.solid(SettingsUi.controlFill()), 40);
        if (clear) {
            this.query = "";
        }

        if (hasText && SettingsUi.mouseIn(fx + fw - fh, fy, fh, fh) && Kx.over(fx + fw - fh, fy, fh, fh)) {
            Kx.rect(fx + fw - fh + 5.0F, fy + 5.0F, fh - 10.0F, fh - 10.0F, 6.0F, 0x14FFFFFF);
        }

        Kx.icon(hasText ? SettingsUi.IC_CLOSE : SettingsUi.IC_SEARCH, fx + fw - fh + (fh - 14.0F) / 2.0F, fy + (fh - 14.0F) / 2.0F, 14.0F, 2.2F, SettingsUi.descText());
        if (!this.query.equals(before)) {
            Kx.scrollTo("set2-list-search", 0.0F);
            this.closeDrop();
        }

        boolean searching = !this.query.isBlank();
        float ts = Kx.sz(13.0F);
        float rh = ts + 22.0F;
        float cy = fy + fh + 12.0F;
        float bx = x + 6.0F;
        float bw = w - 12.0F;

        for (Cat c : CATS) {
            String id = "set2-cat-" + c.id();
            boolean active = !searching && c.id().equals(cat);
            boolean over = Kx.hover(id, bx, cy, bw, rh);
            float hv = Kx.fade(id + "#h", over && !active, 0.12F);
            if (active) {
                Kx.rect(bx, cy, bw, rh, 7.0F, 0x1AFFFFFF);
                Kx.rectRaw(bx, cy + 8.0F, 3.0F, rh - 16.0F, 1.5F, SettingsUi.accent(deck));
            } else {
                SettingsUi.hoverFill(bx, cy, bw, rh, 7.0F, hv);
            }

            int tc = active ? -1 : SettingsUi.navText();
            Kx.icon(c.icon(), bx + 14.0F, cy + (rh - 16.0F) / 2.0F, 16.0F, 1.8F, tc);
            int weight = active ? 700 : 500;
            Kx.textBox(Kx.fit(c.title(), bw - 48.0F, ts, weight), bx + 40.0F, SettingsUi.mid(cy, rh, ts), ts, weight, tc);
            if (Kx.area(id, bx, cy, bw, rh)) {
                menu.settingsTab = c.id();
                if (searching) {
                    this.query = "";
                }

                if (Kx.focused(SEARCH_ID)) {
                    Kx.clearFocus();
                }

                this.closeDrop();
            }

            cy += rh + 2.0F;
        }
    }

    // ---------------------------------------------------------------- right side

    private void drawContent(float x, float y, float w, float h, float t, String cat, boolean deck) {
        String q = this.query.trim().toLowerCase(Locale.ROOT);
        boolean searching = !q.isEmpty();
        this.rowW = w;
        List<Item> items = searching ? this.searchItems(q) : this.categoryItems(cat);
        float since = Math.min(t, (System.nanoTime() - this.catAt) / 1.0E9F);
        Kx.enter(since, 0.3F, 6.0F, 1.0F, x + w / 2.0F, y + h / 2.0F);

        try {
            String title;
            String desc;
            if (searching) {
                long n = items.stream().filter(i -> i.row() != null).count();
                title = "Search results";
                desc = n == 0 ? "Nothing found" : n == 1 ? "1 setting found" : n + " settings found";
            } else {
                Cat c = cat(cat);
                title = c.title();
                desc = c.desc();
            }

            Kx.text(Kx.fit(title, w - 8.0F, 20.0F, 700), x + 2.0F, y + 4.0F, 20.0F, 700, -1);
            float ds = Kx.sz(13.0F);
            Kx.text(Kx.fit(desc, w - 8.0F, ds, 500), x + 2.0F, y + 32.0F, ds, 500, SettingsUi.descText());
            float headerH = 32.0F + ds + 16.0F;
            float ly = y + headerH;
            float lh = h - headerH;
            if (lh <= 0.0F) {
                return;
            }

            if (items.isEmpty()) {
                this.emptyState(x, ly, w, lh);
                return;
            }

            float contentH = 4.0F;
            for (Item it : items) {
                contentH += it.height();
            }

            // rows use the full column; the scrollbar (x + w + 3) sits in the margin outside it, like the other pages
            float off = Kx.beginScroll(searching ? "set2-list-search" : "set2-list-" + cat, x, ly, w + 8.0F, lh, contentH);

            try {
                float iy = ly - off;
                float iw = w;
                for (Item it : items) {
                    if (it.row() == null) {
                        SettingsUi.section(it.header(), x + 4.0F, iy + it.height() - 19.0F);
                    } else {
                        this.drawRow(it.row(), x, iy, iw, rowHeight(it.row()), deck);
                    }

                    iy += it.height();
                }
            } finally {
                Kx.endScroll();
            }
        } finally {
            Kx.endEnter();
        }
    }

    private void emptyState(float x, float y, float w, float h) {
        float cx = x + w / 2.0F;
        float cy = y + Math.min(h / 2.0F, 120.0F);
        Kx.icon(SettingsUi.IC_SEARCH, cx - 14.0F, cy - 44.0F, 28.0F, 1.8F, SettingsUi.sectionText());
        String msg = "No settings match “" + this.query.trim() + "”";
        Kx.textC(Kx.fit(msg, w - 24.0F, 15.0F, 700), cx, cy, 15.0F, 700, -1, Kx.Font.BODY);
        Kx.textC("Try another word, like “sound” or “pause”", cx, cy + 24.0F, Kx.sz(13.0F), 500, SettingsUi.descText(), Kx.Font.BODY);
    }

    private float rowHeight(Row r) {
        if (r.control() instanceof Note) {
            return Kx.sz(12.0F) + 18.0F;
        }

        return Math.max(54.0F, Kx.sz(14.0F) + Kx.sz(12.0F) + 30.0F) + (this.stacked(r) ? STACK_H : 0.0F);
    }

    private Item row(Row r) {
        return new Item(r, null, rowHeight(r) + 6.0F);
    }

    private static Item header(String label, boolean first) {
        return new Item(null, label.toUpperCase(Locale.ROOT), first ? 22.0F : 34.0F);
    }

    private List<Item> categoryItems(String cat) {
        List<Item> out = new ArrayList<>();
        String section = null;

        for (Row r : this.allRows(cat.equals(PRIVACY) || cat.equals(NOTIFICATIONS))) {
            if (r.cat().equals(cat)) {
                if (r.section() != null && !r.section().equals(section)) {
                    out.add(header(r.section(), out.isEmpty()));
                }

                section = r.section();
                out.add(row(r));
            }
        }

        return out;
    }

    private List<Item> searchItems(String q) {
        String[] words = q.split("\\s+");
        List<Item> out = new ArrayList<>();
        List<Row> rows = this.allRows(this.rows.stream().anyMatch(r -> r.id().equals(BLOCKED) && r.searchable() && matches(r, words)));

        for (Cat c : CATS) {
            boolean any = false;

            for (Row r : rows) {
                if (r.cat().equals(c.id()) && r.searchable() && matches(r, words)) {
                    if (!any) {
                        out.add(header(c.title(), out.isEmpty()));
                        any = true;
                    }

                    out.add(row(r));
                }
            }
        }

        return out;
    }

    private static boolean matches(Row r, String[] words) {
        String hay = (r.label() + " " + r.desc() + " " + r.keywords() + " " + (r.section() == null ? "" : r.section())).toLowerCase(Locale.ROOT);

        for (String word : words) {
            if (!word.isEmpty() && !hay.contains(word)) {
                return false;
            }
        }

        return true;
    }

    private static float controlWidth(Control c, float rowW) {
        if (c instanceof Toggle) {
            return SettingsUi.SWITCH_W;
        } else if (c instanceof Choice ch) {
            return choiceWidth(rowW) + (ch.side() == null ? 0.0F : SettingsUi.buttonW(ch.side().label().get()) + 8.0F);
        } else if (c instanceof Slide) {
            return Math.clamp(rowW * 0.3F, 150.0F, 250.0F);
        } else if (c instanceof Buttons b) {
            float sum = 0.0F;

            for (Btn btn : b.list()) {
                sum += SettingsUi.buttonW(btn.label().get()) + 8.0F;
            }

            return Math.max(0.0F, sum - 8.0F);
        } else {
            return 0.0F;
        }
    }

    /** Width of the closed list itself. */
    private static float choiceWidth(float rowW) {
        return Math.clamp(rowW * 0.24F, 120.0F, 170.0F);
    }

    /** A list with a button beside it goes below its words in a row too narrow for both. */
    private boolean stacked(Row r) {
        if (!(r.control() instanceof Choice c) || c.side() == null) {
            return false;
        }

        String reason = r.reason();
        float text = Math.max(Kx.textW(r.label(), Kx.sz(14.0F), 700), Kx.textW(reason == null ? r.desc() : reason, Kx.sz(12.0F), 500));
        return text + 2.0F + 16.0F + controlWidth(c, this.rowW) > this.rowW - 32.0F;
    }

    private void drawRow(Row r, float x, float y, float w, float h, boolean deck) {
        String id = "set2-" + r.id();
        if (r.control() instanceof Note) {
            float ds = Kx.sz(12.0F);
            Kx.icon(SettingsUi.IC_INFO, x + 4.0F, y + (h - 14.0F) / 2.0F, 14.0F, 2.0F, SettingsUi.sectionText());
            Kx.textBox(Kx.fit(r.desc(), w - 30.0F, ds, 500), x + 26.0F, SettingsUi.mid(y, h, ds), ds, 500, SettingsUi.descText());
            return;
        }

        String reason = r.reason();
        boolean on = reason == null;
        if (!on) {
            Kx.pushAlpha(0.45F);
        }

        try {
            boolean over = on && Kx.hover(id + "-row", x, y, w, h);
            SettingsUi.row(x, y, w, h, Kx.fade(id + "-row#h", over, 0.12F));
            float pad = 16.0F;
            float cw = controlWidth(r.control(), w);
            boolean stacked = this.stacked(r);
            float textW = stacked ? w - 2.0F * pad : Math.max(40.0F, w - 2.0F * pad - cw - 16.0F);
            float ts = Kx.sz(14.0F);
            float ds = Kx.sz(12.0F);
            float ty = y + (h - (stacked ? STACK_H : 0.0F) - (ts + 5.0F + ds)) / 2.0F;
            Kx.textBox(Kx.fit(r.label(), textW, ts, 700), x + pad, ty, ts, 700, -1);
            Kx.textBox(Kx.fit(on ? r.desc() : reason, textW, ds, 500), x + pad, ty + ts + 5.0F, ds, 500, SettingsUi.descText());
            float right = x + w - pad;
            float ch = SettingsUi.CONTROL_H;
            float cy = stacked ? y + h - ch - 12.0F : y + (h - ch) / 2.0F;
            if (stacked) {
                right = x + pad + cw;
            }

            switch (r.control()) {
                case Toggle tg -> {
                    boolean v = tg.get().getAsBoolean();
                    SettingsUi.switchTrack(id, right - SettingsUi.SWITCH_W, y + (h - SettingsUi.SWITCH_H) / 2.0F, v, deck);
                    // The whole row flips the switch.
                    if (on && Kx.area(id, x, y, w, h)) {
                        tg.set().accept(!v);
                    }
                }
                case Choice c -> {
                    String[] opts = c.options();
                    int cur = Math.clamp(c.get().getAsInt(), 0, opts.length - 1);
                    boolean open = on && this.openDrop == r;
                    float dw = choiceWidth(w);
                    float bx = right - dw;
                    if (c.side() != null) {
                        String side = c.side().label().get();
                        if (SettingsUi.button(id + "-side", side, c.side().style(), right - cw, cy, SettingsUi.buttonW(side), ch, on, deck)) {
                            this.closeDrop();
                            c.side().run().run();
                        }
                    }

                    if (SettingsUi.dropBox(id + "-dd", opts[cur], bx, cy, dw, ch, open, on, deck)) {
                        if (open) {
                            this.closeDrop();
                        } else {
                            this.openDrop = r;
                            this.dropList = null;
                        }

                        open = this.openDrop == r;
                    }

                    if (open) {
                        this.dropSeen = true;
                        this.dropBox[0] = bx;
                        this.dropBox[1] = cy;
                        this.dropBox[2] = dw;
                        this.dropBox[3] = ch;
                    }
                }
                case Slide s -> {
                    String sid = id + "-slider";
                    float valW = Kx.textW(s.max() + s.unit(), Kx.sz(13.0F), 700) + 6.0F;
                    float trackW = Math.max(40.0F, cw - valW - 12.0F);
                    int v = s.get().getAsInt();
                    int nv = SettingsUi.slider(sid, right - cw, y + (h - 22.0F) / 2.0F, trackW, 22.0F, s.min(), s.max(), s.step(), v, on, deck);
                    if (nv != v) {
                        s.drag().accept(nv);
                    }

                    if (ModulesPage.released(sid)) {
                        s.release().run();
                    }

                    float vs = Kx.sz(13.0F);
                    String vt = nv + s.unit();
                    Kx.textBox(vt, right - Kx.textW(vt, vs, 700), SettingsUi.mid(y, h, vs), vs, 700, -1);
                }
                case Buttons b -> {
                    float bx = right;
                    List<Btn> list = b.list();

                    for (int i = list.size() - 1; i >= 0; i--) {
                        Btn btn = list.get(i);
                        String label = btn.label().get();
                        float bw = SettingsUi.buttonW(label);
                        bx -= bw;
                        if (SettingsUi.button(id + "-b" + i, label, btn.style(), bx, cy, bw, ch, on, deck)) {
                            btn.run().run();
                        }

                        bx -= 8.0F;
                    }
                }
                case Note n -> {
                }
            }
        } finally {
            if (!on) {
                Kx.popAlpha();
            }
        }
    }

    /** Handles the open dropdown's options (clickedTop, outside every clip) and queues its list as an overlay. */
    private void dropdownLayer(float px, float py, float pw, float ph) {
        Row r = this.openDrop;
        if (r == null) {
            return;
        }

        if (!this.dropSeen || !(r.control() instanceof Choice c) || r.reason() != null) {
            this.closeDrop();
            return;
        }

        String[] opts = c.options();
        float itemH = Math.max(30.0F, Kx.sz(13.0F) + 16.0F);
        float pad = 4.0F;
        float lw = this.dropBox[2];
        float lh = opts.length * itemH + 2.0F * pad;
        float lx = this.dropBox[0];
        float ly = this.dropBox[1] + this.dropBox[3] + 4.0F;
        if (ly + lh > py + ph) {
            ly = this.dropBox[1] - 4.0F - lh;
        }

        ly = Math.max(py, ly);
        this.dropList = new float[]{lx, ly, lw, lh};
        int cur = Math.clamp(c.get().getAsInt(), 0, opts.length - 1);
        int picked = -1;

        for (int i = 0; i < opts.length; i++) {
            if (Kx.clickedTop("set2-ddo-" + i, lx + pad, ly + pad + i * itemH, lw - 2.0F * pad, itemH)) {
                picked = i;
            }
        }

        if (picked >= 0) {
            Kx.blip();
            this.closeDrop();
            if (picked != cur) {
                c.set().accept(picked);
            }

            return;
        }

        float fly = ly;
        Kx.overlay(() -> SettingsUi.dropList(opts, cur, lx, fly, lw, lh, itemH, pad));
    }

    /** Settings > General > Loading screen > Watch: plays the chosen one, then comes back here. */
    private static void watchIntro(KxMenuScreen menu) {
        String key = IntroStyle.KEYS[IntroStyle.choice()];
        if (IntroStyle.CLASSIC.equals(key)) {      // drawn over the loading game itself, there is no film to play here
            Kx.toast("Classic only plays when the game starts");
            return;
        }

        MinecraftClient.getInstance().send(() -> {      // not in the middle of drawing this page
            if (!FilmPreviewScreen.open(menu, key)) {
                Kx.toastFailed("This loading screen could not be opened");
            }
        });
    }

    /** Settings > Menu > Edit scene: the Scene title with its editor open. */
    private static void openSceneEditor() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world != null) return;
        SceneTitle.editorOpen = true;
        mc.setScreen(new com.krovex.client.gui.kx.screens.KxTitleScreen());
    }

    // ---------------------------------------------------------------- backup file

    static Path backupFile() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("krovex-setup.krovex");
    }

    static void saveFile() {
        try {
            KxProfiles.saveCurrent();
            Files.writeString(backupFile(), KxSnapshot.encode(KxSnapshot.capture("My setup", true)), StandardCharsets.UTF_8);
            Kx.toast("Saved krovex-setup.krovex");
        } catch (Exception e) {
            Kx.toastFailed("Could not save the file");
        }
    }

    static void openFile() {
        Thread th = new Thread(() -> {
            String path = TinyFileDialogs.tinyfd_openFileDialog("Open a Krovex setup file", backupFile().toString(), null, "Krovex setup (*.krovex)", false);
            if (path != null) {
                String text;
                try {
                    text = KxSnapshot.readFile(Path.of(path)).strip();
                } catch (Exception e) {
                    text = "";
                }

                String code = text;
                MinecraftClient.getInstance().execute(() -> {
                    openShare("import", null);
                    shareText = code.length() > KxSnapshot.MAX_CODE ? "" : code;
                    shareRes = KxSnapshot.parse(code);
                    fileError = !shareRes.ok();
                });
            }
        }, "krovex-open-setup");
        th.setDaemon(true);
        th.start();
    }

    // ---------------------------------------------------------------- share dialog (shared with ModulesPage and ProfilesPage)

    static void drawShareWindow(KxMenuScreen menu) {
        Kx.beginModal();
        float W = Kx.W;
        float H = Kx.H;
        Kx.rect(32.0F, 32.0F, W - 64.0F, H - 64.0F, 34.0F, -1727528424);
        boolean export = "export".equals(share);
        String code = shareCode;
        String title = export ? "Share " + (!shareName.isEmpty() && !shareName.equals("My setup") ? shareName : "my setup") : "Paste a share code";
        String sub = export
            ? "Post this code anywhere. It holds every module, on or off, with its settings, your themes, skies and HUD layout, and nothing about your account."
            : "Paste a code from a friend or Discord. It becomes a new config, so your own settings are never overwritten.";
        float w = 620.0F;
        float pad = 26.0F;
        List<String> subLines = Kx.wrap(sub, w - 2.0F * pad, Kx.sz(14.0F), 500);
        float h = pad + 44.0F + 12.0F + subLines.size() * Kx.sz(14.0F) * 1.5F + 12.0F;
        List<String> codeLines = export ? Kx.wrap(breakable(code), w - 2.0F * pad - 28.0F, 12.0F, 500) : List.of();
        if (export) {
            h += Math.min(96, codeLines.size() * 18 + 24) + 12 + 27 + 12 + 44;
        } else {
            h += 64.0F;
            if (fileError) {
                h += 162.0F;
            } else if (shareRes != null && !shareRes.ok()) {
                h += 56.0F;
            } else if (shareRes != null) {
                h += 152.0F;
            }

            h += 44.0F;
        }

        h += pad;
        float x = (W - w) / 2.0F;
        float y = (H - h) / 2.0F;
        float age = (float)(System.nanoTime() - shareAt) / 1.0E9F;
        Kx.enter(age, 0.5F, 12.0F, 0.97F, W / 2.0F, H / 2.0F);
        Kx.glass(x, y, w, h, 28.0F, Kx.grad(160.0, -146792820, -98956483));
        Kx.head(title, x + pad, y + pad + 10.0F, 20.0F, 500, -1);
        boolean close = Kx.pill("share-x", "✕", x + w - pad - 44.0F, y + pad, 44.0F, 44.0F, Kx.Pill.GLASS);
        float cy = y + pad + 44.0F + 12.0F;

        for (String l : subLines) {
            Kx.text(l, x + pad, cy, Kx.sz(14.0F), 500, -2700041);
            cy += Kx.sz(14.0F) * 1.5F;
        }

        cy += 12.0F;
        if (export) {
            float bh = Math.min(96, codeLines.size() * 18 + 24);
            Kx.glass(x + pad, cy, w - 2.0F * pad, bh, 16.0F);
            Kx.clip(x + pad, cy, w - 2.0F * pad, bh);

            for (int i = 0; i < codeLines.size(); i++) {
                Kx.text(codeLines.get(i), x + pad + 14.0F, cy + 12.0F + i * 18, 12.0F, 500, -1);
            }

            Kx.unclip();
            cy += bh + 12.0F;
            float chx = x + pad;

            for (String c : shareChips) {
                chx += Kx.chip(c, chx, cy) + 6.0F;
            }

            cy += 39.0F;
            float bw = (w - 2.0F * pad - 10.0F) / 2.0F;
            if (Kx.pill("share-done", "Done", x + pad, cy, bw, 44.0F, Kx.Pill.GLASS)) {
                close = true;
            }

            if (Kx.pill("share-copy", "Copy code", x + pad + bw + 10.0F, cy, bw, 44.0F, Kx.Pill.WHITE)) {
                MinecraftClient.getInstance().keyboard.setClipboard(code);
                Kx.toast("Code copied");
            }
        } else {
            String before = shareText;
            // the box takes one character more than a code may have, so a longer paste is refused instead of silently cut
            shareText = Kx.field("share-in", shareText, "Paste a code that starts with KRX", x + pad, cy, w - 2.0F * pad, 52.0F, 16.0F, null, KxSnapshot.MAX_CODE + 1);
            if (!shareText.equals(before)) {
                boolean tooLong = shareText.length() > KxSnapshot.MAX_CODE;
                shareRes = tooLong ? KxSnapshot.parse(shareText) : null;
                if (tooLong) shareText = "";                           // not kept: the box draws its whole text every frame
                fileError = false;
            }

            cy += 64.0F;
            if (fileError) {
                Kx.glass(x + pad, cy, w - 2.0F * pad, 150.0F, 22.0F);
                Kx.chip("Import · error", x + pad + 18.0F, cy + 16.0F, -6743269, 11.0F);
                Kx.head("That setup file did not load", x + pad + 18.0F, cy + 52.0F, 18.0F, 500, -1);
                Kx.text("The file is not a Krovex setup or is damaged. Nothing was changed.", x + pad + 18.0F, cy + 80.0F, Kx.sz(14.0F), 500, -2700041);
                if (Ui.smallPill("share-another", "Choose another file", x + pad + 18.0F, cy + 150.0F - 14.0F - 36.0F, Ui.pillW("Choose another file"), 36.0F)) {
                    openFile();
                }

                cy += 162.0F;
            } else if (shareRes != null && !shareRes.ok()) {
                Kx.box(x + pad, cy, w - 2.0F * pad, 44.0F, 14.0F, Kx.solid(-8446691), 1.0F, 1308622847);
                Kx.text(
                    Kx.fit(shareRes.msg(), w - 2.0F * pad - 28.0F, Kx.sz(13.0F), 700),
                    x + pad + 14.0F,
                    cy + (44.0F - Kx.sz(13.0F)) / 2.0F,
                    Kx.sz(13.0F),
                    700,
                    -1
                );
                cy += 56.0F;
            } else if (shareRes != null) {
                Kx.box(x + pad, cy, w - 2.0F * pad, 140.0F, 14.0F, Kx.solid(-1726346435), 1.0F, 1090519039);
                Kx.text(shareRes.msg(), x + pad + 14.0F, cy + 12.0F, 14.0F, 800, -1);
                float chx = x + pad + 14.0F;

                for (String c : KxSnapshot.chips(shareRes.snap())) {
                    chx += Kx.chip(c, chx, cy + 38.0F) + 6.0F;
                }

                Kx.para(
                    "Importing adds a new config and switches to it. Your current settings stay saved in your own config, so nothing is lost. Switch back any time in Configs.",
                    x + pad + 14.0F,
                    cy + 74.0F,
                    w - 2.0F * pad - 28.0F,
                    Kx.sz(13.0F),
                    500,
                    -2700041,
                    1.4F
                );
                cy += 152.0F;
            }

            float bw = (w - 2.0F * pad - 20.0F) / 3.0F;
            if (Kx.pill("share-cancel", "Cancel", x + pad, cy, bw, 44.0F, Kx.Pill.GLASS)) {
                close = true;
            }

            if (Kx.pill("share-check", "Check code", x + pad + bw + 10.0F, cy, bw, 44.0F, Kx.Pill.GLASS)) {
                shareRes = KxSnapshot.parse(shareText);
                fileError = false;
            }

            boolean ready = shareRes != null && shareRes.ok();
            Kx.pushAlpha(ready ? 1.0F : 0.4F);
            boolean apply = Ui.whitePill("share-apply", "Add to my configs", x + pad + 2.0F * (bw + 10.0F), cy, bw, 44.0F);
            Kx.popAlpha();
            if (apply) {
                KxSnapshot.Parsed r = ready ? shareRes : KxSnapshot.parse(shareText);
                if (!r.ok()) {
                    shareRes = r;
                } else if (KxProfiles.full()) {
                    shareRes = new KxSnapshot.Parsed(false, "Config limit reached. Delete a config first, then import again.", null);
                } else {
                    KxProfiles.importSnapshot(r.snap());
                    close = true;
                }
            }
        }

        Kx.endEnter();
        if (Kx.pressPending() && !Kx.over(x, y, w, h) && !overDialog(x, y, w, h)) {
            close = true;
        }

        Kx.endModal();
        if (close) {
            share = null;
        }
    }

    private static boolean overDialog(float x, float y, float w, float h) {
        return Kx.pressX() >= x && Kx.pressY() >= y && Kx.pressX() < x + w && Kx.pressY() < y + h;
    }

    private static String breakable(String s) {
        StringBuilder b = new StringBuilder();

        for (int i = 0; i < s.length(); i += 48) {
            if (i > 0) {
                b.append(' ');
            }

            b.append(s, i, Math.min(s.length(), i + 48));
        }

        return b.toString();
    }
}
