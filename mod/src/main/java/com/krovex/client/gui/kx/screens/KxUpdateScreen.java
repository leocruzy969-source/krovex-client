package com.krovex.client.gui.kx.screens;

import com.krovex.theme.json.Json;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Krovex update screens (design/new-gui/Update.dc.html), REPORT only: Krovex is updated by the launcher before the game
 * starts (signed self-update, settings untouched), so the game never downloads anything itself.
 * - UPDATED is shown once, on the first start after the Krovex version changed, with the changelog bundled in the mod
 *   (assets/krovex-client/changelog.json).
 * - DOWNLOADING / READY / FAILED exist for completeness and can be previewed with /krovexui preview update-…; the
 *   in-game client cannot reach these states because the download happens in the launcher (see DECISIONS.md).
 */
public final class KxUpdateScreen extends KxScreen implements KxSwap.Custom {
    public enum State { DOWNLOADING, READY, UPDATED, FAILED }

    private final State state;

    public KxUpdateScreen(State state, Screen parent) {
        super(Text.literal("Krovex update"), parent);
        this.state = state;
        layoutHeight = 900f;
    }

    public static String version() {
        return FabricLoader.getInstance().getModContainer("krovex-client").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    /** The name players see for this build ("Beta 1.0"), from the bundled changelog; the plain number when it has none. */
    public static String label() {
        return changelog().get("label") instanceof String s && !s.isBlank() ? s.trim() : version();
    }

    /** Name plus the exact build number, for places where support needs the number: "Beta 1.0 (0.1.188)". */
    public static String labelAndNumber() {
        String l = label(), v = version();
        return l.equals(v) ? v : l + " (" + v + ")";
    }

    /** A fingerprint of the notes themselves (not the version number), so the same notes are never shown twice. */
    private static String notesId() {
        Map<String, Object> log = changelog();
        StringBuilder b = new StringBuilder();
        for (String k : new String[] {"new", "improved", "fixed"}) b.append(k).append('=').append(log.get(k)).append('\n');
        return Integer.toHexString(b.toString().hashCode()) + "-" + b.length();
    }

    /** One marker for the whole PC (all instances share it): the notes this player has already been shown. */
    private static java.nio.file.Path seenFile() {
        try {
            String home = System.getProperty("krovex.home", System.getenv("KROVEX_HOME"));
            java.nio.file.Path dir = home != null && !home.isBlank() ? java.nio.file.Path.of(home) : java.nio.file.Path.of(System.getProperty("user.home"), ".krovex");
            return dir.resolve("update-notes-seen.txt");
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * True when the "Updated" notes should show now. Rules:
     * - never on the first start of Krovex on this PC (nothing was updated, there is nothing to tell);
     * - once per set of notes for the whole PC, not once per instance and not once per build number, so a new
     *   instance or a small build with the same notes does not show them again.
     */
    public static boolean justUpdated() {
        KxPrefs p = KxPrefs.get();
        String now = version(), id = notesId();
        boolean versionChanged = !now.equals(p.lastVersion), knownHere = !p.lastVersion.isEmpty();
        java.nio.file.Path file = seenFile();
        String seen = null;
        try {
            if (file != null && java.nio.file.Files.isRegularFile(file)) seen = java.nio.file.Files.readString(file, StandardCharsets.UTF_8).trim();
        } catch (java.io.IOException | RuntimeException ignored) { }
        if (versionChanged) {
            if (knownHere) p.previousVersion = p.lastVersion;
            p.lastVersion = now;
        }
        boolean show;
        if (seen != null) show = !seen.equals(id);                    // this PC has seen notes before: show only new ones
        else if (!p.notesSeen.isEmpty()) show = !p.notesSeen.equals(id);
        else show = knownHere && versionChanged;                      // no marker yet: an update of an install from before the marker
        if (changelog().isEmpty()) show = false;
        boolean wrote = false;
        if (seen == null || !seen.equals(id)) {
            try {
                if (file != null) {
                    java.nio.file.Files.createDirectories(file.getParent());
                    java.nio.file.Files.writeString(file, id, StandardCharsets.UTF_8);
                    wrote = true;
                }
            } catch (java.io.IOException | RuntimeException ignored) { }
        }
        if (versionChanged || !id.equals(p.notesSeen) || wrote) {
            p.notesSeen = id;
            p.save();
        }
        return show;
    }

    @Override public Screen vanilla() { return parent; }
    @Override
    public void render(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        if (KxIntro.active()) KxIntro.render(context, mouseX, mouseY);     // the launch intro hands off into this screen
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        return super.mouseClicked(click, doubled);
    }


    @Override
    protected void drawBackdrop(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) { }

    private static volatile Map<String, Object> changelog;   // null until it was read once
    private static volatile long changelogRetryAt;            // after a failed read: System.nanoTime() of the next try

    /**
     * The change log bundled in the mod, read once (it cannot change while the game runs; screens ask every frame) and
     * shared: the map and its lists are read-only. A failed read gives an empty map and is tried again after 5 seconds.
     */
    public static Map<String, Object> changelog() {
        Map<String, Object> log = changelog;
        if (log != null) return log;
        long retryAt = changelogRetryAt;
        if (retryAt != 0 && System.nanoTime() - retryAt < 0) return Map.of();
        try (InputStream in = KxUpdateScreen.class.getResourceAsStream("/assets/krovex-client/changelog.json")) {
            if (in != null) {
                log = Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                log.replaceAll((k, v) -> v instanceof List<?> l ? Collections.unmodifiableList(l) : v);
                return changelog = Collections.unmodifiableMap(log);
            }
        } catch (Exception ignored) { }
        changelogRetryAt = System.nanoTime() + 5_000_000_000L;
        return Map.of();
    }

    @Override
    protected void ui() {
        KxHost.background(.45f);
        float t = age();
        String ver = label(), prev = KxPrefs.get().previousVersion.isEmpty() ? "the previous version" : KxPrefs.get().previousVersion;
        switch (state) {
            case UPDATED -> updated(t, ver, prev);
            case DOWNLOADING -> card(t, "Update", 0, "Updating Krovex", "Version " + ver + " is downloading. You can keep playing.",
                    new String[] {"Settings are not touched", "Backup saved first", "Configs kept"}, true, new String[] {"Keep playing"});
            case READY -> card(t, "Update ready", 0, "Version " + ver + " is ready", "It installs by itself the next time you start the game. Nothing to do.",
                    new String[] {"Settings are not touched", "Backup saved first", "Configs kept"}, false, new String[] {"Got it", "Install on next launch only"});
            case FAILED -> card(t, "Update failed", 0xFF991B1B, "Could not update", "You are still on " + ver + " and nothing changed. Krovex will try again next launch.",
                    new String[] {"Settings are not touched", "Old version still works", "The launcher could not reach the update"}, false, new String[] {"Try again", "Close"});
        }
    }

    private void card(float t, String chip, int chipBg, String title, String sub, String[] chips, boolean bar, String[] buttons) {
        float px = 440 + KxHost.ox(), pw = 560, pad = 26, w = pw - 2 * pad;
        List<String> lines = Kx.wrap(sub, w, 14, 500);
        float ph = pad + 26 + 12 + 34 + 6 + lines.size() * 21 + 14 + (bar ? 12 + 14 + 20 + 14 : 0) + 26 + 14 + (buttons.length == 2 && state == State.FAILED ? 52 : buttons.length * 66 - 14) + pad;
        float py = 230;
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad;
        Kx.chip(chip, x, y, chipBg == 0 ? Kx.CHIP : chipBg, 11);
        y += 26 + 12;
        Kx.head(title, x, y, 26, 500, 0xFFFFFFFF);
        y += 34 + 6;
        for (String l : lines) { Kx.text(l, x, y, 14, 500, 0xFFD6CCF7); y += 21; }
        y += 14;
        if (bar) {
            // the in-game client never downloads (the launcher does): the preview shows an indeterminate bar
            Kx.rect(x, y, w, 12, 6, 0x24FFFFFF);
            float k = Kx.easeInOut(Math.abs((Kx.time() % 2.4f) / 1.2f - 1));
            Kx.rect(x, y, w * (.2f + .6f * k), 12, 6, Kx.grad(90, 0xFFC4B5FD, 0xFFE879F9));
            y += 12 + 14;
            Kx.text("Preview only: Krovex updates in the launcher", x, y, 13, 500, 0xFFD6CCF7);
            y += 20 + 14;
        }
        float cx = x;
        for (String c : chips) { Kx.chip(c, cx, y); cx += Kx.chipW(c, 11) + 8; }
        y += 26 + 14;
        if (state == State.FAILED) {
            float bw = (w - 10) / 2;
            if (KxHost.btn("upd-0", buttons[0], x, y, bw, 52, true, true)) { Kx.toast("The launcher tries again the next time it starts"); close(); }
            if (KxHost.btn("upd-1", buttons[1], x + bw + 10, y, bw, 52, false, true)) close();
        } else {
            for (int i = 0; i < buttons.length; i++) {
                if (KxHost.btn("upd-" + i, buttons[i], x, y, w, 52, i == 0 && state != State.DOWNLOADING, true)) close();
                y += 66;
            }
        }
        Kx.endEnter();
    }

    @SuppressWarnings("unchecked")
    private void updated(float t, String ver, String prev) {
        Map<String, Object> log = changelog();
        String[][] sections = {{"new", "New"}, {"improved", "Improved"}, {"fixed", "Fixed"}};
        float px = 380 + KxHost.ox(), pw = 680, pad = 26, w = pw - 2 * pad;
        List<Object[]> items = new ArrayList<>();
        float listH = 32;
        for (String[] s : sections) {
            if (!(log.get(s[0]) instanceof List<?> l) || l.isEmpty()) continue;
            List<List<String>> wrapped = new ArrayList<>();
            for (Object o : l) wrapped.add(Kx.wrap(String.valueOf(o), w - 36 - 24, 14, 500));
            items.add(new Object[] {s[1], wrapped});
            listH += 24;
            for (List<String> wl : wrapped) listH += wl.size() * 20 + 6;
            listH += 12;
        }
        if (items.isEmpty()) listH = 0;
        // the list gets the room that is left on screen; a longer list scrolls inside its box (wheel)
        float fixed = pad + 26 + 12 + 34 + 6 + 20 + 14 + 26 + 14 + 14 + 52 + 14 + 32 + pad;
        float viewH = items.isEmpty() ? 0 : Math.max(120, Math.min(listH, Kx.H - 60 - fixed));
        float ph = fixed + viewH;
        float py = Math.max(30, Math.min(110, (Kx.H - ph) / 2));
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad;
        Kx.chip("Updated", x, y);
        if (log.get("date") instanceof String d) Kx.textR(d, x + w, y, 12, 500, 0xFFD6CCF7);
        y += 26 + 12;
        Kx.head("Krovex " + ver, x, y, 26, 500, 0xFFFFFFFF);
        y += 34 + 6;
        Kx.text("Updated by itself from " + prev + ".", x, y, 14, 500, 0xFFD6CCF7);
        y += 20 + 14;
        float cx = x;
        for (String c : new String[] {"Settings kept", "Configs kept", "Keybinds kept"}) { Kx.chip(c, cx, y); cx += Kx.chipW(c, 11) + 8; }
        y += 26 + 14;
        if (!items.isEmpty()) {
            Kx.glass(x, y, w, viewH, 20);
            boolean scrolls = listH > viewH + .5f;
            float off = scrolls ? Kx.beginScroll("upd-notes", x, y + 2, w, viewH - 4, listH) : 0;
            float ly = y + 16 - off;
            for (Object[] it : items) {
                Kx.head((String) it[0], x + 18, ly, 13, 500, 0xFFFFFFFF);
                ly += 24;
                for (List<String> wl : (List<List<String>>) it[1]) {
                    Kx.text("●", x + 18, ly, 14, 500, Kx.col(0xFFC4B5FD));
                    for (String l : wl) { Kx.text(l, x + 18 + 24, ly, 14, 500, 0xFFFFFFFF); ly += 20; }
                    ly += 6;
                }
                ly += 12;
            }
            if (scrolls) Kx.endScroll();
            y += viewH + 14;
        }
        if (KxHost.btn("upd-ok", "Got it", x, y, w, 52, true, true)) close();
        y += 52 + 14;
        float lw = Kx.textW("Full changelog", 13, 700);
        if (Kx.hover("upd-log", x, y + 4, lw, 22)) Kx.rect(x, y + 24, lw, 1, 0, 0x80E6DEFB);
        Kx.text("Full changelog", x, y + 6, 13, 700, 0xFFE6DEFB);
        if (Kx.area("upd-log", x, y + 4, lw, 22))
            net.minecraft.util.Util.getOperatingSystem().open(java.net.URI.create("https://github.com/leocruzy969-source/krovex-client/commits/main"));
        String rs = "Restore previous version";
        float rw = Kx.chipW(rs, 12);
        if (Kx.hover("upd-restore", x + w - rw, y, rw, 32)) Kx.tip("The launcher installs the Krovex version it ships with. To go back, install the previous launcher from the releases page.", x + w - 300, y - 10, false);
        Kx.chip(rs, x + w - rw, y + 3, Kx.CHIP, 12);
        if (Kx.area("upd-restore", x + w - rw, y, rw, 32))
            Kx.confirm("Restore the previous version?", "Krovex " + prev + " is installed by its own launcher. This opens the releases page, where you can download it. Your settings, profiles and keybinds stay as they are.",
                    "Open releases page", () -> net.minecraft.util.Util.getOperatingSystem().open(java.net.URI.create("https://github.com/leocruzy969-source/krovex-releases/commits/main")));
        Kx.endEnter();
    }
}
