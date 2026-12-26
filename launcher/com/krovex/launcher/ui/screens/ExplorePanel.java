package com.krovex.launcher.ui.screens;

import com.krovex.launcher.download.DownloadManager;
import com.krovex.launcher.model.Installation;
import com.krovex.launcher.network.HttpJson;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.deck.Deck;
import com.krovex.launcher.ui.deck.DeckButton;
import com.krovex.launcher.ui.deck.DeckCard;
import com.krovex.launcher.ui.deck.DeckChip;
import com.krovex.launcher.ui.deck.DeckField;
import com.krovex.launcher.ui.deck.DeckIcons;
import com.krovex.launcher.ui.deck.DeckPage;
import com.krovex.launcher.ui.deck.DeckScroll;
import com.krovex.launcher.ui.deck.DeckText;
import com.krovex.launcher.ui.deck.PageHead;
import com.krovex.launcher.ui.deck.PillGroup;
import com.krovex.theme.json.Json;
import java.awt.*;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.*;

/**
 * Explore (design/launcher-deck shots/explore.png): page head with Back to instance and the Mods / Resource packs /
 * Shaders group, a toolbar (search, sort, "Into &lt;instance&gt;"), a card grid of Modrinth results (icon, name, downloads,
 * author, description, Install / Installed), an aside with the selected project (View, Install) and a pager.
 * View opens {@link ProjectDetailsView} in the same page. Only versions for the instance's Minecraft and loader are used.
 * Modpacks is the odd one out: installing makes a NEW instance (see {@link PackInstalls}), so it has its own Minecraft and
 * loader filters and also works without an instance ({@link #withoutInstance}, the Explore tab).
 */
final class ExplorePanel extends JPanel implements DeckPage {
    private static final String MODRINTH = "https://api.modrinth.com/v2";
    private static final String CURSEFORGE = "https://api.curseforge.com/v1";
    private static final int PAGE_SIZE = 20;
    private static final String[] SORT_KEYS = {"relevance", "downloads", "follows", "newest", "updated"};
    private static final String[] SORT_NAMES = {"Relevance", "Downloads", "Follows", "Newest", "Updated"};
    private Installation instance;                  // null only on the Explore tab's Modpacks (then the type never changes)
    /** Explore opened from Home / the Explore tab (no instance page behind it): Install asks which instance first. */
    private java.util.function.Supplier<List<Installation>> choices;
    private Runnable createNew;
    private boolean chosen;
    private IntoChip intoChip;
    private final Runnable refresh;
    private final SearchField query = new SearchField();
    private ContentType category = ContentType.MOD;
    private final String provider = "Modrinth";      // CurseForge needs an API key we do not have: Modrinth only
    private int sort;
    private final JPanel results = new GridBody();
    private final JScrollPane scroll = DeckScroll.of(results);
    private final DeckText status = new DeckText(" ", Deck.mono(400, 11.5f, 0), Deck.muted()) {
        @Override public void setText(String text) {
            super.setText(text);
            setToolTipText(text == null || text.isBlank() ? null : text);
        }
    };
    private JComponent loadingCard;
    private final JPanel paging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    private final Map<Project, ResultCard> resultButtons = new java.util.LinkedHashMap<>();
    private final Map<Project, Path> installed = new java.util.HashMap<>();
    private int page;
    private int total;
    private boolean busy;
    private final CardLayout viewCards = new CardLayout();
    private final JPanel views = new JPanel(viewCards);
    private final PageHead head = new PageHead("Explore  \u00b7  Modrinth", "Explore", "find something new.");
    private final PillGroup types;
    private final DeckButton backButton;
    private final DeckButton resultsButton;
    private final DeckButton sortButton;
    private final Aside aside = new Aside();
    private ProjectDetailsView detailView;
    private Project detailProject;
    private Project selected;
    private String appliedQuery = "";
    // modpacks: the filters (null = any), the other types' page when there is no instance, the lists of the open pack
    private String packMinecraft, packLoader;
    private Consumer<String> otherTypes;
    private final DeckButton minecraftButton, loaderButton;
    private List<ModrinthPacks.PackVersion> packVersions;
    private final Runnable packsChanged = this::packsChanged;
    private static List<String> minecraftVersions;
    private static final String[] LOADERS = {"fabric", "forge", "neoforge", "quilt"};
    private record Project(String provider, String id, String slug, String title, String description, String icon, ContentType type,
                           String author, long downloads, String updated, List<String> games, List<String> loaders) {
        boolean pack() { return type == ContentType.MODPACK; }
    }
    private record Result(List<Project> projects, int total, String notice) {}
    private record Download(String filename, String url, String sha1) {}
    private record InstallResult(Path destination, String message) {}

    private enum ContentType {
        MOD("Mods", "mod", 6), RESOURCE("Resource packs", "resourcepack", 12), SHADER("Shaders", "shader", 6552),
        MODPACK("Modpacks", "modpack", 4471);
        final String label;
        final String modrinthType;
        final int curseClass;
        ContentType(String label, String modrinthType, int curseClass) {
            this.label = label;
            this.modrinthType = modrinthType;
            this.curseClass = curseClass;
        }
        @Override public String toString() { return label; }
        String chip() { return switch (this) { case MOD -> "Mod"; case RESOURCE -> "Resource pack"; case SHADER -> "Shader"; case MODPACK -> "Modpack"; }; }
        Path directory(Installation instance) {
            return switch (this) {
                case MOD -> instance.modsDirectory();
                case RESOURCE -> instance.resourcePacksDirectory();
                case SHADER -> instance.shaderPacksDirectory();
                case MODPACK -> instance.gameDirectory();        // never written to: a pack becomes its own instance
            };
        }
    }

    ExplorePanel(Installation instance, Runnable refresh, Runnable back) {
        super(new BorderLayout());
        this.instance = instance;
        this.refresh = refresh;
        setOpaque(false);

        // head: Back to instance + content type group (Back to results while a project is open)
        backButton = new DeckButton("Back to instance", Deck.Look.NORMAL, back).icon("arrowLeft").height(34).padX(15);
        resultsButton = new DeckButton("Back to results", Deck.Look.NORMAL, () -> { if (detailView != null) backToResults(); })
                .icon("arrowLeft").height(34).padX(15);
        if (instance == null) category = ContentType.MODPACK;
        types = typePills(category.name(), this::typePicked);
        head.right().add(backButton);
        head.right().add(types);
        add(head, BorderLayout.NORTH);

        // toolbar: search, sort, install target
        query.getAccessibleContext().setAccessibleName("Search projects");
        query.setToolTipText("Search projects by name");
        query.addActionListener(event -> search(0, query.getText().strip()));
        sortButton = new DeckButton(SORT_NAMES[0], Deck.Look.NORMAL, null).height(38).padX(15);
        sortButton.icon("chevron");
        sortButton.addActionListener(event -> sortMenu());
        sortButton.setToolTipText("Sort results");
        minecraftButton = new DeckButton("Any Minecraft", Deck.Look.NORMAL, null).height(38).padX(15).icon("chevron");
        minecraftButton.addActionListener(event -> minecraftMenu());
        minecraftButton.setToolTipText("Only modpacks for this Minecraft version");
        loaderButton = new DeckButton("Any loader", Deck.Look.NORMAL, null).height(38).padX(15).icon("chevron");
        loaderButton.addActionListener(event -> loaderMenu());
        loaderButton.setToolTipText("Only modpacks for this mod loader");
        JPanel toolbar = new JPanel(new BorderLayout(8, 0)) {
            @Override public void doLayout() {
                // modpacks have two filters more: the "Into a new instance" note makes room for them when it is narrow
                intoChip.setVisible(category != ContentType.MODPACK || getWidth() >= 860);
                super.doLayout();
            }
        };
        toolbar.setOpaque(false);
        toolbar.add(query, BorderLayout.CENTER);
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        tools.setOpaque(false);
        tools.add(minecraftButton);
        tools.add(loaderButton);
        tools.add(sortButton);
        intoChip = new IntoChip();
        tools.add(intoChip);
        toolbar.add(tools, BorderLayout.EAST);

        // grid + pager
        results.setLayout(new GridLayoutManager());
        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createEmptyBorder(10, 2, 0, 0));
        paging.setOpaque(false);
        JPanel statusHolder = new JPanel(new BorderLayout());
        statusHolder.setOpaque(false);
        statusHolder.add(status, BorderLayout.CENTER);
        footer.add(statusHolder, BorderLayout.CENTER);
        footer.add(paging, BorderLayout.EAST);
        footer.setPreferredSize(new Dimension(10, 40));

        JPanel main = new JPanel(new BorderLayout(0, 12));
        main.setOpaque(false);
        main.add(toolbar, BorderLayout.NORTH);
        main.add(scroll, BorderLayout.CENTER);
        main.add(footer, BorderLayout.SOUTH);

