package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Krovex wings and hats (Cosmetics page). Built from small coloured boxes in model space and drawn by
 * a player layer of their own ({@link OutfitFeature}), so they follow the player's body and head exactly.
 * Your own come from the "capes" module values "wings" / "hat"; other Krovex players' come from the cape server (CapeSync).
 */
public final class Outfits {
    private Outfits() {}

    public static final String[] WING_NAMES = {"None", "Angel", "Dragon", "Theme colour", "Butterfly", "Your sky"};
    public static final String[] WING_KEYS = {null, "angel", "dragon", "theme", "butterfly", "sky"};
    /** Index of the "Your sky" wings: they show the same sky as the "Your sky" cape (Capes.skyKind, SkyCloth). */
    public static final int WING_SKY = 5;
    public static final String[] HAT_NAMES = {"None", "Top hat", "Crown", "Bandana", "Halo"};
    public static final String[] HAT_KEYS = {null, "tophat", "crown", "bandana", "halo"};

    public static int myWings() { return (int) Math.clamp(Math.round(Features.value("capes", "wings", 0)), 0, WING_KEYS.length - 1); }
    public static int myHat() { return (int) Math.clamp(Math.round(Features.value("capes", "hat", 0)), 0, HAT_KEYS.length - 1); }

    /**
     * Shoulder pets, trails and emotes: the keys the cape server knows (same allow-lists in cape-server/src/index.js).
     * Pets and trails: index 0 = "none"; your own are the "capes" module values "pet" / "trail" (indexes into these lists).
     * Emotes have no "none": every entry is an emote.
     */
    public static final String[] PET_KEYS = {"none", "slime", "cat", "bird", "ghost", "robot", "minik", "dragon", "bee", "fox", "penguin", "duck"};
    public static final String[] TRAIL_KEYS = {"none", "sparks", "hearts", "flames", "notes", "stars", "snow", "bubbles", "petals", "sparkle", "smoke"};
    public static final String[] EMOTE_KEYS = {"wave", "clap", "dab", "salute", "cheer", "facepalm", "point", "shrug",
            "tpose", "bow", "think", "flex", "laugh", "jacks", "twerk", "spin", "sit", "headbang", "victory",
            "highfive", "handshake", "fistbump", "groove", "shuffle", "robot", "disco"};

    public static int myPet() { return (int) Math.clamp(Math.round(Features.value("capes", "pet", 0)), 0, PET_KEYS.length - 1); }
    public static int myTrail() { return (int) Math.clamp(Math.round(Features.value("capes", "trail", 0)), 0, TRAIL_KEYS.length - 1); }

    /** Index of an emote key in EMOTE_KEYS, -1 = not an emote. */
    public static int emoteIndex(Object key) {
        if (!(key instanceof String s)) return -1;
        for (int i = 0; i < EMOTE_KEYS.length; i++) if (EMOTE_KEYS[i].equals(s)) return i;
        return -1;
    }

    /** Index of a stored or sent name; 0 = none or not known here. Sky wings travel as "sky-" + the sky. */
    public static int indexOf(String[] keys, Object key) {
        if (!(key instanceof String s)) return 0;
        if (keys == WING_KEYS && s.startsWith("sky-")) return SkyCloth.index(s.substring(4)) < 0 ? 0 : WING_SKY;
        for (int i = 1; i < keys.length; i++) if (keys[i].equals(s)) return i;
        return 0;
    }

    private static Identifier white;

