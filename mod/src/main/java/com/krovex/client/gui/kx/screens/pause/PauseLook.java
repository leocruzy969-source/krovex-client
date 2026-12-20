package com.krovex.client.gui.kx.screens.pause;

/** A pause look drawn with the deck (PauseNew, PauseDock) inside KxPauseScreen. */
public interface PauseLook {
    /** One frame, inside Kx.begin / Kx.end; {@code t} = seconds since the screen opened. */
    void ui(float t);

    /** Left button press, between frames. True when the deck took it (it then never reaches Kx). */
    boolean mouseClicked();

    /** True while the More popup is open. */
    boolean moreOpen();

    /** Escape: closes the More popup first. True when it handled the key. */
    boolean escape();
}
