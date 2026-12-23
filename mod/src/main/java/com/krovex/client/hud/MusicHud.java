package com.krovex.client.hud;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.music.LrcLyrics;
import com.krovex.client.music.MusicPreferences;
import com.krovex.client.music.SpotifyTrack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.awt.Rectangle;
import java.util.Optional;

/**
 * Music in the redesign's look (RedesignModules "Music pill" and RedesignMusic): the pill (cover, title, artist,
 * equaliser, thin progress line; collapses to a pause dot) and the music card with lyrics (cover, title / artist,
 * previous - play/pause - next, ONE lyric line filling with the accent as it is sung, progress bar). The card replaces
 * the old Spotlight / Song cover looks; while it shows, the pill hides. Card buttons are clickable while the cursor is
 * free (chat, pause screen) through {@link HudClicks}; the same three actions have key binds.
 */
final class MusicHud {
    /** Panel strength from Music > "Pill and card background" (0 = outline only). */
    private static float background() {
        float o = com.krovex.client.KrovexClientMod.musicPreferences().hudBackground();
        return o <= .005f ? 0f : .55f + .45f * o;
    }

    static final LrcLyrics SAMPLE = LrcLyrics.parse("""
            [00:00.00]These are your lyrics
            [00:04.00]Drag this card anywhere
            [00:08.00]Scroll over it to resize
            [00:12.00]And your song plays here
            """);

    private static final String NOTE = "M6 2v8.3A2.5 2.5 0 1 0 8 13V5l5-1V2z";      // 16 units
    private static final String PREV_BAR = "M6 6v12", PREV_TRI = "M18 6v12L8 12z";
    private static final String NEXT_BAR = "M18 6v12", NEXT_TRI = "M6 6v12l10-6z";
    private static final String PLAY = "M8 5v14l11-7z";

    private float shrink;
    private long shrinkAt;

    // ------------------------------------------------------------------ pill

