package com.krovex.launcher.ui.deck;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.InstanceIcons;

import javax.swing.*;
import java.awt.*;

/**
 * An icon tile (the design's .tile): a violet gradient square with a white line icon or the K logo.
 * {@code new DeckTile(38, 10, "friends")} or {@code DeckTile.logo(48, 12)}; {@link #colours(int, int)} sets raw
 * top / bottom colours (instance colours); {@link #instanceColour(String)} uses the instance colour id
 * (violet, blue, crimson, emerald, amber, slate; null / violet = the theme gradient).
 */
public class DeckTile extends DeckComponent {
    private final int size;
    private final int radius;
    private final String icon;
    private int top, bottom;
    private java.nio.file.Path instanceDir;      // set by instance(...): a custom instance icon wins when there is one

    public DeckTile(int size, int radius, String icon) {
        this.size = size;
        this.radius = radius;
        this.icon = icon;
        setOpaque(false);
    }

    /** A tile with the white K logo (instance tiles). */
    public static DeckTile logo(int size, int radius) { return new DeckTile(size, radius, null); }

    /**
     * Shows this instance's tile: its custom icon (Instance icon editor, stored in the instance folder) or, without
     * one, the K tile in the instance colour.
     */
    public DeckTile instance(Installation instance) {
        this.instanceDir = instance == null ? null : instance.gameDirectory();
        return instanceColour(instance == null ? null : instance.logoId());
    }

    public DeckTile colours(int top, int bottom) { this.top = top; this.bottom = bottom; repaint(); return this; }

    /** Instance colour ids, the same palette as {@code KrovexArt}. */
    public DeckTile instanceColour(String logoId) {
        int[] c = instanceGradient(logoId);
        return colours(c[0], c[1]);
    }

    /** {top, bottom} raw colours of an instance colour id; {0, 0} = theme gradient. */
    public static int[] instanceGradient(String logoId) {
        if (logoId == null) return new int[] {0, 0};
        return switch (logoId) {
            case "blue" -> new int[] {0xFF7DD3FC, 0xFF1E5AA0};
            case "crimson" -> new int[] {0xFFFDA4AF, 0xFF9F1239};
            case "emerald" -> new int[] {0xFF86EFAC, 0xFF15803D};
            case "amber" -> new int[] {0xFFFCD34D, 0xFFB45309};
            case "slate" -> new int[] {0xFFCBD5E1, 0xFF475569};
            default -> new int[] {0, 0};
        };
    }

    @Override public Dimension getPreferredSize() { return new Dimension(size, size); }
    @Override public Dimension getMinimumSize() { return getPreferredSize(); }
    @Override public Dimension getMaximumSize() { return getPreferredSize(); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        float x = (getWidth() - size) / 2f, y = (getHeight() - size) / 2f;
        if (instanceDir != null && InstanceIcons.paint(g, instanceDir, x, y, size, radius)) {
            g.dispose();
            return;
        }
        Deck.tile(g, x, y, size, radius, top, bottom);
        if (icon == null) {
            float k = size * .5f;
            Graphics2D s = (Graphics2D) g.create();
            s.translate(0, size * .02f);
            DeckIcons.logo(s, x + (size - k * 30 / 28f) / 2f, y + (size - k) / 2f, k, false);
            s.dispose();
        } else {
            float is = Math.round(size * .45f);
            DeckIcons.paint(g, icon, x + (size - is) / 2f, y + (size - is) / 2f, is, Color.WHITE, 1.8f);
        }
        g.dispose();
    }

    /** Paints a tile without a component (renderers, custom painting). */
    public static void paint(Graphics2D g, float x, float y, int size, int radius, String logoId) {
        int[] c = instanceGradient(logoId);
        Deck.tile(g, x, y, size, radius, c[0], c[1]);
        float k = size * .5f;
        DeckIcons.logo(g, x + (size - k * 30 / 28f) / 2f, y + (size - k) / 2f + size * .02f, k, false);
    }

    /** {@link #paint} for an instance: its custom icon when it has one. */
    public static void paint(Graphics2D g, float x, float y, int size, int radius, Installation instance) {
        if (instance != null && InstanceIcons.paint(g, instance.gameDirectory(), x, y, size, radius)) return;
        paint(g, x, y, size, radius, instance == null ? null : instance.logoId());
    }

    static int themed(int argb) { return Glass.themed(argb); }
}
