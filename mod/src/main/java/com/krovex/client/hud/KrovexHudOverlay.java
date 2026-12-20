package com.krovex.client.hud;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.music.MusicPreferences;
import com.krovex.client.music.SpotifyNowPlayingClient;
import com.krovex.client.music.SpotifyTrack;
import com.krovex.theme.KrovexTheme;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.Optional;

/**
 * The single
 * {@link HudRenderCallback} registration that draws every enabled HUD element over
 * the actual game view, each at the position/scale/anchor {@link HudProfileStore}
 * holds for it -- this is what makes the HUD editor (HudEditScreen, written earlier)
 * meaningful: whatever the player drags there is exactly what this renders here.
 *
 * Skips all per-module work for a disabled module (just a map lookup + boolean
 * check), per spec's "disabled modules skip rendering and per-tick work" --
 * nothing here allocates or queries network/IO state for an element the player
 * has turned off.
 */
public final class KrovexHudOverlay {
    private static KrovexHudOverlay registered;
    private record HudSample(long timestamp, Text value) {}
    private final java.util.Map<String, HudSample> samples = new java.util.HashMap<>();
    private KrovexTheme cachedTheme;
    private long themeReadAt;

    public void register() {
        registered = this;
        HudRenderCallback.EVENT.register(this::onHudRender);
        HudClicks.register();
    }

    private static boolean effectsHooked;
    /** Gnetum draws HUD callbacks into its own cached layer; the effects are safe only through KrovexWorldEffectsMixin. */
    private static final boolean HUD_CACHE_MOD = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("gnetum");
    private static boolean effectsPauseShown;

    /**
     * Safety net: the GameRenderer hook did not run (another mod changed that call), and Gnetum is installed, so running
     * the effects from the HUD would black out the screen. Krovex skips only its own effects and says why, once.
     */
    private static void pauseEffectsForHudCache(MinecraftClient client) {
        if (effectsPauseShown || client.player == null) return;
        if (!com.krovex.client.visuals.ColorGradeStore.get().enabled() && !com.krovex.client.features.Features.on("puddles")) return;
        effectsPauseShown = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Color Grading / Storm Shader paused: incompatible with Gnetum in this setup (GameRenderer hook missing)");
        net.minecraft.client.toast.SystemToast.show(client.getToastManager(), net.minecraft.client.toast.SystemToast.Type.PERIODIC_NOTIFICATION,
                net.minecraft.text.Text.literal("Color Grading and Storm Shader paused"),
                net.minecraft.text.Text.literal("Incompatible with Gnetum here. Remove Gnetum to use them."));
    }

    /** Color Grading + the Storm Shader's grade, over the world and hand, before any HUD. Called right before InGameHud.render. */
    public static void worldEffects() {
        effectsHooked = true;
        runEffects(MinecraftClient.getInstance());
    }

    private static void runEffects(MinecraftClient client) {
        if (client.player == null) return;
        com.krovex.client.visuals.Puddles.grade(client);    // the Storm shader's colour grade (hand included), before any HUD
        com.krovex.client.visuals.ColorGrade.apply(client); // colour grading over the world, before any HUD is drawn
        com.krovex.client.visuals.MotionBlur.apply(client); // last, so the trail is made of the finished picture
        com.krovex.client.visuals.GameView.capture(client); // the finished picture, for the live module previews
    }

    private void onHudRender(DrawContext context, net.minecraft.client.render.RenderTickCounter tickCounter) {
        MinecraftClient client = MinecraftClient.getInstance();
        // normally run from GameRenderer (KrovexWorldEffectsMixin); this is the fallback if that hook is missing
        if (!effectsHooked) {
            if (HUD_CACHE_MOD) pauseEffectsForHudCache(client);   // would turn the screen black inside Gnetum's cached layer
            else runEffects(client);
        }
        effectsHooked = false;
        if (client.player == null || client.options.hudHidden || client.currentScreen instanceof HudEditScreen) return;
        HudClicks.frame();
        TabFade.frame(client, context.getScaledWindowWidth());
        com.krovex.client.features.Waypoints.render(context);
        renderWidgets(context, client, KrovexClientMod.hudProfileStore().active(), null);
        com.krovex.client.features.ScreenshotTools.render(context);
    }

    static void renderEditor(DrawContext context, MinecraftClient client, HudProfile profile,
                             java.util.Map<String, java.awt.Rectangle> bounds) {
        if (registered != null) registered.renderWidgets(context, client, profile, bounds);
    }

