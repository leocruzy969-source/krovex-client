package com.krovex.client.sky;

import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Persists sky presets (built-ins + imported images) and which one is active. */
public final class SkyPresetStore {

    private final Path indexFile;
    private final Path importedImagesDir;
    private final List<SkyPreset> presets = new ArrayList<>();
    private boolean enabled = false;     // shipped default: vanilla sky until the player picks a Krovex sky (the author's setting)
    private String activePresetId = "vanilla";

    public SkyPresetStore(Path modConfigDir) {
        this.indexFile = modConfigDir.resolve("sky-presets.json");
        this.importedImagesDir = modConfigDir.resolve("sky-images");
    }

    /** Fresh copies of every sky that ships with Krovex, with their shipped settings. */
    public static List<SkyPreset> builtins() {
        return List.of(SkyPreset.vanilla(), SkyPreset.topographicLines(), SkyPreset.thunderclouds(),
                SkyPreset.auroraRibbons(), SkyPreset.starfield(), SkyPreset.nebula(), SkyPreset.synthwave(),
                SkyPreset.galaxy(), SkyPreset.dusk(), SkyPreset.snowfall(), SkyPreset.sakura(), SkyPreset.ocean(),
                SkyPreset.inferno(), SkyPreset.matrix(), SkyPreset.goldenHour(), SkyPreset.vortex(),
                SkyPreset.prism(), SkyPreset.rainfall(), SkyPreset.cosmicRift(), SkyPreset.meteors(),
                SkyPreset.blackHole(), SkyPreset.lanterns(), SkyPreset.tempest(), SkyPreset.ribbonSky(),
                SkyPreset.overcast(), SkyPreset.squall(), SkyPreset.majestic(), SkyPreset.brooding(),
                SkyPreset.moonlitNight(), SkyPreset.bloodMoon(), SkyPreset.pastelDawn(), SkyPreset.clearDay(),
                SkyPreset.cottonCandy(), SkyPreset.emberStorm(), SkyPreset.comet(), SkyPreset.polarNight(),
                SkyPreset.ringedGiant(), SkyPreset.orbitalRing(), SkyPreset.totalEclipse(), SkyPreset.shatteredMoon(),
                SkyPreset.hyperspace(), SkyPreset.fireworks(), SkyPreset.starrySwirls(), SkyPreset.kaleidoscope(),
                SkyPreset.forceField(), SkyPreset.jellyfishDrift(), SkyPreset.opalClouds(), SkyPreset.starAtlas());
    }

    public void initializeIfNeeded() {
        load();
        boolean changed = presets.isEmpty();
        if (presets.isEmpty()) activePresetId = "vanilla";
        // Firefly Night was taken out: whoever had it picked gets the closest night sky instead
        if (presets.removeIf(p -> "fireflies".equals(p.id()))) {
            if ("fireflies".equals(activePresetId)) activePresetId = "moonlit-night";
            changed = true;
        }
        // add any built-in preset a saved config does not have yet (e.g. ones added in a newer version)
        for (SkyPreset builtin : builtins()) {
            var saved = findById(builtin.id());
            if (saved.isEmpty()) { presets.add(builtin); changed = true; }
            else if (saved.get().isVanilla() && !builtin.isVanilla()) {      // an older Krovex did not know this sky and saved it as vanilla
                presets.set(presets.indexOf(saved.get()), builtin);
                changed = true;
            }
        }
        // the storm used to ship dull grey colours; move those saved copies to the new palette
        var storm = findById("thunderclouds");
        if (storm.isPresent() && storm.get().primaryColorArgb() == 0xFF57566A && storm.get().secondaryColorArgb() == 0xFF15141C) {
            storm.get().setPrimaryColorArgb(0xFFB8C0D6);
            storm.get().setSecondaryColorArgb(0xFF1A1C28);
            changed = true;
        }
        if (storm.isPresent() && storm.get().primaryColorArgb() == 0xFFB8C0D6 && storm.get().secondaryColorArgb() == 0xFF1A1C28) {
            storm.get().setPrimaryColorArgb(0xFFC4D0EA);   // the storm got a cooler, darker palette
            storm.get().setSecondaryColorArgb(0xFF141826);
            changed = true;
        }
        if (changed) save();
    }

