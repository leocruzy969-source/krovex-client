package com.krovex.launcher.ui;

import com.krovex.launcher.ui.deck.Deck;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * A friend's player, turning slowly, wearing their Krovex cape, wings, hat and pet (the same shapes the game draws,
 * copied in {@link OutfitArt}). Without a Krovex cape and without wings, their Minecraft cape shows. Drag sideways to
 * turn it yourself. Drawn by {@link SkinModel} at twice the size and made smaller for smooth edges, about 30 times a second.
 */
final class FriendFigure extends JComponent {
    private static final double TURN_SECONDS = 10;
    private static final long FRAME_NANOS = 33_000_000L;

    private SkinModel model;
    private LauncherFriends.Outfit outfit;
    private BufferedImage mojangCape;
    private boolean noSkin, loaded;
    private BufferedImage big, small;
    private final Timer timer = new FrameTimer(e -> frame());
    private final long start = System.nanoTime();
    private long lastDraw;
    private double drag, dragFrom;
    private int pressX;
    private boolean dragging;

    FriendFigure() {
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("Drag sideways to turn");
        MouseAdapter m = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { pressX = e.getX(); dragFrom = drag; dragging = true; }
            @Override public void mouseReleased(MouseEvent e) { dragging = false; }
            @Override public void mouseDragged(MouseEvent e) { if (dragging) drag = dragFrom + (e.getX() - pressX) * .018; }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    /** Their skin arrived (null = no skin of their own: the plain Steve-like look stays away, a line says so). */
    void look(LauncherFriends.Look look) {
        loaded = true;
        if (look == null) { noSkin = true; repaint(); return; }
        model = new SkinModel(look.skin(), look.slim(), null);
        mojangCape = look.cape();
        repaint();
    }

    void outfit(LauncherFriends.Outfit o) { outfit = o; repaint(); }

    @Override public void addNotify() { super.addNotify(); timer.start(); }
    @Override public void removeNotify() { timer.stop(); super.removeNotify(); }

    private void frame() {
        long now = System.nanoTime();
        if (now - lastDraw < FRAME_NANOS || !isShowing()) return;
        lastDraw = now;
        repaint();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        int w = getWidth(), h = getHeight();
        // a soft glow under the feet
        g.setPaint(new RadialGradientPaint(new Point.Double(w / 2.0, h - 22), w * .42f, new float[] {0, 1},
                new Color[] {Deck.c(0x405B3FD6), Deck.c(0x005B3FD6)}));
        g.fillOval((int) (w * .08), h - 40, (int) (w * .84), 36);
        if (model == null) {
            String text = !loaded ? "Loading..." : noSkin ? "No skin to show" : "";
            g.setFont(Deck.sans(500, 12.5f));
            g.setColor(Deck.muted());
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, (w - fm.stringWidth(text)) / 2, h / 2);
            g.dispose();
            return;
        }
        double t = (System.nanoTime() - start) / 1e9;
        dress(model, outfit, mojangCape, t);
        int k = 2, bw = w * k, bh = h * k;
        double size = Math.min(bh / 50.0, bw / 36.0);             // room for hats above the head and wings out to the sides
        double yaw = .55 + t * Math.PI * 2 / TURN_SECONDS + drag;
        big = model.render(big, bw, bh, bw / 2.0, bh - size * 3.2, size, yaw, .14, 0);
        small = SkinModel.smaller(big, k, small);
        g.drawImage(small, 0, 0, null);
        g.dispose();
    }

