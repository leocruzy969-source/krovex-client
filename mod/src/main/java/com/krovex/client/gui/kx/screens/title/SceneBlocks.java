package com.krovex.client.gui.kx.screens.title;

/** The blocks the Scene landscape can be made of: their shape and the game textures on their top, sides and bottom. */
final class SceneBlocks {
    private SceneBlocks() {}

    /** Shapes (see {@link SceneTracer}): CUBE fills its cell, LEAF is a cube with holes, CROSS two crossed pictures, FLAT a thin picture near the floor, VINE a picture on one side, LAYER a thin sheet of snow. */
    static final byte NONE = 0, CUBE = 1, LEAF = 2, CROSS = 3, LIQUID = 4, PRICKLY = 5, FLAT = 6, VINE = 7, LAYER = 8;
    /** Colouring: PLAIN as painted, TINT_GRASS / TINT_LEAF times the colour of the place, OVERLAY grass block (only its fringe is coloured). */
    static final byte PLAIN = 0, TINT_GRASS = 1, TINT_LEAF = 2, OVERLAY = 3;

    static final int AIR = 0, GRASS = 1, DIRT = 2, STONE = 3, SAND = 4, SANDSTONE = 5, SNOWGRASS = 6, SNOW = 7, GRAVEL = 8, WATER = 9,
            ICE = 10, COARSE = 11, ANDESITE = 12, GRANITE = 13, DIORITE = 14, CLAY = 15, MUD = 16, PODZOL = 17, MOSS = 18, RED_SAND = 19,
            TERRA = 20, TERRA_ORANGE = 21, TERRA_YELLOW = 22, TERRA_WHITE = 23, TERRA_RED = 24, TERRA_BROWN = 25, TERRA_GREY = 26,
            PACKED_ICE = 27, COBBLE = 28, TUFF = 29,
            LOG = 30,                                   // + tree kind (0..7)
            LEAVES = 40,                                // + tree kind (0..7)
            CACTUS = 50, LILY = 51, PETALS = 52, SNOW_LAYER = 53, VINE_W = 54, VINE_E = 55, VINE_N = 56, VINE_S = 57,
            SHORT_GRASS = 60, TALL_LOW = 61, TALL_TOP = 62, FERN = 63, POPPY = 64, DANDELION = 65, CORNFLOWER = 66, OXEYE = 67, ALLIUM = 68,
            AZURE = 69, DEAD_BUSH = 70, FIREFLY_BUSH = 71, HANGING_MOSS = 72, SUGAR_CANE = 73, SEAGRASS = 74, SEAGRASS_LOW = 75,
            SEAGRASS_TOP = 76, KELP = 77, KELP_TOP = 78, DRY_GRASS = 79, BUSH = 80, TULIP_RED = 81, TULIP_PINK = 82, ORCHID = 83,
            LFERN_LOW = 84, LFERN_TOP = 85;
    static final int COUNT = 90;

    static final byte[] SHAPE = new byte[COUNT], COLOUR = new byte[COUNT];
    static final String[] TOP = new String[COUNT], SIDE = new String[COUNT], BOTTOM = new String[COUNT];

    private static void block(int id, byte shape, byte colour, String top, String side, String bottom) {
        SHAPE[id] = shape; COLOUR[id] = colour; TOP[id] = top; SIDE[id] = side; BOTTOM[id] = bottom;
    }
    private static void cube(int id, String all) { block(id, CUBE, PLAIN, all, all, all); }
    private static void cross(int id, byte colour, String tex) { block(id, CROSS, colour, tex, tex, tex); }

