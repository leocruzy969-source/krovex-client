package com.krovex.client.gui.kx;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.features.StreamerMode;
import com.krovex.theme.json.Json;
import com.krovex.client.gui.deck.KrovexToast;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Auto configs: a saved config (KxProfiles) linked to a server address, or to singleplayer. Joining that place switches to
 * the config; leaving switches back to the config that was in use before (it was saved on the way in, like any switch).
 * Only ever on join and leave (a change of place seen by the client tick), never in the middle of play. Master switch
 * "enabled" is OFF by default. A small game toast says when it switched.
 * File: config/krovex-client/auto-configs.json {enabled, links {place: config}, restore, applied}. It holds server
 * addresses, so the modpack exporter leaves it out ("auto-configs" is on its private list). Sharing choices stay out of
 * every switch already (KxSnapshot.PRIVATE): configs never carry them.
 * "restore" / "applied" survive a crash or a closed game: the earlier config comes back on the next start.
 */
public final class AutoConfigs {
    private AutoConfigs() {}

    /** The place key of singleplayer (server keys are normalised addresses, which never look like this). */
    public static final String SINGLEPLAYER = "singleplayer";

    private static boolean loaded, enabled;
    private static final Map<String, String> LINKS = new LinkedHashMap<>();
    private static String restore, applied;      // config to go back to, and the one this switched to
    private static String lastPlace = "\u0000start";   // anything a real place cannot be: the first tick counts as a change

    private static Path file() { return KrovexConfigPaths.configDir().resolve("auto-configs.json"); }

