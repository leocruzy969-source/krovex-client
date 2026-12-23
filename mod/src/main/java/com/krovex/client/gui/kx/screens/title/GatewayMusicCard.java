package com.krovex.client.gui.kx.screens.title;

import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckSocial;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.screens.pause.PauseWidgets;
import com.krovex.client.music.SpotifyTrack;

/**
 * The "now playing" card of the Gateway title: the Dock pause media card ({@link PauseWidgets#mediaCard}, deck engine)
 * under the top-right row (title switch, Customize, player card), right edge on the player card's right edge. Shown only
 * while a song is PLAYING, with a short fade in and out; hidden while the title switch's list is open.
 *
 * <p>Drawn in its own small deck pass after the Gateway's Kx drawing ({@link #draw}); its buttons answer through
 * {@link DeckHits}, pressed from {@link com.krovex.client.gui.kx.screens.KxTitleScreen#mouseClicked} via {@link #mouseClicked}.
 */
public final class GatewayMusicCard {
    private GatewayMusicCard() {}

    /** Song kept while the card fades out (it is no longer "playing" then). */
    private static SpotifyTrack shownTrack;
    /** True when the card's hit rects were built in the last frame (only then can it take a click). */
    private static boolean live;

    /** Draws the card (call at the end of GatewayTitle.ui, inside its Kx frame). {@code t} = seconds since the title opened. */
    public static void draw(float t) {
        SpotifyTrack track = PauseWidgets.track();
        boolean playing = track != null && !TitleStyle.pickerOpen() && !Kx.confirmOpen();
        if (playing) shownTrack = track;
        else if (track != null && shownTrack != null && track.hasTrack()) shownTrack = track;   // fresh progress while fading out
        float a = Kx.fade("gate-music", playing, .22f) * Math.clamp((t - .2f) / .5f, 0f, 1f);
        if (TitleStyle.pickerOpen()) a = 0;                   // the list opens over this place: never under it
        live = false;
        if (a <= 0 || shownTrack == null) {
            if (a <= 0) { shownTrack = null; PauseWidgets.cancelSeek(); }
            return;
        }

        float top = TitleStyle.cornerBottom() + 12, right = Kx.W - 48;   // Kx units
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float gs = Math.max(1e-3f, Kx.guiScale());
        DeckGfx.begin(Kx.c, Kx.mx * Kx.u / gs, Kx.my * Kx.u / gs);
        try {
            DeckSocial.titleHits();
            float s = DeckGfx.s(), ox = DeckGfx.physX(0), oy = DeckGfx.physY(0);
            float w = PauseWidgets.CARD_W, h = PauseWidgets.MEDIA_H;
            float x = (right * Kx.u - ox) / s - w, y = (top * Kx.u - oy) / s;
            DeckGfx.pushAlpha(a);
            DeckGfx.pushOffset(0, -8 * (1 - a));
            try {
                PauseWidgets.mediaCard(x, y, w, h, shownTrack);
            } finally {
                DeckGfx.popOffset();
                DeckGfx.popAlpha();
            }
            live = a > .5f;
            if (DeckHits.top() != null) DeckHits.applyCursor();     // only over the card: Kx keeps its cursor elsewhere
        } finally {
            DeckGfx.end();
        }
    }

    /**
     * A left press on the Gateway title: true when it landed on the card (its button ran, or the card just swallowed it, so
     * nothing behind gets it).
     */
    public static boolean mouseClicked() {
        if (!live || !TitleStyle.gateway()) return false;
        String top = DeckHits.top();
        if (top == null || !top.startsWith("pause:w:")) return false;
        DeckHits.press();
        return true;
    }
}
