package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.sky.SkyPreset;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Sky (Main.dc.html isSky): filters (All, Favourites, Night, Storm, Calm, Vivid), a 7-column grid of sky tiles with a
 * star each, "Vanilla (off)" and "+ Import image". The old Sky tab's effects (animate, speed, intensity, reduce
 * motion) sit on the right of the filter row. Tiles are pictures of the sky: never recoloured by the theme.
 */
final class SkyPage implements Page {
    // Filter tags by kind, so a preset keeps its category whatever its display name is. Kinds not listed are "Calm".
    private static final Set<SkyPreset.Kind> NIGHT_KINDS = EnumSet.of(
        SkyPreset.Kind.STARFIELD,
        SkyPreset.Kind.NEBULA,
        SkyPreset.Kind.GALAXY,
        SkyPreset.Kind.METEORS,
        SkyPreset.Kind.BLACK_HOLE,
        SkyPreset.Kind.LANTERNS,
        SkyPreset.Kind.COSMIC_RIFT,
        SkyPreset.Kind.AURORA_RIBBONS,
        SkyPreset.Kind.MOONLIT_NIGHT,
        SkyPreset.Kind.BLOOD_MOON,
        SkyPreset.Kind.COMET,
        SkyPreset.Kind.POLAR_NIGHT,
        SkyPreset.Kind.RINGED_GIANT,
        SkyPreset.Kind.ORBITAL_RING,
        SkyPreset.Kind.TOTAL_ECLIPSE,
        SkyPreset.Kind.SHATTERED_MOON,
        SkyPreset.Kind.FIREWORKS,
        SkyPreset.Kind.STAR_ATLAS
    );
    private static final Set<SkyPreset.Kind> STORM_KINDS = EnumSet.of(
        SkyPreset.Kind.THUNDERCLOUDS, SkyPreset.Kind.RAINFALL, SkyPreset.Kind.TEMPEST, SkyPreset.Kind.OVERCAST, SkyPreset.Kind.SQUALL, SkyPreset.Kind.EMBER_STORM
    );
    private static final Set<SkyPreset.Kind> VIVID_KINDS = EnumSet.of(
        SkyPreset.Kind.SYNTHWAVE, SkyPreset.Kind.INFERNO, SkyPreset.Kind.MATRIX, SkyPreset.Kind.VORTEX, SkyPreset.Kind.PRISM, SkyPreset.Kind.COTTON_CANDY,
        SkyPreset.Kind.HYPERSPACE, SkyPreset.Kind.STARRY_SWIRLS, SkyPreset.Kind.KALEIDOSCOPE, SkyPreset.Kind.FORCE_FIELD
    );
    // Name-based fallback, used only when a preset has no kind. Mirrors the kind sets above for the built-in names.
    private static final Set<String> NIGHT = Set.of(
        "Starfield",
        "Nebula",
        "Galaxy",
        "Meteor Shower",
        "Black Hole",
        "Lantern Festival",
        "Cosmic Rift",
        "Aurora Ribbons",
        "Moonlit Night",
        "Blood Moon",
        "Comet",
        "Polar Night",
        "Ringed Giant",
        "Orbital Ring",
        "Total Eclipse",
        "Shattered Moon",
        "Fireworks",
        "Star Atlas"
    );
    private static final Set<String> STORM = Set.of("Rolling Thunderclouds", "Rainfall", "Tempest", "Overcast", "Squall", "Ember Storm");
    private static final Set<String> VIVID = Set.of("Synthwave", "Inferno", "Digital Rain", "Vortex", "Prism", "Cotton Candy",
        "Hyperspace", "Starry Swirls", "Kaleidoscope", "Force Field");
    private String filter = "All";

    static String tag(SkyPreset preset) {
        SkyPreset.Kind kind = preset.kind();
        if (kind == null) {
            return tag(preset.name());
        } else if (NIGHT_KINDS.contains(kind)) {
            return "Night";
        } else if (STORM_KINDS.contains(kind)) {
            return "Storm";
        } else {
            return VIVID_KINDS.contains(kind) ? "Vivid" : "Calm";
        }
    }

