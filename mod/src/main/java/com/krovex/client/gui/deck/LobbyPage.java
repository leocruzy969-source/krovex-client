package com.krovex.client.gui.deck;

import com.krovex.client.lobby.LobbyStage;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;

/** One page of the Lobby title. Drawn inside the shell's deck frame, in design px; places come from {@link LobbyKit.Frame}. */
interface LobbyPage {
    /** Which camera the 3D lobby uses while this page shows. */
    LobbyStage.View view();
    /** Does the Play bar show under this page? Then {@code f.page}, {@code main} and {@code side} end above it. */
    default boolean bar() { return false; }
    /** Shown (true) or left (false). */
    default void show(boolean on) {}
    void draw(LobbyKit.Frame f);
    default boolean key(KeyInput in) { return false; }
    default boolean chr(CharInput in) { return false; }
    default boolean wheel(float mx, float my, float amount) { return false; }
    /** The left button was let go, wherever the mouse is. */
    default void release() {}
    /** Is something being dragged here? Then nothing else answers to the mouse, and a right click calls {@link #back}. */
    default boolean dragging() { return false; }
    /** Is somebody typing here? Then the menu key, Tab and Ctrl+K are part of the typing. */
    default boolean typing() { return false; }
    /** Escape or the back arrow: true = the page used it (closed something of its own), false = the shell goes back. */
    default boolean back() { return false; }
}
