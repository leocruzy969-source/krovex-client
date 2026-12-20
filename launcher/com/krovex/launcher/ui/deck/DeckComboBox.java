package com.krovex.launcher.ui.deck;

import javax.swing.*;
import java.awt.*;

/** A combo box (drop-down) that leans toward the mouse like the other deck controls; its look is LauncherComboBoxUI. */
public class DeckComboBox<E> extends JComboBox<E> {
    private final Tilt tilt = new Tilt(this).install();

    @Override public void paint(Graphics graphics) { tilt.render(graphics, 14, super::paint); }
}
