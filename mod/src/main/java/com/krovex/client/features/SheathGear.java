package com.krovex.client.features;

import com.krovex.client.features.Sheathed.Grip;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * What the sword of {@link Sheathed} is worn in: a leather sheath with a mouth piece, a ring and a tip in the sword's own
 * material, a belt with a buckle, and two straps between them. Made of small coloured boxes like the wings and hats, one
 * skin pixel each, and sized by the blade it has to hold, so it also fits the swords of a resource pack.
 */
final class SheathGear {
    private SheathGear() {}

    /** Metal (or wood, stone ...) and leather. */
    record Look(int metal, int leather) {}

    static Look look(ItemStack s) {
        Item i = s.getItem();
        if (i == Items.WOODEN_SWORD) return new Look(0xA9824A, 0x5E4630);
        if (i == Items.STONE_SWORD) return new Look(0x9B9B9B, 0x4C4440);
        if (i == Items.COPPER_SWORD) return new Look(0xE07F58, 0x5C3426);
        if (i == Items.GOLDEN_SWORD) return new Look(0xF7D548, 0x6E2A26);
        if (i == Items.DIAMOND_SWORD) return new Look(0x45E0CF, 0x23414C);
        if (i == Items.NETHERITE_SWORD) return new Look(0x7B6A70, 0x2C2429);
        return new Look(0xDCDCDC, 0x6A4327);
    }

    /** Where the boxes of one piece go: from its own space (skin pixels / 16) to the player's model space. */
    interface Sink { void put(Matrix4f at, List<float[]> boxes); }

    static void submit(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Matrix4f torso, float out, int side,
                       Matrix4f sword, Grip g, Look look, boolean sheath, boolean belt) {
        var layer = RenderLayers.entityCutoutNoCull(Outfits.white());
        int ov = HitColour.overlay(OverlayTexture.DEFAULT_UV);
        build(torso, out, side, sword, g, look, sheath, belt, (at, boxes) -> {
            Vector3f move = at.getTranslation(new Vector3f());
            matrices.push();
            try {
                matrices.translate(move.x, move.y, move.z);
                matrices.multiply(at.getNormalizedRotation(new Quaternionf()));
                queue.submitCustom(matrices, layer, (entry, vc) -> Outfits.emit(entry, vc, light, boxes, ov));
            } finally {
                matrices.pop();
            }
        });
    }

    /** {@code sword} = where the sword is (or would be); {@code out} = how far armor stands out from the body, in pixels. */
    static void build(Matrix4f torso, float out, int side, Matrix4f sword, Grip g, Look look, boolean sheath, boolean belt, Sink sink) {
        Vector3f line = new Vector3f(g.flat()).mul(g.midFlat()).add(new Vector3f(g.across()).mul(g.midAcross()));
        Vector3f mouth = sword.transformPosition(new Vector3f(g.dir()).mul(g.low() + (g.high() - g.low()) * g.mouth()).add(line));
        Vector3f to = sword.transformDirection(new Vector3f(g.dir())).normalize(), face = sword.transformDirection(new Vector3f(g.flat())).normalize();
        float blade = g.length() * 16 * (1 - g.mouth()), length = blade + (sheath ? 2 : 0), w = g.wide() + (sheath ? .16f : .1f), t = Math.max(sheath ? .75f : .5f, g.thick() + .2f);
        List<float[]> b = new ArrayList<>();
        if (sheath) sheath(b, length, w, t, look);
        float first = sheath ? 2.3f : .6f, second = length * .6f;
        int strap = Outfits.mix(look.leather, 0xB98A5A, .32f);
        for (float y : new float[] {first, second}) {
            float r = w + .13f;
            Outfits.box(b, -r, y, -t - .13f, r, y + .95f, t + .13f, strap);
            Outfits.box(b, -r - .02f, y + .7f, -t - .15f, r + .02f, y + .95f, t + .15f, shade(strap, .8f));
        }
        sink.put(frame(mouth, to, face), b);
        if (!belt) return;
        float x = side * (4.42f + out);
        strap(sink, torso, new Vector3f(x, 11f, -1.5f), along(mouth, to, first + .5f), side, strap);
        strap(sink, torso, new Vector3f(x, 11f, 1.6f), along(mouth, to, second + .5f), side, strap);
        b = new ArrayList<>();
        belt(b, out, look);
        sink.put(torso, b);
    }

    private static Vector3f along(Vector3f from, Vector3f to, float pixels) { return new Vector3f(to).mul(pixels / 16).add(from); }

    /** Own space: y from the mouth to the tip, z away from the body. */
    private static Matrix4f frame(Vector3f at, Vector3f y, Vector3f face) {
        Vector3f a = new Vector3f(y).normalize(), z = new Vector3f(face).sub(new Vector3f(a).mul(a.dot(face))).normalize(), x = a.cross(z, new Vector3f());
        return new Matrix4f().translation(at).mul(new Matrix4f().set(new Matrix3f(x, a, z)));
    }

