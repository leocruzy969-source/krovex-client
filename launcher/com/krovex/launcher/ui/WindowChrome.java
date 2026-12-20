package com.krovex.launcher.ui;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import javax.swing.*;
import javax.swing.border.Border;

/** Custom title bar (drag, double-click maximize, min/max/close) and edge resizing for an undecorated frame. */
final class WindowChrome {
    private static final int EDGE = 6;
    /** Title bar height (the deck design: 38). */
    static final int BAR = 38;
    private WindowChrome() {}

    static JComponent install(JFrame frame) { return install(frame, null); }

    /** Same, with {@code extra} (e.g. the Accounts button) shown left of the window buttons. */
    /**
     * The window uses Windows' own frame (title bar, buttons, edge resize, snap, minimize / maximize animations, move),
     * so it behaves exactly like any other app. The old hand-drawn frame stepped through every frame of a move or
     * resize; the system does that smoothly. The launcher's own bar below it only holds the account button.
     */
    static final boolean NATIVE = true;

    static JComponent install(JFrame frame, JComponent extra) { return install(frame, extra, true); }

    /**
     * {@code themed}: on Windows the white Windows caption is replaced by the launcher's own bar in the theme's colours
     * (K + title, account pill, minimize / maximize / close), while Windows keeps doing the moving, snapping, resizing and
     * animations ({@link NativeFrame}). Without it, or where that is not possible, the Windows caption stays (dark where
     * Windows allows) and the bar below it only holds the account pill.
     */
    static JComponent install(JFrame frame, JComponent extra, boolean themed) {
        if (NATIVE) return themed && NativeFrame.supported() ? installThemed(frame, extra) : installNative(frame, extra);
        frame.setUndecorated(true);
        frame.getRootPane().setBorder(normalBorder());
        frame.getRootPane().setBackground(LauncherStyle.BASE);
        // the colour Windows fills newly uncovered window area with before Swing paints it (was light grey)
        frame.setBackground(new Color(LauncherStyle.BASE.getRGB() | 0xFF000000, true));
        frame.getRootPane().addPropertyChangeListener(event -> { });
        frame.setMaximizedBounds(GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds());
        installResize(frame);
        followScreenScale(frame);

        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);                       // the window backdrop shows through, like the designs
        bar.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 0));
        // the deck title bar (design/launcher-deck): K + "Krovex Launcher", account pill, window buttons; 38 px high
        JLabel title = new JLabel("Krovex Launcher", com.krovex.launcher.ui.deck.DeckIcons.logo(16, false), SwingConstants.LEFT) {
            @Override public Font getFont() { return com.krovex.launcher.ui.deck.Deck.sans(500, 12.5f); }
            @Override public Color getForeground() { return com.krovex.launcher.ui.deck.Deck.text2(); }
        };
        title.setIconTextGap(9);
        bar.add(title, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        buttons.setOpaque(false);
        if (extra != null) {
            // sized when asked, not once at start: the text width depends on the scale of the screen the window is on
            JPanel holder = new JPanel(new GridBagLayout()) {
                @Override public Dimension getPreferredSize() {
                    return new Dimension(extra.getPreferredSize().width + 10, BAR);
                }
            };
            holder.setOpaque(false);
            holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 10));
            holder.add(extra);
            buttons.add(holder);
        }
        buttons.add(control("min", frame, () -> frame.setState(Frame.ICONIFIED)));
        frame.addWindowStateListener(e -> {
            // coming back from the taskbar: show the finished window at once, not a half-painted one
            if ((e.getNewState() & Frame.ICONIFIED) == 0) { frame.getRootPane().repaint(); }
        });
        buttons.add(control("max", frame, () -> toggle(frame)));
        buttons.add(control("close", frame, () -> frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING))));
        bar.add(buttons, BorderLayout.EAST);
        bar.setPreferredSize(new Dimension(10, BAR));

        MouseAdapter drag = new MouseAdapter() {
            private Point origin;                     // where the mouse grabbed the window, in window coordinates
            private Point pressed;
            @Override public void mousePressed(MouseEvent event) {
                pressed = SwingUtilities.isLeftMouseButton(event) ? event.getLocationOnScreen() : null;
                origin = pressed == null ? null : new Point(pressed.x - frame.getX(), pressed.y - frame.getY());
            }
            @Override public void mouseDragged(MouseEvent event) {
                if (origin == null || (animation != null && animation.isRunning())) return;
                Point screen = event.getLocationOnScreen();
                if (maximized(frame)) {
                    // like Windows: pulling a maximized window by its title bar restores it under the mouse
                    if (screen.distance(pressed) < 8) return;
                    origin = restoreUnderMouse(frame, screen, origin);
                }
                frame.setLocation(screen.x - origin.x, screen.y - origin.y);
            }
            @Override public void mouseClicked(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event) && event.getClickCount() == 2) toggle(frame);
            }
        };
        for (Component part : new Component[]{bar, title}) {
            part.addMouseListener(drag);
            part.addMouseMotionListener(drag);
        }
        return bar;
    }

    private static final String MAX = "krovex.maximized";
    private static final String RESTORE_TO = "krovex.restoreBounds";
    private static final long DURATION = 230_000_000L;
    private static Timer animation;

    static boolean maximized(JFrame frame) {
        if (NATIVE) return (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH;
        return frame.getRootPane().getClientProperty(MAX) == Boolean.TRUE;
    }

    private static JComponent installNative(JFrame frame, JComponent extra) {
        frame.getRootPane().setBorder(BorderFactory.createEmptyBorder());
        frame.getRootPane().setBackground(LauncherStyle.BASE);
        frame.setBackground(LauncherStyle.BASE);
        followScreenScale(frame);
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        bar.setPreferredSize(new Dimension(10, BAR));
        if (extra != null) {
            JPanel holder = new JPanel(new GridBagLayout()) {
                @Override public Dimension getPreferredSize() {
                    return new Dimension(extra.getPreferredSize().width + 4, BAR);
                }
            };
            holder.setOpaque(false);
            holder.add(extra);
            bar.add(holder, BorderLayout.EAST);
        }
        return bar;
    }

    // ------------------------------------------------------------------ themed caption (native frame, own bar)

    private static final String THEMED = "krovex.themedBar";

    /**
     * The deck title bar drawn by the launcher in place of the Windows caption: K + "Krovex Launcher" on the left, the
     * account pill and the three window buttons on the right, 38 px, over the theme's backdrop. Dragging, double-click,
     * Aero Snap, the system menu and the top resize edge are Windows' own (the bar reports itself as caption to
     * Windows, see {@link NativeFrame}); the buttons and the pill are holes in it and stay normal Swing clicks.
     */
    private static JComponent installThemed(JFrame frame, JComponent extra) {
        frame.getRootPane().setBorder(BorderFactory.createEmptyBorder());
        frame.getRootPane().setBackground(LauncherStyle.BASE);
        frame.setBackground(LauncherStyle.BASE);
        followScreenScale(frame);
        java.util.List<JComponent> holes = new java.util.ArrayList<>();
        JPanel bar = new JPanel(new BorderLayout()) {
            @Override public void doLayout() {
                super.doLayout();
                captionChanged(this, holes);
            }
            @Override protected void paintComponent(Graphics graphics) {
                // Windows 10 draws no frame line along the top once its caption is gone: a hairline in the theme instead
                if (!maximized(frame) && NativeFrame.captionThemed() && NativeFrame.build() < 22000) {
                    graphics.setColor(com.krovex.launcher.ui.deck.Deck.line2());
                    graphics.fillRect(0, 0, getWidth(), 1);
                }
            }
        };
        bar.putClientProperty(THEMED, Boolean.TRUE);
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 0));
        bar.setPreferredSize(new Dimension(10, BAR));
        JLabel title = new JLabel("Krovex Launcher", com.krovex.launcher.ui.deck.DeckIcons.logo(15, false), SwingConstants.LEFT) {
            @Override public Font getFont() { return com.krovex.launcher.ui.deck.Deck.sans(500, 13f); }
            @Override public Color getForeground() { return com.krovex.launcher.ui.deck.Deck.text2(); }
        };
        title.setIconTextGap(9);
        bar.add(title, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        buttons.setOpaque(false);
        if (extra != null) {
            JPanel holder = new JPanel(new GridBagLayout()) {
                @Override public Dimension getPreferredSize() {
                    return new Dimension(extra.getPreferredSize().width + 12, BAR);
                }
            };
            holder.setOpaque(false);
            holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));
            holder.add(extra);
            buttons.add(holder);
            holes.add(extra);
        }
        JButton min = control("min", frame, () -> frame.setExtendedState(frame.getExtendedState() | Frame.ICONIFIED));
        JButton max = control("max", frame, () -> frame.setExtendedState(maximized(frame) ? Frame.NORMAL : Frame.MAXIMIZED_BOTH));
        JButton close = control("close", frame, () -> frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING)));
        for (JButton b : new JButton[] {min, max, close}) {
            b.setName("window-" + b.getAccessibleContext().getAccessibleName().toLowerCase(java.util.Locale.ROOT));
            buttons.add(b);
            holes.add(b);
        }
        bar.add(buttons, BorderLayout.EAST);
        frame.addWindowStateListener(e -> {
            max.getAccessibleContext().setAccessibleName(maximized(frame) ? "Restore" : "Maximize");
            max.repaint();
            bar.repaint();
            if ((e.getNewState() & Frame.ICONIFIED) == 0) frame.getRootPane().repaint();
        });
        // the bar moves inside the window when it is maximized (the client area starts below the screen edge)
        bar.addHierarchyBoundsListener(new HierarchyBoundsAdapter() {
            @Override public void ancestorMoved(HierarchyEvent e) { captionChanged(bar, holes); }
            @Override public void ancestorResized(HierarchyEvent e) { captionChanged(bar, holes); }
        });
        frame.getRootPane().putClientProperty(THEMED, bar);
        return bar;
    }

    /** Tells Windows where the draggable caption is (the bar minus its buttons and pill), in window units. */
    private static void captionChanged(JComponent bar, java.util.List<JComponent> holes) {
        Window window = SwingUtilities.getWindowAncestor(bar);
        if (window == null || !bar.isShowing()) return;
        Rectangle area = SwingUtilities.convertRectangle(bar, new Rectangle(0, 0, bar.getWidth(), bar.getHeight()), window);
        java.util.List<Rectangle> cut = new java.util.ArrayList<>();
        for (JComponent hole : holes)
            if (hole.isShowing()) cut.add(SwingUtilities.convertRectangle(hole, new Rectangle(0, 0, hole.getWidth(), hole.getHeight()), window));
        NativeFrame.setCaption(area, cut);
    }

    /**
     * Called by the main window once its native window exists (addNotify, before it is shown): takes the Windows caption
     * off when the themed bar was built. If Windows refuses, the bar falls back to the slim one (pill only) under the
     * Windows caption, so there are never two sets of window buttons.
     */
    static void attached(JFrame frame) {
        if (frame.getRootPane().getClientProperty(THEMED) instanceof JComponent bar && !NativeFrame.captionThemed()) {
            if (!NativeFrame.themeCaption(frame)) {
                for (Component part : bar.getComponents()) {
                    if (part instanceof JLabel) part.setVisible(false);
                    if (part instanceof JPanel row) for (Component c : row.getComponents()) if (c instanceof JButton) c.setVisible(false);
                }
                frame.getRootPane().putClientProperty(THEMED, null);
            }
        }
        themeChanged(frame);
    }

    /** The frame line (Windows 11) and, where the Windows caption is still shown, its colours follow the theme. */
    static void themeChanged(JFrame frame) {
        windowColours(frame);
        frame.getRootPane().repaint();
    }

    /** Dark frame (and on Windows 11 the theme's caption and frame-line colours) for any decorated launcher window. */
    static void windowColours(Window window) {
        Color base = new Color(com.krovex.launcher.ui.deck.Deck.c(com.krovex.launcher.ui.deck.Deck.BG).getRGB());
        Color text = new Color(com.krovex.launcher.ui.deck.Deck.text2().getRGB());
        NativeFrame.colours(window, base, text, LauncherControls.blend(base, Glass.c(Glass.ACCENT_LIGHT), .35f), true);
    }

    /** The thin frame line and the 6 px grab edge of a normal (not maximized) window. */
    private static Border normalBorder() {
        return BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Glass.c(0xFF2A1658)),
                BorderFactory.createEmptyBorder(EDGE - 1, EDGE - 1, EDGE - 1, EDGE - 1));
    }

    /** The screen area the window is on, without the taskbar (the window's own screen, not always the main one). */
    private static Rectangle workArea(JFrame frame) {
        GraphicsConfiguration screen = frame.getGraphicsConfiguration();
        Rectangle bounds = screen.getBounds();
        Insets taskbar = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        return new Rectangle(bounds.x + taskbar.left, bounds.y + taskbar.top,
                bounds.width - taskbar.left - taskbar.right, bounds.height - taskbar.top - taskbar.bottom);
    }

    /** Maximize / restore. A maximized window has no frame line or grab edge, like a real maximized window. */
    private static void toggle(JFrame frame) {
        if (animation != null && animation.isRunning()) return;
        JRootPane root = frame.getRootPane();
        boolean wasMaximized = maximized(frame);
        Rectangle from = frame.getBounds();
        Rectangle to;
        if (wasMaximized) {
            to = root.getClientProperty(RESTORE_TO) instanceof Rectangle r ? r : new Rectangle(from.x + 80, from.y + 60, 1380, 865);
        } else {
            root.putClientProperty(RESTORE_TO, from);
            to = workArea(frame);
        }
        root.putClientProperty(MAX, !wasMaximized);
        // like any other app: one step to the new size, no frames of the window growing in between
        jump(frame, to, wasMaximized ? normalBorder() : BorderFactory.createEmptyBorder());
    }

    /** Pulling a maximized window: back to its normal size, placed so the same spot of the title bar stays under the mouse. */
    private static Point restoreUnderMouse(JFrame frame, Point mouse, Point grab) {
        JRootPane root = frame.getRootPane();
        Rectangle normal = root.getClientProperty(RESTORE_TO) instanceof Rectangle r ? r : new Rectangle(0, 0, 1380, 865);
        double across = grab.x / (double) Math.max(1, frame.getWidth());
        Point origin = new Point((int) Math.round(across * normal.width), grab.y + EDGE);
        root.putClientProperty(MAX, false);
        root.setBorder(normalBorder());
        frame.setBounds(mouse.x - origin.x, mouse.y - origin.y, normal.width, normal.height);
        frame.validate();
        root.repaint();
        return origin;
    }

    /**
     * The maximize / restore animation. Laying out and painting the whole launcher at a new size every frame took about
     * 55 ms a frame (measured 2026-12-12), so only 3 or 4 frames of the old animation ever showed and it jumped. Now the
     * launcher is painted twice before it starts, once as it is and once laid out at the new size, and during the
     * animation the window only grows or shrinks over those two pictures (each held where it sits on the screen) while one
     * fades into the other: a picture copy per frame, so it runs at the screen's frame rate. At the end the real window,
     * already laid out at the new size, takes over.
     */
    private static void morph(JFrame frame, Rectangle from, Rectangle to, Border targetBorder) {
        JRootPane root = frame.getRootPane();
        Container content = frame.getContentPane();
        Insets now = root.getInsets(), then = targetBorder.getBorderInsets(root);
        double scale = frame.getGraphicsConfiguration().getDefaultTransform().getScaleX();
        BufferedImage before, after;
        try {
            before = picture(content, scale);
            content.setSize(to.width - then.left - then.right, to.height - then.top - then.bottom);
            content.validate();
            after = picture(content, scale);
        } catch (RuntimeException | OutOfMemoryError failed) {
            jump(frame, to, targetBorder);
            return;
        }
        boolean growing = (long) to.width * to.height >= (long) from.width * from.height;
        Morph view = new Morph(before, new Point(from.x + now.left, from.y + now.top),
                after, new Point(to.x + then.left, to.y + then.top), growing, now);
        view.window = from;
        LayoutManager original = root.getLayout();
        JLayeredPane layers = root.getLayeredPane();
        root.setLayout(new LayoutManager() {
            // like JRootPane's own layout, but the content pane keeps the new size it was given above
            @Override public void layoutContainer(Container parent) {
                Insets in = root.getInsets();
                int w = root.getWidth() - in.left - in.right, h = root.getHeight() - in.top - in.bottom;
                layers.setBounds(in.left, in.top, w, h);
                root.getGlassPane().setBounds(in.left, in.top, w, h);
                view.setBounds(0, 0, w, h);
            }
            @Override public Dimension preferredLayoutSize(Container parent) { return original.preferredLayoutSize(parent); }
            @Override public Dimension minimumLayoutSize(Container parent) { return original.minimumLayoutSize(parent); }
            @Override public void addLayoutComponent(String name, Component component) { }
            @Override public void removeLayoutComponent(Component component) { }
        });
        layers.add(view, JLayeredPane.DRAG_LAYER);
        root.validate();
        long started = System.nanoTime();
        animation = new FrameTimer(event -> {
            double t = Math.min(1.0, (System.nanoTime() - started) / (double) DURATION);
            if (t >= 1.0) {
                ((Timer) event.getSource()).stop();
                layers.remove(view);
                root.setLayout(original);
                jump(frame, to, targetBorder);
                return;
            }
            double e = 1 - Math.pow(1 - t, 3);
            Rectangle r = new Rectangle((int) Math.round(from.x + (to.x - from.x) * e), (int) Math.round(from.y + (to.y - from.y) * e),
                    (int) Math.round(from.width + (to.width - from.width) * e), (int) Math.round(from.height + (to.height - from.height) * e));
            view.window = r;
            view.fade = (float) (t * t * (3 - 2 * t));
            frame.setBounds(r);
            root.validate();
            root.paintImmediately(0, 0, root.getWidth(), root.getHeight());
        });
        animation.start();
    }

    private static void jump(JFrame frame, Rectangle to, Border border) {
        JRootPane root = frame.getRootPane();
        root.setBorder(border);
        frame.setBounds(to);
        frame.validate();                              // now, not later: no frame may show the old layout at the new size
        root.repaint();
    }

    /** The content pane painted at screen-pixel scale (it is opaque: the window backdrop is part of it). */
    private static BufferedImage picture(Container content, double scale) {
        int w = Math.max(1, content.getWidth()), h = Math.max(1, content.getHeight());
        BufferedImage image = new BufferedImage((int) Math.ceil(w * scale), (int) Math.ceil(h * scale), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.scale(scale, scale);
        content.paint(g);
        g.dispose();
        return image;
    }

    /** What the window shows while it animates: the two pictures, each where it sits on the screen, crossfading. */
    private static final class Morph extends JComponent {
        private final BufferedImage before, after;
        private final Point beforeAt, afterAt;         // screen position (in window units) of each picture's top-left
        private final boolean growing;
        private final Insets insets;                    // the window's frame edge during the animation
        Rectangle window;
        float fade;

        Morph(BufferedImage before, Point beforeAt, BufferedImage after, Point afterAt, boolean growing, Insets insets) {
            this.before = before;
            this.beforeAt = beforeAt;
            this.after = after;
            this.afterAt = afterAt;
            this.growing = growing;
            this.insets = insets;
            setOpaque(true);                            // Swing then skips painting the real (hidden) launcher under it
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            AffineTransform t = g.getTransform();
            double sx = t.getScaleX(), sy = t.getScaleY(), ox = t.getTranslateX(), oy = t.getTranslateY();
            int x = window.x + insets.left, y = window.y + insets.top;     // where this view's (0, 0) is on the screen
            g.setTransform(new AffineTransform());
            g.setColor(LauncherStyle.BASE);
            g.fillRect((int) Math.floor(ox), (int) Math.floor(oy), (int) Math.ceil(getWidth() * sx) + 1, (int) Math.ceil(getHeight() * sy) + 1);
            BufferedImage base = growing ? after : before, top = growing ? before : after;
            Point baseAt = growing ? afterAt : beforeAt, topAt = growing ? beforeAt : afterAt;
            g.drawImage(base, (int) Math.round(ox + (baseAt.x - x) * sx), (int) Math.round(oy + (baseAt.y - y) * sy), null);
            float alpha = growing ? 1 - fade : fade;
            if (alpha > .01f) {
                g.setComposite(AlphaComposite.SrcOver.derive(Math.min(1f, alpha)));
                g.drawImage(top, (int) Math.round(ox + (topAt.x - x) * sx), (int) Math.round(oy + (topAt.y - y) * sy), null);
            }
            g.dispose();
        }
    }

    private static JButton control(String kind, JFrame frame, Runnable action) {
        Hover[] hover = new Hover[1];
        JButton button = new JButton() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean close = kind.equals("close");
                float t = hover[0] == null ? 0 : hover[0].amount();
                if (t > 0.01f) {
                    Color fill = close ? new Color(196, 52, 66) : Glass.c(0xFF2E1868);
                    g.setColor(new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), Math.round(255 * t)));
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
                // like Windows: the close cross is plain until hovered, then white on red
                g.setColor(close ? LauncherControls.blend(Glass.text(), Color.WHITE, t) : Glass.text());
                g.setStroke(new BasicStroke(1.3f));
                int cx = getWidth() / 2, cy = getHeight() / 2;
                switch (kind) {
                    case "min" -> g.drawLine(cx - 5, cy, cx + 5, cy);
                    case "max" -> {
                        if (maximized(frame)) {
                            g.drawRect(cx - 5, cy - 2, 7, 7);
                            g.drawPolyline(new int[]{cx - 2, cx - 2, cx + 5, cx + 5, cx + 2}, new int[]{cy - 2, cy - 5, cy - 5, cy + 2, cy + 2}, 5);
                        } else g.drawRect(cx - 5, cy - 5, 10, 10);
                    }
                    default -> { g.drawLine(cx - 5, cy - 5, cx + 5, cy + 5); g.drawLine(cx - 5, cy + 5, cx + 5, cy - 5); }
                }
                com.krovex.launcher.ui.deck.Focus.paint(this, g, 2, 2, getWidth() - 4, getHeight() - 4, 6);
                g.dispose();
            }
        };
        hover[0] = new Hover(button);
        button.setPreferredSize(new Dimension(46, BAR));
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        button.getAccessibleContext().setAccessibleName(kind.equals("close") ? "Close" : kind.equals("max") ? "Maximize" : "Minimize");
        button.addActionListener(event -> action.run());
        return button;
    }

    /**
     * Text is measured with the scale of the screen the window is on, so a layout made on a 125% screen is a pixel too
     * narrow for some labels on a 100% screen (and the other way round), and Swing then shortens them with "...". When
     * the window lands on a screen with another scale, every container forgets the sizes it worked out and the window
     * is laid out again.
     */
    private static void followScreenScale(JFrame frame) {
        frame.addPropertyChangeListener("graphicsConfiguration", event -> {
            if (!(event.getOldValue() instanceof GraphicsConfiguration before)
                    || !(event.getNewValue() instanceof GraphicsConfiguration after)) return;
            AffineTransform a = before.getDefaultTransform(), b = after.getDefaultTransform();
            if (a.getScaleX() == b.getScaleX() && a.getScaleY() == b.getScaleY()) return;
            SwingUtilities.invokeLater(() -> {
                forgetSizes(frame);
                frame.validate();
                frame.repaint();
            });
        });
    }

    private static void forgetSizes(Component component) {
        component.invalidate();
        if (component instanceof Container container)
            for (Component child : container.getComponents()) forgetSizes(child);
    }

    private static void installResize(JFrame frame) {
        JRootPane root = frame.getRootPane();
        MouseAdapter resize = new MouseAdapter() {
            private int edges;
            private Point start;
            private Rectangle bounds;
            private int edgesAt(MouseEvent event) {
                int e = 0, w = root.getWidth(), h = root.getHeight();
                if (event.getX() < EDGE) e |= 1;
                if (event.getX() >= w - EDGE) e |= 2;
                if (event.getY() < EDGE) e |= 4;
                if (event.getY() >= h - EDGE) e |= 8;
                return e;
            }
            @Override public void mouseMoved(MouseEvent event) {
                int e = maximized(frame) ? 0 : edgesAt(event);
                int cursor = switch (e) {
                    case 1 -> Cursor.W_RESIZE_CURSOR; case 2 -> Cursor.E_RESIZE_CURSOR;
                    case 4 -> Cursor.N_RESIZE_CURSOR; case 8 -> Cursor.S_RESIZE_CURSOR;
                    case 5 -> Cursor.NW_RESIZE_CURSOR; case 6 -> Cursor.NE_RESIZE_CURSOR;
                    case 9 -> Cursor.SW_RESIZE_CURSOR; case 10 -> Cursor.SE_RESIZE_CURSOR;
                    default -> Cursor.DEFAULT_CURSOR;
                };
                root.setCursor(Cursor.getPredefinedCursor(cursor));
            }
            @Override public void mousePressed(MouseEvent event) {
                edges = maximized(frame) ? 0 : edgesAt(event);
                start = event.getLocationOnScreen();
                bounds = frame.getBounds();
                Glass.setLive(edges != 0);
            }
            @Override public void mouseDragged(MouseEvent event) {
                if (edges == 0 || start == null) return;
                Point now = event.getLocationOnScreen();
                int dx = now.x - start.x, dy = now.y - start.y;
                Rectangle next = new Rectangle(bounds);
                Dimension min = frame.getMinimumSize();
                if ((edges & 1) != 0) { next.x += dx; next.width -= dx; }
                if ((edges & 2) != 0) next.width += dx;
                if ((edges & 4) != 0) { next.y += dy; next.height -= dy; }
                if ((edges & 8) != 0) next.height += dy;
                if (next.width < min.width) { if ((edges & 1) != 0) next.x -= min.width - next.width; next.width = min.width; }
                if (next.height < min.height) { if ((edges & 4) != 0) next.y -= min.height - next.height; next.height = min.height; }
                frame.setBounds(next);
            }
            @Override public void mouseReleased(MouseEvent event) {
                if (edges != 0) {
                    Glass.setLive(false);
                    root.repaint();                    // once more at the final size, now kept for later frames
                }
                edges = 0;
            }
        };
        root.addMouseListener(resize);
        root.addMouseMotionListener(resize);
    }
}