    @SuppressWarnings("unchecked")
    public void load() {
        presets.clear();
        if (!Files.exists(indexFile)) return;
        try {
            Map<String, Object> root = Json.parseObject(ConfigFiles.readText(indexFile));
            enabled = !Boolean.FALSE.equals(root.get("enabled"));
            activePresetId = root.get("activePresetId") instanceof String a ? a : "vanilla";
            Object list = root.get("presets");
            if (list instanceof List<?> l) {
                for (Object o : l) {
                    // one entry that is not a sky does not cost the others
                    if (o instanceof Map<?, ?> m && m.get("id") instanceof String && m.get("name") instanceof String
                            && (m.get("imagePath") == null || m.get("imagePath") instanceof String)) presets.add(SkyPreset.fromMap((Map<String, Object>) m));
                }
            }
        } catch (IOException | RuntimeException e) {   // unreadable file: defaults, never a crash at start-up
            presets.clear();
            enabled = false;
            activePresetId = "vanilla";
            ConfigFiles.keepBroken(indexFile, e);
        }
    }

    public void save() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("enabled", enabled);
        root.put("activePresetId", activePresetId);
        List<Object> list = new ArrayList<>();
        for (SkyPreset p : presets) list.add(p.toMap());
        root.put("presets", list);
        ConfigFiles.save(indexFile, Json.write(root, true));
    }

    public List<SkyPreset> all() { return List.copyOf(presets); }

    public Optional<SkyPreset> findById(String id) {
        return presets.stream().filter(p -> p.id().equals(id)).findFirst();
    }

    public SkyPreset active() {
        return findById(activePresetId).orElseGet(SkyPreset::vanilla);
    }

    public boolean enabled() { return enabled; }

    public void setEnabled(boolean value) {
        enabled = value;
        save();
    }

    public void setActive(String id) {
        this.activePresetId = id;
        save();
    }

    public void resetToVanilla() {
        setActive("vanilla");
    }

    /**
     * Picks a sky on the mod's store by id ("vanilla" switches custom skies off). Static with a string argument so test
     * scripts can call it; returns what is active afterwards.
     */
    public static String pick(String id) {
        SkyPresetStore store = com.krovex.client.KrovexClientMod.skyPresetStore();
        if (store == null) return "no store";
        if ("vanilla".equals(id)) {
            store.setEnabled(false);
            return "vanilla";
        }
        if (store.findById(id).isEmpty()) return "unknown sky " + id;
        store.activePresetId = id;
        store.setEnabled(true);
        return store.active().name();
    }

    /** Imports a picture as a sky and picks it (for test scripts; the Sky page uses {@link #importImage}). */
    public static String importAndPick(String path) {
        SkyPresetStore store = com.krovex.client.KrovexClientMod.skyPresetStore();
        if (store == null) return "no store";
        try {
            SkyPreset p = store.importImage(Path.of(path), Path.of(path).getFileName().toString().replaceFirst("\\.[^.]+$", ""));
            return pick(p.id());
        } catch (IOException e) {
            return "import failed: " + e;
        }
    }

    /** Imports a PNG/JPG as a new static sky preset, copying it into the mod's own config dir. */
    public SkyPreset importImage(Path sourceImage, String displayName) throws IOException {
        String lower = sourceImage.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        String extension = lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? "jpg" : "png";
        // refuse anything that is not a picture here, instead of saving a sky that can never be drawn
        if (javax.imageio.ImageIO.read(sourceImage.toFile()) == null) throw new IOException("Not a picture: " + sourceImage);
        String id = "image-" + UUID.randomUUID();
        Files.createDirectories(importedImagesDir);
        Path dest = importedImagesDir.resolve(id + "." + extension);
        Files.copy(sourceImage, dest, StandardCopyOption.REPLACE_EXISTING);

        SkyPreset preset = SkyPreset.importedImage(id, displayName, dest.toString());
        presets.add(preset);
        save();
        return preset;
    }

    public void deletePreset(String id) {
        SkyPreset preset = findById(id).orElse(null);
        if (preset == null || preset.isVanilla() && !"vanilla".equals(preset.id())) return;
        if ("vanilla".equals(id)) return; // Vanilla Sky is permanent, never deletable
        if (preset.isImageSky() && preset.imagePath() != null) {
            try { Files.deleteIfExists(Path.of(preset.imagePath())); } catch (IOException ignored) {}
        }
        presets.removeIf(p -> p.id().equals(id));
        if (activePresetId.equals(id)) activePresetId = "vanilla";
        save();
    }
}