    private void renderWidgets(DrawContext context, MinecraftClient client, HudProfile profile,
                               java.util.Map<String, java.awt.Rectangle> bounds) {
        long now = System.nanoTime();
        if (cachedTheme == null || now - themeReadAt >= 500_000_000L) {
            cachedTheme = KrovexClientMod.themeStore().getActiveTheme();
            themeReadAt = now;
        }
        KrovexTheme theme = cachedTheme;
        int synced = com.krovex.client.features.Features.themeAccent(theme.accentColor());   // menu theme / RGB wave
        if (synced != theme.accentColor()) theme = theme.toBuilder().accentColor(synced).build();
        Glass.theme(theme);


        boolean dynamic = bounds == null && com.krovex.client.features.DynamicHud.active();   // never fade in the HUD editor
        if (bounds == null) HudContrast.frame(client);       // dark text over bright backgrounds: read what is behind
        for (ModuleDefinition def : ModuleRegistry.all()) {
            ModuleState state = KrovexClientMod.moduleStateStore().stateFor(def.id());
            if (!state.enabled() || def.id().equals("cps-counter") || def.id().equals("keystrokes")) continue;
            float alpha = bounds == null ? TabFade.alpha(def.id()) : 1f;
            if (dynamic && FADEABLE.contains(def.id()))
                alpha *= com.krovex.client.features.DynamicHud.alphaFor(def.id(), signatureFor(def.id(), client), now);
            if (alpha <= .01f) continue;
            if (alpha < .999f) com.krovex.client.features.HudAlpha.set(alpha);
            // the module's own colour ("Colour: Custom") replaces the theme accent for this widget only (ModuleColour)
            int baseAccent = Glass.accent;
            Glass.accent = com.krovex.client.features.ModuleColour.accent(def.id(), baseAccent);
            try { renderModule(context, profile, def, theme, client, now, bounds); }
            finally { com.krovex.client.features.HudAlpha.reset(); Glass.accent = baseAccent; }
        }

        int leftNow = clicks(leftClicks), rightNow = clicks(rightClicks);
        float inputAlpha = dynamic ? com.krovex.client.features.DynamicHud.alphaFor("input", InputHud.activity(client, leftNow, rightNow), now) : 1f;
        if (bounds == null) inputAlpha *= TabFade.alpha("keystrokes", "cps-counter");
        if (inputAlpha > .01f) {
            com.krovex.client.features.HudAlpha.set(inputAlpha);
            try { InputHud.render(context, client, profile, theme, leftNow, rightNow, bounds); }
            finally { com.krovex.client.features.HudAlpha.reset(); }
        }
        float lyricsAlpha = bounds == null ? TabFade.alpha("hud-lyrics") : 1f;
        if (lyricsAlpha < .999f) com.krovex.client.features.HudAlpha.set(Math.max(.001f, lyricsAlpha));
        boolean lyricsShown;
        try { lyricsShown = renderHudLyrics(context, profile, theme, bounds); }
        finally { com.krovex.client.features.HudAlpha.reset(); }
        if (!lyricsShown) {                 // the lyrics looks already include the song info
            float musicAlpha = 1f;
            if (dynamic) {
                var playing = KrovexClientMod.spotifyNowPlayingClient().currentTrack();
                musicAlpha = com.krovex.client.features.DynamicHud.alphaFor("music-widget",
                        playing.map(t -> java.util.Objects.hash(t.title(), t.isPlaying())).orElse(0), now);
            }
            if (bounds == null) musicAlpha *= TabFade.alpha("music-widget");
            if (musicAlpha > .01f) {
                com.krovex.client.features.HudAlpha.set(musicAlpha);
                try { renderMusicWidget(context, profile, theme, client, bounds); }
                finally { com.krovex.client.features.HudAlpha.reset(); }
            }
        }
        if (bounds == null) renderSkyLyrics(context, theme);
    }

    /** The widgets Dynamic HUD may fade (the rest of the module list has no HUD of its own). */
    private static final java.util.Set<String> FADEABLE = java.util.Set.of("fps-counter", "ping", "coordinates", "player-ping",
            "potion-timers", "equipped-item-indicator", "armor-status");

    /** A number that changes whenever a widget has something new to show (time ticking down or fps wobbling do not count). */
    private int signatureFor(String id, MinecraftClient client) {
        var player = client.player;
        return switch (id) {
            case "fps-counter" -> client.getCurrentFps() / 10;
            case "coordinates" -> player == null ? 0 : player.getBlockPos().hashCode();
            case "equipped-item-indicator" -> player == null ? 0 : java.util.Objects.hash(player.getMainHandStack().getItem(),
                    player.getMainHandStack().getDamage(), player.getAttackCooldownProgress(0f) < .99f);
            case "potion-timers" -> {
                int hash = 7;
                if (player != null) for (var effect : player.getStatusEffects()) hash = hash * 31 + effect.getEffectType().hashCode() * 3 + effect.getAmplifier();
                yield hash;
            }
            case "player-ping" -> java.util.Objects.hashCode(PlayerPingTracker.current());
            case "armor-status" -> {
                int hash = 7;
                if (player != null) for (var slot : new net.minecraft.entity.EquipmentSlot[] {net.minecraft.entity.EquipmentSlot.HEAD,
                        net.minecraft.entity.EquipmentSlot.CHEST, net.minecraft.entity.EquipmentSlot.LEGS, net.minecraft.entity.EquipmentSlot.FEET}) {
                    var st = player.getEquippedStack(slot);
                    hash = hash * 31 + st.getItem().hashCode() * 7 + st.getDamage() / Math.max(1, st.getMaxDamage() / 20);
                }
                yield hash;
            }
            default -> moduleValueText(id, client).hashCode();
        };
    }