    /** Full width down to where the blade ends, then narrower to a blunt point. */
    private static float taper(float left, float w) {
        return left < .6f ? w * .36f : left < 1.6f ? w * .62f : left < 2.6f ? w * .84f : w;
    }

    private static void sheath(List<float[]> b, float length, float w, float t, Look look) {
        int columns = Math.max(3, Math.round(w * 2)), rows = Math.round(length);
        float step = length / rows;
        for (int i = 0; i < rows; i++) {
            float y = i * step, r = taper(length - y - step / 2, w);
            boolean tip = i >= rows - 3;
            float more = tip ? .12f : 0;
            for (int k = 0; k < columns; k++) {
                float x0 = -r - more + k * 2 * (r + more) / columns, x1 = x0 + 2 * (r + more) / columns;
                float light = (k == 0 ? .74f : k == columns - 1 ? .82f : k == 1 ? 1.14f : 1f) + (noise(i, k) - .5f) * (tip ? .1f : .16f);
                Outfits.box(b, x0, y, -t - more, x1, y + step, t + more, shade(tip ? look.metal : look.leather, i == rows - 3 ? light * .8f : light));
            }
        }
        // the mouth piece: a rim, a plate and a stud
        float r = w + .18f, z = t + .16f;
        Outfits.box(b, -r - .1f, -.25f, -z - .1f, r + .1f, .3f, z + .1f, shade(look.metal, 1.12f));
        Outfits.box(b, -r, .3f, -z, r, 1.5f, z, shade(look.metal, .88f));
        Outfits.box(b, -r, 1.5f, -z, r, 1.75f, z, shade(look.metal, .66f));
        for (int s = -1; s <= 1; s += 2) Outfits.box(b, -.45f, s > 0 ? .5f : .5f, s > 0 ? z : -z - .18f, .45f, 1.25f, s > 0 ? z + .18f : -z, shade(look.metal, 1.25f));
    }

    private static void belt(List<float[]> b, float out, Look look) {
        float x = 4.3f + out, z = 2.3f + out, th = .32f, y0 = 10.15f, y1 = 11.85f;
        int leather = shade(look.leather, .86f);
        int across = Math.round(x * 2), deep = Math.round(z * 2);
        for (int s = -1; s <= 1; s += 2) {
            for (int k = 0; k < across; k++) {
                float a = -x + k * 2 * x / across, e = a + 2 * x / across;
                Outfits.box(b, a, y0, s > 0 ? z : -z - th, e, y1, s > 0 ? z + th : -z, shade(leather, .94f + noise(k, s + 7) * .16f));
            }
            for (int k = 0; k < deep; k++) {
                float a = -z + k * 2 * z / deep, e = a + 2 * z / deep;
                Outfits.box(b, s > 0 ? x : -x - th, y0, a - (k == 0 ? th : 0), s > 0 ? x + th : -x, y1, e + (k == deep - 1 ? th : 0), shade(leather, .9f + noise(k, s + 3) * .16f));
            }
        }
        // the buckle
        float f = -z - th;
        Outfits.box(b, -1.35f, 9.85f, f - .22f, 1.35f, 10.4f, f, shade(look.metal, 1.1f));
        Outfits.box(b, -1.35f, 11.6f, f - .22f, 1.35f, 12.15f, f, shade(look.metal, .82f));
        Outfits.box(b, -1.35f, 10.4f, f - .22f, -.8f, 11.6f, f, shade(look.metal, .96f));
        Outfits.box(b, .8f, 10.4f, f - .22f, 1.35f, 11.6f, f, shade(look.metal, .9f));
        Outfits.box(b, -.9f, 10.85f, f - .3f, .5f, 11.15f, f - .05f, shade(look.metal, 1.2f));
    }

    /** A flat strap from the belt to the sheath. */
    private static void strap(Sink sink, Matrix4f torso, Vector3f onBelt, Vector3f end, int side, int colour) {
        Vector3f a = torso.transformPosition(onBelt.div(16)), to = new Vector3f(end).sub(a);
        float length = to.length() * 16;
        if (length < .3f) return;
        List<float[]> b = new ArrayList<>();
        Outfits.box(b, -.5f, -.3f, -.17f, .5f, length, .17f, shade(colour, .9f));
        sink.put(frame(a, to, torso.transformDirection(new Vector3f(side, 0, 0))), b);
    }

    private static float noise(int a, int b) {
        int h = a * 374761393 + b * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 1023) / 1023f;
    }

    static int shade(int c, float f) {
        return Math.clamp(Math.round((c >> 16 & 255) * f), 0, 255) << 16 | Math.clamp(Math.round((c >> 8 & 255) * f), 0, 255) << 8 | Math.clamp(Math.round((c & 255) * f), 0, 255);
    }
}
