package com.krovex.launcher.ui.deck;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import javax.swing.SwingUtilities;

/**
 * When a clickable thing shows its focus ring: only while the player moves around with Tab, never because of a mouse
 * click. Having the focus is not enough to tell: a click gives focus too, and when the focused button is switched off
 * (Launch game, right after it was clicked) or leaves the page, Swing hands the focus to the next one by itself with the
 * cause TRAVERSAL_FORWARD. So the last thing the player did decides: Tab turns the ring on, a mouse press turns it off.
 * Every control asks {@link #ring} instead of isFocusOwner(). Text fields keep their own "typing here" border.
 */
public final class Focus {
    private static boolean keyboard;

    private Focus() {}

    static {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_TAB) set(true);
            return false;
        });
        Toolkit.getDefaultToolkit().addAWTEventListener(e -> { if (e.getID() == MouseEvent.MOUSE_PRESSED) set(false); },
                AWTEvent.MOUSE_EVENT_MASK);
    }

    private static void set(boolean on) {
        if (keyboard == on) return;
        keyboard = on;
        Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (owner != null) SwingUtilities.invokeLater(owner::repaint);
    }

    /** True while the player is moving with the keyboard. */
    public static boolean keyboard() { return keyboard; }

    /** Whether {@code c} should show a focus ring now. */
    public static boolean ring(Component c) { return keyboard && c.isFocusOwner(); }

    /** Draws the ring just inside a rounded box, when {@code c} should have one. */
    public static void paint(Component c, Graphics2D g, float x, float y, float w, float h, float r) {
        if (!ring(c)) return;
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(2f));
        g.setColor(Deck.c(0xE6C4B5FD));
        g.draw(Deck.round(x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1)));
        g.setStroke(old);
    }
}
