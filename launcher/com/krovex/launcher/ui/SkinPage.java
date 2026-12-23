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
 * Under them the Krovex capes, wings, hats and pets: those need no account, the game reads them from {@link Cosmetics}.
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
    private final JPanel skinSection, capeSection;
    private final DeckField name = new DeckField("Player name", false).width(170);
    /** Outfits: a saved skin + arms + one of your capes, worn together in one click. */
    private final List<SkinService.Outfit> outfits;
    private final JPanel outfitGrid = new JPanel(new Grid(150, 208, 14));
    private final JPanel outfitSection;
    private final DeckButton saveOutfit;
    /** Cape pictures by cape id, filled in as they arrive. */
    private final java.util.Map<String, BufferedImage> capePics = new java.util.HashMap<>();

    /** The Krovex cosmetics: their cards by "cape:purple", "wings:angel", "hat:", ... (nothing after the colon = None). */
    private final Cosmetics cosmetics;
    private final java.util.Map<String, CapeCard> cards = new java.util.LinkedHashMap<>();
    private final JPanel krovexSection, wingSection, hatSection, petSection;
    private final DeckText capeNote = new DeckText("", Deck.sans(400, 13), Deck.text2());
    private final JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    private final PillGroup filter;
    private final JScrollPane scroll;

    /** What the account wears (null until it is known). */
    private BufferedImage worn;
    private boolean wornSlim;
    private SkinService.Profile profile;
    /** The picked skin: a saved one, or the worn one ({@code picked} null). */
    private SkinService.Saved picked;
    /** Other arms picked for the worn skin (null = as it is worn). */
    private Boolean otherArms;
    private boolean busy;

    SkinPage(Path home, Supplier<MicrosoftAccount> account, UnaryOperator<MicrosoftAccount> fresh, Consumer<MicrosoftAccount> changed) {
        super(new BorderLayout());
        this.home = home;
        this.account = account;
        this.fresh = fresh;
        this.changed = changed;
        setOpaque(false);
        read = SkinService.written(home);
        saved = SkinService.load(home);
        outfits = SkinService.loadOutfits(home);
        cosmetics = new Cosmetics(home);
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
        saveOutfit = new DeckButton("Save as outfit", Deck.Look.NORMAL, this::saveOutfit).icon("star").height(38).stretch();
        saveOutfit.setToolTipText("Keeps this skin, its arms, your cape, wings, hat and pet together, to switch to in one click");
        for (JComponent c : new JComponent[] {title, arms, wear, saveOutfit, status}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            foot.add(c);
            if (c != status) foot.add(Box.createVerticalStrut(10));
        }
        left.add(foot, BorderLayout.SOUTH);
        page.add(left, BorderLayout.WEST);

        // the skins
        DeckScroll.Body body = new DeckScroll.Body(new BorderLayout());
        JPanel stack = column();
        tools.setOpaque(false);
        tools.setBorder(BorderFactory.createEmptyBorder(0, -8, 20, 0));       // FlowLayout's gap before the first button
        tools.add(new DeckButton("Add skin file", Deck.Look.NORMAL, this::pickFile).icon("folder").height(38));
        tools.add(name);
        tools.add(new DeckButton("Copy their skin", Deck.Look.NORMAL, () -> byName(false)).icon("download").height(38));
        DeckButton copyWear = new DeckButton("Copy and wear", Deck.Look.NORMAL, () -> byName(true)).icon("check").height(38);
        copyWear.setToolTipText("Copies this player's skin and puts it on your account straight away");
        tools.add(copyWear);
        name.addActionListener(e -> byName(false));
        name.setToolTipText("Type any player's name to copy the skin they wear");
        grid.setOpaque(false);
        capes.setOpaque(false);
        outfitGrid.setOpaque(false);
        outfitSection = section("YOUR OUTFITS", null, outfitGrid);
        skinSection = section("YOUR SKINS", null, grid);
        capeSection = section("MINECRAFT CAPES", capeNote, capes);
        krovexSection = section("KROVEX CAPES", new DeckText("The game shows your pick within seconds, or at its next start.", Deck.sans(400, 13), Deck.text2()),
                cosmetics("cape", OutfitArt.CAPE_KEYS, Cosmetics.CAPE_NAMES, true));
        wingSection = section("WINGS", null, cosmetics("wings", OutfitArt.WING_KEYS, Cosmetics.WING_NAMES, true));
        hatSection = section("HATS", null, cosmetics("hat", OutfitArt.HAT_KEYS, Cosmetics.HAT_NAMES, false));
        petSection = section("PETS", null, cosmetics("pet", OutfitArt.PET_KEYS, Cosmetics.PET_NAMES, false));
        for (JComponent c : new JComponent[] {tools, outfitSection, skinSection, capeSection, krovexSection, wingSection, hatSection, petSection}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            stack.add(c);
        }
        body.add(stack, BorderLayout.NORTH);
        body.setBorder(BorderFactory.createEmptyBorder(4, 4, 18, 6));
        scroll = DeckScroll.of(body);
        filter = new PillGroup(38, key -> { sort(); scroll.getVerticalScrollBar().setValue(0); });
        String[][] kinds = {{"all", "All"}, {"skins", "Skins"}, {"minecraft", "Minecraft capes"}, {"krovex", "Krovex capes"}, {"wings", "Wings"}, {"hats", "Hats"}, {"pets", "Pets"}};
        List<DeckButton> pills = new ArrayList<>();
        for (String[] k : kinds) pills.add(filter.add(k[0], k[1], null, null));
        filter.select("all");
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)), right = new JPanel(new BorderLayout(0, 12));
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
        bar.add(filter);
        bar.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {      // closer together in a narrow window
                for (DeckButton b : pills) b.padX(bar.getWidth() < 610 ? 9 : 14);
                bar.revalidate();
            }
        });
        right.setOpaque(false);
        right.add(bar, BorderLayout.NORTH);
        right.add(scroll, BorderLayout.CENTER);
        page.add(right, BorderLayout.CENTER);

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
        rebuildCapes();
        markWorn();
        LauncherFriends.Outfit o = cosmetics.look().outfit();
        if (o.cape() != null || o.wings() != null) view.face(true);
        loadAccount();
    }

    /** A heading with cards under it; {@code note} = a line under the heading (null = none). */
    private static JPanel section(String heading, DeckText note, JComponent cards) {
        JPanel p = new JPanel(new BorderLayout(0, 12)), top = column();
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(0, 0, 20, 0));
        top.add(new DeckText(heading, Deck.eyebrow(), Deck.muted()));
        if (note != null) {
            note.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
            top.add(note);
        }
        for (Component c : top.getComponents()) ((JComponent) c).setAlignmentX(LEFT_ALIGNMENT);
        p.add(top, BorderLayout.NORTH);
        p.add(cards, BorderLayout.CENTER);
        return p;
    }

    /** Shows only the kinds picked at the top. */
    private void sort() {
        String f = filter.selected();
        boolean all = "all".equals(f), skins = all || "skins".equals(f);
        tools.setVisible(skins);
        skinSection.setVisible(skins);
        outfitSection.setVisible(skins && outfitGrid.getComponentCount() > 0);
        capeSection.setVisible("minecraft".equals(f) || all && profile != null && !profile.capes().isEmpty());
        krovexSection.setVisible(all || "krovex".equals(f));
        wingSection.setVisible(all || "wings".equals(f));
        hatSection.setVisible(all || "hats".equals(f));
        petSection.setVisible(all || "pets".equals(f));
    }

    // ------------------------------------------------------------------ Krovex capes, wings, hats and pets

    /** The cards of one kind: None, every one there is, and "Your sky" for capes and wings. */
    private JPanel cosmetics(String kind, String[] keys, String[] names, boolean sky) {
        JPanel p = new JPanel(new Grid(96, 150, 12));
        p.setOpaque(false);
        boolean cape = "cape".equals(kind);
        if (cape) add(p, kind, "", "None");
        for (int i = 0; i < keys.length; i++) add(p, kind, i == 0 && !cape ? "" : keys[i], names[i]);
        if (sky) add(p, kind, "sky", "Your sky");
        return p;
    }

    private void add(JPanel to, String kind, String key, String name) {
        CapeCard card = new CapeCard(name, key.isEmpty(), () -> wearKrovex(kind, key, name));
        cards.put(kind + ":" + key, card);
        to.add(card);
    }

    private void wearKrovex(String kind, String key, String name) {
        boolean off = key.isEmpty();
        String k = off ? null : key;
        try {
            cosmetics.wear(l -> switch (kind) {
                case "cape" -> l.cape("custom".equals(k) ? Cosmetics.custom(cosmetics.colour()) : "sky".equals(k) ? "sky-" + l.sky() : k);
                case "wings" -> l.wings(k);
                case "hat" -> l.hat(k);
                default -> l.pet(k);
            });
        } catch (SkinService.Problem e) {
            say(e.getMessage(), true);
            return;
        }
        String part = "cape".equals(kind) ? "Krovex cape" : kind, are = "wings".equals(kind) ? "are" : "is";
        say(off ? "Your " + part + " " + are + " off." : name + " (" + part + ") " + are + " on. The game shows it within seconds, or at its next start.", false);
        markWorn();
        rebuild();
        view.face("cape".equals(kind) || "wings".equals(kind));
    }

    /** Marks the cards of what is worn, and says when it covers the Minecraft cape. */
    private void markWorn() {
        Cosmetics.Look l = cosmetics.look();
        String cape = l.cape() == null ? "" : l.cape().startsWith("custom-") ? "custom" : SkyArt.of(l.cape()) >= 0 ? "sky" : l.cape();
        java.util.Set<String> on = java.util.Set.of("cape:" + cape, "wings:" + (l.wings() == null ? "" : l.wings()),
                "hat:" + (l.hat() == null ? "" : l.hat()), "pet:" + (l.pet() == null ? "" : l.pet()));
        String skyCape = SkyArt.of(l.cape()) >= 0 ? l.cape() : "sky-" + l.sky(), custom = Cosmetics.custom(cosmetics.colour());
        cards.forEach((id, card) -> {
            card.ring(on.contains(id));
            String kind = id.substring(0, id.indexOf(':')), key = id.substring(kind.length() + 1);
            if (key.isEmpty()) return;
            boolean sky = "sky".equals(key);
            String real = "cape".equals(kind) ? sky ? skyCape : "custom".equals(key) ? custom : key : sky ? "sky-" + l.sky() : key;
            if (real.equals(card.key)) return;
            card.key = real;
            if (sky) card.setToolTipText("Your sky: " + SkyArt.name(SkyArt.of(real)) + " (pick another sky in the game)");
            card.cape = null;
            card.item = null;
            if ("cape".equals(kind)) card.cape = Cosmetics.cape(real);
            else card.paint = (w, h) -> Cosmetics.item(new LauncherFriends.Outfit(null, "wings".equals(kind) ? real : null, "hat".equals(kind) ? real : null, "pet".equals(kind) ? real : null, null), w, h);
            card.repaint();
        });
        boolean own = activeCape() != null;
        capeNote.setText(own && l.cape() != null ? "Your Krovex cape covers your Minecraft cape." : own && l.wings() != null ? "Your wings cover your Minecraft cape." : "");
        capeNote.setVisible(!capeNote.getText().isEmpty());
    }

    // ------------------------------------------------------------------ the game writes the same lists

    private long read;
    private java.awt.Window window;
    private final java.awt.event.WindowAdapter back = new java.awt.event.WindowAdapter() {
        @Override public void windowGainedFocus(java.awt.event.WindowEvent e) {
            boolean skins = reread(), krovex = cosmetics.reread();
            if (krovex) markWorn();
            if (skins || krovex) rebuild();
        }
    };

    @Override public void addNotify() {
        super.addNotify();
        window = SwingUtilities.getWindowAncestor(this);
        if (window != null) window.addWindowFocusListener(back);
    }

    @Override public void removeNotify() {
        if (window != null) window.removeWindowFocusListener(back);
        window = null;
        super.removeNotify();
    }

    /** What the game's Wardrobe saved since the last look; called before every change, so nothing of it is written over. */
    private boolean reread() {
        long now = SkinService.written(home);
        if (now == read) return false;
        read = now;
        List<SkinService.Saved> skins = SkinService.read(home);
        if (skins != null) {
            skins.replaceAll(n -> {
                SkinService.Saved had = savedFile(n.file);
                if (had == null) return n;
                had.name = n.name;
                had.slim = n.slim;
                return had;
            });
            saved.clear();
            saved.addAll(skins);
            if (picked != null && !saved.contains(picked)) wearing();
        }
        List<SkinService.Outfit> looks = SkinService.readOutfits(home);
        if (looks != null) {
            outfits.clear();
            outfits.addAll(looks);
        }
        if (skins == null || looks == null && Files.exists(home.resolve("skins").resolve("outfits.json"))) read = 0;      // not readable just now: look again next time
        return true;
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
        catch (RuntimeException e) {
            String why = e.getMessage() == null ? "" : e.getMessage().strip();
            // the real reason; only a missing or refused login needs the account added again
            boolean again = why.contains("No stored session") || why.contains("invalid_grant") || why.contains("was removed");
            throw new SkinService.Problem(why.isEmpty() ? "Couldn't refresh your sign-in. Check your internet and try again."
                    : again ? "Microsoft wants you to sign in again: remove this account and add it again. (" + why + ")"
                    : "Couldn't refresh your sign-in: " + why);
        }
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
        reread();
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
        if (java.util.Objects.equals(cape, activeCape())) {           // already on the account: only what covers it goes
            if (cape != null) uncover();
            view.face(true);
            return;
        }
        work(() -> SkinService.cape(token(), cape == null ? null : cape.id()), p -> {
            profile = p;
            if (cape != null) uncover();
            rebuildCapes();
            rebuild();
            view.face(true);
        }, cape == null ? "Taking the cape off..." : "Putting the cape on...", cape == null ? "Your Minecraft cape is off." : "Your cape is on. Rejoin the server to see it.");
    }

    /** A Krovex cape would hide the Minecraft cape just picked, so it comes off. */
    private void uncover() {
        cosmetics.reread();
        if (cosmetics.look().cape() != null) {
            try {
                cosmetics.wear(l -> l.cape(null));
                say("Your Minecraft cape is on and the Krovex cape is off.", false);
            } catch (SkinService.Problem e) { say(e.getMessage(), true); }
        }
        if (cosmetics.look().wings() != null) say("Your Minecraft cape is on, but wings cover it. Pick None under Wings to see it.", false);
        markWorn();
        rebuild();
    }

    // ------------------------------------------------------------------ adding and removing

    private void pickFile() { addFiles(NativeFilePicker.open(SwingUtilities.getWindowAncestor(this), "Add a skin", true, "png")); }

    private void addFiles(List<File> files) {
        if (files == null || files.isEmpty()) return;
        reread();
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

    private void byName(boolean andWear) {
        String who = name.getText().strip();
        if (who.isEmpty() || busy) return;
        if (andWear && !microsoft()) { say("Wearing a skin needs a Microsoft account. Copy their skin keeps it on this PC.", true); return; }
        work(() -> SkinService.byName(who), got -> {
            name.setText("");
            reread();
            try { picked = SkinService.add(home, saved, got.name(), got.skin(), got.slim()); }
            catch (SkinService.Problem e) { say(e.getMessage(), true); }
            otherArms = null;
            rebuild();
            if (andWear) SwingUtilities.invokeLater(this::wear);
        }, "Looking up " + who + "...", andWear ? "Copied. Putting it on..." : "Saved a copy. Press Wear this skin to put it on.");
    }

    /** Picks a saved skin and puts it on straight away (the quick Wear on a card). */
    private void wearNow(SkinService.Saved s) {
        if (busy) return;
        pick(s);
        wear();
    }

    // ------------------------------------------------------------------ outfits

    private SkinService.Cape activeCape() {
        if (profile == null) return null;
        for (SkinService.Cape c : profile.capes()) if (c.active()) return c;
        return null;
    }

    private SkinService.Saved savedFile(String file) {
        for (SkinService.Saved s : saved) if (s.file.equals(file)) return s;
        return null;
    }

    /** The picked skin (kept in the list first if it is only worn), its arms, the cape and the Krovex cosmetics worn now, as one outfit. */
    private void saveOutfit() {
        reread();
        if (cosmetics.reread()) markWorn();
        BufferedImage skin = skin();
        if (skin == null) return;
        Cosmetics.Look look = cosmetics.look();
        try {
            SkinService.Saved s = picked;
            if (s == null) {
                String hash = SkinService.hash(skin);
                for (SkinService.Saved a : saved) if (a.file.startsWith(hash)) s = a;
                if (s == null) s = SkinService.add(home, saved, "My skin", skin, slim());
            }
            SkinService.Cape cape = activeCape();
            boolean slim = slim();
            for (SkinService.Outfit o : outfits)
                if (o.skinFile().equals(s.file) && o.slim() == slim && java.util.Objects.equals(o.capeId(), cape == null ? null : cape.id())
                        && o.krovex() != null && o.krovex().outfit().equals(look.outfit())) {
                    say("You already have this outfit.", false);
                    return;
                }
            String name = s.name + (look.cape() != null ? " + " + Cosmetics.capeName(look.cape()) : cape != null ? " + " + cape.name() : "");
            outfits.add(0, new SkinService.Outfit(name, s.file, slim, cape == null ? null : cape.id(), cape == null ? null : cape.name(), look));
            SkinService.saveOutfits(home, outfits);
            say("Saved as an outfit" + (cape == null && look.cape() == null && microsoft() ? " (no cape: you wear none right now)" : "") + ". Click it to switch to it.", false);
        } catch (SkinService.Problem e) {
            say(e.getMessage(), true);
        }
        rebuild();
    }

    private boolean outfitOn(SkinService.Outfit o) {
        SkinService.Saved s = savedFile(o.skinFile());
        SkinService.Cape cape = activeCape();
        return s != null && same(s) && o.slim() == wornSlim && profile != null
                && java.util.Objects.equals(o.capeId(), cape == null ? null : cape.id())
                && (o.krovex() == null || o.krovex().outfit().equals(cosmetics.look().outfit()));
    }

    /** The outfit's Krovex cosmetics; one saved before they were kept changes none. */
    private void dress(SkinService.Outfit o) {
        if (o.krovex() == null) return;
        try { cosmetics.wear(l -> o.krovex()); } catch (SkinService.Problem e) { say(e.getMessage(), true); }
        markWorn();
    }

    /** Skin, arms, cape and Krovex cosmetics in one go; only what differs is changed. */
    private void wearOutfit(SkinService.Outfit o) {
        SkinService.Saved s = savedFile(o.skinFile());
        if (s == null || busy) return;
        if (!microsoft()) {
            dress(o);
            picked = s;
            rebuild();
            if (o.krovex() == null) say("Wearing an outfit needs a Microsoft account.", true);
            else say("Its Krovex cosmetics are on. Wearing its skin needs a Microsoft account.", false);
            return;
        }
        boolean capeOwned = o.capeId() == null || profile != null && profile.capes().stream().anyMatch(c -> c.id().equals(o.capeId()));
        boolean skinSame = same(s) && o.slim() == wornSlim;
        SkinService.Cape now = activeCape();
        boolean capeSame = !capeOwned || java.util.Objects.equals(o.capeId(), now == null ? null : now.id());
        work(() -> {
            SkinService.Profile p = profile;
            if (!skinSame) p = SkinService.wear(token(), SkinService.png(s.skin), o.slim());
            if (!capeSame) p = SkinService.cape(token(), o.capeId());
            return p;
        }, p -> {
            if (!skinSame && worn != null && !SkinService.hash(worn).equals(SkinService.hash(s.skin))) keepWorn();
            if (!skinSame) { worn = s.skin; wornSlim = o.slim(); }
            otherArms = null;
            picked = s;
            if (p != null) profile = p;
            dress(o);
            rebuild();
            rebuildCapes();
        }, "Switching to " + o.name() + "...", capeOwned
                ? "You wear " + o.name() + " now. In a game that is already open, rejoin the server or restart to see it."
                : "Skin on. This account doesn't own that outfit's cape, so the cape stayed as it was.");
    }

    private void removeOutfit(SkinService.Outfit o) {
        reread();
        outfits.remove(o);
        try { SkinService.saveOutfits(home, outfits); } catch (SkinService.Problem e) { say(e.getMessage(), true); }
        rebuild();
    }

    private void remove(SkinService.Saved s) {
        long using = outfits.stream().filter(o -> o.skinFile().equals(s.file)).count();
        String also = using == 0 ? "" : using == 1 ? " The outfit with this skin goes too." : " The " + using + " outfits with this skin go too.";
        DeckAlert.confirm(this, "Remove skin?", "Remove " + s.name + " from your list? The skin you wear does not change." + also, "Remove", "Cancel", true, () -> {
            reread();
            try {
                SkinService.remove(home, saved, s);
                if (outfits.removeIf(o -> o.skinFile().equals(s.file))) SkinService.saveOutfits(home, outfits);
            } catch (SkinService.Problem e) { say(e.getMessage(), true); }
            if (picked == s) wearing();
            rebuild();
        });
    }

    private void armsPicked(boolean slim) {
        reread();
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
        if (worn != null && !listed) grid.add(new Card("Worn now", worn, wornSlim, null, null, picked == null, true, () -> pick(null), null, null));
        for (SkinService.Saved s : saved)
            grid.add(new Card(s.name, s.skin, s.slim, null, null, picked == s, same(s), () -> pick(s), () -> remove(s),
                    microsoft() && !same(s) ? () -> wearNow(s) : null));
        outfitGrid.removeAll();
        for (SkinService.Outfit o : outfits) {
            SkinService.Saved s = savedFile(o.skinFile());
            if (s == null) continue;
            boolean on = outfitOn(o);
            outfitGrid.add(new Card(o.name(), s.skin, o.slim(), o.capeId() == null ? null : capePics.get(o.capeId()),
                    o.krovex() == null ? null : o.krovex().outfit(), false, on,
                    () -> { if (!on) wearOutfit(o); }, () -> removeOutfit(o), null));
        }
        sort();
        outfitGrid.revalidate();
        outfitGrid.repaint();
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
        SkinService.Cape cape = activeCape();
        view.show(skin, slim(), cape == null ? null : capePics.get(cape.id()), cosmetics.look().outfit());
        title.setText(skin == null ? "No skin picked" : picked == null ? "Worn now" : picked.name);
        arms.select(slim() ? "slim" : "classic");
        boolean on = picked == null ? otherArms == null : same(picked);
        wear.setText(on && skin != null && worn != null ? "You wear this" : "Wear this skin");
        wear.setEnabled(!busy && microsoft() && skin != null && !on);
        saveOutfit.setEnabled(!busy && skin != null);
        if (!microsoft() && status.getText().isEmpty())
            say(account.get() == null ? "Add a Microsoft account in the top right to wear a skin." : "Offline accounts can't have a skin. Switch to a Microsoft account to wear one.", false);
        repaint();
    }

    private void rebuildCapes() {
        capes.removeAll();
        List<SkinService.Cape> own = profile == null ? List.of() : profile.capes();
        sort();
        markWorn();
        if (own.isEmpty()) {
            capes.add(new DeckText(!microsoft() ? "Minecraft capes need a Microsoft account." : profile == null ? "Your capes are not loaded yet." : "This account has no Minecraft capes.",
                    Deck.sans(400, 14), Deck.muted()));
            capes.revalidate();
            update();
            return;
        }
        CapeCard no = new CapeCard("No cape", true, () -> wearCape(null));
        no.ring(own.stream().noneMatch(SkinService.Cape::active));
        capes.add(no);
        for (SkinService.Cape c : own) {
            CapeCard card = new CapeCard(c.name(), false, () -> wearCape(c));
            card.ring(c.active());
            capes.add(card);
            card.cape = capePics.get(c.id());
            if (card.cape != null) continue;                       // seen before: no waiting
            new SwingWorker<BufferedImage, Void>() {
                @Override protected BufferedImage doInBackground() throws InterruptedException {
                    BufferedImage got = SkinService.texture(c.url());
                    if (got == null) { Thread.sleep(1500); got = SkinService.texture(c.url()); }      // one failed download would leave the back empty
                    return got;
                }
                @Override protected void done() {
                    try {
                        card.cape = get();
                        card.repaint();
                        if (card.cape == null) return;
                        if (capePics.put(c.id(), card.cape) == null && outfits.stream().anyMatch(o -> c.id().equals(o.capeId()))) rebuild();
                        if (c.equals(activeCape())) {
                            update();
                            if (cosmetics.look().cape() == null && cosmetics.look().wings() == null) view.face(true);
                        }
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
        private final BufferedImage skin, cape;
        private final LauncherFriends.Outfit krovex;
        private final boolean slim, worn;
        private BufferedImage still;
        private double stillAt;

        /** {@code cape} (Minecraft) and {@code krovex} null = none; {@code wearNow} null = no quick Wear button. */
        Card(String name, BufferedImage skin, boolean slim, BufferedImage cape, LauncherFriends.Outfit krovex, boolean picked, boolean worn, Runnable pick,
             Runnable remove, Runnable wearNow) {
            super(null);
            this.skin = skin;
            this.cape = cape;
            this.krovex = krovex;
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
            DeckButton quick = wearNow == null ? null : DeckButton.iconButton("check", "Wear it now", wearNow).height(28);
            if (quick != null) add(quick);
            setLayout(new LayoutManager() {
                public void addLayoutComponent(String n, Component c) {}
                public void removeLayoutComponent(Component c) {}
                public Dimension preferredLayoutSize(Container c) { return new Dimension(150, 208); }
                public Dimension minimumLayoutSize(Container c) { return preferredLayoutSize(c); }
                public void layoutContainer(Container c) {
                    label.setBounds(14, c.getHeight() - 34, c.getWidth() - 28, 20);
                    if (bin != null) bin.setBounds(c.getWidth() - 36, 8, 28, 28);
                    if (quick != null) quick.setBounds(8, 8, 28, 28);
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
                SkinModel model = new SkinModel(skin, slim, null);
                FriendFigure.dress(model, krovex, cape, .4);
                boolean back = cape != null || krovex != null && (krovex.cape() != null || krovex.wings() != null);
                still = SkinModel.still(model, (int) Math.round(w * scale), (int) Math.round(h * scale), back ? 2.6 : -.45,
                        krovex != null && krovex.wings() != null ? 44 : krovex != null && krovex.hat() != null ? 41 : 36.5);
            }
            g.drawImage(still, 10, 14, w, h, null);
            if (worn) {
                Deck.dot(g, 20, 20, 8, Deck.live());
                Deck.centredText(g, "On", Deck.mono(500, 12, 0), Deck.text2(), 29, 10, 20);
            }
            g.dispose();
        }
    }

    /** One cape, wings, hat or pet: its picture and its name. */
    private static final class CapeCard extends DeckCard {
        /** A cape sheet (its outside is shown), or {@link #paint} draws the picture. */
        BufferedImage cape, item;
        java.util.function.BiFunction<Integer, Integer, BufferedImage> paint;
        /** The cosmetic the picture is of. */
        String key;
        private final boolean none;

        CapeCard(String name, boolean none, Runnable pick) {
            super(new BorderLayout());
            this.none = none;
            hoverable();
            pad(0, 7, 10, 7);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(name);
            add(new DeckText(name, Deck.sans(500, 13), Deck.text()), BorderLayout.SOUTH);
            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) pick.run(); }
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
            } else if (paint != null) {
                double s = Math.max(1, g.getTransform().getScaleX());
                int iw = getWidth() - 16, ih = h;
                if (item == null || item.getWidth() != (int) Math.round(iw * s)) item = paint.apply((int) Math.round(iw * s), (int) Math.round(ih * s));
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(item, 8, y, iw, ih, null);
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
        private LauncherFriends.Outfit krovex;
        /** Turning to show what was just put on: which way, and how long it still stays there (seconds). */
        private double toward, stay;
        /** How many skin pixels fit across and up: more with wings or a hat on. */
        private double wide = 19.5, tall = 35.5;
        private int from;
        private long last = System.nanoTime();
        private final Timer turn = new FrameTimer(e -> {
            long now = System.nanoTime();
            if (now - last < 15_000_000) return;                    // about 60 a second is plenty
            double dt = Math.min(.1, (now - last) / 1e9);
            last = now;
            wide += (wantWide() - wide) * Math.min(1, dt * 6);
            tall += (wantTall() - tall) * Math.min(1, dt * 6);
            if (!held && stay > 0) {
                stay -= dt;
                speed = 0;
                yaw += Math.IEEEremainder(toward - yaw, Math.PI * 2) * Math.min(1, dt * 7);
            } else if (!held) { speed += (.45 - speed) * Math.min(1, dt * 1.6); yaw += speed * dt; }
            walk += dt;
            repaint();
        });

        View() {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext();
            MouseAdapter m = new MouseAdapter() {
                private long at;
                @Override public void mousePressed(MouseEvent e) { held = true; stay = 0; from = e.getX(); speed = 0; at = System.nanoTime(); }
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

        /** {@code cape} = the Minecraft cape; the Krovex one, wings, hat and pet are in {@code krovex}. */
        void show(BufferedImage skin, boolean slim, BufferedImage cape, LauncherFriends.Outfit krovex) {
            if (skin != this.skin || slim != this.slim) model = skin == null ? null : new SkinModel(skin, slim, null);
            this.skin = skin; this.slim = slim; this.cape = cape; this.krovex = krovex;
            repaint();
        }

        /** Turns its back (or its front) to you for a moment, then goes on turning. */
        void face(boolean back) {
            toward = back ? Math.PI - .4 : -.35;
            stay = 2.2;
        }

        private double wantWide() { return krovex == null ? 19.5 : krovex.wings() != null ? 37 : krovex.pet() != null ? 23 : 19.5; }
        private double wantTall() { return krovex == null ? 35.5 : krovex.hat() != null ? 42 : krovex.pet() != null ? 38 : 35.5; }

        @Override public void addNotify() { super.addNotify(); last = System.nanoTime(); turn.start(); }
        @Override public void removeNotify() { turn.stop(); super.removeNotify(); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            double size = Math.min((h - 30) / tall, w / wide);
            float sw = (float) size * 15, sh = (float) size * 3.4f, ground = h - 18;
            g.setPaint(new RadialGradientPaint(new java.awt.geom.Rectangle2D.Float((w - sw) / 2, ground - sh / 2, sw, sh), new float[] {0, 1},
                    new Color[] {new Color(0, 0, 0, 120), new Color(0, 0, 0, 0)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
            g.fill(new java.awt.geom.Ellipse2D.Float((w - sw) / 2, ground - sh / 2, sw, sh));
            if (model != null) {
                // drawn at twice the screen's pixels, then made exactly half: smooth edges, sharp skin pixels
                FriendFigure.dress(model, krovex, cape, walk);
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
