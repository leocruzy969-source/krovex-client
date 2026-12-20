package com.krovex.client.proxy;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.theme.json.Json;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The player's proxies (config/krovex-client/proxies.json) and which one is on. At most one proxy is on at a time; while
 * it is on, every server the game joins or pings goes through it ({@link ProxyRoute}). Read from the network threads, so
 * the list and the choice are swapped as a whole, never changed in place.
 * <p>
 * Passwords are kept on this PC only, scrambled (XOR + hex, prefix "x1:") so they are not readable at a glance. That is
 * not encryption: anyone with the file and this code can get them back, and the Proxy screen says so.
 */
public final class ProxyStore {
    private ProxyStore() {}

    public enum Type {
        SOCKS5("SOCKS5", 1080), SOCKS4("SOCKS4", 1080), HTTP("HTTP", 8080);
        public final String label;
        public final int port;
        Type(String label, int port) { this.label = label; this.port = port; }
        static Type of(Object o) {
            for (Type t : values()) if (t.name().equalsIgnoreCase(String.valueOf(o))) return t;
            return SOCKS5;
        }
    }

    /** One proxy. {@code user} and {@code pass} are empty when it needs no login (SOCKS4 has only a user id). */
    public record Proxy(String id, String name, Type type, String host, int port, String user, String pass) {
        public String address() { return (host.indexOf(':') >= 0 ? "[" + host + "]" : host) + ":" + port; }
        public boolean login() { return !user.isEmpty(); }
    }

    private static volatile List<Proxy> list;
    private static volatile String activeId = "";
    private static volatile boolean on;

    private static synchronized void load() {
        if (list != null) return;
        List<Proxy> out = new ArrayList<>();
        var file = KrovexConfigPaths.proxiesFile();
        try {
            Map<String, Object> root = Json.parseObject(ConfigFiles.readText(file));
            if (root.get("proxies") instanceof List<?> items) {
                for (Object item : items) {
                    if (!(item instanceof Map<?, ?> m)) continue;
                    String host = text(m.get("host")).strip();
                    int port = m.get("port") instanceof Number n ? n.intValue() : -1;
                    if (host.isEmpty() || port < 1 || port > 65535) continue;
                    String id = text(m.get("id"));
                    if (id.isEmpty()) id = UUID.randomUUID().toString();
                    out.add(new Proxy(id, text(m.get("name")), Type.of(m.get("type")), host, port, text(m.get("user")), unscramble(text(m.get("pass")))));
                }
            }
            on = Boolean.TRUE.equals(root.get("on"));
            activeId = text(root.get("active"));
        } catch (Exception e) {
            ConfigFiles.keepBroken(file, e);
            on = false;
            activeId = "";
        }
        list = List.copyOf(out);
    }

    private static String text(Object o) { return o instanceof String s ? s : ""; }

    /** All proxies, in the order they were added. */
    public static List<Proxy> all() { load(); return list; }

    public static Proxy byId(String id) {
        for (Proxy p : all()) if (p.id().equals(id)) return p;
        return null;
    }

    /** The proxy every connection goes through now, or null when the proxy is off. */
    public static Proxy active() {
        load();
        return on ? byId(activeId) : null;
    }

    /** The chosen proxy (on or off), or null. */
    public static Proxy chosen() { load(); return byId(activeId); }

    public static boolean isOn() { return active() != null; }

    /** Adds the proxy, or replaces the one with the same id. */
    public static synchronized void put(Proxy p) {
        load();
        List<Proxy> out = new ArrayList<>(list);
        int at = -1;
        for (int i = 0; i < out.size(); i++) if (out.get(i).id().equals(p.id())) at = i;
        if (at >= 0) out.set(at, p); else out.add(p);
        list = List.copyOf(out);
        if (activeId.isEmpty()) activeId = p.id();
        save();
    }

    public static synchronized void remove(String id) {
        load();
        List<Proxy> out = new ArrayList<>(list);
        out.removeIf(p -> p.id().equals(id));
        list = List.copyOf(out);
        if (activeId.equals(id)) { activeId = out.isEmpty() ? "" : out.get(0).id(); on = false; }
        save();
    }

    /** Makes {@code id} the chosen proxy and turns the proxy on. */
    public static synchronized void use(String id) {
        load();
        if (byId(id) == null) return;
        activeId = id;
        on = true;
        save();
    }

    /** Turns the proxy on (the chosen one, else the first) or off. */
    public static synchronized void setOn(boolean value) {
        load();
        if (value && byId(activeId) == null) activeId = list.isEmpty() ? "" : list.get(0).id();
        on = value && !activeId.isEmpty();
        save();
    }

    private static void save() {
        List<Object> items = new ArrayList<>();
        for (Proxy p : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.id());
            m.put("name", p.name());
            m.put("type", p.type().name().toLowerCase(Locale.ROOT));
            m.put("host", p.host());
            m.put("port", p.port());
            m.put("user", p.user());
            m.put("pass", scramble(p.pass()));
            items.add(m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 1);
        root.put("on", on);
        root.put("active", activeId);
        root.put("proxies", items);
        ConfigFiles.save(KrovexConfigPaths.proxiesFile(), Json.write(root, true));
    }

    // ------------------------------------------------------------------ scrambling (not encryption)

    private static final byte[] KEY = "krovex-proxy-list".getBytes(StandardCharsets.UTF_8);

    static String scramble(String plain) {
        if (plain.isEmpty()) return "";
        byte[] b = plain.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder("x1:");
        for (int i = 0; i < b.length; i++) out.append(String.format(Locale.ROOT, "%02x", (b[i] ^ KEY[i % KEY.length]) & 0xFF));
        return out.toString();
    }

    static String unscramble(String stored) {
        if (!stored.startsWith("x1:")) return stored;            // typed into the file by hand
        String hex = stored.substring(3);
        if (hex.length() % 2 != 0) return "";
        byte[] b = new byte[hex.length() / 2];
        try {
            for (int i = 0; i < b.length; i++) b[i] = (byte) (Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16) ^ KEY[i % KEY.length]);
        } catch (NumberFormatException e) {
            return "";
        }
        return new String(b, StandardCharsets.UTF_8);
    }
}
