package com.krovex.client.lobby.place;

import com.krovex.client.lobby.place.SpawnModels.Face;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;

/** The blocks the game draws by hand instead of from a model file: chests, beds, signs (without their words), banners (without their pattern), heads, shulker boxes, pots, bells, statues. */
final class SpawnShapes {
    private SpawnShapes() {}

    private static final float HALF = (float) Math.PI, QUARTER = HALF / 2;
    private static final Map<String, Integer> DYES = Map.ofEntries(Map.entry("white", 0xF9FFFE), Map.entry("orange", 0xF9801D), Map.entry("magenta", 0xC74EBD),
            Map.entry("light_blue", 0x3AB3DA), Map.entry("yellow", 0xFED83D), Map.entry("lime", 0x80C71F), Map.entry("pink", 0xF38BAA), Map.entry("gray", 0x474F52),
            Map.entry("light_gray", 0x9D9D97), Map.entry("cyan", 0x169C9C), Map.entry("purple", 0x8932B8), Map.entry("blue", 0x3C44AA), Map.entry("brown", 0x835432),
            Map.entry("green", 0x5E7C16), Map.entry("red", 0xB02E26), Map.entry("black", 0x1D1D21));

    /** The colour of a banner's cloth. */
    static int dye(String path) { return DYES.getOrDefault(path.replaceAll("_(wall_)?banner$", ""), 0xFFFFFF); }

    /** Extra faces of this block, usually none. {@code path} = its name without "minecraft:". */
    static List<Face> of(String path, Map<String, String> props) {
        List<Face> out = new ArrayList<>();
        float yaw = switch (props.getOrDefault("facing", "south")) { case "west" -> 90; case "north" -> 180; case "east" -> 270; default -> 0; };
        float turned = props.containsKey("rotation") ? number(props.get("rotation")) * 22.5f : yaw;
        if (path.endsWith("chest")) chest(out, path, props, yaw);
        else if (path.endsWith("_bed")) bed(out, path.substring(0, path.length() - 4), props.getOrDefault("part", "foot").equals("head"), yaw);
        else if (path.endsWith("_hanging_sign")) hanging(out, path, props, turned);
        else if (path.endsWith("_sign")) sign(out, path, turned);
        else if (path.endsWith("_banner")) banner(out, path.endsWith("_wall_banner"), turned);
        else if (path.endsWith("_head") || path.endsWith("_skull")) head(out, path, turned, yaw);
        else if (path.endsWith("shulker_box")) shulker(out, path, props.getOrDefault("facing", "up"));
        else if (path.endsWith("copper_golem_statue")) statue(out, path, yaw);
        else switch (path) {
            case "decorated_pot" -> pot(out, yaw);
            case "bell" -> {
                SpawnModels.box(out, "minecraft:entity/bell/bell_body", 32, 32, 0, 0, new Matrix4f(), 0, 5, 6, 5, 6, 7, 6);
                SpawnModels.box(out, "minecraft:entity/bell/bell_body", 32, 32, 0, 13, new Matrix4f(), 0, 4, 4, 4, 8, 2, 8);
            }
            case "conduit" -> SpawnModels.box(out, "minecraft:entity/conduit/base", 32, 16, 0, 0, new Matrix4f(), 0, 5, 5, 5, 6, 6, 6);
            case "end_portal" -> plate(out, "minecraft:entity/end_portal", .75f);
            case "end_gateway" -> {
                SpawnModels.box(out, "minecraft:entity/end_portal", 16, 16, 0, 0, new Matrix4f(), 0, 0, 0, 0, 16, 16, 16);
                for (Face f : out) for (int k = 0; k < 4; k++) { f.uv[k * 2] = k < 2 ? 0 : 1; f.uv[k * 2 + 1] = k == 0 || k == 3 ? 0 : 1; }
            }
            default -> { }
        }
        return out;
    }

