package com.krovex.launcher.ui;

import com.krovex.launcher.ui.deck.*;

import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/**
 * The deck panel that fills the launcher window under the title bar (design/launcher-deck): header (K logo,
 * "Krovex Launcher" + BETA, centred tabs Home / Instances / Explore / Settings, search box, New instance), the page area
 * ({@link #center()}) and the footer line. MainWindow puts pages into {@link #center()}.
 */
public final class DeckShell extends JPanel {
    /** Outer margins of the panel inside the window (left / right / bottom 14, top 2 under the title bar). */
    static final int SIDE = 14, TOP = 2, BOTTOM = 14;
    static final int HEADER = 76;

    private final PillGroup tabs;
    private final DeckField search = new DeckField("Search instances", true);
    private final DeckButton create;
    private final DeckFooter footer;
    private final JPanel center;
    private final Header header;
    private boolean tools = true;

    DeckShell(JPanel center, String version, Consumer<String> onTab, Runnable onNew, Consumer<String> onSearch) {
        super(null);
        setOpaque(false);
        this.center = center;
        center.setOpaque(false);
        tabs = new PillGroup(42, onTab);
        tabs.add("home", "Home", "home", null);
        tabs.add("instances", "Instances", "grid", null);
        tabs.add("explore", "Explore", "compass", null);
        tabs.add("skins", "Skins", "user", null);
        tabs.add("settings", "Settings", "gear", null);
        tabs.getAccessibleContext().setAccessibleName("Pages");
        create = new DeckButton("New instance", Deck.Look.PRIMARY, onNew).icon("plus").height(38).fontSize(13.5f);
        create.setToolTipText("Create an instance");
        search.onChange(() -> {
            String text = search.getText();
            if (!text.isEmpty()) SwingUtilities.invokeLater(() -> {
                String now = search.getText();
                if (now.isEmpty()) return;
                search.setText("");
                onSearch.accept(now);
            });
        });
        search.setToolTipText("Search your instances");
        header = new Header();
        footer = new DeckFooter(version);
        add(header);
        add(center);
        add(footer);
    }

    JPanel center() { return center; }

    void selectTab(String key) { tabs.select(key); }

    /** Shows or hides the header search box and New instance button (the Instances tab has its own). */
    void setTools(boolean show) {
        if (tools == show) return;
        tools = show;
        search.setVisible(show);
        create.setVisible(show);
        header.revalidate();
        header.repaint();
    }

    public void setHint(String hint) { footer.setHint(hint); }

    @Override public void doLayout() {
        int x = SIDE, y = TOP, w = getWidth() - SIDE * 2, h = getHeight() - TOP - BOTTOM;
        header.setBounds(x, y, w, HEADER);
        footer.setBounds(x, y + h - 54, w, 54);
        center.setBounds(x, y + HEADER, w, Math.max(0, h - HEADER - 54));
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Deck.aa(graphics);
        Deck.panel(g, SIDE, TOP, getWidth() - SIDE * 2, getHeight() - TOP - BOTTOM, 24);
        g.dispose();
    }

    /** Brand left, tabs centred, search + New instance right; tabs lose their icons and the search box narrows when tight. */
    private final class Header extends JPanel {
        private final JComponent brand = new Brand();

        Header() {
            super(null);
            setOpaque(false);
            add(brand);
            add(tabs);
            add(search);
            add(create);
        }

        @Override public void doLayout() {
            int w = getWidth(), top = 16, h = 44, pad = Deck.PAD;
            Brand b = (Brand) brand;
            b.full = true;
            tabs.setCompact(false);
            int searchW = 210;
            int rightW = tools ? create.getPreferredSize().width + 10 + searchW : 0;
            int tabsW = tabs.getPreferredSize().width;
            int brandW = b.getPreferredSize().width;
            int room = w - pad * 2 - brandW - rightW - 32;
            if (tabsW > room) { tabs.setCompact(true); tabsW = tabs.getPreferredSize().width; }
            if (tools && tabsW > w - pad * 2 - brandW - rightW - 32) {
                searchW = Math.max(130, searchW - (tabsW - (w - pad * 2 - brandW - rightW - 32)));
                rightW = create.getPreferredSize().width + 10 + searchW;
            }
            if (tabsW > w - pad * 2 - brandW - rightW - 32) {
                b.full = false;
                brandW = b.getPreferredSize().width;
            }
            brand.setBounds(pad, top, brandW, h);
            int x = w - pad;
            if (tools) {
                int cw = create.getPreferredSize().width;
                create.setBounds(x - cw, top + 3, cw, 38);
                x -= cw + 10;
                search.setBounds(x - searchW, top + 3, searchW, 38);
                x -= searchW;
            }
            int left = pad + brandW + 16, right = x - 16;
            int tx = (w - tabsW) / 2;                         // centred on the panel when it fits, else between
            if (tx < left) tx = left;
            if (tx + tabsW > right) tx = Math.max(left, right - tabsW);
            tabs.setBounds(tx, top + 1, tabsW, 42);
        }
    }

    /** The K logo, "Krovex Launcher" and the BETA tag (only the K and "Krovex" when narrow). */
    private static final class Brand extends DeckComponent {
        boolean full = true;

        Brand() {
            getAccessibleContext().setAccessibleName("Krovex Launcher, beta");
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics a = getFontMetrics(Deck.sans(600, 15.5f, -.02f)), b = getFontMetrics(Deck.sans(400, 15.5f, -.02f));
            int w = 30 + 10 + a.stringWidth("Krovex");
            if (full) w += 5 + b.stringWidth("Launcher") + 10 + tagWidth();
            return new Dimension(w + 6, 44);
        }

        private int tagWidth() { return getFontMetrics(Deck.mono(500, 10, .14f)).stringWidth("BETA") + 22; }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int h = getHeight();
            DeckIcons.logo(g, 0, (h - 28) / 2f, 28, false);
            float x = 40;
            Font a = Deck.sans(600, 15.5f, -.02f), b = Deck.sans(400, 15.5f, -.02f);
            Deck.centredText(g, "Krovex", a, Color.WHITE, x, 0, h);
            x += g.getFontMetrics(a).stringWidth("Krovex");
            if (full) {
                x += 5;
                Deck.centredText(g, "Launcher", b, Deck.muted(), x, 0, h);
                x += g.getFontMetrics(b).stringWidth("Launcher") + 10;
                float tw = tagWidth(), th = 21, ty = (h - th) / 2f;
                g.setColor(Deck.c(0x26A78BFA));
                g.fill(Deck.round(x, ty, tw, th, th / 2));
                g.setColor(Deck.c(0x8CC4B5FD));
                g.draw(Deck.round(x + .5f, ty + .5f, tw - 1, th - 1, th / 2 - .5f));
                Deck.centredText(g, "BETA", Deck.mono(500, 10, .14f), Deck.c(0xFFE4DAFF), x + 11, ty, th);
            }
            g.dispose();
        }
    }
}
