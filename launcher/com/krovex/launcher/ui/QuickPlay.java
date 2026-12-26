package com.krovex.launcher.ui;

import com.krovex.launcher.model.Installation;
import com.krovex.launcher.network.VersionMetadata;

import java.net.IDN;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Starting an instance straight into a server (the instance page's Servers tab and desktop icons).
 *
 * <p>The address reaches the game as a normal start argument ({@code --quickPlayMultiplayer} from Minecraft 1.20 on,
 * {@code --server} / {@code --port} before). GameLauncher has no room for it, so the launch thread leaves it here with
 * {@link #wish} right before it calls GameLauncher and LaunchArgumentBuilder picks it up on that same thread. A wish
 * belongs to one launch thread and is dropped when that launch ends, so it can never reach a later, normal start.
 *
 * <p>Everything that comes from outside (typed, servers.dat, command line, another launcher) goes through
 * {@link #address} and {@link #instanceId}.
 */
public final class QuickPlay {
    private QuickPlay() {}

    public static final String PLAY = "--play", SERVER = "--server";

    // ------------------------------------------------------------------ what counts as an address

    private static final Pattern HOST = Pattern.compile(
            "[A-Za-z0-9_](?:[A-Za-z0-9_-]{0,61}[A-Za-z0-9_])?(?:\\.[A-Za-z0-9_](?:[A-Za-z0-9_-]{0,61}[A-Za-z0-9_])?)*\\.?");
    private static final Pattern IPV6 = Pattern.compile("\\[[0-9A-Fa-f:.]{2,45}]");
    private static final Pattern PARTS = Pattern.compile("(\\[[^\\[\\]]*]|[^:\\[\\]]*)(?::([0-9]{1,5}))?");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,79}");

    /**
     * The address as the game wants it (host or host:port), or null when it is not one. A host is letters, digits, dots,
     * dashes and underscores (or an IPv6 address in square brackets), so it can never look like a start argument.
     */
    public static String address(String text) {
        if (text == null) return null;
        String t = text.strip();
        if (t.isEmpty() || t.length() > 255) return null;
        Matcher m = PARTS.matcher(t);
        if (!m.matches()) return null;
        String host = m.group(1), port = m.group(2);
        if (port != null && (Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535)) return null;
        if (host.startsWith("[")) {
            if (!IPV6.matcher(host).matches()) return null;
        } else {
            if (host.chars().anyMatch(c -> c > 127)) {
                try { host = IDN.toASCII(host); } catch (IllegalArgumentException e) { return null; }     // a name in another alphabet
            }
            if (host.length() > 253 || !HOST.matcher(host).matches()) return null;
            // a friend's hosted world only has a made-up name inside the game: nothing outside it can join that
            String plain = host.toLowerCase(Locale.ROOT);
            if (plain.endsWith(".krovex-world") || plain.endsWith(".krovex-world.")) return null;
        }
        return port == null ? host : host + ":" + port;
    }

    /** An instance id by its pattern (whether the instance exists is checked by the window), or null. */
    static String instanceId(String text) { return text != null && ID.matcher(text).matches() ? text : null; }

    // ------------------------------------------------------------------ one start, one address

    private record Wish(String address, Thread launch) {}
    private static final Map<String, Wish> WISHES = new ConcurrentHashMap<>();

    /** Called on the launch thread: this start joins {@code address} (null = a normal start). */
    public static void wish(String instanceId, String address) {
        String checked = address(address);
        if (checked == null) WISHES.remove(instanceId);
        else WISHES.put(instanceId, new Wish(checked, Thread.currentThread()));
    }

    /** The address this very launch asked for, once; null for every other start. */
    static String take(String instanceId) {
        Wish wish = WISHES.get(instanceId);
        return wish != null && wish.launch() == Thread.currentThread() && WISHES.remove(instanceId, wish) ? wish.address() : null;
    }

    /** The launch thread is done (started, failed or stopped): nothing stays behind. */
    public static void forget(String instanceId) { take(instanceId); }

    /** Adds the join arguments to the game's own ones when this launch asked for a server. */
    public static void addTo(List<String> gameArgs, VersionMetadata metadata, Installation installation) {
        String address = take(installation.id());
        if (address != null) gameArgs.addAll(arguments(address, knowsQuickPlay(metadata, installation.minecraftVersion())));
    }

    static List<String> arguments(String address, boolean quickPlay) {
        if (quickPlay) return List.of("--quickPlayMultiplayer", address);
        int colon = address.endsWith("]") ? -1 : address.lastIndexOf(':');
        return List.of("--server", colon < 0 ? address : address.substring(0, colon),
                "--port", colon < 0 ? "25565" : address.substring(colon + 1));
    }

    /** Minecraft 1.20 and newer. The version's own argument list says so; without one its number decides. */
    static boolean knowsQuickPlay(VersionMetadata metadata, String minecraft) {
        if (metadata != null && metadata.usesStructuredArguments()
                && String.valueOf(metadata.gameArguments()).contains("--quickPlayMultiplayer")) return true;
        return knowsQuickPlay(minecraft);
    }

    static boolean knowsQuickPlay(String minecraft) {
        String version = minecraft == null ? "" : minecraft.strip();
        Matcher snapshot = Pattern.compile("(\\d{2})w(\\d{2}).*").matcher(version);
        if (snapshot.matches()) return Integer.parseInt(snapshot.group(1)) * 100 + Integer.parseInt(snapshot.group(2)) >= 2314;
        Matcher release = Pattern.compile("(\\d{1,4})\\.(\\d{1,4}).*").matcher(version);
        return release.matches() && (Integer.parseInt(release.group(1)) > 1 || Integer.parseInt(release.group(2)) >= 20);
    }

    // ------------------------------------------------------------------ a start asked for from outside

    /** "Start this instance", with a server to join or null. Both are already checked by their pattern. */
    public record Play(String instance, String server) {
        /** The launcher arguments a desktop icon carries. Nothing in them ever needs quotes. */
        public String arguments() { return PLAY + " " + instance + (server == null ? "" : " " + SERVER + " " + server); }

        /** One line for a launcher that is already open (a tab never is part of a file path). */
        String wire() { return "play\t" + instance + "\t" + (server == null ? "" : server); }
    }

    /** {@code --play <instance id> [--server <address>]} among the program arguments, or null (also when a part is wrong). */
    public static Play fromArgs(String[] args) {
        if (args == null) return null;
        String instance = null, server = null;
        for (int i = 0; i + 1 < args.length; i++) {
            if (PLAY.equals(args[i])) instance = args[++i];
            else if (SERVER.equals(args[i])) server = args[++i];
        }
        return checked(instance, server);
    }

    static Play fromWire(String line) {
        if (line == null || !line.startsWith("play\t")) return null;
        String[] parts = line.split("\t", -1);
        return parts.length != 3 ? null : checked(parts[1], parts[2].isEmpty() ? null : parts[2]);
    }

    static Play checked(String instance, String server) {
        String id = instanceId(instance), address = address(server);
        return id == null || (server != null && address == null) ? null : new Play(id, address);
    }
}