    /**
     * Puts this moment's cape, wings, hat and pet on a model (also the Skins page's figure). {@code o} null = no Krovex
     * cosmetics; {@code mojangCape} null = no Minecraft cape.
     */
    static void dress(SkinModel model, LauncherFriends.Outfit o, BufferedImage mojangCape, double seconds) {
        model.clearParts();
        float age = (float) (seconds * 20);                       // the game counts in ticks
        int sky = o == null ? -1 : SkyArt.of(o.cape());
        int[] cape = o == null ? null : sky >= 0 ? SkyArt.cape(sky, SkyArt.FINE) : OutfitArt.cape(o.cape(), (float) seconds);
        int fine = OutfitArt.fine(cape);
        int wings = o == null ? 0 : Math.max(0, OutfitArt.index(OutfitArt.WING_KEYS, o.wings()));
        if (cape != null) model.cape(cape, 64 * fine, 32 * fine);
        else if (wings == 0 && mojangCape != null && mojangCape.getWidth() >= 64) {              // like the game: Krovex wings hide a Minecraft cape
            model.cape(mojangCape.getRGB(0, 0, mojangCape.getWidth(), mojangCape.getHeight(), null, 0, mojangCape.getWidth()),
                    mojangCape.getWidth(), mojangCape.getHeight());
        } else model.cape(null, 0, 0);
        if (o == null) return;
        if (wings > 0) {
            List<float[]> boxes = new ArrayList<>();
            OutfitArt.wing(wings, boxes);
            float flap = (float) Math.sin(age * .12f) * 8;        // standing: slow, small beats
            for (int side = -1; side <= 1; side += 2) {
                Mat m = new Mat().translate(side * 1.5, 2.5, 2.3).scale(side, 1, 1).rotY(-(28 + flap)).rotZ(-12);
                add(model, boxes, m);
            }
        }
        int hat = Math.max(0, OutfitArt.index(OutfitArt.HAT_KEYS, o.hat()));
        if (hat > 0) {
            List<float[]> boxes = new ArrayList<>();
            OutfitArt.hat(hat, age, false, boxes);
            add(model, boxes, new Mat());
        }
        int pet = Math.max(0, OutfitArt.index(OutfitArt.PET_KEYS, o.pet()));
        if (pet > 0) {
            List<float[]> boxes = new ArrayList<>();
            float[] p = OutfitArt.pet(pet, age, boxes);           // bob, yaw, squash, roll
            Mat m = new Mat().translate(6, -.1 - p[0], 0).rotY(p[1]);
            if (p[3] != 0) m = m.rotZ(p[3]);
            m = m.scale(.9 * (1 + p[2]), .9 * (1 - p[2]), .9 * (1 + p[2]));
            add(model, boxes, m);
        }
    }

    /** Adds boxes given in the game's model pixels (y down, -z = face, origin at the neck) to the model. */
    private static void add(SkinModel model, List<float[]> boxes, Mat m) {
        double[] c = new double[24];
        for (float[] b : boxes) {
            for (int i = 0; i < 8; i++) {
                double[] p = m.apply((i & 1) == 0 ? b[0] : b[3], (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5]);
                c[i * 3] = p[0];
                c[i * 3 + 1] = 24 - p[1];                         // the game's y points down from the neck
                c[i * 3 + 2] = -p[2];                             // and its face is -z
            }
            model.part(c, Float.floatToRawIntBits(b[6]) & 0xFFFFFF);
        }
    }

    /** A 3 x 4 matrix that adds steps on the right, like the game's matrix stack. */
    private static final class Mat {
        final double[] a = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};

        private Mat times(double[] b) {
            double[] r = new double[12];
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 4; col++) {
                    double v = col == 3 ? a[row * 4 + 3] : 0;
                    for (int k = 0; k < 3; k++) v += a[row * 4 + k] * b[k * 4 + col];
                    r[row * 4 + col] = v;
                }
            }
            System.arraycopy(r, 0, a, 0, 12);
            return this;
        }

        Mat translate(double x, double y, double z) { return times(new double[] {1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z}); }
        Mat scale(double x, double y, double z) { return times(new double[] {x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0}); }

        Mat rotY(double deg) {
            double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg));
            return times(new double[] {c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0});
        }

        Mat rotZ(double deg) {
            double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg));
            return times(new double[] {c, -s, 0, 0, s, c, 0, 0, 0, 0, 1, 0});
        }

        double[] apply(double x, double y, double z) {
            return new double[] {a[0] * x + a[1] * y + a[2] * z + a[3], a[4] * x + a[5] * y + a[6] * z + a[7], a[8] * x + a[9] * y + a[10] * z + a[11]};
        }
    }
}
