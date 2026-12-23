package com.krovex.client.lobby.place;

import com.krovex.client.lobby.LobbyFiles;
import com.krovex.client.lobby.LobbyMesh;
import com.krovex.client.lobby.place.SpawnModels.Face;
import com.krovex.client.lobby.place.SpawnModels.Part;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.joml.Vector3f;

/** Turns the blocks of a spawn into quads with the block models of the packs in use. Worker thread, no game objects besides {@code files}. */
public final class SpawnMesher {
    /** Farther than this from you a side of the box is where the catch stopped, not where the world ends. */
    private static final int CUT = 40;
    private static final int RANKS = 160, BURIED = RANKS;
    private static final int WHITE = 0, GRASS = 1, LEAVES = 2, WATER = 3, FIXED = 4;
    private static final long[] NONE = new long[4];

    /** Blocks whose place in the cell is a little off, like the game does it so that a meadow is not a grid. */
    private static final Set<String> ASIDE = Set.of("mangrove_propagule", "tall_seagrass", "dandelion", "torchflower", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip",
            "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "wither_rose", "lily_of_the_valley", "sunflower", "lilac", "rose_bush", "peony", "tall_grass",
            "large_fern", "pitcher_plant", "bamboo_sapling", "bamboo", "warped_roots", "nether_sprouts", "crimson_roots", "pointed_dripstone", "hanging_roots", "open_eyeblossom", "closed_eyeblossom");
    private static final Set<String> ASIDE_AND_LOWER = Set.of("short_grass", "fern", "short_dry_grass", "tall_dry_grass", "small_dripleaf");
    /** Plants that move in the wind besides the ones above and every kind of leaves and sapling. */
    private static final Set<String> SWAYS = Set.of("bush", "firefly_bush", "wheat", "carrots", "potatoes", "beetroots", "torchflower_crop", "pitcher_crop", "sweet_berry_bush", "vine",
            "cave_vines", "cave_vines_plant", "pale_hanging_moss", "weeping_vines", "nether_wart", "dead_bush");
    private static final Set<String> STIFF = Set.of("bamboo", "pointed_dripstone", "tall_seagrass");
    private static final Set<String> IN_WATER = Set.of("kelp", "kelp_plant", "seagrass", "tall_seagrass", "bubble_column");
    private static final Set<String> OF_GRASS = Set.of("large_fern", "tall_grass", "grass_block", "fern", "short_grass", "potted_fern", "bush", "sugar_cane", "pink_petals", "wildflowers");
    private static final Set<String> OF_LEAVES = Set.of("oak_leaves", "jungle_leaves", "acacia_leaves", "dark_oak_leaves", "mangrove_leaves", "vine");

    /** A block picture: only its first square, as see-through-ness and mean colour. */
    private static final class Picture {
        final String name;
        /** Side in pixels; 0 = missing. */
        int side;
        byte[] alpha;
        boolean solid = true, glassy;
        int mean = 0x7D7D7D;

        Picture(String name) { this.name = name; }

        void read(LobbyFiles files) {
            try (InputStream in = files.open(SpawnModels.space(name), "textures/" + SpawnModels.path(name) + ".png")) {
                BufferedImage img = in == null ? null : ImageIO.read(new MemoryCacheImageInputStream(in));
                if (img == null) return;
                int s = Math.min(img.getWidth(), img.getHeight()), half = 0;
                int[] px = img.getRGB(0, 0, s, s, null, 0, s);
                alpha = new byte[s * s];
                long r = 0, g = 0, b = 0, n = 0;
                for (int i = 0; i < px.length; i++) {
                    int a = px[i] >>> 24;
                    alpha[i] = (byte) a;
                    if (a < 250) solid = false;
                    if (a > 10 && a < 245) half++;
                    if (a > 100) { r += px[i] >> 16 & 255; g += px[i] >> 8 & 255; b += px[i] & 255; n++; }
                }
                glassy = half > px.length / 4;
                if (n > 0) mean = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
                side = s;
            } catch (java.io.IOException | RuntimeException e) {
                side = 0;                                  // the renderer shows plain grey then
            }
        }

        int alpha(float u, float v) {
            return side == 0 ? 255 : alpha[Math.clamp((int) (v * side), 0, side - 1) * side + Math.clamp((int) (u * side), 0, side - 1)] & 255;
        }
    }

    /** A face with everything decided that is the same for all blocks of its kind. */
    private static final class Quad {
        float[] at, uv;
        int picture, hue;
        byte surface;
        /** The side of the cell it lies on exactly (-1 = inside), the side that hides it when a full block is there, and what it covers of a 16 x 16 side. */
        int on = -1, cull = -1;
        long[] covers = NONE;
        boolean clear, solid;
    }

    private record Look(Quad[][] looks, Part part) {}

    /** One entry of the palette. */
    private static final class Kind {
        String id, path;
        Map<String, String> props = Map.of();
        Look[] parts = {};
        /** Per side: what is covered by something solid; by anything. */
        final long[][] shut = new long[6][4], any = new long[6][4];
        final boolean[] sealed = new boolean[6];
        boolean air, full, leafy, plant, firm;
        /** 0 none, 1 water, 2 lava. */
        int fluid;
        float height;
        int aside;
        int colour = WHITE;
    }

