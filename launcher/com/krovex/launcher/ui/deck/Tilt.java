package com.krovex.launcher.ui.deck;

import com.krovex.launcher.ui.FrameTimer;

import javax.swing.*;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * The card tilt of the website and the in-game menu: while the mouse is over a card, the card turns a few degrees toward
 * the cursor (the side the cursor is on tips away, like pressing it in) with a soft light patch that follows the cursor.
 * It eases in and out over a third of a second and settles flat when the mouse leaves.
 * <p>
 * A card and everything on it (words, icons, buttons, rows, cards inside it) turn together as ONE sheet, like a printed
 * card or a CSS 3D transform: the whole flat card is one picture, and that picture is re-sampled through the maths of
 * {@code perspective(1400px) rotateX() rotateY()}. Nothing on the card can slide, grow or shimmer against the rest.
 * <ul>
 * <li>Sharp words: the picture is painted at twice the screen's resolution and averaged down to screen pixels, which is
 * what normal text smoothing does anyway. While the card starts or stops turning, that picture fades to and from the
 * card's normal flat pixels ({@link #BLEND}), so nothing pops.</li>
 * <li>Cheap frames: the picture is kept while only the angle and the light move. When something inside the card repaints
 * (a hovered button, a caret, a progress bar), only that part of the picture is painted again. The pictures are dropped
 * when the card lies flat.</li>
 * <li>Steady: the sheet's size does not depend on where the mouse is, and it turns around its own middle, so the card
 * stays in its place and only tilts (the angles are small, so clicks stay true).</li>
 * </ul>
 * {@link DeckCard} and {@link TiltPanel} are sheets. Controls (buttons, pills, chips, fields, menus) only take the light
 * patch ({@link #render}); their words never move. Nothing runs while a card is flat.
 */
public final class Tilt {
    private static final double D_MAX = 1400;                 // the web page's perspective distance (for card-sized things)
    private static final long MAX_PIXELS = 800_000L;          // screen pixels a turning card may have; bigger ones only get the light
    private static final int FINE = 2;                        // the picture's resolution, in picture pixels per screen pixel
    private static final double BLEND = .2;                   // below this lift the flat pixels are faded in
    private static volatile boolean enabled = true;

    /** Paint modes: nothing, only the light patch, or the turned sheet. */
    public static final int OFF = 0, LIGHT = 1, FULL = 2;

    private final JComponent owner;
    private boolean sheet;                                    // a card that turns; controls and rows never do
    private boolean host;                                     // a card or panel: part of the sheet it lies on
    private int inset;                                        // transparent room around the card (shadow margin)
    private double max;                                       // largest angle (degrees) on this visit
    private double lift, targetLift;                          // 0 = flat, 1 = turned as far as the mouse asks
    private double px, py;                                    // the point the sheet leans around: follows the mouse softly
    private float glare, targetGlare;
    private float mx, my;                                     // cursor, in card coordinates
    private boolean inside;
    private final Timer timer;

    private BufferedImage fine, flat, out;                    // the card at FINE resolution, its normal pixels, the turned result
    private Rectangle fineDirty, flatDirty;                   // what must be painted again (card coordinates), null = nothing
    private double flatX, flatY;                              // the fraction of a pixel the flat picture was painted at
    private double lastX = Double.NaN, lastY;                 // where the card was painted last (screen pixels)
    private long scrolledAt;                                  // nanos; != 0 while the card is being moved (scrolling)
    private boolean own, pending;                             // own: this paint is the sheet's own frame

    public Tilt(JComponent owner) {
        this.owner = owner;
        timer = new FrameTimer(e -> tick());
    }

    /** Makes the owner a sheet that turns with everything on it (DeckCard and TiltPanel route their painting here). */
    Tilt sheet() {
        sheet = host = true;
        owner.addHierarchyListener(e -> {                     // taken off the screen while turned: no mouse exit comes
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !owner.isShowing()) reset();
        });
        return this;
    }

    /** The card inside the component starts this many px from each edge (popups keep room for their shadow). */
    public Tilt shape(int inset) { this.inset = Math.max(0, inset); return this; }

    /** Never turns on its own, keeps only the light patch (list rows: they are strips of a card and turn with it). */
    public Tilt steady() { sheet = false; return this; }

    /** Follows the mouse over the owner and everything inside it, for a panel that is not a DeckCard. */
    public Tilt install() {
        MouseAdapter watch = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { follow(e); }
            @Override public void mouseMoved(MouseEvent e) { follow(e); }
            @Override public void mouseDragged(MouseEvent e) { follow(e); }
            @Override public void mouseExited(MouseEvent e) {
                Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), owner);
                if (!owner.contains(p)) left();
            }
            private void follow(MouseEvent e) { moved(SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), owner)); }
        };
        owner.addMouseListener(watch);
        owner.addMouseMotionListener(watch);
        owner.addContainerListener(new java.awt.event.ContainerAdapter() {
            @Override public void componentAdded(java.awt.event.ContainerEvent e) { listen(e.getChild(), watch); }
        });
        for (Component c : owner.getComponents()) listen(c, watch);
        return this;
    }

    private static void listen(Component c, MouseAdapter watch) {
        c.addMouseListener(watch);
        c.addMouseMotionListener(watch);
        if (c instanceof Container k) for (Component child : k.getComponents()) listen(child, watch);
    }

    /** Turns the effect off (or on) for every card; the default is on. */
    public static void setEnabled(boolean on) { enabled = on; }
    public static boolean enabled() { return enabled; }

    // ------------------------------------------------------------------ following the mouse

    /** Largest angle (degrees) for a card of this size: small cards turn more, big ones barely. */
    private static double maxAngle(int w, int h) {
        int m = Math.max(w, h);
        return m <= 260 ? 6 : m <= 420 ? 4 : m <= 620 ? 2.5 : 1.6;
    }

    private double deviceScale() {
        GraphicsConfiguration gc = owner.getGraphicsConfiguration();
        return gc == null ? 1 : Math.max(1, gc.getDefaultTransform().getScaleX());
    }

    /** Whether this card turns when the mouse is over it. */
    private boolean turns(double scale) {
        int w = owner.getWidth(), h = owner.getHeight();
        return enabled && sheet && w > 0 && h > 0 && (long) Math.ceil(w * scale) * (long) Math.ceil(h * scale) <= MAX_PIXELS;
    }

    /** Whether the owner lies on a bigger card that turns: then it is a part of that sheet and does nothing itself. */
    private boolean onSheet(double scale) {
        for (Container p = owner.getParent(); p != null; p = p.getParent()) {
            Tilt t = p instanceof DeckCard c ? c.tilt() : p instanceof TiltPanel c ? c.tilt() : null;
            if (t != null && t.turns(scale)) return true;
        }
        return false;
    }

    /** The mouse is at p (card coordinates). */
    public void moved(Point p) {
        int w = owner.getWidth(), h = owner.getHeight();
        if (!enabled || w <= 0 || h <= 0 || !owner.isEnabled()) return;
        double scale = deviceScale();
        if (host && onSheet(scale)) { left(); return; }
        if (!inside && sheet) max = hasInput(owner) ? Math.min(1.2, maxAngle(w, h)) : maxAngle(w, h);   // lists / fields barely move
        mx = p.x;
        my = p.y;
        if (lift == 0) { px = clamp(mx, w); py = clamp(my, h); }
        inside = true;
        targetGlare = 1f;
        targetLift = turns(scale) ? 1 : 0;
        timer.start();
    }

    private static double clamp(double v, double max) { return Math.max(0, Math.min(max, v)); }

    /** True when the card holds a list, table, text field or slider: those turn only a little, so clicks stay true. */
    private static boolean hasInput(Container c) {
        for (Component k : c.getComponents()) {
            if (k instanceof JScrollPane || k instanceof javax.swing.text.JTextComponent || k instanceof JTable
                    || k instanceof JSlider || k instanceof JList) return true;
            if (k instanceof Container child && hasInput(child)) return true;
        }
        return false;
    }

    /** The mouse left the card: turn flat again. */
    public void left() {
        inside = false;
        if (targetLift == 0 && targetGlare == 0 && lift == 0 && glare == 0) return;
        targetLift = 0;
        targetGlare = 0;
        timer.start();
    }

    private void reset() {
        timer.stop();
        inside = false;
        lift = targetLift = 0;
        glare = targetGlare = 0;
        drop();
    }

    private void tick() {
        double k = FrameTimer.ease(.1);
        int w = owner.getWidth(), h = owner.getHeight();
        double x = clamp(mx, w), y = clamp(my, h);
        boolean was = turned();
        lift += (targetLift - lift) * k;
        if (inside) { px += (x - px) * k; py += (y - py) * k; }
        glare += (targetGlare - glare) * FrameTimer.ease(.11);
        boolean settled = Math.abs(targetLift - lift) < .004 && Math.abs(targetGlare - glare) < .004f
                && (!inside || Math.abs(x - px) < .05 && Math.abs(y - py) < .05);
        if (settled) {
            lift = targetLift;
            glare = targetGlare;
            if (inside) { px = x; py = y; }
        }
        if (scrolledAt != 0) {
            if (System.nanoTime() - scrolledAt > 120_000_000L) { scrolledAt = 0; dirty(null); }
            else settled = false;
        }
        if (settled) timer.stop();
        if (turned()) frameSoon();
        else {
            if (was) drop();
            owner.repaint();
        }
    }

    // ------------------------------------------------------------------ painting

    /** How the owner paints right now: {@link #OFF} (flat), {@link #LIGHT} (only the light patch) or {@link #FULL} (turned). */
    public int mode(double scale) {
        if (!enabled) return OFF;
        return turned() ? FULL : glare > .01f ? LIGHT : OFF;
    }

    /** True while the owner is drawn as a turned sheet, so nothing on it may paint by itself. */
    boolean turned() { return enabled && sheet && lift > 0; }

    /**
     * For controls that paint their own words: {@code flat} (the component's normal paint), with the light patch on top
     * while hovered. Controls call this from their own {@code paint(Graphics)}:
     * {@code tilt.render(g, getHeight() / 2, super::paint)}.
     */
    public void render(Graphics graphics, int radius, Consumer<Graphics> flat) {
        if (mode(1) == OFF) { flat.accept(graphics); return; }
        Graphics2D g = (Graphics2D) graphics.create();
        flat.accept(g);
        light(g, owner.getWidth(), owner.getHeight(), radius);
        g.dispose();
    }

    /**
     * Something on the turned card wants to repaint. Painting it alone would put it flat on top of the turned card, so the
     * picture is updated there and the whole card is drawn again, once per frame however many parts ask. Returns false
     * when the card is flat (or this is the sheet's own frame): paint the normal way.
     */
    boolean changed(int x, int y, int w, int h) {
        if (own || !turned()) return false;
        dirty(new Rectangle(x, y, w, h));
        frameSoon();
        return true;
    }

    /** Marks a part of the card (null = all of it) to be painted again in the pictures. */
    private void dirty(Rectangle part) {
        Rectangle all = new Rectangle(0, 0, owner.getWidth(), owner.getHeight());
        Rectangle r = part == null ? all : all.intersection(part);
        if (r.isEmpty()) return;
        fineDirty = fineDirty == null ? new Rectangle(r) : fineDirty.union(r);
        flatDirty = flatDirty == null ? new Rectangle(r) : flatDirty.union(r);
    }

    /** Draws the turned card after everything that is already waiting (the repaints of this frame's other animations). */
    private void frameSoon() {
        if (pending) return;
        pending = true;
        SwingUtilities.invokeLater(() -> SwingUtilities.invokeLater(() -> {
            pending = false;
            if (!turned()) return;
            own = true;
            try { owner.paintImmediately(0, 0, owner.getWidth(), owner.getHeight()); } finally { own = false; }
        }));
    }

    private void drop() {
        fine = flat = out = null;
        fineDirty = flatDirty = null;
        lastX = Double.NaN;
        scrolledAt = 0;
    }

    /**
     * Paints the turned card. {@code card} paints all of it (face and children) flat, the normal way; {@code g} is the
     * card's own graphics; {@code zoom} sizes the whole sheet around its middle (a click squeeze), 1 = as it is.
     */
    void paintSheet(Graphics2D g, int radius, double zoom, Consumer<Graphics2D> card) {
        int w = owner.getWidth(), h = owner.getHeight();
        AffineTransform t = g.getTransform();
        double scale = t.getScaleX();
        if (scale < .99) { card.accept(g); return; }          // the small blurred picture behind a popup
        double left = Math.floor(t.getTranslateX()), top = Math.floor(t.getTranslateY());
        double fx = t.getTranslateX() - left, fy = t.getTranslateY() - top;
        if (!own) {
            // painted because something around or on the card was painted: take that part as new. While the card is only
            // being moved (scrolling) the picture stays good; it is checked once when the movement stops.
            if (lastX == lastX && (lastX != t.getTranslateX() || lastY != t.getTranslateY())) {
                scrolledAt = System.nanoTime();
                timer.start();
            } else {
                Rectangle clip = g.getClipBounds();
                dirty(clip);
                if (clip != null && !clip.contains(owner.getVisibleRect())) frameSoon();
            }
        }
        lastX = t.getTranslateX();
        lastY = t.getTranslateY();

        int pw = (int) Math.ceil(w * scale + fx), ph = (int) Math.ceil(h * scale + fy);
        int fw = (int) Math.ceil(w * scale * FINE), fh = (int) Math.ceil(h * scale * FINE);
        double solid = Math.min(1, lift / BLEND);
        solid = solid * solid * (3 - 2 * solid);              // how much of the fine picture is used
        if (fine == null || fine.getWidth() != fw || fine.getHeight() != fh) {
            fine = new BufferedImage(fw, fh, BufferedImage.TYPE_INT_ARGB_PRE);
            dirty(null);
        }
        fineDirty = refresh(fine, fineDirty, scale * FINE, 0, 0, card);
        if (solid < 1) {
            // the same pixels as the flat card: same size, same fraction of a pixel (125 % screens)
            if (flat == null || flat.getWidth() != pw || flat.getHeight() != ph || flatX != fx || flatY != fy) {
                flat = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB_PRE);
                flatX = fx;
                flatY = fy;
                flatDirty = new Rectangle(0, 0, w, h);
            }
            flatDirty = refresh(flat, flatDirty, scale, fx, fy, card);
        }
        if (out == null || out.getWidth() != pw || out.getHeight() != ph) out = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB_PRE);
        warp(pw, ph, w, h, scale, fx, fy, pose(w, h, zoom), solid, radius);

        Graphics2D d = (Graphics2D) g.create();
        d.setTransform(AffineTransform.getTranslateInstance(left, top));   // whole picture pixels
        d.drawImage(out, 0, 0, null);
        d.dispose();
    }

    /** Paints the dirty part of the card into one of the pictures. */
    private Rectangle refresh(BufferedImage into, Rectangle part, double scale, double fx, double fy, Consumer<Graphics2D> card) {
        if (part == null) return null;
        int x0 = (int) Math.floor(part.x * scale + fx) - 2, y0 = (int) Math.floor(part.y * scale + fy) - 2;
        int x1 = (int) Math.ceil((part.x + part.width) * scale + fx) + 2, y1 = (int) Math.ceil((part.y + part.height) * scale + fy) + 2;
        Graphics2D b = into.createGraphics();
        b.clipRect(x0, y0, x1 - x0, y1 - y0);
        b.setComposite(AlphaComposite.Clear);
        b.fillRect(x0, y0, x1 - x0, y1 - y0);
        b.setComposite(AlphaComposite.SrcOver);
        b.translate(fx, fy);
        b.scale(scale, scale);
        b.clipRect(0, 0, owner.getWidth(), owner.getHeight());   // like a child painted by its parent: no shadow outside the card
        card.accept(b);
        b.dispose();
        return null;
    }

    /** The soft light patch that follows the cursor (the web page's .glare), for a flat card or control. */
    public void light(Graphics2D b, int w, int h, int radius) {
        if (glare <= .01f) return;
        float g = Math.min(1f, glare);
        Color tint = Deck.c(TINT);
        Color c0 = alpha(tint, Math.round(GLOW * g)), c1 = alpha(tint, Math.round(GLOW_MID * g)), c2 = alpha(tint, 0);
        Graphics2D l = Deck.aa(b);
        l.clip(Deck.round(inset + .5f, inset + .5f, w - 2 * inset - 1f, h - 2 * inset - 1f, Math.max(0, radius - .5f)));
        l.setPaint(new RadialGradientPaint(new Point2D.Float(mx, my), GLOW_R, new float[] {0f, .35f, .65f},
                new Color[] {c0, c1, c2}));
        l.fillRect(0, 0, w, h);
        l.dispose();
    }

    // softer than the web page's patch: brighter made light text hard to read and the patch looked like a spot on buttons
    private static final int TINT = 0xFFEAE3FF;
    private static final float GLOW = 22, GLOW_MID = 9, GLOW_R = 300;

    private static Color alpha(Color c, int a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a))); }

    // ------------------------------------------------------------------ the 3D maths

    /** The eye's distance: small cards get a nearer eye, so they lean as much (in proportion) as big ones. */
    private static double depth(int w, int h) { return Math.max(420, Math.min(D_MAX, 4.6 * Math.max(w, h))); }

    /**
     * The sheet's position: {a, d, e, g, h, D, size, x, y}. A point (u, v) from the card's middle lands at
     * (x, y) + size * D * (a u, d u + e v) / (g u + h v + D).
     */
    private double[] pose(int w, int h, double zoom) {
        double ry = Math.toRadians((px / w - .5) * 2 * max * lift), rx = Math.toRadians((.5 - py / h) * 2 * max * lift);   // the website's formulas
        double D = depth(w, h), cX = Math.cos(rx), sX = Math.sin(rx), cY = Math.cos(ry), sY = Math.sin(ry);
        // a hair smaller, so the near corner never leaves the card's own box (painting is clipped to it). The size belongs
        // to the card, not to the mouse position: a card that changed size with every mouse move looked like it breathed.
        double top = Math.toRadians(max), reach = Math.sin(top) * (w + h - 4 * inset) / 2;
        double size = (1 - lift * (reach / D + 1 - Math.cos(top))) * zoom;
        // turns around its own middle and stays where it is: leaning around the mouse slid the whole card after the cursor
        return new double[] {cY, sY * sX, cX, sY * cX, -sX, D, size, w / 2.0, h / 2.0};
    }

    /** Draws the pictures into {@code out}, turned: for every screen pixel, the point of the sheet that is seen there. */
    private void warp(int pw, int ph, int w, int h, double scale, double fx, double fy, double[] m, double solid, int radius) {
        double D = m[5], a = D * m[0], d = D * m[1], e = D * m[2], g = m[3], hh = m[4];
        double i11 = 1 / a, i21 = -d / (a * e), i22 = 1 / e, i31 = (d * hh - e * g) / (a * e * D), i32 = -hh / (e * D), i33 = 1 / D;
        double size = m[6], cx = m[7] + fx / scale, cy = m[8] + fy / scale;
        int[] from = pixels(fine), base = solid < 1 ? pixels(flat) : null, to = pixels(out);
        int fw = fine.getWidth(), fh = fine.getHeight();
        double step = 1 / (scale * size), fs = scale * FINE;
        int part = (int) Math.round(solid * 256);
        Color tint = Deck.c(TINT);
        float glow = Math.min(1f, glare), tr = tint.getRed(), tg = tint.getGreen(), tb = tint.getBlue();
        double r = Math.max(0, radius - .5), ex = w / 2.0 - inset - .5, ey = h / 2.0 - inset - .5;
        IntStream.range(0, ph).parallel().forEach(row -> {
            double Y = ((row + .5) / scale - cy) / size, X = (.5 / scale - cx) / size;
            double un = i11 * X, vn = i21 * X + i22 * Y, wn = i31 * X + i32 * Y + i33;
            double du = i11 * step, dv = i21 * step, dw = i31 * step;
            int at = row * pw;
            for (int col = 0; col < pw; col++, un += du, vn += dv, wn += dw) {
                double inv = 1 / wn, u = un * inv, v = vn * inv, x = u + w / 2.0, y = v + h / 2.0;
                int p = sample(from, fw, fh, x * fs - .5, y * fs - .5, AVERAGE, 6);
                if (base != null) p = mix(sample(base, pw, ph, x * scale + fx - .5, y * scale + fy - .5, SHARP, 4), p, part);
                if (glow > .01f && p != 0) {
                    double lx = x - mx, ly = y - my;
                    float q = (float) Math.sqrt(lx * lx + ly * ly) / GLOW_R;
                    if (q < .65f) {
                        float k = (q < .35f ? GLOW + (GLOW_MID - GLOW) * q / .35f : GLOW_MID * (.65f - q) / .3f) * glow / 255f;
                        double qx = Math.abs(u) - ex + r, qy = Math.abs(v) - ey + r;   // the card's rounded outline
                        double gap = qx > 0 && qy > 0 ? Math.sqrt(qx * qx + qy * qy) - r : Math.max(qx, qy) - r;
                        k *= (float) Math.max(0, Math.min(1, .5 - gap * scale));
                        if (k > 0) {
                            float n = 1 - k;
                            p = (int) ((p >>> 24) * n + 255 * k + .5f) << 24 | (int) ((p >> 16 & 255) * n + tr * k + .5f) << 16
                                    | (int) ((p >> 8 & 255) * n + tg * k + .5f) << 8 | (int) ((p & 255) * n + tb * k + .5f);
                        }
                    }
                }
                to[at + col] = p;
            }
        });
    }

    private static int[] pixels(BufferedImage i) { return ((DataBufferInt) i.getRaster().getDataBuffer()).getData(); }

    private static int mix(int p, int q, int part) {
        int rest = 256 - part;
        return ((p >>> 24) * rest + (q >>> 24) * part + 128 >> 8) << 24 | ((p >> 16 & 255) * rest + (q >> 16 & 255) * part + 128 >> 8) << 16
                | ((p >> 8 & 255) * rest + (q >> 8 & 255) * part + 128 >> 8) << 8 | (p & 255) * rest + (q & 255) * part + 128 >> 8;
    }

    private static final int STEPS = 64;
    private static final double CRISP = .1;
    /**
     * For the fine picture: the average over one screen pixel (two picture pixels), minus a little of what lies next to it.
     * That makes up for the softness of re-sampling, so words are as crisp as on a flat card.
     */
    private static final int[] AVERAGE = weights(6, d -> between(1.5 - d) - CRISP * between(1 - Math.abs(d - 2)));
    /** For the flat picture: Catmull-Rom, which returns the very same pixels while the card is (nearly) flat. */
    private static final int[] SHARP = weights(4, d -> d < 1 ? (1.5 * d - 2.5) * d * d + 1 : d < 2 ? ((-.5 * d + 2.5) * d - 4) * d + 2 : 0);

    private static double between(double v) { return Math.max(0, Math.min(1, v)); }

    /** {@code n} weights (sum 256) for each of {@link #STEPS} positions between two picture pixels. */
    private static int[] weights(int n, java.util.function.DoubleUnaryOperator shape) {
        int[] all = new int[STEPS * n];
        for (int s = 0; s < STEPS; s++) {
            double f = s / (double) STEPS, sum = 0;
            double[] k = new double[n];
            for (int i = 0; i < n; i++) sum += k[i] = shape.applyAsDouble(Math.abs(i - (n / 2 - 1) - f));
            int left = 256, big = 0;
            for (int i = 0; i < n; i++) {
                left -= all[s * n + i] = (int) Math.round(k[i] / sum * 256);
                if (k[i] > k[big]) big = i;
            }
            all[s * n + big] += left;
        }
        return all;
    }

    /** The colour of a picture at (x, y) from the n x n pixels around it; outside the picture is empty. */
    private static int sample(int[] px, int w, int h, double x, double y, int[] weights, int n) {
        x += .5 / STEPS;                                      // to the nearest step
        y += .5 / STEPS;
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), back = n / 2 - 1;
        if (x0 < -3 || y0 < -3 || x0 > w + 1 || y0 > h + 1) return 0;
        int kx = (int) ((x - x0) * STEPS) * n, ky = (int) ((y - y0) * STEPS) * n;
        x0 -= back;
        y0 -= back;
        int i0 = Math.max(0, -x0), i1 = Math.min(n, w - x0);
        int a = 32768, r = 32768, g = 32768, b = 32768;
        for (int j = Math.max(0, -y0), j1 = Math.min(n, h - y0); j < j1; j++) {
            int wy = weights[ky + j], line = (y0 + j) * w + x0;
            if (wy == 0) continue;
            for (int i = i0; i < i1; i++) {
                int k = weights[kx + i] * wy, p = px[line + i];
                a += (p >>> 24) * k;
                r += (p >> 16 & 255) * k;
                g += (p >> 8 & 255) * k;
                b += (p & 255) * k;
            }
        }
        a = Math.max(0, Math.min(255, a >> 16));
        return a << 24 | Math.max(0, Math.min(a, r >> 16)) << 16 | Math.max(0, Math.min(a, g >> 16)) << 8 | Math.max(0, Math.min(a, b >> 16));
    }

    /** Screen pixels per user unit. */
    static double scaleOf(Graphics g) {
        AffineTransform t = ((Graphics2D) g).getTransform();
        return Math.max(1, t.getScaleX());
    }
}