    static {
        block(GRASS, CUBE, OVERLAY, "grass_block_top", "grass_block_side", "dirt");
        cube(DIRT, "dirt"); cube(STONE, "stone"); cube(SAND, "sand");
        block(SANDSTONE, CUBE, PLAIN, "sandstone_top", "sandstone", "sandstone_bottom");
        block(SNOWGRASS, CUBE, PLAIN, "snow", "grass_block_snow", "dirt");
        cube(SNOW, "snow"); cube(GRAVEL, "gravel");
        block(WATER, LIQUID, PLAIN, "water_still", "water_still", "water_still");
        cube(ICE, "ice"); cube(COARSE, "coarse_dirt"); cube(ANDESITE, "andesite"); cube(GRANITE, "granite"); cube(DIORITE, "diorite");
        cube(CLAY, "clay"); cube(MUD, "mud"); block(PODZOL, CUBE, PLAIN, "podzol_top", "podzol_side", "dirt"); cube(MOSS, "moss_block");
        cube(RED_SAND, "red_sand"); cube(TERRA, "terracotta"); cube(TERRA_ORANGE, "orange_terracotta"); cube(TERRA_YELLOW, "yellow_terracotta");
        cube(TERRA_WHITE, "white_terracotta"); cube(TERRA_RED, "red_terracotta"); cube(TERRA_BROWN, "brown_terracotta");
        cube(TERRA_GREY, "light_gray_terracotta"); cube(PACKED_ICE, "packed_ice"); cube(COBBLE, "mossy_cobblestone"); cube(TUFF, "tuff");
        for (int k = 0; k < SceneSpec.TREES.length; k++) {
            String n = SceneSpec.TREES[k];
            block(LOG + k, CUBE, PLAIN, n + "_log_top", n + "_log", n + "_log_top");
            boolean painted = "cherry".equals(n) || "pale_oak".equals(n);      // already in colour; the rest are grey
            block(LEAVES + k, LEAF, painted ? PLAIN : TINT_LEAF, n + "_leaves", n + "_leaves", n + "_leaves");
        }
        block(CACTUS, PRICKLY, PLAIN, "cactus_top", "cactus_side", "cactus_bottom");
        block(LILY, FLAT, TINT_LEAF, "lily_pad", "lily_pad", "lily_pad");
        block(PETALS, FLAT, PLAIN, "pink_petals", "pink_petals", "pink_petals");
        block(SNOW_LAYER, LAYER, PLAIN, "snow", "snow", "snow");
        for (int id = VINE_W; id <= VINE_S; id++) block(id, VINE, TINT_LEAF, "vine", "vine", "vine");
        cross(SHORT_GRASS, TINT_GRASS, "short_grass"); cross(TALL_LOW, TINT_GRASS, "tall_grass_bottom"); cross(TALL_TOP, TINT_GRASS, "tall_grass_top");
        cross(FERN, TINT_GRASS, "fern"); cross(LFERN_LOW, TINT_GRASS, "large_fern_bottom"); cross(LFERN_TOP, TINT_GRASS, "large_fern_top");
        cross(POPPY, PLAIN, "poppy"); cross(DANDELION, PLAIN, "dandelion"); cross(CORNFLOWER, PLAIN, "cornflower");
        cross(OXEYE, PLAIN, "oxeye_daisy"); cross(ALLIUM, PLAIN, "allium"); cross(AZURE, PLAIN, "azure_bluet");
        cross(TULIP_RED, PLAIN, "red_tulip"); cross(TULIP_PINK, PLAIN, "pink_tulip"); cross(ORCHID, PLAIN, "blue_orchid");
        cross(DEAD_BUSH, PLAIN, "dead_bush"); cross(FIREFLY_BUSH, PLAIN, "firefly_bush"); cross(HANGING_MOSS, PLAIN, "pale_hanging_moss");
        cross(SUGAR_CANE, TINT_GRASS, "sugar_cane"); cross(SEAGRASS, PLAIN, "seagrass"); cross(SEAGRASS_LOW, PLAIN, "tall_seagrass_bottom");
        cross(SEAGRASS_TOP, PLAIN, "tall_seagrass_top"); cross(KELP, PLAIN, "kelp_plant"); cross(KELP_TOP, PLAIN, "kelp");
        cross(DRY_GRASS, PLAIN, "short_dry_grass"); cross(BUSH, TINT_GRASS, "bush");
    }
}
