package com.krovex.client.gui.kx.screens.pause;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckGfx.Grad;
import com.krovex.client.gui.deck.DeckHeads;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckPauseKit;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.deck.DeckType;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.screens.KxHost;
import com.krovex.client.music.LocalMediaSession;
import com.krovex.client.music.SpotifyTrack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;

import static com.krovex.client.gui.deck.DeckPauseKit.P_TEXT;
import static com.krovex.client.gui.deck.DeckPauseKit.P_TEXT_2;

/**
 * The new pause screen's bottom-left cards in the reference look (see-through light glass, neutral greys, the theme
 * accent only on the play button, progress and equaliser): MEDIA (Spotify through the Windows media session),
 * PERFORMANCE (FPS and the game's CPU %) and PLAYER (head, name, "You"; a click opens the Krovex Profile page with your
 * stats). Cards are stacked upward from the bottom edge; a card that does not fit the height left is skipped. Each card
 * is switched in Settings ({@link KxPrefs#pauseMedia} / {@link KxPrefs#pausePerf} / {@link KxPrefs#pausePlayer}).
 * Nothing here blocks: music data is a cached snapshot, CPU load is sampled on a daemon thread once a second.
 *
 * <p>Drawn by {@link PauseNew}: {@link #drawDeck} inside a deck pass (cards, text, buttons, rounded album cover, in
 * design px) and {@link #drawPictures} in the Kx pass after it (the skin head: a texture).
 */
public final class PauseWidgets {
    private PauseWidgets() {}

    /** Sizes from the reference screen (2000 x 1094 px = 1.3675 px per design px). */
    public static final float GAP = 7, R = 10, MEDIA_H = 110, PERF_H = 47, PLAYER_H = 48, CARD_W = 285;

    public static final String PLAY = "M8 5.5v13l10.5-6.5z";
    public static final String PAUSE = "M9 6v12M15 6v12";
    public static final String PREV = "M18 6.5l-8.5 5.5 8.5 5.5zM6.5 6v12";
    public static final String NEXT = "M6 6.5l8.5 5.5-8.5 5.5zM17.5 6v12";
    private static final String GAUGE = "M5.6 18.4A9 9 0 1 1 18.4 18.4M12 13.5l3.8-4.3";
    public static final String NOTE = "M9 18V6l10-2v12M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM19 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z";

    /** The player card's head (null = not drawn this frame). */
    private static PauseNew.Pic head;
    /** True when the player card was drawn this frame (its tooltip may show). */
    private static boolean playerShown;

    /** Total height of the enabled cards (what {@link #drawDeck} would use with no height limit); 0 = none. */
    static float neededHeight() {
        KxPrefs p = KxPrefs.get();
        float h = 0;
        if (p.pausePlayer) h += PLAYER_H + GAP;
        if (p.pausePerf) h += PERF_H + GAP;
        if (p.pauseMedia && track() != null) h += MEDIA_H + GAP;
        return h > 0 ? h - GAP : 0;
    }

    /**
     * Draws the enabled cards from {@code bottomY} upward (gap 7) in the column at x, width w, using at most
     * {@code maxH} (design px). {@code t} = seconds since the screen opened. Returns the total height used.
     */
    public static float drawDeck(PauseNew owner, float x, float bottomY, float w, float maxH, float t) {
        head = null;
        playerShown = false;
        if (w < 160 || maxH < 40) return 0;
        KxPrefs p = KxPrefs.get();
        float used = 0;
        int n = 0;
        // bottom to top: Player, Performance, Media (Media ends up on top, like the reference)
        if (p.pausePlayer && used + PLAYER_H <= maxH) {
            float y = bottomY - used - PLAYER_H;
            enter(t, n++);
            try { player(owner, x, y, w, PLAYER_H); } finally { exit(); }
            used += PLAYER_H + GAP;
        }
        if (p.pausePerf && used + PERF_H <= maxH) {
            float y = bottomY - used - PERF_H;
            enter(t, n++);
            try { perf(x, y, w, PERF_H); } finally { exit(); }
            used += PERF_H + GAP;
        }
        SpotifyTrack track = p.pauseMedia ? track() : null;
        if (track != null && used + MEDIA_H <= maxH) {
            float y = bottomY - used - MEDIA_H;
            enter(t, n++);
            try { media(x, y, w, MEDIA_H, track); } finally { exit(); }
            used += MEDIA_H + GAP;
        }
        return used > 0 ? used - GAP : 0;
    }