    private final SpawnSnap s;
    private final LobbyFiles files;
    private final List<Picture> pictures = new ArrayList<>();
    private final Map<String, Integer> numbers = new HashMap<>();
    private Kind[] kinds;
    /** The box with one cell more on every side: 1 = can be seen from where you are. */
    private byte[] seen;
    private final int wx, wy, wz;

    /** All colours: white, then fixed ones, then the biome colours; where those start. */
    private final List<Integer> fixed = new ArrayList<>(List.of(0xFFFFFF));
    private int[] colours;
    private final byte[][] biome = new byte[3][];
    private final int[] biomeAt = new int[3];
    /** Per picture and colour: number in the mesh, -1 = not used; and how many quads use it. */
    private int[] slot, uses;

    // what is counted first and written then
    private final int[] solidAt = new int[RANKS * 2 + 1], clearAt = new int[RANKS * 2 + 1];
    private boolean write;
    private int most;
    private short[] texture;
    private byte[] surface;
    private float[] corners;
    private final float[] tmp = new float[12], tmpUv = new float[8];

    private SpawnMesher(SpawnSnap s, LobbyFiles files) {
        this.s = s;
        this.files = files;
        wx = s.sizeX + 2;
        wy = s.sizeY + 2;
        wz = s.sizeZ + 2;
    }

    /**
     * Quads in scene blocks (cell - {@link SpawnSnap#originX origin}), corners counter-clockwise from the front, picture names
     * with their namespace ("minecraft:block/stone"), light all 0. At most {@link LobbyMesh#MOST_QUADS}: far and hidden ones go first.
     */
    public static LobbyMesh mesh(SpawnSnap s, LobbyFiles files) { return mesh(s, files, LobbyMesh.MOST_QUADS, LobbyMesh.MOST_TEXTURES); }

    static LobbyMesh mesh(SpawnSnap s, LobbyFiles files, int mostQuads, int mostPictures) {
        return new SpawnMesher(s, files).make(Math.min(mostQuads, LobbyMesh.MOST_QUADS), Math.min(mostPictures, LobbyMesh.MOST_TEXTURES));
    }

    private LobbyMesh make(int mostQuads, int mostPictures) {
        kinds();
        see();
        int used = 0;
        for (int shades = 24; ; shades = Math.max(1, shades / 3)) {              // fewer biome colours when there are too many pictures
            colours(shades);
            Arrays.fill(solidAt, 0);
            Arrays.fill(clearAt, 0);
            cells();
            used = 0;
            for (int n : uses) if (n > 0) used++;
            if (used <= mostPictures || shades <= 1) break;
        }
        List<Integer> kept = keep(used, mostPictures);
        int quads = places(mostQuads);
        texture = new short[quads];
        surface = new byte[quads];
        corners = new float[quads * 20];
        write = true;
        cells();
        String[] names = new String[kept.size()];
        int[] tints = new int[names.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = pictures.get(kept.get(i) / colours.length).name;
            tints[i] = colours[kept.get(i) % colours.length];
        }
        return new LobbyMesh(names, tints, texture, surface, corners, new byte[quads * 12]);
    }

    /** Numbers the pictures that are used; when there are still too many, the rarest look like the most similar one that stays. */
    private List<Integer> keep(int used, int most) {
        int[] order = IntStream.range(0, uses.length).filter(i -> uses[i] > 0).boxed().sorted((a, b) -> uses[b] - uses[a]).mapToInt(i -> i).toArray();
        List<Integer> kept = new ArrayList<>();
        for (int i = 0; i < Math.min(used, most); i++) { slot[order[i]] = i; kept.add(order[i]); }
        for (int i = most; i < used; i++) {
            Picture p = pictures.get(order[i] / colours.length);
            int mine = times(p.mean, colours[order[i] % colours.length]);
            long best = Long.MAX_VALUE;
            for (int k = 0; k < most; k++) {
                Picture o = pictures.get(order[k] / colours.length);
                long d = apart(mine, times(o.mean, colours[order[k] % colours.length])) + (p.solid == o.solid && p.glassy == o.glassy ? 0 : 1 << 20);
                if (d < best) { best = d; slot[order[i]] = k; }
            }
        }
        return kept;
    }

    private static int times(int a, int b) { return (a >> 16 & 255) * (b >> 16 & 255) / 255 << 16 | (a >> 8 & 255) * (b >> 8 & 255) / 255 << 8 | (a & 255) * (b & 255) / 255; }
    private static int apart(int a, int b) { int r = (a >> 16 & 255) - (b >> 16 & 255), g = (a >> 8 & 255) - (b >> 8 & 255), c = (a & 255) - (b & 255); return r * r + g * g + c * c; }

    /** From counts to places: solid quads from near to far (the graphics card likes that), then the clear ones from far to near (they lie over each other). Returns how many fit. */
    private int places(int mostQuads) {
        int n = 0;
        most = 0;
        while (most < solidAt.length && n + solidAt[most] + clearAt[most] <= mostQuads) { n += solidAt[most] + clearAt[most]; most++; }
        int at = 0;
        for (int r = 0; r < most; r++) { int c = solidAt[r]; solidAt[r] = at; at += c; }
        for (int r = most - 1; r >= 0; r--) { int c = clearAt[r]; clearAt[r] = at; at += c; }
        return n;
    }

    // ------------------------------------------------------------------ the palette

