package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.screens.pause.PauseWidgets;
import com.krovex.client.music.LocalMediaSession;
import com.krovex.client.music.SpotifyTrack;
import org.lwjgl.glfw.GLFW;

/**
 * The "now playing" card of the Scene title screen: under the left button column, as wide as it, drawn like the Scene
 * buttons (dark glass, light edge on hover). Shown only while a Spotify song plays; fades in and out. Rounded cover
 * (deck picture, same as the Dock card), title, "artist \u00b7 Spotify", previous / play-pause / next, elapsed - bar -
 * length. Dragging the bar jumps in the song; the jump is sent once, on release.
 */
final class SceneMusicCard {
    private SceneMusicCard() {}

    static final float H = 92, GAP = 18;

    private static final String ID = "scene-music", SEEK = "scene-music-seek";
    private static SpotifyTrack last;
    private static boolean seeking;
    private static float seekFrac;
    private static long lastDraw;

    /**
     * Draws the card at (x, y), w wide, if a song plays and it fits above {@code maxBottom}. {@code intro} = 0..1 fade of the
     * title intro.
     */
    static void draw(float x, float y, float w, float maxBottom, float intro) {
        // a drag still held when the screen was left must not jump in the song when it comes back
        long now = System.nanoTime();
        if (now - lastDraw > 250_000_000L) seeking = false;
        lastDraw = now;
        SpotifyTrack track = PauseWidgets.track();
        boolean playing = track != null;          // a song is loaded (playing or paused); gone when music is off or Spotify closes
        boolean room = y + H <= maxBottom;
        float a = Kx.fade(ID + "#show", playing && room, .25f) * Math.clamp(intro, 0f, 1f);
        if (track != null) last = track;
        SpotifyTrack shown = track != null ? track : last;
        if (a <= 0.001f || shown == null || !room) { seeking = false; return; }

        Kx.pushAlpha(a);
        try {
            body(x, y, w, shown);
        } finally {
            Kx.popAlpha();
        }

        // the rounded cover is a deck picture (same one the Dock card shows); without one, the note tile
        boolean cover = false;
        float cs = 64, cx = x + 14, cy = y + 14, cr = 12;
        float gs = Math.max(1e-3f, Kx.guiScale());
        DeckGfx.begin(Kx.c, Kx.mx * Kx.u / gs, Kx.my * Kx.u / gs);
        try {
            DeckGfx.pushAlpha(a);
            float s = Math.max(1e-6f, DeckGfx.s());
            float[] win = DeckGfx.window();
            cover = PauseWidgets.cover(Kx.px(cx) / s + win[0], Kx.px(cy) / s + win[1], Kx.px(cs) / s, Kx.px(cr) / s);
            DeckGfx.popAlpha();
        } finally {
            DeckGfx.end();
        }
        if (!cover) {
            Kx.pushAlpha(a);
            Kx.box(cx, cy, cs, cs, cr, Kx.solid(0x29FFFFFF), 1, 0x26FFFFFF);
            Kx.icon(PauseWidgets.NOTE, cx + cs * .27f, cy + cs * .27f, cs * .46f, 1.8f, 0xD9FFFFFF);
            Kx.popAlpha();
        }
    }