    /** A small plain white texture: every box gets its colour from the vertex colour. */
    static Identifier white() {
        if (white != null) return white;
        NativeImage img = new NativeImage(4, 4, true);
        for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) img.setColorArgb(x, y, 0xFFFFFFFF);
        Identifier id = Identifier.of("krovex-client", "outfits/white");
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "krovex_outfit", img));
        return white = id;
    }

    /** True when this player wears Krovex wings (then a normal Minecraft cape is hidden, the wings replace it). */
    public static boolean wearsWings(PlayerEntityRenderState state) {
        try { return worn(state)[0] > 0; } catch (RuntimeException e) { return false; }
    }

    /**
     * A normal (not Krovex) cape is hidden while Krovex wings are worn. Set on the render state, so cape mods that draw the
     * cape themselves (WaveyCapes) leave it out too.
     */
    public static void hideCape(PlayerEntityRenderState state) {
        if (!state.capeVisible || state.skinTextures == null || state.skinTextures.cape() == null) return;
        if (!"krovex-client".equals(state.skinTextures.cape().texturePath().getNamespace()) && wearsWings(state)) state.capeVisible = false;
    }

    // ------------------------------------------------------------------ the menu figure (Dock title / pause look)

    private static WeakReference<PlayerEntityRenderState> figure = new WeakReference<>(null);
    private static PlayerEntityRenderState figureDone;
    private static PlayerEntityModel figureModel;

    /**
     * Marks {@code state} as the menu figure of your own player (PauseModel.drawFigure): it wears your own wings, hat and
     * pet, whatever its entity id, also with no world loaded. By identity, so no other render state is touched.
     */
    public static void markFigure(PlayerEntityRenderState state) {
        figure = new WeakReference<>(state);
        figureDone = null;
        white();                                             // made here, not in the middle of a render pass
    }

    /** True for the render state marked with {@link #markFigure}. */
    public static boolean isFigure(PlayerEntityRenderState state) { return state != null && figure.get() == state; }

    /** True when the figure's wings, hat and pet were already drawn by {@link #renderFigure} (the cape hook then skips them). */
    public static boolean figureDrawn(PlayerEntityRenderState state) { return state != null && figureDone == state; }

    /**
     * Draws the figure's wings, hat and pet without the cape renderer (some cape mods, e.g. WaveyCapes, take that renderer
     * off the player). {@code gui} = the matrices the GUI entity renderer gets; the steps below are the ones vanilla then
     * does for an upright player facing the viewer (EntityGuiElementRenderer, LivingEntityRenderer, PlayerEntityRenderer).
     */
    public static void renderFigure(PlayerEntityRenderState state, Vector3f translation, Quaternionf rotation, MatrixStack gui,
                                    OrderedRenderCommandQueue queue) {
        if (figureModel == null)
            figureModel = new PlayerEntityModel(MinecraftClient.getInstance().getLoadedEntityModels().getModelPart(EntityModelLayers.PLAYER), false);
        MatrixStack m = new MatrixStack();
        m.peek().copy(gui.peek());
        m.translate(translation.x, translation.y, translation.z);
        m.multiply(rotation);
        m.scale(-1, -1, 1);
        m.scale(.9375f, .9375f, .9375f);
        m.translate(0f, -1.501f, 0f);
        render(m, queue, state.light, state, figureModel, false);
        figureDone = state;
    }

    /** Wings, hat and the sky of sky wings this player wears ({wings, hat, index into SkyCloth.KINDS, 1 = your own}; 0 = none). */
    private static int[] worn(PlayerEntityRenderState state) {
        if (isFigure(state)) return new int[] {myWings(), myHat(), Capes.mySky(), 1};
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null && state.id == mc.player.getId()) return new int[] {myWings(), myHat(), Capes.mySky(), 1};
        if (mc.world == null) return new int[4];
        var e = mc.world.getEntityById(state.id);
        if (!(e instanceof PlayerEntity p)) return new int[4];
        UUID id = p.getUuid();
        return new int[] {CapeSync.wingsOf(id), CapeSync.hatOf(id), CapeSync.wingSkyOf(id), 0};
    }

    /** Draws wings and hat; {@code elytra} = the player wears an elytra (no wings then). */
    public static void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state,
                              BipedEntityModel<PlayerEntityRenderState> model, boolean elytra) {
        if (state.invisible) return;
        // shoulder pets ride on the same hook (Pets draws them from boxes, like the wings and hats below)
        try { Pets.render(matrices, queue, light, state, model); } catch (RuntimeException ignored) { }
        int[] w = worn(state);
        if (w[0] == 0 && w[1] == 0) return;
        Identifier tex;
        try { tex = white(); } catch (RuntimeException e) { return; }
        float age = state.age;
        int ov = HitColour.overlay(OverlayTexture.DEFAULT_UV);
        model.setAngles(state);
        if (w[1] > 0) {
            List<float[]> boxes = new ArrayList<>();
            hat(w[1], age, state.equippedHeadStack != null && !state.equippedHeadStack.isEmpty(), boxes);
            matrices.push();
            model.getRootPart().applyTransform(matrices);
            model.head.applyTransform(matrices);
            int l = w[1] == 4 ? 0xF000F0 : light;                    // the halo glows
            queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(tex), (entry, vc) -> emit(entry, vc, l, boxes, ov));
            matrices.pop();
        }
        if (w[0] > 0 && !elytra && !state.isGliding) {
            // sky wings are a window into the sky, with thin lines of light round their feathers
            SkyCloth.Cloth cloth = w[0] == WING_SKY ? SkyCloth.worn(w[2], w[3] == 1) : null;
            SkyCloth.Picture picture = cloth == null ? null : SkyCloth.sky(cloth);
            List<float[]> boxes = new ArrayList<>(), rims = new ArrayList<>();
            if (picture != null) skyWing(boxes, rims, cloth.still.rim());
            else wing(w[0], w[2], boxes);
            SkyMesh.View view = null;
            if (picture != null) {
                matrices.push();
                model.getRootPart().applyTransform(matrices);
                model.body.applyTransform(matrices);
                view = new SkyMesh.View(matrices, picture);
                matrices.pop();
            }
            SkyMesh.View sky = view;
            boolean still = state.limbSwingAmplitude < .05f;            // standing: slow, small beats; walking: faster
            float speed = still ? .12f : .2f;
            float flap = (float) Math.sin(age * speed) * (still ? 8 : 12);
            for (int side = -1; side <= 1; side += 2) {
                matrices.push();
                model.getRootPart().applyTransform(matrices);
                model.body.applyTransform(matrices);
                matrices.translate(side * 1.5f / 16f, 2.5f / 16f, 2.3f / 16f);
                matrices.scale(side, 1, 1);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-(28 + flap)));
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-12));
                if (sky != null) SkyMesh.wing(matrices, queue, sky, picture, boxes, rims, ov);
                else queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(tex), (entry, vc) -> emit(entry, vc, light, boxes, ov));
                matrices.pop();
            }
        }
    }

    // ------------------------------------------------------------------ shapes (pixels; y down, -z = face)

    static void box(List<float[]> out, float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
        out.add(new float[] {x0, y0, z0, x1, y1, z1, Float.intBitsToFloat(0xFF000000 | rgb)});
    }

    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    /**
     * One wing (index into WING_KEYS) as plain coloured boxes {x0, y0, z0, x1, y1, z1, colour as float bits}, reaching out
     * along +x from the shoulder joint at the origin; {@code sky} = the sky of the "Your sky" wings (index into SkyCloth.KINDS).
     */
    public static List<float[]> wingBoxes(int style, int sky) {
        List<float[]> b = new ArrayList<>();
        if (style > 0 && style < WING_KEYS.length) wing(style, sky, b);
        return b;
    }

    private static final float[] SKY_FEATHERS = {6.5f, 9.2f, 11.4f, 12.8f, 13f, 11.8f, 9.4f};

    /** The "Your sky" wing: stepped, pointed feathers of sky with thin rims of light between them and along the top. */
    private static void skyWing(List<float[]> sky, List<float[]> rims, int rim) {
        box(sky, 0, -.8f, .1f, 15.2f, .9f, .9f, 0xFFFFFF);
        box(rims, 0, -1.05f, .1f, 15.3f, -.75f, .9f, rim);
        box(rims, 15.1f, -1.1f, .15f, 15.3f, 2.4f, .85f, rim);
        int line = mix(rim, 0x000000, .3f);
        for (int k = 0; k < SKY_FEATHERS.length; k++) {
            float x0 = .3f + k * 2.12f, x1 = x0 + 2.12f, y = SKY_FEATHERS[k], z = k % 2 == 0 ? .2f : .32f;
            box(sky, x0, .8f, z, x1, y, z + .5f, k % 2 == 0 ? 0xFFFFFF : 0xE4E4E4);
            box(sky, x0 + .55f, y, z, x1 - .55f, y + 1.3f, z + .5f, k % 2 == 0 ? 0xFFFFFF : 0xE4E4E4);
            box(rims, x0 + .45f, y + 1.2f, z - .06f, x1 - .45f, y + 1.42f, z + .56f, rim);
            box(rims, x0, y - .1f, z - .06f, x0 + .6f, y + .12f, z + .56f, rim);
            box(rims, x1 - .6f, y - .1f, z - .06f, x1, y + .12f, z + .56f, rim);
            if (k > 0) box(rims, x0 - .08f, .9f, .12f, x0 + .08f, Math.max(y, SKY_FEATHERS[k - 1]), .9f, line);
        }
    }

    /** One wing reaching out along +x from the shoulder joint at the origin (mirrored for the other side). */
    private static void wing(int style, int sky, List<float[]> b) {
        int accent = Features.accentBright() & 0xFFFFFF;
        switch (style) {
            case WING_SKY -> {   // the sky in little squares, for everything that draws wings as plain boxes
                List<float[]> panes = new ArrayList<>();
                skyWing(panes, b, SkyCloth.rim(sky));
                for (float[] p : panes) {
                    int nx = Math.max(1, Math.round(p[3] - p[0])), ny = Math.max(1, Math.round(p[4] - p[1]));
                    float sx = (p[3] - p[0]) / nx, sy = (p[4] - p[1]) / ny;
                    for (int i = 0; i < nx; i++) for (int j = 0; j < ny; j++) {
                        float x = p[0] + i * sx, y = p[1] + j * sy;
                        box(b, x, y, p[2], x + sx, y + sy, p[5], SkyCloth.colourAt(sky, 5 + (x + sx / 2) * .9f, 1.5f + y + sy / 2));
                    }
                }
            }
            case 2 -> {          // dragon: dark bones with purple membrane panels
                int bone = 0x1B1024, skin = 0x4A1F6E, edge = 0x7C3AED;
                box(b, 0, -.5f, 0, 13, 1, .9f, bone);
                for (int k = 0; k < 4; k++) {
                    float x0 = 1 + k * 3.2f, len = 11 - k * 1.6f;
                    box(b, x0, 1, .3f, x0 + 3.2f, 1 + len, .6f, k % 2 == 0 ? skin : mix(skin, 0, .2f));
                    box(b, x0 + 3f, 0, .2f, x0 + 3.5f, 1 + len + .8f, .7f, bone);
                    box(b, x0, 1 + len - .5f, .25f, x0 + 3.2f, 1 + len, .65f, edge);
                }
                box(b, 13, -1.5f, .1f, 14.2f, .5f, .8f, bone);          // claw
            }
            case 4 -> {          // butterfly: an upper and a lower lobe with spots
                int main = 0x7C3AED, light = 0xC4B5FD, dot = 0xFFE15A, rim = 0x1A0B3D;
                box(b, 0, -9, .3f, 10, 1, .6f, main);
                box(b, 1, -8, .25f, 9, 0, .65f, light);
                box(b, 3, -6, .2f, 5, -4, .7f, dot);
                box(b, 6.5f, -4, .2f, 8, -2.5f, .7f, dot);
                box(b, 9.6f, -9, .2f, 10.4f, 1, .7f, rim);
                box(b, 0, 1, .3f, 7, 8, .6f, main);
                box(b, .8f, 1.8f, .25f, 6.2f, 7.2f, .65f, light);
                box(b, 3, 4, .2f, 4.5f, 5.5f, .7f, dot);
            }
            default -> {         // angel (1) and theme colour (3): bone and layered feathers
                int top = style == 3 ? mix(accent, 0xFFFFFF, .15f) : 0xFFFFFF;
                int deep = style == 3 ? mix(accent, 0x000000, .35f) : 0xDDE3F0;
                box(b, 0, -.5f, 0, 14, 1.6f, 1, top);
                float[] len = {7, 9.5f, 11, 11.5f, 10.5f, 8.5f};
                for (int k = 0; k < len.length; k++) {
                    float x0 = .4f + k * 2.3f;
                    box(b, x0, 1, .15f, x0 + 2.7f, 1 + len[k], .85f, k % 2 == 0 ? top : deep);
                }
                box(b, 13.2f, -1.2f, .1f, 15.5f, 3.5f, .9f, deep);      // tip
            }
        }
    }

    private static void hat(int style, float age, boolean helmet, List<float[]> b) {
        float lift = helmet ? -1.2f : 0;                    // sit on top of a helmet
        switch (style) {
            case 1 -> {          // top hat
                box(b, -5.2f, -8.7f + lift, -5.2f, 5.2f, -8f + lift, 5.2f, 0x141414);
                box(b, -3.6f, -10.2f + lift, -3.6f, 3.6f, -8.7f + lift, 3.6f, 0x7F1D1D);
                box(b, -3.5f, -15.5f + lift, -3.5f, 3.5f, -10.2f + lift, 3.5f, 0x1A1A1A);
            }
            case 2 -> {          // crown: gold ring with points and gems
                int gold = 0xF5C542, dark = 0xC9971C;
                float y0 = -10.2f + lift, y1 = -8f + lift, r = 4.4f, t = .7f;
                box(b, -r, y0, -r, r, y1, -r + t, gold);
                box(b, -r, y0, r - t, r, y1, r, gold);
                box(b, -r, y0, -r, -r + t, y1, r, dark);
                box(b, r - t, y0, -r, r, y1, r, dark);
                float[] at = {-r, 0, r};
                for (float px : at) for (float pz : at) {
                    if (px == 0 && pz == 0) continue;
                    if (px != -r && px != r && pz != -r && pz != r) continue;
                    float cx = Math.clamp(px, -r + .35f, r - .35f), cz = Math.clamp(pz, -r + .35f, r - .35f);
                    box(b, cx - .5f, y0 - 1.8f, cz - .5f, cx + .5f, y0, cz + .5f, gold);
                }
                box(b, -.8f, y0 + .5f, -r - .15f, .8f, y1 - .5f, -r + .2f, 0xE0245E);
                box(b, -.8f, y0 + .5f, r - .2f, .8f, y1 - .5f, r + .15f, 0x2563EB);
            }
            case 3 -> {          // bandana: forehead band and a knot with two tails at the back
                int red = 0xC81E3A, dark = 0x8E1428;
                box(b, -4.45f, -7.6f + lift, -4.45f, 4.45f, -5.9f + lift, 4.45f, red);
                box(b, -1.2f, -7.4f + lift, 4.45f, 1.2f, -5.6f + lift, 5.4f, dark);
                box(b, -1.3f, -5.6f + lift, 4.6f, -.2f, -2.4f + lift, 5.2f, red);
                box(b, .3f, -5.6f + lift, 4.6f, 1.4f, -3f + lift, 5.2f, red);
            }
            default -> {         // halo: a ring of small boxes that bobs and turns
                float y = -11.5f + lift + (float) Math.sin(age * .08f) * .4f;
                int n = 14;
                float rr = 4.6f, spin = age * .03f;
                for (int i = 0; i < n; i++) {
                    double a = spin + i * Math.PI * 2 / n;
                    float cx = (float) Math.cos(a) * rr, cz = (float) Math.sin(a) * rr;
                    box(b, cx - .75f, y - .45f, cz - .75f, cx + .75f, y + .45f, cz + .75f, i % 2 == 0 ? 0xFFE98A : 0xFFD44A);
                }
            }
        }
    }

    // ------------------------------------------------------------------ vertices

    static void emit(MatrixStack.Entry e, VertexConsumer vc, int light, List<float[]> boxes) {
        emit(e, vc, light, boxes, OverlayTexture.DEFAULT_UV);
    }

    static void emit(MatrixStack.Entry e, VertexConsumer vc, int light, List<float[]> boxes, int ov) {
        float s = 1 / 16f;
        for (float[] bx : boxes) {
            float x0 = bx[0] * s, y0 = bx[1] * s, z0 = bx[2] * s, x1 = bx[3] * s, y1 = bx[4] * s, z1 = bx[5] * s;
            int c = Float.floatToRawIntBits(bx[6]);
            quad(vc, e, light, ov, c, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, 0, 0, -1);   // north (-z)
            quad(vc, e, light, ov, c, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, 0, 0, 1);    // south
            quad(vc, e, light, ov, c, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, -1, 0, 0);   // west
            quad(vc, e, light, ov, c, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, 1, 0, 0);    // east
            quad(vc, e, light, ov, c, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0, -1, 0);   // top (y down = -y is up)
            quad(vc, e, light, ov, c, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0, 1, 0);    // bottom
        }
    }

    private static void quad(VertexConsumer vc, MatrixStack.Entry e, int light, int ov, int colour,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz) {
        v(vc, e, light, ov, colour, ax, ay, az, 0, 0, nx, ny, nz);
        v(vc, e, light, ov, colour, bx, by, bz, 1, 0, nx, ny, nz);
        v(vc, e, light, ov, colour, cx, cy, cz, 1, 1, nx, ny, nz);
        v(vc, e, light, ov, colour, dx, dy, dz, 0, 1, nx, ny, nz);
    }

    private static void v(VertexConsumer vc, MatrixStack.Entry e, int light, int ov, int colour, float x, float y, float z, float u, float vv,
                          float nx, float ny, float nz) {
        vc.vertex(e, x, y, z).color(colour).texture(u, vv).overlay(ov).light(light).normal(e, nx, ny, nz);
    }
}