    static String tag(String name) {
        if (NIGHT.contains(name)) return "Night";
        if (STORM.contains(name)) return "Storm";
        if (VIVID.contains(name)) return "Vivid";
        return "Calm";
    }

    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        var store = KrovexClientMod.skyPresetStore();
        KxPrefs p = KxPrefs.get();
        // ---------------- filters
        float fx = x;
        for (String f : new String[] {"All", "Favourites", "Night", "Storm", "Calm", "Vivid"}) {
            if (Ui.tabPill("sky-f-" + f, f, fx, y, 44, filter.equals(f))) filter = f;
            fx += Ui.pillW(f) + 8;
        }
        effects(store, fx + 8, y, x + w - fx - 8);
        // ---------------- tiles
        List<SkyPreset> shown = new ArrayList<>();
        SkyPreset vanilla = null;
        for (SkyPreset s : store.all()) {
            if (s.isVanilla()) { vanilla = s; continue; }
            boolean keep = switch (filter) {
                case "All" -> true;
                case "Favourites" -> p.favouriteSkies.contains(s.id());
                default -> !s.isImageSky() && tag(s).equals(filter);
            };
            if (keep) shown.add(s);
        }
        float gy = y + 44 + 12, gh = y + h - gy;
        float tw = (w - 6 * 12) / 7, th = Math.max(90, (gh - 3 * 12) / 4);
        int count = shown.size() + (filter.equals("All") ? 2 : 0);
        int rows = (count + 6) / 7;
        if (shown.isEmpty() && !filter.equals("All")) {
            if (filter.equals("Favourites")) {
                if (Ui.state("sky-empty", "Sky · empty", false, "No favourite skies", "Tap the star on any sky to keep it here.", "Show all skies", x + w / 2, gy + gh * .4f, 420))
                    filter = "All";
            }
            return;
        }
        float off = Kx.beginScroll("sky-grid", x - 4, gy - 4, w + 8, gh + 8, rows * (th + 12) + 8);
        SkyPreset active = store.enabled() ? store.active() : null;
        int i = 0;
        for (SkyPreset s : shown) {
            float cx = x + (i % 7) * (tw + 12), cy = gy + (i / 7) * (th + 12) - off;
            Kx.enter(t - Math.min(i * .6f * .045f, .8f), .5f, 12, .97f, cx + tw / 2, cy + th / 2);
            tile(store, s, s.name(), active != null && active.id().equals(s.id()), cx, cy, tw, th);
            Kx.endEnter();
            i++;
        }
        if (filter.equals("All")) {
            float cx = x + (i % 7) * (tw + 12), cy = gy + (i / 7) * (th + 12) - off;
            if (vanilla != null) tile(store, vanilla, "Vanilla (off)", active == null || active.isVanilla(), cx, cy, tw, th);
            i++;
            cx = x + (i % 7) * (tw + 12);
            cy = gy + (i / 7) * (th + 12) - off;
            Kx.enter(t - .8f, .5f, 12, .97f, cx + tw / 2, cy + th / 2);
            boolean over = Kx.hover("sky-import", cx, cy, tw, th);
            Kx.glass(cx, cy, tw, th, 18);
            Kx.outline(cx + 1, cy + 1, tw - 2, th - 2, 17, 1, 0x40FFFFFF);
            if (Kx.fade("sky-import#h", over, .15f) > 0) Kx.rect(cx, cy, tw, th, 18, 0x1EFFFFFF);
            Kx.textC("+ Import image", cx + tw / 2, cy + th / 2 - 7, Kx.sz(13), 700, 0xFFFFFFFF, Kx.Font.BODY);
            if (Kx.area("sky-import", cx, cy, tw, th)) importImage(store);
            Kx.endEnter();
        }
        Kx.endScroll();
    }

    private void tile(com.krovex.client.sky.SkyPresetStore store, SkyPreset s, String name, boolean active, float x, float y, float w, float h) {
        String id = "sky-t-" + s.id();
        boolean over = Kx.hover(id, x, y, w, h);
        float lift = Kx.fade(id + "#h", over, .15f);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(0, Kx.px(-2 * lift));
        if (active) Kx.shadow(x, y, w, h, 18, 0, 6, 0xB3A78BFA);
        SkyCards.picture(s.isVanilla() ? null : s, x, y, w, h, 18);
        Kx.gloss(x, y, w, h, 18);
        Kx.outline(x, y, w, h, 18, active ? 2 : 1, active ? 0xFFFFFFFF : 0x33FFFFFF);
        if (lift > 0) Kx.rect(x, y, w, h, 18, (Math.round(lift * 0x1E) << 24) | 0xFFFFFF);
        Kx.chip(Kx.fit(name, w - 40, 12, 700), x + 10, y + h - 10 - 26, Kx.CHIP, 12);
        m.popMatrix();
        boolean starClicked = false;
        if (!s.isVanilla()) {
            boolean fav = KxPrefs.get().favouriteSkies.contains(s.id());
            if (ModulesPage.starButton("sky-star-" + s.id(), x + w - 6 - 32, y + 6, fav)) {
                starClicked = true;
                if (fav) KxPrefs.get().favouriteSkies.remove(s.id()); else KxPrefs.get().favouriteSkies.add(s.id());
                KxPrefs.get().save();
            }
        }
        if (!starClicked && Kx.area(id, x, y, w, h)) {
            if (s.isVanilla()) { store.setEnabled(false); store.save(); picked("Sky set to Vanilla (off)"); }
            else { Pages.pickSky(s.id()); picked("Sky set to " + s.name()); }
        }
    }

    /** While you see the sky of your party's leader, your own choice is saved but not what you see: say so. */
    private static void picked(String text) {
        String note = com.krovex.client.features.PartySky.note();
        Kx.toast(note.isEmpty() ? text : "Saved. " + note);
    }

    /** The old Sky tab's effects for the active sky: animate, speed, intensity, reduce motion. */
    private void effects(com.krovex.client.sky.SkyPresetStore store, float x, float y, float w) {
        if (!store.enabled() || store.active().isVanilla() || !store.active().supportsAnimationControls()) return;
        SkyPreset s = store.active();
        float fixed = Ui.pillW("Reduce motion") + Ui.pillW("Animate") + 24;
        float sw = Math.min(150, (w - fixed) / 2);
        if (sw < 70) return;                     // not enough room next to the filters (very narrow window)
        float rx = x + w;
        rx -= Ui.pillW("Reduce motion");
        if (Ui.tabPill("sky-rm", "Reduce motion", rx, y, 44, s.lowMotion())) { s.setLowMotion(!s.lowMotion()); store.save(); }
        rx -= 8 + sw;
        float iv = Kx.slider("sky-int", rx, y + 6, sw, 32, 0, 100, 1, s.intensity() * 100);
        if (Math.abs(iv / 100 - s.intensity()) > .001f) s.setIntensity(iv / 100);
        if (ModulesPage.released("sky-int")) store.save();
        if (Kx.over(rx, y, sw, 44)) Kx.tip("Intensity " + Math.round(s.intensity() * 100) + "%", rx, y, false);
        rx -= 8 + sw;
        float sp = Kx.slider("sky-speed", rx, y + 6, sw, 32, 0, 200, 5, s.animationSpeed() * 100);
        if (Math.abs(sp / 100 - s.animationSpeed()) > .001f) s.setAnimationSpeed(sp / 100);
        if (ModulesPage.released("sky-speed")) store.save();
        if (Kx.over(rx, y, sw, 44)) Kx.tip("Speed " + String.format(java.util.Locale.ROOT, "%.2fx", s.animationSpeed()), rx, y, false);
        rx -= 8 + Ui.pillW("Animate");
        if (Ui.tabPill("sky-anim", "Animate", rx, y, 44, s.animationEnabled())) { s.setAnimationEnabled(!s.animationEnabled()); store.save(); }
    }

    private static void importImage(com.krovex.client.sky.SkyPresetStore store) {
        Thread th = new Thread(() -> {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Import a sky image", null, null, "Images (*.png, *.jpg)", false);
            if (path == null) return;
            MinecraftClient.getInstance().execute(() -> {
                try {
                    String name = Path.of(path).getFileName().toString().replaceFirst("\\.[^.]+$", "");
                    SkyPreset s = store.importImage(Path.of(path), name);
                    Pages.pickSky(s.id());
                    picked("Sky set to " + s.name());
                } catch (Exception e) {
                    Kx.toastFailed("That image could not be used as a sky");
                }
            });
        }, "krovex-import-sky");
        th.setDaemon(true);
        th.start();
    }
}