    private void renderModule(DrawContext context, HudProfile profile, ModuleDefinition def, KrovexTheme theme, MinecraftClient client, long now, java.util.Map<String, java.awt.Rectangle> bounds) {
        HudElementLayout layout = profile.layoutFor(def.id());
        if (!layout.visible()) return;
        boolean editor = bounds != null;
        HudContrast.begin(def.id(), !editor);
        java.awt.Rectangle rectangle = null;
        try {
        rectangle = switch (def.id()) {
            case "player-ping" -> HudWidgets.playerPing(context, client, layout, editor);
            case "ping" -> HudWidgets.ping(context, client, layout, editor);
            case "equipped-item-indicator" -> HudWidgets.heldItem(context, client, layout, editor, setting("equipped-item-indicator", 1) != 0);
            case "potion-timers" -> HudWidgets.potions(context, client, layout, editor);
            case "armor-status" -> HudWidgets.armor(context, client, layout, editor);
            case "item-counter" -> HudWidgets.items(context, client, layout, editor);
            case "toggle-sprint" -> HudWidgets.sprint(context, layout, editor);
            case "clock" -> HudWidgets.clock(context, layout);
            case "saturation" -> HudWidgets.saturation(context, client, layout, editor);
            case "combo-counter" -> CombatWidgets.combo(context, layout, editor);
            case "totem-pops" -> CombatWidgets.pops(context, layout, editor);
            case "reach-display" -> CombatWidgets.reach(context, layout, editor);
            case "direction-hud" -> CombatWidgets.direction(context, client, layout, editor);
            case "server-info" -> CombatWidgets.server(context, client, layout, editor);
            case "fps-counter" -> HudWidgets.chip(context, layout, "fps-counter", HudWidgets.BOLT, Integer.toString(client.getCurrentFps()), "FPS");
            case "coordinates" -> client.player == null ? null : HudWidgets.chip(context, layout, "coordinates", HudWidgets.PIN,
                    com.krovex.client.features.StreamerMode.coords(Math.round(client.player.getX()) + " \u00B7 " + Math.round(client.player.getY()) + " \u00B7 " + Math.round(client.player.getZ())), "XYZ");
            default -> null;
        };
        } finally { HudContrast.end(def.id(), rectangle, !editor); }
        TabFade.seen(def.id(), rectangle);
        if (rectangle != null && bounds != null) bounds.put(def.id(), rectangle);
    }
    /** Each module's actual live value -- the rendering position above is shared, but the value each one shows is module-specific. */
    private String moduleValueText(String moduleId, MinecraftClient client) {
        return switch (moduleId) {
            case "ping" -> {
                var connection = client.getNetworkHandler();
                var entry = connection == null || client.player == null || client.isInSingleplayer()
                        ? null : connection.getPlayerListEntry(client.player.getUuid());
                yield entry == null ? "" : entry.getLatency() + " ms";
            }
            case "fps-counter" -> client.getCurrentFps() + " FPS";
            case "potion-timers" -> client.player == null ? "" : client.player.getStatusEffects().stream()
                    .map(effect -> effect.getEffectType().value().getName().getString() + " " + duration(effect.getDuration() / 20))
                    .collect(java.util.stream.Collectors.joining("  "));
            case "equipped-item-indicator" -> client.player == null || client.player.getMainHandStack().isEmpty() ? ""
                    : client.player.getMainHandStack().getName().getString() + " "
                    + durability(client.player.getMainHandStack())
                    + (setting("equipped-item-indicator", 1) == 0 ? "" :
                    " · " + Math.round(client.player.getAttackCooldownProgress(0) * 100) + "% ready");
            case "coordinates" -> client.player != null
                    ? String.format("%.0f, %.0f, %.0f", client.player.getX(), client.player.getY(), client.player.getZ())
                    : "";
            default -> "";
        };
    }

    private static final long[] leftClicks = new long[128];
    private static final long[] rightClicks = new long[128];
    private static int leftIndex;
    private static int rightIndex;

    public static void recordClick(int button) {
        if (button == 0) leftClicks[leftIndex++ & 127] = System.nanoTime();
        if (button == 1) rightClicks[rightIndex++ & 127] = System.nanoTime();
    }