        JPanel catalog = new JPanel(new BorderLayout(Deck.GAP, 0)) {
            @Override public void doLayout() {
                aside.setVisible(getWidth() >= 900);
                super.doLayout();
            }
        };
        catalog.setOpaque(false);
        catalog.setBorder(BorderFactory.createEmptyBorder(18, Deck.PAD, 14, Deck.PAD));
        catalog.add(main, BorderLayout.CENTER);
        catalog.add(aside, BorderLayout.EAST);

        views.setOpaque(false);
        views.add(catalog, "catalog");
        add(views, BorderLayout.CENTER);
        showFilters();
        search(0, "");
    }

    /** The Mods / Resource packs / Shaders / Modpacks group of the page head. */
    static PillGroup typePills(String selected, Consumer<String> picked) {
        PillGroup group = new PillGroup(40, picked);
        for (ContentType type : ContentType.values()) group.add(type.name(), type.label, null, null).padX(14);
        group.getAccessibleContext().setAccessibleName("What to look for");
        group.select(selected);
        return group;
    }

    /** Explore without an instance: only Modpacks lives here, the other types ask for an instance on their own page. */
    void withoutInstance(Consumer<String> other) {
        otherTypes = other;
        backButton.setText("Back");
        backButton.getAccessibleContext().setAccessibleName("Back");
    }

    /** Selects a type by name (the Explore tab opens an instance's Explore on the type picked there). */
    void showType(String name) {
        for (ContentType type : ContentType.values()) {
            if (!type.name().equals(name) || type == category) continue;
            types.select(name);
            typePicked(name);
        }
    }

    private void typePicked(String key) {
        ContentType next = ContentType.valueOf(key);
        if (next == category) return;
        if (instance == null) { if (otherTypes != null) otherTypes.accept(key); return; }
        category = next;
        query.repaint();
        showFilters();
        if (SwingUtilities.getAncestorOfClass(com.krovex.launcher.ui.DeckShell.class, this) instanceof com.krovex.launcher.ui.DeckShell shell) {
            shell.setHint(footerHint());
        }
        installed.clear();
        if (busy) again = true; else search(0, query.getText().strip());
    }
    private boolean again;                                  // showType came while the first search was still running

    /** The Minecraft and loader filters belong to Modpacks; everything else follows the instance. */
    private void showFilters() {
        boolean packs = category == ContentType.MODPACK;
        minecraftButton.setVisible(packs);
        loaderButton.setVisible(packs);
        intoChip.revalidate();
        intoChip.repaint();
        if (intoChip.getParent() != null) {
            intoChip.getParent().revalidate();
            if (intoChip.getParent().getParent() != null) intoChip.getParent().getParent().revalidate();
        }
    }

    private void loaderMenu() {
        JPopupMenu menu = new com.krovex.launcher.ui.deck.DeckMenu();
        choice(menu, "Any loader", packLoader == null, () -> {
            packLoader = null;
            filtered(loaderButton, "Any loader");
        });
        for (String loader : LOADERS) {
            choice(menu, PackInstalls.loaderName(loader), loader.equals(packLoader), () -> {
                packLoader = loader;
                filtered(loaderButton, PackInstalls.loaderName(loader));
            });
        }
        menu.show(loaderButton, 0, loaderButton.getHeight() + 6);
    }

    /** Minecraft releases for the filter: asked from Modrinth once, a few known ones until then (or offline). */
    private void minecraftMenu() {
        if (minecraftVersions == null) {
            minecraftButton.setEnabled(false);
            new SwingWorker<List<String>, Void>() {
                @Override protected List<String> doInBackground() throws Exception {
                    return objects(HttpJson.getArray(MODRINTH + "/tag/game_version")).stream()
                            .filter(entry -> "release".equals(string(entry, "version_type")))
                            .map(entry -> string(entry, "version")).filter(name -> !name.isBlank()).limit(60).toList();
                }
                @Override protected void done() {
                    minecraftButton.setEnabled(!busy);
                    List<String> known = List.of("1.21.11", "1.21.10", "1.21.8", "1.21.4", "1.21.1", "1.20.1", "1.19.2", "1.18.2", "1.16.5", "1.12.2");
                    try {
                        List<String> found = get();
                        if (!found.isEmpty()) minecraftVersions = found;
                    } catch (Exception offline) {
                        // the short list below still works; asked again next time
                    }
                    if (minecraftButton.isShowing()) showMinecraftMenu(minecraftVersions == null ? known : minecraftVersions);
                }
            }.execute();
            return;
        }
        showMinecraftMenu(minecraftVersions);
    }

    /** The newest versions plus the old ones most packs are made for: short enough for one menu. */
    private void showMinecraftMenu(List<String> releases) {
        var shown = new java.util.LinkedHashSet<String>();
        if (packMinecraft != null) shown.add(packMinecraft);
        releases.stream().limit(9).forEach(shown::add);
        for (String popular : new String[] {"1.21.11", "1.21.1", "1.20.1", "1.19.2", "1.18.2", "1.16.5", "1.12.2"}) {
            if (releases.contains(popular)) shown.add(popular);
        }
        JPopupMenu menu = new com.krovex.launcher.ui.deck.DeckMenu();
        choice(menu, "Any Minecraft", packMinecraft == null, () -> {
            packMinecraft = null;
            filtered(minecraftButton, "Any Minecraft");
        });
        for (String version : releases) {
            if (!shown.contains(version)) continue;
            choice(menu, version, version.equals(packMinecraft), () -> {
                packMinecraft = version;
                filtered(minecraftButton, "Minecraft " + version);
            });
        }
        menu.show(minecraftButton, 0, minecraftButton.getHeight() + 6);
    }

    private static void choice(JPopupMenu menu, String text, boolean on, Runnable action) {
        JMenuItem item = new JMenuItem((on ? "\u2713  " : "     ") + text);
        item.addActionListener(e -> { if (!on) action.run(); });
        menu.add(item);
    }

    private void filtered(DeckButton button, String text) {
        button.setText(text);
        button.revalidate();
        if (busy) again = true; else search(0, query.getText().strip());
    }

    // ---- modpacks: installs run in PackInstalls, this page only shows them

    @Override public void addNotify() {
        super.addNotify();
        PackInstalls.listen(packsChanged);
        packsChanged();
    }

    @Override public void removeNotify() {
        PackInstalls.unlisten(packsChanged);
        super.removeNotify();
    }

    private void packsChanged() {
        if (category != ContentType.MODPACK && (detailProject == null || !detailProject.pack())) return;
        refreshCards();
        updateDetailInstall();
        if (detailView != null && packVersions != null) detailView.showPackVersions(packVersions, packRows());
    }

    /** The third state between Install and Installed. */
    private static boolean installing(Project project) { return project.pack() && PackInstalls.installing(project.id()); }

    private boolean present(Project project) {
        return project.pack() ? PackInstalls.installed(project.id()) != null : installed.containsKey(project);
    }

    private void installPack(Project project, ModrinthPacks.PackVersion version) {
        PackInstalls.install(project.id(), project.title(), project.icon(), version, packMinecraft, packLoader, says -> {
            if (!isDisplayable()) return;
            if (!busy && category == ContentType.MODPACK) status.setText(says);
            updateDetailInstall();
        });
        updateDetailInstall();
    }

    private void openPack(Project project) {
        PackInstalls.Made made = PackInstalls.installed(project.id());
        if (made != null) PackInstalls.open(made.instance());
    }

    /** What the rows of the Versions page ask and do. */
    private ProjectDetailsView.PackRows packRows() {
        Project project = detailProject;
        return new ProjectDetailsView.PackRows() {
            @Override public boolean installed(ModrinthPacks.PackVersion version) { return PackInstalls.installed(project.id(), version.id()); }
            @Override public boolean busy() { return PackInstalls.installing(project.id()); }
            @Override public void install(ModrinthPacks.PackVersion version) { installPack(project, version); }
        };
    }

    private void loadPackVersions(ProjectDetailsView page, Project project) {
        packVersions = null;
        loadDetail(page, () -> ModrinthPacks.versions(project.id()), found -> {
            packVersions = found;
            page.showPackVersions(found, packRows());
            page.packTarget(PackInstalls.pick(found, packMinecraft, packLoader), packMinecraft, packLoader);
            updateDetailInstall();
        }, () -> {
            page.showVersions(List.of(), "The versions could not be loaded. Check your connection and open the pack again.");
            page.packFailed();
        });
    }

    @Override public String footerHint() {
        if (category == ContentType.MODPACK) return "A modpack becomes its own new instance. Your other instances stay as they are.";
        return "Results come from Modrinth and only show versions for this instance's Minecraft and loader.";
    }

    /** Head for the catalog (Back to instance + type group) or for an open project (Back to results). */
    private void showHead(boolean detail) {
        head.right().removeAll();
        if (detail) {
            head.setTexts("Explore  \u00b7  " + category.label, detailProject == null ? "Project" : detailProject.title(), "take a closer look.");
            head.right().add(resultsButton);
        } else {
            head.setTexts("Explore  \u00b7  Modrinth", "Explore", "find something new.");
            head.right().add(backButton);
            head.right().add(types);
        }
        head.revalidate();
        head.repaint();
    }

    private void sortMenu() {
        JPopupMenu menu = new com.krovex.launcher.ui.deck.DeckMenu();
        for (int i = 0; i < SORT_NAMES.length; i++) {
            int index = i;
            JMenuItem item = new JMenuItem((i == sort ? "\u2713  " : "     ") + SORT_NAMES[i]);
            item.addActionListener(e -> {
                if (sort == index) return;
                sort = index;
                sortButton.setText(SORT_NAMES[index]);
                sortButton.revalidate();
                search(0, query.getText().strip());
            });
            menu.add(item);
        }
        menu.show(sortButton, 0, sortButton.getHeight() + 6);
    }

    private void search(int next, String terms) {
        if (busy) return;
        ContentType type = category;
        String source = provider;
        results.removeAll();
        resultButtons.clear();
        total = 0;
        loadingCard = stateCard("Searching " + source + "\u2026", "Finding " + type.label.toLowerCase(Locale.ROOT)
                + (type == ContentType.MODPACK ? " on Modrinth." : " for Minecraft " + instance.minecraftVersion() + "."), true);
        results.add(loadingCard);
        results.revalidate();
        results.repaint();
        run("Searching " + source + "\u2026", () -> {
            // the results show as soon as the provider answers; "Installed" marks follow from a second, quiet check
            return fetch(source, type, terms, next);
        }, found -> {
            page = next;
            appliedQuery = terms;
            total = found.total();
            renderResults(found.projects());
            status.setText(found.notice().isBlank()
                    ? (found.projects().isEmpty() ? type == ContentType.MODPACK ? "No matches." : "No matches for this instance."
                    : String.format(type == ContentType.MODPACK ? "%,d modpacks" : "%,d results", total))
                    : found.notice());
            SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
            SwingUtilities.invokeLater(this::refreshInstalled);
        });
    }

    private Result fetch(String source, ContentType type, String terms, int page) throws Exception {
        if (source.equals("Modrinth")) return modrinth(type, terms, page, PAGE_SIZE);
        if (source.equals("CurseForge")) return curseforge(type, terms, page, PAGE_SIZE);
        if (curseKey().isBlank()) {
            Result only = modrinth(type, terms, page, PAGE_SIZE);
            return new Result(only.projects(), only.total(), "CurseForge needs an API key. Showing Modrinth.");
        }
        int perSource = PAGE_SIZE / 2;
        Result modrinth = null;
        Result curse = null;
        try {
            modrinth = modrinth(type, terms, page, perSource);
        } catch (IOException error) {
            // Keep the other provider available in combined view.
        }
        try {
            curse = curseforge(type, terms, page, perSource);
        } catch (IOException error) {
            if (modrinth == null) throw error;
        }
        if (modrinth == null) return new Result(curse.projects(), curse.total() * 2, "Modrinth unavailable. Showing CurseForge.");
        if (curse == null) return new Result(modrinth.projects(), modrinth.total() * 2, "CurseForge unavailable. Showing Modrinth.");
        var merged = new ArrayList<>(modrinth.projects());
        merged.addAll(curse.projects());
        int pages = (Math.max(modrinth.total(), curse.total()) + perSource - 1) / perSource;
        int count = modrinth.total() + curse.total();
        return new Result(merged, pages * PAGE_SIZE, String.format("%,d results across both providers", count));
    }

    private Result modrinth(ContentType type, String terms, int page, int limit) throws Exception {
        var facets = new ArrayList<List<String>>(List.of(List.of("project_type:" + type.modrinthType)));
        if (type == ContentType.MODPACK) {
            if (packMinecraft != null) facets.add(List.of("versions:" + packMinecraft));
            if (packLoader != null) facets.add(List.of("categories:" + packLoader));
        } else {
            facets.add(List.of("versions:" + instance.minecraftVersion()));
        }
        if (type == ContentType.MOD) facets.add(List.of("categories:" + loader()));
        var response = HttpJson.getObject(MODRINTH + "/search?limit=" + limit + "&offset=" + page * limit
                + "&index=" + SORT_KEYS[sort] + "&query=" + encode(terms) + "&facets=" + encode(Json.write(facets, false)));
        var items = objects(response.get("hits")).stream().map(hit -> new Project("Modrinth",
                string(hit, "project_id"), string(hit, "slug"), string(hit, "title"), string(hit, "description"), string(hit, "icon_url"), type, string(hit, "author"),
                longNumber(hit.get("downloads")), date(string(hit, "date_modified")), strings(hit.get("versions")),
                strings(hit.get("categories")).stream().filter(List.of(LOADERS)::contains).toList())).toList();
        return new Result(items, number(response.get("total_hits")), "");
    }

    private Result curseforge(ContentType type, String terms, int page, int limit) throws Exception {
        int offset = page * limit;
        if (offset >= 10000) return new Result(List.of(), 10000, "");
        var response = curseGet("/mods/search?gameId=432&classId=" + type.curseClass
                + "&gameVersion=" + encode(instance.minecraftVersion()) + curseLoader(type)
                + "&searchFilter=" + encode(terms) + "&index=" + offset + "&pageSize=" + limit);
        var items = objects(response.get("data")).stream().map(hit -> new Project("CurseForge",
                string(hit, "id"), string(hit, "slug"), string(hit, "name"), string(hit, "summary"),
                hit.get("logo") instanceof Map<?, ?> logo ? string(logo, "thumbnailUrl") : "", type, authors(hit),
                longNumber(hit.get("downloadCount")), date(string(hit, "dateModified")), List.of(), List.of())).toList();
        return new Result(items, response.get("pagination") instanceof Map<?, ?> pages
                ? Math.min(10000, number(pages.get("totalCount"))) : 0, "");
    }

    private void renderResults(List<Project> projects) {
        results.removeAll();
        resultButtons.clear();
        loadingCard = null;
        for (Project project : projects) {
            ResultCard card = new ResultCard(project);
            resultButtons.put(project, card);
            results.add(card);
        }
        if (projects.isEmpty()) {
            boolean packs = category == ContentType.MODPACK;
            results.add(stateCard(packs ? "No modpacks found." : "No matches for this instance.",
                    packs ? "Try other search words, or set Minecraft and loader to Any." : "Try other search words or another content type.", false));
        }
        select(projects.isEmpty() ? null : projects.getFirst());
        results.revalidate();
        results.repaint();
    }

    private void select(Project project) {
        selected = project;
        resultButtons.forEach((p, card) -> card.ring(p.equals(project)));
        aside.show(project);
    }

    private void refreshCards() {
        resultButtons.values().forEach(ResultCard::refresh);
        aside.refresh();
    }

    /** A card for the loading, empty and error states of the results grid (spans the whole grid). */
    private JComponent stateCard(String title, String body, boolean loading) {
        DeckCard card = new DeckCard(new BorderLayout(14, 0)).pad(20, 22, 20, 22);
        card.putClientProperty("krovex.fullRow", Boolean.TRUE);
        JComponent mark = new JComponent() {
            private final Timer spin = loading ? new com.krovex.launcher.ui.FrameTimer(event -> repaint()) : null;
            @Override public void addNotify() { super.addNotify(); if (spin != null) spin.start(); }
            @Override public void removeNotify() { if (spin != null) spin.stop(); super.removeNotify(); }
            @Override public Dimension getPreferredSize() { return new Dimension(42, 42); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Deck.aa(graphics);
                Deck.tile(g, 0, 0, 42, 11, 0, 0);
                if (loading) {
                    g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.setColor(Color.WHITE);
                    int start = (int) (System.currentTimeMillis() / 4 % 360);
                    g.drawArc(12, 12, 18, 18, -start, 270);
                } else {
                    DeckIcons.paint(g, "search", 12, 12, 18, Color.WHITE, 1.8f);
                }
                g.dispose();
            }
        };
        JPanel markHolder = new JPanel(new GridBagLayout());
        markHolder.setOpaque(false);
        markHolder.add(mark);
        card.add(markHolder, BorderLayout.WEST);
        JPanel text = new JPanel(new GridLayout(2, 1, 0, 3));
        text.setOpaque(false);
        text.add(new DeckText(title, Deck.sans(500, 15), Color.WHITE));
        DeckText detail = new DeckText(body, Deck.sans(400, 13), Deck.text2());
        detail.setToolTipText(body);
        text.add(detail);
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    private void view(Project project) {
        detailProject = project;
        var page = new ProjectDetailsView(project.title(),
                project.author().isBlank() ? project.provider() : project.provider() + "  \u00b7  " + project.author(),
                project.description(), project.icon(), project.pack() ? null : instance.name(),
                project.pack() ? "" : instance.minecraftVersion(),
                project.pack() ? "" : instance.loaderDisplayLabel(), this::backToResults,
                () -> { if (present(project) && project.pack()) openPack(project); else install(project); });
        detailView = page;
        views.add(page, "detail");
        viewCards.show(views, "detail");
        showHead(true);
        updateDetailInstall();
        loadDetail(page, () -> description(project), page::showDescription,
                () -> page.showDescription(new ProjectDetailsView.Description(
                        project.description() + "\n\nFull description could not be loaded.", false, List.of(), List.of(), List.of())));
        if (project.pack()) { loadPackVersions(page, project); return; }
        loadDetail(page, () -> versions(project),
                releases -> page.showVersions(releases,
                        releases.isEmpty() ? "No compatible versions found." : "Compatible with this instance"),
                () -> page.showVersions(List.of(), "Compatible versions could not be loaded."));
    }

    private void backToResults() {
        viewCards.show(views, "catalog");
        showHead(false);
        views.remove(detailView);
        detailView = null;
        detailProject = null;
        packVersions = null;
        revalidate();
        repaint();
    }

    private <T> void loadDetail(ProjectDetailsView page, Callable<T> load, Consumer<T> accept, Runnable failed) {
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return load.call(); }
            @Override protected void done() {
                if (detailView != page) return;
                try { accept.accept(get()); }
                catch (Exception error) { failed.run(); }
            }
        }.execute();
    }

    private ProjectDetailsView.Description description(Project project) throws Exception {
        if (project.provider().equals("Modrinth")) {
            var metadata = HttpJson.getObject(MODRINTH + "/project/" + encode(project.id()));
            String body = string(metadata, "body");
            var images = new java.util.LinkedHashSet<String>();
            var markdownImages = java.util.regex.Pattern.compile("!\\[[^]]*]\\((https://[^ )]+)\\)").matcher(body);
            while (markdownImages.find() && images.size() < 3) {
                String url = markdownImages.group(1);
                if (ContentIcons.canLoadRemote(url)) images.add(url);
            }
            objects(metadata.get("gallery")).stream().map(entry -> string(entry, "url"))
                    .filter(ContentIcons::canLoadRemote).limit(4).forEach(images::add);
            return new ProjectDetailsView.Description(body.isBlank() ? project.description() : body, false,
                    strings(metadata.get("categories")),
                    strings(metadata.get("loaders")).stream().filter(name -> !name.equals("mrpack")).toList(),
                    images.stream().limit(4).toList());
        }
        String endpoint = "/mods/" + encode(project.id());
        String body = string(curseGet(endpoint + "/description"), "data");
        List<String> tags = List.of();
        List<String> images = List.of();
        try {
            if (curseGet(endpoint).get("data") instanceof Map<?, ?> metadata) {
                tags = objects(metadata.get("categories")).stream().map(category -> string(category, "name")).toList();
                images = objects(metadata.get("screenshots")).stream().map(shot -> string(shot, "url"))
                        .filter(ContentIcons::canLoadRemote).limit(4).toList();
            }
        } catch (IOException ignored) {
            // The description is still available if optional metadata fails.
        }
        return new ProjectDetailsView.Description(body.isBlank() ? project.description() : body,
                !body.isBlank(), tags, List.of(), images);
    }

    private List<ProjectDetailsView.Version> versions(Project project) throws Exception {
        if (project.provider().equals("Modrinth")) {
            return modrinthVersions(project).stream().limit(40).map(version -> new ProjectDetailsView.Version(
                    string(version, "name"), releaseLine(string(version, "version_type"), string(version, "date_published")),
                    compatibility(strings(version.get("game_versions")), strings(version.get("loaders"))))).toList();
        }
        return curseFiles(project).stream().map(file -> new ProjectDetailsView.Version(
                string(file, "displayName"), releaseLine(switch (number(file.get("releaseType"))) {
                    case 2 -> "Beta"; case 3 -> "Alpha"; default -> "Release";
                }, string(file, "fileDate")), compatibility(strings(file.get("gameVersions")), List.of()))).toList();
    }

    private static String releaseLine(String type, String date) {
        return date.length() >= 10 ? type + "  \u00b7  " + date.substring(0, 10) : type;
    }

    private static String compatibility(List<String> games, List<String> loaders) {
        var values = new ArrayList<String>();
        if (!games.isEmpty()) values.add(String.join(", ", games.stream().limit(8).toList()));
        if (!loaders.isEmpty()) values.add(String.join(", ", loaders));
        return String.join("  \u00b7  ", values);
    }

    private static List<String> strings(Object value) {
        if (!(value instanceof List<?> list)) return List.of();
        return list.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }

    private static String authors(Map<?, ?> project) {
        return objects(project.get("authors")).stream().map(author -> string(author, "name"))
                .filter(name -> !name.isBlank()).limit(3).collect(java.util.stream.Collectors.joining(", "));
    }

    /**
     * Turns on "choose where it goes": from the Explore tab Install asks which instance (or to make a new one) the
     * first time, and the "Into ..." chip changes the choice later. Inside an instance's own page this is never called.
     */
    void askWhere(java.util.function.Supplier<List<Installation>> all, Runnable create, Runnable back) {
        choices = all;
        createNew = create;
        backButton.setText("Back");
        backButton.getAccessibleContext().setAccessibleName("Back");
        if (back != null) for (var l : backButton.getActionListeners()) backButton.removeActionListener(l);
        if (back != null) backButton.addActionListener(e -> back.run());
        if (intoChip != null) { intoChip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); intoChip.revalidate(); intoChip.repaint(); }
    }

    /** The popup that picks the instance; {@code then} runs after the choice (e.g. the install that was asked for). */
    private void chooseInstance(Runnable then) {
        List<Installation> all = choices == null ? List.of() : choices.get();
        com.krovex.launcher.ui.InstancePicker.open(this, "Where should it go?",
                "Pick the instance to put it in, or make a new one. Only versions for that instance's Minecraft and loader are used.",
                all, instance, picked -> {
                    boolean changed = picked != instance;
                    instance = picked;
                    chosen = true;
                    installed.clear();
                    if (intoChip != null) { intoChip.revalidate(); intoChip.repaint(); }
                    refresh.run();
                    if (then != null) then.run();
                    else if (changed) search(0, query.getText().strip());
                }, createNew);
    }

    private void install(Project project) {
        if (project.pack()) {
            if (!installing(project)) installPack(project, detailView != null && project.equals(detailProject) ? detailView.packTarget() : null);
            return;
        }
        if (choices != null && !chosen) { chooseInstance(() -> install(project)); return; }
        if (installed.containsKey(project)) return;
        run("Installing " + project.title() + "\u2026", () -> {
            Path existing = findInstalled(List.of(project)).get(project);
            if (existing != null) return new InstallResult(existing, "Already installed: " + project.title());
            Map<?, ?> version = project.provider().equals("Modrinth") ? modrinthVersion(project) : null;
            Download file = version != null ? modrinthFile(version) : curseFile(project);
            String name = file.filename();
            String lower = name.toLowerCase(Locale.ROOT);
            if (!name.matches("[^\\\\/:*?\"<>|]+\\.(?i:jar|zip)")
                    || (project.type() == ContentType.MOD && !lower.endsWith(".jar"))
                    || (project.type() != ContentType.MOD && !lower.endsWith(".zip"))
                    || !name.chars().allMatch(character -> character >= 32)) {
                throw new IOException("The provider did not return a supported file.");
            }
            if (!"https".equals(URI.create(file.url()).getScheme()) || !file.sha1().matches("(?i)[0-9a-f]{40}")) {
                throw new IOException("This file does not have an HTTPS download and SHA-1 checksum.");
            }
            Path folder = project.type().directory(instance);
            Files.createDirectories(folder);
            Path target = folder.resolve(name);
            if (Files.exists(target) || Files.exists(folder.resolve(name + ".disabled"))) {
                return new InstallResult(target, "Already installed: " + name);
            }
            Path temporary = Files.createTempDirectory(folder, ".krovex-download-");
            Path staging = temporary.resolve(name);
            try {
                new DownloadManager().download(file.url(), staging, file.sha1(), null);
                Files.move(staging, target);
            } finally {
                Files.deleteIfExists(staging);
                Files.deleteIfExists(temporary);
            }
            try {
                Path receipt = receipt(folder, target.getFileName().toString());
                Files.createDirectories(receipt.getParent());
                Files.writeString(receipt, project.provider() + ":" + project.id());
            } catch (IOException ignored) {
                // The installed archive can still be recognized by its metadata or filename.
            }
            ContentIcons.remember(target, project.icon());
            String done = "Installed " + name;
            if (version != null && project.type() == ContentType.MOD) {
                try {
                    var added = ModUpdates.addNeeded(version, folder, instance.minecraftVersion(), loader());
                    if (!added.isEmpty()) done += added.size() == 1 ? " and the mod it needs: " + added.getFirst()
                            : " and " + added.size() + " mods it needs: " + String.join(", ", added);
                } catch (IOException error) {
                    done += ". Could not check which other mods it needs: " + error.getMessage();
                }
            }
            return new InstallResult(target, done);
        }, completed -> {
            installed.put(project, completed.destination());
            refreshCards();
            status.setText(completed.message());
            refresh.run();
        });
    }

    void refreshInstalled() {
        if (category == ContentType.MODPACK) { PackInstalls.refreshInstalled(); return; }
        if (busy || resultButtons.isEmpty()) return;
        var projects = new ArrayList<>(resultButtons.keySet());
        if (detailProject != null && !projects.contains(detailProject)) projects.add(detailProject);
        String previous = status.getText();
        run("Checking installed content\u2026", () -> findInstalled(projects), matches -> {
            installed.clear();
            installed.putAll(matches);
            status.setText(previous);
        });
    }

    void contentDeleted(Path file) {
        String name = originalName(file.getFileName().toString());
        Path folder = file.getParent();
        if (folder.getFileName().toString().equals(".krovex-disabled")) folder = folder.getParent();
        try {
            Files.deleteIfExists(receipt(folder, name));
        } catch (IOException ignored) { }
        refreshInstalled();
    }

    private static Path receipt(Path folder, String filename) {
        return folder.resolve(".krovex-projects").resolve(filename + ".txt");
    }

    private static String originalName(String name) {
        return name.endsWith(".disabled") ? name.substring(0, name.length() - 9) : name;
    }

    private Map<Project, Path> findInstalled(List<Project> projects) {
        Map<Project, Path> matches = new java.util.HashMap<>();
        for (ContentType type : ContentType.values()) {
            var candidates = projects.stream().filter(project -> project.type() == type).toList();
            if (candidates.isEmpty()) continue;
            Path dir = type.directory(instance);
            for (Path folder : List.of(dir, dir.resolve(".krovex-disabled"))) {
                if (!Files.isDirectory(folder)) continue;
                try (var paths = Files.list(folder)) {
                    for (Path file : paths.filter(Files::isRegularFile).toList()) {
                        String name = originalName(file.getFileName().toString());
                        if (!name.toLowerCase(Locale.ROOT).endsWith(type == ContentType.MOD ? ".jar" : ".zip")) continue;
                        Path marker = receipt(dir, name);
                        String providerId = "";
                        try {
                            if (Files.isRegularFile(marker) && Files.size(marker) <= 512) {
                                providerId = Files.readString(marker);
                            }
                        } catch (IOException ignored) { }
                        var metadata = type == ContentType.MOD ? modNames(file) : java.util.Set.<String>of();
                        String stem = name.substring(0, name.length() - 4).toLowerCase(Locale.ROOT);
                        for (Project project : candidates) {
                            if (matches.containsKey(project)) continue;
                            String slug = normalized(project.slug());
                            String title = normalized(project.title());
                            if (providerId.equals(project.provider() + ":" + project.id())
                                    || (!slug.isEmpty() && metadata.contains(slug))
                                    || (!title.isEmpty() && metadata.contains(title))
                                    || filenameMatches(stem, project.slug())) {
                                matches.put(project, dir.resolve(name));
                            }
                        }
                    }
                } catch (IOException ignored) {
                    // A missing or inaccessible folder is treated as having no readable content.
                }
            }
        }
        return matches;
    }

    private static boolean filenameMatches(String stem, String slug) {
        if (slug.isBlank()) return false;
        String fileKey = stem.replace('_', '-').replace(' ', '-');
        String slugKey = slug.toLowerCase(Locale.ROOT).replace('_', '-').replace(' ', '-');
        if (fileKey.equals(slugKey)) return true;
        if (!fileKey.startsWith(slugKey + "-")) return false;
        return fileKey.substring(slugKey.length() + 1).matches("(?:(?:fabric|quilt|forge|neoforge|mc)-)*(?:v?\\d.*)");
    }

    private static String normalized(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static java.util.Set<String> modNames(Path file) {
        var names = new java.util.HashSet<String>();
        try (var archive = new java.util.zip.ZipFile(file.toFile())) {
            for (String path : List.of("fabric.mod.json", "quilt.mod.json", "META-INF/mods.toml", "META-INF/neoforge.mods.toml")) {
                var entry = archive.getEntry(path);
                if (entry == null || entry.getSize() > 65536) continue;
                try (var input = archive.getInputStream(entry)) {
                    byte[] bytes = input.readNBytes(65537);
                    if (bytes.length > 65536) continue;
                    String text = new String(bytes, StandardCharsets.UTF_8);
                    if (path.endsWith(".json")) {
                        Map<String, Object> metadata = Json.parseObject(text);
                        names.add(normalized(string(metadata, "id")));
                        names.add(normalized(string(metadata, "name")));
                        if (metadata.get("quilt_loader") instanceof Map<?, ?> quilt) {
                            names.add(normalized(string(quilt, "id")));
                            if (quilt.get("metadata") instanceof Map<?, ?> details) {
                                names.add(normalized(string(details, "name")));
                            }
                        }
                    } else {
                        var match = java.util.regex.Pattern.compile("(?m)^\\s*(?:modId|displayName)\\s*=\\s*[\\x22\\x27]([^\\x22\\x27]+)[\\x22\\x27]").matcher(text);
                        while (match.find()) names.add(normalized(match.group(1)));
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) { }
        return names;
    }

    private Map<?, ?> modrinthVersion(Project project) throws Exception {
        var version = ModUpdates.newest(modrinthVersions(project));
        if (version == null) throw new IOException("No compatible version is available.");
        return version;
    }

    private static Download modrinthFile(Map<?, ?> version) {
        var files = objects(version.get("files"));
        var file = files.stream().filter(item -> Boolean.TRUE.equals(item.get("primary"))).findFirst()
                .orElse(files.isEmpty() ? Map.of() : files.getFirst());
        return new Download(string(file, "filename"), string(file, "url"),
                file.get("hashes") instanceof Map<?, ?> hashes ? string(hashes, "sha1") : "");
    }

    private List<Map<?, ?>> modrinthVersions(Project project) throws Exception {
        String url = MODRINTH + "/project/" + encode(project.id()) + "/version?game_versions="
                + encode(Json.write(List.of(instance.minecraftVersion()), false));
        if (project.type() == ContentType.MOD) url += "&loaders=" + encode(Json.write(List.of(loader()), false));
        return objects(HttpJson.getArray(url));
    }

    private Download curseFile(Project project) throws Exception {
        var files = curseFiles(project);
        var file = files.stream().filter(item -> !string(item, "downloadUrl").isBlank()).findFirst()
                .orElseThrow(() -> new IOException("CurseForge has no compatible file available for third-party download."));
        String hash = objects(file.get("hashes")).stream().filter(entry -> number(entry.get("algo")) == 1)
                .map(entry -> string(entry, "value")).findFirst().orElse("");
        return new Download(string(file, "fileName"), string(file, "downloadUrl"), hash);
    }

    private List<Map<?, ?>> curseFiles(Project project) throws Exception {
        return objects(curseGet("/mods/" + encode(project.id()) + "/files?gameVersion="
                + encode(instance.minecraftVersion()) + curseLoader(project.type()) + "&pageSize=20").get("data"));
    }

    private String curseLoader(ContentType type) {
        if (type != ContentType.MOD) return "";
        int filter = switch (instance.loader()) {
            case FABRIC -> 4;
            case FORGE -> 1;
            case QUILT -> 5;
            case NEOFORGE -> 6;
            case VANILLA -> 0;
        };
        return "&modLoaderType=" + filter;
    }

    private static String curseKey() {
        String key = System.getenv("KROVEX_CURSEFORGE_API_KEY");
        return key == null ? "" : key.strip();
    }

    private static Map<String, Object> curseGet(String path) throws Exception {
        String key = curseKey();
        if (key.isBlank()) throw new IOException("CurseForge requires KROVEX_CURSEFORGE_API_KEY.");
        var request = HttpRequest.newBuilder(URI.create(CURSEFORGE + path)).timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json").header("x-api-key", key).GET().build();
        var response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
                .send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) throw new IOException("CurseForge returned HTTP " + response.statusCode() + ".");
        return Json.parseObject(response.body());
    }

    private String loader() { return instance.loader().name().toLowerCase(Locale.ROOT); }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static String string(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? "" : value.toString();
    }
    private static int number(Object value) { return value instanceof Number n ? n.intValue() : 0; }

    private static JLabel plain(String text) {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        return label;
    }

    private static List<Map<?, ?>> objects(Object value) {
        var result = new ArrayList<Map<?, ?>>();
        if (value instanceof List<?> list) {
            for (Object item : list) if (item instanceof Map<?, ?> map) result.add(map);
        }
        return result;
    }

    private static long longNumber(Object value) { return value instanceof Number n ? n.longValue() : 0L; }
    private static String date(String iso) { return iso.length() >= 10 ? iso.substring(0, 10) : iso; }

    /** 142.6M / 45.0K / 812 (downloads). */
    private static String shortCount(long n) {
        if (n >= 1_000_000_000L) return String.format(Locale.ROOT, "%.1fB", n / 1e9);
        if (n >= 1_000_000L) return String.format(Locale.ROOT, "%.1fM", n / 1e6);
        if (n >= 1_000L) return String.format(Locale.ROOT, "%.1fK", n / 1e3);
        return Long.toString(n);
    }

    private void updateControls() {
        query.setEnabled(!busy);
        sortButton.setEnabled(!busy);
        types.setEnabled(!busy);
        for (Component c : types.getComponents()) c.setEnabled(!busy);
        minecraftButton.setEnabled(!busy);
        loaderButton.setEnabled(!busy);
        refreshCards();
        if (!busy && loadingCard != null && loadingCard.getParent() == results) {
            // The search failed: show the reason in the same card style instead of an endless "Searching".
            results.removeAll();
            results.add(stateCard("Could not load results", status.getText().isBlank()
                    ? "Check your connection and try again." : status.getText(), false));
            results.revalidate();
            results.repaint();
            loadingCard = null;
        }
        paging.removeAll();
        int pages = (total + PAGE_SIZE - 1) / PAGE_SIZE;
        if (pages > 1) {
            boolean narrow = getWidth() > 0 && getWidth() < 1100;
            int window = narrow ? 3 : 5;
            if (page > 0) paging.add(pageButton("Previous", false, () -> search(page - 1, appliedQuery)));
            int start = Math.max(0, Math.min(page - window / 2, pages - window));
            for (int index = start; index < Math.min(start + window, pages); index++) {
                int destination = index;
                DeckButton number = pageButton(String.valueOf(index + 1), index == page,
                        () -> search(destination, appliedQuery));
                number.setEnabled(!busy || index == page);
                paging.add(number);
            }
            if (start + window < pages) {
                DeckText more = new DeckText("\u2026", Deck.mono(400, 11.5f, 0), Deck.muted());
                paging.add(more);
                paging.add(pageButton(String.valueOf(pages), false, () -> search(pages - 1, appliedQuery)));
            }
            if (page + 1 < pages) paging.add(pageButton("Next", false, () -> search(page + 1, appliedQuery)));
        }
        paging.revalidate();
        paging.repaint();
    }

    private DeckButton pageButton(String text, boolean current, Runnable action) {
        DeckButton button = new DeckButton(text, current ? Deck.Look.ACTIVE : Deck.Look.NORMAL, () -> { if (!busy) action.run(); })
                .height(30).fontSize(12).padX(text.length() <= 3 ? 8 : 13);
        if (text.length() <= 3) button.minWidth(30);
        if (text.equals("Next")) button.icon("arrowRight");
        if (text.equals("Previous")) button.icon("arrowLeft");
        return button;
    }

    private void updateDetailInstall() {
        if (detailView != null && detailProject.pack()) {
            detailView.packState(installing(detailProject), present(detailProject));
            return;
        }
        if (detailView != null) detailView.installation(!busy, installed.containsKey(detailProject), status.getText());
    }

    private <T> void run(String message, Callable<T> task, Consumer<T> complete) {
        if (busy) return;
        busy = true;
        updateControls();
        status.setText(message);
        updateDetailInstall();
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.call(); }
            @Override protected void done() {
                try {
                    complete.accept(get());
                } catch (Exception error) {
                    Throwable detail = error.getCause() == null ? error : error.getCause();
                    status.setText(detail instanceof IOException ? detail.getMessage() : "Could not complete the request.");
                } finally {
                    busy = false;
                    updateControls();
                    updateDetailInstall();
                    if (again) { again = false; search(0, query.getText().strip()); }
                }
            }
        }.execute();
    }

    // ------------------------------------------------------------------ deck pieces

    /** The grid's view: always the viewport's width (cards wrap into columns instead of running out sideways). */
    private static final class GridBody extends DeckScroll.Body {
        GridBody() { super(null); }
    }

    /** Columns of result cards (min 250 wide, 120 high, gaps 14 x 12); state cards span the whole row. */
    private static final class GridLayoutManager implements LayoutManager {
        private static final int MIN_W = 250, H = 120, GX = 14, GY = 12, PAD = 3;

        private static int columns(int width) { return Math.max(1, (width - PAD * 2 + GX) / (MIN_W + GX)); }

        private int place(Container target, boolean set) {
            int width = target.getWidth() > 0 ? target.getWidth()
                    : target.getParent() instanceof JViewport v && v.getWidth() > 0 ? v.getWidth() : 900;
            int cols = columns(width);
            int cw = (width - PAD * 2 - GX * (cols - 1)) / cols;
            int x = 0, y = PAD;
            int col = 0;
            for (Component c : target.getComponents()) {
                if (!c.isVisible()) continue;
                boolean full = c instanceof JComponent j && Boolean.TRUE.equals(j.getClientProperty("krovex.fullRow"));
                if (full) {
                    if (col > 0) { y += H + GY; col = 0; }
                    int h = Math.max(84, c.getPreferredSize().height);
                    if (set) c.setBounds(PAD, y, width - PAD * 2, h);
                    y += h + GY;
                    continue;
                }
                x = PAD + col * (cw + GX);
                if (set) c.setBounds(x, y, cw, H);
                col++;
                if (col == cols) { col = 0; y += H + GY; }
            }
            if (col > 0) y += H + GY;
            return y - GY + PAD;
        }

        @Override public Dimension preferredLayoutSize(Container target) { return new Dimension(MIN_W, Math.max(0, place(target, false))); }
        @Override public Dimension minimumLayoutSize(Container target) { return new Dimension(MIN_W, 0); }
        @Override public void layoutContainer(Container target) { place(target, true); }
        @Override public void addLayoutComponent(String name, Component comp) { }
        @Override public void removeLayoutComponent(Component comp) { }
    }

    /** One result (.card in the grid): icon, name, downloads + author, Install / Installed, two lines of description. */
    private final class ResultCard extends DeckCard {
        private final Project project;
        private final DeckButton install;
        private final DeckChip done = new DeckChip("Installed").caps().live();

        ResultCard(Project project) {
            super(null);
            this.project = project;
            hoverable();
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            IconTile icon = new IconTile(project.icon(), 40);
            add(icon);
            DeckText name = new DeckText(project.title(), Deck.sans(500, 15, -.02f), Color.WHITE);
            name.setToolTipText(project.title());
            add(name);
            DeckText meta = new DeckText(metaLine(project), Deck.mono(400, 10.5f, 0), Deck.muted()) {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Deck.aa(graphics);
                    DeckIcons.paint(g, "down", 0, (getHeight() - 10) / 2f, 10, Deck.muted(), 1.6f);
                    Font font = Deck.mono(400, 10.5f, 0);
                    FontMetrics m = g.getFontMetrics(font);
                    g.setFont(font);
                    g.setColor(Deck.muted());
                    g.drawString(fit(getText(), m, getWidth() - 13), 13, (getHeight() - m.getHeight()) / 2 + m.getAscent());
                    g.dispose();
                }
            };
            meta.setToolTipText(metaLine(project));
            add(meta);
            DeckText description = DeckText.wrap(project.description(), Deck.sans(400, 12.5f), Deck.text2(), 2).lineGap(1.42f);
            if (!project.description().startsWith("<")) description.setToolTipText(project.description());
            add(description);
            install = new DeckButton("Install", Deck.Look.PRIMARY, () -> install(project)).icon("down").height(28).fontSize(12).padX(12);
            install.getAccessibleContext().setAccessibleName("Install " + project.title());
            install.setToolTipText("Install " + project.title());
            add(install);
            add(done);
            java.awt.event.MouseAdapter click = new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (e.getSource() == install) return;
                    if (e.getClickCount() >= 2) view(project); else select(project);
                }
            };
            addMouseListener(click);
            for (Component c : getComponents()) if (c != install) c.addMouseListener(click);
            refresh();
        }

        private static String metaLine(Project project) {
            String by = project.author().isBlank() ? project.provider() : project.author();
            return (project.downloads() > 0 ? shortCount(project.downloads()) + " \u00b7 " : "") + by;
        }

        void refresh() {
            boolean present = present(project), working = installing(project);
            install.setVisible(!present || working);
            install.setEnabled(working ? false : project.pack() || !busy);
            if (project.pack()) {
                install.setText(working ? "Installing" : "Install");
                install.look(working ? Deck.Look.NORMAL : Deck.Look.PRIMARY);
            }
            done.setVisible(present && !working);
            revalidate();
        }

        @Override public void doLayout() {
            int w = getWidth();
            Component[] c = getComponents();
            IconTile icon = (IconTile) c[0];
            icon.setBounds(16, 16, 40, 40);
            Dimension right = install.isVisible() ? install.getPreferredSize() : done.getPreferredSize();
            int rx = w - 14 - right.width;
            if (install.isVisible()) install.setBounds(rx, 18, right.width, 28);
            if (done.isVisible()) done.setBounds(rx, 22, right.width, right.height);
            int tx = 66, tw = Math.max(20, rx - 10 - tx);
            c[1].setBounds(tx, 15, tw, 22);
            c[2].setBounds(tx, 38, tw, 16);
            c[3].setBounds(16, 64, w - 32, 42);
        }
    }

    /** The selected project (aside): preview well, name, description, chips, stats, View + Install. */
    private final class Aside extends DeckCard {
        private final JComponent preview;
        private final DeckText name = new DeckText("", Deck.sans(500, 17, -.02f), Color.WHITE);
        private final DeckText description = DeckText.wrap("", Deck.sans(400, 12.5f), Deck.text2(), 3).lineGap(1.45f);
        private final JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        private final DeckText downloads = stat(), updated = stat(), author = stat();
        private final DeckButton view = new DeckButton("View", Deck.Look.NORMAL, () -> { if (selected != null) view(selected); }).height(40).padX(18);
        private final DeckButton install = new DeckButton("Install", Deck.Look.PRIMARY, () -> {
            if (selected == null) return;
            if (selected.pack() && present(selected)) openPack(selected); else install(selected);
        })
                .icon("down").height(40).stretch();
        private final JPanel stats = new JPanel(new GridLayout(3, 2, 0, 10));
        private IconTile icon;

        Aside() {
            super(null);
            pad(10);
            preview = new JComponent() {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Deck.aa(graphics);
                    int w = getWidth(), h = getHeight();
                    Deck.well(g, 0, 0, w, h, 12);
                    Shape clip = g.getClip();
                    g.clip(Deck.round(0, 0, w, h, 12));
                    g.setPaint(new RadialGradientPaint(w / 2f, h / 2f + 4, Math.max(40, w * .45f),
                            new float[] {0f, 1f}, new Color[] {Deck.c(0x598B5CF6), new Color(0, 0, 0, 0)}));
                    g.fillRect(0, 0, w, h);
                    g.setClip(clip);
                    g.dispose();
                }
            };
            preview.setLayout(null);
            add(preview);
            chips.setOpaque(false);
            add(name);
            add(description);
            add(chips);
            stats.setOpaque(false);
            for (String label : new String[] {"Downloads", "Updated", "Author"}) {
                stats.add(new DeckText(label, Deck.sans(400, 13), Deck.text2()));
                DeckText value = label.equals("Downloads") ? downloads : label.equals("Updated") ? updated : author;
                stats.add(value);
            }
            add(stats);
            add(view);
            add(install);
            show(null);
        }

        private static DeckText stat() {
            return new DeckText("", Deck.mono(500, 11.5f, 0), Color.WHITE) {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = Deck.aa(graphics);
                    FontMetrics m = g.getFontMetrics(Deck.mono(500, 11.5f, 0));
                    int tw = Math.min(getWidth(), m.stringWidth(getText()));
                    g.translate(getWidth() - tw, 0);
                    g.clipRect(0, 0, tw, getHeight());
                    super.paintComponent(g);
                    g.dispose();
                }
            };
        }

        @Override public Dimension getPreferredSize() { return new Dimension(Deck.ASIDE, 400); }

        void show(Project project) {
            if (icon != null) preview.remove(icon);
            icon = new IconTile(project == null ? "" : project.icon(), 76);
            preview.add(icon);
            DeckChip tag = new DeckChip("Selected").caps().live();
            preview.add(tag);
            name.setText(project == null ? "Nothing selected" : project.title());
            name.setToolTipText(project == null ? null : project.title());
            description.setText(project == null ? "Pick a result to see it here." : project.description());
            chips.removeAll();
            if (project != null) {
                if (!project.pack()) chips.add(new DeckChip(project.provider()).caps());       // packs: room for loader and Krovex
                chips.add(new DeckChip(project.type().chip()).caps());
                if (project.pack()) {
                    for (String loader : project.loaders().stream().limit(1).toList()) chips.add(new DeckChip(PackInstalls.loaderName(loader)));
                    if (PackInstalls.krovexReady(project.games(), project.loaders())) {
                        DeckChip ready = new DeckChip("Krovex").caps().accent();
                        ready.setToolTipText("Has a version Krovex Client works on");
                        chips.add(ready);
                    }
                } else {
                    chips.add(new DeckChip(instance.minecraftVersion()));
                }
            }
            downloads.setText(project == null || project.downloads() <= 0 ? "-" : shortCount(project.downloads()));
            updated.setText(project == null || project.updated().isBlank() ? "-" : project.updated());
            author.setText(project == null || project.author().isBlank() ? "-" : project.author());
            refresh();
            revalidate();
            repaint();
        }

        void refresh() {
            if (selected != null && selected.pack()) {
                boolean working = installing(selected), made = present(selected);
                install.setText(working ? "Installing\u2026" : made ? "Open instance" : "Install");
                install.icon(working ? "down" : made ? "arrowRight" : "down");
                install.look(working ? Deck.Look.NORMAL : Deck.Look.PRIMARY);
                install.setEnabled(!working);
                install.setToolTipText(made ? "Open the instance made from this pack" : "Make a new instance from this pack");
                view.setEnabled(true);
                return;
            }
            install.setToolTipText(null);
            boolean present = selected != null && installed.containsKey(selected);
            install.setText(present ? "Installed" : "Install");
            install.icon(present ? "check" : "down");
            install.look(present ? Deck.Look.NORMAL : Deck.Look.PRIMARY);
            install.setEnabled(selected != null && !busy && !present);
            view.setEnabled(selected != null);
        }

        @Override public void doLayout() {
            int w = getWidth(), h = getHeight();
            int x = 10, iw = w - 20;
            int ph = Math.min(170, Math.max(110, h - 330));
            preview.setBounds(x, 10, iw, ph);
            if (icon != null) icon.setBounds((iw - 76) / 2, (ph - 76) / 2 + 6, 76, 76);
            Component tag = preview.getComponentCount() > 1 ? preview.getComponent(preview.getComponentCount() - 1) : null;
            for (Component c : preview.getComponents()) if (c instanceof DeckChip) { tag = c; }
            if (tag != null) { Dimension d = tag.getPreferredSize(); tag.setBounds(10, 10, d.width, d.height); }
            int tx = 20, tw = w - 40;
            int y = 10 + ph + 16;
            int by = h - 10 - 40 - 10;
            name.setBounds(tx, y, tw, 24);
            y += 26;
            description.setSize(tw, 10);
            int dh = Math.max(0, Math.min(Math.min(58, description.getPreferredSize().height), by - 8 - y));
            description.setBounds(tx, y, tw, dh);
            description.setVisible(dh >= 18);
            y += dh + 10;
            chips.setVisible(y + 20 <= by - 6);
            chips.setBounds(tx - 5, y, tw + 5, 20);
            y += 32;
            int sh = Math.min(68, Math.max(0, by - 14 - y));
            stats.setBounds(tx, y + 10, tw, sh);
            stats.setVisible(sh >= 50);
            Dimension vd = view.getPreferredSize();
            view.setBounds(tx, by, vd.width, 40);
            install.setBounds(tx + vd.width + 8, by, tw - vd.width - 8, 40);
        }

        @Override protected void paintOver(Graphics2D graphics) {
            if (!stats.isVisible()) return;
            Graphics2D g = Deck.aa(graphics);
            Deck.divider(g, 20, stats.getY() - 8, getWidth() - 40);
            g.dispose();
        }
    }

    /** "Into &lt;instance&gt; 1.21.11 \u00b7 Fabric": where Install puts files. */
    private final class IntoChip extends com.krovex.launcher.ui.deck.DeckComponent {
        IntoChip() {
            setToolTipText(getToolTipText());                    // the text itself always comes from getToolTipText
            getAccessibleContext().setAccessibleName(getToolTipText());
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseClicked(java.awt.event.MouseEvent e) { if (choices != null && !busy && !packs()) chooseInstance(null); }
            });
        }

        /** "Choose instance" until the first choice from the Explore tab; the instance's name after that. */
        private boolean asking() { return choices != null && !chosen; }

        private boolean packs() { return category == ContentType.MODPACK; }

        @Override public String getToolTipText() {
            if (packs()) return "Every modpack gets its own new instance";
            if (choices != null) return asking() ? "Pick the instance when you press Install" : "Click to choose another instance";
            return "Installing into " + instance.name() + "  \u00b7  Minecraft " + instance.minecraftVersion()
                    + "  \u00b7  " + instance.loaderDisplayLabel();
        }

        private String name() {
            if (packs()) return "a new instance";
            if (asking()) return "an instance of your choice";
            String n = instance.name();
            FontMetrics m = getFontMetrics(Deck.sans(500, 13));
            int room = 170;
            if (m.stringWidth(n) <= room) return n;
            while (n.length() > 1 && m.stringWidth(n + "\u2026") > room) n = n.substring(0, n.length() - 1);
            return n + "\u2026";
        }

        private String target() { return packs() || asking() ? "" : instance.minecraftVersion() + " \u00b7 " + instance.loaderDisplayLabel(); }

        private boolean compact() {
            Container bar = getParent() == null ? null : getParent().getParent();
            return bar != null && bar.getWidth() > 0 && bar.getWidth() < 760;
        }

        @Override public Dimension getPreferredSize() {
            int w = 15 + getFontMetrics(Deck.sans(400, 13)).stringWidth("Into ") + getFontMetrics(Deck.sans(500, 13)).stringWidth(name());
            if (!compact() && !target().isEmpty()) w += 8 + getFontMetrics(Deck.mono(400, 10.5f, 0)).stringWidth(target());
            return new Dimension(w + 15, 38);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int h = getHeight();
            Deck.pill(g, 0, 0, getWidth(), h, -1, Deck.Look.NORMAL, 0, true);
            float x = 15;
            Font into = Deck.sans(400, 13), bold = Deck.sans(500, 13), mono = Deck.mono(400, 10.5f, 0);
            Deck.centredText(g, "Into ", into, Deck.text2(), x, 0, h);
            x += g.getFontMetrics(into).stringWidth("Into ");
            Deck.centredText(g, name(), bold, Color.WHITE, x, 0, h);
            x += g.getFontMetrics(bold).stringWidth(name()) + 8;
            if (!compact()) Deck.centredText(g, target(), mono, Deck.muted(), x, 0, h);
            g.dispose();
        }
    }

    /** A project icon in a rounded tile (the picture keeps its real colours). */
    static final class IconTile extends JComponent {
        private final String url;
        private final int size;

        IconTile(String url, int size) {
            this.url = url;
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(getPreferredSize());
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            float r = size * 10f / 40f;
            var shape = Deck.round(0, 0, size, size, r);
            Icon icon = url == null || url.isBlank() ? null : ContentIcons.remote(url, this);
            if (icon != null) {
                g.setColor(Deck.c(0xFF14121F));
                g.fill(shape);
                Graphics2D p = (Graphics2D) g.create();
                p.clip(shape);
                double scale = (double) size / Math.max(1, icon.getIconWidth());
                p.scale(scale, scale);
                icon.paintIcon(this, p, 0, 0);
                p.dispose();
            } else {
                Deck.tile(g, 0, 0, size, r, 0, 0);
                DeckIcons.paint(g, "box", size * .28f, size * .28f, size * .44f, Color.WHITE, 1.8f);
            }
            g.setColor(new Color(255, 255, 255, 40));
            g.draw(Deck.round(.5f, .5f, size - 1, size - 1, r - .5f));
            g.dispose();
        }
    }

    /**
     * Install and page buttons (also used by the Content tab's update column). INSTALL: the primary pill while it can be
     * pressed, a dim pill once installed (or while busy). PAGE: a dark pill; PAGE_CURRENT: the lit active pill.
     */
    static final class Pill extends JButton {
        static final int INSTALL = 0, PAGE = 1, PAGE_CURRENT = 2;
        private final int kind;
        private float hover;
        private final Timer fade = new com.krovex.launcher.ui.FrameTimer(event -> {
            float target = getModel().isRollover() && isEnabled() ? 1f : 0f;
            hover += (target - hover) * com.krovex.launcher.ui.FrameTimer.ease(.055);
            if (Math.abs(target - hover) < .02f) { hover = target; ((Timer) event.getSource()).stop(); }
            repaint();
        });

        Pill(String text, int kind, Runnable action) {
            super(text);
            this.kind = kind;
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setFont(Deck.sans(500, kind == INSTALL ? 12.5f : 12));
            setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getModel().addChangeListener(event -> { if (isShowing()) fade.start(); });
            addActionListener(event -> action.run());
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            if (getModel().isPressed()) {
                com.krovex.launcher.ui.deck.Press.squeeze(g, w, h, .97f);
            }
            Color text = Color.WHITE;
            if (kind == INSTALL && isEnabled()) Deck.pill(g, 0, 0, w, h, -1, Deck.Look.PRIMARY, hover, true);
            else if (kind == PAGE_CURRENT) Deck.pill(g, 0, 0, w, h, -1, Deck.Look.ACTIVE, hover, true);
            else {
                Deck.pill(g, 0, 0, w, h, -1, Deck.Look.NORMAL, hover, true);
                text = kind == INSTALL ? (getText().startsWith("\u2713") ? Deck.text2() : Deck.muted())
                        : isEnabled() ? Deck.text2() : Deck.muted();
            }
            if (com.krovex.launcher.ui.deck.Focus.ring(this)) {
                g.setColor(Deck.c(0xB3C4B5FD));
                g.draw(Deck.round(1.5f, 1.5f, w - 3, h - 3, h / 2f - 1.5f));
            }
            centred(g, getText(), getFont(), text, w, h);
            g.dispose();
        }
    }

    /** The search input: deck pill field with a magnifier and a "Search mods on Modrinth" style hint while empty. */
    private final class SearchField extends JTextField {
        SearchField() {
            setOpaque(false);
            setForeground(Color.WHITE);
            setCaretColor(Color.WHITE);
            setSelectionColor(Deck.c(0xFF6D28D9));
            setSelectedTextColor(Color.WHITE);
            setBorder(BorderFactory.createEmptyBorder(0, 40, 0, 15));
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent event) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent event) { repaint(); }
            });
        }

        @Override public Font getFont() { return Deck.sans(400, 13.5f); }
        @Override public Dimension getPreferredSize() { return new Dimension(180, 38); }
        @Override public Dimension getMinimumSize() { return new Dimension(80, 38); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Deck.aa(graphics);
            int w = getWidth(), h = getHeight();
            float r = h / 2f;
            g.setColor(Deck.c(Deck.INPUT));
            g.fill(Deck.round(0, 0, w, h, r));
            g.setColor(isFocusOwner() ? Deck.c(0xCCC4B5FD) : Deck.line2());
            g.draw(Deck.round(.5f, .5f, w - 1, h - 1, r - .5f));
            DeckIcons.paint(g, "search", 16, (h - 14) / 2f, 14, Deck.c(0xFFB3A6DD), 1.6f);
            if (getText().isEmpty()) {
                FontMetrics metrics = g.getFontMetrics(getFont());
                String hint = fit("Search " + category.label.toLowerCase(Locale.ROOT) + " on Modrinth", metrics, w - 56);
                Deck.centredText(g, hint, getFont(), Deck.c(0xFFB3A6DD), 40, 0, h);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /** Draws {@code text} centred, shortened with an ellipsis when it does not fit. */
    static void centred(Graphics2D g, String text, Font font, Color colour, int w, int h) {
        g.setFont(font);
        g.setColor(colour);
        FontMetrics metrics = g.getFontMetrics();
        String shown = fit(text, metrics, w - 12);
        g.drawString(shown, (w - metrics.stringWidth(shown)) / 2, (h - metrics.getHeight()) / 2 + metrics.getAscent());
    }

    static String fit(String text, FontMetrics metrics, int width) {
        if (text == null) return "";
        if (metrics.stringWidth(text) <= width) return text;
        String dots = "\u2026";
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + dots) > width) end--;
        return end == 0 ? "" : text.substring(0, end).stripTrailing() + dots;
    }
}
