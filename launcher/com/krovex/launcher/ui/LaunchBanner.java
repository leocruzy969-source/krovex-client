package com.krovex.launcher.ui;

import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import javax.swing.*;

public final class LaunchBanner extends JPanel {
    private static final BufferedImage LANDSCAPE = load();
    private final float shade;
    private BufferedImage backdrop;
    private int cachedWidth;
    private int cachedHeight;
    private double cachedScaleX;
    private double cachedScaleY;

    public LaunchBanner(int height, float shade) {
        super(new BorderLayout(14, 0));
        this.shade = shade;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(20, 25, 20, 25));
        setAlignmentX(LEFT_ALIGNMENT);
        setPreferredSize(new Dimension(610, height));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
    }

    private static BufferedImage load() {
        try (var stream = LaunchBanner.class.getResourceAsStream("/assets/krovex-valley.png")) {
            return stream == null ? null : ImageIO.read(stream);
        } catch (java.io.IOException ignored) { return null; }
    }

    public static Icon thumbnail(int width, int height, int variant) {
        return thumbnail(width, height, variant, 14);
    }

    /** The landscape cut as a rounded thumbnail with the design's soft drop shadow and light rim. */
    public static Icon thumbnail(int width, int height, int variant, int radius) {
        if (LANDSCAPE == null) return null;
        return new Icon() {
            public int getIconWidth() { return width; }
            public int getIconHeight() { return height; }
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.translate(x, y);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                var shape = new java.awt.geom.RoundRectangle2D.Float(0, 0, width, height, radius, radius);
                Graphics2D image = (Graphics2D) g.create();
                image.clip(shape);
                paintLandscape(image, width, height, 0.4 + Math.floorMod(variant, 5) * 0.13);
                image.dispose();
                g.setColor(new Color(255, 255, 255, 64));
                g.draw(new java.awt.geom.RoundRectangle2D.Float(.5f, .5f, width - 1, height - 1, radius, radius));
                g.dispose();
            }
        };
    }

    private static void paintLandscape(Graphics2D g, int w, int h, double position) {
        if (LANDSCAPE == null) {
            g.setPaint(new GradientPaint(0, 0, Glass.c(0xFF2A1260), w, h, Glass.c(0xFF160934)));
            g.fillRect(0, 0, w, h);
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        double scale = Math.max((double) w / LANDSCAPE.getWidth(), (double) h / LANDSCAPE.getHeight());
        int width = (int) Math.ceil(LANDSCAPE.getWidth() * scale);
        int height = (int) Math.ceil(LANDSCAPE.getHeight() * scale);
        g.drawImage(LANDSCAPE, (int) ((w - width) * position), (h - height) / 2, width, height, null);
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) { g.dispose(); return; }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.clip(new java.awt.geom.RoundRectangle2D.Float(0, 0, w, h, 30, 30));
        double scaleX = g.getTransform().getScaleX();
        double scaleY = g.getTransform().getScaleY();
        if (backdrop == null || cachedWidth != w || cachedHeight != h
                || cachedScaleX != scaleX || cachedScaleY != scaleY) {
            cachedWidth = w;
            cachedHeight = h;
            cachedScaleX = scaleX;
            cachedScaleY = scaleY;
            backdrop = new BufferedImage((int) Math.ceil(w * scaleX), (int) Math.ceil(h * scaleY),
                    BufferedImage.TYPE_INT_RGB);
            Graphics2D image = backdrop.createGraphics();
            image.scale(scaleX, scaleY);
            paintLandscape(image, w, h, .62);
            // the design's left veil: rgba(22,9,52,.88) -> .55 at 38% -> 0 at 70% (UI colour, follows the theme;
            // the photo itself is never recoloured)
            int veil = Glass.themed(0xFF160934) & 0xFFFFFF;
            image.setPaint(new LinearGradientPaint(0, 0, w, 0, new float[]{0f, .38f, .70f, 1f}, new Color[]{
                    new Color(veil | ((int) (255 * shade) << 24), true), new Color(veil | (140 << 24), true),
                    new Color(veil, true), new Color(veil, true)}));
            image.fillRect(0, 0, w, h);
            image.dispose();
        }
        g.drawImage(backdrop, 0, 0, w, h, null);
        g.setClip(null);
        g.setColor(Glass.c(0x33FFFFFF));
        g.draw(new java.awt.geom.RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 30, 30));
        g.dispose();
    }
}