    public static int setting(String id, int fallback) {
        return KrovexClientMod.moduleStateStore().stateFor(id).setting(fallback);
    }

    /** True when the player chose the "Transparent" background for this module (no panel, just the content). */
    public static boolean transparent(String id) {
        return KrovexClientMod.moduleStateStore().stateFor(id).transparent();
    }

    /** The module's background opacity as 0..1 (set per module in its settings). */
    public static float backgroundAlpha(String id) {
        return KrovexClientMod.moduleStateStore().stateFor(id).backgroundOpacity() / 100f;
    }

    public static boolean enabled(String id) {
        return KrovexClientMod.moduleStateStore().stateFor(id).enabled();
    }

    private static int clicks(long[] buffer) {
        long cutoff = System.nanoTime() - 1_000_000_000L;
        int count = 0;
        for (long time : buffer) if (time != 0 && time > cutoff) count++;
        return count;
    }

    private static String durability(net.minecraft.item.ItemStack stack) {
        return !stack.isDamageable() ? "—" : (stack.getMaxDamage() - stack.getDamage()) + "/" + stack.getMaxDamage();
    }

    private static String duration(int seconds) {
        if (seconds < 0) return "∞";
        return (seconds / 60) + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    private final MusicHud music = new MusicHud();
    private final SkyWords skyWords = new SkyWords();

    private void renderMusicWidget(DrawContext context, HudProfile profile, KrovexTheme theme, MinecraftClient client,
                                   java.util.Map<String, java.awt.Rectangle> bounds) {
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        boolean editor = bounds != null;
        if (!prefs.enabled()) return; // music widget stays fully inert when Music is off
        Optional<SpotifyTrack> current = KrovexClientMod.spotifyNowPlayingClient().currentTrack().filter(SpotifyTrack::hasTrack);
        if (current.isEmpty() && prefs.hideWhenStopped() && !editor) return;
        HudElementLayout layout = profile.layoutFor("music-widget");
        if (!layout.visible()) return;            // "Music pill" switch / HUD Editor element list
        int base = Glass.accent;
        if (prefs.ownColour()) Glass.accent = 0xFF000000 | prefs.customColour();   // Music page "Colour: Custom"
        java.awt.Rectangle rectangle;
        try { rectangle = music.pill(context, client, layout, current, editor); } finally { Glass.accent = base; }
        TabFade.seen("music-widget", rectangle);
        if (editor) bounds.put("music-widget", rectangle);
    }

    /**
     * The music card with lyrics (the only lyrics look now); it includes the song info, so the plain music pill is
     * hidden while it is showing. Shown in the HUD editor with sample lines so it can be placed and resized.
     * Returns true when the card was drawn.
     */
    private boolean renderHudLyrics(DrawContext context, HudProfile profile, KrovexTheme theme,
                                    java.util.Map<String, java.awt.Rectangle> bounds) {
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        boolean editor = bounds != null;
        if (!prefs.enabled() || !prefs.hudLyricsEnabled()) return false; // independent of Sky Lyrics
        HudElementLayout layout = profile.layoutFor("hud-lyrics");
        if (!layout.visible()) return false;
        var track = KrovexClientMod.spotifyNowPlayingClient().currentTrack().filter(SpotifyTrack::hasTrack);
        if (track.isEmpty() && !editor) return false;
        var lyrics = track.isPresent() ? KrovexClientMod.currentLyrics() : Optional.<com.krovex.client.music.LrcLyrics>empty();
        boolean sample = track.isEmpty();
        long progress = sample ? System.currentTimeMillis() % 16_000 : track.get().progressMs();
        com.krovex.client.music.LrcLyrics lines = sample ? MusicHud.SAMPLE : lyrics.orElse(null);
        int base = Glass.accent;
        if (prefs.ownColour()) Glass.accent = 0xFF000000 | prefs.customColour();   // Music page "Colour: Custom"
        java.awt.Rectangle rectangle;
        try { rectangle = music.card(context, layout, sample ? null : track.get(), lines, progress, sample); } finally { Glass.accent = base; }
        TabFade.seen("hud-lyrics", rectangle);
        if (editor && rectangle != null) bounds.put("hud-lyrics", rectangle);
        return true;
    }
    private void renderSkyLyrics(DrawContext context, KrovexTheme theme) {
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        if (!prefs.enabled() || !prefs.skyLyricsEnabled()) return; // independent toggle from HUD Lyrics
        var track = KrovexClientMod.spotifyNowPlayingClient().currentTrack();
        var lyrics = KrovexClientMod.currentLyrics();
        if (track.isEmpty() || !track.get().hasTrack() || lyrics.isEmpty() || lyrics.get().isEmpty()) return;
        skyWords.draw(context, MinecraftClient.getInstance(), theme, lyrics.get(), track.get().progressMs(), prefs);
    }
}