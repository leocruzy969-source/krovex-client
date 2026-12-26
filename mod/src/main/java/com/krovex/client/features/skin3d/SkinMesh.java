package com.krovex.client.features.skin3d;

import com.krovex.client.gui.kx.SkinFiles;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.SplashOverlay;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The blocks of one skin's second layer, ready to be drawn in place of the flat shell. The skin's pixels are read once (on
 * the render thread, from the picture the game holds) and the shape is made on a worker; until then, and for skins that do
 * not fit (not 64x64, far too many loose pixels, unreadable), {@link #of} gives null and the flat layer stays.
 * <p>
 * A finished mesh never changes and holds no memory of the graphics card, so dropping it is all the freeing it needs.
 */
public final class SkinMesh {
    public enum Part {
        HAT(32, 0, 8, 8, 8, -4, -8, -4),
        JACKET(16, 32, 8, 12, 4, -4, 0, -2),
        RIGHT_SLEEVE(40, 32, 4, 12, 4, -3, -2, -2),
        LEFT_SLEEVE(48, 48, 4, 12, 4, -1, -2, -2),
        RIGHT_PANTS(0, 32, 4, 12, 4, -2, 0, -2),
        LEFT_PANTS(0, 48, 4, 12, 4, -2, 0, -2);

        private final int u, v;
        private final int[] size, from;

        Part(int u, int v, int w, int h, int d, int x, int y, int z) {
            this.u = u;
            this.v = v;
            size = new int[]{w, h, d};
            from = new int[]{x, y, z};
        }

        private int[] size(boolean slim) { return slim && sleeve() ? new int[]{3, size[1], size[2]} : size; }

        private int[] from(boolean slim) { return slim && this == RIGHT_SLEEVE ? new int[]{-2, from[1], from[2]} : from; }

        private boolean sleeve() { return this == RIGHT_SLEEVE || this == LEFT_SLEEVE; }
    }

    private static final Part[] PARTS = Part.values();
    /** More quads than this for one player: flat. A normal skin has a few hundred. */
    private static final int MAX_QUADS = 4000;
    /** The jacket's sides stay this thin (pixels), they would come out through the arms. */
    private static final float JACKET_SIDE = .3f;

    // ---- one mesh -------------------------------------------------------------------------------------------------------

    private final float[][] corners = new float[PARTS.length][];
    private final byte[][] sides = new byte[PARTS.length][];

    private SkinMesh() {}

    /** The mesh of 64 x 64 ARGB pixels, or null when it would be too big. Any thread. */
    static SkinMesh build(int[] argb, boolean slim) {
        if (argb == null || argb.length != 64 * 64) return null;
        SkinMesh mesh = new SkinMesh();
        int left = MAX_QUADS;
        for (Part p : PARTS) {
            SkinShape shape = SkinShape.of(argb, p.u, p.v, p.size(slim), p.from(slim), left);
            if (shape == null) return null;
            left -= shape.count;
            mesh.corners[p.ordinal()] = shape.corners;
            mesh.sides[p.ordinal()] = shape.sides;
        }
        return mesh;
    }

    /** Does the skin have anything on this part? */
    public boolean has(Part p) { return sides[p.ordinal()].length > 0; }

    public int quads(Part p) { return sides[p.ordinal()].length; }

    /** Draws a part in the space of its Minecraft ModelPart; thickness = skin pixels the blocks stand out from the body. */
    public void emit(Part p, MatrixStack.Entry at, VertexConsumer out, float thickness, int light, int overlay, int colour) {
        emit(p, at, out, thickness, thickness, light, overlay, colour);
    }

    private static final Vector3f TURNED = new Vector3f();
    private static final float[] NORMALS = new float[18];

    /** The same with another thickness at the back (a cape hangs there). Render thread; makes no objects. */
    public void emit(Part p, MatrixStack.Entry at, VertexConsumer out, float thickness, float back, int light, int overlay, int colour) {
        byte[] side = sides[p.ordinal()];
        if (side.length == 0) return;
        float[] c = corners[p.ordinal()];
        float tx = p == Part.JACKET ? Math.min(thickness, JACKET_SIDE) : thickness;
        Matrix4f m = at.getPositionMatrix();
        float m00 = m.m00(), m01 = m.m01(), m02 = m.m02(), m10 = m.m10(), m11 = m.m11(), m12 = m.m12();
        float m20 = m.m20(), m21 = m.m21(), m22 = m.m22(), m30 = m.m30(), m31 = m.m31(), m32 = m.m32();
        for (int i = 0; i < 6; i++) {
            float way = (i & 1) == 0 ? -1 : 1;
            at.transformNormal(i >> 1 == 0 ? way : 0, i >> 1 == 1 ? way : 0, i >> 1 == 2 ? way : 0, TURNED);
            NORMALS[i * 3] = TURNED.x;
            NORMALS[i * 3 + 1] = TURNED.y;
            NORMALS[i * 3 + 2] = TURNED.z;
        }
        for (int q = 0, o = 0; q < side.length; q++) {
            int n = side[q] * 3;
            float nx = NORMALS[n], ny = NORMALS[n + 1], nz = NORMALS[n + 2];
            for (int k = 0; k < 4; k++, o += SkinShape.CORNER) {
                float moveZ = c[o + 5];
                float x = c[o] + c[o + 3] * tx, y = c[o + 1] + c[o + 4] * thickness, z = c[o + 2] + moveZ * (moveZ > 0 ? back : thickness);
                out.vertex(m00 * x + m10 * y + m20 * z + m30, m01 * x + m11 * y + m21 * z + m31, m02 * x + m12 * y + m22 * z + m32,
                        colour, c[o + 6], c[o + 7], overlay, light, nx, ny, nz);
            }
        }
    }

    // ---- all meshes in use (render thread) -------------------------------------------------------------------------------

    private static final int MAX_SKINS = 128;
    private static final long UNUSED_MS = 60_000, RETRY_MS = 2000, RETRY_MAX_MS = 60_000;
    /** Pixels are copied on the render thread: in a crowd not all skins in the same moment. */
    private static final long BURST_MS = 50;
    private static final int BURST = 6;

    /** One skin on one kind of arm. A worker that ends late writes into the slot it was started for: a dropped one just goes. */
    private static final class Slot {
        volatile SkinMesh mesh;
        volatile boolean busy, flat;
        long used, next, wait = RETRY_MS;
    }

    private static final class Skin {
        final boolean file;
        Slot wide, slim;

        Skin(boolean file) { this.file = file; }
    }

    private static final Map<Identifier, Skin> SKINS = new HashMap<>();
    private static long burst, swept;
    private static int started;
    private static boolean reloading;
    private static volatile boolean told;

    /** The mesh of a skin for slim or wide arms; null = not ready or not usable, then the flat layer has to stay. Cheap. */
    public static SkinMesh of(Identifier skinTexture, boolean slim) {
        if (skinTexture == null) return null;
        Skin skin = SKINS.get(skinTexture);
        if (skin == null) SKINS.put(skinTexture, skin = new Skin(skinTexture.getPath().startsWith("textures/")));
        Slot slot = slim ? skin.slim : skin.wide;
        if (slot == null) {
            slot = new Slot();
            if (slim) skin.slim = slot;
            else skin.wide = slot;
        }
        long now = Util.getMeasuringTimeMs();
        slot.used = now;
        SkinMesh mesh = slot.mesh;
        if (mesh != null || slot.flat || slot.busy || reloading || now < slot.next) return mesh;
        if (now - burst > BURST_MS) {
            burst = now;
            started = 0;
        }
        if (started >= BURST) return null;
        started++;
        slot.next = now + slot.wait;                              // unreadable: again later, less and less often
        slot.wait = Math.min(slot.wait * 2, RETRY_MAX_MS);
        try {
            read(skinTexture, skin.file, slim, slot);
        } catch (RuntimeException | LinkageError e) {
            slot.busy = false;
            tell(e);
        }
        return slot.mesh;
    }

    private static void read(Identifier id, boolean file, boolean slim, Slot slot) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (file) {                                               // Steve, Alex ... and skins out of a resource pack
            var resource = mc.getResourceManager().getResource(id);
            if (resource.isPresent()) {
                slot.busy = true;
                Util.getIoWorkerExecutor().execute(() -> work(slot, () -> {
                    try (InputStream in = resource.get().getInputStream(); NativeImage img = NativeImage.read(in)) {
                        take(img, slim, slot);
                    }
                }));
                return;
            }
        }
        if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture texture) {
            int[] pixels = null;
            NativeImage img = texture.getImage();
            if (img != null) {
                if (img.getWidth() != 64 || img.getHeight() != 64) {
                    slot.flat = true;
                    return;
                }
                try {
                    pixels = img.copyPixelsArgb();                // here: on another thread the picture could be freed under us
                } catch (IllegalStateException freed) {
                    // then the game's own file
                }
            }
            slot.busy = true;
            int[] got = pixels;
            if (got != null) Util.getMainWorkerExecutor().execute(() -> work(slot, () -> make(got, slim, slot)));
            else Util.getIoWorkerExecutor().execute(() -> work(slot, () -> {
                try (NativeImage kept = SkinFiles.read(id)) {
                    if (kept != null) take(kept, slim, slot);
                }
            }));
        }
    }

    private interface Job { void run() throws IOException; }

    private static void work(Slot slot, Job job) {
        try {
            job.run();
        } catch (IOException | RuntimeException | LinkageError e) {
            tell(e);
        } finally {
            slot.busy = false;
        }
    }

    private static void take(NativeImage img, boolean slim, Slot slot) {
        if (img.getWidth() != 64 || img.getHeight() != 64) slot.flat = true;
        else make(img.copyPixelsArgb(), slim, slot);
    }

    private static void make(int[] pixels, boolean slim, Slot slot) {
        SkinMesh mesh = build(pixels, slim);
        if (mesh == null) slot.flat = true;
        else slot.mesh = mesh;
    }

    private static void tell(Throwable e) {
        if (told) return;
        told = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("3D Skin: a skin stays flat, its picture could not be read: {}", e.toString());
    }

    /** Once per client tick, also while the module is off: forgets unused skins, and pack skins after a resource reload. */
    public static void tick() {
        boolean loads = MinecraftClient.getInstance().getOverlay() instanceof SplashOverlay;
        if (loads != reloading) {
            reloading = loads;
            SKINS.values().removeIf(s -> s.file);
        }
        long now = Util.getMeasuringTimeMs();
        if (SKINS.isEmpty() || now - swept < 1000) return;
        swept = now;
        for (Iterator<Skin> it = SKINS.values().iterator(); it.hasNext(); ) {
            Skin s = it.next();
            if (s.wide != null && now - s.wide.used > UNUSED_MS) s.wide = null;
            if (s.slim != null && now - s.slim.used > UNUSED_MS) s.slim = null;
            if (s.wide == null && s.slim == null) it.remove();
        }
        while (SKINS.size() > MAX_SKINS) {                        // a big crowd: the one not seen for the longest time
            Identifier oldest = null;
            long when = Long.MAX_VALUE;
            for (Map.Entry<Identifier, Skin> e : SKINS.entrySet()) {
                Skin s = e.getValue();
                long used = Math.max(s.wide == null ? 0 : s.wide.used, s.slim == null ? 0 : s.slim.used);
                if (used < when) {
                    when = used;
                    oldest = e.getKey();
                }
            }
            if (now - when < 2000) break;                         // all of them in sight: better keep than make again
            SKINS.remove(oldest);
        }
    }

    /** Forgets everything: on leaving a world and when the module is turned off. */
    public static void clear() { SKINS.clear(); }
}
