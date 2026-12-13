package com.krovex.launcher.ui.screens;

import com.krovex.launcher.download.DownloadManager;
import com.krovex.launcher.model.Installation;
import com.krovex.launcher.network.HttpJson;
import com.krovex.launcher.ui.Glass;
import com.krovex.launcher.ui.LauncherStyle;
import com.krovex.launcher.ui.LaunchBanner;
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

final class ExplorePanel extends JPanel {
    private static final String MODRINTH = "https://api.modrinth.com/v2";
    private static final String CURSEFORGE = "https://api.curseforge.com/v1";
    private static final int PAGE_SIZE = 20;
    private final Installation instance;
    private final Runnable refresh;
    private final SearchField query = new SearchField();
    private final JComboBox<ContentType> category = new JComboBox<>(ContentType.values());
    private final JComboBox<String> provider = new JComboBox<>(new String[]{"Modrinth"});      // CurseForge needs an API key we do not have: Modrinth only
    private final JPanel results = new ResultsList();
    private final JScrollPane scroll = new JScrollPane(results);
    private final JLabel status = new JLabel(" ") {
        @Override public void setText(String text) {
            super.setText(text);
            setToolTipText(text == null || text.isBlank() ? null : text);
        }
    };
    private JPanel loadingCard;
    private final JPanel paging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
    private final JButton search = LauncherStyle.button("Search", true, () -> search(0, query.getText().strip()));
    private final Map<Project, JButton> resultButtons = new java.util.LinkedHashMap<>();
    private final Map<Project, Path> installed = new java.util.HashMap<>();
    private int page;
    private int total;
    private boolean busy;
    private final CardLayout views = new CardLayout();
    private ProjectDetailsView detailView;
    private Project detailProject;
    private String appliedQuery = "";
    private record Project(String provider, String id, String slug, String title, String description, String icon, ContentType type, String author) {}
    private record Result(List<Project> projects, int total, String notice) {}
    private record Download(String filename, String url, String sha1) {}
    private record InstallResult(Path destination, String message) {}

    private enum ContentType {
        MOD("Mods", "mod", 6), RESOURCE("Resource packs", "resourcepack", 12), SHADER("Shaders", "shader", 6552);
        final String label;
        final String modrinthType;
        final int curseClass;
        ContentType(String label, String modrinthType, int curseClass) {
            this.label = label;
            this.modrinthType = modrinthType;
            this.curseClass = curseClass;
        }
        @Override public String toString() { return label; }
        Path directory(Installation instance) {
            return switch (this) {
                case MOD -> instance.modsDirectory();
                case RESOURCE -> instance.resourcePacksDirectory();
                case SHADER -> instance.shaderPacksDirectory();
            };
        }
    }

