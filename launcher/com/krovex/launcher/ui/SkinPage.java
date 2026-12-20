package com.krovex.launcher.ui;

import com.krovex.launcher.model.MicrosoftAccount;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckField;
import com.krovex.launcher.ui.deck.DeckPage;
import com.krovex.launcher.ui.deck.DeckScroll;
import com.krovex.launcher.ui.deck.DeckText;
import com.krovex.launcher.ui.deck.PageHead;
import com.krovex.launcher.ui.deck.PillGroup;
import com.krovex.launcher.ui.screens.NativeFilePicker;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The Skins tab: your skins kept on this PC, a figure you can turn, and one button that puts the picked skin (or one of
 * your capes) on the Microsoft account. New skins come from a PNG (button or dropped on the page) or from a player's name.
 */
final class SkinPage extends JPanel implements DeckPage {
    private final Path home;
    private final Supplier<MicrosoftAccount> account;
    private final UnaryOperator<MicrosoftAccount> fresh;
    private final Consumer<MicrosoftAccount> changed;

    private final List<SkinService.Saved> saved;
    private final View view = new View();
    private final DeckText title = new DeckText("", Deck.sans(600, 17, -.02f), Deck.text());
    private final DeckText status = DeckText.wrap("", Deck.sans(400, 13), Deck.text2(), 4);
    private final PillGroup arms;
    private final DeckButton wear;
    private final JPanel grid = new JPanel(new Grid(150, 208, 14)), capes = new JPanel(new Grid(96, 150, 12));
    private final JPanel capeSection = new JPanel(new BorderLayout(0, 12));
    private final DeckField name = new DeckField("Player name", false).width(170);

    /** What the account wears (null until it is known). */
    private BufferedImage worn;
    private boolean wornSlim;
    private SkinService.Profile profile;
    /** The picked skin: a saved one, or the worn one ({@code picked} null). */
    private SkinService.Saved picked;
    /** Other arms picked for the worn skin (null = as it is worn). */
    private Boolean otherArms;
    private BufferedImage shownCape;
    private boolean busy;