    private static float number(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; } }
    private static float radians(float degrees) { return (float) Math.toRadians(degrees); }
    private static Matrix4f around(float yaw) { return new Matrix4f().translate(.5f, .5f, .5f).rotateY(radians(-yaw)).translate(-.5f, -.5f, -.5f); }

    private static void plate(List<Face> out, String picture, float y) {
        Face f = new Face();
        f.picture = picture;
        float[] at = {0, y, 0, 0, y, 1, 1, y, 1, 1, y, 0}, uv = {0, 0, 0, 1, 1, 1, 1, 0};
        System.arraycopy(at, 0, f.at, 0, 12);
        System.arraycopy(uv, 0, f.uv, 0, 8);
        out.add(f);
    }

    private static void chest(List<Face> out, String path, Map<String, String> props, float yaw) {
        String half = props.getOrDefault("type", "single");
        String look = path.equals("ender_chest") ? "ender" : path.equals("trapped_chest") ? "trapped" : "normal";
        if (path.endsWith("copper_chest")) {
            look = "copper";
            for (String age : new String[] {"exposed", "weathered", "oxidized"}) if (path.contains(age)) look = "copper_" + age;
        }
        boolean left = half.equals("left"), right = half.equals("right");
        String picture = "minecraft:entity/chest/" + look + (left ? "_left" : right ? "_right" : "");
        Matrix4f m = around(yaw);
        float x = left ? 0 : 1, w = left || right ? 15 : 14;
        SpawnModels.box(out, picture, 64, 64, 0, 19, m, 0, x, 0, 1, w, 10, 14);
        SpawnModels.box(out, picture, 64, 64, 0, 0, m, 0, x, 9, 1, w, 5, 14);
        SpawnModels.box(out, picture, 64, 64, 0, 0, m, 0, left ? 0 : right ? 15 : 7, 7, 15, left || right ? 1 : 2, 4, 1);
    }

    private static void bed(List<Face> out, String colour, boolean head, float yaw) {
        String picture = "minecraft:entity/bed/" + colour;
        Matrix4f m = new Matrix4f().translate(0, .5625f, 0).rotateX(QUARTER).translate(.5f, .5f, .5f).rotateZ(HALF + radians(yaw)).translate(-.5f, -.5f, -.5f);
        SpawnModels.box(out, picture, 64, 64, 0, head ? 0 : 22, m, 0, 0, 0, 0, 16, 16, 6);
        for (int i = 0; i < 2; i++) {
            float roll = head ? i == 0 ? QUARTER : HALF : i == 0 ? 0 : HALF * 1.5f;
            SpawnModels.box(out, picture, 64, 64, 50, (head ? 6 : 0) + i * 12, new Matrix4f(m).rotateZ(roll).rotateX(QUARTER), 0, i == 0 ? 0 : -16, 6, head ? 0 : -16, 3, 3, 3);
        }
    }

    private static void sign(List<Face> out, String path, float yaw) {
        boolean wall = path.endsWith("_wall_sign");
        String picture = "minecraft:entity/signs/" + path.replaceAll("_(wall_)?sign$", "");
        Matrix4f m = new Matrix4f().translate(.5f, .5f, .5f).rotateY(radians(-yaw));
        if (wall) m.translate(0, -.3125f, -.4375f);
        m.scale(2 / 3f, -2 / 3f, -2 / 3f);
        SpawnModels.box(out, picture, 64, 32, 0, 0, m, 0, -12, -14, -1, 24, 12, 2);
        if (!wall) SpawnModels.box(out, picture, 64, 32, 0, 14, m, 0, -1, -2, -1, 2, 14, 2);
    }

    private static void hanging(List<Face> out, String path, Map<String, String> props, float yaw) {
        boolean wall = path.endsWith("_wall_hanging_sign"), middle = !wall && props.getOrDefault("attached", "false").equals("true");
        String picture = "minecraft:entity/signs/hanging/" + path.replaceAll("_(wall_)?hanging_sign$", "");
        Matrix4f m = new Matrix4f().translate(.5f, .9375f, .5f).rotateY(radians(-yaw)).translate(0, -.3125f, 0).scale(1, -1, -1);
        SpawnModels.box(out, picture, 64, 32, 0, 12, m, 0, -7, 0, -1, 14, 10, 2);
        if (wall) SpawnModels.box(out, picture, 64, 32, 0, 0, m, 0, -8, -6, -2, 16, 2, 4);
        if (middle) { SpawnModels.box(out, picture, 64, 32, 14, 6, m, 0, -6, -6, 0, 12, 6, 0); return; }
        for (int x = -5; x <= 5; x += 10) for (int i = 0; i < 2; i++) {
            SpawnModels.box(out, picture, 64, 32, i * 6, 6, new Matrix4f(m).translate(x / 16f, -6 / 16f, 0).rotateY(i == 0 ? -QUARTER / 2 : QUARTER / 2), 0, -1.5f, 0, 0, 3, 6, 0);
        }
    }

    private static void banner(List<Face> out, boolean wall, float yaw) {
        Matrix4f m = new Matrix4f().translate(.5f, 0, .5f).rotateY(radians(-yaw)).scale(2 / 3f, -2 / 3f, -2 / 3f);
        float y = wall ? -20.5f : -44;
        if (!wall) SpawnModels.box(out, "minecraft:entity/banner_base", 64, 64, 44, 0, m, 0, -1, -42, -1, 2, 42, 2);
        SpawnModels.box(out, "minecraft:entity/banner_base", 64, 64, 0, 42, m, 0, -10, y, wall ? 9.5f : -1, 20, 2, 2);
        int cloth = out.size();
        SpawnModels.box(out, "minecraft:entity/banner/base", 64, 64, 0, 0, m, 0, -10, y, wall ? 8.5f : -2, 20, 40, 1);
        for (Face f : out.subList(cloth, out.size())) f.tint = 0;
    }

    private static void head(List<Face> out, String path, float yaw, float facing) {
        boolean wall = path.contains("_wall_");
        String who = path.replaceAll("_(wall_)?(head|skull)$", "");
        Matrix4f m = new Matrix4f();
        if (wall) m.translate(.5f - (float) -Math.sin(radians(facing)) * .25f, .25f, .5f - (float) Math.cos(radians(facing)) * .25f);
        else m.translate(.5f, 0, .5f);
        m.scale(-1, -1, 1).rotateY(radians(wall ? facing + 180 : yaw));
        String picture = "minecraft:entity/" + switch (who) {
            case "skeleton" -> "skeleton/skeleton";
            case "wither_skeleton" -> "skeleton/wither_skeleton";
            case "zombie" -> "zombie/zombie";
            case "creeper" -> "creeper/creeper";
            case "piglin" -> "piglin/piglin";
            case "dragon" -> "enderdragon/dragon";
            default -> "player/wide/steve";
        };
        if (who.equals("dragon")) {
            m.translate(0, -7.986666f / 16, 0).scale(.75f);
            SpawnModels.box(out, picture, 256, 256, 176, 44, m, 0, -6, -1, -24, 12, 5, 16);
            SpawnModels.box(out, picture, 256, 256, 112, 30, m, 0, -8, -8, -10, 16, 16, 16);
            for (int x = -5; x <= 3; x += 8) {
                SpawnModels.box(out, picture, 256, 256, 0, 0, m, 0, x, -12, -4, 2, 4, 6);
                SpawnModels.box(out, picture, 256, 256, 112, 0, m, 0, x, -3, -22, 2, 2, 4);
            }
            SpawnModels.box(out, picture, 256, 256, 176, 65, m, 0, -6, 4, -24, 12, 4, 16);
            return;
        }
        if (who.equals("piglin")) {
            SpawnModels.box(out, picture, 64, 64, 0, 0, m, 0, -5, -8, -4, 10, 8, 8);
            SpawnModels.box(out, picture, 64, 64, 31, 1, m, 0, -2, -4, -5, 4, 4, 1);
            SpawnModels.box(out, picture, 64, 64, 51, 6, new Matrix4f(m).translate(4.5f / 16, -6 / 16f, 0).rotateZ(-HALF / 6), 0, 0, 0, -2, 1, 5, 4);
            SpawnModels.box(out, picture, 64, 64, 39, 6, new Matrix4f(m).translate(-4.5f / 16, -6 / 16f, 0).rotateZ(HALF / 6), 0, -1, 0, -2, 1, 5, 4);
            return;
        }
        boolean flat = who.contains("skeleton") || who.equals("creeper");
        SpawnModels.box(out, picture, 64, flat ? 32 : 64, 0, 0, m, 0, -4, -8, -4, 8, 8, 8);
        if (!flat) SpawnModels.box(out, picture, 64, 64, 32, 0, m, .25f, -4, -8, -4, 8, 8, 8);
    }

    private static void shulker(List<Face> out, String path, String facing) {
        String colour = path.equals("shulker_box") ? "" : "_" + path.replace("_shulker_box", "");
        Matrix4f m = new Matrix4f().translate(.5f, .5f, .5f);
        switch (facing) {
            case "down" -> m.rotateX(HALF);
            case "north" -> m.rotateX(-QUARTER);
            case "south" -> m.rotateX(QUARTER);
            case "west" -> m.rotateZ(QUARTER);
            case "east" -> m.rotateZ(-QUARTER);
            default -> { }
        }
        m.scale(1, -1, -1).translate(0, -1, 0);
        SpawnModels.box(out, "minecraft:entity/shulker/shulker" + colour, 64, 64, 0, 28, m, -.02f, -8, 16, -8, 16, 8, 16);      // a hair smaller: it is behind the lid
        SpawnModels.box(out, "minecraft:entity/shulker/shulker" + colour, 64, 64, 0, 0, m, 0, -8, 8, -8, 16, 12, 16);
    }

    private static void pot(List<Face> out, float yaw) {
        Matrix4f m = around(yaw);
        String base = "minecraft:entity/decorated_pot/decorated_pot_base";
        SpawnModels.box(out, base, 32, 32, 0, 0, m, -.1f, 4, 17, 4, 8, 3, 8);
        SpawnModels.box(out, base, 32, 32, 0, 5, m, .2f, 5, 16, 5, 6, 1, 6);
        int sides = out.size();
        SpawnModels.box(out, base, 32, 32, 0, 0, m, 0, 1, 0, 1, 14, 16, 14);
        for (int i = sides; i < out.size(); i++) {
            Face f = out.get(i);
            boolean flat = Math.abs(f.normal().y) > .5f;
            if (!flat) f.picture = "minecraft:entity/decorated_pot/decorated_pot_side";
            for (int k = 0; k < 4; k++) {
                f.uv[k * 2] = flat ? (f.at[k * 3] * 16 - 1) / 32 : (k == 0 || k == 3 ? 15 : 1) / 16f;
                f.uv[k * 2 + 1] = flat ? (f.at[k * 3 + 2] * 16 + 12) / 32 : 1 - f.at[k * 3 + 1];
            }
        }
    }

    private static void statue(List<Face> out, String path, float yaw) {
        String age = path.replace("waxed_", "").replace("copper_golem_statue", ""), picture = "minecraft:entity/copper_golem/" + age + "copper_golem";
        Matrix4f m = new Matrix4f().translate(.5f, 0, .5f).rotateZ(HALF).rotateY(radians(yaw + 180));
        float[][] boxes = {{0, 15, -4, -11, -3, 8, 6, 6}, {0, 0, -4, -16, -5, 8, 5, 10}, {56, 0, -1, -13, -6, 2, 3, 2}, {37, 8, -1, -20, -1, 2, 4, 2}, {37, 0, -2, -24, -2, 4, 4, 4},
                {36, 16, -7, -12, -2, 3, 10, 4}, {50, 16, 4, -12, -2, 3, 10, 4}, {0, 27, -4, -5, -2, 4, 5, 4}, {16, 27, 0, -5, -2, 4, 5, 4}};
        for (float[] b : boxes) SpawnModels.box(out, picture, 64, 64, b[0], b[1], m, 0, b[2], b[3], b[4], b[5], b[6], b[7]);
    }
}