    ExplorePanel(Installation instance, Runnable refresh, Runnable back) {
        setLayout(views);
        JPanel catalog = new JPanel(new BorderLayout(0, 14));
        catalog.setOpaque(false);
        this.instance = instance;
        this.refresh = refresh;
        setOpaque(false);
        setBackground(LauncherStyle.BASE);
        setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        JPanel controls = new JPanel(new BorderLayout());
        controls.setOpaque(false);
        JPanel headline = new JPanel(new BorderLayout(10, 0));
        headline.setOpaque(false);
        JLabel heading = new JLabel("Explore content");
        heading.setFont(Glass.head(false, 30));
        heading.setForeground(Glass.c(Glass.INK));
        JPanel titleBlock = new JPanel();
        titleBlock.setOpaque(false);
        titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));
        heading.setAlignmentX(LEFT_ALIGNMENT);
        titleBlock.add(heading);
        titleBlock.add(Box.createVerticalStrut(6));
        JLabel subtitle = new JLabel("Find mods, resource packs, and shaders for your instance.");
        subtitle.setAlignmentX(LEFT_ALIGNMENT);
        subtitle.setFont(Glass.body(false, 13));
        subtitle.setForeground(Glass.c(Glass.SUB));
        subtitle.setMaximumSize(new Dimension(Integer.MAX_VALUE, subtitle.getPreferredSize().height));
        heading.setMaximumSize(new Dimension(Integer.MAX_VALUE, heading.getPreferredSize().height));
        titleBlock.add(subtitle);
        headline.add(titleBlock, BorderLayout.CENTER);
        headline.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));
        JPanel banner = new Banner();

        JPanel fields = new JPanel(new BorderLayout(10, 0));
        fields.setOpaque(false);
        JPanel filters = new JPanel(new GridLayout(1, 2, 6, 0));
        filters.setOpaque(false);
        styleFilter(provider);
        styleFilter(category);
        // (the source picker is not shown: Modrinth is the only source)
        filters.add(category);

        query.getAccessibleContext().setAccessibleName("Search projects");
        fields.add(query, BorderLayout.CENTER);

        query.setToolTipText("Search projects by name");
        query.hint(() -> "Search " + ((ContentType) category.getSelectedItem()).label.toLowerCase(Locale.ROOT));
        search.setFont(Glass.body(true, 14));
        search.setPreferredSize(new Dimension(Math.max(110, search.getPreferredSize().width), 44));

        JLabel context = new JLabel("Installing into " + instance.name() + "  ·  Minecraft "
                + instance.minecraftVersion() + "  ·  " + instance.loaderDisplayLabel());
        context.setFont(Glass.body(false, 13));
        context.setForeground(Glass.c(Glass.SUB));
        context.setToolTipText(context.getText());
        context.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
        JPanel installContext = new JPanel(new BorderLayout(10, 0));
        installContext.setOpaque(false);
        JButton backButton = LauncherStyle.button("Back to instance", false, back);
        backButton.setFont(Glass.body(true, 13));
        backButton.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 18));
        backButton.setPreferredSize(new Dimension(Math.max(170, backButton.getPreferredSize().width), 38));
        installContext.add(backButton, BorderLayout.WEST);
        installContext.add(context, BorderLayout.CENTER);
        JPanel flatHeader = new JPanel(new BorderLayout(14, 0));
        flatHeader.setOpaque(false);
        JPanel limeRule = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                g.setPaint(new GradientPaint(0, 0, Glass.c(Glass.ACCENT_LIGHT), 0, getHeight(), Glass.c(Glass.ACCENT)));
                g.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), getWidth(), getWidth()));
                g.dispose();
            }
        };
        limeRule.setOpaque(false);
        limeRule.setPreferredSize(new Dimension(5, 50));
        flatHeader.add(limeRule, BorderLayout.WEST);
        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        controls.add(header, BorderLayout.CENTER);

        JToggleButton layout = new ChipToggle("Landscape", true);
        layout.setToolTipText("Switch between the landscape and compact Explore layouts");
        JPanel layoutHolder = new JPanel(new GridBagLayout());
        layoutHolder.setOpaque(false);
        layoutHolder.add(layout);
        installContext.add(layoutHolder, BorderLayout.EAST);
        Runnable arrange = () -> {
            boolean landscape = layout.isSelected();
            layout.setText(landscape ? "Landscape" : "Compact");
            header.removeAll();
            fields.removeAll();
            banner.removeAll();
            fields.add(query, BorderLayout.CENTER);
            JPanel filterBar = new JPanel(new BorderLayout(10, 0));
            filterBar.setOpaque(false);
            filterBar.add(filters, BorderLayout.CENTER);
            filterBar.add(search, BorderLayout.EAST);
            fields.add(filterBar, landscape ? BorderLayout.WEST : BorderLayout.EAST);
            if (landscape) {
                banner.add(headline, BorderLayout.NORTH);
                banner.add(fields, BorderLayout.SOUTH);
            } else {
                flatHeader.add(headline, BorderLayout.CENTER);
            }
            JPanel[] rows = landscape ? new JPanel[]{banner, installContext} : new JPanel[]{flatHeader, installContext, fields};
            for (JPanel row : rows) {
                row.setAlignmentX(LEFT_ALIGNMENT);
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            }
            for (int index = 0; index < rows.length; index++) {
                if (index > 0) header.add(Box.createVerticalStrut(index == 1 ? 14 : 10));
                header.add(rows[index]);
            }
            header.revalidate();
            header.repaint();
        };
        layout.addActionListener(event -> arrange.run());
        arrange.run();
        catalog.add(controls, BorderLayout.NORTH);

        results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
        results.setOpaque(false);
        results.setBackground(LauncherStyle.BASE);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(22);
        scroll.getViewport().setOpaque(false);
        scroll.getViewport().setBackground(LauncherStyle.BASE);
        catalog.add(scroll, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        paging.setOpaque(false);
        paging.setLayout(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        status.setFont(Glass.body(false, 13));
        status.setForeground(Glass.c(Glass.SUB));
        footer.add(status, BorderLayout.CENTER);
        footer.add(paging, BorderLayout.EAST);
        catalog.add(footer, BorderLayout.SOUTH);
        add(catalog, "catalog");
        query.addActionListener(event -> search.doClick());
        provider.addActionListener(event -> search.doClick());
        category.addActionListener(event -> { query.repaint(); search.doClick(); });
        search.doClick();
    }

    private static <T> void styleFilter(JComboBox<T> filter) {
        filter.setBackground(LauncherStyle.SURFACE);
        filter.setForeground(Glass.c(Glass.INK));
        filter.setFont(Glass.body(true, 13));
        filter.setPreferredSize(new Dimension(170, 44));
    }

    private void search(int next, String terms) {
        if (busy) return;
        ContentType type = (ContentType) category.getSelectedItem();
        String source = (String) provider.getSelectedItem();
        results.removeAll();
        resultButtons.clear();
        total = 0;
        loadingCard = stateCard("Searching " + source + "…", "Finding " + type.label.toLowerCase(Locale.ROOT)
                + " for Minecraft " + instance.minecraftVersion() + ".", true);
        results.add(loadingCard);
        results.add(Box.createVerticalGlue());
        results.revalidate();
        results.repaint();
        run("Searching " + source + "…", () -> {
            Result found = fetch(source, type, terms, next);
            return Map.entry(found, findInstalled(found.projects()));
        }, result -> {
            Result found = result.getKey();
            installed.clear();
            installed.putAll(result.getValue());
            page = next;
            appliedQuery = terms;
            total = found.total();
            renderResults(found.projects());
            status.setText(found.notice().isBlank()
                    ? (found.projects().isEmpty() ? "No matches for this instance." : String.format("%,d results", total))
                    : found.notice());
            SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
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
        var facets = new ArrayList<>(List.of(List.of("project_type:" + type.modrinthType),
                List.of("versions:" + instance.minecraftVersion())));
        if (type == ContentType.MOD) facets.add(List.of("categories:" + loader()));
        var response = HttpJson.getObject(MODRINTH + "/search?limit=" + limit + "&offset=" + page * limit
                + "&query=" + encode(terms) + "&facets=" + encode(Json.write(facets, false)));
        var items = objects(response.get("hits")).stream().map(hit -> new Project("Modrinth",
                string(hit, "project_id"), string(hit, "slug"), string(hit, "title"), string(hit, "description"), string(hit, "icon_url"), type, string(hit, "author"))).toList();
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
                hit.get("logo") instanceof Map<?, ?> logo ? string(logo, "thumbnailUrl") : "", type, authors(hit))).toList();
        return new Result(items, response.get("pagination") instanceof Map<?, ?> pages
                ? Math.min(10000, number(pages.get("totalCount"))) : 0, "");
    }

    private void renderResults(List<Project> projects) {
        results.removeAll();
        loadingCard = null;
        for (Project project : projects) {
            JPanel row = new ResultCard();
            row.setAlignmentX(LEFT_ALIGNMENT);
            IconTile image = new IconTile(project.icon(), 52);
            JPanel imageHolder = new JPanel(new GridBagLayout());
            imageHolder.setOpaque(false);
            imageHolder.add(image);
            row.add(imageHolder, BorderLayout.WEST);
            JPanel details = new JPanel();
            details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
            details.setOpaque(false);
            JLabel title = plain(project.title());
            title.setFont(Glass.body(true, 16));
            title.setForeground(Glass.c(Glass.INK));
            title.setToolTipText(project.title());
            line(details, title);
            details.add(Box.createVerticalStrut(2));
            JLabel description = plain(project.description());
            description.setToolTipText(project.description().startsWith("<") ? null : project.description());
            description.setFont(Glass.body(false, 12.5f));
            description.setForeground(Glass.c(Glass.SUB));
            line(details, description);
            details.add(Box.createVerticalStrut(6));
            JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            chips.setOpaque(false);
            chips.add(LauncherStyle.chip(project.provider()));
            chips.add(LauncherStyle.chip(project.type().label));
            chips.add(LauncherStyle.chip(instance.minecraftVersion()));
            if (project.type() == ContentType.MOD) chips.add(LauncherStyle.chip(instance.loaderDisplayLabel()));
            chips.setBorder(BorderFactory.createEmptyBorder(0, -6, 0, 0));
            line(details, chips);
            JPanel centre = new JPanel(new GridBagLayout());
            centre.setOpaque(false);
            var fill = new GridBagConstraints();
            fill.fill = GridBagConstraints.HORIZONTAL;
            fill.weightx = 1;
            centre.add(details, fill);
            row.add(centre, BorderLayout.CENTER);

            boolean present = installed.containsKey(project);
            JButton plus = new Pill(present ? "✓ Installed" : "Install", Pill.INSTALL, () -> install(project));
            plus.getAccessibleContext().setAccessibleName("Install " + project.title());
            plus.setToolTipText("Install " + project.title());
            plus.setEnabled(!present);
            plus.setPreferredSize(new Dimension(116, 38));
            resultButtons.put(project, plus);
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            actions.setOpaque(false);
            JButton view = LauncherStyle.button("View", false, () -> view(project));
            view.getAccessibleContext().setAccessibleName("View " + project.title());
            view.setFont(Glass.body(true, 13));
            view.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
            view.setPreferredSize(new Dimension(84, 38));
            actions.add(view);
            actions.add(plus);
            JPanel actionHolder = new JPanel(new GridBagLayout());
            actionHolder.setOpaque(false);
            actionHolder.add(actions);
            row.add(actionHolder, BorderLayout.EAST);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            results.add(row);
            results.add(Box.createVerticalStrut(8));
        }
        if (projects.isEmpty()) {
            results.add(stateCard("No matches for this instance.",
                    "Try other search words or another content type.", false));
        }
        results.add(Box.createVerticalGlue());
        results.revalidate();
        results.repaint();
    }

    /** One full-width line in a vertical box: stretches so long text ends with an ellipsis instead of overflowing. */
    private static void line(JPanel box, JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height));
        component.setMinimumSize(new Dimension(0, component.getPreferredSize().height));
        box.add(component);
    }

    /** A glass card for the loading, empty and error states of the results list. */
    private JPanel stateCard(String title, String body, boolean loading) {
        JPanel card = LauncherStyle.panel(new BorderLayout(14, 0), 0, 22);
        card.setBorder(BorderFactory.createEmptyBorder(22, 24, 22, 24));
        card.setAlignmentX(LEFT_ALIGNMENT);
        JComponent mark = new JComponent() {
            private final Timer spin = loading ? new com.krovex.launcher.ui.FrameTimer(event -> repaint()) : null;
            @Override public void addNotify() { super.addNotify(); if (spin != null) spin.start(); }
            @Override public void removeNotify() { if (spin != null) spin.stop(); super.removeNotify(); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Glass.aa(graphics);
                int s = 44;
                g.setPaint(new GradientPaint(0, 0, Glass.c(0x66A78BFA), s, s, Glass.c(0x407C3AED)));
                g.fill(new java.awt.geom.RoundRectangle2D.Float(0, 0, s, s, 28, 28));
                g.setColor(Glass.c(0x4DFFFFFF));
                g.draw(new java.awt.geom.RoundRectangle2D.Float(.5f, .5f, s - 1, s - 1, 27, 27));
                g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(Glass.c(Glass.INK));
                if (loading) {
                    int start = (int) (System.currentTimeMillis() / 4 % 360);
                    g.drawArc(13, 13, 18, 18, -start, 270);
                } else {
                    g.drawOval(13, 12, 14, 14);
                    g.drawLine(25, 24, 31, 30);
                }
                g.dispose();
            }
        };
        mark.setPreferredSize(new Dimension(44, 44));
        JPanel markHolder = new JPanel(new GridBagLayout());
        markHolder.setOpaque(false);
        markHolder.add(mark);
        card.add(markHolder, BorderLayout.WEST);
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel heading = plain(title);
        heading.setFont(Glass.head(false, 15));
        heading.setForeground(Glass.c(Glass.INK));
        heading.setToolTipText(title);
        line(text, heading);
        text.add(Box.createVerticalStrut(6));
        JLabel detail = plain(body);
        detail.setFont(Glass.body(false, 13));
        detail.setForeground(Glass.c(Glass.SUB));
        detail.setToolTipText(body);
        line(text, detail);
        card.add(text, BorderLayout.CENTER);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private void view(Project project) {
        detailProject = project;
        var page = new ProjectDetailsView(project.title(),
                project.author().isBlank() ? project.provider() : project.provider() + "  ·  " + project.author(),
                project.description(), project.icon(), instance.name(), instance.minecraftVersion(),
                instance.loaderDisplayLabel(), this::backToResults, () -> install(project));
        detailView = page;
        add(page, "detail");
        views.show(this, "detail");
        page.installation(!busy, installed.containsKey(project), " ");
        loadDetail(page, () -> description(project), page::showDescription,
                () -> page.showDescription(new ProjectDetailsView.Description(
                        project.description() + "\n\nFull description could not be loaded.", false, List.of(), List.of(), List.of())));
        loadDetail(page, () -> versions(project),
                releases -> page.showVersions(releases,
                        releases.isEmpty() ? "No compatible versions found." : "Compatible with this instance"),
                () -> page.showVersions(List.of(), "Compatible versions could not be loaded."));
    }

    private void backToResults() {
        views.show(this, "catalog");
        remove(detailView);
        detailView = null;
        detailProject = null;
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
                    strings(metadata.get("categories")), strings(metadata.get("loaders")),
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
        return date.length() >= 10 ? type + "  ·  " + date.substring(0, 10) : type;
    }

    private static String compatibility(List<String> games, List<String> loaders) {
        var values = new ArrayList<String>();
        if (!games.isEmpty()) values.add(String.join(", ", games.stream().limit(8).toList()));
        if (!loaders.isEmpty()) values.add(String.join(", ", loaders));
        return String.join("  ·  ", values);
    }

    private static List<String> strings(Object value) {
        if (!(value instanceof List<?> list)) return List.of();
        return list.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }

    private static String authors(Map<?, ?> project) {
        return objects(project.get("authors")).stream().map(author -> string(author, "name"))
                .filter(name -> !name.isBlank()).limit(3).collect(java.util.stream.Collectors.joining(", "));
    }

    private void install(Project project) {
        if (installed.containsKey(project)) return;
        run("Installing " + project.title() + "…", () -> {
            Path existing = findInstalled(List.of(project)).get(project);
            if (existing != null) return new InstallResult(existing, "Already installed: " + project.title());
            Download file = project.provider().equals("Modrinth") ? modrinthFile(project) : curseFile(project);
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
            return new InstallResult(target, "Installed " + name);
        }, completed -> {
            installed.put(project, completed.destination());
            JButton button = resultButtons.get(project);
            if (button != null) button.setText("✓ Installed");
            status.setText(completed.message());
            refresh.run();
        });
    }

    void refreshInstalled() {
        if (busy || resultButtons.isEmpty()) return;
        var projects = new ArrayList<>(resultButtons.keySet());
        if (detailProject != null && !projects.contains(detailProject)) projects.add(detailProject);
        String previous = status.getText();
        run("Checking installed content…", () -> findInstalled(projects), matches -> {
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

    private Download modrinthFile(Project project) throws Exception {
        var versions = modrinthVersions(project);
        if (versions.isEmpty()) throw new IOException("No compatible version is available.");
        var files = objects(versions.getFirst().get("files"));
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

    private void updateControls() {
        search.setEnabled(!busy);
        provider.setEnabled(!busy);
        category.setEnabled(!busy);
        resultButtons.forEach((project, button) -> {
            boolean present = installed.containsKey(project);
            button.setText(present ? "✓ Installed" : "Install");
            button.setEnabled(!busy && !present);
        });
        if (!busy && loadingCard != null && loadingCard.getParent() == results) {
            // The search failed: show the reason in the same card style instead of an endless "Searching".
            results.removeAll();
            results.add(stateCard("Could not load results", status.getText().isBlank()
                    ? "Check your connection and try again." : status.getText(), false));
            results.add(Box.createVerticalGlue());
            results.revalidate();
            results.repaint();
            loadingCard = null;
        }
        paging.removeAll();
        int pages = (total + PAGE_SIZE - 1) / PAGE_SIZE;
        if (pages > 1) {
            if (page > 0) paging.add(pageButton("Previous", false, () -> search(page - 1, appliedQuery)));
            int start = Math.max(0, Math.min(page - 2, pages - 5));
            for (int index = start; index < Math.min(start + 5, pages); index++) {
                int destination = index;
                JButton number = pageButton(String.valueOf(index + 1), index == page,
                        () -> search(destination, appliedQuery));
                number.setEnabled(!busy && index != page);
                paging.add(number);
            }
            if (start + 5 < pages) {
                JLabel more = new JLabel("…");
                more.setFont(Glass.body(true, 12));
                more.setForeground(Glass.c(Glass.SUB));
                more.setPreferredSize(new Dimension(18, 34));
                more.setHorizontalAlignment(SwingConstants.CENTER);
                paging.add(more);
                paging.add(pageButton(String.valueOf(pages), false, () -> search(pages - 1, appliedQuery)));
            }
            if (page + 1 < pages) paging.add(pageButton("Next", false, () -> search(page + 1, appliedQuery)));
        }
        paging.revalidate();
        paging.repaint();
    }

    private JButton pageButton(String text, boolean current, Runnable action) {
        JButton button = new Pill(text, current ? Pill.PAGE_CURRENT : Pill.PAGE, action);
        int width = button.getFontMetrics(button.getFont()).stringWidth(text) + 28;
        button.setPreferredSize(new Dimension(Math.max(34, width), 34));
        return button;
    }

    private static final class ResultsList extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 22; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(22, visible.height - 22);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private void updateDetailInstall() {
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
                }
            }
        }.execute();
    }

    // ------------------------------------------------------------------ purple glass pieces (look only)

    /** The landscape header: the valley photo (true colours) in a 28px glass card with the design's dark fade. */
    private static final class Banner extends JPanel {
        private java.awt.image.BufferedImage photo;
        private int photoW, photoH;

        Banner() {
            super(new BorderLayout(0, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(26, 24, 20, 24));
            setPreferredSize(new Dimension(600, 190));
        }

        @Override protected void paintComponent(Graphics graphics) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            Graphics2D g = Glass.aa(graphics);
            var shape = new java.awt.geom.RoundRectangle2D.Float(0, 0, w, h, 56, 56);
            Shape old = g.getClip();
            g.clip(shape);
            if (photo == null || photoW != w || photoH != h) {
                photoW = w;
                photoH = h;
                photo = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D p = photo.createGraphics();
                p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                Icon landscape = LaunchBanner.thumbnail(w + 28, h + 28, 1);
                if (landscape != null) landscape.paintIcon(this, p, -14, -14);
                else { p.setColor(Glass.raw(0xFF28125A)); p.fillRect(0, 0, w, h); }
                p.dispose();
            }
            g.drawImage(photo, 0, 0, null);
            g.setPaint(new LinearGradientPaint(0, 0, w, 0, new float[]{0f, .7f, 1f},
                    new Color[]{Glass.c(0xE6160934), Glass.c(0x59160934), Glass.c(0x1A160934)}));
            g.fillRect(0, 0, w, h);
            g.setClip(old);
            g.setColor(Glass.c(0x33FFFFFF));
            g.draw(new java.awt.geom.RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 55, 55));
            g.clip(shape);
            g.setColor(Glass.c(0x59FFFFFF));
            g.draw(new java.awt.geom.RoundRectangle2D.Float(.5f, 1.5f, w - 1, h - 2, 55, 55));
            g.dispose();
        }
    }

    /** The search input (.inp): dark glass field, magnifier, and a "Search mods" style hint while empty. */
    private static final class SearchField extends JTextField {
        private java.util.function.Supplier<String> hint = () -> "Search";

        SearchField() {
            setOpaque(false);
            setFont(Glass.body(false, 13));
            setForeground(Glass.c(Glass.INK));
            setCaretColor(Glass.c(Glass.INK));
            setSelectionColor(Glass.c(0xFF6D28D9));
            setSelectedTextColor(Glass.c(Glass.INK));
            setBorder(BorderFactory.createEmptyBorder(0, 40, 0, 14));
            setPreferredSize(new Dimension(160, 44));
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent event) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent event) { repaint(); }
            });
        }

        void hint(java.util.function.Supplier<String> hint) { this.hint = hint; }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            int w = getWidth(), h = getHeight();
            Glass.input(g, 0, 0, w, h, 12, isFocusOwner());
            g.setColor(Glass.c(Glass.MUTED));
            g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int cy = h / 2;
            g.drawOval(15, cy - 7, 11, 11);
            g.drawLine(24, cy + 2, 28, cy + 6);
            if (getText().isEmpty()) {
                g.setFont(getFont());
                FontMetrics metrics = g.getFontMetrics();
                String text = fit(hint.get(), metrics, w - 54);
                g.drawString(text, 40, (h - metrics.getHeight()) / 2 + metrics.getAscent());
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /** The Landscape / Compact switch drawn as the design's chip (glows a little when hovered). */
    private static final class ChipToggle extends JToggleButton {
        ChipToggle(String text, boolean selected) {
            super(text, selected);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setFont(Glass.body(true, 11));
            setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics metrics = getFontMetrics(getFont());
            return new Dimension(metrics.stringWidth(getText()) + 20, metrics.getHeight() + 8);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            int w = getWidth(), h = getHeight();
            Glass.chip(g, 0, 0, w, h);
            if (getModel().isRollover()) Glass.hover(g, 0, 0, w, h, 8, 1);
            if (isFocusOwner()) {
                g.setColor(Glass.c(0xCCC4B5FD));
                g.draw(new java.awt.geom.RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 15, 15));
            }
            centred(g, getText(), getFont(), Glass.c(Glass.INK), w, h);
            g.dispose();
        }
    }

    /** A result row (.glass, 18px corners) that brightens a little under the mouse. */
    private static final class ResultCard extends JPanel {
        private boolean hover;

        ResultCard() {
            super(new BorderLayout(14, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
            var watch = new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent event) { set(true); }
                @Override public void mouseExited(java.awt.event.MouseEvent event) { set(getMousePosition(true) != null); }
            };
            addMouseListener(watch);
            addContainerListener(new java.awt.event.ContainerAdapter() {
                @Override public void componentAdded(java.awt.event.ContainerEvent event) { listen(event.getChild(), watch); }
            });
        }

        private static void listen(Component component, java.awt.event.MouseListener watch) {
            component.addMouseListener(watch);
            if (component instanceof Container container) for (Component child : container.getComponents()) listen(child, watch);
        }

        private void set(boolean value) {
            if (hover == value) return;
            hover = value;
            repaint();
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            Glass.glass(g, 0, 0, getWidth(), getHeight(), 18, false, false);
            if (hover) Glass.hover(g, 0, 0, getWidth(), getHeight(), 18, .6f);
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
            Graphics2D g = Glass.aa(graphics);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            float r = size * 14f / 52f;
            var shape = new java.awt.geom.RoundRectangle2D.Float(0, 0, size, size, r * 2, r * 2);
            g.setColor(Glass.c(0x261A0B3D));
            g.fill(shape);
            Icon icon = ContentIcons.remote(url, this);
            if (icon != null) {
                Graphics2D p = (Graphics2D) g.create();
                p.clip(shape);
                double scale = (double) size / Math.max(1, icon.getIconWidth());
                p.scale(scale, scale);
                icon.paintIcon(this, p, 0, 0);
                p.dispose();
            }
            g.setColor(Glass.c(0x4DFFFFFF));
            g.draw(new java.awt.geom.RoundRectangle2D.Float(.5f, .5f, size - 1, size - 1, r * 2 - 1, r * 2 - 1));
            g.dispose();
        }
    }

    /**
     * Install and page buttons. INSTALL: the primary gradient while it can be pressed, a faded glass button once the
     * project is installed (or while busy). PAGE: the design's dark .fl chip; PAGE_CURRENT: the primary face.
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
            setFont(Glass.body(true, kind == INSTALL ? 13 : 12));
            setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getModel().addChangeListener(event -> { if (isShowing()) fade.start(); });
            addActionListener(event -> action.run());
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Glass.aa(graphics);
            int w = getWidth(), h = getHeight();
            float r = kind == INSTALL ? Math.min(14, h / 2f) : 12;
            if (getModel().isPressed()) {
                g.translate(w * .015, h * .015);
                g.scale(.97, .97);
            }
            Color text = Glass.c(Glass.INK);
            if (kind == PAGE_CURRENT || (kind == INSTALL && isEnabled())) {
                Glass.primary(g, 0, 0, w, h, r, hover, true);
            } else if (kind == INSTALL) {
                Composite old = g.getComposite();
                g.setComposite(AlphaComposite.SrcOver.derive(.6f));
                Glass.glass(g, 0, 0, w, h, r, false, false);
                g.setComposite(old);
                text = Glass.c(getText().startsWith("✓") ? Glass.TEXT : Glass.SUB);
            } else {
                var shape = new java.awt.geom.RoundRectangle2D.Float(0, 0, w, h, r * 2, r * 2);
                g.setColor(Glass.c(0x991A0B3D));
                g.fill(shape);
                g.setColor(Glass.c(0x33FFFFFF));
                g.draw(new java.awt.geom.RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, r * 2 - 1, r * 2 - 1));
                Glass.hover(g, 0, 0, w, h, r, hover);
                if (!isEnabled()) text = Glass.c(Glass.MUTED);
            }
            if (isFocusOwner()) {
                g.setColor(Glass.c(0xCCC4B5FD));
                g.draw(new java.awt.geom.RoundRectangle2D.Float(1.5f, 1.5f, w - 3, h - 3, r * 2 - 3, r * 2 - 3));
            }
            centred(g, getText(), getFont(), text, w, h);
            g.dispose();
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
        String dots = "…";
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + dots) > width) end--;
        return end == 0 ? "" : text.substring(0, end).stripTrailing() + dots;
    }
}
