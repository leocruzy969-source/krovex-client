package com.krovex.launcher.ui.deck;

/**
 * Implemented by pages built for the deck panel. MainWindow shows such a page edge to edge inside the panel (the page
 * pads itself with {@link Deck#PAD}); any other component gets a plain margin. The footer shows {@link #footerHint()}.
 */
public interface DeckPage {
    /** The footer hint for this page (null = the general one). */
    default String footerHint() { return null; }
}
