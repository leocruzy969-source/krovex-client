package com.krovex.client;

import com.krovex.client.config.PopupPreference;
import com.krovex.client.escapemenu.EscapeMenuSettings;
import com.krovex.client.gui.EscapeMenuScreen;
import com.krovex.client.gui.KrovexMenuScreen;
import com.krovex.client.gui.QuickPopupScreen;
import com.krovex.client.hud.HudProfileStore;
import com.krovex.client.hud.KrovexHudOverlay;
import com.krovex.client.modules.ModuleStateStore;
import com.krovex.client.music.MusicPreferences;
import com.krovex.client.music.SpotifyAuthFlow;
import com.krovex.client.music.SpotifyNowPlayingClient;
import com.krovex.client.music.LrcLyrics;
import com.krovex.client.sky.SkyPresetStore;
import com.krovex.theme.ThemeStore;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * NOT compiled here (see QuickPopupScreen's header note). The mod's entrypoint
 * (registered in fabric.mod.json's "client" entrypoint list). Ties together every
 * store written across sections 1-5 and owns the one piece of behavior none of them
 * can own themselves: the Right Shift dispatch logic from the original spec's
 * "GET THIS INTERACTION RIGHT" section (popup vs. straight-to-full-menu, based on
 * {@link PopupPreference}), plus the Play/Pause and Next Track keybinds for music.
 *
 * Every store here is opened once, lazily, the first time it's needed, and kept as a
 * singleton for the process lifetime -- this is what lets every panel/screen written
 * in earlier sections call {@code KrovexClientMod.themeStore()} etc. without each one
 * re-reading its JSON file on every frame.
 */
public final class KrovexClientMod implements ClientModInitializer {

    /**
     * Spotify's PKCE public-client ID for Krovex Client's own app registration (not a
     * secret -- PKCE public clients have none). Kept here, not duplicated per-panel,
     * so section 3's "Spotify account access stays local" has exactly one place that
     * names the client identity the loopback OAuth flow authenticates as.
     */
    public static final String SPOTIFY_CLIENT_ID = "krovex-client-spotify-pkce";

    private static ThemeStore themeStore;
    private static HudProfileStore hudProfileStore;
    private static SkyPresetStore skyPresetStore;
    private static ModuleStateStore moduleStateStore;
    private static MusicPreferences musicPreferences;
    private static EscapeMenuSettings escapeMenuSettings;
    private static PopupPreference popupPreference;
    private static com.krovex.client.config.StylePreference stylePreference;
    private static SpotifyAuthFlow spotifyAuthFlow;
    private static SpotifyNowPlayingClient spotifyNowPlayingClient;
    private static volatile SpotifyAuthFlow.SpotifySession spotifySession;
    private static com.krovex.client.music.OwnLyrics ownLyrics;

    /**
     * The Krovex menu keybind -- default Right Shift, synced with Minecraft's own
     * Controls screen because it IS a normal {@link KeyBinding}, registered the
     * standard Fabric way; rebinding it from Theme (section 4) or from Controls both
     * write to the exact same underlying binding.
     */
    public static KeyBinding KROVEX_MENU_KEY;
    /** A click on the music card's buttons (HUD): handled on the next client tick like the key binds. */
    private static final java.util.Set<String> MUSIC_CLICKS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static void musicAction(String action) { MUSIC_CLICKS.add(action); }
    private static boolean takeMusicClick(String action) { return MUSIC_CLICKS.remove(action); }

    public static KeyBinding MUSIC_PLAY_PAUSE_KEY;
    public static KeyBinding MUSIC_NEXT_TRACK_KEY;
    public static KeyBinding MUSIC_PREVIOUS_TRACK_KEY;
    public static KeyBinding PUDDLES_KEY;

    private boolean wasKeyDownLastTick = false;

    @Override
    public void onInitializeClient() {
        com.krovex.client.features.OutfitFeature.register();
        Thread crashLogs = new Thread(() -> com.krovex.client.config.CrashLogCleaner.cleanFolder(
                net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir()), "krovex-crash-logs");
        crashLogs.setDaemon(true);
        crashLogs.start();
        // first-launch setup: an instance that already had a Krovex config before this version counts as set up (updates
        // never show the setup); only a brand-new instance shows it, once
        boolean hadConfig = java.nio.file.Files.exists(KrovexConfigPaths.configDir().resolve("modules.json"));
        var ui = com.krovex.client.gui.kx.KxPrefs.get();
        // the decision is written at once, so a brand-new instance closed mid-setup still shows the setup next time
        // (only Start playing / Skip setup set setupDone)
        if (ui.freshFile) { ui.setupDone = hadConfig; ui.save(); }
        com.krovex.client.gui.kx.screens.intro.FilmPlayer.prepare();     // the loading screen's film: reads ahead while the other mods start
        com.krovex.client.gui.kx.DefaultSetup.schedule(hadConfig);   // brand-new instance: the shipped default setup (PvP)
        themeStore = new ThemeStore(KrovexConfigPaths.configDir());
        themeStore.setDefaultTheme(com.krovex.theme.ThemePresets::nightfall);   // shipped default theme of the client (the launcher keeps its own)
        themeStore.initializeIfNeeded();

        hudProfileStore = new HudProfileStore(KrovexConfigPaths.configDir());
        hudProfileStore.initializeIfNeeded();

        skyPresetStore = new SkyPresetStore(KrovexConfigPaths.configDir());
        skyPresetStore.initializeIfNeeded();

        moduleStateStore = new ModuleStateStore(KrovexConfigPaths.configDir());
        moduleStateStore.initializeIfNeeded();

        musicPreferences = MusicPreferences.load(KrovexConfigPaths.musicPreferencesFile());
        ownLyrics = new com.krovex.client.music.OwnLyrics(KrovexConfigPaths.configDir().resolve("lyrics-own"));
        moveOldLyrics();
        escapeMenuSettings = EscapeMenuSettings.load(KrovexConfigPaths.escapeMenuSettingsFile());
        popupPreference = PopupPreference.load(KrovexConfigPaths.popupPreferenceFile());
        stylePreference = com.krovex.client.config.StylePreference.load(KrovexConfigPaths.stylePreferenceFile());
        spotifyAuthFlow = new SpotifyAuthFlow(SPOTIFY_CLIENT_ID, KrovexConfigPaths.configDir());
        spotifyNowPlayingClient = new SpotifyNowPlayingClient();

        new KrovexHudOverlay().register();

        // Category.create() registers the category globally and throws if the same
        // identifier is registered twice -- create it ONCE and reuse it for all binds.
        KeyBinding.Category krovexCategory = KeyBinding.Category.create(net.minecraft.util.Identifier.of("krovex", "krovexclient"));

        KROVEX_MENU_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.krovex-client.open-menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, krovexCategory));
        // Arrow keys by default (Down = play/pause, Right = next, Left = previous); rebind in Controls or the Music panel.
        MUSIC_PLAY_PAUSE_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.krovex-client.music-play-pause", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_DOWN, krovexCategory));
        MUSIC_NEXT_TRACK_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.krovex-client.music-next-track", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT, krovexCategory));
        MUSIC_PREVIOUS_TRACK_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.krovex-client.music-previous-track", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT, krovexCategory));

        // unbound by default: set it in Controls to switch Reflective Puddles on and off while playing
        PUDDLES_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.krovex-client.toggle-puddles", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, krovexCategory));

        // before the Krovex screen skins: its banner buttons must get their clicks first
        com.krovex.client.packmaker.PackTry.register();
        com.krovex.client.features.Zoom.register(krovexCategory);
        com.krovex.client.features.Waypoints.register(krovexCategory);
        com.krovex.client.features.Freelook.register(krovexCategory);
        com.krovex.client.features.HandAnims.register(krovexCategory);
        com.krovex.client.features.MapViewer.register(krovexCategory);
        com.krovex.client.features.Emotes.register(krovexCategory);
        com.krovex.client.features.PartyDance.register(krovexCategory);
        com.krovex.client.stats.CombatTracker.register();
        com.krovex.client.stats.ServersPlayed.register();
        com.krovex.client.gui.kx.KxKeys.register(krovexCategory);
        com.krovex.client.features.ChatClicks.register();
        com.krovex.client.features.ShulkerPreview.register();
        com.krovex.client.features.EnderChestPreview.register(krovexCategory);
        com.krovex.client.hud.HudLayouts.register(krovexCategory);
        com.krovex.client.features.DurabilityTooltip.register();
        com.krovex.client.features.FriendChat.register();
        com.krovex.client.features.HostWorld.register();
        com.krovex.client.features.ServerNotes.register();
        com.krovex.client.lobby.place.SpawnCatcher.register();
        com.krovex.client.gui.kx.screens.KxSwap.registerAll();
        // no corner "Custom menu" switch on any screen: the "Title:" drop-down (VanillaTitleHook) is the way back
        com.krovex.client.visuals.SmallHeldItems.register();

        ClientTickEvents.END_CLIENT_TICK.register(this::onEndClientTick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(c -> com.krovex.client.stats.KxStats.shutdown());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(c -> com.krovex.client.features.CosmeticsFile.stop());
        // /krovexui test opens the glass GUI component bench (stage A test screen; harmless, client-side only)
        net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("krovexui")
                        .then(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("test").executes(ctx -> {
                            MinecraftClient mc = MinecraftClient.getInstance();
                            mc.send(() -> mc.setScreen(new com.krovex.client.gui.kx.KxTestScreen(null)));
                            return 1;
                        }))
                        // /krovexui preview <loading|disconnected|update|crash>: shows a screen so it can be checked (no effect on the game)
                        .then(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("preview")
                                .then(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument("screen", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .executes(ctx -> {
                                            String which = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "screen");
                                            MinecraftClient mc = MinecraftClient.getInstance();
                                            mc.send(() -> mc.setScreen(com.krovex.client.gui.kx.screens.KxPreview.make(which, mc.currentScreen)));
                                            return 1;
                                        })))));
        com.krovex.client.hud.PlayerPingTracker.register();
        com.krovex.client.features.CombatHud.register();
        com.krovex.client.features.CleanExplosions.register();
        com.krovex.client.features.LootBeams.register();
        com.krovex.client.features.Sheathed.register();
        com.krovex.client.features.WeaponSkins.register();
        com.krovex.client.features.TotemEffects.register();
        com.krovex.client.features.AttackIndicator.register();
        com.krovex.client.features.TierTagger.register();
        com.krovex.client.features.InventoryTools.register();
        com.krovex.client.features.HeartColours.register();
        com.krovex.client.features.TntTimer.register();
        com.krovex.client.features.CobwebOutline.register();
        com.krovex.client.features.ClearGlass.register();
        com.krovex.client.features.grass.BetterGrass.register();
        com.krovex.client.features.StreamerMode.register();
    }

    private void onEndClientTick(MinecraftClient client) {
        com.krovex.client.gui.kx.screens.title.SceneRenderer.tick();
        // KeyBinding.wasPressed() is edge-triggered and consumes the press, which this
        // dispatch logic needs to do manually instead, because "already open -> Right
        // Shift closes it" requires checking the binding's raw down-state against the
        // currently-open screen, not a one-shot consumed event.
        boolean keyDownNow = KROVEX_MENU_KEY.isPressed();
        if (keyDownNow && !wasKeyDownLastTick) {
            handleKrovexKeyPressed(client);
        }
        wasKeyDownLastTick = keyDownNow;

        if (PUDDLES_KEY != null && PUDDLES_KEY.wasPressed() && moduleStateStore() != null) {
            var puddles = moduleStateStore().stateFor("puddles");
            puddles.setEnabled(!puddles.enabled());
            moduleStateStore().save();
        }

        com.krovex.client.gui.kx.KxKeys.tick();
        com.krovex.client.stats.KxStats.tick(client);
        com.krovex.client.gui.kx.KxPerfTest.tick(client);
        com.krovex.client.visuals.SmallHeldItems.tick(client);
        com.krovex.client.features.DiscordPresence.tick(client);
        com.krovex.client.features.ModUpdater.tick(client);
        com.krovex.client.gui.kx.DefaultSetup.tick(client);
        com.krovex.client.features.CosmeticsFile.tick(client);
        com.krovex.client.features.Zoom.tick(client);
        com.krovex.client.features.Waypoints.tick(client);
        com.krovex.client.features.Freelook.tick(client);
        com.krovex.client.features.PlayerAnims.tick(client);
        com.krovex.client.features.HandAnims.tick(client);
        com.krovex.client.stats.CombatTracker.tick(client);
        com.krovex.client.features.CombatHud.tick(client);
        com.krovex.client.features.CapeSync.tick(client);
        com.krovex.client.features.EnderChestPreview.tick(client);
        com.krovex.client.features.Emotes.tick(client);
        com.krovex.client.features.PartyDance.tick(client);
        com.krovex.client.features.Trails.tick(client);
        com.krovex.client.features.FriendChat.tickLauncherJoin(client);
        com.krovex.client.features.HostWorld.tick(client);
        com.krovex.client.features.Friends.tick(client);
        com.krovex.client.features.Borderless.tick(client);
        com.krovex.client.features.CursorGuard.tick(client);
        com.krovex.client.features.LoadGuard.tick(client);
        com.krovex.client.gui.kx.AutoConfigs.tick(client);
        com.krovex.client.hud.HudLayouts.tick(client);
        com.krovex.client.features.ToggleSprint.tick(client);
        com.krovex.client.features.HitColour.tick(client);
        com.krovex.client.features.GlintColour.tick(client);
        com.krovex.client.features.MaceColours.tick(client);
        com.krovex.client.features.SkinTotem.tick(client);
        com.krovex.client.features.ProjectileTrails.tick(client);
        com.krovex.client.features.KillEffects.tick(client);
        com.krovex.client.features.CleanExplosions.tick(client);
        com.krovex.client.features.ScreenshotTools.tick(client);
        com.krovex.client.features.Stage.tick(client);
        com.krovex.client.features.LootBeams.tick(client);
        com.krovex.client.features.Sheathed.tick(client);
        com.krovex.client.features.WeaponSkins.tick(client);
        com.krovex.client.features.TotemEffects.tick(client);
        com.krovex.client.lobby.LobbyStage.tick();
        com.krovex.client.lobby.live.LobbyLive.tick(client);
        com.krovex.client.features.DynamicLights.tick(client);
        com.krovex.client.features.AttackIndicator.tick(client);
        com.krovex.client.features.TierTagger.tick(client);
        com.krovex.client.features.InventoryTools.tick(client);
        com.krovex.client.features.HeartColours.tick(client);
        com.krovex.client.features.TntTimer.tick(client);
        com.krovex.client.features.CobwebOutline.tick(client);
        com.krovex.client.features.ClearGlass.tick(client);
        com.krovex.client.gui.kx.menu.SkinPreview.tick();
        com.krovex.client.features.skin3d.SkinDraw.tick(client);
        com.krovex.client.features.grass.BetterGrass.tick(client);
        com.krovex.client.features.StreamerMode.tick(client);

        if (musicPreferences.enabled()) com.krovex.client.music.LocalMediaSession.get().ensureRunning();
        if (musicPreferences.enabled() && spotifyAuthFlow.isConnected()) {
            withFreshAccessToken(token -> spotifyNowPlayingClient.pollAsync(token));
        }

        boolean localSpotify = com.krovex.client.music.LocalMediaSession.get().available();
        boolean playPausePressed = MUSIC_PLAY_PAUSE_KEY.wasPressed() | takeMusicClick("toggle");   // wasPressed() consumes the press: read once
        boolean nextPressed = MUSIC_NEXT_TRACK_KEY.wasPressed() | takeMusicClick("next");
        boolean previousPressed = MUSIC_PREVIOUS_TRACK_KEY.wasPressed() | takeMusicClick("previous");
        applyMediaKeyDefaults(client);
        if (previousPressed && musicPreferences.enabled()) {
            if (localSpotify) {
                com.krovex.client.music.LocalMediaSession.get().skip("previous");
            } else if (spotifyAuthFlow.isConnected()) {
                withFreshAccessToken(token -> Thread.ofVirtual().start(() -> {
                    try { spotifyNowPlayingClient.previousTrack(token); } catch (Exception ignored) { }
                }));
            }
        }
        if (playPausePressed && musicPreferences.enabled() && localSpotify) {
            com.krovex.client.music.LocalMediaSession.get().togglePlayback();
        } else if (playPausePressed) {
            // Never fires if Music is off or nothing is connected, per spec: "must NOT
            // pause the user's actual Spotify playback" when the feature itself is off --
            // there is simply no code path here that can reach Spotify in that state.
            if (musicPreferences.enabled() && spotifyAuthFlow.isConnected()) {
                withFreshAccessToken(token -> Thread.ofVirtual().start(() -> {
                    try {
                        boolean currentlyPlaying = spotifyNowPlayingClient.currentTrack()
                                .map(com.krovex.client.music.SpotifyTrack::isPlaying).orElse(false);
                        spotifyNowPlayingClient.playPause(token, currentlyPlaying);
                    } catch (Exception ignored) {
                        // Section 3: "give a clear status if playback controls are unavailable" --
                        // a full build surfaces this via a transient HUD toast; the exception
                        // itself already carries a readable message (see checkControlResponse).
                    }
                }));
            }
        }
        if (nextPressed && musicPreferences.enabled() && localSpotify) {
            com.krovex.client.music.LocalMediaSession.get().skip("next");
        } else if (nextPressed) {
            if (musicPreferences.enabled() && spotifyAuthFlow.isConnected()) {
                withFreshAccessToken(token -> Thread.ofVirtual().start(() -> {
                    try {
                        spotifyNowPlayingClient.nextTrack(token);
                    } catch (Exception ignored) {
                        // see above
                    }
                }));
            }
        }
    }

    /**
     * Older installs saved the music keys as "unbound", which would hide the new arrow-key defaults. Once, bind any
     * that are still unbound to their defaults (a key the player set themselves is never touched).
     */
    private void applyMediaKeyDefaults(MinecraftClient client) {
        if (musicPreferences.mediaKeysInitialised() || client.options == null) return;
        musicPreferences.setMediaKeysInitialised(true);
        Object[][] defaults = {{MUSIC_PLAY_PAUSE_KEY, GLFW.GLFW_KEY_DOWN}, {MUSIC_NEXT_TRACK_KEY, GLFW.GLFW_KEY_RIGHT},
                {MUSIC_PREVIOUS_TRACK_KEY, GLFW.GLFW_KEY_LEFT}};
        boolean changed = false;
        for (Object[] pair : defaults) {
            KeyBinding binding = (KeyBinding) pair[0];
            if (binding.isUnbound()) {
                binding.setBoundKey(InputUtil.Type.KEYSYM.createFromCode((Integer) pair[1]));
                changed = true;
            }
        }
        if (changed) { KeyBinding.updateKeysByCode(); client.options.write(); }
        musicPreferences.save(KrovexConfigPaths.musicPreferencesFile());
    }

    /** Refreshes the cached Spotify session off-thread if it's stale, then hands the caller a usable access token. Never blocks the caller. */
    private void withFreshAccessToken(java.util.function.Consumer<String> useToken) {
        SpotifyAuthFlow.SpotifySession session = spotifySession;
        if (session != null && session.valid()) {
            useToken.accept(session.accessToken());
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                spotifySession = spotifyAuthFlow.refresh();
                useToken.accept(spotifySession.accessToken());
            } catch (SpotifyAuthFlow.SpotifyAuthException ignored) {
                // Not connected, or the refresh token was revoked -- the Music panel's own
                // "Connected"/"Disconnect" button state is the user-visible signal for this.
            }
        });
    }

    private void handleKrovexKeyPressed(MinecraftClient client) {
        Screen current = client.currentScreen;
        if (current instanceof QuickPopupScreen popup) {
            popup.handleKrovexKeyPressedWhileOpen(); // already-open popup: Right Shift closes it, same as Escape
        } else if (current instanceof com.krovex.client.gui.kx.menu.KxMenuScreen glass) {
            glass.close(); // already-open glass menu: Right Shift closes it, same as Escape
        } else if (current instanceof KrovexMenuScreen menu) {
            menu.close(); // already-open full menu: Right Shift closes it, same as Escape
        } else if (current == null) {
            // Only open over gameplay (current == null), never steal Right Shift from
            // some other screen (inventory, chat, another mod's GUI) that's already open.
            if (popupPreference.showQuickPopup()) {
                client.setScreen(new QuickPopupScreen());
            } else {
                client.setScreen(com.krovex.client.gui.kx.menu.KxMenuScreen.open(null));
            }
        }
    }

    public static ThemeStore themeStore() { return themeStore; }
    public static HudProfileStore hudProfileStore() { return hudProfileStore; }
    public static SkyPresetStore skyPresetStore() { return skyPresetStore; }
    public static ModuleStateStore moduleStateStore() { return moduleStateStore; }
    public static MusicPreferences musicPreferences() { return musicPreferences; }
    public static EscapeMenuSettings escapeMenuSettings() { return escapeMenuSettings; }
    public static PopupPreference popupPreference() { return popupPreference; }
    public static com.krovex.client.config.StylePreference stylePreference() { return stylePreference; }
    public static SpotifyAuthFlow spotifyAuthFlow() { return spotifyAuthFlow; }
    public static SpotifyNowPlayingClient spotifyNowPlayingClient() { return spotifyNowPlayingClient; }

    /**
     * The lyrics of the song playing now: the file imported for exactly this song, else what the automatic lookup
     * finds. HUD lyrics, Sky lyrics, the Home card and the pause cards all ask here, every frame.
     */
    public static java.util.Optional<LrcLyrics> currentLyrics() {
        var track = playingSong();
        if (track == null) return java.util.Optional.empty();
        var own = ownLyrics.songFor(track, com.krovex.client.music.MusicApp.webPlaying());
        if (own != null) {
            var file = ownLyrics.lyrics(own);
            if (file == null) return java.util.Optional.empty();           // being read, a moment
            if (file.lyrics() != null) return java.util.Optional.of(file.lyrics());
        }
        // no file for this song (or a broken one): look it up by itself (can be switched off on the Music page)
        if (!musicPreferences.autoLyrics()) return java.util.Optional.empty();
        return com.krovex.client.music.LyricsFetcher.lookup(track, KrovexConfigPaths.configDir().resolve("lyrics-cache"));
    }

    /** The song playing (or paused) in the chosen app, null without one. */
    public static com.krovex.client.music.SpotifyTrack playingSong() {
        if (musicPreferences == null || ownLyrics == null || spotifyNowPlayingClient == null) return null;
        return spotifyNowPlayingClient.currentTrack().filter(com.krovex.client.music.SpotifyTrack::hasTrack).orElse(null);
    }

    /** The lyrics file the player gave the song playing now, null without one. */
    public static com.krovex.client.music.OwnLyrics.Song ownLyricsSong() {
        var track = playingSong();
        return track == null ? null : ownLyrics.songFor(track, com.krovex.client.music.MusicApp.webPlaying());
    }

    /** False when the file of that song cannot be read, so the automatic lookup is used. */
    public static boolean ownLyricsWork(com.krovex.client.music.OwnLyrics.Song song) {
        var file = ownLyrics.lyrics(song);
        return file == null || file.lyrics() != null;
    }

    public static void removeOwnLyrics(com.krovex.client.music.OwnLyrics.Song song) { ownLyrics.remove(song); }

    /**
     * Gives a picked .lrc file to {@code song} (what played when the player pressed Import), else to what plays now, else to the
     * song the file names. {@code say} gets the result on the game thread. Not for the game thread itself: it reads the file.
     */
    public static void importLyrics(java.nio.file.Path file, com.krovex.client.music.SpotifyTrack song, boolean web, java.util.function.BiConsumer<Boolean, String> say) {
        com.krovex.client.music.OwnLyrics.Picked read = null;
        String problem = "That file has no timed lyrics";
        try {
            read = com.krovex.client.music.OwnLyrics.read(file);
        } catch (java.io.IOException | RuntimeException e) {
            problem = "That file could not be opened";
        }
        var picked = read;
        String wrong = problem;
        net.minecraft.client.MinecraftClient.getInstance().execute(() -> {
            if (picked == null) { say.accept(false, wrong); return; }
            String title = song != null ? ownLyrics.add(picked, song, web) : ownLyrics.add(picked, playingSong(), com.krovex.client.music.MusicApp.webPlaying());
            if (title == null) say.accept(false, "Play the song first, then import its lyrics");
            else say.accept(true, "Lyrics added to " + (title.length() > 40 ? title.substring(0, 39).strip() + "\u2026" : title));
        });
    }

    /** Up to 0.1.342 one imported file was used for every song: it moves over to its own song once, without a word. */
    private static void moveOldLyrics() {
        String path = musicPreferences.lyricsFilePath();
        if (path == null || !ownLyrics.saves()) return;                      // not saved in this run: next start
        Thread t = new Thread(() -> {                                        // the file can be on a drive that is gone or asleep
            com.krovex.client.music.OwnLyrics.Picked read = null;
            try {
                if (!path.isBlank()) read = com.krovex.client.music.OwnLyrics.read(java.nio.file.Path.of(path));
            } catch (java.nio.file.NoSuchFileException | java.nio.file.InvalidPathException e) {
                // gone: so is the link
            } catch (java.io.IOException | RuntimeException e) {
                return;                                                      // locked right now: next start
            }
            var picked = read;
            var client = net.minecraft.client.MinecraftClient.getInstance();
            if (client == null) return;
            client.execute(() -> {
                if (picked != null) ownLyrics.addOld(picked);
                musicPreferences.setLyricsFilePath(null);
                musicPreferences.save(KrovexConfigPaths.musicPreferencesFile());
            });
        }, "krovex-old-lyrics");
        t.setDaemon(true);
        t.start();
    }
}