    private void kinds() {
        SpawnModels models = new SpawnModels(files);
        kinds = new Kind[s.palette.length];
        IntStream.range(0, kinds.length).parallel().forEach(i -> kinds[i] = kind(s.palette[i], models));
        number("minecraft:block/water_still");
        number("minecraft:block/water_flow");
        number("minecraft:block/lava_still");
        number("minecraft:block/lava_flow");
        List<List<Part>> parts = new ArrayList<>();
        for (Kind k : kinds) {
            List<Part> list = new ArrayList<>();
            if (!k.air) {
                list.addAll(models.parts(k.id, k.props));
                if (k.id.startsWith("minecraft:")) {
                    List<Face> extra = SpawnShapes.of(k.path, k.props);
                    if (!extra.isEmpty()) list.add(new Part(new Face[][] {extra.toArray(new Face[0])}, new int[] {1}, 1));
                }
            }
            parts.add(list);
            for (Part p : list) for (Face[] look : p.looks()) for (Face f : look) number(f.picture);
        }
        pictures.parallelStream().forEach(p -> p.read(files));
        int[] shines = shines();
        for (int i = 0; i < kinds.length; i++) finish(kinds[i], parts.get(i), shines[i]);
    }

    private int number(String picture) {
        return numbers.computeIfAbsent(picture, k -> { pictures.add(new Picture(k)); return pictures.size() - 1; });
    }