    /** Kx pass: the skin head of the player card (a texture), at the rect recorded by {@link #drawDeck}. */
    public static void drawPictures() {
        if (head == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        var skin = mc.player != null ? mc.player.getSkin() : KxAccount.skin();
        PlayerSkinDrawer.draw(Kx.c, skin, Math.round(Kx.px(head.kx)), Math.round(Kx.px(head.ky)), Math.round(Kx.px(head.kw)));
    }

    /** Hit id of the player card (for its tooltip). */
    static final String PLAYER_ID = "pause:w:player";
    private static float tipX, tipY;

    /** Kx pass: the player card's tooltip while it is hovered. */
    public static void tips() {
        if (playerShown && DeckHits.isTop(PLAYER_ID)) Kx.tip("Open your stats", tipX, tipY, false);
    }

    private static void enter(float t, int index) {
        float a = PauseNew.ease(t - .04f * index, .3f);
        DeckGfx.pushAlpha(a);
        DeckGfx.pushOffset(0, 10 * (1 - a));
    }

    private static void exit() {
        DeckGfx.popOffset();
        DeckGfx.popAlpha();
    }

    // ------------------------------------------------------------------ media

    /** The song shown, or null: music off, not Windows / Spotify not visible, or no current track. */
    /** The playing (or paused) Spotify song, or null when music is off or nothing is loaded. */
    public static SpotifyTrack track() {
        var prefs = KrovexClientMod.musicPreferences();
        var client = KrovexClientMod.spotifyNowPlayingClient();
        if (prefs == null || client == null || !prefs.enabled()) return null;
        SpotifyTrack tr = client.currentTrack().orElse(null);
        return tr != null && tr.hasTrack() ? tr : null;
    }

    /** The Dock / pause media card (deck engine: call inside a DeckGfx frame), {@link #CARD_W} x {@link #MEDIA_H} design px. */
    public static void mediaCard(float x, float y, float w, float h, SpotifyTrack track) { media(x, y, w, h, track); }

    private static void media(float x, float y, float w, float h, SpotifyTrack track) {
        int accent = DeckPauseKit.accentRgb();
        DeckPauseKit.glass(x, y, w, h, R, .13, .26, accent, .07);
        DeckHits.add("pause:w:media", x, y, w, h, DeckHits.Cursor.ARROW, null);

        // rounded album cover (or a note tile)
        float art = 56, ax = x + 12, ay = y + 12, ar = 8;
        if (!cover(ax, ay, art, ar)) {
            DeckGfx.box(ax, ay, art, art, ar, Grad.solid(DeckTheme.a(0xFFFFFF, .10)), DeckTheme.a(0xFFFFFF, .12), 0);
            DeckGfx.icon(NOTE, ax + art * .28f, ay + art * .28f, art * .44f, 1.8f, DeckTheme.a(0xFFFFFF, .75));
        }

        // big round accent play / pause on the right
        float ps = 32, px = x + w - 10 - ps, pcy = y + 40, py = pcy - ps / 2;
        boolean over = DeckHits.isTop("pause:w:play");
        DeckGfx.shadow(px, py, ps, ps, ps / 2, 0, 3, 14, DeckTheme.a(accent, over ? .55 : .35));
        DeckGfx.box(px, py, ps, ps, ps / 2, Grad.solid(DeckTheme.a(accent, 1)), 0, 0);
        if (over) DeckGfx.box(px, py, ps, ps, ps / 2, Grad.solid(DeckTheme.a(0xFFFFFF, .14)), 0, 0);
        float is = 13;
        DeckGfx.icon(track.isPlaying() ? PAUSE : PLAY, px + (ps - is) / 2, py + (ps - is) / 2, is, track.isPlaying() ? 2.8f : 2.4f,
                DeckPauseKit.onAccent());
        DeckHits.add("pause:w:play", px, py, ps, ps, DeckHits.Cursor.HAND, () -> KrovexClientMod.musicAction("toggle"));

        // title, "artist · Spotify" + equaliser
        float tx = ax + art + 11, tw = px - 8 - tx;
        DeckType.draw(Style.P_CARD_T, DeckPauseKit.fit(Style.P_CARD_T, track.title(), tw), tx, y + 30, P_TEXT);
        String artist = track.artist() == null || track.artist().isBlank() ? "" : track.artist();
        // the app chosen on the Music page
        String sub = DeckPauseKit.fit(Style.P_CARD_S, artist.isEmpty() ? com.krovex.client.music.MusicApp.playingName() : artist + " \u00b7 " + com.krovex.client.music.MusicApp.playingName(), tw - 16);
        DeckType.draw(Style.P_CARD_S, sub, tx, y + 51, P_TEXT_2);
        equaliser(tx + DeckType.width(Style.P_CARD_S, sub) + 6, y + 55, track.isPlaying(), accent);

        // bottom row: previous, elapsed, progress, length, next
        float by = y + 88.5f;
        iconButton("pause:w:prev", PREV, x + 23, by, () -> KrovexClientMod.musicAction("previous"));
        iconButton("pause:w:next", NEXT, x + w - 23, by, () -> KrovexClientMod.musicAction("next"));
        // drag the progress bar to jump in the song: while the left button is held the bar follows the mouse, the jump is
        // sent once on release (Spotify app via the Windows media session)
        boolean canSeek = track.durationMs() > 0 && LocalMediaSession.get().available();
        if (seeking && !canSeek) seeking = false;
        long shownMs = track.durationMs() > 0 ? Math.min(track.progressMs(), track.durationMs()) : track.progressMs();
        if (seeking) shownMs = (long) (seekFrac * track.durationMs());
        String a = SpotifyTrack.clock(shownMs);
        String b = track.durationMs() > 0 ? SpotifyTrack.clock(track.durationMs()) : "-:--";
        float ex = x + 41, lr = x + w - 40;
        DeckType.draw(Style.P_SMALL, a, ex, by, P_TEXT_2);
        DeckType.drawRight(Style.P_SMALL, b, lr, by, P_TEXT_2);
        float barX = ex + DeckType.width(Style.P_SMALL, a) + 9, barR = lr - DeckType.width(Style.P_SMALL, b) - 9, barW = barR - barX;
        if (barW > 10) {
            if (seeking) {
                seekFrac = Math.min(1, Math.max(0, (DeckGfx.mouseX() - DeckGfx.offsetX() - barX) / barW));
                if (!leftButtonDown()) {
                    seeking = false;
                    LocalMediaSession.get().seek((long) (seekFrac * track.durationMs()));
                }
            }
            boolean hot = seeking || (canSeek && DeckHits.isTop(SEEK_ID));
            float bh = hot ? 5f : 3.5f, bt = by - bh / 2;
            float f = seeking ? seekFrac : Math.min(1, Math.max(0, track.progressFraction()));
            DeckGfx.box(barX, bt, barW, bh, bh / 2, Grad.solid(DeckTheme.a(0xFFFFFF, .20)), 0, 0);
            if (f > 0) DeckGfx.box(barX, bt, Math.max(bh, barW * f), bh, bh / 2, Grad.solid(DeckTheme.a(accent, 1)), 0, 0);
            if (hot) {
                float k = 11, kx = barX + barW * f - k / 2;
                DeckGfx.shadow(kx, by - k / 2, k, k, k / 2, 0, 1, 6, DeckTheme.a(0x000000, .35));
                DeckGfx.box(kx, by - k / 2, k, k, k / 2, Grad.solid(DeckTheme.a(0xFFFFFF, 1)), 0, 0);
            }
            if (canSeek) DeckHits.add(SEEK_ID, barX - 6, by - 9, barW + 12, 18, DeckHits.Cursor.HAND, () -> {
                seeking = true;
                seekFrac = Math.min(1, Math.max(0, (DeckGfx.mouseX() - DeckGfx.offsetX() - barX) / barW));
            });
        }
    }

    private static final String SEEK_ID = "pause:w:seek";
    private static boolean seeking;
    private static float seekFrac;

    /** A drag that was still held when the pause screen closed (Esc) must not jump in the song the next time it opens. */
    public static void cancelSeek() { seeking = false; }

    static boolean leftButtonDown() {
        long handle = MinecraftClient.getInstance().getWindow().getHandle();
        return org.lwjgl.glfw.GLFW.glfwGetMouseButton(handle, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
    }

    /** A small control icon centred on (cx, cy) with a 24 px hit area; brightens on hover. */
    private static void iconButton(String id, String path, float cx, float cy, Runnable press) {
        boolean over = DeckHits.isTop(id);
        float is = 11;
        DeckGfx.icon(path, cx - is / 2, cy - is / 2, is, 2.4f, over ? P_TEXT : DeckTheme.a(0xFFFFFF, .82));
        DeckHits.add(id, cx - 12, cy - 12, 24, 24, DeckHits.Cursor.HAND, press);
    }

    /** Three small accent bars after the artist line (bottom at baseY); they bounce while the song plays. */
    private static void equaliser(float x, float baseY, boolean playing, int accent) {
        float[] still = {4, 7, 5};
        double t = System.nanoTime() / 1e9;
        for (int i = 0; i < 3; i++) {
            float h = playing && !DeckPauseKit.reduced()
                    ? 3 + 5 * (float) (.5 + .5 * Math.sin(t * (5.1 + i * 1.7) + i * 1.9))
                    : still[i];
            DeckGfx.box(x + i * 3.6f, baseY - h, 2.2f, h, 1.1f, Grad.solid(DeckTheme.a(accent, 1)), 0, 0);
        }
    }

    // ---- rounded cover: the cover PNG the media session writes, read once per song and drawn as a deck picture

    private static String coverToken = "";
    private static int[] coverPx;          // 64 x 64 ARGB, or null

    /** Draws the current cover with rounded corners; false when there is none (draw the placeholder). */
    public static boolean cover(float x, float y, float size, float radius) {
        String token = LocalMediaSession.get().coverToken();
        if (token == null || token.isEmpty()) return false;       // no cover: never the one of the song before
        if (!token.equals(coverToken)) {
            coverToken = token;
            coverPx = readCover();
        }
        if (coverPx == null) return false;
        final int[] src = coverPx;
        final float rel = radius / size;
        DeckGfx.image("pause-cover|" + coverToken + "|" + Math.round(rel * 1000), x, y, size, size, 0xFFFFFFFF, false, (w, h) -> rounded(src, w, h, rel));
        DeckGfx.ring(x, y, size, size, radius, DeckTheme.a(0xFFFFFF, .10));
        return true;
    }

    private static int[] readCover() {
        try (InputStream in = Files.newInputStream(LocalMediaSession.coverFile())) {
            BufferedImage img = javax.imageio.ImageIO.read(in);
            if (img == null) return null;
            BufferedImage sq = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = sq.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(img, 0, 0, 64, 64, null);
            } finally {
                g.dispose();
            }
            return sq.getRGB(0, 0, 64, 64, null, 0, 64);
        } catch (Exception | LinkageError e) {
            return null;
        }
    }

    /** The 64 x 64 cover scaled to w x h (bilinear) with anti-aliased rounded corners (radius = rel x size). */
    private static int[] rounded(int[] src, int w, int h, float rel) {
        BufferedImage in = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        in.setRGB(0, 0, 64, 64, src, 0, 64);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(in, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        int[] px = out.getRGB(0, 0, w, h, null, 0, w);
        double r = rel * Math.min(w, h);
        for (int yy = 0; yy < h; yy++) {
            for (int xx = 0; xx < w; xx++) {
                double cx = xx + .5, cy = yy + .5;
                double dx = Math.max(0, Math.max(r - cx, cx - (w - r))), dy = Math.max(0, Math.max(r - cy, cy - (h - r)));
                if (dx <= 0 || dy <= 0) continue;
                double cov = Math.max(0, Math.min(1, r - Math.sqrt(dx * dx + dy * dy) + .5));
                int i = yy * w + xx, a = (px[i] >>> 24);
                px[i] = ((int) Math.round(a * cov) << 24) | (px[i] & 0xFFFFFF);
            }
        }
        return px;
    }

    // ------------------------------------------------------------------ performance

    private static void perf(float x, float y, float w, float h) {
        Cpu.want();
        MinecraftClient mc = MinecraftClient.getInstance();
        DeckPauseKit.glass(x, y, w, h, R, .075, .20, -1, 0);
        DeckHits.add("pause:w:perf", x, y, w, h, DeckHits.Cursor.ARROW, null);
        float cy = y + h / 2, is = 18;
        DeckGfx.icon(GAUGE, x + 20 - is / 2, cy - is / 2, is, 1.9f, DeckTheme.a(0xFFFFFF, .85));
        DeckType.draw(Style.P_CARD_T, mc.getCurrentFps() + " FPS", x + 39, cy, P_TEXT);
        double cpu = Cpu.value();
        DeckType.drawRight(Style.P_CARD_T, cpu < 0 ? "-" : Math.round(cpu * 100) + "%", x + w - 11, y + 16, P_TEXT);
        DeckType.drawRight(Style.P_SMALL, "CPU", x + w - 11, y + 33, P_TEXT_2);
    }

    /** CPU load of the game process, sampled on a daemon thread about once a second (never on the render thread). */
    private static final class Cpu {
        private static volatile double value = -1;
        private static volatile long wantedAt;
        private static Thread thread;

        static double value() { return value; }

        static synchronized void want() {
            wantedAt = System.nanoTime();
            if (thread != null && thread.isAlive()) return;
            thread = new Thread(Cpu::run, "Krovex pause CPU sampler");
            thread.setDaemon(true);
            thread.start();
        }

        private static void run() {
            java.lang.management.OperatingSystemMXBean os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (!(os instanceof com.sun.management.OperatingSystemMXBean sun)) { value = -1; return; }
            try {
                // stops by itself a few seconds after the card was last drawn
                while (System.nanoTime() - wantedAt < 3_000_000_000L) {
                    double v = sun.getProcessCpuLoad();          // 0..1 of ALL cores, recent; negative = not available
                    value = v < 0 || Double.isNaN(v) ? -1 : Math.min(1, v);
                    Thread.sleep(1000);
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException | LinkageError e) {
                value = -1;
            }
        }
    }

    // ------------------------------------------------------------------ player (click = your stats on the Profile page)

    private static void player(PauseNew owner, float x, float y, float w, float h) {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean over = DeckHits.isTop(PLAYER_ID);
        DeckPauseKit.glass(x, y, w, h, R, over ? .12 : .075, over ? .30 : .20, -1, 0);
        float hs = 24, hx = x + 10, hy = y + (h - hs) / 2;
        playerShown = true;
        // rounded head drawn by the deck from the skin's pixels; the square Kx head (drawPictures) only as a fallback
        var skin = mc.player != null ? mc.player.getSkin() : KxAccount.skin();
        if (!DeckHeads.draw(skin, hx, hy, hs)) head = PauseNew.pic(hx, hy, hs, hs, 3);
        float tx = x + 44, tw = x + w - 12 - tx;
        DeckType.draw(Style.P_CARD_T, DeckPauseKit.fit(Style.P_CARD_T, KxAccount.name(), tw), tx, y + 16, P_TEXT);
        DeckType.draw(Style.P_CARD_S, "You", tx, y + 33, P_TEXT_2);
        DeckHits.add(PLAYER_ID, x, y, w, h, DeckHits.Cursor.HAND, () -> {
            Screen here = mc.currentScreen;
            KxHost.later(() -> mc.setScreen(KxMenuScreen.open(here, "Profile")));
        });
        PauseNew.Pic p = PauseNew.pic(x + w - 120, y - 30, 1, 1, 0);
        tipX = p.kx;
        tipY = p.ky;
    }
}
