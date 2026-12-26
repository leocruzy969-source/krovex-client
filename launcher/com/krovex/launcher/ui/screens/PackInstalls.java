package com.krovex.launcher.ui.screens;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.model.InstallationStore;
import com.krovex.launcher.modpack.PackDownloads;
import com.krovex.launcher.ui.ExportToast;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * The modpack installs that are running and the instances that came from Modrinth packs. An install belongs to the
 * launcher window, not to the page it was started on: leaving Explore, switching theme or opening an instance never
 * stops it, only its Cancel button (or closing the launcher after a question) does. Pages listen with
 * {@link #listen} while they are on screen. Everything here runs on the event thread except the downloads.
 */
public final class PackInstalls {
    /** What the launcher window gives: the instances, how to open an instance, and "the list changed". */
    public interface Host {
        InstallationStore store();
        JFrame frame();
        void open(Installation installation);
        void changed();
    }

    /** One running job (an install, or the update of a pack instance). */
    static final class Job implements ModrinthPacks.Progress {
        final String key;
        private volatile boolean cancelled;
        private volatile ExportToast toast;
        private long shown;
        private String last = "";
        private final String name;
        /** The question about missing files that waits for its answer, and its window while that is open. */
        private volatile CompletableFuture<ModrinthPacks.Answer> question;
        private javax.swing.JDialog window;
        /** How many files the player went on without. */
        private volatile int without;

        private Job(String key, String name) { this.key = key; this.name = name; }

        void cancel() {
            if (cancelled) return;
            cancelled = true;
            ExportToast card = toast;
            if (card != null) {
                card.action(null, null, null);
                card.step("Cancelling\u2026", 0);
            }
            CompletableFuture<ModrinthPacks.Answer> open = question;
            if (open != null) open.complete(ModrinthPacks.Answer.CANCEL);
        }

        @Override public boolean cancelled() { return cancelled; }

        /** Shows the list and waits. Closing the window is no answer (the card keeps a button that opens it again), closing the card too means Cancel. */
        @Override public ModrinthPacks.Answer missing(List<PackDownloads.Item> files, int count, boolean without) throws InterruptedException {
            JFrame frame = host == null ? null : host.frame();
            if (frame == null) return null;
            CompletableFuture<ModrinthPacks.Answer> waits = question = new CompletableFuture<>();
            if (cancelled) return ModrinthPacks.Answer.CANCEL;
            SwingUtilities.invokeLater(() -> ask(frame, waits, files, count, without));
            ModrinthPacks.Answer answer = null;
            try {
                while (answer == null) {
                    try {
                        answer = waits.get(700, TimeUnit.MILLISECONDS);
                    } catch (TimeoutException notYet) {
                        SwingUtilities.invokeLater(() -> {
                            if (window == null && (toast == null || !toast.isOpen())) waits.complete(ModrinthPacks.Answer.CANCEL);
                        });
                    }
                }
            } catch (ExecutionException broken) {
                return null;
            } finally {
                question = null;
            }
            if (answer == ModrinthPacks.Answer.WITHOUT) this.without = files.size();
            SwingUtilities.invokeLater(() -> {
                if (window != null) window.dispose();                       // cancelled from the card or by closing the launcher
                if (!cancelled && toast != null) toast.action("Cancel", "close", this::cancel);
            });
            return answer;
        }

        private void ask(JFrame frame, CompletableFuture<ModrinthPacks.Answer> waits, List<PackDownloads.Item> files, int count, boolean without) {
            if (waits.isDone() || window != null) return;
            if (toast == null || !toast.isOpen()) toast = ExportToast.show(frame, "Modpack", name);
            toast.step(files.size() + (files.size() == 1 ? " file is missing" : " files are missing"), 0);
            toast.action("Choose", "warn", () -> ask(frame, waits, files, count, without));
            window = ImportParts.ask(frame, name, files, count, without, answer -> {
                window = null;
                if (answer != null) waits.complete(answer);
            });
            window.setVisible(true);                            // returns when it is closed
        }

        @Override public void at(String what, long done, long total) {
            ExportToast card = toast;
            if (card == null || cancelled) return;
            long now = System.nanoTime();                       // at most about 20 repaints a second
            String text = what == null ? "" : what;
            if (text.equals(last) && done < total && now - shown < 50_000_000L) return;
            shown = now;
            last = text;
            double part = total <= 0 ? 0 : Math.min(1.0, (double) done / total);
            card.step(text, part);
        }
    }

    private static Host host;
    private static final Map<String, Job> JOBS = new LinkedHashMap<>();
    private static final List<Runnable> LISTENERS = new ArrayList<>();
    private static Map<String, List<Made>> made = Map.of();        // project id -> instances made from it
    private static int scan;

    /** An instance made from a pack, and which version of it. */
    record Made(Installation instance, ModrinthPacks.Origin origin) { }

    private PackInstalls() { }

    public static void setHost(Host value) {
        host = value;
        refreshInstalled();
    }

    /** The Modpacks half of the Explore tab, without an instance. {@code other}: another type was picked ("MOD", ...). */
    public static JComponent browse(Consumer<String> other, Runnable back) {
        ExplorePanel panel = new ExplorePanel(null, () -> { }, back);
        panel.withoutInstance(other);
        return panel;
    }

    /** The type pills of Explore for the page that asks for an instance first (Mods selected or the one given). */
    public static JComponent typePills(String selected, Consumer<String> picked) {
        return ExplorePanel.typePills(selected, picked);
    }

    // ------------------------------------------------------------------ state for the pages

    static void listen(Runnable listener) { if (!LISTENERS.contains(listener)) LISTENERS.add(listener); }
    static void unlisten(Runnable listener) { LISTENERS.remove(listener); }
    private static void tell() { for (Runnable listener : List.copyOf(LISTENERS)) listener.run(); }

    static boolean installing(String projectId) { return JOBS.containsKey(projectId); }
    public static boolean running() { return !JOBS.isEmpty(); }
    /** Stops every running install and update (used when the launcher closes). */
    public static void cancelAll() { for (Job job : JOBS.values()) job.cancel(); }

    /** The instance made from this pack that was played last; null when there is none. */
    static Made installed(String projectId) {
        List<Made> all = made.get(projectId);
        if (all == null) return null;
        Made best = null;
        for (Made one : all) if (best == null || one.instance().lastPlayedEpochMs() > best.instance().lastPlayedEpochMs()) best = one;
        return best;
    }

    static boolean installed(String projectId, String versionId) {
        for (Made one : made.getOrDefault(projectId, List.of())) if (versionId.equals(one.origin().version())) return true;
        return false;
    }

    /** Reads which instances came from Modrinth packs again (small files, off the event thread). */
    static void refreshInstalled() {
        if (host == null) return;
        int mine = ++scan;
        List<Installation> all = new ArrayList<>(host.store().all());
        Thread.ofVirtual().name("krovex-pack-origins").start(() -> {
            Map<String, List<Made>> found = new HashMap<>();
            for (Installation one : all) {
                try {
                    ModrinthPacks.Origin origin = ModrinthPacks.origin(one);
                    if (origin != null) found.computeIfAbsent(origin.project(), k -> new ArrayList<>()).add(new Made(one, origin));
                } catch (RuntimeException unreadable) {
                    // that instance just gets no mark
                }
            }
            SwingUtilities.invokeLater(() -> {
                if (mine != scan) return;
                made = found;
                tell();
            });
        });
    }

    /** The list of instances has another one: the pages that show it are made again. */
    static void listChanged() { if (host != null) host.changed(); }

    /** Opens an instance (not one that was deleted while its card or mark was still showing). */
    static void open(Installation installation) {
        if (host == null) return;
        if (host.store().all().contains(installation)) host.open(installation); else refreshInstalled();
    }

    // ------------------------------------------------------------------ choosing a version

    /** The version Install takes for the Minecraft version and loader picked in the filters (null = any); null when none fits. */
    static ModrinthPacks.PackVersion pick(List<ModrinthPacks.PackVersion> versions, String minecraft, String loader) {
        return ModrinthPacks.recommended(versions.stream()
                .filter(version -> minecraft == null || version.gameVersions().contains(minecraft))
                .filter(version -> loader == null || version.loaders().stream().anyMatch(loader::equalsIgnoreCase)).toList());
    }

    /** True when Krovex Client's menu and modules work there (other packs install and play too, without them). */
    static boolean krovexReady(List<String> games, List<String> loaders) {
        return loaders.contains("fabric") && games.stream().anyMatch(game ->
                com.krovex.launcher.launch.ManagedClientMod.supports(game, Installation.Loader.FABRIC));
    }

    /** The newest Minecraft version of a list ("" when it is empty). */
    static String newest(List<String> games) {
        String best = "";
        for (String game : games) if (game.matches("\\d+(\\.\\d+)*") && (best.isEmpty() || newer(game, best) > 0)) best = game;
        return best.isEmpty() && !games.isEmpty() ? games.getLast() : best;
    }

    private static int newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length && x[i].matches("\\d{1,9}") ? Integer.parseInt(x[i]) : 0;
            int q = i < y.length && y[i].matches("\\d{1,9}") ? Integer.parseInt(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    // ------------------------------------------------------------------ jobs

    /**
     * Installs a pack as a new instance. {@code chosen} null = the best version for the filters. {@code says} gets the
     * lines for the page that asked (it may be gone by then, which is fine).
     */
    static void install(String projectId, String title, String icon, ModrinthPacks.PackVersion chosen,
                        String minecraft, String loader, Consumer<String> says) {
        if (host == null || JOBS.containsKey(projectId)) return;
        Host at = host;
        start(projectId, "Installing modpack", title, job -> {
            ModrinthPacks.PackVersion version = chosen;
            if (version == null) {
                job.at("Finding the newest version", 0, 0);
                version = pick(ModrinthPacks.versions(projectId), minecraft, loader);
                if (version == null) throw new IOException("This pack has no version for "
                        + (minecraft == null ? "that loader." : "Minecraft " + minecraft + ". Open View to see its other versions."));
            }
            return ModrinthPacks.install(at.store(), projectId, title, icon, version, job);
        }, (job, installation) -> {
            refreshInstalled();
            String done = installation.name() + " is ready to play.";
            card(job, title).finished("Modpack installed", job.without == 0 ? "Ready to play."
                    : job.without + (job.without == 1 ? " file is" : " files are") + " missing.", "Open instance", "arrowRight", () -> open(installation));
            says.accept(done);
            at.changed();
        }, (job, problem) -> {
            if (problem == null) {
                card(job, title).stopped("Install cancelled", "Nothing was kept.");
                says.accept("Install cancelled. Nothing was kept.");
            } else {
                card(job, title).failed("Install failed", problem);
                says.accept("Could not install " + title + ": " + problem);
            }
        });
    }

    interface Work<T> { T run(Job job) throws Exception; }
    interface Finish<T> { void with(Job job, T result); }

    /**
     * Runs a job off the event thread with its progress card and Cancel button. {@code failed} gets null when it was
     * cancelled, a sentence otherwise. Both ends run on the event thread, also when the page has long been closed.
     */
    static <T> Job start(String key, String heading, String name, Work<T> work, Finish<T> done, Finish<String> failed) {
        Job job = new Job(key, name);
        JOBS.put(key, job);
        JFrame frame = host == null ? null : host.frame();
        if (frame != null) {
            job.toast = ExportToast.show(frame, heading, name);
            job.toast.action("Cancel", "close", job::cancel);
        }
        tell();
        Thread.ofVirtual().name("krovex-modpack-" + key).start(() -> {
            T result = null;
            Throwable problem = null;
            try { result = work.run(job); }
            catch (Throwable error) { problem = error; }
            T value = result;
            Throwable error = problem;
            SwingUtilities.invokeLater(() -> {
                JOBS.remove(key);
                try {
                    if (error == null) done.with(job, value);
                    else failed.with(job, job.cancelled || error instanceof InterruptedException ? null : describe(error));
                } finally {
                    tell();
                }
            });
        });
        return job;
    }

    /** The job's card, or a new one when the player closed it meanwhile (the end is worth telling). */
    static Card card(Job job, String name) {
        ExportToast card = job.toast;
        if (card != null && !card.isOpen() && host != null) card = job.toast = ExportToast.show(host.frame(), "Modpack", name);
        return new Card(card);
    }

    /** The end of a job on its card; does nothing without a window. */
    record Card(ExportToast toast) {
        void finished(String heading, String text, String label, String icon, Runnable action) {
            if (toast == null) return;
            toast.done(heading, text);
            toast.action(label, icon, action);
        }
        void stopped(String heading, String text) {
            if (toast == null) return;
            toast.action(null, null, null);
            toast.stopped(heading, text);
        }
        void failed(String heading, String text) {
            if (toast == null) return;
            toast.action(null, null, null);
            toast.failed(heading, text);
        }
    }

    static String describe(Throwable error) {
        String text = error instanceof Exception known ? ModrinthPacks.describe(known) : null;
        return text == null || text.isBlank() ? "Something went wrong." : text;
    }

    /** "fabric" -> "Fabric", "neoforge" -> "NeoForge". */
    static String loaderName(String loader) {
        return switch (loader.toLowerCase(Locale.ROOT)) {
            case "fabric" -> "Fabric";
            case "forge" -> "Forge";
            case "neoforge" -> "NeoForge";
            case "quilt" -> "Quilt";
            default -> loader;
        };
    }
}
