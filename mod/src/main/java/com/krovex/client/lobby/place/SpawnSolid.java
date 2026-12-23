package com.krovex.client.lobby.place;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What the blocks of a spawn mean for light, for looking through and for standing, worked out from the names of their states
 * (the models only say what they look like). Coordinates are cells of the {@link SpawnSnap}. Never changes; worker threads.
 */
final class SpawnSolid {
    /** What a ray meets: nothing, a whole block, the boxes of a part of a block, something that lets part of the light through. */
    static final byte CLEAR = 0, FULL = 1, BOXES = 2, VEIL = 3;
    /** What feet meet: nothing, ground, a stair (one walks over it, nobody stands there for long), something in the way. */
    static final byte OPEN = 0, GROUND = 1, STAIR = 2, WALL = 3;

    /** A block that gives light: how strong (1 = campfire), how high in its block, and is its light white or blue rather than warm? */
    record Lamp(float strength, float y, boolean cool) {}

    final SpawnSnap s;
    /** Per cell. */
    final byte[] meets;
    /** Per number of the palette. */
    final byte[] feet;
    final float[] pass, top;
    final float[][] boxes;
    final Lamp[] lamps;
    final boolean[] liquid;
    /** A barrier block: one stands on it, and nothing is there for the eye and the light. Only floors are saved ({@link SpawnCopy}). */
    final boolean[] unseen;
    /** One could stand on it, but it is no good place for it. */
    private final boolean[] soft;
    /** Light of the sky per cell, 0..15; made here when the server sent none. */
    private final byte[] sky;

    SpawnSolid(SpawnSnap s) {
        this.s = s;
        int n = s.palette.length;
        feet = new byte[n];
        pass = new float[n];
        top = new float[n];
        boxes = new float[n][];
        lamps = new Lamp[n];
        liquid = new boolean[n];
        unseen = new boolean[n];
        soft = new boolean[n];
        byte[] meet = new byte[n];
        boolean[] guess = new boolean[n];
        for (int i = 0; i < n; i++) guess[i] = shape(i, s.palette[i], meet);
        unknown(guess, meet);
        meets = new byte[s.blocks.length];
        boolean lit = false;
        for (int i = 0; i < meets.length; i++) {
            meets[i] = meet[s.blocks[i]];
            lit |= (s.light[i] & 240) != 0;
        }
        sky = lit ? null : flood();
    }

    /** For a place where nobody could stand otherwise: leaves, grates and magma are ground after all. */
    void loosen() {
        for (int i = 0; i < feet.length; i++) if (soft[i]) {
            feet[i] = GROUND;
            top[i] = 1;
        }
    }

    /**
     * A block without a shape of its own is a whole block, unless the light of the sky is inside it (plants and lamps this
     * version does not know). Some servers send full light everywhere, also inside stone: then only the names count.
     */
    private void unknown(boolean[] guess, byte[] meet) {
        int[] all = new int[guess.length], lit = new int[guess.length];
        for (int i = 0; i < s.blocks.length; i++) {
            all[s.blocks[i]]++;
            if ((s.light[i] & 240) != 0) lit[s.blocks[i]]++;
        }
        long stone = 0, bright = 0;
        for (int i = 0; i < guess.length; i++) if (guess[i] && STONE.matcher(s.palette[i]).find()) { stone += all[i]; bright += lit[i]; }
        if (bright * 5 > stone) return;
        for (int i = 0; i < guess.length; i++) if (guess[i] && lit[i] * 3 > all[i] && !STONE.matcher(s.palette[i]).find()) {
            meet[i] = CLEAR;
            feet[i] = WALL;
        }
    }

    private static final Pattern STONE = Pattern.compile("stone|dirt|grass_block|planks|bricks|concrete|terracotta|wool|sand|deepslate|_log|quartz_block");