    private static void body(float x, float y, float w, SpotifyTrack track) {
        // hover first: the inner buttons below take over the hot widget when the mouse is on them
        boolean over = Kx.hover(ID, x, y, w, H);
        float hv = Kx.fade(ID + "#h", over, .15f);
        float r = 18;
        Kx.shadow(x, y, w, H, r, 8, 22, 0x59000000);
        Kx.box(x, y, w, H, r, Kx.grad(160, 0xC21A1036, 0xD10E0820), 1, over ? 0x80C4B5FD : 0x33FFFFFF);
        if (hv > 0) Kx.rect(x, y, w, H, r, (Math.round(hv * 0x10) << 24) | 0xFFFFFF);

        // controls (top right): previous, play / pause (accent, like the Singleplayer button), next
        float ps = 34, top = y + 14, pcy = top + 17;
        float nx = x + w - 14 - 26, px = nx - 4 - ps, vx = px - 4 - 26;
        if (iconButton(ID + "-prev", PauseWidgets.PREV, vx, pcy, 13)) KrovexClientMod.musicAction("previous");
        if (play(px, pcy - ps / 2, ps, track.isPlaying())) KrovexClientMod.musicAction("toggle");
        if (iconButton(ID + "-next", PauseWidgets.NEXT, nx, pcy, 13)) KrovexClientMod.musicAction("next");

        // title and "artist \u00b7 Spotify"
        float tx = x + 14 + 64 + 14, tw = vx - 8 - tx;
        float ts = Kx.sz(15), ss = Kx.sz(12);
        Kx.text(Kx.fit(track.title() == null ? "" : track.title(), tw, ts, 800), tx, y + 17, ts, 800, 0xFFFFFFFF);
        String artist = track.artist() == null || track.artist().isBlank() ? "" : track.artist();
        String sub = artist.isEmpty() ? com.krovex.client.music.MusicApp.playingName() : artist + " \u00b7 " + com.krovex.client.music.MusicApp.playingName();
        Kx.text(Kx.fit(sub, tw, ss, 500), tx, y + 17 + ts + 5, ss, 500, 0xCCE9E2FF);

        // bottom row: elapsed - bar - length (drag the bar to jump; sent once on release)
        float rowY = y + 70, ms = Kx.sz(11), rx = x + w - 14;
        boolean canSeek = track.durationMs() > 0 && LocalMediaSession.get().available();
        long shownMs = track.durationMs() > 0 ? Math.min(track.progressMs(), track.durationMs()) : track.progressMs();
        if (seeking && canSeek) shownMs = (long) (seekFrac * track.durationMs());
        String ea = SpotifyTrack.clock(shownMs);
        String eb = track.durationMs() > 0 ? SpotifyTrack.clock(track.durationMs()) : "-:--";
        float wa = Kx.textW(ea, ms, 600), wb = Kx.textW(eb, ms, 600);
        Kx.text(ea, tx, rowY - ms / 2 - 1, ms, 600, 0xB3E9E2FF);
        Kx.text(eb, rx - wb, rowY - ms / 2 - 1, ms, 600, 0xB3E9E2FF);
        float barX = tx + wa + 10, barW = rx - wb - 10 - barX;
        if (barW > 12) {
            boolean barOver = canSeek && Kx.hover(SEEK, barX - 4, rowY - 8, barW + 8, 16);
            if (canSeek) Kx.clicked(SEEK, barX - 4, rowY - 8, barW + 8, 16);
            boolean held = canSeek && Kx.isActive(SEEK) && leftDown();
            if (held) {
                seeking = true;
                seekFrac = Math.clamp((Kx.mx - barX) / barW, 0f, 1f);
            } else if (seeking) {
                // released (on or off the bar): jump once
                seeking = false;
                if (canSeek) LocalMediaSession.get().seek((long) (seekFrac * track.durationMs()));
            }
            if (!canSeek) seeking = false;
            boolean hot = seeking || barOver;
            float bh = hot ? 5f : 3.5f, bt = rowY - bh / 2;
            float f = seeking ? seekFrac : Math.clamp(track.progressFraction(), 0f, 1f);
            Kx.rect(barX, bt, barW, bh, bh / 2, 0x33FFFFFF);
            if (f > 0) Kx.rect(barX, bt, Math.max(bh, barW * f), bh, bh / 2, 0xFFFFFFFF);
            if (hot) {
                float k = 11, kx = barX + barW * f - k / 2;
                Kx.shadow(kx, rowY - k / 2, k, k, k / 2, 1, 6, 0x59000000);
                Kx.rect(kx, rowY - k / 2, k, k, k / 2, 0xFFFFFFFF);
            }
        } else {
            seeking = false;
        }

        // the rest of the card takes the click, so it never reaches the landscape behind
        Kx.clicked(ID, x, y, w, H);
    }

    private static boolean play(float x, float y, float s, boolean playing) {
        String id = ID + "-play";
        boolean over = Kx.hover(id, x, y, s, s);
        float hv = Kx.fade(id + "#h", over, .15f);
        Kx.shadow(x, y, s, s, s / 2, 4, 14, over ? 0x997C3AED : 0x667C3AED);
        Kx.box(x, y, s, s, s / 2, Kx.navOn(), 1, 0x59FFFFFF);
        if (hv > 0) Kx.rect(x, y, s, s, s / 2, (Math.round(hv * 0x26) << 24) | 0xFFFFFF);
        float is = 14;
        Kx.icon(playing ? PauseWidgets.PAUSE : PauseWidgets.PLAY, x + (s - is) / 2, y + (s - is) / 2, is, playing ? 2.8f : 2.2f, 0xFFFFFFFF);
        return Kx.area(id, x, y, s, s);
    }

    /** A 26 x 26 round icon button, its centre at (x + 13, cy). */
    private static boolean iconButton(String id, String path, float x, float cy, float is) {
        float s = 26, y = cy - s / 2;
        boolean over = Kx.hover(id, x, y, s, s);
        float hv = Kx.fade(id + "#h", over, .15f);
        if (hv > 0) Kx.rect(x, y, s, s, s / 2, (Math.round(hv * 0x24) << 24) | 0xFFFFFF);
        Kx.icon(path, x + (s - is) / 2, y + (s - is) / 2, is, 2.2f, over ? 0xFFFFFFFF : 0xCCFFFFFF);
        return Kx.area(id, x, y, s, s);
    }

    private static boolean leftDown() {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        return GLFW.glfwGetMouseButton(mc.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }
}
