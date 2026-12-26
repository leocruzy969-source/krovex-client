package com.krovex.client.gui.kx.menu;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.music.MusicApp;
import com.krovex.client.music.MusicPreferences;
import com.krovex.client.music.SpotifyTrack;

/**
 * Music (Main.dc.html isMusic): now-playing card on the left, the four switches on the right, and the old Music tab's
 * options under them (the music app to follow, sky text, automatic lyrics, .lrc import, music keys, pill size and opacity).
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
        MusicApp app = prefs.musicApp();
        String where = app == MusicApp.ANY ? "Play something on this PC" : app == MusicApp.BROWSER ? "Play something in your browser" : "Start a song in " + app.label;
        String sub = !prefs.enabled() ? "Turn it on to see the song you play, with lyrics"
                : playing ? (track.artist() == null || track.artist().isBlank() ? "" : track.artist() + " \u00b7 ") + MusicApp.playingName() + " now playing"
                : where + " and it appears here.";
        Kx.head(Kx.fit(title, cw - 44, 18, 500), x + 22, ty, 18, 500, 0xFFFFFFFF);
        Kx.text(Kx.fit(sub, cw - 44, Kx.sz(13), 500), x + 22, ty + 28, Kx.sz(13), 500, Kx.SUB);
        ty += 50 + 16;
        // some apps never say how long a song is: no empty bar then
        if (!playing || track.durationMs() > 0) Kx.rect(x + 22, ty, cw - 44, 6, 3, 0x33FFFFFF);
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
        String[][] rows = {{"Music card", "Song, controls and the line being sung on your HUD"}, {"Sky lyrics", "Big 3D lyrics that hang in the sky"},
                {"Music pill", "Compact now-playing pill on the HUD"}, {"Song time label", "Show elapsed and total time"}};
        float rh = 70;
        // the real height of the list, measured on the frame before (the old fixed sum had fallen behind the rows)
        float total = listHeight > 0 ? listHeight : rows.length * (rh + 12) + 13 * (rh + 12) + 90;
        float off = Kx.beginScroll("music-list", rx - 4, y - 4, rw + 8, h + 8, total + 8);
        float ry = y - off;
        ry += appCard(prefs, rx, ry, rw, t) + 12;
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
        Ui.label("SKY LYRICS", rx + 4, ry + 4);
        ry += 26;
        ry += choiceCard("music-sky", "Style", switch (prefs.skyStyle()) {
            case "WALL" -> "A big glass wall in the distance with the lines before and after.";
            case "FLOATING" -> "Every word gets its own place around you as it is sung.";
            case "STARS" -> "Stars gather into the words and a comet lights them up.";
            default -> "The line stands in a wide arc over the horizon.";
        }, MusicPreferences.SKY_STYLES, new String[] {"Sky arc", "Karaoke wall", "Words around you", "Stardust"}, prefs.skyStyle(), v -> { prefs.setSkyStyle(v); save(prefs); }, 0, rx, ry, rw) + 12;
        if (Ui.buttonRow("music-example", "See it without music", "Shows made-up lyrics for 20 seconds when you close the menu", "Show an example", rx, ry, rw, rh)) {
            com.krovex.client.hud.SkyLyrics.showExample();
            Kx.toast("Close the menu to see it");
        }
        ry += rh + 12;
        float sv = ModulesPage.sliderRow("music-size", "Size", Math.round(prefs.skyScale() * 100) + "%", rx, ry, rw, 40, 200, 5, prefs.skyScale() * 100);
        if (Math.abs(sv / 100 - prefs.skyScale()) > .001f) prefs.setSkyScale(sv / 100);
        if (ModulesPage.released("music-size")) save(prefs);
        ry += 78 + 12;
        float sh = ModulesPage.sliderRow("music-height", "Height in the sky", Math.round(prefs.skyHeight()) + "\u00b0", rx, ry, rw, 10, 60, 1, prefs.skyHeight());
        if (Math.abs(sh - prefs.skyHeight()) > .01f) prefs.setSkyHeight(sh);
        if (ModulesPage.released("music-height")) save(prefs);
        ry += 78 + 12;
        float sg = ModulesPage.sliderRow("music-glow", "Glow", Math.round(prefs.skyGlow() * 100) + "%", rx, ry, rw, 0, 200, 5, prefs.skyGlow() * 100);
        if (Math.abs(sg / 100 - prefs.skyGlow()) > .001f) prefs.setSkyGlow(sg / 100);
        if (ModulesPage.released("music-glow")) save(prefs);
        ry += 78 + 12;
        boolean own = prefs.skyColour().equals("CUSTOM");
        float skyColourH = choiceCard("music-skycolour", "Colour", switch (prefs.skyColour()) {
            case "CUSTOM" -> "Your own colour.";
            case "COVER" -> "The strongest colour of the song's cover.";
            default -> "Follows your theme colour.";
        }, MusicPreferences.SKY_COLOURS, new String[] {"Theme", "Custom", "Song cover"}, prefs.skyColour(), v -> { prefs.setSkyColour(v); save(prefs); }, own ? Kx.PICKER_H + 10 : 0, rx, ry, rw);
        if (own) {
            int picked = Kx.colourPicker("music-skycolour-pick", prefs.skyCustomColour(), rx + 18, ry + skyColourH - Kx.PICKER_H - 16, rw - 36);
            if (picked != prefs.skyCustomColour()) prefs.setSkyCustomColour(picked);
            boolean endH = ModulesPage.released("music-skycolour-pick-hue"), endS = ModulesPage.released("music-skycolour-pick-shade");
            if (endH || endS) save(prefs);
        }
        ry += skyColourH + 12;
        boolean nv = Ui.toggleRow("music-follow", "Follow my view", "Off: the text hangs in the sky and turns after you slowly", rx, ry, rw, rh, prefs.skyFollowView());
        if (nv != prefs.skyFollowView()) { prefs.setSkyFollowView(nv); save(prefs); }
        ry += rh + 12;
        nv = Ui.toggleRow("music-through", "Show through hills and roofs", "Letters behind blocks stay faintly visible", rx, ry, rw, rh, prefs.skyThrough());
        if (nv != prefs.skyThrough()) { prefs.setSkyThrough(nv); save(prefs); }
        ry += rh + 12;
        nv = Ui.toggleRow("music-outline", "Outlined letters", "White letters with a line in your colour", rx, ry, rw, rh, prefs.skyOutline());
        if (nv != prefs.skyOutline()) { prefs.setSkyOutline(nv); save(prefs); }
        ry += rh + 12;
        float ls = ModulesPage.sliderRow("music-spacing", "Letter spacing", String.format(java.util.Locale.ROOT, "%.1f", prefs.skyLetterSpacing()), rx, ry, rw, 0, 8, .5f, prefs.skyLetterSpacing());
        if (Math.abs(ls - prefs.skyLetterSpacing()) > .001f) prefs.setSkyLetterSpacing(ls);
        if (ModulesPage.released("music-spacing")) save(prefs);
        ry += 78 + 12;
        Ui.label("LYRICS, PILL AND CARD", rx + 4, ry + 4);
        ry += 26;
        nv = Ui.toggleRow("music-auto", "Find lyrics automatically", "Looks the song up on LRCLIB (artist, title and length only)", rx, ry, rw, rh, prefs.autoLyrics());
        if (nv != prefs.autoLyrics()) { prefs.setAutoLyrics(nv); save(prefs); }
        ry += rh + 12;
        if (app.videos() && prefs.autoLyrics()) {
            nv = Ui.toggleRow("music-video", "Look up lyrics for videos too", "Sends the title, channel and length of what you play to LRCLIB", rx, ry, rw, rh, prefs.videoLyrics());
            if (nv != prefs.videoLyrics()) { prefs.setVideoLyrics(nv); save(prefs); }
            ry += rh + 12;
        }
        // the file belongs to the song playing now; every song can have its own
        var file = playing ? KrovexClientMod.ownLyricsSong() : null;
        String lrc = file != null ? KrovexClientMod.ownLyricsWork(file) ? "This song uses " + file.name() : file.name() + " could not be read. Remove it and import it again"
                : playing ? "No file for " + track.title() : "Play the song first, then import its lyrics";
        if (Ui.buttonRow("music-lrc", "Lyrics file (.lrc)", lrc, file == null ? "Import lyrics" : "Remove", rx, ry, rw, rh)) {
            if (file == null) importLrc(playing ? track : null);
            else { KrovexClientMod.removeOwnLyrics(file); Kx.toast("Lyrics file removed from this song"); }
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

    /** "Music app": one pill per choice, wrapping. Returns its height. */
    private static float appCard(MusicPreferences prefs, float x, float y, float w, float t) {
        MusicApp now = prefs.musicApp();
        float avail = w - 36, px = 0;
        int rows = 1;
        for (MusicApp a : MusicApp.values()) {
            float pw = Ui.pillW(a.label);
            if (px > 0 && px + pw > avail) { rows++; px = 0; }
            px += pw + 8;
        }
        String hint = switch (now) {
            case BROWSER -> "YouTube and other sites in Chrome, Edge, Firefox, Opera GX, Brave and more. No sign-in.";
            case ANY -> "Follows the app Windows shows in its own media controls. No sign-in.";
            default -> "Open " + now.label + " and play a song. No sign-in needed.";
        };
        float h = 72 + rows * 44 + 8;
        Kx.enter(t - .04f, .5f, 12, .97f, x + w / 2, y + h / 2);
        Kx.glass(x, y, w, h, 22);
        Kx.text("Music app", x + 18, y + 18, 15, 800, 0xFFFFFFFF);
        Kx.text(Kx.fit(hint, avail, Kx.sz(12), 500), x + 18, y + 40, Kx.sz(12), 500, Kx.SUB);
        px = 0;
        float py = y + 72;
        for (MusicApp a : MusicApp.values()) {
            float pw = Ui.pillW(a.label);
            if (px > 0 && px + pw > avail) { py += 44; px = 0; }
            if (Ui.tabPill("music-app-" + a.key, a.label, x + 18 + px, py, 36, a == now) && a != now) {
                prefs.setMusicApp(a);
                save(prefs);
            }
            px += pw + 8;
        }
        Kx.endEnter();
        return h;
    }

    /** A card with one pill for each choice, wrapping onto more rows; {@code extra} = room kept free at the bottom. Returns its height. */
    private static float choiceCard(String id, String title, String hint, java.util.List<String> values, String[] labels, String now, java.util.function.Consumer<String> pick,
                                    float extra, float x, float y, float w) {
        float avail = w - 36, px = 0;
        int rows = 1;
        for (String l : labels) {
            float pw = Ui.pillW(l);
            if (px > 0 && px + pw > avail) { rows++; px = 0; }
            px += pw + 8;
        }
        float h = 72 + rows * 44 + 8 + extra;
        Kx.glass(x, y, w, h, 22);
        Kx.text(title, x + 18, y + 18, 15, 800, 0xFFFFFFFF);
        Kx.text(Kx.fit(hint, avail, Kx.sz(12), 500), x + 18, y + 40, Kx.sz(12), 500, Kx.SUB);
        px = 0;
        float py = y + 72;
        for (int i = 0; i < labels.length; i++) {
            float pw = Ui.pillW(labels[i]);
            if (px > 0 && px + pw > avail) { py += 44; px = 0; }
            boolean on = values.get(i).equals(now);
            if (Ui.tabPill(id + "-" + values.get(i), labels[i], x + 18 + px, py, 36, on) && !on) pick.accept(values.get(i));
            px += pw + 8;
        }
        return h;
    }

    private static float listHeight;

    static void save(MusicPreferences prefs) { prefs.save(KrovexConfigPaths.musicPreferencesFile()); }

    private static void importLrc(SpotifyTrack song) {
        boolean web = MusicApp.webPlaying();
        Thread th = new Thread(() -> {
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Import lyrics", null, null, "Lyrics (*.lrc)", false);
            if (path != null) KrovexClientMod.importLyrics(java.nio.file.Path.of(path), song, web, Kx::toast);
        }, "krovex-import-lrc");
        th.setDaemon(true);
        th.start();
    }
}