    private static void load() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        if (!Files.exists(f)) return;
        try {
            Map<String, Object> m = Json.parseObject(ConfigFiles.readText(f));
            enabled = Boolean.TRUE.equals(m.get("enabled"));
            if (m.get("links") instanceof Map<?, ?> links) {
                for (var e : links.entrySet()) {
                    String place = normalise(String.valueOf(e.getKey()));
                    if (place != null && e.getValue() instanceof String cfg && !cfg.isBlank()) LINKS.put(place, cfg);
                }
            }
            restore = m.get("restore") instanceof String s && !s.isBlank() ? s : null;
            applied = m.get("applied") instanceof String s && !s.isBlank() ? s : null;
        } catch (Exception e) {
            ConfigFiles.keepBroken(f, e);
        }
    }

    private static void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled);
        m.put("links", new LinkedHashMap<>(LINKS));
        if (restore != null) m.put("restore", restore);
        if (applied != null) m.put("applied", applied);
        ConfigFiles.save(file(), Json.write(m, true));
    }

    // ------------------------------------------------------------------ what the Configs pages use

    public static boolean enabled() { load(); return enabled; }

    public static void setEnabled(boolean on) {
        load();
        if (enabled == on) return;
        enabled = on;
        save();
    }

    /** A typed address as a place key: lower case, no scheme, no spaces, no trailing dot, no default port; null if empty. */
    public static String normalise(String address) {
        if (address == null) return null;
        String a = address.strip().toLowerCase(Locale.ROOT);
        if (a.equals(SINGLEPLAYER)) return a;
        if (a.startsWith("minecraft://")) a = a.substring("minecraft://".length());
        a = a.replaceAll("\\s+", "");
        if (a.endsWith(":25565")) a = a.substring(0, a.length() - 6);
        while (a.endsWith(".") || a.endsWith("/")) a = a.substring(0, a.length() - 1);
        return a.isEmpty() || a.length() > 253 ? null : a;
    }

    /** The places linked to {@code config}, in the order they were added. */
    public static List<String> placesOf(String config) {
        load();
        List<String> out = new ArrayList<>();
        for (var e : LINKS.entrySet()) if (e.getValue().equals(config)) out.add(e.getKey());
        return out;
    }

    /** Which config a place is linked to (null = none). */
    public static String configFor(String place) { load(); return LINKS.get(place); }

    /** Links {@code place} to {@code config} (a place has one config; linking it again moves it). */
    public static void link(String place, String config) {
        load();
        String p = normalise(place);
        if (p == null || config == null) return;
        LINKS.put(p, config);
        save();
    }

    public static void unlink(String place) {
        load();
        if (LINKS.remove(place) != null) save();
    }

    /** A config was renamed: its links follow it. */
    public static void renamed(String from, String to) {
        load();
        if (from == null || to == null || from.equals(to)) return;
        boolean changed = false;
        for (var e : LINKS.entrySet()) if (e.getValue().equals(from)) { e.setValue(to); changed = true; }
        if (from.equals(restore)) { restore = to; changed = true; }
        if (from.equals(applied)) { applied = to; changed = true; }
        if (changed) save();
    }

    /** A config was deleted: its links go too. */
    public static void deleted(String config) {
        load();
        boolean changed = LINKS.values().removeIf(config::equals);
        if (config.equals(restore)) { restore = null; changed = true; }
        if (config.equals(applied)) { applied = null; changed = true; }
        if (changed) save();
    }

    /** A place as shown on the page: "Singleplayer", or the address (hidden by Streamer Mode). */
    public static String shown(String place) {
        if (SINGLEPLAYER.equals(place)) return "Singleplayer";
        if (com.krovex.client.features.FriendWorld.is(place)) return "A friend's world (" + place.substring(0, place.indexOf('.')) + ")";
        String a = StreamerMode.address(place);
        return a == null ? "" : a;
    }

    /** "Singleplayer, play.example.net" for a card; empty when the config is linked to nothing. */
    public static String summary(String config) {
        StringBuilder b = new StringBuilder();
        for (String p : placesOf(config)) b.append(b.isEmpty() ? "" : ", ").append(shown(p));
        return b.toString();
    }

    /** Where the player is now: SINGLEPLAYER, a server address key, or null (menus / no world). */
    public static String currentPlace(MinecraftClient mc) {
        if (mc.world == null || mc.player == null) return null;
        if (mc.isInSingleplayer()) return SINGLEPLAYER;
        var entry = mc.getCurrentServerEntry();
        if (entry == null) return null;                                   // Realms and other joins without an address
        return normalise(entry.address);
    }

    // ------------------------------------------------------------------ the switch (client tick)

    public static void tick(MinecraftClient mc) {
        if (KrovexClientMod.hudProfileStore() == null || KrovexClientMod.moduleStateStore() == null) return;
        String place = currentPlace(mc);
        if (Objects.equals(place, lastPlace)) return;                      // only a join or a leave does anything
        lastPlace = place;
        load();
        String linked = place == null || !enabled ? null : LINKS.get(place);
        String want = linked != null && KxProfiles.all().stream().anyMatch(p -> p.name().equals(linked)) ? linked : null;
        // leaving (or moving to a place with another config): the earlier config comes back
        if (applied != null && !Objects.equals(want, applied)) putBack(mc, place == null);
        if (want == null || want.equals(KxProfiles.active())) return;
        restore = KxProfiles.active();
        applied = want;
        save();
        try {
            KxProfiles.switchTo(want, false);
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Krovex: auto config {} could not be applied", want, e);
        }
        KrovexToast.config("Config " + want + " applied", "for " + shown(place));
    }

    /** Back to the config from before, unless the player switched configs themselves meanwhile. */
    private static void putBack(MinecraftClient mc, boolean say) {
        String back = restore, was = applied;
        restore = null;
        applied = null;
        save();
        if (back == null || !was.equals(KxProfiles.active())) return;     // the player picked another config: theirs stays
        if (KxProfiles.all().stream().noneMatch(p -> p.name().equals(back))) return;
        try {
            KxProfiles.switchTo(back, false);
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Krovex: could not switch back to config {}", back, e);
        }
        if (say) KrovexToast.config("Your setup is back", "Config " + back);
    }
}
