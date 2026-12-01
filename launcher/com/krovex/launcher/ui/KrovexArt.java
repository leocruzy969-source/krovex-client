package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.Map;

/**
 * An instance's picture: the Krovex K logo on a rounded tile. The tile is the launcher theme's accent gradient, or the
 * colour picked for the instance (Instance settings / Create instance), so instances can still be told apart.
 */
public final class KrovexArt implements Icon {
    /** The instance colours (same ids and values as InstanceLogo's built-in palette). */
    private static final Map<String, Integer> PALETTE = Map.of("violet", 0xFF8A4FFF, "blue", 0xFF3E7BFA, "crimson", 0xFFE23D52,
            "emerald", 0xFF3FBF7F, "amber", 0xFFE2A53D, "slate", 0xFF6B7280);

    private final int size;
    private final int radius;
    private final Integer colour;   // null = theme accent

    public KrovexArt(Installation instance, int size, int radius) {
        this(instance == null ? null : instance.logoId(), size, radius);
    }

    public KrovexArt(String logoId, int size, int radius) {
        this.size = size;
        this.radius = radius;
        // violet is the old default pick, so it shows as the theme's own purple (and follows Green / Black)
        this.colour = logoId == null || "violet".equals(logoId) ? null : PALETTE.get(logoId);
    }

    @Override public int getIconWidth() { return size; }
    @Override public int getIconHeight() { return size; }

    @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
        Graphics2D g = Glass.aa(graphics);
        g.translate(x, y);
        var tile = new RoundRectangle2D.Float(0, 0, size, size, radius * 2f, radius * 2f);
        Color top, bottom;
        if (colour == null) {
            top = Glass.c(Glass.ACCENT_LIGHT);
            bottom = Glass.c(Glass.ACCENT);
        } else {
            Color base = new Color(colour, true);
            top = blend(base, Color.WHITE, .25f);
            bottom = blend(base, Color.BLACK, .25f);
        }
        g.setPaint(new GradientPaint(0, 0, top, size, size, bottom));
        g.fill(tile);
        g.setPaint(new GradientPaint(0, 0, new Color(255, 255, 255, 70), 0, size * .55f, new Color(255, 255, 255, 0)));
        g.fill(tile);
        g.setColor(new Color(255, 255, 255, 90));
        g.draw(new RoundRectangle2D.Float(.5f, .5f, size - 1, size - 1, radius * 2f, radius * 2f));
        // the brand K (same shape as the title bar / rail logo), white, ~56% of the tile
        float k = size * .56f, off = (size - k) / 2f;
        Graphics2D logo = (Graphics2D) g.create();
        logo.translate(off, off);
        logo.scale(k / 32f, k / 32f);
        logo.setColor(new Color(0, 0, 0, 60));
        logo.translate(0, 1.2);
        logo.fillPolygon(K_X, K_Y, K_X.length);
        logo.translate(0, -1.2);
        logo.setColor(Color.WHITE);
        logo.fillPolygon(K_X, K_Y, K_X.length);
        logo.dispose();
        g.dispose();
    }

    private static final int[] K_X = {3, 8, 14, 11, 24, 31, 17, 27, 19, 12, 0};
    private static final int[] K_Y = {29, 5, 2, 15, 3, 1, 16, 29, 29, 21, 32};

    private static Color blend(Color a, Color b, float t) {
        return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}