    /** Light of the sky like the game spreads it: 15 below the open sky, one less per block sideways. */
    private byte[] flood() {
        byte[] l = new byte[meets.length];
        int layer = s.sizeX * s.sizeZ, to = 0;
        int[] queue = new int[meets.length];
        for (int c = 0; c < layer; c++) for (int i = (s.sizeY - 1) * layer + c; i >= 0 && meets[i] != FULL && meets[i] != VEIL; i -= layer) {
            l[i] = 15;
            queue[to++] = i;
        }
        // level by level, so every cell is reached once with its best value
        for (int from = 0; from < to; from++) {
            int i = queue[from], v = l[i] - 1, x = i % s.sizeX, y = i / layer, z = i / s.sizeX % s.sizeZ;
            if (v <= 0) break;
            for (int d = 0; d < 6; d++) {
                int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0), nz = z + (d == 4 ? 1 : d == 5 ? -1 : 0);
                if (!s.inside(nx, ny, nz)) continue;
                int k = s.at(nx, ny, nz);
                if (l[k] != 0 || meets[k] == FULL) continue;
                l[k] = (byte) v;
                queue[to++] = k;
            }
        }
        return l;
    }

    int sky(int cell) { return sky == null ? (s.light[cell] & 240) >> 4 : sky[cell]; }

    // ------------------------------------------------------------------ names to shapes

    private static final Pattern NOTHING = Pattern.compile("^(|cave_|void_)air$|^structure_void$|^barrier$|^light$|^moving_piston$");
    /** Plants and small things: no shadow worth drawing, and one walks through them. */
    private static final Pattern SMALL = Pattern.compile("^(short_|tall_|short_dry_|tall_dry_|sea)?grass$|^tall_seagrass$|fern$|dandelion$|poppy$|_tulip$|_orchid$|^allium$|^azure_bluet$|_daisy$|^cornflower$|"
            + "^lily_|^wither_rose$|^torchflower|^pitcher_|^sunflower$|^lilac$|^rose_bush$|^peony$|_sapling$|_propagule$|(brown|red)_mushroom$|_fungus$|bush$|^kelp|^sugar_cane$|^vine$|_vines|_vines_plant$|"
            + "^(crimson|warped|hanging)_roots$|_sprouts$|^wheat$|^carrots$|^potatoes$|^beetroots$|(melon|pumpkin)_stem$|^cocoa$|^nether_wart$|^spore_blossom$|^glow_lichen$|^sculk_vein$|_coral$|_coral_(wall_)?fan$|"
            + "_petals$|^wildflowers$|^leaf_litter$|^cactus_flower$|dripleaf(_stem)?$|^bamboo_sapling$|^frogspawn$|^turtle_egg$|^tripwire|rail$|^redstone_wire$|^repeater$|^comparator$|^lever$|_button$|_pressure_plate$|"
            + "torch$|_sign$|_banner$|candle$|^end_rod$|^cobweb$|^fire$|^soul_fire$|_portal$|^end_gateway$|^resin_clump$|_hanging_moss$|eyeblossom$|_amethyst_bud$|^amethyst_cluster$|^nether_portal$|^string$|_shelf$");
    /** Small but in the way. */
    private static final Pattern POST = Pattern.compile("lantern$|chain$|_head$|_skull$|^bell$|^bamboo$|lightning_rod$|ladder$|_door$|_trapdoor$|_bars$|glass_pane$|^flower_pot$|^potted_|^sea_pickle$|^brewing_stand$|^scaffolding$|^pointed_dripstone$|^chorus_|_golem_statue$");
    private static final Pattern LEAVES = Pattern.compile("leaves$|^mangrove_roots$|^azalea$|^flowering_azalea$");
    private static final Pattern GLASS = Pattern.compile("glass$|^ice$|^frosted_ice$|^slime_block$|^honey_block$|^beacon$");

    private static String name(String state) {
        int from = state.indexOf(':') + 1, to = state.indexOf('[');
        return state.substring(from, to < 0 ? state.length() : to);
    }

    /** One property of a block state, "" when it has none of that name. */
    static String property(String state, String key) {
        int at = state.indexOf('[');
        while (at >= 0 && at < state.length() - 1) {
            int end = state.indexOf(',', at + 1);
            if (end < 0) end = state.length() - 1;
            if (state.startsWith(key + "=", at + 1)) return state.substring(at + key.length() + 2, end);
            at = end == state.length() - 1 ? -1 : end;
        }
        return "";
    }

    /** Fills in everything about palette number {@code i}; true = nothing is known about it, taken for a whole block. */
    private boolean shape(int i, String state, byte[] meet) {
        String n = name(state);
        pass[i] = 1;
        lamps[i] = lamp(n, state);
        if (n.equals("barrier") && !property(state, "waterlogged").equals("true")) {
            unseen[i] = true;
            ground(i, 1);
            return false;
        }
        if (NOTHING.matcher(n).find()) return false;
        if (n.equals("water") || n.equals("bubble_column") || n.equals("lava")) {
            liquid[i] = true;
            veil(i, meet, n.equals("lava") ? 0 : .93f, OPEN);
            return false;
        }
        if (n.equals("sea_lantern") || n.equals("jack_o_lantern")) { whole(i, meet); return false; }
        if (SMALL.matcher(n).find()) { liquid[i] = n.contains("seagrass") || n.contains("kelp") || n.endsWith("fire"); return false; }
        if (POST.matcher(n).find()) {
            feet[i] = n.endsWith("_door") && property(state, "open").equals("true") || n.equals("ladder") ? OPEN : WALL;
            if (n.endsWith("_door")) boxes(i, meet, panel(property(state, "facing"), property(state, "open").equals("true"), property(state, "hinge").equals("right")));
            else if (n.endsWith("_trapdoor")) {
                boolean open = property(state, "open").equals("true"), high = property(state, "half").equals("top");
                boxes(i, meet, open ? panel(property(state, "facing"), false, false) : high ? new float[] {0, 13, 0, 16, 16, 16} : new float[] {0, 0, 0, 16, 3, 16});
                if (!open) ground(i, high ? 1 : 3 / 16f);
            }
            return false;
        }
        if (LEAVES.matcher(n).find()) { veil(i, meet, .52f, WALL); soft[i] = true; return false; }
        if (GLASS.matcher(n).find()) {
            if (n.equals("tinted_glass")) veil(i, meet, .25f, GROUND); else veil(i, meet, .96f, GROUND);
            top[i] = 1;
            return false;
        }
        if (n.endsWith("_slab")) {
            String type = property(state, "type");
            if (type.equals("double")) whole(i, meet);
            else {
                boxes(i, meet, type.equals("top") ? new float[] {0, 8, 0, 16, 16, 16} : new float[] {0, 0, 0, 16, 8, 16});
                ground(i, type.equals("top") ? 1 : .5f);
            }
            return false;
        }
        if (n.endsWith("_stairs")) {
            boxes(i, meet, stairs(state));
            feet[i] = STAIR;
            top[i] = property(state, "half").equals("top") ? 1 : .5f;
            return false;
        }
        if (n.endsWith("_fence_gate") || n.endsWith("_fence") || n.endsWith("_wall")) {
            boolean wall = n.endsWith("_wall");
            if (n.endsWith("_gate")) { feet[i] = property(state, "open").equals("true") ? OPEN : WALL; return false; }
            boxes(i, meet, arms(state, wall ? 4 : 6, wall ? 12 : 10, wall ? 5 : 7, wall ? 11 : 9, wall));
            feet[i] = WALL;
            return false;
        }
        float high = n.endsWith("carpet") ? 1 : n.equals("snow") ? 2 * number(state, "layers", 1) : n.equals("farmland") || n.equals("dirt_path") ? 15 : n.endsWith("_bed") ? 9
                : n.endsWith("cake") ? 8 : n.equals("enchanting_table") ? 12 : n.equals("end_portal_frame") ? 13 : n.equals("stonecutter") ? 9 : n.equals("daylight_detector") ? 6
                : n.equals("sculk_shrieker") || n.endsWith("sculk_sensor") ? 8 : n.endsWith("campfire") ? 7 : n.equals("soul_sand") || n.equals("mud") ? 16 : 0;
        if (high == 16) whole(i, meet);
        else if (high > 0) {
            boxes(i, meet, new float[] {0, 0, 0, 16, high, 16});
            if (n.endsWith("campfire")) { feet[i] = WALL; return false; }
            ground(i, high / 16);
        } else if (n.endsWith("chest")) { boxes(i, meet, new float[] {1, 0, 1, 15, 14, 15}); feet[i] = WALL; }
        else if (n.equals("cactus") || n.equals("dragon_egg") || n.equals("conduit") || n.endsWith("anvil") || n.equals("lectern") || n.equals("grindstone") || n.equals("hopper")) {
            boxes(i, meet, new float[] {2, 0, 2, 14, n.equals("cactus") ? 16 : 13, 14});
            feet[i] = WALL;
        } else if (n.equals("spawner") || n.endsWith("_grate")) { veil(i, meet, .5f, WALL); soft[i] = true; }
        else {
            whole(i, meet);
            if (soft[i] = n.equals("magma_block")) feet[i] = WALL;
            return true;
        }
        return false;
    }

    private void whole(int i, byte[] meet) { meet[i] = FULL; ground(i, 1); }
    private void ground(int i, float t) { feet[i] = GROUND; top[i] = t; }
    private void veil(int i, byte[] meet, float through, byte foot) { meet[i] = VEIL; pass[i] = through; feet[i] = foot; }
    /** Six numbers a box, in sixteenths: from x y z, to x y z. */
    private void boxes(int i, byte[] meet, float[] b) {
        meet[i] = BOXES;
        boxes[i] = new float[b.length];
        for (int k = 0; k < b.length; k++) boxes[i][k] = b[k] / 16;
    }

    private static int number(String state, String key, int none) {
        String v = property(state, key);
        return v.isEmpty() || !Character.isDigit(v.charAt(0)) ? none : Integer.parseInt(v);
    }

    /** A closed door faces the way you push it: it stands on the side you come from. */
    private static float[] panel(String facing, boolean open, boolean right) {
        int f = "south west north east ".indexOf(facing + " ");
        int side = f < 0 ? 0 : f == 0 ? 0 : f == 6 ? 1 : f == 11 ? 2 : 3;
        if (open) side = side + (right ? 3 : 1) & 3;
        return switch (side) {
            case 0 -> new float[] {0, 0, 0, 16, 16, 3};
            case 1 -> new float[] {13, 0, 0, 16, 16, 16};
            case 2 -> new float[] {0, 0, 13, 16, 16, 16};
            default -> new float[] {0, 0, 0, 3, 16, 16};
        };
    }

    private static float[] stairs(String state) {
        boolean high = property(state, "half").equals("top");
        String shape = property(state, "shape");
        float low = high ? 0 : 8, up = high ? 8 : 16;
        // the four quarters of the step: north-west, north-east, south-west, south-east
        int back = switch (property(state, "facing")) { case "north" -> 0b0011; case "east" -> 0b1010; case "south" -> 0b1100; default -> 0b0101; };
        int left = switch (property(state, "facing")) { case "north" -> 0b0101; case "east" -> 0b0011; case "south" -> 0b1010; default -> 0b1100; };
        int full = shape.startsWith("outer") ? back & (shape.endsWith("left") ? left : ~left) : shape.startsWith("inner") ? back | (shape.endsWith("left") ? left : ~left & 15) : back;
        List<float[]> all = new ArrayList<>();
        all.add(new float[] {0, high ? 8 : 0, 0, 16, high ? 16 : 8, 16});
        for (int q = 0; q < 4; q++) if ((full >> q & 1) != 0) all.add(new float[] {(q & 1) * 8, low, (q >> 1) * 8, (q & 1) * 8 + 8, up, (q >> 1) * 8 + 8});
        return join(all);
    }

    /** The post in the middle and an arm to every side it is joined to. */
    private static float[] arms(String state, float a, float b, float c, float d, boolean wall) {
        List<float[]> all = new ArrayList<>();
        if (!wall || !property(state, "up").equals("false")) all.add(new float[] {a, 0, a, b, 16, b});
        String[] sides = {"north", "south", "west", "east"};
        for (int i = 0; i < 4; i++) {
            String v = property(state, sides[i]);
            if (v.isEmpty() || v.equals("false") || v.equals("none")) continue;
            float from = wall ? 0 : 6, to = v.equals("low") ? 14 : wall ? 16 : 15;
            all.add(i < 2 ? new float[] {c, from, i == 0 ? 0 : 8, d, to, i == 0 ? 8 : 16} : new float[] {i == 2 ? 0 : 8, from, c, i == 2 ? 8 : 16, to, d});
        }
        return join(all);
    }

    private static float[] join(List<float[]> all) {
        float[] out = new float[all.size() * 6];
        for (int i = 0; i < out.length; i++) out[i] = all.get(i / 6)[i % 6];
        return out;
    }

    private static Lamp lamp(String n, String state) {
        boolean lit = !property(state, "lit").equals("false"), soul = n.startsWith("soul_");
        if (n.endsWith("campfire")) return lit ? new Lamp(soul ? .6f : 1, .5f, soul) : null;
        if (n.equals("lantern") || n.endsWith("_lantern") && !n.equals("sea_lantern") && !n.equals("jack_o_lantern")) return new Lamp(soul ? .42f : .62f, property(state, "hanging").equals("true") ? .35f : .3f, soul);
        if (n.endsWith("torch") && !n.equals("redstone_torch") && !n.equals("redstone_wall_torch")) return new Lamp(soul ? .4f : .55f, .66f, soul);
        if (n.endsWith("candle") || n.endsWith("candle_cake")) return property(state, "lit").equals("true") ? new Lamp(.12f + .08f * number(state, "candles", 1), .5f, false) : null;
        if (n.equals("cave_vines") || n.equals("cave_vines_plant")) return property(state, "berries").equals("true") ? new Lamp(.34f, .4f, false) : null;
        if (n.equals("redstone_lamp") || n.endsWith("copper_bulb")) return property(state, "lit").equals("true") ? new Lamp(.6f, .5f, false) : null;
        if (n.endsWith("furnace") || n.equals("smoker")) return property(state, "lit").equals("true") ? new Lamp(.4f, .4f, false) : null;
        if (n.equals("respawn_anchor")) return number(state, "charges", 0) > 0 ? new Lamp(.4f, .8f, false) : null;
        if (n.equals("sea_pickle")) return property(state, "waterlogged").equals("true") ? new Lamp(.2f, .3f, true) : null;
        return switch (n) {
            case "glowstone", "shroomlight", "ochre_froglight", "jack_o_lantern" -> new Lamp(.66f, .5f, false);
            case "lava", "fire" -> new Lamp(.7f, .8f, false);
            case "sea_lantern", "pearlescent_froglight", "verdant_froglight", "beacon", "conduit" -> new Lamp(.66f, .5f, true);
            case "soul_fire" -> new Lamp(.4f, .5f, true);
            case "end_rod" -> new Lamp(.5f, .5f, true);
            case "nether_portal", "end_gateway", "end_portal" -> new Lamp(.35f, .5f, true);
            case "crying_obsidian" -> new Lamp(.2f, .5f, true);
            case "ender_chest", "enchanting_table", "glow_lichen" -> new Lamp(.12f, .5f, true);
            case "magma_block" -> new Lamp(.12f, 1, false);
            case "redstone_torch", "redstone_wall_torch" -> new Lamp(.12f, .66f, false);
            default -> null;
        };
    }

    // ------------------------------------------------------------------ rays

    /** What a ray met last: the cell it was in before the block it hit, the side of that block (0 x, 1 y, 2 z) and how far away it is. */
    static final class Ray {
        int x, y, z, side;
        float at;
        /** Did a block stop it (else it ran out, or left the box)? */
        boolean hit, out;
    }

    /** Is this point in no block (leaves count as a block, glass and water do not)? */
    boolean open(float x, float y, float z) {
        int cx = (int) Math.floor(x), cy = (int) Math.floor(y), cz = (int) Math.floor(z);
        if (!s.inside(cx, cy, cz)) return true;
        int i = s.at(cx, cy, cz);
        byte m = meets[i];
        if (m == CLEAR) return true;
        if (m == FULL) return false;
        int p = s.blocks[i];
        if (m == VEIL) return pass[p] > .9f;
        float[] b = boxes[p];
        x -= cx;
        y -= cy;
        z -= cz;
        for (int k = 0; k < b.length; k += 6) if (x > b[k] && x < b[k + 3] && y > b[k + 1] && y < b[k + 4] && z > b[k + 2] && z < b[k + 5]) return false;
        return true;
    }

    /**
     * How much light comes through from a point along a unit direction for {@code far} blocks: 0 = a block is in the way, 1 = free.
     * The cell {@code until} (a lamp, -1 = none) ends the way without stopping it. Starts anywhere, also outside the box.
     */
    float through(Ray r, float ox, float oy, float oz, float dx, float dy, float dz, float far, int until) {
        r.hit = false;
        r.out = true;
        r.at = far;
        r.x = -1;                                          // it never came into the box
        float t = 0;
        if (ox < 0 || oy < 0 || oz < 0 || ox >= s.sizeX || oy >= s.sizeY || oz >= s.sizeZ) {
            float to = far;
            for (int a = 0; a < 3; a++) {
                float o = a == 0 ? ox : a == 1 ? oy : oz, d = a == 0 ? dx : a == 1 ? dy : dz, size = a == 0 ? s.sizeX : a == 1 ? s.sizeY : s.sizeZ;
                if (Math.abs(d) < 1e-7f) { if (o < 0 || o >= size) return 1; continue; }
                float a0 = -o / d, a1 = (size - o) / d;
                t = Math.max(t, Math.min(a0, a1));
                to = Math.min(to, Math.max(a0, a1));
            }
            if (t >= to) return 1;
            t += 1e-4f;
        }
        float px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
        int x = Math.clamp((int) Math.floor(px), 0, s.sizeX - 1), y = Math.clamp((int) Math.floor(py), 0, s.sizeY - 1), z = Math.clamp((int) Math.floor(pz), 0, s.sizeZ - 1);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1, layer = s.sizeX * s.sizeZ;
        float ix = Math.abs(dx) < 1e-7f ? 1e9f : Math.abs(1 / dx), iy = Math.abs(dy) < 1e-7f ? 1e9f : Math.abs(1 / dy), iz = Math.abs(dz) < 1e-7f ? 1e9f : Math.abs(1 / dz);
        float nx = ix > 1e8f ? 1e9f : t + (dx > 0 ? x + 1 - px : px - x) * ix, ny = iy > 1e8f ? 1e9f : t + (dy > 0 ? y + 1 - py : py - y) * iy, nz = iz > 1e8f ? 1e9f : t + (dz > 0 ? z + 1 - pz : pz - z) * iz;
        int i = s.at(x, y, z);
        float left = 1;
        r.x = x;
        r.y = y;
        r.z = z;
        while (true) {
            if (i == until) { r.out = false; return left; }
            byte m = meets[i];
            if (m == FULL) {
                r.hit = true;
                r.out = false;
                r.at = t;
                return 0;
            }
            float next = Math.min(nx, Math.min(ny, nz));
            if (m == BOXES) {
                float at = box(r, boxes[s.blocks[i]], ox - x, oy - y, oz - z, dx, dy, dz, t, Math.min(next, far));
                if (at >= 0) {
                    r.hit = true;
                    r.out = false;
                    r.at = at;
                    r.x = x;
                    r.y = y;
                    r.z = z;
                    return 0;
                }
            } else if (m == VEIL) {
                // as much as the way through it is long: thin corners of leaves let more through
                float k = pass[s.blocks[i]];
                left *= 1 - (1 - k) * Math.min(1, (Math.min(next, far) - t) * 1.25f);
                if (left < .03f) { r.out = false; r.at = t; return 0; }
            }
            r.x = x;
            r.y = y;
            r.z = z;
            if (next >= far) { r.out = false; return left; }
            t = next;
            if (nx <= ny && nx <= nz) { x += sx; i += sx; nx += ix; r.side = 0; if (x < 0 || x >= s.sizeX) break; }
            else if (ny <= nz) { y += sy; i += sy * layer; ny += iy; r.side = 1; if (y < 0 || y >= s.sizeY) break; }
            else { z += sz; i += sz * s.sizeX; nz += iz; r.side = 2; if (z < 0 || z >= s.sizeZ) break; }
        }
        r.at = t;
        return left;
    }

    /** How much of what lies beyond the box reaches this cell at its edge: the light of the sky there tells whether something is above. */
    float outside(int cell) { return Math.clamp((sky(cell) - 4) / 8f, 0f, 1f); }

    /** Light of the sky (or sun) along a direction: {@link #through}, and nothing when the ray leaves the box below ground or under a roof. */
    float arrive(Ray r, float ox, float oy, float oz, float dx, float dy, float dz, float far) {
        float left = through(r, ox, oy, oz, dx, dy, dz, far, -1);
        if (left <= 0) return 0;
        if (!s.inside(r.x, r.y, r.z)) return left;
        // light from below the horizon is weaker: it comes off the land far away
        return left * outside(s.at(r.x, r.y, r.z)) * (dy < 0 ? .55f : 1);
    }

    /** Where a ray enters one of the boxes between {@code from} and {@code to}; -1 = it misses them. */
    private static float box(Ray r, float[] b, float ox, float oy, float oz, float dx, float dy, float dz, float from, float to) {
        float best = -1;
        for (int k = 0; k < b.length; k += 6) {
            float t0 = from, t1 = to;
            int side = r.side;
            for (int a = 0; a < 3; a++) {
                float o = a == 0 ? ox : a == 1 ? oy : oz, d = a == 0 ? dx : a == 1 ? dy : dz;
                if (Math.abs(d) < 1e-7f) { if (o <= b[k + a] || o >= b[k + 3 + a]) t1 = -1; continue; }
                float a0 = (b[k + a] - o) / d, a1 = (b[k + 3 + a] - o) / d;
                if (a0 > a1) { float w = a0; a0 = a1; a1 = w; }
                if (a0 > t0) { t0 = a0; side = a; }
                t1 = Math.min(t1, a1);
            }
            if (t0 < t1 - 1e-5f && (best < 0 || t0 < best)) { best = t0; r.side = side; }
        }
        return best;
    }

    /** Can one see from a to b (glass and water are no hindrance, leaves are)? */
    boolean sees(Ray r, float ax, float ay, float az, float bx, float by, float bz) {
        float dx = bx - ax, dy = by - ay, dz = bz - az, l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return l < 1e-4f || through(r, ax, ay, az, dx / l, dy / l, dz / l, l, -1) > .6f;
    }
}
