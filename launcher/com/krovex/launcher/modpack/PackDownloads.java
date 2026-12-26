package com.krovex.launcher.modpack;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Gets the files a modpack names. One file that cannot be had never stops the others: {@link #get} brings what it can and
 * says for the rest why not, so the player can decide.
 *
 * Six files at a time; every file up to three times, each time from all its addresses; checked against the pack's SHA-1 and
 * SHA-512 before it counts; only https and only the sites a .mrpack may name (a pack file the player picked may name others). A server that stops sending is given up after
 * {@link #STALL} ms, and a cancel ends the running downloads at once.
 */
public final class PackDownloads {
    /** Why a file is missing, as the player reads it. */
    public enum Reason {
        NOT_FOUND("Not found: the file was taken down", true),
        NO_CONNECTION("No connection to the server", true),
        WRONG_CHECKSUM("Wrong checksum: the file arrived damaged or changed", true),
        BLOCKED("Blocked by the server", true),
        SERVER("The server has a problem right now", true),
        DISK("Could not be saved: disk full or virus scanner?", true),
        SITE("Blocked: the pack names an address Krovex does not download from", false),
        NO_CHECKSUM("Blocked: the pack gives no checksum for it", false),
        NAME("Blocked: the pack gives it a name or folder that is not allowed", false);

        public final String text;
        /** False = another try cannot change anything. */
        public final boolean retry;

        Reason(String text, boolean retry) {
            this.text = text;
            this.retry = retry;
        }
    }

    /** One file of the pack. {@link #source} = where the checked download lies, null = not there (yet). */
    public static final class Item {
        public final String path;
        public final List<String> urls;
        public final long size;
        final String sha512;
        private String sha1;
        private volatile Path source;
        private volatile Reason reason;

        /** Checksums may be null or nonsense: a file without a usable one is never downloaded. */
        public Item(String path, List<String> urls, Object sha1, Object sha512, long size) { this(path, urls, sha1, sha512, size, false); }

        /** {@code anySite}: also other https sites. For a pack file the player picked; the checksum still has to be right. */
        Item(String path, List<String> urls, Object sha1, Object sha512, long size, boolean anySite) {
            this.path = path;
            this.urls = urls.stream().map(PackDownloads::address).filter(url -> allowed(url) || anySite && site(url)).distinct().toList();
            this.sha1 = hex(sha1, 40);
            this.sha512 = hex(sha512, 128);
            this.size = Math.max(0, size);
            if (this.urls.isEmpty()) reason = Reason.SITE;
            else if (this.sha1.isEmpty() && this.sha512.isEmpty()) reason = Reason.NO_CHECKSUM;
        }

        /** A file that is refused from the start. */
        public static Item refused(String path, Reason reason) {
            Item item = new Item(path, List.of(), null, null, 0);
            item.reason = reason;
            return item;
        }

        public String name() { return path.substring(path.replace('\\', '/').lastIndexOf('/') + 1); }
        /** Known for every file that was downloaded, also when the pack only gives a SHA-512. */
        public String sha1() { return sha1; }
        public Path source() { return source; }
        public boolean missing() { return source == null; }
        /** It was put into its place. */
        void moved(Path to) { source = to; }
        /** The download was fine, but it is not there any more or could not be put into its place. */
        void lost() { source = null; reason = Reason.DISK; }
        /** Null = nothing went wrong so far. */
        public Reason reason() { return reason; }
        public boolean canRetry() { return missing() && (reason == null || reason.retry); }
    }

    /** What the page shows meanwhile. Called from the thread that called {@link #get}. */
    public interface Watch {
        /** File {@code number} of {@code count}, {@code name} is one that is coming in now; bytes of all of them, total 0 = not known. */
        void at(int number, int count, String name, long bytes, long total);
        boolean cancelled();
    }

    /** The sites a .mrpack may name (Modrinth's own rule). */
    private static final Set<String> HOSTS = Set.of("cdn.modrinth.com", "github.com", "raw.githubusercontent.com", "gitlab.com");
    private static final int LANES = 6, TRIES = 3;
    /** After this many files in a row without any connection the rest is not waited for one by one. */
    private static final int OFFLINE_AFTER = 8;
    private static final long MAX_UNKNOWN = 4L << 30;
    static long STALL = 25_000;
    static long WAIT = 700;
    /** Tests only (set from the same package): addresses that start with this are allowed too. */
    static String testSite;

    private static final class Network {
        static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL).build();                   // never from https to http
    }

    private PackDownloads() { }

    // ------------------------------------------------------------------ addresses

    /** Some packs list addresses with bare spaces or brackets: those are written the way an address needs them. */
    public static String address(String url) {
        StringBuilder out = new StringBuilder();
        for (char c : url.strip().toCharArray()) {
            if (c <= 32 || "\"<>\\^`{|}[]".indexOf(c) >= 0) out.append(String.format("%%%02X", (int) c));
            else out.append(c);
        }
        try {
            return URI.create(out.toString()).toASCIIString();
        } catch (RuntimeException malformed) {
            return url;                                                        // refused by allowed()
        }
    }

    /** https and one of the allowed hosts, nothing else. */
    public static boolean allowed(String url) {
        if (testSite != null && url.startsWith(testSite)) return true;
        try {
            URI uri = URI.create(url);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && HOSTS.contains(PackFiles.low(uri.getHost()))
                    && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    /** https on a real site: a name with a dot, no bare number address and no computer of the home network. */
    static boolean site(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost() == null ? "" : PackFiles.low(uri.getHost());
            return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                    && host.matches("[a-z0-9.-]+\\.[a-z][a-z0-9-]*") && !host.matches(".*\\.(local|lan|home|internal|localhost)");
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    static String hex(Object value, int length) {
        String text = value == null ? "" : PackFiles.low(value.toString().strip());
        return text.matches("[0-9a-f]{" + length + "}") ? text : "";
    }

    // ------------------------------------------------------------------ getting them

    /** Bytes that came in for a file that is on its way, and when the last ones did. */
    private static final class Running {
        final Item item;
        final long since = System.nanoTime();
        volatile long bytes;
        volatile long last = System.nanoTime();
        volatile InputStream body;
        volatile boolean stalled;

        Running(Item item) { this.item = item; }
    }

    /** One try from one address that did not work. */
    private static final class Failed extends IOException {
        final Reason reason;
        final boolean forGood;
        final long wait;

        Failed(Reason reason, boolean forGood, long wait, Throwable cause) {
            super(reason.text, cause);
            this.reason = reason;
            this.forGood = forGood;
            this.wait = wait;
        }
    }

    /**
     * Gets every file that is still missing and can be tried, into {@code folder}. Returns the ones that are missing
     * afterwards, each with its reason, in the order of the pack. Throws InterruptedException when cancelled (no download
     * runs any more then), IOException only when nothing can work, like a full disk.
     */
    public static List<Item> get(List<Item> files, Path folder, Watch watch) throws IOException, InterruptedException {
        List<Item> open = files.stream().filter(Item::canRetry).toList();
        if (open.isEmpty()) return files.stream().filter(Item::missing).toList();
        long expected = open.stream().mapToLong(item -> item.size).sum();
        Files.createDirectories(folder);
        if (expected > 0 && Files.getFileStore(folder).getUsableSpace() < expected + (200L << 20)) {
            throw new IOException("There is not enough free space on the disk (" + (expected >> 20) + " MB needed).");
        }
        AtomicLong finished = new AtomicLong();
        AtomicInteger ended = new AtomicInteger(), offline = new AtomicInteger();
        Map<Item, Running> active = new ConcurrentHashMap<>();
        var lanes = Executors.newFixedThreadPool(Math.min(LANES, open.size()), Thread.ofPlatform().name("krovex-modpack-", 0).daemon().factory());
        try {
            List<CompletableFuture<Void>> jobs = new ArrayList<>();
            for (Item item : open) {
                jobs.add(CompletableFuture.runAsync(() -> {
                    if (offline.get() >= OFFLINE_AFTER) {
                        item.reason = Reason.NO_CONNECTION;
                        ended.incrementAndGet();
                        return;
                    }
                    Running run = new Running(item);
                    active.put(item, run);
                    try {
                        fetch(item, folder, run);
                        item.reason = null;
                        offline.set(0);
                        finished.addAndGet(Math.max(item.size, run.bytes));
                    } catch (Failed failed) {
                        item.reason = failed.reason;
                        if (failed.reason == Reason.NO_CONNECTION && !run.stalled) offline.incrementAndGet(); else offline.set(0);
                    } catch (InterruptedException stopped) {
                        // the cancel below
                    } finally {
                        active.remove(item);
                        ended.incrementAndGet();
                    }
                }, lanes));
            }
            var all = CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new));
            while (!all.isDone()) {
                if (watch.cancelled()) throw new InterruptedException("Cancelled.");
                long bytes = finished.get(), now = System.nanoTime();
                Running oldest = null;
                for (Running run : active.values()) {
                    bytes += run.bytes;
                    if (oldest == null || run.since < oldest.since) oldest = run;
                    InputStream body = run.body;
                    if (body != null && now - run.last > STALL * 1_000_000L) {
                        run.stalled = true;
                        run.body = null;
                        body.close();                                          // wakes the lane that waits for more
                    }
                }
                if (oldest != null) {
                    watch.at(Math.min(open.size(), ended.get() + 1), open.size(), oldest.item.name(),
                            expected == 0 ? bytes : Math.min(bytes, expected), expected);
                }
                try {
                    all.get(100, TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException goOn) {
                    // look again
                }
            }
            if (watch.cancelled()) throw new InterruptedException("Cancelled.");
        } finally {
            stop(lanes, active);
        }
        List<Item> missing = files.stream().filter(Item::missing).toList();
        if (!missing.isEmpty() && missing.stream().allMatch(item -> item.reason == Reason.DISK) && Files.getFileStore(folder).getUsableSpace() < (20L << 20)) {
            throw new IOException("There is not enough free space on the disk.");
        }
        return missing;
    }

    /** Ends the running downloads and waits until their files are closed, so the folder can be deleted. */
    private static void stop(java.util.concurrent.ExecutorService lanes, Map<Item, Running> active) {
        lanes.shutdownNow();
        boolean interrupted = Thread.interrupted();
        for (long until = System.nanoTime() + 8_000_000_000L; System.nanoTime() < until; ) {
            for (Running run : active.values()) {
                InputStream body = run.body;
                try {
                    if (body != null) body.close();
                } catch (IOException ignored) {
                    // it ends anyway
                }
            }
            try {
                if (lanes.awaitTermination(200, TimeUnit.MILLISECONDS)) break;
            } catch (InterruptedException again) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    private static void fetch(Item item, Path folder, Running run) throws Failed, InterruptedException {
        List<String> left = new ArrayList<>(item.urls);
        Failed worst = null;
        for (int round = 1; round <= TRIES && !left.isEmpty(); round++) {
            long wait = WAIT * round;
            for (String url : List.copyOf(left)) {
                try {
                    fetch(item, url, folder, run);
                    return;
                } catch (Failed failed) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Cancelled.");
                    // "not found" on one mirror says less than a damaged file on the other
                    if (worst == null || worst.reason == Reason.NOT_FOUND || failed.reason != Reason.NOT_FOUND) worst = failed;
                    if (failed.forGood) left.remove(url);
                    wait = Math.max(wait, failed.wait);
                } finally {
                    run.body = null;
                }
            }
            if (round < TRIES && !left.isEmpty()) {
                run.bytes = 0;
                Thread.sleep(wait);
            }
        }
        throw worst == null ? new Failed(Reason.SITE, true, 0, null) : worst;
    }

    private static void fetch(Item item, String url, Path folder, Running run) throws Failed, InterruptedException {
        run.bytes = 0;
        run.stalled = false;
        HttpResponse<InputStream> answer;
        try {
            answer = Network.CLIENT.send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "KrovexLauncher/0.1.0")
                    .timeout(Duration.ofMillis(STALL)).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException | RuntimeException noAnswer) {
            throw new Failed(Reason.NO_CONNECTION, false, 0, noAnswer);
        }
        Path part = null;
        try (InputStream in = answer.body()) {
            int code = answer.statusCode();
            if (code / 100 != 2) throw refused(code, answer);
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1"), sha512 = MessageDigest.getInstance("SHA-512");
            long limit = item.size > 0 ? item.size * 2 + (64L << 20) : MAX_UNKNOWN;     // some packs give a wrong size
            byte[] buffer = new byte[1 << 16];
            part = write(() -> Files.createTempFile(folder, "file-", ".part"));
            Path target = part;
            run.last = System.nanoTime();
            run.body = in;
            try (OutputStream out = write(() -> Files.newOutputStream(target))) {
                while (true) {
                    int read;
                    try {
                        read = in.read(buffer);
                    } catch (IOException broken) {
                        throw new Failed(Reason.NO_CONNECTION, false, 0, broken);
                    }
                    if (read < 0) break;
                    run.last = System.nanoTime();
                    sha1.update(buffer, 0, read);
                    sha512.update(buffer, 0, read);
                    write(() -> { out.write(buffer, 0, read); return null; });
                    run.bytes += read;
                    if (run.bytes > limit) throw new Failed(Reason.WRONG_CHECKSUM, false, 0, null);
                }
            }
            if (run.stalled && run.body == null) {                             // closed from outside, not at its end
                throw new Failed(Reason.NO_CONNECTION, false, 0, null);
            }
            String got = HexFormat.of().formatHex(sha1.digest());
            if (!item.sha1.isEmpty() && !item.sha1.equals(got)
                    || !item.sha512.isEmpty() && !item.sha512.equals(HexFormat.of().formatHex(sha512.digest()))) {
                throw new Failed(Reason.WRONG_CHECKSUM, false, 0, null);
            }
            Path done = folder.resolve(target.getFileName().toString().replaceFirst("\\.part$", ".done"));
            write(() -> { PackFiles.move(target, done); return null; });
            item.sha1 = got;
            item.source = done;
        } catch (Failed failed) {
            throw failed;
        } catch (NoSuchAlgorithmException | IOException other) {
            throw new Failed(other instanceof IOException ? Reason.NO_CONNECTION : Reason.DISK, false, 0, other);
        } finally {
            if (part != null && item.source == null) PackFiles.delete(part);
        }
    }

    private static Failed refused(int code, HttpResponse<?> answer) {
        if (code == 404 || code == 410) return new Failed(Reason.NOT_FOUND, true, 0, null);
        if (code == 401 || code == 403 || code == 451) return new Failed(Reason.BLOCKED, true, 0, null);
        long wait = 0;
        try {
            wait = Math.min(15, answer.headers().firstValueAsLong("Retry-After").orElse(0)) * 1000;
        } catch (NumberFormatException aDate) {
            // the usual wait then
        }
        return new Failed(Reason.SERVER, code / 100 == 4 && code != 408 && code != 429, wait, null);
    }

    private interface OnDisk<T> { T run() throws IOException; }

    private static <T> T write(OnDisk<T> work) throws Failed {
        try {
            return work.run();
        } catch (IOException disk) {
            throw new Failed(Reason.DISK, false, 0, disk);
        }
    }

    // ------------------------------------------------------------------ the list that stays with the instance

    /** In the game folder of an instance whose pack was not complete. Only for the player to read. */
    public static final String LIST = ".krovex-missing.txt";

    /** Notes down what is missing; without anything missing there is no file. */
    public static void saveList(Path game, String pack, List<Item> missing) throws IOException {
        Path file = game.resolve(LIST);
        if (missing.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add("Files of the modpack " + line(pack) + " that could not be downloaded (" + java.time.LocalDate.now() + "):");
        for (Item item : missing) {
            lines.add("");
            lines.add(line(item.path));
            lines.add("    " + (item.reason == null ? Reason.NO_CONNECTION : item.reason).text);
            if (!item.urls.isEmpty()) lines.add("    " + line(item.urls.get(0)));
        }
        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    private static String line(String text) { return text == null ? "" : text.replaceAll("\\p{Cntrl}+", " ").strip(); }

    /** "3 of 142 files could not be downloaded". */
    public static String headline(int missing, int count) {
        return missing + " of " + count + (count == 1 ? " file" : " files") + " could not be downloaded";
    }
}
