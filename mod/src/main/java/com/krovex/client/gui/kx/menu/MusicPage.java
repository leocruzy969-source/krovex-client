package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.music.MusicPreferences;
import com.krovex.client.music.SpotifyTrack;

/**
 * Music (Main.dc.html isMusic): now-playing card on the left, the four switches on the right, and the old Music tab's
 * options under them (sky text, automatic lyrics, .lrc import, music keys, pill size and opacity).
 *
 * The design's "Connect Spotify" button: the audit found Spotify sign-in cannot be reached (no real app id) and that
 * Music reads the Windows media session instead, with no sign-in. The button therefore turns Music on and off.
 */
final class MusicPage implements Page {
    @Override
    public void draw(KxMenuScreen menu, float x, float y, float w, float h, float t) {
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        var client = KrovexClientMod.spotifyNowPlayingClient();
        SpotifyTrack track = client == null ? null : client.currentTrack().orElse(null);
        boolean playing = prefs.enabled() && track != null && track.hasTrack();
        // ---------------- now playing card
        float cw = 380;
        Kx.enter(t, .5f, 12, .97f, x + cw / 2, y + h / 2);
        Kx.glass(x, y, cw, h, 22);
        Kx.gloss(x, y, cw, h, 22);
        float art = h - 22 - 22 - 16 - 50 - 16 - 6 - 16 - 44 - 22;
        Kx.box(x + 22, y + 22, cw - 44, art, 20, Kx.gradStops(145, new int[] {Kx.L1, Kx.ACC, 0xFF3B0F8F}, new double[] {0, .55, 1}), 1, 0x4DFFFFFF);
        var cover = playing ? com.krovex.client.music.CoverArt.current() : null;
        if (cover != null) {
            // the album cover, square, centred in the art box
            float cs = Math.min(cw - 44, art) - 24;
            float ax = x + cw / 2 - cs / 2, ay = y + 22 + art / 2 - cs / 2;
            int px = Math.round(Kx.px(ax)), py = Math.round(Kx.px(ay)), ps = Math.round(Kx.px(cs));
            Kx.c.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, cover, px, py, 0f, 0f, ps, ps, 64, 64, 64, 64, 0xFFFFFFFF);
            Kx.outline(ax, ay, cs, cs, 2, 1, 0x40FFFFFF);
        } else Kx.icon(KxMenuScreen.ICONS.get("Music"), x + cw / 2 - 48, y + 22 + art / 2 - 48, 96, 1.5f, 0xD9FFFFFF);
        float ty = y + 22 + art + 16;
        String title = !prefs.enabled() ? "Music is off" : playing ? track.title() : "Nothing is playing";
        String sub = !prefs.enabled() ? "Turn it on to see what Spotify is playing, with lyrics" : playing ? track.artist() + " · Spotify now playing" : "Start a song in Spotify and it appears here.";
        Kx.head(Kx.fit(title, cw - 44, 18, 500), x + 22, ty, 18, 500, 0xFFFFFFFF);
        Kx.text(Kx.fit(sub, cw - 44, Kx.sz(13), 500), x + 22, ty + 28, Kx.sz(13), 500, Kx.SUB);
        ty += 50 + 16;
        Kx.rect(x + 22, ty, cw - 44, 6, 3, 0x33FFFFFF);
        float frac = playing ? track.progressFraction() : 0;
        if (frac > 0) Kx.rect(x + 22, ty, Math.max(6, (cw - 44) * frac), 6, 3, 0xFFFFFFFF);
        if (playing && prefs.showProgressBar()) Kx.textR(track.timeLabel(), x + cw - 22, ty + 10, 11, 600, Kx.SUB);
        ty += 6 + 16 + 6;
        if (Kx.pill("music-power", prefs.enabled() ? "Turn Music off" : "Turn Music on", x + 22, ty, cw - 44, 44, Kx.Pill.WHITE)) {
            prefs.setEnabled(!prefs.enabled());
            save(prefs);
            Kx.toast(prefs.enabled() ? "Music on" : "Music off");
        }
        Kx.endEnter();
        // ---------------- switches + the old options
        float rx = x + cw + 18, rw = w - cw - 18;
        var layout = KrovexClientMod.hudProfileStore().active().layoutFor("music-widget");
        String[][] rows = {{"Music card", "Song, controls and the line being sung on your HUD"}, {"Sky lyrics", "Lyrics drawn across the sky"},
                {"Music pill", "Compact now-playing pill on the HUD"}, {"Song time label", "Show elapsed and total time"}};
        float rh = 70;
        // the real height of the list, measured on the frame before (the old fixed sum had fallen behind the rows)
        float total = listHeight > 0 ? listHeight : rows.length * (rh + 12) + 13 * (rh + 12) + 90;
        float off = Kx.beginScroll("music-list", rx - 4, y - 4, rw + 8, h + 8, total + 8);
        float ry = y - off;
        for (int i = 0; i < rows.length; i++) {
            boolean cur = switch (i) { case 0 -> prefs.hudLyricsEnabled(); case 1 -> prefs.skyLyricsEnabled(); case 2 -> layout.visible(); default -> prefs.showProgressBar(); };
            Kx.enter(t - .07f * (i + 1), .5f, 12, .97f, rx + rw / 2, ry + rh / 2);
            boolean nv = Ui.toggleRow("music-" + i, rows[i][0], rows[i][1], rx, ry, rw, rh, cur);
            Kx.endEnter();
            if (nv != cur) {
                switch (i) {
                    case 0 -> prefs.setHudLyricsEnabled(nv); case 1 -> prefs.setSkyLyricsEnabled(nv);
                    case 2 -> { layout.setVisible(nv); KrovexClientMod.hudProfileStore().save(); }
                    default -> prefs.setShowProgressBar(nv);
                }
                save(prefs);
            }
            ry += rh + 12;
        }
        Ui.label("LYRICS AND SKY TEXT", rx + 4, ry + 4);
        ry += 26;
        // the music card is the only HUD lyrics look now (Spotlight / Song cover were replaced by it)
        Kx.glass(rx, ry, rw, rh, 22);
        Kx.text("Sky text style", rx + 18, ry + rh / 2 - 8, 15, 800, 0xFFFFFFFF);
        float bx = rx + rw - 18;
        for (String[] o : new String[][] {{"Floating", "FLOATING"}, {"In the sky", "SKY"}}) {
            float bw = Ui.pillW(o[0]);
            bx -= bw;
            if (Ui.tabPill("music-sky-" + o[1], o[0], bx, ry + (rh - 36) / 2, 36, prefs.skyStyle().equals(o[1]))) { prefs.setSkyStyle(o[1]); save(prefs); }
            bx -= 8;
        }
        ry += rh + 12;
        boolean nv = Ui.toggleRow("music-follow", "Sky text follows your view", "Off keeps the words where they appear in the world", rx, ry, rw, rh, prefs.skyFollowView());
        if (nv != prefs.skyFollowView()) { prefs.setSkyFollowView(nv); save(prefs); }
        ry += rh + 12;
        nv = Ui.toggleRow("music-outline", "Outlined sky text", "Off draws filled letters in your theme colour", rx, ry, rw, rh, prefs.skyOutline());
        if (nv != prefs.skyOutline()) { prefs.setSkyOutline(nv); save(prefs); }
        ry += rh + 12;
        float sv = ModulesPage.sliderRow("music-size", "Sky text size", Math.round(prefs.skyScale() * 100) + "%", rx, ry, rw, 40, 200, 5, prefs.skyScale() * 100);
        if (Math.abs(sv / 100 - prefs.skyScale()) > .001f) prefs.setSkyScale(sv / 100);
        if (ModulesPage.released("music-size")) save(prefs);
        ry += 78 + 12;
        float ls = ModulesPage.sliderRow("music-spacing", "Letter spacing", String.format(java.util.Locale.ROOT, "%.1f", prefs.skyLetterSpacing()), rx, ry, rw, 0, 8, .5f, prefs.skyLetterSpacing());
        if (Math.abs(ls - prefs.skyLetterSpacing()) > .001f) prefs.setSkyLetterSpacing(ls);
        if (ModulesPage.released("music-spacing")) save(prefs);
        ry += 78 + 12;
        nv = Ui.toggleRow("music-auto", "Find lyrics automatically", "Looks the song up on LRCLIB (artist, title and length only)", rx, ry, rw, rh, prefs.autoLyrics());
        if (nv != prefs.autoLyrics()) { prefs.setAutoLyrics(nv); save(prefs); }
        ry += rh + 12;
        String lrc = prefs.lyricsFilePath() == null || prefs.lyricsFilePath().isBlank() ? "No file imported" : java.nio.file.Path.of(prefs.lyricsFilePath()).getFileName().toString();
        if (Ui.buttonRow("music-lrc", "Lyrics file (.lrc)", lrc, prefs.lyricsFilePath() == null || prefs.lyricsFilePath().isBlank() ? "Import lyrics" : "Remove", rx, ry, rw, rh)) {
            if (prefs.lyricsFilePath() == null || prefs.lyricsFilePath().isBlank()) importLrc(prefs);
            else { prefs.setLyricsFilePath(null); save(prefs); Kx.toast("Lyrics file removed"); }
        }
        ry += rh + 12;
        float bg = ModulesPage.sliderRow("music-bg", "Pill and card background", Math.round(prefs.hudBackground() * 100) + "%", rx, ry, rw, 0, 100, 5, prefs.hudBackground() * 100);
        if (Math.abs(bg / 100 - prefs.hudBackground()) > .001f) prefs.setHudBackground(bg / 100);
        if (ModulesPage.released("music-bg")) save(prefs);
        ry += 78 + 12;
        // own colour for the music pill and lyrics card (theme accent by default), like the HUD modules' Colour choice
        float colH = prefs.ownColour() ? rh + 10 + Kx.PICKER_H + 16 : rh;
        Kx.glass(rx, ry, rw, colH, 22);
        Kx.text("Pill and card colour", rx + 18, ry + rh / 2 - 17, 15, 800, 0xFFFFFFFF);
        Kx.text(prefs.ownColour() ? "Your own colour" : "Follows your theme colour", rx + 18, ry + rh / 2 + 3, Kx.sz(12), 500, Kx.SUB);
        float cbx = rx + rw - 18;
        for (int k = 1; k >= 0; k--) {
            String lbl = k == 0 ? "Theme" : "Custom";
            float bw2 = Ui.pillW(lbl);
            cbx -= bw2;
            if (Ui.tabPill("music-colour-" + k, lbl, cbx, ry + (rh - 36) / 2, 36, prefs.ownColour() == (k == 1)) && prefs.ownColour() != (k == 1)) {
                prefs.setOwnColour(k == 1);
                save(prefs);
            }
            cbx -= 8;
        }
        if (prefs.ownColour()) {
            int picked = Kx.colourPicker("music-colour-pick", prefs.customColour(), rx + 18, ry + rh + 10, rw - 36);
            if (picked != prefs.customColour()) prefs.setCustomColour(picked);
            // save once when a drag on either bar ends (the picker's own ids are <id>-hue / <id>-shade)
            boolean endH = ModulesPage.released("music-colour-pick-hue"), endS = ModulesPage.released("music-colour-pick-shade");
            if (endH || endS) save(prefs);
        }
        ry += colH + 12;
        nv = Ui.toggleRow("music-hide", "Hide the pill when nothing plays", null, rx, ry, rw, rh, prefs.hideWhenStopped());
        if (nv != prefs.hideWhenStopped()) { prefs.setHideWhenStopped(nv); save(prefs); }
        ry += rh + 12;
        Ui.label("MUSIC KEYS", rx + 4, ry + 4);
        ry += 26;
        String[] names = {"Play / pause", "Next song", "Previous song"};
        var keys = new net.minecraft.client.option.KeyBinding[] {KrovexClientMod.MUSIC_PLAY_PAUSE_KEY, KrovexClientMod.MUSIC_NEXT_TRACK_KEY, KrovexClientMod.MUSIC_PREVIOUS_TRACK_KEY};
        for (int i = 0; i < 3; i++) {
            String label = KxBind.capturing(keys[i]) ? "Press a key…" : KxBind.name(keys[i]);
            if (Ui.buttonRow("music-key-" + i, names[i], i == 0 ? "Click, then press a key. Esc clears it." : null, label, rx, ry, rw, rh))
                KxBind.start(keys[i], names[i]);
            ry += rh + 12;
        }
        listHeight = ry + off - y;
        Kx.endScroll();
    }

    private static float listHeight;

    static void save(MusicPreferences prefs) { prefs.save(KrovexConfigPaths.musicPreferencesFile()); }

    private static void importLrc(MusicPreferences prefs) {
        Thread th = new Thread(() -> {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Import lyrics", null, null, "Lyrics (*.lrc)", false);
            if (path == null) return;
            net.minecraft.client.MinecraftClient.getInstance().execute(() -> {
                prefs.setLyricsFilePath(path);
                save(prefs);
                Kx.toast("Lyrics imported");
            });
        }, "krovex-import-lrc");
        th.setDaemon(true);
        th.start();
    }
}
