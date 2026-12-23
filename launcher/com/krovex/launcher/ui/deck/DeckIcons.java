package com.krovex.launcher.ui.deck;

import javax.swing.Icon;
import java.awt.*;
import java.awt.geom.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The deck icon set: the same 24x24 line icons as the mockups (gen-mockups.py, 1.6 px strokes, round caps), parsed
 * from their SVG paths once. {@link #icon(String, int)} paints in the foreground colour of the component it is drawn
 * on (so a button's icon follows its text colour); {@link #icon(String, int, Color)} uses a fixed colour.
 * Names: home grid list compass gear search play plus dots trash refresh down up undo friends spark palette type link
 * user lock cpu window hook globe wand sliders box check folder star starFilled warn close min max chevron arrowRight
 * arrowLeft back.
 * {@link #logo} is the Krovex K.
 */
public final class DeckIcons {
    private DeckIcons() {}

    private static final Map<String, String> SRC = new HashMap<>();
    static {
        SRC.put("home", "M3 11l9-7 9 7|M5 10v10h14V10");
        SRC.put("grid", "r:3,3,7,7,2|r:14,3,7,7,2|r:3,14,7,7,2|r:14,14,7,7,2");
        SRC.put("list", "M4 6h16M4 12h16M4 18h16");
        SRC.put("compass", "c:12,12,9|M15.5 8.5l-2 5-5 2 2-5z");
        SRC.put("gear", "c:12,12,3|M12 2v3M12 19v3M4.2 4.2l2.1 2.1M17.7 17.7l2.1 2.1M2 12h3M19 12h3M4.2 19.8l2.1-2.1M17.7 6.3l2.1-2.1");
        SRC.put("search", "c:11,11,7|M20 20l-3.5-3.5");
        SRC.put("play", "f:M7 4.5v15l12-7.5z");
        SRC.put("plus", "M12 5v14M5 12h14");
        SRC.put("dots", "fc:5,12,1.3|fc:12,12,1.3|fc:19,12,1.3");
        SRC.put("trash", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v6M14 11v6");
        SRC.put("refresh", "M20 11a8 8 0 10-2.3 6.3M20 4v7h-7");
        SRC.put("down", "M12 4v11M7 10l5 5 5-5M5 20h14");
        SRC.put("up", "M12 20V9M7 14l5-5 5 5M5 4h14");
        SRC.put("undo", "M9 14L4 9l5-5|M4 9h10a6 6 0 010 12h-3");
        SRC.put("friends", "c:9,8,3.5|M3 20c0-3.5 2.7-6 6-6s6 2.5 6 6|c:17,9,2.5|M16 14c3 0 5 2.3 5 5");
        SRC.put("spark", "M12 3l2 6 6 2-6 2-2 6-2-6-6-2 6-2z");
        SRC.put("palette", "M12 3a9 9 0 100 18c1.5 0 2-1 2-2s-1-1.5-1-2.5 1-1.5 2-1.5h2a4 4 0 004-4c0-4.5-4-8-9-8z|c:7.5,11,1|c:10,7,1|c:15,7,1");
        SRC.put("type", "M5 6V4h14v2M12 4v16M9 20h6");
        SRC.put("link", "M10 14a4 4 0 005.7 0l3-3a4 4 0 00-5.7-5.7l-1 1|M14 10a4 4 0 00-5.7 0l-3 3a4 4 0 005.7 5.7l1-1");
        SRC.put("user", "c:12,8,4|M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7");
        SRC.put("lock", "r:5,11,14,10,2|M8 11V7a4 4 0 018 0v4");
        SRC.put("cpu", "r:6,6,12,12,2|M9 2v4M15 2v4M9 18v4M15 18v4M2 9h4M2 15h4M18 9h4M18 15h4");
        SRC.put("window", "r:3,4,18,16,2|M3 9h18");
        SRC.put("hook", "M7 4v9a5 5 0 0010 0v-2|M14 8l3 3 3-3");
        SRC.put("globe", "c:12,12,9|M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18");
        SRC.put("wand", "M4 20L16 8M14 4v2M18 8h2M17 4l1.5-1.5M19 6l1.5-1.5");
        SRC.put("sliders", "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12|c:16,6,2|c:10,12,2|c:18,18,2");
        SRC.put("box", "M3 7l9-4 9 4-9 4z|M3 7v10l9 4 9-4V7M12 11v10");
        SRC.put("check", "M5 12l5 5 9-10");
        SRC.put("folder", "M3 7a2 2 0 012-2h4l2 2h8a2 2 0 012 2v8a2 2 0 01-2 2H5a2 2 0 01-2-2z");
        SRC.put("star", "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z");
        SRC.put("starFilled", "fs:M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z");
        SRC.put("warn", "M12 3l10 18H2z|M12 10v5M12 18v.5");
        SRC.put("close", "M6 6l12 12M18 6L6 18");
        SRC.put("min", "M5 12h14");
        SRC.put("max", "r:5,5,14,14,1");
        SRC.put("chevron", "M6 9l6 6 6-6");
        SRC.put("arrowRight", "M5 12h14M13 6l6 6-6 6");
        SRC.put("arrowLeft", "M19 12H5M11 6l-6 6 6 6");
        SRC.put("back", "M19 12H5M11 6l-6 6 6 6");
        SRC.put("download", "M12 4v11M7 10l5 5 5-5M5 20h14");
        // instance icons (Instance icon editor, InstanceIcons.BUILTIN)
        SRC.put("sword", "M20 4l-.6 4.4L9.5 18.3 5.7 14.5l9.9-9.9z|M7.5 12.7l3.8 3.8M4 17.5l2.5 2.5M3.5 20.5l2-2");
        SRC.put("pickaxe", "M4 9.5C8 5 15 4.5 20 8|M14.5 6.8L5 20");
        SRC.put("shield", "M12 3l8 3v6c0 4.8-3.4 8-8 9-4.6-1-8-4.2-8-9V6z");
        SRC.put("heart", "M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0112 7.2a4.3 4.3 0 017.5 2.6C19.5 15.4 12 20 12 20z");
        SRC.put("flame", "M12 21a6.5 6.5 0 006.5-6.5c0-4.5-4-6.5-5-11.5-2.5 2-4 4.5-3.5 7.5-1.5-.5-2.5-2-2.5-3.5C6 9 5.5 11.5 5.5 14.5A6.5 6.5 0 0012 21z");
        SRC.put("bolt", "M13 2L4.5 13.5h7L10.5 22 19.5 10h-7z");
        SRC.put("gem", "M7 4h10l4 5-9 11L3 9z|M3 9h18M10 4l-2 5 4 11 4-11-2-5");
        SRC.put("crown", "M3.5 18L2.5 7l5 4.5L12 5l4.5 6.5 5-4.5-1 11z|M4 21h16");
        SRC.put("skull", "M12 3a8 8 0 00-8 8c0 2.8 1.4 4.4 3 5.4V20h10v-3.6c1.6-1 3-2.6 3-5.4a8 8 0 00-8-8z|c:9,11.5,1.7|c:15,11.5,1.7|M12 20v-2");
        SRC.put("leaf", "M5 19C5 10.5 10 5 20 4c-.5 10-6 15-15 15z|M5 19l8.5-8.5");
        SRC.put("tree", "M12 3l6 8h-3.5l4.5 6H5l4.5-6H6z|M12 17v4");
        SRC.put("map", "M3 6.5l6-2.5 6 2.5 6-2.5v13.5l-6 2.5-6-2.5-6 2.5z|M9 4v13.5M15 6.5V20");
    }

    /** A parsed icon: stroked shapes and filled shapes in the 24 x 24 box. */
    private record Parsed(List<Shape> stroke, List<Shape> fill) {}

    private static final Map<String, Parsed> PARSED = new HashMap<>();

    private static synchronized Parsed parsed(String name) {
        return PARSED.computeIfAbsent(name, k -> {
            List<Shape> stroke = new ArrayList<>(), fill = new ArrayList<>();
            String src = SRC.getOrDefault(k, SRC.get("box"));
            for (String part : src.split("\\|")) {
                if (part.startsWith("r:")) {
                    float[] v = nums(part.substring(2));
                    stroke.add(new RoundRectangle2D.Float(v[0], v[1], v[2], v[3], v[4] * 2, v[4] * 2));
                } else if (part.startsWith("fc:")) {
                    float[] v = nums(part.substring(3));
                    fill.add(new Ellipse2D.Float(v[0] - v[2], v[1] - v[2], v[2] * 2, v[2] * 2));
                } else if (part.startsWith("c:")) {
                    float[] v = nums(part.substring(2));
                    stroke.add(new Ellipse2D.Float(v[0] - v[2], v[1] - v[2], v[2] * 2, v[2] * 2));
                } else if (part.startsWith("fs:")) {
                    Shape s = SvgPath.parse(part.substring(3));
                    fill.add(s);
                    stroke.add(s);
                } else if (part.startsWith("f:")) {
                    fill.add(SvgPath.parse(part.substring(2)));
                } else {
                    stroke.add(SvgPath.parse(part));
                }
            }
            return new Parsed(stroke, fill);
        });
    }

    private static float[] nums(String s) {
        String[] p = s.split(",");
        float[] out = new float[p.length];
        for (int i = 0; i < p.length; i++) out[i] = Float.parseFloat(p[i]);
        return out;
    }

    /** Paints icon {@code name} in a size x size box at (x, y). */
    public static void paint(Graphics2D g0, String name, float x, float y, float size, Color colour, float strokeWidth) {
        Parsed p = parsed(name);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.translate(x, y);
        g.scale(size / 24.0, size / 24.0);
        g.setColor(colour);
        for (Shape s : p.fill()) g.fill(s);
        g.setStroke(new BasicStroke(strokeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (Shape s : p.stroke()) g.draw(s);
        g.dispose();
    }

    /** An icon that takes the foreground colour of the component it is painted on. */
    public static Icon icon(String name, int size) { return icon(name, size, null, 1.6f); }

    public static Icon icon(String name, int size, Color colour) { return icon(name, size, colour, 1.6f); }

    public static Icon icon(String name, int size, Color colour, float strokeWidth) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Color use = colour != null ? colour : c != null && c.getForeground() != null ? c.getForeground() : Deck.text2();
                paint((Graphics2D) g, name, x, y, size, use, strokeWidth);
            }
        };
    }

    // ------------------------------------------------------------------ the K logo

    private static Shape kShape;

    /** The Krovex K (30 x 28 design box). */
    public static synchronized Shape kShape() {
        if (kShape == null) kShape = SvgPath.parse("M2 1h7l-1.5 11L21 1h8L15.5 13 26 27h-8.5L9.8 16.8 8.4 27H1.5z");
        return kShape;
    }

    /**
     * Paints the K logo {@code size} px tall at (x, y): white-to-lavender like the header, or the brand purple
     * gradient when {@code brand}.
     */
    public static void logo(Graphics2D g0, float x, float y, float size, boolean brand) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(x, y);
        g.scale(size / 28.0, size / 28.0);
        Color a = brand ? Deck.c(Deck.L1) : Color.WHITE, b = brand ? Deck.c(Deck.ACC) : Deck.c(Deck.TEXT2);
        g.setPaint(new GradientPaint(0, 0, a, 30, 28, b));
        g.fill(kShape());
        g.dispose();
    }

    /**
     * The app icon (window, taskbar): the K on a Nightfall tile, {@code size} px square, the same in every theme.
     * Keep it equal to tools/make-logo.py, which draws the .ico files.
     */
    public static void appIcon(Graphics2D g0, int size) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float arc = size * .44f;
        g.setPaint(new LinearGradientPaint(0, 0, size, size, new float[]{0, .5f, 1},
                new Color[]{new Color(0x1E2234), new Color(0x141724), new Color(0x0E1019)}));
        g.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, size, size, arc, arc));
        // the K's top and bottom sit on whole pixels, so its edges stay sharp
        int h = (int) Math.round(size * (size <= 24 ? .66 : size <= 48 ? .62 : .55));
        if ((size - h) % 2 != 0) h++;
        double k = h / 26.0;
        g.translate((size - 27.5 * k) / 2, (size - h) / 2);
        g.scale(k, k);
        g.translate(-1.5, -1);
        g.setPaint(new LinearGradientPaint(2, 1, 28, 27, new float[]{0, .4f, 1},
                new Color[]{Color.WHITE, new Color(0xF8F6FF), new Color(0xCDC2F5)}));
        g.fill(kShape());
        g.dispose();
    }

    /** The K logo as an icon (width = size * 30 / 28). */
    public static Icon logo(int size, boolean brand) {
        return new Icon() {
            @Override public int getIconWidth() { return Math.round(size * 30f / 28f); }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) { logo((Graphics2D) g, x, y, size, brand); }
        };
    }

    // ------------------------------------------------------------------ a small SVG path reader

    /** Reads SVG path data (M L H V C S Q A Z, absolute and relative; arcs without rotation). */
    static final class SvgPath {
        private final String s;
        private int i;

        private SvgPath(String s) { this.s = s; }

        static Shape parse(String d) {
            SvgPath r = new SvgPath(d);
            return r.read();
        }

        private Path2D.Float read() {
            Path2D.Float path = new Path2D.Float();
            float x = 0, y = 0, sx = 0, sy = 0, lcx = 0, lcy = 0;
            char cmd = 0, prev = 0;
            while (true) {
                skip();
                if (i >= s.length()) break;
                char ch = s.charAt(i);
                if (Character.isLetter(ch)) { cmd = ch; i++; }
                else if (cmd == 'M') cmd = 'L';
                else if (cmd == 'm') cmd = 'l';
                boolean rel = Character.isLowerCase(cmd);
                float ox = rel ? x : 0, oy = rel ? y : 0;
                switch (Character.toUpperCase(cmd)) {
                    case 'M' -> { x = ox + num(); y = oy + num(); path.moveTo(x, y); sx = x; sy = y; }
                    case 'L' -> { x = ox + num(); y = oy + num(); path.lineTo(x, y); }
                    case 'H' -> { x = ox + num(); path.lineTo(x, y); }
                    case 'V' -> { y = oy + num(); path.lineTo(x, y); }
                    case 'C' -> {
                        float x1 = ox + num(), y1 = oy + num(), x2 = ox + num(), y2 = oy + num();
                        x = ox + num(); y = oy + num();
                        path.curveTo(x1, y1, x2, y2, x, y);
                        lcx = x2; lcy = y2;
                    }
                    case 'S' -> {
                        boolean smooth = "CcSs".indexOf(prev) >= 0;
                        float x1 = smooth ? 2 * x - lcx : x, y1 = smooth ? 2 * y - lcy : y;
                        float x2 = ox + num(), y2 = oy + num();
                        x = ox + num(); y = oy + num();
                        path.curveTo(x1, y1, x2, y2, x, y);
                        lcx = x2; lcy = y2;
                    }
                    case 'Q' -> {
                        float x1 = ox + num(), y1 = oy + num();
                        x = ox + num(); y = oy + num();
                        path.quadTo(x1, y1, x, y);
                    }
                    case 'A' -> {
                        float rx = num(), ry = num();
                        num();
                        boolean large = flag(), sweep = flag();
                        float nx = ox + num(), ny = oy + num();
                        arc(path, x, y, rx, ry, large, sweep, nx, ny);
                        x = nx; y = ny;
                    }
                    case 'Z' -> { path.closePath(); x = sx; y = sy; }
                    default -> { i++; }
                }
                prev = cmd;
            }
            return path;
        }

        private void skip() {
            while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == ',')) i++;
        }

        private boolean flag() {
            skip();
            return s.charAt(i++) == '1';
        }

        private float num() {
            skip();
            int start = i;
            if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
            boolean dot = false;
            while (i < s.length()) {
                char ch = s.charAt(i);
                if (Character.isDigit(ch)) i++;
                else if (ch == '.' && !dot) { dot = true; i++; }
                else break;
            }
            return Float.parseFloat(s.substring(start, i));
        }

        private static void arc(Path2D.Float path, float x1, float y1, float rx, float ry, boolean large, boolean sweep,
                                float x2, float y2) {
            if (rx == 0 || ry == 0) { path.lineTo(x2, y2); return; }
            double dx = (x1 - x2) / 2.0, dy = (y1 - y2) / 2.0;
            double lambda = dx * dx / (rx * rx) + dy * dy / (ry * ry);
            double arx = rx, ary = ry;
            if (lambda > 1) { arx *= Math.sqrt(lambda); ary *= Math.sqrt(lambda); }
            double num = arx * arx * ary * ary - arx * arx * dy * dy - ary * ary * dx * dx;
            double den = arx * arx * dy * dy + ary * ary * dx * dx;
            double coef = (large != sweep ? 1 : -1) * Math.sqrt(Math.max(0, num / den));
            double cxp = coef * arx * dy / ary, cyp = -coef * ary * dx / arx;
            double cx = cxp + (x1 + x2) / 2.0, cy = cyp + (y1 + y2) / 2.0;
            double ux = (dx - cxp) / arx, uy = (dy - cyp) / ary, vx = (-dx - cxp) / arx, vy = (-dy - cyp) / ary;
            double start = Math.toDegrees(Math.atan2(uy, ux));
            double extent = Math.toDegrees(Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy));
            if (!sweep && extent > 0) extent -= 360;
            if (sweep && extent < 0) extent += 360;
            Arc2D.Double arc = new Arc2D.Double(cx - arx, cy - ary, arx * 2, ary * 2, -start, -extent, Arc2D.OPEN);
            path.append(arc, true);
        }
    }
}