    Rectangle pill(DrawContext c, MinecraftClient client, HudElementLayout layout, Optional<SpotifyTrack> current, boolean editor) {
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        long now = System.nanoTime();
        float dt = shrinkAt == 0 ? 0f : Math.min(.1f, (now - shrinkAt) / 1e9f);
        shrinkAt = now;
        float target = !editor && (current.isEmpty() || !current.get().isPlaying()) ? 1f : 0f;
        float step = dt / .38f;
        shrink = shrink < target ? Math.min(target, shrink + step) : Math.max(target, shrink - step);
        float e = shrink * shrink * (3 - 2 * shrink);
        float full = 270, h = 44;
        float w = Glass.quant(full + (h - full) * e);
        String title = current.map(SpotifyTrack::title).orElse(editor ? "Your song" : "Not playing");
        String artist = current.map(SpotifyTrack::artist).orElse(editor ? "Artist" : "");
        float progress = current.map(SpotifyTrack::progressFraction).orElse(editor ? .42f : 0f);
        boolean playing = editor || current.map(SpotifyTrack::isPlaying).orElse(false);
        boolean showBar = prefs.showProgressBar();
        float k = background();
        Identifier cover = CoverArtBridge.current();
        HudContrast.onPanel(k);
        try { return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, h / 2);
            float ta = Math.clamp(1f - e * 1.7f, 0f, 1f);
            if (ta > .03f) {
                Glass.clip(1, 1, w - 2, h - 2);
                coverArt(c, cover, 7, 7, 30, 15, ta);
                float eqX = full - 16 - 18;
                float tx = 7 + 30 + 10, maxW = eqX - 10 - tx;
                Glass.text(Glass.fit(title, maxW, 13, 700), tx, 8, 13, 700, Glass.alpha(Glass.text, ta));
                Glass.text(Glass.fit(artist, maxW, 11, 500), tx, 8 + 13 + 4, 11, 500, Glass.alpha(Glass.dim, ta));
                equaliser(eqX, 14, playing, ta);
                if (showBar) {
                    Glass.rect(18, h - 3 - 2, w - 36, 2, 1, Glass.alpha(HudContrast.white(), .14f * ta));
                    if (progress > 0) Glass.rect(18, h - 5, Math.max(2, (w - 36) * progress), 2, 1, Glass.alpha(Glass.accent, ta));
                }
                Glass.unclip();
            }
            float ia = Math.clamp((e - .4f) / .6f, 0f, 1f);
            if (ia > .03f) {             // pause dot: two 4 x 16 bars
                float cx = w / 2;
                Glass.rect(cx - 6, h / 2 - 8, 4, 16, 2, Glass.alpha(HudContrast.accent(), ia));
                Glass.rect(cx + 2, h / 2 - 8, 4, 16, 2, Glass.alpha(HudContrast.accent(), ia));
            }
        }); } finally { HudContrast.end("music-widget", null, false); }
    }

    private static void equaliser(float x, float top, boolean playing, float a) {
        float[] base = {9, 15, 11, 14};
        double t = System.nanoTime() / 1e9;
        for (int i = 0; i < 4; i++) {
            float bh = playing ? 5 + (float) (10 * Math.abs(Math.sin(t * (2.1 + i * .7) + i * 1.3))) : base[i] * .45f;
            Glass.rect(x + i * 5, top + 16 - bh, 3, bh, 1.5f, Glass.alpha(HudContrast.accent(), a));
        }
    }

    /** The song's cover, or the accent placeholder with a note. */
    private static void coverArt(DrawContext c, Identifier cover, float x, float y, float size, float radius, float a) {
        Glass.shadow(x, y + 6, size, size, radius, 16, Glass.alpha(0xFF000000, .4f * a));
        if (cover != null) {
            int px = Math.round(Kx.px(x)), py = Math.round(Kx.px(y)), ps = Math.round(Kx.px(size));
            c.drawTexture(RenderPipelines.GUI_TEXTURED, cover, px, py, 0f, 0f, ps, ps, 64, 64, 64, 64, Glass.alpha(0xFFFFFFFF, a));
        } else {
            Glass.rect(x, y, size, size, radius, Glass.grad(135, Glass.alpha(Glass.mix(Glass.accent, 0xFFFFFFFF, .7f), a),
                    Glass.alpha(Glass.accent, a), Glass.alpha(0xFF1B0F3A, a)));
            float n = size * .44f;
            Glass.icon16(NOTE, x + (size - n) / 2, y + (size - n) / 2, n, Glass.alpha(0xE6FFFFFF, a));
        }
        Glass.outline(x, y, size, size, radius, 1, Glass.alpha(0x40FFFFFF, a));
    }

    // ------------------------------------------------------------------ card

    Rectangle card(DrawContext c, HudElementLayout layout, SpotifyTrack track, LrcLyrics lyrics, long progressMs, boolean sample) {
        boolean playing = sample || track.isPlaying();
        String title = sample ? "Your song" : track.title();
        String artist = sample ? "Artist" : track.artist() == null ? "" : track.artist();
        float progress = sample ? progressMs / 16_000f : track.progressFraction();
        String line = "";
        float sung = 0f;
        if (lyrics != null && !lyrics.isEmpty()) {
            int i = lyrics.indexAt(progressMs);
            if (i >= 0) {
                line = lyrics.text(i);
                long s = lyrics.startMs(i), end = lyrics.endMs(i);
                if (end <= s) end = s + 4000;
                sung = Math.clamp((progressMs - s) / (float) Math.max(1, Math.min(end - s, 6000)), 0f, 1f);
            }
        }
        final String lyric = line;
        final float fill = sung;
        float w = 460, h = 16 + 62 + 14 + 22 + 14 + 5 + 18;
        float k = background();
        Identifier cover = sample ? null : CoverArtBridge.current();
        HudContrast.onPanel(k);
        try { return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 24);
            int white = HudContrast.white();
            coverArt(c, cover, 16, 16, 62, 16, 1f);
            // controls on the right: prev 22, gap 12, play 38, gap 12, next 22
            float cy = 16 + 31, nx = w - 20 - 22, px = nx - 12 - 38, vx = px - 12 - 22;
            Glass.stroke24(PREV_BAR, vx, cy - 11, 22, 2.2f, white);
            Glass.icon24(PREV_TRI, vx, cy - 11, 22, white);
            Glass.glow(px - 12, cy - 31, 62, 62, Glass.alpha(Glass.accent, .45f));
            Glass.rect(px, cy - 19, 38, 38, 19, Glass.grad(180, Glass.mix(Glass.accent, 0xFFFFFFFF, .7f), Glass.accent));
            Glass.rect(px + 8, cy - 18, 22, 1, .5f, 0x80FFFFFF);
            if (playing) {
                Glass.rect(px + 38 * 7 / 24f, cy - 19 + 38 * 5 / 24f, 38 * 4 / 24f, 38 * 14 / 24f, 1.5f, 0xFFFFFFFF);
                Glass.rect(px + 38 * 13 / 24f, cy - 19 + 38 * 5 / 24f, 38 * 4 / 24f, 38 * 14 / 24f, 1.5f, 0xFFFFFFFF);
            } else {
                Glass.icon24(PLAY, px + 38 * 2 / 24f, cy - 19 + 38 * 2 / 24f, 38 * 20 / 24f, 0xFFFFFFFF);
            }
            Glass.stroke24(NEXT_BAR, nx, cy - 11, 22, 2.2f, white);
            Glass.icon24(NEXT_TRI, nx, cy - 11, 22, white);
            if (Glass.preview == null) {
                HudClicks.add(Glass.gui(vx - 6, cy - 17, 34, 34), "previous");
                HudClicks.add(Glass.gui(px - 2, cy - 21, 42, 42), "toggle");
                HudClicks.add(Glass.gui(nx - 6, cy - 17, 34, 34), "next");
            }
            // title / artist
            float tx = 16 + 62 + 14, maxW = vx - 14 - tx;
            Glass.text(Glass.fit(title, maxW, 17, 800), tx, cy - (17 + 6 + 13) / 2f, 17, 800, Glass.text);
            Glass.text(Glass.fit(artist, maxW, 13, 500), tx, cy - (17 + 6 + 13) / 2f + 17 + 6, 13, 500, Glass.dim);
            // the line being sung: unsung part tinted with the accent, sung part white (karaoke)
            float ly = 16 + 62 + 14;
            float a = playing ? 1f : .55f;
            String shown = Glass.fit(lyric.isEmpty() ? "♪" : lyric, w - 36, 21, 800);
            float lw = Glass.w(shown, 21, 800), lx = (w - lw) / 2;
            Glass.text(shown, lx, ly, 21, 800, Glass.alpha(Glass.mix(Glass.accent, white, .55f), a));
            if (fill > 0 && !lyric.isEmpty()) {
                Glass.clip(lx - 2, ly - 4, 2 + lw * fill, 30);
                Glass.text(shown, lx, ly, 21, 800, Glass.alpha(white, a));
                Glass.unclip();
            }
            float by = ly + 22 + 14;
            Glass.rect(16, by, w - 36, 5, 2.5f, Glass.alpha(white, .14f));
            if (progress > 0) Glass.rect(16, by, Math.max(5, (w - 36) * Math.clamp(progress, 0f, 1f)), 5, 2.5f,
                    Glass.grad(90, Glass.accent, Glass.mix(Glass.accent, 0xFFFFFFFF, .5f)));
        }); } finally { HudContrast.end("hud-lyrics", null, false); }
    }

    /** Small bridge so the HUD package does not depend on the music package's class layout. */
    static final class CoverArtBridge {
        static Identifier current() {
            try { return com.krovex.client.music.CoverArt.current(); } catch (RuntimeException e) { return null; }
        }
    }
}
