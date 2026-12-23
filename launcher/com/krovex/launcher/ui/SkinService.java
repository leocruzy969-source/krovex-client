package com.krovex.launcher.ui;

import com.krovex.theme.json.Json;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Skins and capes of a Microsoft account (Mojang's own profile service) and the skins kept on this PC
 * ({@code <krovex home>/skins}). The account's Minecraft login goes only to api.minecraftservices.com. Everything that
 * uses the network blocks: call it off the event thread.
 */
final class SkinService {
    private SkinService() {}

    private static final String PROFILE = "https://api.minecraftservices.com/minecraft/profile";
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}"), HEX32 = Pattern.compile("[0-9a-f]{32}");
    private static final Pattern TEXTURE = Pattern.compile("https?://textures\\.minecraft\\.net/texture/[A-Za-z0-9]+");
    private static final int MOST = 1 << 18;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    /** A reason the player can read. */
    static final class Problem extends Exception {
        Problem(String message) { super(message); }
    }

    record Cape(String id, String name, String url, boolean active) {}
    record Profile(String skinUrl, boolean slim, List<Cape> capes) {}
    record Found(String name, BufferedImage skin, boolean slim) {}

    // ------------------------------------------------------------------ the account

    static Profile profile(String token) throws Problem {
        return read(send(signed(PROFILE, token).GET().build()));
    }

    /** Puts {@code png} on the account. */
    static Profile wear(String token, byte[] png, boolean slim) throws Problem {
        String edge = "krovex" + Long.toHexString(System.nanoTime());
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + edge + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic")
                + "\r\n--" + edge + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        body.writeBytes(png);
        body.writeBytes(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return read(send(signed(PROFILE + "/skins", token).header("Content-Type", "multipart/form-data; boundary=" + edge)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build()));
    }

    /** Shows one of the account's own capes, or none ({@code id} null). */
    static Profile cape(String token, String id) throws Problem {
        HttpRequest.Builder b = signed(PROFILE + "/capes/active", token);
        if (id == null) b.DELETE();
        else b.header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString("{\"capeId\":" + Json.write(id, false) + "}"));
        return read(send(b.build()));
    }

    private static HttpRequest.Builder signed(String url, String token) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + token);
    }

    private static Profile read(HttpResponse<byte[]> r) throws Problem {
        switch (r.statusCode()) {
            case 200 -> { }
            case 401, 403 -> throw new Problem("Your session ran out. Remove the account and add it again.");
            case 404 -> throw new Problem("This account has no Minecraft Java profile.");
            case 429 -> throw new Problem("Minecraft says: too many changes. Wait a minute and try again.");
            case 400 -> throw new Problem("Minecraft did not accept this skin.");
            default -> throw new Problem("Minecraft's skin service has a problem right now (" + r.statusCode() + "). Try again later.");
        }
        try {
            Map<String, Object> m = Json.parseObject(new String(r.body(), StandardCharsets.UTF_8));
            String skin = null;
            boolean slim = false;
            List<Cape> capes = new ArrayList<>();
            if (m.get("skins") instanceof List<?> l) for (Object o : l)
                if (o instanceof Map<?, ?> s && "ACTIVE".equals(s.get("state")) && s.get("url") instanceof String url) {
                    skin = url;
                    slim = "SLIM".equalsIgnoreCase(String.valueOf(s.get("variant")));
                }
            if (m.get("capes") instanceof List<?> l) for (Object o : l)
                if (o instanceof Map<?, ?> c && c.get("id") instanceof String id && c.get("url") instanceof String url)
                    capes.add(new Cape(id, c.get("alias") instanceof String a ? a : "Cape", url, "ACTIVE".equals(c.get("state"))));
            return new Profile(skin, slim, capes);
        } catch (RuntimeException e) {
            throw new Problem("Minecraft's answer could not be read.");
        }
    }

    // ------------------------------------------------------------------ pictures

    /** A skin or cape from Minecraft's texture server; null when it can't be read. */
    static BufferedImage texture(String url) {
        if (url == null || !TEXTURE.matcher(url).matches()) return null;
        try {
            HttpResponse<byte[]> r = send(HttpRequest.newBuilder(URI.create(url.replaceFirst("^http:", "https:"))).timeout(Duration.ofSeconds(10)).GET().build());
            return r.statusCode() == 200 ? picture(r.body()) : null;
        } catch (Problem e) {
            return null;
        }
    }

    /** The skin a player wears now. */
    static Found byName(String name) throws Problem {
        if (!NAME.matcher(name).matches()) throw new Problem("That is not a Minecraft name.");
        HttpResponse<byte[]> who = send(HttpRequest.newBuilder(URI.create("https://api.mojang.com/users/profiles/minecraft/" + name)).timeout(Duration.ofSeconds(10)).GET().build());
        if (who.statusCode() == 404 || who.statusCode() == 204) throw new Problem("There is no player called " + name + ".");
        if (who.statusCode() != 200) throw new Problem("Could not look up " + name + " right now. Try again in a minute.");
        try {
            Map<String, Object> m = Json.parseObject(new String(who.body(), StandardCharsets.UTF_8));
            String id = String.valueOf(m.get("id")), real = m.get("name") instanceof String n && NAME.matcher(n).matches() ? n : name;
            if (!HEX32.matcher(id).matches()) throw new Problem("Could not look up " + name + ".");
            HttpResponse<byte[]> r = send(HttpRequest.newBuilder(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + id)).timeout(Duration.ofSeconds(10)).GET().build());
            if (r.statusCode() != 200) throw new Problem("Could not load " + real + "'s skin right now. Try again in a minute.");
            if (Json.parseObject(new String(r.body(), StandardCharsets.UTF_8)).get("properties") instanceof List<?> l)
                for (Object o : l) {
                    if (!(o instanceof Map<?, ?> p) || !"textures".equals(p.get("name")) || !(p.get("value") instanceof String value)) continue;
                    Map<String, Object> t = Json.parseObject(new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8));
                    if (!(t.get("textures") instanceof Map<?, ?> all) || !(all.get("SKIN") instanceof Map<?, ?> skin) || !(skin.get("url") instanceof String url)) continue;
                    BufferedImage image = texture(url);
                    if (!valid(image)) break;
                    return new Found(real, image, skin.get("metadata") instanceof Map<?, ?> meta && "slim".equals(meta.get("model")));
                }
            throw new Problem(real + " has no skin of their own.");
        } catch (RuntimeException e) {
            throw new Problem("Could not read " + name + "'s skin.");
        }
    }

    private static HttpResponse<byte[]> send(HttpRequest request) throws Problem {
        try {
            HttpResponse<java.io.InputStream> r = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (var in = r.body()) { body = in.readNBytes(MOST + 1); }
            if (body.length > MOST) throw new Problem("That answer was too big.");
            return new Answer(r, body);
        } catch (IOException e) {
            throw new Problem("No connection to Minecraft. Check your internet.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Problem("Stopped.");
        }
    }

    private record Answer(HttpResponse<?> from, byte[] body) implements HttpResponse<byte[]> {
        public int statusCode() { return from.statusCode(); }
        public HttpRequest request() { return from.request(); }
        public java.util.Optional<HttpResponse<byte[]>> previousResponse() { return java.util.Optional.empty(); }
        public java.net.http.HttpHeaders headers() { return from.headers(); }
        public java.util.Optional<javax.net.ssl.SSLSession> sslSession() { return from.sslSession(); }
        public URI uri() { return from.uri(); }
        public HttpClient.Version version() { return from.version(); }
    }

    /** Decodes a small PNG, looking at its size first; null when it is not one. */
    static BufferedImage picture(byte[] bytes) {
        if (bytes == null || bytes.length > MOST) return null;
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReadersByFormatName("png");
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(in);
                if (reader.getWidth(0) > 1024 || reader.getHeight(0) > 1024) return null;
                BufferedImage got = reader.read(0), out = new BufferedImage(got.getWidth(), got.getHeight(), BufferedImage.TYPE_INT_ARGB);
                int w = got.getWidth(), h = got.getHeight();                 // exact copies: drawing rounds see-through colours, and the file name comes from the pixels
                out.setRGB(0, 0, w, h, got.getRGB(0, 0, w, h, null, 0, w), 0, w);
                return out;
            } finally { reader.dispose(); }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static boolean valid(BufferedImage skin) { return skin != null && skin.getWidth() == 64 && (skin.getHeight() == 64 || skin.getHeight() == 32); }

    /** Thin arms: the column only wide arms use is empty. */
    static boolean looksSlim(BufferedImage skin) {
        if (skin.getHeight() != 64) return false;
        for (int y = 20; y < 32; y++) if (skin.getRGB(54, y) >>> 24 > 20) return false;
        return true;
    }

    /** The picture as a plain PNG (nothing else from the original file goes along). */
    static byte[] png(BufferedImage skin) throws Problem {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try { ImageIO.write(skin, "png", out); } catch (IOException e) { throw new Problem("This skin could not be saved."); }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ the skins kept on this PC

    /** One saved skin. {@code file} is its name in the skins folder. */
    static final class Saved {
        final String file;
        String name;
        boolean slim;
        final BufferedImage skin;
        Saved(String file, String name, boolean slim, BufferedImage skin) { this.file = file; this.name = name; this.slim = slim; this.skin = skin; }
    }

    static List<Saved> load(Path home) {
        List<Saved> l = read(home);
        return l == null ? new ArrayList<>() : l;
    }

    /** When the two lists were last written (by this launcher or by the game). */
    static long written(Path home) {
        long t = 0;
        for (String f : new String[] {"skins.json", "outfits.json"})
            try { t = t * 31 + Files.getLastModifiedTime(home.resolve("skins").resolve(f)).toMillis(); } catch (IOException ignored) { t *= 31; }
        return t;
    }

    /** The saved skins; null when there is no list or it cannot be read. */
    static List<Saved> read(Path home) {
        List<Saved> out = new ArrayList<>();
        Path dir = home.resolve("skins"), list = dir.resolve("skins.json");
        if (!Files.isRegularFile(list)) return null;
        try {
            if (!(Json.parseObject(Files.readString(list, StandardCharsets.UTF_8)).get("skins") instanceof List<?> l)) return null;
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m) || !(m.get("file") instanceof String file) || !file.matches("[0-9a-f]{16}\\.png")) continue;
                Path p = dir.resolve(file);
                if (!Files.isRegularFile(p) || Files.size(p) > MOST) continue;
                BufferedImage skin = picture(Files.readAllBytes(p));
                if (valid(skin)) out.add(new Saved(file, m.get("name") instanceof String n && !n.isBlank() ? n : "Skin", Boolean.TRUE.equals(m.get("slim")), skin));
            }
        } catch (IOException | RuntimeException ignored) {
            return null;                                       // shows as empty; the pictures stay in the folder
        }
        return out;
    }

    /** Adds a skin at the front (one that is already there only moves up) and returns it. */
    static Saved add(Path home, List<Saved> all, String name, BufferedImage skin, boolean slim) throws Problem {
        byte[] png = png(skin);
        String file = hash(skin) + ".png";
        try {
            Files.createDirectories(home.resolve("skins"));
            replace(home.resolve("skins").resolve(file), png);
        } catch (IOException e) {
            throw new Problem("The skin could not be saved on this PC.");
        }
        Saved s = null;
        for (Saved a : all) if (a.file.equals(file)) s = a;
        if (s == null) s = new Saved(file, name, slim, skin); else all.remove(s);
        all.add(0, s);
        save(home, all);
        return s;
    }

    static void remove(Path home, List<Saved> all, Saved s) throws Problem {
        all.remove(s);
        save(home, all);
        try { Files.deleteIfExists(home.resolve("skins").resolve(s.file)); } catch (IOException ignored) { }
    }

    static void save(Path home, List<Saved> all) throws Problem {
        List<Object> l = new ArrayList<>();
        for (Saved s : all) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("file", s.file);
            m.put("name", s.name);
            m.put("slim", s.slim);
            l.add(m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("skins", l);
        try { replace(home.resolve("skins").resolve("skins.json"), Json.write(root, true).getBytes(StandardCharsets.UTF_8)); }
        catch (IOException e) { throw new Problem("The skin list could not be saved."); }
    }

    // ------------------------------------------------------------------ outfits: a saved skin + arms + a cape, worn together

    /**
     * One outfit. {@code skinFile} is a file of the skins list; {@code capeId} null = no Minecraft cape; {@code krovex} =
     * the Krovex cosmetics worn with it, null in outfits saved before they were kept (those leave the cosmetics alone).
     */
    record Outfit(String name, String skinFile, boolean slim, String capeId, String capeName, Cosmetics.Look krovex) {}

    static List<Outfit> loadOutfits(Path home) {
        List<Outfit> l = readOutfits(home);
        return l == null ? new ArrayList<>() : l;
    }

    /** The outfits; null when there is no list or it cannot be read. */
    static List<Outfit> readOutfits(Path home) {
        List<Outfit> out = new ArrayList<>();
        Path list = home.resolve("skins").resolve("outfits.json");
        if (!Files.isRegularFile(list)) return null;
        try {
            if (!(Json.parseObject(Files.readString(list, StandardCharsets.UTF_8)).get("outfits") instanceof List<?> l)) return null;
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m) || !(m.get("skin") instanceof String file) || !file.matches("[0-9a-f]{16}\\.png")) continue;
                String cape = m.get("cape") instanceof String c && c.matches("[A-Za-z0-9-]{1,64}") ? c : null;
                out.add(new Outfit(m.get("name") instanceof String n && !n.isBlank() ? n : "Outfit", file, Boolean.TRUE.equals(m.get("slim")),
                        cape, cape != null && m.get("capeName") instanceof String cn ? cn : null,
                        m.get("krovex") instanceof Map<?, ?> k ? Cosmetics.Look.read(k, Cosmetics.Look.NONE) : null));
            }
        } catch (IOException | RuntimeException ignored) {
            return null;                                       // shows as empty
        }
        return out;
    }

    static void saveOutfits(Path home, List<Outfit> all) throws Problem {
        List<Object> l = new ArrayList<>();
        for (Outfit o : all) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", o.name());
            m.put("skin", o.skinFile());
            m.put("slim", o.slim());
            if (o.capeId() != null) { m.put("cape", o.capeId()); if (o.capeName() != null) m.put("capeName", o.capeName()); }
            if (o.krovex() != null) {
                Map<String, Object> k = new LinkedHashMap<>();
                o.krovex().write(k);
                m.put("krovex", k);
            }
            l.add(m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("outfits", l);
        try {
            Files.createDirectories(home.resolve("skins"));
            replace(home.resolve("skins").resolve("outfits.json"), Json.write(root, true).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { throw new Problem("The outfit list could not be saved."); }
    }

    private static void replace(Path file, byte[] bytes) throws IOException {
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.write(part, bytes);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Same pixels = same name, whatever file they came from. */
    static String hash(BufferedImage skin) {
        try {
            var md = java.security.MessageDigest.getInstance("SHA-256");
            for (int p : skin.getRGB(0, 0, skin.getWidth(), skin.getHeight(), null, 0, skin.getWidth())) {
                if (p >>> 24 == 0) p = 0;
                md.update(new byte[] {(byte) (p >> 24), (byte) (p >> 16), (byte) (p >> 8), (byte) p});
            }
            return java.util.HexFormat.of().formatHex(md.digest(), 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