    private Kind kind(String state, SpawnModels models) {
        Kind k = new Kind();
        int open = state.indexOf('[');
        String id = open < 0 ? state : state.substring(0, open);
        k.id = SpawnModels.space(id) + ':' + SpawnModels.path(id);
        k.path = SpawnModels.path(id);
        if (open >= 0) {
            k.props = new LinkedHashMap<>();
            for (String pair : state.substring(open + 1, state.endsWith("]") ? state.length() - 1 : state.length()).split(",")) {
                int eq = pair.indexOf('=');
                if (eq > 0) k.props.put(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        k.air = k.id.equals("minecraft:air") || k.id.equals("minecraft:cave_air") || k.id.equals("minecraft:void_air")
                || k.id.equals("minecraft:barrier") && !k.props.getOrDefault("waterlogged", "false").equals("true");      // a floor nobody sees
        boolean game = k.id.startsWith("minecraft:");
        if (game && (k.path.equals("water") || k.path.equals("lava"))) {
            k.fluid = k.path.equals("water") ? 1 : 2;
            int level = 0;
            try { level = Integer.parseInt(k.props.getOrDefault("level", "0")); } catch (NumberFormatException e) { /* a full one */ }
            k.height = level == 0 || level > 7 ? 8 / 9f : (8 - level) / 9f;
        } else if (k.props.getOrDefault("waterlogged", "false").equals("true") || game && IN_WATER.contains(k.path)) {
            k.fluid = 1;
            k.height = 8 / 9f;
        }
        k.leafy = k.path.endsWith("leaves");
        k.aside = !game ? 0 : ASIDE.contains(k.path) ? 1 : ASIDE_AND_LOWER.contains(k.path) ? 2 : 0;
        k.plant = k.leafy || !k.path.startsWith("potted_") && !STIFF.contains(k.path) && (k.aside > 0 || SWAYS.contains(k.path) || k.path.endsWith("_sapling")
                || !game && k.path.matches(".*(grass|flower|fern|reeds|_bush|_crop)"));
        // parts() is asked again below in order; asking here fills the readers' memory on all threads
        if (!k.air) models.parts(k.id, k.props);
        return k;
    }

    /** Blocks of mods tell nobody that they shine; but a full block with light in its own cell makes that light itself. Per kind the light in its first cell. */
    private int[] shines() {
        int[] out = new int[kinds.length];
        boolean[] done = new boolean[kinds.length];
        for (int i = 0; i < s.blocks.length; i++) {
            int b = s.blocks[i];
            if (done[b]) continue;
            done[b] = true;
            out[b] = s.light[i] & 15;
        }
        return out;
    }

    private void finish(Kind k, List<Part> parts, int light) {
        k.colour = colour(k);
        List<Look> looks = new ArrayList<>();
        for (Part p : parts) {
            Quad[][] all = new Quad[p.looks().length][];
            for (int i = 0; i < all.length; i++) all[i] = quads(k, p.looks()[i]);
            looks.add(new Look(all, p));
        }
        k.parts = looks.toArray(new Look[0]);
        for (int d = 0; d < 6; d++) for (Look l : k.parts) {
            long[] solid = {-1, -1, -1, -1}, any = {-1, -1, -1, -1};
            for (Quad[] look : l.looks) {                   // only what every look of this part covers
                long[] a = new long[4], b = new long[4];
                for (Quad q : look) if (q.on == d) for (int i = 0; i < 4; i++) { b[i] |= q.covers[i]; if (q.solid) a[i] |= q.covers[i]; }
                for (int i = 0; i < 4; i++) { solid[i] &= a[i]; any[i] &= b[i]; }
            }
            for (int i = 0; i < 4; i++) { k.shut[d][i] |= solid[i]; k.any[d][i] |= any[i]; }
        }
        k.full = true;
        for (int d = 0; d < 6; d++) {
            k.sealed[d] = (k.shut[d][0] & k.shut[d][1] & k.shut[d][2] & k.shut[d][3]) == -1;
            k.full &= k.sealed[d];
            k.firm |= k.sealed[d];
        }
        k.firm |= !k.plant && !k.air && k.fluid == 0 && k.parts.length > 0 && (k.path.contains("glass") || k.path.endsWith("ice"));
        if (k.full && light > 12 && !k.id.startsWith("minecraft:")) for (Look l : k.parts) for (Quad[] look : l.looks) for (Quad q : look) q.surface = LobbyMesh.GLOW;
    }

    private Quad[] quads(Kind k, Face[] faces) {
        List<Quad> out = new ArrayList<>();
        for (int i = 0; i < faces.length; i++) {
            Face f = faces[i];
            Vector3f n = f.normal();
            int twin = n.lengthSquared() == 0 ? i : twin(faces, i, n);
            if (twin >= 0 && (twin == i || faces[twin].picture.equals(f.picture))) continue;
            Quad q = new Quad();
            q.at = f.at;
            q.uv = f.uv;
            if (twin >= 0) apart(q, faces[twin].at, n);
            q.picture = numbers.get(f.picture);
            Picture p = pictures.get(q.picture);
            q.hue = f.tint < 0 ? WHITE : hue(k, f.tint);
            q.cull = f.cull;
            q.on = side(f.at, n);
            q.solid = p.solid;
            if (q.on >= 0) q.covers = covers(q, p);
            q.surface = surface(k, f, p);
            q.clear = q.surface == LobbyMesh.GLASS;
            if (q.surface == LobbyMesh.GLASS) q.solid = false;
            out.add(q);
        }
        return out.toArray(new Quad[0]);
    }

    /** Thin things (grass, rails, vines) have two faces in the same place. The renderer shows both sides of a face, so one is enough: the one that looks to the middle of the block, or up.
     * Returns the number of the other face when this one is not needed, or needed only because its picture is another one (a sunflower has a front and a back); -1 = no such face, or this is the one to keep. */
    private static int twin(Face[] all, int i, Vector3f n) {
        for (int j = 0; j < all.length; j++) {
            if (j == i) continue;
            int same = 0;
            for (int a = 0; a < 4; a++) for (int b = 0; b < 4; b++) {
                if (Math.abs(all[i].at[a * 3] - all[j].at[b * 3]) + Math.abs(all[i].at[a * 3 + 1] - all[j].at[b * 3 + 1]) + Math.abs(all[i].at[a * 3 + 2] - all[j].at[b * 3 + 2]) < 2e-3f) { same++; break; }
            }
            if (same < 4) continue;
            Vector3f o = all[j].normal();
            if (o.dot(n) > -.9f) continue;                 // the same way: a second layer, like the green over the side of grass
            float in = n.x * (.5f - all[i].at[0]) + n.y * (.5f - all[i].at[1]) + n.z * (.5f - all[i].at[2]);
            if (Math.abs(n.y) > .9f ? n.y < 0 : Math.abs(in) > 1e-3f ? in < 0 : j < i) return j;
        }
        return -1;
    }

    /** A little out of the way of the face on the other side, so that each side shows its own picture. Both are cut into the same two triangles: wind bends them, and they would poke through each other. */
    private static void apart(Quad q, float[] other, Vector3f n) {
        boolean same = false;
        for (int c = 0; c < 12; c += 6) same |= Math.abs(q.at[0] - other[c]) + Math.abs(q.at[1] - other[c + 1]) + Math.abs(q.at[2] - other[c + 2]) < 2e-3f;
        float[] at = new float[12], uv = new float[8];
        for (int k = 0; k < 4; k++) {
            int from = same ? k : k + 1 & 3;
            at[k * 3] = q.at[from * 3] + n.x * .006f;
            at[k * 3 + 1] = q.at[from * 3 + 1] + n.y * .006f;
            at[k * 3 + 2] = q.at[from * 3 + 2] + n.z * .006f;
            uv[k * 2] = q.uv[from * 2];
            uv[k * 2 + 1] = q.uv[from * 2 + 1];
        }
        q.at = at;
        q.uv = uv;
    }

    /** The side of the block this face lies on exactly and looks out of; -1 = none. */
    private static int side(float[] at, Vector3f n) {
        int d = SpawnModels.nearest(n), axis = d < 2 ? 1 : d < 4 ? 2 : 0;
        float edge = (d & 1) == 0 ? 0 : 1;
        for (int k = 0; k < 4; k++) if (Math.abs(at[k * 3 + axis] - edge) > 1e-3f) return -1;
        return d;
    }

    /** What a face on a side covers of it, in 16 x 16 dots; both blocks at a side count the same way. */
    private static long[] covers(Quad q, Picture p) {
        int a = q.on < 2 ? 0 : q.on < 4 ? 0 : 2, b = q.on < 2 ? 2 : 1;
        float a0 = 9, a1 = -9, b0 = 9, b1 = -9;
        for (int k = 0; k < 4; k++) {
            a0 = Math.min(a0, q.at[k * 3 + a]); a1 = Math.max(a1, q.at[k * 3 + a]);
            b0 = Math.min(b0, q.at[k * 3 + b]); b1 = Math.max(b1, q.at[k * 3 + b]);
        }
        // the corner next to 0 along each way, to find the dot of the picture
        float[] at = q.at, uv = q.uv;
        float e1a = at[3 + a] - at[a], e1b = at[3 + b] - at[b], e2a = at[9 + a] - at[a], e2b = at[9 + b] - at[b], det = e1a * e2b - e1b * e2a;
        long[] out = new long[4];
        if (Math.abs(det) < 1e-9f) return out;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            float u = (x + .5f) / 16, v = (y + .5f) / 16;
            if (u < a0 || u > a1 || v < b0 || v > b1) continue;
            if (!p.solid) {
                float da = u - at[a], db = v - at[b], i = (da * e2b - db * e2a) / det, j = (e1a * db - e1b * da) / det;
                if (p.alpha(uv[0] + i * (uv[2] - uv[0]) + j * (uv[6] - uv[0]), uv[1] + i * (uv[3] - uv[1]) + j * (uv[7] - uv[1])) < 100 && !p.name.contains("glass")) continue;
            }
            out[y >> 2] |= 1L << ((y & 3) * 16 + x);
        }
        return out;
    }

    private static byte surface(Kind k, Face f, Picture p) {
        String name = p.name.substring(p.name.lastIndexOf('/') + 1);
        if (f.shines || shines(k, name)) return LobbyMesh.GLOW;
        if (k.plant && !p.solid) return LobbyMesh.SWAY;
        if (k.leafy) return LobbyMesh.SWAY;
        boolean glass = !p.solid && !k.path.endsWith("_door") && !k.path.endsWith("trapdoor") && (p.glassy || k.path.contains("glass"));
        return (byte) (glass ? LobbyMesh.GLASS : LobbyMesh.NORMAL);
    }

    private static boolean shines(Kind k, String picture) {
        return switch (picture) {
            case "glowstone", "sea_lantern", "shroomlight", "redstone_lamp_on", "jack_o_lantern", "lantern", "soul_lantern", "torch", "soul_torch", "copper_torch", "redstone_torch", "end_rod",
                    "beacon", "nether_portal", "end_portal", "lava_still", "lava_flow", "campfire_fire", "soul_campfire_fire", "conduit" -> true;
            default -> picture.startsWith("fire_") || picture.startsWith("soul_fire_") || picture.contains("froglight") || picture.endsWith("candle_lit") || picture.contains("copper_bulb_lit")
                    || picture.endsWith("copper_lantern") || picture.startsWith("respawn_anchor_top") && !picture.endsWith("off") || !k.id.startsWith("minecraft:") && picture.endsWith("_on") && picture.contains("lamp");
        };
    }

    // ------------------------------------------------------------------ colours

    private int fixed(int rgb) {
        int at = fixed.indexOf(rgb);
        if (at < 0) { at = fixed.size(); fixed.add(rgb); }
        return at == 0 ? WHITE : FIXED + at;
    }

    /** What a tint index of this block means, like the game's own list. */
    private int colour(Kind k) {
        if (!k.id.startsWith("minecraft:")) return k.path.contains("leaves") || k.path.contains("vine") ? LEAVES : k.path.matches(".*(grass|fern|clover|bush|reed|petals|sprout).*") ? GRASS : WHITE;
        if (OF_GRASS.contains(k.path)) return GRASS;
        if (OF_LEAVES.contains(k.path)) return LEAVES;
        if (k.path.endsWith("_banner")) return fixed(SpawnShapes.dye(k.path));
        int n = 0;
        try { n = Integer.parseInt(k.props.getOrDefault(k.path.equals("redstone_wire") ? "power" : "age", "0")); } catch (NumberFormatException e) { /* 0 */ }
        return switch (k.path) {
            case "water_cauldron" -> WATER;
            case "spruce_leaves" -> fixed(0x619961);
            case "birch_leaves" -> fixed(0x80A755);
            case "leaf_litter" -> fixed(0x5C3C32);
            case "lily_pad" -> fixed(0x208030);
            case "attached_melon_stem", "attached_pumpkin_stem" -> fixed(0xE0C71C);
            case "melon_stem", "pumpkin_stem" -> fixed(n * 32 << 16 | 255 - n * 8 << 8 | n * 4);
            case "redstone_wire" -> {
                float f = n / 15f;
                yield fixed(Math.round((f * .6f + (n > 0 ? .4f : .3f)) * 255) << 16 | Math.round(Math.clamp(f * f * .7f - .5f, 0f, 1f) * 255) << 8 | Math.round(Math.clamp(f * f * .6f - .7f, 0f, 1f) * 255));
            }
            default -> WHITE;
        };
    }

    private static int hue(Kind k, int index) { return index == 0 && (k.path.equals("pink_petals") || k.path.equals("wildflowers")) ? WHITE : k.colour; }

    /** Makes the list of colours: the fixed ones and at most {@code shades} of every biome colour, and forgets the counts. */
    private void colours(int shades) {
        List<Integer> all = new ArrayList<>(fixed);
        int[][] from = {s.grass, s.leaves, s.water};
        for (int i = 0; i < 3; i++) {
            int[] few = few(from[i], shades);
            biomeAt[i] = all.size();
            biome[i] = new byte[from[i].length];
            int last = -1;
            byte is = 0;
            for (int c = 0; c < from[i].length; c++) {
                int rgb = from[i][c] & 0xFFFFFF;
                if (rgb != last) { last = rgb; is = (byte) nearest(few, rgb); }
                biome[i][c] = is;
            }
            for (int rgb : few) all.add(rgb);
        }
        colours = all.stream().mapToInt(x -> x).toArray();
        slot = new int[pictures.size() * colours.length];
        uses = new int[slot.length];
    }

    private static int nearest(int[] few, int rgb) {
        int best = 0, d = Integer.MAX_VALUE;
        for (int i = 0; i < few.length; i++) { int n = apart(few[i], rgb); if (n < d) { d = n; best = i; } }
        return best;
    }

    /** The most different ones of these colours, moved to the middle of what they stand for. */
    private static int[] few(int[] columns, int most) {
        Map<Integer, Integer> count = new HashMap<>();
        for (int c : columns) count.merge(c & 0xFFFFFF, 1, Integer::sum);
        int[] all = count.keySet().stream().sorted((a, b) -> count.get(b).equals(count.get(a)) ? a - b : count.get(b) - count.get(a)).mapToInt(x -> x).toArray();
        if (all.length <= most) return all;
        int[] few = new int[most];
        few[0] = all[0];
        for (int n = 1; n < most; n++) {
            int far = -1;
            for (int c : all) { int d = apart(c, few[nearest(Arrays.copyOf(few, n), c)]); if (d > far) { far = d; few[n] = c; } }
        }
        for (int round = 0; round < 3; round++) {
            long[][] sum = new long[most][4];
            for (int c : all) {
                long[] m = sum[nearest(few, c)];
                int w = count.get(c);
                m[0] += (long) (c >> 16 & 255) * w; m[1] += (long) (c >> 8 & 255) * w; m[2] += (long) (c & 255) * w; m[3] += w;
            }
            for (int i = 0; i < most; i++) if (sum[i][3] > 0) few[i] = (int) (sum[i][0] / sum[i][3]) << 16 | (int) (sum[i][1] / sum[i][3]) << 8 | (int) (sum[i][2] / sum[i][3]);
        }
        return few;
    }

    private int colour(int hue, int column) {
        return hue == WHITE ? 0 : hue >= FIXED ? hue - FIXED : biomeAt[hue - GRASS] + biome[hue - GRASS][column];
    }

    // ------------------------------------------------------------------ what can be seen

    private int wide(int x, int y, int z) { return ((y + 1) * wz + z + 1) * wx + x + 1; }

    /** Goes through all the air (and past everything that does not close its cell) from where you stand: what this never reaches needs no quads, like closed caves. */
    private void see() {
        seen = new byte[wx * wy * wz];
        boolean[] cut = {true, false, side(s.z, s.sizeZ), side(s.sizeZ - s.z, s.sizeZ), side(s.x, s.sizeX), side(s.sizeX - s.x, s.sizeX)};
        int[] queue = new int[seen.length];
        int to = 0, from = 0, px = Math.clamp((int) Math.floor(s.x), 0, s.sizeX - 1), pz = Math.clamp((int) Math.floor(s.z), 0, s.sizeZ - 1), py = Math.clamp(Math.round(s.y), 0, s.sizeY);
        while (py < s.sizeY && kinds[s.block(px, py, pz)].full) py++;
        int start = wide(px, py, pz);
        seen[start] = 1;
        queue[to++] = start;
        int[] step = {-wx * wz, wx * wz, -wx, wx, -1, 1};
        while (from < to) {
            int i = queue[from++], x = i % wx - 1, z = i / wx % wz - 1, y = i / wx / wz - 1;
            Kind here = kinds[s.block(x, y, z)];
            for (int d = 0; d < 6; d++) {
                int nx = x + SpawnModels.STEP[d][0], ny = y + SpawnModels.STEP[d][1], nz = z + SpawnModels.STEP[d][2];
                if (nx < -1 || ny < -1 || nz < -1 || nx > s.sizeX || ny > s.sizeY || nz > s.sizeZ || seen[i + step[d]] != 0) continue;
                if (ny < 0 && cut[0] || nz < 0 && cut[2] || nz == s.sizeZ && cut[3] || nx < 0 && cut[4] || nx == s.sizeX && cut[5]) continue;
                Kind there = kinds[s.block(nx, ny, nz)];
                if (here.sealed[d] || there.sealed[d ^ 1]) continue;
                seen[i + step[d]] = 1;
                queue[to++] = i + step[d];
            }
        }
    }

    /** Did the catch stop on this side ({@code far} blocks from you), or is there nothing more? */
    private static boolean side(float far, int size) { return size > 2 * SpawnSnap.AROUND || far > CUT; }

    private static boolean hidden(long[] mine, long[] theirs) {
        return (mine[0] & ~theirs[0]) == 0 && (mine[1] & ~theirs[1]) == 0 && (mine[2] & ~theirs[2]) == 0 && (mine[3] & ~theirs[3]) == 0 && (mine[0] | mine[1] | mine[2] | mine[3]) != 0;
    }

    /** Is this face behind the block next to it? */
    private boolean hidden(Kind k, Quad q, int x, int y, int z) {
        int d = q.on;
        if (d < 0) return q.cull >= 0 && kinds[s.block(x + SpawnModels.STEP[q.cull][0], y + SpawnModels.STEP[q.cull][1], z + SpawnModels.STEP[q.cull][2])].sealed[q.cull ^ 1];
        int nx = x + SpawnModels.STEP[d][0], ny = y + SpawnModels.STEP[d][1], nz = z + SpawnModels.STEP[d][2];
        if (k.full && seen[wide(nx, ny, nz)] == 0) return true;
        Kind o = kinds[s.block(nx, ny, nz)];
        if (o.air) return false;
        if (hidden(q.covers, o.shut[d ^ 1])) return true;
        if (q.solid || !hidden(q.covers, o.any[d ^ 1])) return false;
        // two see-through faces in the same place: none between two blocks of glass, one (drawn by the lower block) between leaves and different blocks
        if (k.leafy && o.leafy) return (d & 1) == 0 || !edge(x, y, z) && !edge(nx, ny, nz);
        return k.id.equals(o.id) || (d & 1) == 0;
    }

    /** Leaves at the edge of a tree; the ones inside cannot be seen. */
    private boolean edge(int x, int y, int z) {
        for (int d = 0; d < 6; d++) {
            Kind o = kinds[s.block(x + SpawnModels.STEP[d][0], y + SpawnModels.STEP[d][1], z + SpawnModels.STEP[d][2])];
            if (!o.leafy && !o.sealed[d ^ 1]) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the cells

    private void cells() {
        for (int y = 0, i = 0; y < s.sizeY; y++) for (int z = 0; z < s.sizeZ; z++) for (int x = 0; x < s.sizeX; x++, i++) {
            Kind k = kinds[s.blocks[i]];
            if (k.air || !visible(k, x, y, z)) continue;
            int rank = rank(k, x, y, z);
            if (write && rank >= most) continue;
            int column = z * s.sizeX + x;
            if (k.parts.length > 0) {
                long random = hash(x, y, z), low = k.aside == 0 ? 0 : hash(x, 0, z);
                float dx = 0, dy = 0, dz = 0;
                if (k.aside > 0) {
                    dx = ((low & 15) / 15f - .5f) * .5f;
                    dz = ((low >> 8 & 15) / 15f - .5f) * .5f;
                    if (k.aside == 2) dy = ((low >> 4 & 15) / 15f - 1) * .2f;
                }
                boolean more = k.plant && !k.leafy && kinds[s.block(x, y + 1, z)].id.equals(k.id);
                for (Look l : k.parts) for (Quad q : l.looks[l.looks.length == 1 ? 0 : pick(l.part, random)]) {
                    if (hidden(k, q, x, y, z)) continue;
                    // a plant that goes on above stands still where the next one starts (only a "_top" picture knows it is one)
                    byte surface = more && q.surface == LobbyMesh.SWAY && !pictures.get(q.picture).name.endsWith("_bottom") ? LobbyMesh.NORMAL : q.surface;
                    put(q.at, q.uv, q.picture * colours.length + colour(q.hue, column), surface, q.clear, rank, x + dx, y + dy, z + dz);
                }
            }
            if (k.fluid > 0) fluid(k, x, y, z, column, rank);
        }
    }

    private static int pick(Part p, long random) {
        int n = (int) Math.floorMod(random >>> 16, (long) p.total()), i = 0;
        while ((n -= p.weights()[i]) >= 0) i++;
        return i;
    }

    /** The game's own number for a place. */
    private static long hash(int x, int y, int z) {
        long l = (long) (x * 3129871) ^ z * 116129781L ^ y;
        l = l * l * 42317861L + l * 11L;
        return l >> 16;
    }

    private boolean visible(Kind k, int x, int y, int z) {
        if (seen[wide(x, y, z)] != 0) return true;
        for (int d = 0; d < 6; d++) if (seen[wide(x + SpawnModels.STEP[d][0], y + SpawnModels.STEP[d][1], z + SpawnModels.STEP[d][2])] != 0) return true;
        return false;
    }

    /** The distance to you; dark holes below you come after everything else. */
    private int rank(Kind k, int x, int y, int z) {
        double dx = x + .5 - s.x, dy = y + .5 - s.y, dz = z + .5 - s.z;
        int far = Math.min(RANKS - 1, (int) Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (!s.sky || y > s.y - 4) return far;
        for (int d = -1; d < 6; d++) {
            int nx = d < 0 ? x : x + SpawnModels.STEP[d][0], ny = d < 0 ? y : y + SpawnModels.STEP[d][1], nz = d < 0 ? z : z + SpawnModels.STEP[d][2];
            if (!s.inside(nx, ny, nz) ? ny >= s.sizeY : s.light[s.at(nx, ny, nz)] != 0) return far;
        }
        return BURIED + far;
    }

    private void put(float[] at, float[] uv, int look, byte kind, boolean clear, int rank, float x, float y, float z) {
        if (!write) {
            (clear ? clearAt : solidAt)[rank]++;
            uses[look]++;
            return;
        }
        int q = (clear ? clearAt : solidAt)[rank]++, c = q * 20;
        texture[q] = (short) slot[look];
        surface[q] = kind;
        x -= s.originX();
        y -= s.originY();
        z -= s.originZ();
        for (int k = 0; k < 4; k++, c += 5) {
            corners[c] = at[k * 3] + x;
            corners[c + 1] = at[k * 3 + 1] + y;
            corners[c + 2] = at[k * 3 + 2] + z;
            corners[c + 3] = uv[k * 2];
            corners[c + 4] = uv[k * 2 + 1];
        }
    }

    // ------------------------------------------------------------------ water and lava

    /** 1 = the same goes on above, less = its height, 0 = something without walls, -1 = a wall. */
    private float level(int fluid, int x, int y, int z) {
        Kind k = kinds[s.block(x, y, z)];
        if (k.fluid != fluid) return k.firm ? -1 : 0;
        return kinds[s.block(x, y + 1, z)].fluid == fluid ? 1 : k.height;
    }

    private float corner(int fluid, float mine, float a, float b, int x, int y, int z) {
        if (a >= 1 || b >= 1) return 1;
        float sum = 0, n = 0;
        float[] all = {mine, a, b, a > 0 || b > 0 ? level(fluid, x, y, z) : -1};
        if (all[3] >= 1) return 1;
        for (float h : all) if (h >= .8f) { sum += h * 10; n += 10; } else if (h >= 0) { sum += h; n++; }
        return sum / n;
    }

    private void fluid(Kind k, int x, int y, int z, int column, int rank) {
        int f = k.fluid;
        boolean water = f == 1;
        float mine = level(f, x, y, z), nw = 1, ne = 1, sw = 1, se = 1;
        if (mine < 1) {
            float n = level(f, x, y, z - 1), so = level(f, x, y, z + 1), e = level(f, x + 1, y, z), w = level(f, x - 1, y, z);
            ne = corner(f, mine, n, e, x + 1, y, z - 1);
            nw = corner(f, mine, n, w, x - 1, y, z - 1);
            se = corner(f, mine, so, e, x + 1, y, z + 1);
            sw = corner(f, mine, so, w, x - 1, y, z + 1);
        }
        int still = water ? 0 : 2, tint = colour(water ? WATER : WHITE, column);
        if (kinds[s.block(x, y + 1, z)].fluid != f && !(Math.min(Math.min(nw, ne), Math.min(sw, se)) >= 1 && kinds[s.block(x, y + 1, z)].sealed[SpawnModels.DOWN])) {
            float down = .001f, gx = nw + sw - ne - se, gz = nw + ne - sw - se;
            boolean flows = Math.abs(gx) + Math.abs(gz) > .02f;
            tops(nw - down, sw - down, se - down, ne - down);
            if (flows) {
                float a = (float) Math.atan2(gz, gx) - (float) Math.PI / 2, si = (float) Math.sin(a) * .25f, co = (float) Math.cos(a) * .25f;
                float[] uv = {.5f - co - si, .5f - co + si, .5f - co + si, .5f + co + si, .5f + co + si, .5f + co - si, .5f + co - si, .5f - co - si};
                System.arraycopy(uv, 0, tmpUv, 0, 8);
            } else {
                float[] uv = {0, 0, 0, 1, 1, 1, 1, 0};
                System.arraycopy(uv, 0, tmpUv, 0, 8);
            }
            // where it falls it is no mirror of the sky any more
            boolean steep = Math.max(Math.max(nw, ne), Math.max(sw, se)) - Math.min(Math.min(nw, ne), Math.min(sw, se)) > .3f;
            put(tmp, tmpUv, (still + (flows ? 1 : 0)) * colours.length + tint, (byte) (!water ? LobbyMesh.GLOW : steep ? LobbyMesh.GLASS : LobbyMesh.WATER), water, rank, x, y, z);
        }
        for (int d = SpawnModels.NORTH; d <= SpawnModels.EAST; d++) {
            int nx = x + SpawnModels.STEP[d][0], nz = z + SpawnModels.STEP[d][2];
            Kind o = kinds[s.block(nx, y, nz)];
            if (o.fluid == f || o.sealed[d ^ 1] || k.sealed[d] || seen[wide(nx, y, nz)] == 0) continue;
            float l = d == SpawnModels.NORTH ? ne : d == SpawnModels.SOUTH ? sw : d == SpawnModels.WEST ? nw : se;
            float r = d == SpawnModels.NORTH ? nw : d == SpawnModels.SOUTH ? se : d == SpawnModels.WEST ? sw : ne;
            if (under(Math.max(l, r), o.shut[d ^ 1])) continue;
            float e = .001f, lx = d == SpawnModels.NORTH ? 1 : d == SpawnModels.SOUTH ? 0 : d == SpawnModels.WEST ? e : 1 - e, rx = d == SpawnModels.NORTH ? 0 : d == SpawnModels.SOUTH ? 1 : lx;
            float lz = d == SpawnModels.WEST ? 0 : d == SpawnModels.EAST ? 1 : d == SpawnModels.NORTH ? e : 1 - e, rz = d == SpawnModels.WEST ? 1 : d == SpawnModels.EAST ? 0 : lz;
            // counter-clockwise from outside: upper left, lower left, lower right, upper right
            float[] at = {lx, l, lz, lx, 0, lz, rx, 0, rz, rx, r, rz}, uv = {0, (1 - l) / 2, 0, .5f, .5f, .5f, .5f, (1 - r) / 2};
            put(at, uv, (still + 1) * colours.length + tint, (byte) (water ? LobbyMesh.GLASS : LobbyMesh.GLOW), water, rank, x, y, z);
        }
    }

    private void tops(float nw, float sw, float se, float ne) {
        float[] at = {0, nw, 0, 0, sw, 1, 1, se, 1, 1, ne, 0};
        System.arraycopy(at, 0, tmp, 0, 12);
    }

    /** Is a side covered up to this height? */
    private static boolean under(float height, long[] shut) {
        for (int y = 0; y < Math.ceil(height * 16 - .01f); y++) if ((shut[y >> 2] >>> (y & 3) * 16 & 0xFFFF) != 0xFFFF) return false;
        return true;
    }
}
