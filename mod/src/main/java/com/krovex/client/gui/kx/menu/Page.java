package com.krovex.client.gui.kx.menu;

/** One page of the Krovex menu, drawn inside the shell's page area (design units). */
public interface Page {
    /** Draws the page in (x, y, w, h); {@code t} = seconds since the page was shown (for the entrance stagger). */
    void draw(KxMenuScreen menu, float x, float y, float w, float h, float t);

    /** Escape pressed: close an open sub-view and return true, or false to let the menu close. */
    default boolean escape() { return false; }

    /** Called when the page becomes visible. */
    default void shown() {}

    /** True while the page shows a modal window (everything else ignores input). */
    default boolean modal() { return false; }
}