    SkinPage(Path home, Supplier<MicrosoftAccount> account, UnaryOperator<MicrosoftAccount> fresh, Consumer<MicrosoftAccount> changed) {
        super(new BorderLayout());
        this.home = home;
        this.account = account;
        this.fresh = fresh;
        this.changed = changed;
        setOpaque(false);
        saved = SkinService.load(home);
        add(new PageHead("Wardrobe", "Skins", "dress up."), BorderLayout.NORTH);

        JPanel page = new JPanel(new BorderLayout(18, 0));
        page.setOpaque(false);
        page.setBorder(BorderFactory.createEmptyBorder(18, Deck.PAD, 8, Deck.PAD));
        add(page, BorderLayout.CENTER);

        // the figure
        DeckCard left = new DeckCard(new BorderLayout(0, 10)).pad(18).noTilt();
        left.setPreferredSize(new Dimension(320, 10));
        left.add(view, BorderLayout.CENTER);
        JPanel foot = column();
        arms = new PillGroup(36, key -> armsPicked("slim".equals(key)));
        arms.add("classic", "Wide arms", null, null);
        arms.add("slim", "Thin arms", null, null);
        wear = new DeckButton("Wear this skin", Deck.Look.PRIMARY, this::wear).icon("check").height(42).stretch();
        for (JComponent c : new JComponent[] {title, arms, wear, status}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            foot.add(c);
            if (c != status) foot.add(Box.createVerticalStrut(10));
        }
        left.add(foot, BorderLayout.SOUTH);
        page.add(left, BorderLayout.WEST);

        // the skins
        DeckScroll.Body body = new DeckScroll.Body(new BorderLayout());
        JPanel stack = column();
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tools.setOpaque(false);
        tools.setBorder(BorderFactory.createEmptyBorder(0, -8, 0, 0));        // FlowLayout's gap before the first button
        tools.add(new DeckButton("Add skin file", Deck.Look.NORMAL, this::pickFile).icon("folder").height(38));
        tools.add(name);
        tools.add(new DeckButton("Get their skin", Deck.Look.NORMAL, this::byName).icon("download").height(38));
        name.addActionListener(e -> byName());
        name.setToolTipText("Save a copy of the skin this player wears");
        grid.setOpaque(false);
        capes.setOpaque(false);
        capeSection.setOpaque(false);
        capeSection.add(new DeckText("YOUR CAPES", Deck.eyebrow(), Deck.muted()), BorderLayout.NORTH);
        capeSection.add(capes, BorderLayout.CENTER);
        capeSection.setVisible(false);
        JComponent label = new DeckText("YOUR SKINS", Deck.eyebrow(), Deck.muted());
        for (JComponent c : new JComponent[] {tools, label, grid, capeSection}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            stack.add(c);
            if (c != capeSection) stack.add(Box.createVerticalStrut(c == label ? 12 : 20));
        }
        body.add(stack, BorderLayout.NORTH);
        body.setBorder(BorderFactory.createEmptyBorder(4, 4, 18, 6));
        page.add(DeckScroll.of(body), BorderLayout.CENTER);

        setTransferHandler(new TransferHandler() {
            @Override public boolean canImport(TransferSupport s) { return s.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor); }
            @Override public boolean importData(TransferSupport s) {
                try {
                    if (s.getTransferable().getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor) instanceof List<?> files) {
                        List<File> list = new ArrayList<>();
                        for (Object f : files) if (f instanceof File file) list.add(file);
                        addFiles(list);
                    }
                    return true;
                } catch (java.awt.datatransfer.UnsupportedFlavorException | java.io.IOException e) { return false; }
            }
        });
        if (!saved.isEmpty()) picked = saved.getFirst();
        rebuild();
        loadAccount();
    }

    @Override public String footerHint() { return "Drop a skin picture here to add it. Drag the figure to turn it."; }

    private static JPanel column() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    // ------------------------------------------------------------------ the account

    private boolean microsoft() {
        MicrosoftAccount a = account.get();
        return a != null && !a.isOffline();
    }

    /** A login that works now; off the event thread. */
    private String token() throws SkinService.Problem {
        MicrosoftAccount a = account.get();
        if (a == null || a.isOffline()) throw new SkinService.Problem("This needs a Microsoft account.");
        try { return fresh.apply(a).minecraftAccessToken(); }
        catch (RuntimeException e) { throw new SkinService.Problem("Your session ran out. Remove the account and add it again."); }
    }

    private record Loaded(SkinService.Profile profile, BufferedImage skin) {}

    private void loadAccount() {
        if (!microsoft()) { update(); return; }
        String who = account.get().accountId();
        work(() -> {
            SkinService.Profile p = SkinService.profile(token());
            return new Loaded(p, SkinService.texture(p.skinUrl()));
        }, got -> { if (account.get() != null && who.equals(account.get().accountId())) show(got); }, "Reading your skin...", "");
    }

    private void show(Loaded got) {
        profile = got.profile;
        boolean first = worn == null && picked == null;
        if (SkinService.valid(got.skin)) { worn = got.skin; wornSlim = profile.slim(); }
        if (first || worn != null && picked != null && same(picked)) wearing();
        rebuild();
        rebuildCapes();
        MicrosoftAccount a = account.get();
        if (a != null && profile.skinUrl() != null && !profile.skinUrl().equals(a.skinUrl())) {
            a.setSkinUrl(profile.skinUrl());
            changed.accept(a);
        }
    }

    /** Puts the pick on the skin the account wears. */
    private void wearing() {
        picked = null;
        for (SkinService.Saved s : saved) if (same(s)) picked = s;
    }

    private boolean same(SkinService.Saved s) { return worn != null && s.slim == wornSlim && SkinService.hash(worn).equals(s.file.substring(0, 16)); }

    private void wear() {
        BufferedImage skin = skin();
        if (skin == null || busy) return;
        boolean slim = slim();
        work(() -> {
            SkinService.Profile p = SkinService.wear(token(), SkinService.png(skin), slim);
            return new Loaded(p, skin);
        }, got -> {
            // the skin that was worn stays in the list, so it is one click away
            if (worn != null && !SkinService.hash(worn).equals(SkinService.hash(skin))) keepWorn();
            worn = skin;
            wornSlim = slim;
            otherArms = null;
            show(got);
        }, "Putting it on...", "Done, you wear it now. In a game that is already open, rejoin the server or restart to see it.");
    }

    private void keepWorn() {
        String hash = SkinService.hash(worn);
        for (SkinService.Saved s : saved) if (s.file.startsWith(hash)) return;
        try {
            SkinService.Saved s = SkinService.add(home, saved, "My last skin", worn, wornSlim);
            saved.remove(s);
            saved.add(Math.min(1, saved.size()), s);
            SkinService.save(home, saved);
        } catch (SkinService.Problem ignored) { }
    }

    private void wearCape(SkinService.Cape cape) {
        if (busy) return;
        work(() -> SkinService.cape(token(), cape == null ? null : cape.id()), p -> {
            profile = p;
            rebuildCapes();
        }, cape == null ? "Taking the cape off..." : "Putting the cape on...", cape == null ? "Your cape is off." : "Your cape is on. Rejoin the server to see it.");
    }

    // ------------------------------------------------------------------ adding and removing

    private void pickFile() { addFiles(NativeFilePicker.open(SwingUtilities.getWindowAncestor(this), "Add a skin", true, "png")); }

    private void addFiles(List<File> files) {
        if (files == null || files.isEmpty()) return;
        String problem = null;
        for (File f : files) {
            try {
                BufferedImage skin = Files.isRegularFile(f.toPath()) && Files.size(f.toPath()) <= 1 << 18 ? SkinService.picture(Files.readAllBytes(f.toPath())) : null;
                if (!SkinService.valid(skin)) { problem = f.getName() + " is not a Minecraft skin (a PNG of 64 x 64)."; continue; }
                picked = SkinService.add(home, saved, f.getName().replaceFirst("(?i)\\.png$", ""), skin, SkinService.looksSlim(skin));
            } catch (java.io.IOException e) {
                problem = f.getName() + " could not be read.";
            } catch (SkinService.Problem e) {
                problem = e.getMessage();
            }
        }
        rebuild();
        say(problem == null ? "Added. Press Wear this skin to put it on." : problem, problem != null);
    }

    private void byName() {
        String who = name.getText().strip();
        if (who.isEmpty() || busy) return;
        work(() -> SkinService.byName(who), got -> {
            name.setText("");
            try { picked = SkinService.add(home, saved, got.name(), got.skin(), got.slim()); }
            catch (SkinService.Problem e) { say(e.getMessage(), true); }
            rebuild();
        }, "Looking up " + who + "...", "Saved a copy. Press Wear this skin to put it on.");
    }

    private void remove(SkinService.Saved s) {
        DeckAlert.confirm(this, "Remove skin?", "Remove " + s.name + " from your list? The skin you wear does not change.", "Remove", "Cancel", true, () -> {
            try { SkinService.remove(home, saved, s); } catch (SkinService.Problem e) { say(e.getMessage(), true); }
            if (picked == s) wearing();
            rebuild();
        });
    }

    private void armsPicked(boolean slim) {
        if (picked == null) {
            otherArms = worn == null || slim == wornSlim ? null : slim;
            update();
            return;
        }
        picked.slim = slim;
        try { SkinService.save(home, saved); } catch (SkinService.Problem e) { say(e.getMessage(), true); }
        rebuild();
    }

    // ------------------------------------------------------------------ what is on the page

    private BufferedImage skin() { return picked != null ? picked.skin : worn; }
    private boolean slim() { return picked != null ? picked.slim : otherArms != null ? otherArms : wornSlim; }

    private void rebuild() {
        grid.removeAll();
        boolean listed = false;
        for (SkinService.Saved s : saved) listed |= same(s);
        if (worn != null && !listed) grid.add(new Card("Worn now", worn, wornSlim, picked == null, true, () -> pick(null), null));
        for (SkinService.Saved s : saved) grid.add(new Card(s.name, s.skin, s.slim, picked == s, same(s), () -> pick(s), () -> remove(s)));
        if (grid.getComponentCount() == 0) {
            DeckText none = DeckText.wrap("No skins yet. Add a skin file, drop one here, or type a player's name.", Deck.sans(400, 14), Deck.muted(), 3);
            none.setPreferredSize(new Dimension(150, 120));
            grid.add(none);
        }
        grid.revalidate();
        grid.repaint();
        update();
    }

    private void pick(SkinService.Saved s) {
        picked = s;
        otherArms = null;
        say("", false);
        rebuild();
    }

    private void update() {
        BufferedImage skin = skin();
        view.show(skin, slim(), shownCape);
        title.setText(skin == null ? "No skin picked" : picked == null ? "Worn now" : picked.name);
        arms.select(slim() ? "slim" : "classic");
        boolean on = picked == null ? otherArms == null : same(picked);
        wear.setText(on && skin != null && worn != null ? "You wear this" : "Wear this skin");
        wear.setEnabled(!busy && microsoft() && skin != null && !on);
        if (!microsoft() && status.getText().isEmpty())
            say(account.get() == null ? "Add a Microsoft account in the top right to wear a skin." : "Offline accounts can't have a skin. Switch to a Microsoft account to wear one.", false);
        repaint();
    }

    private void rebuildCapes() {
        capes.removeAll();
        List<SkinService.Cape> own = profile == null ? List.of() : profile.capes();
        capeSection.setVisible(!own.isEmpty());
        if (own.isEmpty()) { shownCape = null; update(); return; }
        boolean none = own.stream().noneMatch(SkinService.Cape::active);
        capes.add(new CapeCard("No cape", null, none, () -> wearCape(null)));
        if (none) shownCape = null;
        for (SkinService.Cape c : own) {
            CapeCard card = new CapeCard(c.name(), null, c.active(), () -> wearCape(c));
            capes.add(card);
            new SwingWorker<BufferedImage, Void>() {
                @Override protected BufferedImage doInBackground() { return SkinService.texture(c.url()); }
                @Override protected void done() {
                    try {
                        card.cape = get();
                        card.repaint();
                        if (c.active() && profile != null && profile.capes().contains(c)) { shownCape = card.cape; update(); }
                    } catch (InterruptedException | java.util.concurrent.ExecutionException ignored) { }
                }
            }.execute();
        }
        capes.revalidate();
        capes.repaint();
        update();
    }

    private void say(String text, boolean problem) {
        status.setColour(problem ? Deck.warn() : Deck.text2());
        status.setText(text);
        status.revalidate();
    }

    /** Runs {@code job} away from the event thread, then {@code done} on it; a {@link SkinService.Problem} is shown as it is. */
    private <T> void work(Callable<T> job, Consumer<T> done, String during, String after) {
        busy = true;
        say(during, false);
        update();
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return job.call(); }
            @Override protected void done() {
                busy = false;
                try {
                    T got = get();
                    say(after, false);
                    done.accept(got);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException e) {
                    say(e.getCause() instanceof SkinService.Problem p ? p.getMessage() : "That did not work. Try again.", true);
                }
                update();
            }
        }.execute();
    }

    // ------------------------------------------------------------------ parts

    /** One skin: the figure, its name, and a small bin that shows while the mouse is on the card. */
    private static final class Card extends DeckCard {
        private final BufferedImage skin;
        private final boolean slim, worn;
        private BufferedImage still;
        private double stillAt;

        Card(String name, BufferedImage skin, boolean slim, boolean picked, boolean worn, Runnable pick, Runnable remove) {
            super(null);
            this.skin = skin;
            this.slim = slim;
            this.worn = worn;
            ring(picked);
            hoverable();
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(name);
            DeckText label = new DeckText(name, Deck.sans(500, 13), Deck.text());
            add(label);
            DeckButton bin = remove == null ? null : DeckButton.iconButton("trash", "Remove from your list", remove).height(28);
            if (bin != null) add(bin);
            setLayout(new LayoutManager() {
                public void addLayoutComponent(String n, Component c) {}
                public void removeLayoutComponent(Component c) {}
                public Dimension preferredLayoutSize(Container c) { return new Dimension(150, 208); }
                public Dimension minimumLayoutSize(Container c) { return preferredLayoutSize(c); }
                public void layoutContainer(Container c) {
                    label.setBounds(14, c.getHeight() - 34, c.getWidth() - 28, 20);
                    if (bin != null) bin.setBounds(c.getWidth() - 36, 8, 28, 28);
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) pick.run(); }
            });
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = Deck.aa(graphics);
            double scale = Math.max(1, g.getDeviceConfiguration() == null ? 1 : g.getDeviceConfiguration().getDefaultTransform().getScaleX());
            int w = getWidth() - 20, h = getHeight() - 54;
            if (still == null || stillAt != scale) {
                stillAt = scale;
                still = SkinModel.still(skin, slim, (int) Math.round(w * scale), (int) Math.round(h * scale), -.45);
            }
            g.drawImage(still, 10, 14, w, h, null);
            if (worn) {
                Deck.dot(g, 20, 20, 8, Deck.live());
                Deck.centredText(g, "On", Deck.mono(500, 12, 0), Deck.text2(), 29, 10, 20);
            }
            g.dispose();
        }
    }

    private static final class CapeCard extends DeckCard {
        BufferedImage cape;
        private final boolean none;

        CapeCard(String name, BufferedImage cape, boolean on, Runnable pick) {
            super(new BorderLayout());
            this.cape = cape;
            none = "No cape".equals(name);
            ring(on);
            hoverable();
            pad(0, 10, 10, 10);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(name);
            add(new DeckText(name, Deck.sans(500, 13), Deck.text()), BorderLayout.SOUTH);
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { if (!on && SwingUtilities.isLeftMouseButton(e)) pick.run(); }
            });
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = Deck.aa(graphics);
            int w = 60, h = 96, x = (getWidth() - w) / 2, y = 14;
            if (cape != null) {
                int k = cape.getWidth() / 64;
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(cape, x, y, x + w, y + h, k, k, 11 * k, 17 * k, null);
            } else {
                g.setColor(Deck.line2());
                g.draw(Deck.round(x + .5f, y + .5f, w - 1, h - 1, 8));
                if (none) com.krovex.launcher.ui.deck.DeckIcons.paint(g, "close", x + w / 2f - 10, y + h / 2f - 10, 20, Deck.muted(), 1.8f);
            }
            g.dispose();
        }
    }

    /** The big figure: turns by itself, or by dragging. */
    private static final class View extends JComponent {
        private SkinModel model;
        private BufferedImage skin, cape, big, frame;
        private boolean slim, held;
        private double yaw = -.5, speed = .45, walk;
        private int from;
        private long last = System.nanoTime();
        private final Timer turn = new FrameTimer(e -> {
            long now = System.nanoTime();
            if (now - last < 15_000_000) return;                    // about 60 a second is plenty
            double dt = Math.min(.1, (now - last) / 1e9);
            last = now;
            if (!held) { speed += (.45 - speed) * Math.min(1, dt * 1.6); yaw += speed * dt; }
            walk += dt;
            repaint();
        });

        View() {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext();
            MouseAdapter m = new MouseAdapter() {
                private long at;
                @Override public void mousePressed(MouseEvent e) { held = true; from = e.getX(); speed = 0; at = System.nanoTime(); }
                @Override public void mouseDragged(MouseEvent e) {
                    double d = (e.getX() - from) * .012;
                    long now = System.nanoTime();
                    speed = Math.clamp(d / Math.max(.004, (now - at) / 1e9), -9, 9);
                    at = now;
                    yaw += d;
                    from = e.getX();
                    repaint();
                }
                @Override public void mouseReleased(MouseEvent e) { held = false; if (System.nanoTime() - at > 120_000_000) speed = 0; }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        void show(BufferedImage skin, boolean slim, BufferedImage cape) {
            if (skin == this.skin && slim == this.slim && cape == this.cape) return;
            this.skin = skin; this.slim = slim; this.cape = cape;
            model = skin == null ? null : new SkinModel(skin, slim, cape);
            repaint();
        }

        @Override public void addNotify() { super.addNotify(); last = System.nanoTime(); turn.start(); }
        @Override public void removeNotify() { turn.stop(); super.removeNotify(); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            double size = Math.min((h - 30) / 35.5, w / 19.5);
            float sw = (float) size * 15, sh = (float) size * 3.4f, ground = h - 18;
            g.setPaint(new RadialGradientPaint(new java.awt.geom.Rectangle2D.Float((w - sw) / 2, ground - sh / 2, sw, sh), new float[] {0, 1},
                    new Color[] {new Color(0, 0, 0, 120), new Color(0, 0, 0, 0)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
            g.fill(new java.awt.geom.Ellipse2D.Float((w - sw) / 2, ground - sh / 2, sw, sh));
            if (model != null) {
                // drawn at twice the screen's pixels, then made exactly half: smooth edges, sharp skin pixels
                double k = Math.max(1, g.getTransform().getScaleX());
                int fw = (int) Math.ceil(w * k), fh = (int) Math.ceil(h * k);
                big = model.render(big, fw * 2, fh * 2, w * k, ground * k * 2, size * k * 2, yaw, .14, Math.sin(walk * 2.1) * .30);
                frame = SkinModel.smaller(big, 2, frame);
                g.drawImage(frame, java.awt.geom.AffineTransform.getScaleInstance(1 / k, 1 / k), null);
            }
            g.dispose();
        }
    }

    /** Equal cards in as many columns as fit; its height follows the width it has. */
    private record Grid(int cw, int ch, int gap) implements LayoutManager {
        public void addLayoutComponent(String n, Component c) {}
        public void removeLayoutComponent(Component c) {}
        public Dimension minimumLayoutSize(Container p) { return new Dimension(cw, 0); }
        private int columns(Container p) {
            int w = p.getWidth() > 0 ? p.getWidth() : p.getParent() != null && p.getParent().getWidth() > 0 ? p.getParent().getWidth() : 640;
            return Math.max(1, (w + gap) / (cw + gap));
        }
        public Dimension preferredLayoutSize(Container p) {
            int rows = (p.getComponentCount() + columns(p) - 1) / columns(p);
            return new Dimension(cw, Math.max(0, rows * (ch + gap) - gap));
        }
        public void layoutContainer(Container p) {
            int n = columns(p), w = Math.min(cw * 5 / 4, (p.getWidth() + gap) / n - gap);
            for (int i = 0; i < p.getComponentCount(); i++) p.getComponent(i).setBounds(i % n * (w + gap), i / n * (ch + gap), p.getComponentCount() == 1 && p.getComponent(0) instanceof DeckText ? p.getWidth() : w, ch);
            if (p.getHeight() != preferredLayoutSize(p).height) SwingUtilities.invokeLater(p::revalidate);
        }
    }
}
