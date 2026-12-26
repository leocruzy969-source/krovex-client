package com.krovex.client.sky;

import com.krovex.client.KrovexClientMod;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Random;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Draws the animated sky presets. Every preset is a full sphere: a solid gradient dome that replaces
 * vanilla's sky (horizon glow, sun, moon and fog included, see the sky mixins), with translucent detail
 * layers on top. Everything is built once into one vertex buffer of quads and split into "layers" that
 * each get their own brightness curve, sway and slow flow, so one static mesh still
 * shimmers, twinkles, flashes and slides.
 */
public final class SkyRenderer implements AutoCloseable {
    static final float R = 85f;
    private static final float TAU = (float) (2 * Math.PI);
    private static final float HALF_PI = TAU / 4;
    private static final int STRIDE = 16;

    /** Brightness multiplier (0 hides the layer) as a function of seconds since the mesh was built. */
    @FunctionalInterface interface Curve { float at(double seconds); }
    /** A patch of a layer's quads grouped by direction: {@code quads} starting at quad {@code first}, all within {@code radius} radians of (dx, dy, dz). */
    record Cell(int first, int quads, float dx, float dy, float dz, float radius) {}
    /** {@code cells} (may be null) lets the renderer skip the parts of a big layer that are behind the camera. */
    record Layer(int baseVertex, int quads, float spin, Curve pulse, Curve drift, Curve rise, boolean solid, Cell[] cells) {}
    /** What a built mesh depends on ({@code image} is the picture file of an imported sky, else null). */
    record MeshKey(SkyPreset.Kind kind, int primary, int secondary, String image) {
        MeshKey(SkyPreset.Kind kind, int primary, int secondary) { this(kind, primary, secondary, null); }
        static MeshKey of(SkyPreset p) {
            return new MeshKey(p.kind(), p.primaryColorArgb(), p.secondaryColorArgb(), p.isImageSky() ? p.imagePath() : null);
        }
    }
    /** The three colours of a preset's background gradient: straight up, mid-sky, and at the horizon (also the fog colour). */
    record Palette(int zenith, int mid, int horizon) {}

    private final List<Layer> layers = new ArrayList<>();
    private GpuBuffer buffer;
    private int totalQuads;
    private MeshKey key;
    private long previousFrame;
    /**
     * Drives twinkles, flashes, drifts and falling particles; never wrapped, and it stands still while the animation is off.
     * The sky as a whole never turns: "Animate" moves what is in it (see core/sky.vsh and {@link PaintedSky}).
     */
    private double clock;
    /** Seconds of animation at the chosen speed: what moves clouds, curtains and the painted skies. */
    private double flow;
    private boolean paintedKey;
    private ImageSky image;
    private long drawNanos, drawCount;
    private int lastDrawnLayers, lastDrawnQuads;
    private static SkyRenderer lastActive;

    // ------------------------------------------------------- shared with the mixins

    /** The preset currently replacing vanilla's sky, or null when vanilla's own sky should show. */
    public static SkyPreset activeCustom() {
        SkyPreset party = com.krovex.client.features.PartySky.current();
        return party != null ? party : ownCustom();
    }

    /** The Krovex sky you picked yourself, whatever sky your party shares; null = vanilla's. */
    public static SkyPreset ownCustom() {
        var store = KrovexClientMod.skyPresetStore();
        if (store == null || !store.enabled()) return null;
        var preset = store.active();
        if (preset.isVanilla()) return null;
        // imported pictures: drawn as long as the file can be read (they have no intensity slider)
        if (preset.isImageSky()) return ImageSky.usable(preset.imagePath()) ? preset : null;
        return preset.intensity() > 0 ? preset : null;
    }

    /** The clock of the sky that is showing, so the same sky drawn somewhere else (the puddles) has its clouds in the same place. */
    public static double seconds() { return lastActive == null ? 0 : lastActive.flow; }

    /** Fog / horizon colour for a preset, so distant terrain fades into the custom sky instead of vanilla's orange. */
    public static int horizonColor(SkyPreset preset) {
        if (preset.isImageSky()) return ImageSky.palette(preset.imagePath()).horizon();
        return palette(preset.kind()).horizon();
    }

    /** Top / middle / horizon colours for the Sky panel's preview tiles. */
    public static int[] previewColors(SkyPreset.Kind kind) {
        if (kind == SkyPreset.Kind.VANILLA) return new int[] {0xFF2A5FB0, 0xFF5B9BE0, 0xFFBFDFF5};
        if (kind == SkyPreset.Kind.IMAGE) return new int[] {0xFF3A3550, 0xFF4A4468, 0xFF6A6488};
        var p = palette(kind);
        return new int[] {p.zenith(), p.mid(), p.horizon()};
    }

    private static Palette palette(SkyPreset.Kind kind) {
        var painted = PaintedSky.of(kind);
        if (painted != null) return painted.palette();
        return switch (kind) {
            case TOPOGRAPHIC_LINES -> new Palette(0xFF05030D, 0xFF120A28, 0xFF241048);
            case AURORA_RIBBONS -> new Palette(0xFF02050E, 0xFF06182A, 0xFF0B2E3B);
            case STARFIELD -> new Palette(0xFF02030A, 0xFF080D26, 0xFF121A45);
            case THUNDERCLOUDS -> new Palette(0xFF090C14, 0xFF171C2B, 0xFF353E58);
            case NEBULA -> new Palette(0xFF04030D, 0xFF0D0620, 0xFF1C0D3A);
            case SYNTHWAVE -> new Palette(0xFF07011A, 0xFF1E0538, 0xFF5A0F63);
            case GALAXY -> new Palette(0xFF010208, 0xFF050818, 0xFF0A1030);
            case DUSK -> new Palette(0xFF141039, 0xFF52306E, 0xFFE8785A);
            case SNOWFALL -> new Palette(0xFF14213D, 0xFF3C5683, 0xFFB7CCE6);
            case SAKURA -> new Palette(0xFF2E2150, 0xFFA85C97, 0xFFFFC2B0);
            case OCEAN -> new Palette(0xFF1394A8, 0xFF095A72, 0xFF031B2A);
            case PRISM -> new Palette(0xFF5C93E4, 0xFFA9CBF6, 0xFFEFF6FF);
            case RAINFALL -> new Palette(0xFF161C28, 0xFF283244, 0xFF485670);
            case COSMIC_RIFT -> new Palette(0xFF040109, 0xFF0F0424, 0xFF2A0C46);
            case METEORS -> new Palette(0xFF02030C, 0xFF0A1230, 0xFF4B2F5E);
            case BLACK_HOLE -> new Palette(0xFF010106, 0xFF050818, 0xFF0D1232);
            case LANTERNS -> new Palette(0xFF060A1C, 0xFF151A3C, 0xFF46284A);
            case TEMPEST -> new Palette(0xFF0B0C11, 0xFF15171D, 0xFF24272F);
            case RIBBON_SKY -> new Palette(0xFF9C7AE0, 0xFFB680DA, 0xFFA85CB8);
            case OVERCAST -> new Palette(0xFFA2A9B4, 0xFFBFC4CC, 0xFFDCDFE5);
            case SQUALL -> new Palette(0xFF0A0C11, 0xFF161922, 0xFF2A2E39);
            case MAJESTIC -> new Palette(0xFF0E3C7A, 0xFF2B6CA6, 0xFF9AD6EE);
            case BROODING -> new Palette(0xFF42464E, 0xFF686D76, 0xFFD9DFE8);
            case INFERNO -> new Palette(0xFF0F0305, 0xFF45100C, 0xFFE0511C);
            case MATRIX -> new Palette(0xFF000805, 0xFF011309, 0xFF04301A);
            case GOLDEN_HOUR -> new Palette(0xFFE2AE7C, 0xFFE0A468, 0xFFFFD389);   // warm all the way up (the old deep-blue zenith showed as a hole)
            case VORTEX -> new Palette(0xFF04010D, 0xFF120533, 0xFF2D0D5E);
            case MOONLIT_NIGHT -> new Palette(0xFF040A1E, 0xFF0B1A3C, 0xFF22396A);
            case BLOOD_MOON -> new Palette(0xFF080204, 0xFF19060A, 0xFF4A0E10);
            case PASTEL_DAWN -> new Palette(0xFF94B4E8, 0xFFC8B4E6, 0xFFFFCDB8);
            case CLEAR_DAY -> new Palette(0xFF2A66CC, 0xFF5C9BE8, 0xFFC6DFF5);
            case COTTON_CANDY -> new Palette(0xFF8CC0F2, 0xFFC9C6F2, 0xFFFFD0E4);
            case EMBER_STORM -> new Palette(0xFF0C0607, 0xFF1E0D0C, 0xFF52190F);
            case COMET -> new Palette(0xFF02040C, 0xFF070D22, 0xFF16244A);
            case POLAR_NIGHT -> new Palette(0xFF030715, 0xFF081538, 0xFF16305E);
            default -> new Palette(0xFF000000, 0xFF000000, 0xFF000000);
        };
    }

    // ------------------------------------------------------------------ drawing

    /** A layer's own gentle sway to and fro (radians). Layers no longer turn all the way round. */
    static float turnOf(Layer layer, double seconds) {
        return layer.drift() == null ? 0f : layer.drift().at(seconds);
    }

    /**
     * How far the points of a layer are pushed around by the slow flow in core/sky.vsh (radians): clouds and haze roll and
     * change shape in place. Layers that used to stand still or carry a moon, sun or stars (spin 0 or 1) keep their shape.
     */
    private static float flowOf(Layer layer) {
        return layer.solid() || layer.rise() != null || layer.spin() <= 0f || layer.spin() >= .95f ? 0f : .035f;
    }

    // The sky pipeline: vanilla's position + colour quads (as DEBUG_QUADS: translucent, no culling, no depth writes) with a
    // fragment shader that adds half a step of noise before the 8-bit colour buffer rounds, so dark gradients and soft glows
    // have no visible bands. If the shader cannot be used (another renderer, a broken driver) the sky falls back to DEBUG_QUADS.
    private static RenderPipeline skyPipeline;
    private static boolean skyPipelineFailed;

    private static RenderPipeline pipeline() {
        if (skyPipelineFailed) return RenderPipelines.DEBUG_QUADS;
        try {
            if (skyPipeline == null) {
                skyPipeline = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                        .withLocation(Identifier.of("krovex-client", "pipeline/sky"))
                        .withVertexShader(Identifier.of("krovex-client", "core/sky"))
                        .withFragmentShader(Identifier.of("krovex-client", "core/sky"))
                        .withCull(false)
                        .build();
            }
            if (RenderSystem.getDevice().precompilePipeline(skyPipeline).isValid()) return skyPipeline;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Krovex sky shader is not valid here; using plain quads");
        } catch (Throwable e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Krovex sky shader could not be set up: {}", e.toString());
        }
        skyPipelineFailed = true;
        return RenderPipelines.DEBUG_QUADS;
    }

    public void draw() {
        var preset = activeCustom();
        if (preset == null) { previousFrame = 0; return; }
        long started = System.nanoTime();
        var nextKey = MeshKey.of(preset);
        boolean painted = PaintedSky.usable(preset.kind());
        if (!nextKey.equals(key) || painted != paintedKey) {
            if (painted) { close(); key = nextKey; } else rebuild(nextKey);
            paintedKey = painted;
            clock = 0;
            flow = 0;
            previousFrame = 0;
        }
        if (!painted && (buffer == null || layers.isEmpty())) return;
        lastActive = this;
        long now = System.nanoTime();
        if (previousFrame != 0 && preset.animationEnabled()) {
            double dt = Math.min(.1, (now - previousFrame) / 1e9);       // frame time (a long hitch does not make the sky leap)
            float speed = preset.lowMotion() ? Math.min(.25f, preset.animationSpeed()) : preset.animationSpeed();
            clock += dt;
            flow += dt * speed;
        }
        previousFrame = now;
        lastDrawnLayers = 0;
        lastDrawnQuads = 0;
        if (painted) {
            try {
                PaintedSky.draw(preset, skyMatrix(), flow);
            } catch (RuntimeException e) {
                PaintedSky.fail(preset.kind(), e.toString());     // the older version is drawn from the next frame on
            }
        } else if (image != null) {
            // a picture sky: the gradient dome (its colours come from the picture), the picture, then the skirt in the fog colour
            drawLayers(preset, 0, 1);
            image.draw(skyMatrix());
            drawLayers(preset, 1, layers.size());
        } else {
            drawLayers(preset, 0, layers.size());
        }
        drawNanos += System.nanoTime() - started;
        drawCount++;
    }

    /**
     * The model-view matrix for the sky sphere. The mesh is a sphere of radius R (85 blocks) and the pipeline depth-tests.
     * Vanilla draws the sky before terrain, but some mods (Polydium "deferred sky") draw the sky pass AFTER terrain, where a
     * depth test at 85 blocks would paint the sky over every block further away (a sharp circle around you). So the sphere is
     * scaled out behind the loaded terrain while staying well inside the far plane: correct in both orders.
     * Sized from the render distance, NOT from getFarPlaneDistance(): mods disagree about the far plane (Smooth Skies makes
     * getFarPlaneDistance() return 2048 while Rescale builds the real projection with renderDistance*64), and a sphere on the
     * true far plane gets clipped where it is deepest, i.e. a hole around the crosshair. So: just past the loaded terrain (incl.
     * looking down from high up), and never beyond 45% of the smallest far plane in use.
     */
    private static Matrix4f skyMatrix() {
        var client = MinecraftClient.getInstance();
        float terrain = client.options.getClampedViewDistance() * 16f;
        float skyReach = (float) Math.hypot(terrain + 32f, 320f) * 1.05f;
        float safeFar = .45f * Math.min(client.gameRenderer.getFarPlaneDistance(), terrain * 4f);
        float farScale = Math.max(R, Math.min(skyReach, safeFar)) / R;
        return new Matrix4f(RenderSystem.getModelViewMatrix()).scale(farScale);
    }

    /** Draws layers [from, to) of the colour mesh in one render pass (chunks of big layers that are behind the camera are skipped). */
    private void drawLayers(SkyPreset preset, int from, int to) {
        double seconds = clock;
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indexBuffer = indices.getIndexBuffer(totalQuads * 6);
        // Uniform uploads go through the command encoder, which refuses new commands while a render
        // pass is open -- so every visible layer's uniforms are written BEFORE the pass starts.
        var visible = new ArrayList<Layer>();
        var ranges = new ArrayList<int[]>();      // per visible layer: pairs of (first quad, quad count) to draw
        var uniformSlices = new ArrayList<com.mojang.blaze3d.buffers.GpuBufferSlice>();
        // how far from the view direction something can still be on screen (diagonal half-angle of the view + a margin for FOV effects)
        var client = MinecraftClient.getInstance();
        double aspect = Math.max(1.0, com.krovex.client.features.StretchedRes.aspect(
                client.getWindow().getFramebufferWidth() / (double) Math.max(1, client.getWindow().getFramebufferHeight())));
        double halfV = Math.min(Math.toRadians(client.options.getFov().getValue() / 2.0 + 18.0), Math.toRadians(80));
        double halfDiag = Math.atan(Math.tan(halfV) * Math.sqrt(1 + aspect * aspect));
        Matrix4f base = skyMatrix();
        for (int li = from; li < to; li++) {
            Layer layer = layers.get(li);
            float level = layer.pulse() == null ? 1f : layer.pulse().at(seconds);
            if (level <= .004f) continue;
            var matrix = new Matrix4f(base);
            if (layer.rise() != null) matrix.translate(0f, layer.rise().at(seconds), 0f);   // falling snow, rising embers ...
            matrix.rotateY(turnOf(layer, seconds));
            int[] draws;
            int n = 0;
            if (layer.cells() == null) {
                draws = new int[] {0, layer.quads()};
                n = 2;
            } else {
                // skip chunks of the layer that face away from the camera; neighbouring visible chunks are drawn in one call
                Vector3f forward = new Matrix4f(matrix).invert().transformDirection(new Vector3f(0, 0, -1)).normalize();
                draws = new int[8];
                int runStart = -1, runEnd = 0;
                for (Cell cell : layer.cells()) {
                    double reach = halfDiag + cell.radius() + .08;      // + how far the flow can push a point
                    boolean seen = reach >= Math.PI
                            || forward.x * cell.dx() + forward.y * cell.dy() + forward.z * cell.dz() >= Math.cos(reach);
                    if (seen && runStart >= 0 && runEnd == cell.first()) { runEnd = cell.first() + cell.quads(); continue; }
                    if (runStart >= 0) {
                        if (n + 2 > draws.length) draws = Arrays.copyOf(draws, draws.length * 2);
                        draws[n++] = runStart; draws[n++] = runEnd - runStart; runStart = -1;
                    }
                    if (seen) { runStart = cell.first(); runEnd = cell.first() + cell.quads(); }
                }
                if (runStart >= 0) {
                    if (n + 2 > draws.length) draws = Arrays.copyOf(draws, draws.length * 2);
                    draws[n++] = runStart; draws[n++] = runEnd - runStart;
                }
                if (n == 0) continue;
                draws = Arrays.copyOf(draws, n);
            }
            float opacity = layer.solid() ? Math.min(1f, level) : Math.min(1f, preset.intensity() * level);
            // ModelOffset is not used by the position-colour vertex shader: the sky's fragment shader reads it as this
            // layer's dither offset, so stacked translucent layers do not all add the same noise to a pixel
            float seed = (li + 1) * .618034f % 1f * 64f;
            uniformSlices.add(RenderSystem.getDynamicUniforms().write(matrix,
                    new Vector4f(1, 1, 1, opacity), new Vector3f(seed, seed * 1.37f, flowOf(layer)), new Matrix4f().setTranslation((float) flow, 0f, 0f)));
            visible.add(layer);
            ranges.add(draws);
        }
        if (visible.isEmpty()) return;
        RenderPipeline pipe = pipeline();
        var target = MinecraftClient.getInstance().getFramebuffer();
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Krovex sky effects", target.getColorAttachmentView(), OptionalInt.empty(),
                target.getDepthAttachmentView(), OptionalDouble.empty())) {
            pass.setPipeline(pipe);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setVertexBuffer(0, buffer);
            pass.setIndexBuffer(indexBuffer, indices.getIndexType());
            for (int i = 0; i < visible.size(); i++) {
                pass.setUniform("DynamicTransforms", uniformSlices.get(i));
                int[] draws = ranges.get(i);
                for (int d = 0; d < draws.length; d += 2) {
                    pass.drawIndexed(visible.get(i).baseVertex() + draws[d] * 4, 0, draws[d + 1] * 6, 1);
                    lastDrawnQuads += draws[d + 1];
                }
            }
        }
        lastDrawnLayers += visible.size();
    }

    /** A one-line summary for test scripts: frames per second and what the sky drew in the last frame. */
    public static String stats() {
        var client = MinecraftClient.getInstance();
        SkyRenderer r = lastActive;
        if (r == null || r.key == null) return "fps=" + client.getCurrentFps() + " sky=vanilla";
        String s = String.format(java.util.Locale.ROOT, "fps=%d sky=%s quads=%d layers=%d drawnQuads=%d drawnLayers=%d cpu=%.3fms shader=%s",
                client.getCurrentFps(), r.key.kind(), r.totalQuads, r.layers.size(), r.lastDrawnQuads, r.lastDrawnLayers,
                r.drawCount == 0 ? 0 : r.drawNanos / 1e6 / r.drawCount, skyPipelineFailed ? "fallback" : "dither");
        r.drawNanos = 0;
        r.drawCount = 0;
        return s;
    }

    // ------------------------------------------------------------------- mesh

    static final class Mesh {
        float[] pos = new float[3 * 16384];
        int[] col = new int[16384];
        int count, mark;

        void vertex(float x, float y, float z, int argb) {
            if (count == col.length) {
                col = Arrays.copyOf(col, col.length * 2);
                pos = Arrays.copyOf(pos, pos.length * 2);
            }
            pos[count * 3] = x; pos[count * 3 + 1] = y; pos[count * 3 + 2] = z;
            col[count++] = argb;
        }

        /** A dome point from azimuth / elevation. */
        void ae(float az, float el, int argb) {
            float c = (float) Math.cos(el);
            vertex(R * c * (float) Math.cos(az), R * (float) Math.sin(el), R * c * (float) Math.sin(az), argb);
        }

        /** Set by puff for long streaks: how much offsets follow the sky's curve (0 = flat), the cos used for it, subdivisions. */
        float bendWeight, bendCos = 1f;
        int bendSteps = 1;

        /**
         * A quad of tangent-plane offsets from (az, el). Flat (bendWeight 0): exactly four {@link #tp} points. Bent: "east"
         * offsets also turn around the zenith (az + dx / bendCos), blended by bendWeight, and the quad is split so it can curve.
         */
        void quad(float az, float el, float[] dx, float[] dy, int[] c) {
            if (bendWeight <= 0) {
                for (int k = 0; k < 4; k++) tp(az, el, dx[k], dy[k], c[k]);
                return;
            }
            int n = bendSteps;
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
                float u0 = i / (float) n, u1 = (i + 1) / (float) n, v0 = j / (float) n, v1 = (j + 1) / (float) n;
                bent(az, el, dx, dy, c, u0, v0); bent(az, el, dx, dy, c, u1, v0);
                bent(az, el, dx, dy, c, u1, v1); bent(az, el, dx, dy, c, u0, v1);
            }
        }

        private void bent(float az, float el, float[] dx, float[] dy, int[] c, float u, float v) {
            float w0 = (1 - u) * (1 - v), w1 = u * (1 - v), w2 = u * v, w3 = (1 - u) * v;
            float ox = dx[0] * w0 + dx[1] * w1 + dx[2] * w2 + dx[3] * w3, oy = dy[0] * w0 + dy[1] * w1 + dy[2] * w2 + dy[3] * w3;
            int argb = 0;
            for (int shift = 0; shift <= 24; shift += 8) {
                float ch = (c[0] >>> shift & 255) * w0 + (c[1] >>> shift & 255) * w1 + (c[2] >>> shift & 255) * w2 + (c[3] >>> shift & 255) * w3;
                argb |= Math.clamp(Math.round(ch), 0, 255) << shift;
            }
            float ce = (float) Math.cos(el), se = (float) Math.sin(el), ca = (float) Math.cos(az), sa = (float) Math.sin(az);
            float x = ce * ca + ox * -sa + oy * -se * ca, y = se + oy * ce, z = ce * sa + ox * ca + oy * -se * sa;
            float len = (float) Math.sqrt(x * x + y * y + z * z);
            x /= len; y /= len; z /= len;
            float e2 = el + oy, a2 = az + ox / bendCos, c2 = (float) Math.cos(e2);
            float bx = c2 * (float) Math.cos(a2), by = (float) Math.sin(e2), bz = c2 * (float) Math.sin(a2);
            float w = bendWeight;
            x = x + (bx - x) * w; y = y + (by - y) * w; z = z + (bz - z) * w;
            len = (float) Math.sqrt(x * x + y * y + z * z);
            vertex(R * x / len, R * y / len, R * z / len, argb);
        }

        /** A dome point offset (in radians, "east"/"up") from an anchor direction: shapes stay undistorted near the zenith. */
        void tp(float az, float el, float dx, float dy, int argb) {
            float ce = (float) Math.cos(el), se = (float) Math.sin(el), ca = (float) Math.cos(az), sa = (float) Math.sin(az);
            float x = ce * ca + dx * -sa + dy * -se * ca;
            float y = se + dy * ce;
            float z = ce * sa + dx * ca + dy * -se * sa;
            float len = (float) Math.sqrt(x * x + y * y + z * z);
            vertex(R * x / len, R * y / len, R * z / len, argb);
        }

        void layer(List<Layer> into, float spin, Curve pulse, Curve drift, Curve rise, boolean solid) {
            int quads = (count - mark) / 4;
            if (quads > 0) {
                // only big, still layers are worth splitting (particle fields slide in Y, so their directions are not fixed)
                Cell[] cells = !solid && rise == null && quads >= 240 ? partition(mark, quads) : null;
                into.add(new Layer(mark, quads, spin, pulse, drift, rise, solid, cells));
            }
            mark = count;
        }

        /**
         * Splits this layer into consecutive chunks of quads and describes each by a direction and angular radius. The quads are NOT
         * re-ordered (painter order matters for stacked translucent puffs); clouds, strokes and streaks are built in spatial bunches,
         * so most chunks are small and can be skipped when they are behind the camera.
         */
        private Cell[] partition(int start, int quads) {
            final int chunk = 80;
            List<Cell> out = new ArrayList<>();
            for (int i = 0; i < quads; i += chunk) {
                int j = Math.min(quads, i + chunk);
                float sx = 0, sy = 0, sz = 0;
                for (int v = start + i * 4; v < start + j * 4; v++) {
                    float len = (float) Math.sqrt(pos[v * 3] * pos[v * 3] + pos[v * 3 + 1] * pos[v * 3 + 1] + pos[v * 3 + 2] * pos[v * 3 + 2]);
                    if (len < 1e-3f) continue;
                    sx += pos[v * 3] / len; sy += pos[v * 3 + 1] / len; sz += pos[v * 3 + 2] / len;
                }
                float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
                if (sl < 1e-2f) { out.add(new Cell(i, j - i, 0, 1, 0, 4f)); continue; }     // spread over the whole sphere: always drawn
                sx /= sl; sy /= sl; sz /= sl;
                float widest = 0;
                for (int v = start + i * 4; v < start + j * 4; v++) {
                    float len = (float) Math.sqrt(pos[v * 3] * pos[v * 3] + pos[v * 3 + 1] * pos[v * 3 + 1] + pos[v * 3 + 2] * pos[v * 3 + 2]);
                    if (len < 1e-3f) { widest = 4f; break; }
                    float dot = (sx * pos[v * 3] + sy * pos[v * 3 + 1] + sz * pos[v * 3 + 2]) / len;
                    widest = Math.max(widest, (float) Math.acos(Math.clamp(dot, -1f, 1f)));
                }
                out.add(new Cell(i, j - i, sx, sy, sz, widest + .02f));
            }
            return out.toArray(new Cell[0]);
        }
    }

    /** Result of building a preset's mesh (also used by the offline preview renderer). */
    record Built(Mesh mesh, List<Layer> layers, Palette palette) {}

    static Built buildForPreview(MeshKey next) {
        SkyRenderer renderer = new SkyRenderer();
        Mesh m = renderer.construct(next);
        return new Built(m, renderer.layers, palette(next.kind()));
    }

    private void rebuild(MeshKey next) {
        close();
        var m = construct(next);
        finishBuffer(m, next);
        if (next.kind() == SkyPreset.Kind.IMAGE) image = ImageSky.create(next.image());   // null if the picture cannot be used
    }

    private Mesh construct(MeshKey next) {
        var m = new Mesh();
        boolean picture = next.kind() == SkyPreset.Kind.IMAGE;
        var pal = picture ? ImageSky.palette(next.image()) : palette(next.kind());
        buildDome(m, pal);
        m.layer(layers, 0f, null, null, null, true);
        if (!picture) switch (next.kind()) {
            case STARFIELD -> buildStars(m, next.primary());
            case THUNDERCLOUDS -> buildStorm(m, next.primary(), next.secondary());
            case AURORA_RIBBONS -> buildAurora(m, next.primary(), next.secondary());
            case TOPOGRAPHIC_LINES -> buildTopography(m, next.primary(), next.secondary());
            case NEBULA -> buildNebula(m, next.primary());
            case SYNTHWAVE -> buildSynthwave(m, next.primary());
            case GALAXY -> buildGalaxy(m, next.primary());
            case DUSK -> buildDusk(m, next.primary());
            case SNOWFALL -> buildSnow(m, next.primary());
            case SAKURA -> buildSakura(m, next.primary());
            case OCEAN -> buildOcean(m, next.primary());
            case INFERNO -> buildInferno(m, next.primary());
            case MATRIX -> buildMatrix(m, next.primary());
            case GOLDEN_HOUR -> buildGolden(m, next.primary());
            case VORTEX -> buildVortex(m, next.primary(), next.secondary());
            case PRISM -> buildPrism(m, next.primary());
            case RAINFALL -> buildRain(m, next.primary());
            case COSMIC_RIFT -> buildRift(m, next.primary(), next.secondary());
            case METEORS -> buildMeteors(m, next.primary());
            case BLACK_HOLE -> buildBlackHole(m, next.primary());
            case LANTERNS -> buildLanterns(m, next.primary());
            case TEMPEST -> buildTempest(m, next.primary(), next.secondary());
            case RIBBON_SKY -> buildRibbonSky(m, next.primary(), next.secondary());
            case OVERCAST -> buildOvercast(m, next.primary(), next.secondary());
            case SQUALL -> buildSquall(m, next.primary(), next.secondary());
            case MAJESTIC -> buildMajestic(m, next.primary(), next.secondary());
            case BROODING -> buildBrooding(m, next.primary(), next.secondary());
            case MOONLIT_NIGHT -> buildMoonlit(m, next.primary(), next.secondary());
            case BLOOD_MOON -> buildBloodMoon(m, next.primary(), next.secondary());
            case PASTEL_DAWN -> buildPastelDawn(m, next.primary(), next.secondary());
            case CLEAR_DAY -> buildClearDay(m, next.primary(), next.secondary());
            case COTTON_CANDY -> buildCottonCandy(m, next.primary(), next.secondary());
            case EMBER_STORM -> buildEmberStorm(m, next.primary(), next.secondary());
            case COMET -> buildComet(m, next.primary(), next.secondary());
            case POLAR_NIGHT -> buildPolarNight(m, next.primary(), next.secondary());
            case RINGED_GIANT, ORBITAL_RING, TOTAL_ECLIPSE, SHATTERED_MOON, HYPERSPACE, FORCE_FIELD, STAR_ATLAS -> buildStars(m, next.primary());
            default -> {      // a painted sky without an older version: where its shader cannot run, its three colours are the sky
                if (PaintedSky.of(next.kind()) == null) throw new IllegalArgumentException("No mesh for " + next.kind());
            }
        }
        m.mark = m.count;          // anything a builder left outside a layer was never drawn: keep it that way
        buildSkirt(m, pal);
        m.layer(layers, 0f, null, null, null, true);
        return m;
    }

    private void finishBuffer(Mesh m, MeshKey next) {
        totalQuads = m.count / 4;
        ByteBuffer data = ByteBuffer.allocateDirect(m.count * STRIDE).order(ByteOrder.nativeOrder());
        for (int i = 0; i < m.count; i++) {
            int color = m.col[i];
            data.putFloat(m.pos[i * 3]).putFloat(m.pos[i * 3 + 1]).putFloat(m.pos[i * 3 + 2])
                    .put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) (color >>> 24));
        }
        data.flip();
        buffer = RenderSystem.getDevice().createBuffer(() -> "Krovex sky mesh", GpuBuffer.USAGE_VERTEX, data);
        key = next;
    }

    // ---------------------------------------------------------------- helpers

    private static int alpha(int color, float a) {
        return color & 0xFFFFFF | Math.clamp(Math.round(a), 0, 255) << 24;
    }

    private static int mix(int a, int b, float t) { return SkyColorMath.lerpArgb(a, b, Math.clamp(t, 0f, 1f)); }

    private static int lighten(int c, float t) { return mix(c, 0xFFFFFFFF, t); }

    private static float smooth(float a, float b, float x) {
        float t = Math.clamp((x - a) / (b - a), 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    /** The background gradient at an elevation: horizon -> mid-sky -> zenith above, darkening below the horizon. */
    private static int domeColor(Palette p, float el) {
        if (el >= 0) {
            float t = smooth(0f, 1.3f, el);
            // horizon -> mid over the first 40%, mid -> zenith above; the corner at 40% is rounded off (a hard change of slope
            // there showed as a faint bright ring around the sky)
            int low = extend(p.horizon(), p.mid(), t / .4f), high = extend(p.mid(), p.zenith(), (t - .4f) / .6f);
            return mix(low, high, smooth(.24f, .56f, t));
        }
        // below the horizon: exactly the fog colour (KrovexFogMixin), so far terrain seen from above melts into it with no ring
        return p.horizon();
    }

    /** Like mix, but t may go past 0..1 (the line through both colours, clamped per channel). */
    private static int extend(int a, int b, float t) {
        int out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            float ca = a >> shift & 255, cb = b >> shift & 255;
            out |= Math.clamp(Math.round(ca + (cb - ca) * t), 0, 255) << shift;
        }
        return out;
    }

    /**
     * Drawn last for every preset: covers everything below the horizon (detail layers included) in the fog colour, fading in
     * just under the horizon line, so the edge of the loaded world blends into the sky from any height. The fade is an
     * S-curve over several rings (it was three straight ramps, which left faint lines along the horizon).
     */
    private static void buildSkirt(Mesh m, Palette p) {
        int steps = 8;
        float top = .035f, bottom = -.075f;
        float[] rings = new float[steps + 4];
        float[] alphas = new float[steps + 4];
        for (int i = 0; i <= steps; i++) {
            rings[i] = top + (bottom - top) * i / steps;
            float t = i / (float) steps;
            alphas[i] = 255f * t * t * (3 - 2 * t);
        }
        rings[steps + 1] = -.35f; rings[steps + 2] = -1.0f; rings[steps + 3] = -HALF_PI;
        alphas[steps + 1] = alphas[steps + 2] = alphas[steps + 3] = 255f;
        int segments = 48;
        for (int i = 0; i + 1 < rings.length; i++) {
            int lower = alpha(p.horizon(), alphas[i + 1]), upper = alpha(p.horizon(), alphas[i]);
            for (int j = 0; j < segments; j++) {
                float a0 = j * TAU / segments, a1 = (j + 1) * TAU / segments;
                m.ae(a0, rings[i + 1], lower); m.ae(a1, rings[i + 1], lower);
                m.ae(a1, rings[i], upper); m.ae(a0, rings[i], upper);
            }
        }
    }

    /**
     * The solid sky: a whole sphere of gradient quads (nothing of vanilla's sky shows through). Rings every 0.04 rad above the
     * horizon: the gradient is interpolated in straight pieces between rings, and with the old 9 rings the joins showed as
     * faint bands.
     */
    private static void buildDome(Mesh m, Palette p) {
        int up = 40;
        float[] rings = new float[5 + up];
        rings[0] = -HALF_PI; rings[1] = -1.0f; rings[2] = -.5f; rings[3] = -.2f; rings[4] = -.06f;
        for (int i = 0; i < up; i++) rings[5 + i] = HALF_PI * i / (up - 1f);
        int segments = 48;
        for (int i = 0; i + 1 < rings.length; i++) {
            int lower = domeColor(p, rings[i]), upper = domeColor(p, rings[i + 1]);
            for (int j = 0; j < segments; j++) {
                float a0 = j * TAU / segments, a1 = (j + 1) * TAU / segments;
                m.ae(a0, rings[i], lower); m.ae(a1, rings[i], lower);
                m.ae(a1, rings[i + 1], upper); m.ae(a0, rings[i + 1], upper);
            }
        }
    }

    /** A soft blob: dense centre fading through two rings to a ragged transparent rim (25 quads, 10 lobes). */
    private static void puff(Mesh m, float az, float el, float ox, float oy, float rx, float ry, int color, float a, Random r) {
        // small puffs get fewer lobes (they are a few degrees wide: the silhouette is hidden by the jitter anyway)
        float biggest = Math.max(rx, ry);
        final int n = biggest < .04f ? 8 : biggest < .09f ? 10 : 12;      // crisp edges show the polygon: tiny puffs can get away with 8 sides
        float[] jitter = new float[n];
        for (int k = 0; k < n; k++) jitter[k] = .86f + r.nextFloat() * .28f;
        // Long thin streaks high in the sky follow the curve of the sky around the zenith. Built flat, each one is a straight
        // bar tangent to its row, and a row of them showed as a sharp polygon (a hexagram) when looking straight up.
        // (the vertices move onto the curve; only very long arcs are also split, the lobes are short enough to stay smooth)
        float bend = rx >= .2f && rx > 2.8f * ry ? smooth(.25f, .8f, el) * smooth(2.8f, 4f, rx / Math.max(ry, 1e-4f)) : 0f;
        m.bendWeight = bend;
        m.bendCos = Math.max((float) Math.cos(el), rx / 2.6f);              // never more than about +-2.6 rad of azimuth
        m.bendSteps = bend > 0 && rx / m.bendCos > 1.5f ? 2 : 1;
        // crisp edge: the colour holds up to about 3/4 of the radius and only the last quarter fades out (was a gradient over
        // two thirds of the radius, which read as blur)
        int solid = alpha(color, a), inner = alpha(color, a * .9f), outer = alpha(color, a * .5f), clear = alpha(color, 0);
        float[] qx = new float[4], qy = new float[4];
        int[] qc = new int[4];
        for (int k = 0; k < n; k += 2) {          // dense core
            qx[0] = ox; qy[0] = oy; qc[0] = solid;
            for (int s = 0; s < 3; s++) {
                float t = (k + s) % n * TAU / n;
                qx[s + 1] = ox + rx * .36f * (float) Math.cos(t); qy[s + 1] = oy + ry * .36f * (float) Math.sin(t); qc[s + 1] = inner;
            }
            m.quad(az, el, qx, qy, qc);
        }
        for (int k = 0; k < n; k++) {
            float t0 = k * TAU / n, t1 = (k + 1) % n * TAU / n;
            float mid0 = .72f * (.66f + .34f * jitter[k]), mid1 = .72f * (.66f + .34f * jitter[(k + 1) % n]);   // shared by both rings: no seams
            float far0 = jitter[k], far1 = jitter[(k + 1) % n];
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            // inner ring -> middle ring
            qx[0] = ox + rx * .36f * c0; qy[0] = oy + ry * .36f * s0; qc[0] = inner;
            qx[1] = ox + rx * mid0 * c0; qy[1] = oy + ry * mid0 * s0; qc[1] = outer;
            qx[2] = ox + rx * mid1 * c1; qy[2] = oy + ry * mid1 * s1; qc[2] = outer;
            qx[3] = ox + rx * .36f * c1; qy[3] = oy + ry * .36f * s1; qc[3] = inner;
            m.quad(az, el, qx, qy, qc);
            // middle ring -> ragged rim
            qx[0] = ox + rx * mid0 * c0; qy[0] = oy + ry * mid0 * s0; qc[0] = outer;
            qx[1] = ox + rx * far0 * c0; qy[1] = oy + ry * far0 * s0; qc[1] = clear;
            qx[2] = ox + rx * far1 * c1; qy[2] = oy + ry * far1 * s1; qc[2] = clear;
            qx[3] = ox + rx * mid1 * c1; qy[3] = oy + ry * mid1 * s1; qc[3] = outer;
            m.quad(az, el, qx, qy, qc);
        }
        m.bendWeight = 0;
        m.bendSteps = 1;
    }
    /** A star / glow: bright centre, soft diamond falloff (2 quads). */
    private static void glint(Mesh m, float az, float el, float size, int color, float a, float rim) {
        int centre = alpha(color, a), edge = alpha(color, a * rim);
        float[][] corner = {{size, 0}, {0, size}, {-size, 0}, {0, -size}};
        for (int half = 0; half < 2; half++) {
            m.tp(az, el, 0, 0, centre);
            for (int s = 0; s < 3; s++) {
                float[] c = corner[(half * 2 + s) % 4];
                m.tp(az, el, c[0], c[1], edge);
            }
        }
    }

    /** About one pixel at 1080p and a normal field of view, in radians: the soft edge every hard-edged shape gets. */
    private static final float FEATHER = .0012f;

    /** Scales a colour's alpha (0..255 stays in range). */
    private static int fade(int color, float k) {
        return alpha(color, (color >>> 24) * k);
    }

    /**
     * A ribbon between two dome points with a physical width (radians) and a colour at each end. Its edges are anti-aliased:
     * a wide ribbon gets a one-pixel fringe fading to clear on both sides, and a thin one (a few pixels or less, like the
     * contour lines) is drawn as a soft ridge at least two pixels across with the same total brightness, so it no longer
     * flickers and steps between pixels as the sky turns.
     */
    private static void ribbon(Mesh m, float a0, float e0, float a1, float e1, float width, int c0, int c1) {
        float k = (float) Math.cos((e0 + e1) / 2);
        float dx = (a1 - a0) * k, dy = e1 - e0;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1e-6f) return;
        // unit offset across the ribbon (in azimuth / elevation)
        float ua = -dy / len / Math.max(k, .05f), ue = dx / len;
        float half = width / 2;
        int z0 = alpha(c0, 0), z1 = alpha(c1, 0);
        if (width < 2.5f * FEATHER) {
            float h = half + .75f * FEATHER, gain = Math.min(width / h, 2.2f);
            int p0 = fade(c0, gain), p1 = fade(c1, gain);
            m.ae(a0 + ua * h, e0 + ue * h, z0); m.ae(a1 + ua * h, e1 + ue * h, z1); m.ae(a1, e1, p1); m.ae(a0, e0, p0);
            m.ae(a0, e0, p0); m.ae(a1, e1, p1); m.ae(a1 - ua * h, e1 - ue * h, z1); m.ae(a0 - ua * h, e0 - ue * h, z0);
            return;
        }
        float h = half + FEATHER;
        m.ae(a0 + ua * half, e0 + ue * half, c0);
        m.ae(a1 + ua * half, e1 + ue * half, c1);
        m.ae(a1 - ua * half, e1 - ue * half, c1);
        m.ae(a0 - ua * half, e0 - ue * half, c0);
        m.ae(a0 + ua * h, e0 + ue * h, z0); m.ae(a1 + ua * h, e1 + ue * h, z1); m.ae(a1 + ua * half, e1 + ue * half, c1); m.ae(a0 + ua * half, e0 + ue * half, c0);
        m.ae(a0 - ua * half, e0 - ue * half, c0); m.ae(a1 - ua * half, e1 - ue * half, c1); m.ae(a1 - ua * h, e1 - ue * h, z1); m.ae(a0 - ua * h, e0 - ue * h, z0);
    }

    /** Like {@link #ribbon} but the colour peaks along the centre line and fades to nothing at both edges (a glow, not a strip). */
    private static void softRibbon(Mesh m, float a0, float e0, float a1, float e1, float width, int color, float c0, float c1) {
        float k = (float) Math.cos((e0 + e1) / 2);
        float dx = (a1 - a0) * k, dy = e1 - e0;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1e-6f) return;
        float oa = -dy / len * width / Math.max(k, .05f), oe = dx / len * width;
        int s0 = alpha(color, c0), s1 = alpha(color, c1), clear = alpha(color, 0);
        m.ae(a0 - oa, e0 - oe, clear); m.ae(a0, e0, s0); m.ae(a1, e1, s1); m.ae(a1 - oa, e1 - oe, clear);
        m.ae(a0, e0, s0); m.ae(a0 + oa, e0 + oe, clear); m.ae(a1 + oa, e1 + oe, clear); m.ae(a1, e1, s1);
    }

    /** A glowing strip along a polyline with shared normals (no kinks or gaps): colour peaks on the line, fades to nothing at both edges. */
    private static void softStrip(Mesh m, List<float[]> pts, float[] width, int color, float[] alphaAt) {
        int n = pts.size();
        float[][] left = new float[n][], right = new float[n][];
        for (int i = 0; i < n; i++) {
            float[] p = pts.get(i), p0 = pts.get(Math.max(0, i - 1)), p1 = pts.get(Math.min(n - 1, i + 1));
            float k = (float) Math.cos(p[1]);
            float dx = (p1[0] - p0[0]) * k, dy = p1[1] - p0[1], len = (float) Math.hypot(dx, dy);
            if (len < 1e-7f) { len = 1e-7f; }
            float oa = -dy / len * width[i] / Math.max(k, .05f), oe = dx / len * width[i];
            left[i] = new float[] {p[0] - oa, p[1] - oe};
            right[i] = new float[] {p[0] + oa, p[1] + oe};
        }
        int clear = alpha(color, 0);
        for (int i = 0; i + 1 < n; i++) {
            float[] p = pts.get(i), q = pts.get(i + 1);
            int c0 = alpha(color, alphaAt[i]), c1 = alpha(color, alphaAt[i + 1]);
            m.ae(left[i][0], left[i][1], clear); m.ae(p[0], p[1], c0); m.ae(q[0], q[1], c1); m.ae(left[i + 1][0], left[i + 1][1], clear);
            m.ae(p[0], p[1], c0); m.ae(right[i][0], right[i][1], clear); m.ae(right[i + 1][0], right[i + 1][1], clear); m.ae(q[0], q[1], c1);
        }
    }

    /** Smooths a rough polyline (Catmull-Rom) into {@code steps} points per segment. */
    private static List<float[]> smooth(List<float[]> rough, int steps) {
        List<float[]> out = new ArrayList<>();
        int n = rough.size();
        for (int i = 0; i + 1 < n; i++) {
            float[] p0 = rough.get(Math.max(0, i - 1)), p1 = rough.get(i), p2 = rough.get(i + 1), p3 = rough.get(Math.min(n - 1, i + 2));
            for (int s = 0; s < steps; s++) {
                float t = s / (float) steps, t2 = t * t, t3 = t2 * t;
                float[] pt = new float[2];
                for (int d = 0; d < 2; d++) {
                    pt[d] = .5f * ((2 * p1[d]) + (-p0[d] + p2[d]) * t + (2 * p0[d] - 5 * p1[d] + 4 * p2[d] - p3[d]) * t2 + (-p0[d] + 3 * p1[d] - 3 * p2[d] + p3[d]) * t3);
                }
                out.add(pt);
            }
        }
        out.add(rough.get(n - 1));
        return out;
    }

    private void emit(Mesh m, float spin, Curve pulse, Curve drift) { m.layer(layers, spin, pulse, drift, null, false); }

    /** A layer that also slides vertically over time (period-wrapped particle fields: snow, embers, bubbles, rain). */
    private void emitRising(Mesh m, float spin, Curve pulse, Curve drift, Curve rise) { m.layer(layers, spin, pulse, drift, rise, false); }

    /** A layer that flashes: it stays dark while Minecraft's Hide Lightning Flashes is on. */
    private static Curve lightning(Curve flash) {
        return t -> com.krovex.client.features.Features.noFlashing() ? 0f : flash.at(t);
    }

    private static Curve breathe(float phase, float speed, float depth) {
        return t -> 1f - depth + depth * (float) (.5 + .5 * Math.sin(t * speed + phase));
    }

    private static final int[] STAR_TINTS = {0xFFFFFFFF, 0xFFBFD4FF, 0xFFFFE3BC, 0xFFD6C8FF};

    /**
     * Scattered stars over the whole sphere in several groups that twinkle out of step with each other. Each group is drawn
     * as three layers with their own twinkle (same stars, same order): with one layer per group a third of all stars
     * brightened and dimmed together, which read as the sky pulsing.
     */
    private void scatterStars(Mesh m, Random r, int primary, int groups, int perGroup, float brightChance) {
        for (int group = 0; group < groups; group++) {
            for (int i = 0; i < perGroup; i++) {
                float el = (float) Math.asin(-.4 + r.nextFloat() * 1.4), az = r.nextFloat() * TAU;
                boolean bright = r.nextFloat() < brightChance;
                int tint = mix(primary, STAR_TINTS[r.nextInt(STAR_TINTS.length)], .65f);
                float size = bright ? .0052f + r.nextFloat() * .0042f : .0022f + r.nextFloat() * .0026f;
                glint(m, az, el, size, tint, bright ? 255 : 150 + r.nextInt(100), .28f);
                if (bright) { glint(m, az, el, size * 4.2f, tint, 52, 0f); glint(m, az, el, size * 9f, tint, 22, 0f); }
                if (i == perGroup / 3 || i == perGroup * 2 / 3) emit(m, 1f, twinkle(group, i * 3 / perGroup), null);
            }
            emit(m, 1f, twinkle(group, 2), null);
        }
    }

    /** The brightness curve of one star layer: group keeps the old phase / speed, part (0..2) shifts both a little. */
    private static Curve twinkle(int group, int part) {
        return breathe(group * 2.1f + part * 2.3f, 1.1f + group * .55f + part * .37f, .42f);
    }

    /** Soft coloured gas clouds drifting over the sphere. */
    private void wisps(Mesh m, Random r, int count, int[] colors, float minSize, float maxSize, float minAlpha, float maxAlpha) {
        for (int i = 0; i < count; i++) {
            float az = r.nextFloat() * TAU, el = (float) Math.asin(-.3 + r.nextFloat() * 1.3);
            float size = minSize + r.nextFloat() * (maxSize - minSize);
            puff(m, az, el, 0, 0, size * (1f + r.nextFloat() * .6f), size, colors[r.nextInt(colors.length)],
                    minAlpha + r.nextFloat() * (maxAlpha - minAlpha), r);
        }
    }

    // ---------------------------------------------------------------- Starfield

    private void buildStars(Mesh m, int primary) {
        Random r = new Random(9001);
        // soft violet / blue gas behind the stars
        wisps(m, r, 24, new int[] {0xFF5B6CFF, 0xFF8A5BFF, 0xFF3A8CFF, 0xFFB35BFF}, .35f, .85f, 16, 40);
        emit(m, .5f, breathe(0f, .3f, .25f), null);
        // the Milky Way: a tilted band of dust and a few thousand faint stars
        float nx = .42f, ny = .78f, nz = .46f, nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= nl; ny /= nl; nz /= nl;
        float ux = -nz, uy = 0, uz = nx, ul = (float) Math.sqrt(ux * ux + uz * uz);
        ux /= ul; uz /= ul;
        float vx = ny * uz - nz * uy, vy = nz * ux - nx * uz, vz = nx * uy - ny * ux;
        for (int i = 0; i < 90; i++) {
            float phi = r.nextFloat() * TAU, spread = (float) r.nextGaussian() * .14f;
            float x = (float) Math.cos(phi) * ux + (float) Math.sin(phi) * vx + spread * nx;
            float y = (float) Math.cos(phi) * uy + (float) Math.sin(phi) * vy + spread * ny;
            float z = (float) Math.cos(phi) * uz + (float) Math.sin(phi) * vz + spread * nz;
            float el = (float) Math.asin(Math.clamp(y / (float) Math.sqrt(x * x + y * y + z * z), -1f, 1f));
            glint(m, (float) Math.atan2(z, x), el, .17f + r.nextFloat() * .18f, mix(primary, 0xFF9DB0FF, .55f), 17 + r.nextInt(18), 0f);
        }
        for (int i = 0; i < 1700; i++) {
            float phi = r.nextFloat() * TAU, spread = (float) r.nextGaussian() * .11f;
            float x = (float) Math.cos(phi) * ux + (float) Math.sin(phi) * vx + spread * nx;
            float y = (float) Math.cos(phi) * uy + (float) Math.sin(phi) * vy + spread * ny;
            float z = (float) Math.cos(phi) * uz + (float) Math.sin(phi) * vz + spread * nz;
            float el = (float) Math.asin(Math.clamp(y / (float) Math.sqrt(x * x + y * y + z * z), -1f, 1f));
            glint(m, (float) Math.atan2(z, x), el, .0017f + r.nextFloat() * .0016f, STAR_TINTS[r.nextInt(2)], 70 + r.nextInt(120), .2f);
        }
        emit(m, 1f, null, null);
        scatterStars(m, r, primary, 3, 620, .12f);
        shootingStars(m, r, primary);
    }

    private void shootingStars(Mesh m, Random r, int primary) {
        double[] periods = {7.3, 11.9, 17.1, 23.7};
        for (int k = 0; k < periods.length; k++) {
            float az = r.nextFloat() * TAU, el = .5f + r.nextFloat() * .55f;
            int head = 0xFFFFFFFF, tail = alpha(mix(primary, 0xFF9DB8FF, .5f), 0);
            m.tp(az, el, 0, .0026f, head); m.tp(az, el, 0, -.0026f, head);
            m.tp(az, el, .17f, .05f - .0005f, tail); m.tp(az, el, .17f, .05f + .0005f, tail);
            double period = periods[k], offset = k * 3.1;
            emit(m, 1f, t -> {
                double tt = (t + offset) % period;
                return tt < 1.2 ? (float) Math.sqrt(Math.sin(Math.PI * tt / 1.2)) : 0f;
            }, t -> (float) (((t + offset) % period) * .22));
        }
    }

    // ------------------------------------------------------------------ Aurora

    private void buildAurora(Mesh m, int primary, int secondary) {
        Random r = new Random(4242);
        // a faint glow hugging the horizon, above and below it
        for (int i = 0; i < 90; i++) {
            float a0 = i * TAU / 90, a1 = (i + 1) * TAU / 90;
            int g = alpha(primary, 64);
            m.ae(a0, 0f, g); m.ae(a1, 0f, g);
            m.ae(a1, .36f, alpha(secondary, 0)); m.ae(a0, .36f, alpha(secondary, 0));
            int low = alpha(primary, 34);
            m.ae(a0, 0f, low); m.ae(a1, 0f, low);
            m.ae(a1, -.3f, alpha(secondary, 0)); m.ae(a0, -.3f, alpha(secondary, 0));
        }
        emit(m, 1f, breathe(0, .5f, .3f), null);
        scatterStars(m, r, 0xFFFFFFFF, 2, 380, .06f);
        // fast shimmering rays that flicker through the curtains
        for (int group = 0; group < 3; group++) {
            for (int i = 0; i < 46; i++) {
                float az = r.nextFloat() * TAU, base = .13f + r.nextFloat() * .1f, top = base + .12f + r.nextFloat() * .18f, w = .003f + r.nextFloat() * .003f;
                int c = mix(primary, 0xFFFFFFFF, .4f);
                ray(m, az, base, top, w, c, 120, secondary);
            }
            emit(m, 1f + group * .18f, breathe(group * 2.4f, 1.8f + group * .9f, .95f), sway(.04f, .5f, group));
        }
        curtains(m, primary, secondary, 1f, 1f);
        curtains(m, primary, secondary, -1f, .26f); // faint reflection under the horizon
    }

    /**
     * A thin aurora ray rising from {@code base} to {@code top}, {@code w} wide at the base (radians of azimuth), fading out
     * upwards. A soft ridge, bright in the middle and clear at the sides, at least about two pixels wide: the hard-sided
     * version was often under two pixels wide and shimmered as it swayed.
     */
    private static void ray(Mesh m, float az, float base, float top, float w, int color, float a, int topColor) {
        float hb = Math.max(w * 1.5f, FEATHER * 1.25f), ht = hb * .3f, gain = Math.min(2f * w / hb, 2.2f);
        int b = alpha(color, a * gain), bz = alpha(color, 0), tz = alpha(topColor, 0);
        m.ae(az - hb, base, bz); m.ae(az, base, b); m.ae(az, top, tz); m.ae(az - ht, top, tz);
        m.ae(az, base, b); m.ae(az + hb, base, bz); m.ae(az + ht, top, tz); m.ae(az, top, tz);
    }

    private void curtains(Mesh m, int primary, int secondary, float sign, float strength) {
        curtains(m, primary, secondary, sign, strength, 4242L);
    }

    private void curtains(Mesh m, int primary, int secondary, float sign, float strength, long seed) {
        Random r = new Random(seed);
        for (int curtain = 0; curtain < 7; curtain++) {
            boolean far = curtain >= 4;
            float span = 2.0f + r.nextFloat() * .9f, centre = curtain * TAU / 7 + r.nextFloat() * .5f;
            float baseEl = .10f + r.nextFloat() * .10f, wave = .05f + r.nextFloat() * .06f, reach = (far ? .22f : .32f) + r.nextFloat() * .22f;
            int columns = 190;
            float prevAz = 0, prevBase = 0, prevTop = 0, prevBright = 0;
            for (int i = 0; i <= columns; i++) {
                float u = i / (float) columns, az = centre - span / 2 + u * span;
                float envelope = (float) Math.pow(Math.sin(Math.PI * u), .65);
                float rays = (float) Math.abs(Math.sin(az * 39 + curtain * 1.7) * .6 + Math.sin(az * 13 + curtain) * .4);
                float bright = (.4f + .6f * (float) Math.pow(rays, .85f)) * envelope * (far ? .62f : 1f) * strength;
                float base = baseEl + wave * (float) Math.sin(az * 3.1 + curtain) + wave * .45f * (float) Math.sin(az * 7.3 + curtain * 2);
                float height = reach * (.55f + .45f * (float) Math.sin(az * 5 + curtain * 2.3)) * (.35f + .65f * envelope);
                if (i > 0) {
                    int c0 = lighten(primary, .25f), c1 = mix(primary, secondary, .5f), c2 = mix(secondary, 0xFFFF5CD6, .55f);
                    int bottom0 = alpha(c0, 235 * prevBright), bottom1 = alpha(c0, 235 * bright);
                    int mid0 = alpha(c1, 160 * prevBright), mid1 = alpha(c1, 160 * bright);
                    int up0 = alpha(c2, 85 * prevBright), up1 = alpha(c2, 85 * bright);
                    int top = alpha(c2, 0);
                    float mb0 = prevBase + (prevTop - prevBase) * .38f, mb1 = base + height * .38f;
                    float ub0 = prevBase + (prevTop - prevBase) * .74f, ub1 = base + height * .74f;
                    m.ae(prevAz, sign * prevBase, bottom0); m.ae(az, sign * base, bottom1); m.ae(az, sign * mb1, mid1); m.ae(prevAz, sign * mb0, mid0);
                    m.ae(prevAz, sign * mb0, mid0); m.ae(az, sign * mb1, mid1); m.ae(az, sign * ub1, up1); m.ae(prevAz, sign * ub0, up0);
                    m.ae(prevAz, sign * ub0, up0); m.ae(az, sign * ub1, up1); m.ae(az, sign * (base + height), top); m.ae(prevAz, sign * prevTop, top);
                }
                prevAz = az; prevBase = base; prevTop = base + height; prevBright = bright;
            }
            float phase = curtain * 1.3f;
            emit(m, far ? .55f : 1f + curtain * .22f, breathe(phase, .5f + curtain * .07f, far ? .25f : .4f),
                    far ? null : t -> (float) (.05 * Math.sin(t * .3 + phase)));
        }
    }

    // -------------------------------------------------------------- Topography

    private static final class Field {
        final float[] cx, cy, cz, amp, sharp;
        final float phase;
        Field(Random r, int hills) {
            cx = new float[hills]; cy = new float[hills]; cz = new float[hills]; amp = new float[hills]; sharp = new float[hills];
            phase = r.nextFloat() * TAU;
            for (int i = 0; i < hills; i++) {
                float az = r.nextFloat() * TAU, el = -.9f + r.nextFloat() * 2.15f;
                cx[i] = (float) (Math.cos(el) * Math.cos(az)); cy[i] = (float) Math.sin(el); cz[i] = (float) (Math.cos(el) * Math.sin(az));
                amp[i] = .55f + r.nextFloat() * .45f;
                float sigma = .22f + r.nextFloat() * .3f;
                sharp[i] = 1f / (sigma * sigma);
            }
        }
        float at(float az, float el) {
            float ce = (float) Math.cos(el), x = ce * (float) Math.cos(az), y = (float) Math.sin(el), z = ce * (float) Math.sin(az);
            float v = 0;
            for (int i = 0; i < cx.length; i++) v += amp[i] * (float) Math.exp(-(1 - (x * cx[i] + y * cy[i] + z * cz[i])) * sharp[i]);
            return v + .09f * (float) (Math.sin(6 * x + 2.1 * y + phase) * Math.cos(5 * z + phase * .7));
        }
    }

    private void buildTopography(Mesh m, int primary, int secondary) {
        Random dust = new Random(31);
        scatterStars(m, dust, mix(primary, 0xFFFFFFFF, .5f), 1, 260, .03f);
        for (int pass = 0; pass < 2; pass++) {
            boolean back = pass == 1;
            Random r = new Random(7001 + pass * 131L);
            Field field = new Field(r, back ? 9 : 12);
            int az = back ? 150 : 240, el = 84;
            float el0 = -1.15f, el1 = 1.5f, dAz = TAU / az, dEl = (el1 - el0) / el;
            float[][] v = new float[az + 1][el + 1];
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int i = 0; i <= az; i++) for (int j = 0; j <= el; j++) {
                v[i][j] = field.at(i * dAz, el0 + j * dEl);
                lo = Math.min(lo, v[i][j]); hi = Math.max(hi, v[i][j]);
            }
            int tint = back ? mix(primary, 0xFF6FB4FF, .45f) : primary;
            // a soft glow under the hills so the map has body, not just outlines
            int step = 2;
            for (int i = 0; i + step <= az; i += step) for (int j = 0; j + step <= el; j += step) {
                int[] c = new int[4];
                int[] di = {0, step, step, 0}, dj = {0, 0, step, step};
                for (int k = 0; k < 4; k++) {
                    float n = (v[i + di[k]][j + dj[k]] - lo) / (hi - lo);
                    float e = el0 + (j + dj[k]) * dEl;
                    c[k] = alpha(mix(tint, 0xFFFFFFFF, n * .25f), (back ? 34 : 60) * (float) Math.pow(n, 1.5) * smooth(-1.15f, -.85f, e));
                }
                for (int k = 0; k < 4; k++) m.ae((i + di[k]) * dAz, el0 + (j + dj[k]) * dEl, c[k]);
            }
            // contour lines (marching squares), every 4th one is an index line like on a real map
            int levels = back ? 11 : 17;
            for (int level = 0; level < levels; level++) {
                float frac = level / (float) (levels - 1);
                float iso = lo + (hi - lo) * (.06f + .9f * frac);
                boolean index = level % 4 == 0;
                int lineColor = mix(mix(tint, 0xFF5AE0FF, frac * .55f), 0xFFFFFFFF, .12f + .45f * frac);
                float width = (index ? .0072f : .0036f) * (back ? .8f : 1f);
                float coreA = (index ? 255 : 205) * (back ? .7f : 1f);
                for (int i = 0; i < az; i++) for (int j = 0; j < el; j++) {
                    float v00 = v[i][j], v10 = v[i + 1][j], v11 = v[i + 1][j + 1], v01 = v[i][j + 1];
                    if (iso < Math.min(Math.min(v00, v10), Math.min(v11, v01)) || iso > Math.max(Math.max(v00, v10), Math.max(v11, v01))) continue;
                    float a0 = i * dAz, a1 = (i + 1) * dAz, e0 = el0 + j * dEl, e1 = el0 + (j + 1) * dEl;
                    float[] px = new float[4], py = new float[4];
                    int n = 0;
                    if ((v00 < iso) != (v10 < iso)) { px[n] = a0 + (iso - v00) / (v10 - v00) * (a1 - a0); py[n++] = e0; }
                    if ((v10 < iso) != (v11 < iso)) { px[n] = a1; py[n++] = e0 + (iso - v10) / (v11 - v10) * (e1 - e0); }
                    if ((v01 < iso) != (v11 < iso)) { px[n] = a0 + (iso - v01) / (v11 - v01) * (a1 - a0); py[n++] = e1; }
                    if ((v00 < iso) != (v01 < iso)) { px[n] = a0; py[n++] = e0 + (iso - v00) / (v01 - v00) * (e1 - e0); }
                    if (n == 2) line(m, px, py, 0, 1, width, lineColor, coreA, index);
                    else if (n == 4) {
                        boolean low = (v00 + v10 + v11 + v01) / 4 < iso;
                        line(m, px, py, 0, low ? 3 : 1, width, lineColor, coreA, index);
                        line(m, px, py, low ? 1 : 2, low ? 2 : 3, width, lineColor, coreA, index);
                    }
                }
            }
            // front map drifts one way, back map the other: the lines slide across each other
            emit(m, back ? -.7f : 1f, breathe(pass * 1.7f, .35f, .22f), null);
        }
    }

    private static void line(Mesh m, float[] px, float[] py, int p, int q, float width, int color, float coreA, boolean glow) {
        float fp = smooth(-1.15f, -.85f, py[p]), fq = smooth(-1.15f, -.85f, py[q]);
        if (glow) ribbon(m, px[p], py[p], px[q], py[q], width * 3.6f, alpha(color, 40 * fp), alpha(color, 40 * fq));
        ribbon(m, px[p], py[p], px[q], py[q], width, alpha(color, coreA * fp), alpha(color, coreA * fq));
    }

    // ------------------------------------------------------------------- Storm

    private void buildStorm(Mesh m, int primary, int secondary) {
        Random r = new Random(5150);
        int dark = mix(secondary, 0xFF000000, .1f), shade = mix(secondary, primary, .3f), light = mix(primary, 0xFFFFFFFF, .25f);
        // low haze along the horizon, a sea of cloud below it, and a heavy overcast canopy overhead
        for (int i = 0; i < 72; i++) {
            float a0 = i * TAU / 72, a1 = (i + 1) * TAU / 72;
            int bottom = alpha(mix(shade, light, .25f), 150), top = alpha(shade, 0);
            m.ae(a0, 0f, bottom); m.ae(a1, 0f, bottom); m.ae(a1, .2f, top); m.ae(a0, .2f, top);
        }
        for (int i = 0; i < 60; i++) {
            float az = r.nextFloat() * TAU, el = -.05f - r.nextFloat() * .7f, size = .32f + r.nextFloat() * .34f;
            puff(m, az, el, 0, 0, size * 1.8f, size * .55f, mix(dark, shade, .25f + r.nextFloat() * .5f), 215, r);
        }
        for (int i = 0; i < 36; i++) {
            float az = r.nextFloat() * TAU, el = .75f + r.nextFloat() * .7f, size = .4f + r.nextFloat() * .34f;
            puff(m, az, el, 0, 0, size * 1.5f, size, mix(dark, shade, r.nextFloat() * .6f), 205, r);
        }
        emit(m, .3f, null, null);
        storm(m, r, 20, .03f, .10f, .34f, .56f, .17f, .30f, dark, shade, light);
        emit(m, .45f, null, null);
        storm(m, r, 10, .06f, .20f, .70f, 1.1f, .40f, .66f, dark, shade, light);
        emit(m, .65f, null, null);
        for (int i = 0; i < 40; i++) {
            float az = r.nextFloat() * TAU, w = .04f + r.nextFloat() * .08f, top = .22f + r.nextFloat() * .15f;
            beam(m, az, top, top * .55f, w * .6f, w, -.012f, 0xFF7F8EAE, 0, 34);
            beam(m, az, top * .55f, .0f, w, w * 1.3f, -.012f, 0xFF7F8EAE, 34, 4);
        }
        emit(m, .4f, breathe(1.3f, .45f, .35f), sway(.03f, .15f, 0f));

        // lightning: each bolt flashes on its own schedule and lights up the CLOUDS around it (never the whole screen)
        double[] periods = {6.7, 9.3, 12.1, 15.7};
        for (int k = 0; k < periods.length; k++) {
            double period = periods[k], offset = k * 2.7;
            Curve flash = lightning(t -> {
                double tt = (t + offset) % period;
                if (tt < .07) return 1f;
                if (tt < .13) return .15f;
                if (tt < .22) return .95f;
                if (tt < .42) return (float) (.55 * (1 - (tt - .22) / .2));
                return 0f;
            });
            float az = r.nextFloat() * TAU;
            puff(m, az, .50f, 0, 0, .70f, .46f, 0xFFA9BDFF, 72, r);     // the cloud the bolt starts in glows blue-white
            puff(m, az, .46f, 0, 0, .30f, .22f, 0xFFE8EEFF, 120, r);
            puff(m, az, .30f, 0, 0, .55f, .30f, 0xFF7F96E6, 38, r);      // faint light spilling down the cloud base
            bolt(m, r, az);
            emit(m, .55f, flash, null);
        }
        // distant sheet lightning: clouds flickering from inside, dim and short, away from the bolts
        double[] sheet = {4.3, 7.9, 10.4};
        for (int k = 0; k < sheet.length; k++) {
            double period = sheet[k], offset = k * 1.9 + .6;
            puff(m, r.nextFloat() * TAU, .12f + r.nextFloat() * .3f, 0, 0, .55f + r.nextFloat() * .3f, .24f, 0xFF9FB4F0, 58, r);
            emit(m, .5f, lightning(t -> {
                double tt = (t + offset) % period;
                if (tt < .05) return .9f;
                if (tt < .11) return .2f;
                if (tt < .2) return .7f;
                if (tt < .45) return (float) (.5 * (1 - (tt - .2) / .25));
                return 0f;
            }), null);
        }
    }
    /** A row of cumulonimbus towers: flat dark bases, billowing shaded sides, bright sunlit crowns and anvil tops. */
    private static void storm(Mesh m, Random r, int count, float elMin, float elMax, float wMin, float wMax,
                              float hMin, float hMax, int dark, int shade, int light) {
        record Blob(float x, float y, float rx, float ry, int color, float a) {}
        for (int c = 0; c < count; c++) {
            float az = (c + r.nextFloat() * .7f) * TAU / count, el = elMin + r.nextFloat() * (elMax - elMin);
            float width = wMin + r.nextFloat() * (wMax - wMin), height = hMin + r.nextFloat() * (hMax - hMin);
            List<Blob> blobs = new ArrayList<>();
            for (int i = 0; i < 9; i++) {  // the flat underside
                float x = (r.nextFloat() * 2 - 1) * width * .5f;
                blobs.add(new Blob(x, r.nextFloat() * height * .06f, width * .16f, height * .13f, mix(dark, shade, r.nextFloat() * .3f), 225));
            }
            for (int i = 0; i < 28; i++) {
                float t = (float) Math.pow(r.nextFloat(), 1.3);
                float half = width * .5f * (t < .72f ? 1f - .5f * t : .64f + (t - .72f) * 2.4f);
                float x = (r.nextFloat() * 2 - 1) * half * (t < .72f ? 1f : .9f);
                float radius = (.05f + .07f * r.nextFloat()) * (width + height) * .5f * (1.15f - .35f * t) * 1.5f;
                float lit = smooth(.1f, 1f, t) * (.45f + .3f * r.nextFloat());
                int color = mix(mix(dark, shade, .55f + .3f * r.nextFloat()), light, lit);
                blobs.add(new Blob(x, t * height, radius, radius * .82f, color, 215));
            }
            for (int i = 0; i < 6; i++) {  // glowing crown
                float x = (r.nextFloat() * 2 - 1) * width * .3f;
                blobs.add(new Blob(x, height * (.82f + r.nextFloat() * .22f), width * .12f, height * .09f, mix(light, shade, .25f), 120));
            }
            blobs.sort((p, q) -> Float.compare(p.y(), q.y()));
            for (Blob b : blobs) puff(m, az, el, b.x(), b.y(), b.rx(), b.ry(), b.color(), b.a(), r);
        }
    }

    private static void bolt(Mesh m, Random r, float az) {
        bolt(m, r, az, 0xFFF4F7FF, 0xFF9CB4FF);
    }

    private static void bolt(Mesh m, Random r, float az, int core, int halo) {
        float a = az, e = .52f;
        List<float[]> trunk = new ArrayList<>();
        trunk.add(new float[] {a, e});
        for (int i = 0; i < 16; i++) {
            a += (r.nextFloat() - .5f) * .05f;
            e -= .03f + r.nextFloat() * .008f;
            trunk.add(new float[] {a, Math.max(e, .02f)});
        }
        strokeBolt(m, trunk, .0075f, core, halo);
        for (int b = 0; b < 3; b++) {
            float[] from = trunk.get(3 + r.nextInt(8));
            List<float[]> branch = new ArrayList<>();
            float ba = from[0], be = from[1], dir = r.nextBoolean() ? 1 : -1;
            branch.add(new float[] {ba, be});
            for (int i = 0; i < 6; i++) {
                ba += dir * (.015f + r.nextFloat() * .02f);
                be -= .018f + r.nextFloat() * .01f;
                branch.add(new float[] {ba, Math.max(be, .02f)});
            }
            strokeBolt(m, branch, .0042f, core, halo);
        }
    }

    private static void strokeBolt(Mesh m, List<float[]> pts, float width, int core, int halo) {
        for (int i = 0; i + 1 < pts.size(); i++) {
            float[] p = pts.get(i), q = pts.get(i + 1);
            ribbon(m, p[0], p[1], q[0], q[1], width * 5, alpha(halo, 55), alpha(halo, 55));
            ribbon(m, p[0], p[1], q[0], q[1], width, alpha(core, 255), alpha(core, 235));
        }
    }

    // ------------------------------------------------------------------ Nebula

    private void buildNebula(Mesh m, int primary) {
        Random r = new Random(777);
        int cyan = 0xFF36C6FF, pink = 0xFFFF6BA8, indigo = 0xFF4A4DFF;
        int[] gas = {primary, cyan, pink, indigo, primary};
        // broad, faint clouds of coloured gas filling the whole sphere
        wisps(m, r, 46, gas, .3f, .85f, 14, 36);
        emit(m, .22f, breathe(0f, .25f, .22f), null);
        // brighter filaments inside them
        wisps(m, r, 150, gas, .08f, .22f, 26, 62);
        emit(m, .3f, breathe(1.7f, .4f, .3f), null);
        // dark dust lanes that carve shapes out of the glow
        for (int i = 0; i < 26; i++) {
            float az = r.nextFloat() * TAU, el = (float) Math.asin(-.2 + r.nextFloat() * 1.15);
            float size = .18f + r.nextFloat() * .32f;
            puff(m, az, el, 0, 0, size * 1.7f, size * .6f, 0xFF04020C, 95, r);
        }
        emit(m, .26f, null, null);
        scatterStars(m, r, primary, 3, 560, .1f);
        shootingStars(m, r, primary);
    }

    // --------------------------------------------------------------- Synthwave

    private void buildSynthwave(Mesh m, int primary) {
        Random r = new Random(1984);
        int neonPink = primary, neonCyan = 0xFF2BE6FF, violet = 0xFF7A2CFF;
        // glowing horizon bands: hot pink haze, a violet layer above it, and a thin cyan neon line
        for (int i = 0; i < 90; i++) {
            float a0 = i * TAU / 90, a1 = (i + 1) * TAU / 90;
            m.ae(a0, 0f, alpha(neonPink, 240)); m.ae(a1, 0f, alpha(neonPink, 240));
            m.ae(a1, .42f, alpha(neonPink, 0)); m.ae(a0, .42f, alpha(neonPink, 0));
            m.ae(a0, .1f, alpha(violet, 135)); m.ae(a1, .1f, alpha(violet, 135));
            m.ae(a1, .95f, alpha(violet, 0)); m.ae(a0, .95f, alpha(violet, 0));
        }
        emit(m, 1f, breathe(0f, .6f, .2f), null);
        scatterStars(m, r, 0xFFFFE6FF, 2, 360, .07f);
        // dark mountain range along the horizon with a neon outline
        int segments = 360;
        float[] top = new float[segments + 1];
        for (int i = 0; i <= segments; i++) {
            float a = i * TAU / segments;
            top[i] = .02f + .055f * (float) Math.abs(Math.sin(a * 5 + 1)) + .03f * (float) Math.abs(Math.sin(a * 13 + 2)) + .012f * (float) Math.sin(a * 41);
        }
        top[segments] = top[0];
        for (int i = 0; i < segments; i++) {
            float a0 = i * TAU / segments, a1 = (i + 1) * TAU / segments;
            int ink = 0xFF0C0220;
            m.ae(a0, -.06f, ink); m.ae(a1, -.06f, ink); m.ae(a1, top[i + 1], ink); m.ae(a0, top[i], ink);
            ribbon(m, a0, top[i], a1, top[i + 1], .0045f, alpha(neonCyan, 235), alpha(neonCyan, 235));
        }
        emit(m, .12f, null, null);
        // a neon city skyline in front of the mountains, with lit windows
        int blocks = 300;
        float[] roof = new float[blocks], start = new float[blocks], span = new float[blocks];
        float cursor = 0;
        for (int i = 0; i < blocks; i++) {
            float w = TAU / blocks * (.6f + r.nextFloat() * .9f);
            float a0 = cursor, a1 = a0 + w * .86f;
            cursor += w;
            float cluster = .5f + .5f * (float) Math.sin(a0 * 6 + 1.2) * (float) Math.sin(a0 * 3.1);
            float h = .018f + r.nextFloat() * .035f + cluster * .06f * r.nextFloat();
            roof[i] = h; start[i] = a0; span[i] = a1 - a0;
            int ink = 0xFF120432;
            m.ae(a0, -.06f, ink); m.ae(a1, -.06f, ink); m.ae(a1, h, mix(ink, 0xFF5A1A6E, .5f)); m.ae(a0, h, mix(ink, 0xFF5A1A6E, .5f));
            ribbon(m, a0, h, a1, h, .0026f, alpha(i % 3 == 0 ? neonCyan : neonPink, 235), alpha(i % 3 == 0 ? neonCyan : neonPink, 235));
            if (cursor > TAU) break;
        }
        emit(m, .12f, null, null);
        for (int group = 0; group < 3; group++) {
            for (int i = 0; i < blocks; i++) {
                if (span[i] <= 0) continue;
                int windows = 2 + (int) (roof[i] * 160);
                for (int wd = 0; wd < windows; wd++) {
                    if (r.nextFloat() > .45f) continue;
                    float az = start[i] + span[i] * (.12f + r.nextFloat() * .76f), el = .003f + r.nextFloat() * Math.max(.001f, roof[i] - .007f);
                    glint(m, az, el, .0021f, new int[] {0xFFFFE27A, 0xFF7AF4FF, 0xFFFF8AD8}[r.nextInt(3)], 255, .35f);
                }
            }
            emit(m, .12f, breathe(group * 2f, .6f + group * .5f, .55f), null);
        }
        // the neon grid below the horizon: rings that bunch up toward it, lines running away from it
        float[] rings = {-.035f, -.06f, -.095f, -.14f, -.2f, -.28f, -.4f, -.58f, -.85f, -1.2f};
        for (int k = 0; k < rings.length; k++) {
            float width = .0036f * (1 + k * .55f);
            int color = mix(neonPink, neonCyan, k / (float) rings.length);
            int steps = 150;
            for (int i = 0; i < steps; i++) {
                ribbon(m, i * TAU / steps, rings[k], (i + 1) * TAU / steps, rings[k], width,
                        alpha(color, 230 - k * 8), alpha(color, 230 - k * 8));
            }
        }
        for (int line = 0; line < 72; line++) {
            float az = line * TAU / 72;
            float prev = -.02f;
            for (int s = 1; s <= 14; s++) {
                float next = -.02f - (float) Math.pow(s / 14f, 1.7) * 1.3f;
                float fade = 1f - (s / 14f) * .55f;
                ribbon(m, az, prev, az, next, .004f * (1 + s * .25f), alpha(neonPink, 235 * fade), alpha(neonPink, 235 * (1f - (s + 1) / 14f * .55f)));
                prev = next;
            }
        }
        emit(m, .6f, breathe(1f, .5f, .18f), null);
        shootingStars(m, r, 0xFFFFC2F0);
    }

    // ------------------------------------------------------------------ Galaxy

    private void buildGalaxy(Mesh m, int primary) {
        Random r = new Random(2112);
        wisps(m, r, 14, new int[] {0xFF3A4CCF, 0xFF6A3FBF}, .4f, .8f, 8, 20);
        emit(m, .4f, breathe(0f, .3f, .2f), null);
        scatterStars(m, r, primary, 3, 520, .08f);
        galaxyDisc(m, r, 1.05f, .98f, .66f, primary, .5f, 2300);
        emit(m, .1f, null, null);
        galaxyDisc(m, r, 3.9f, .55f, .28f, mix(primary, 0xFF9DB8FF, .6f), -.7f, 900);
        emit(m, .13f, null, null);
        shootingStars(m, r, primary);
    }

    /** A spiral galaxy: a glowing core, two sweeping arms of tiny stars, dust lanes, all tilted. */
    private void galaxyDisc(Mesh m, Random r, float az, float el, float radius, int core, float tilt, int stars) {
        int arm = mix(core, 0xFF7EA2FF, .7f);
        float cosT = (float) Math.cos(tilt), sinT = (float) Math.sin(tilt);
        puff(m, az, el, 0, 0, radius * 1.0f, radius * .6f, arm, 20, r);
        for (int i = 0; i < 9; i++) {
            float s = radius * (.1f + r.nextFloat() * .16f);
            puff(m, az, el, (float) r.nextGaussian() * radius * .05f, (float) r.nextGaussian() * radius * .035f, s * 1.3f, s, mix(core, 0xFFFFB070, .35f), 22 + r.nextInt(16), r);
        }
        for (int i = 0; i < stars; i++) {
            float t = r.nextFloat() * 3.2f * (float) Math.PI;
            float rad = radius * (.07f + t / (3.2f * (float) Math.PI) * .93f);
            float theta = t + (i % 2) * (float) Math.PI + (float) r.nextGaussian() * .22f;
            float px = rad * (float) Math.cos(theta), py = rad * (float) Math.sin(theta) * .55f;
            float dx = px * cosT - py * sinT, dy = px * sinT + py * cosT;
            int c = mix(core, arm, Math.clamp(rad / radius * 1.4f, 0, 1));
            glint(m, az + dx / (float) Math.cos(el), el + dy, .0017f + r.nextFloat() * .0024f, c, 70 + r.nextInt(150), .25f);
        }
        for (int i = 0; i < 34; i++) {
            float t = r.nextFloat() * 3f * (float) Math.PI;
            float rad = radius * (.34f + t / (3f * (float) Math.PI) * .6f);
            float theta = t + (i % 2) * (float) Math.PI + .2f;
            float px = rad * (float) Math.cos(theta), py = rad * (float) Math.sin(theta) * .55f;
            puff(m, az, el, px * cosT - py * sinT, px * sinT + py * cosT, radius * .1f, radius * .05f, 0xFF05040C, 70, r);
        }
    }

    // -------------------------------------------------------------------- Dusk

    private void buildDusk(Mesh m, int primary) {
        Random r = new Random(1600);
        int peach = 0xFFFFB48A, rose = 0xFFFF7FA8, lilac = 0xFFB69CFF;
        // a wide warm glow around the whole horizon
        for (int i = 0; i < 90; i++) {
            float a0 = i * TAU / 90, a1 = (i + 1) * TAU / 90;
            m.ae(a0, 0f, alpha(primary, 150)); m.ae(a1, 0f, alpha(primary, 150));
            m.ae(a1, .5f, alpha(rose, 0)); m.ae(a0, .5f, alpha(rose, 0));
        }
        emit(m, 1f, breathe(0f, .3f, .15f), null);
        float sunAz = 3.9f;
        puff(m, sunAz, .06f, 0, 0, 1.3f, .55f, 0xFFFFA070, 100, r);
        puff(m, sunAz, .08f, 0, 0, .5f, .25f, 0xFFFFD0A0, 110, r);
        emit(m, 0f, breathe(1f, .3f, .15f), null);
        for (int i = 0; i < 14; i++) {
            float a = sunAz + (i - 6.5f) * .15f + (r.nextFloat() - .5f) * .05f, w = .02f + r.nextFloat() * .03f;
            beam(m, a, 1.05f, .02f, w * .6f, w * 3f, (a - sunAz) * .28f, 0xFFFFB486, 0, 46);
            beam(m, a, .02f, -.1f, w * 3f, w * 3.4f, (a - sunAz) * .08f, 0xFFFFB486, 46, 0);
        }
        emit(m, 0f, breathe(2f, .35f, .5f), null);
        scatterStars(m, r, 0xFFFFFFFF, 2, 200, .05f);
        // long streaks of high cloud, lit from below by the vanished sun
        float[] rows = {.06f, .15f, .27f, .41f, .58f, .8f};
        for (int row = 0; row < rows.length; row++) {
            int count = 18 - row * 2;
            for (int i = 0; i < count; i++) {
                float az = (i + r.nextFloat() * .8f) * TAU / count, el = rows[row] + (r.nextFloat() - .5f) * .05f;
                float length = (.3f + r.nextFloat() * .4f) * (1f + row * .12f), thick = .018f + r.nextFloat() * .03f + row * .004f;
                float a = 175 - row * 18;
                puff(m, az, el, 0, -thick * .35f, length, thick * 1.6f, mix(peach, rose, row / 5f), a * .85f, r);
                puff(m, az, el, 0, thick * .5f, length * .85f, thick, mix(lilac, rose, .4f + row * .08f), a * .7f, r);
            }
            emit(m, .25f + row * .09f, breathe(row * 1.3f, .35f, .18f), null);
        }
    }

    // ================================================================== particle fields
    // Falling snow, rising embers, bubbles and rain are built as a tall cylinder of specks around the viewer, twice
    // (one period apart), and the whole layer slides up or down by one period over time: it wraps with no seam.

    private static final float FIELD_BOTTOM = -40f, FIELD_PERIOD = 150f;

    /** A soft round speck (octagon, bright centre fading out) hanging at (az, y) on a cylinder of radius rho, facing the viewer. */
    private static void speck(Mesh m, float az, float y, float rho, float w, float h, int color, float a, float rim) {
        float cx = rho * (float) Math.cos(az), cz = rho * (float) Math.sin(az);
        float ex = -(float) Math.sin(az), ez = (float) Math.cos(az);
        int centre = alpha(color, a), edge = alpha(color, a * rim);
        float[] px = new float[8], py = new float[8];
        for (int k = 0; k < 8; k++) { px[k] = (float) Math.cos(k * Math.PI / 4) * w; py[k] = (float) Math.sin(k * Math.PI / 4) * h; }
        for (int q = 0; q < 4; q++) {
            m.vertex(cx, y, cz, centre);
            for (int s = 0; s < 3; s++) {
                int k = (2 * q + s) % 8;
                m.vertex(cx + ex * px[k], y + py[k], cz + ez * px[k], edge);
            }
        }
    }

    /** A soft round glow on the dome (8 sides): lamps. */
    private static void orb(Mesh m, float az, float el, float radius, int color, float a, float rim) {
        int centre = alpha(color, a), edge = alpha(color, a * rim);
        for (int q = 0; q < 4; q++) {
            m.tp(az, el, 0, 0, centre);
            for (int s = 0; s < 3; s++) {
                double ang = ((2 * q + s) % 8) * Math.PI / 4;
                m.tp(az, el, (float) Math.cos(ang) * radius, (float) Math.sin(ang) * radius, edge);
            }
        }
    }
    /**
     * A vertical streak (bright head at the bottom fading up) on the same cylinder: digital rain, rain drops. Drawn as a soft
     * ridge (bright down the middle, clear at the sides) at least about two pixels wide, with the same total brightness:
     * the thinnest rain drops were under a pixel wide and blinked in and out as they fell.
     */
    private static void streak(Mesh m, float az, float y, float rho, float w, float length, int head, int tail) {
        float cx = rho * (float) Math.cos(az), cz = rho * (float) Math.sin(az);
        float half = Math.max(w * 1.5f, FEATHER * 1.25f * rho), gain = Math.min(2f * w / half, 2.2f);
        float ex = -(float) Math.sin(az) * half, ez = (float) Math.cos(az) * half;
        int h = fade(head, gain), t = fade(tail, gain), hz = alpha(head, 0), tz = alpha(tail, 0);
        m.vertex(cx - ex, y, cz - ez, hz); m.vertex(cx, y, cz, h); m.vertex(cx, y + length, cz, t); m.vertex(cx - ex, y + length, cz - ez, tz);
        m.vertex(cx, y, cz, h); m.vertex(cx + ex, y, cz + ez, hz); m.vertex(cx + ex, y + length, cz + ez, tz); m.vertex(cx, y + length, cz, t);
    }

    private interface SpeckShape { void put(Mesh m, Random r, float az, float y, float rho); }

    /** {@code count} specks spread over one period (and repeated one period higher), then one layer that scrolls. */
    private void fall(Mesh m, Random r, int count, float rho, float speed, float spin, Curve pulse, Curve drift, SpeckShape shape) {
        for (int i = 0; i < count; i++) {
            float az = r.nextFloat() * TAU, y = FIELD_BOTTOM + r.nextFloat() * FIELD_PERIOD;
            float jr = rho * (.92f + r.nextFloat() * .16f);
            shape.put(m, r, az, y, jr);
            shape.put(m, r, az, y + FIELD_PERIOD, jr);
        }
        Curve rise = t -> (float) (((t * Math.abs(speed)) % FIELD_PERIOD) * Math.signum(speed));
        emitRising(m, spin, pulse, drift, rise);
    }

    private static Curve sway(float amount, float speed, float phase) {
        return t -> amount * (float) Math.sin(t * speed + phase);
    }

    private static float between(Random r, float lo, float hi) { return lo + r.nextFloat() * (hi - lo); }

    /**
     * A band of colour hugging the horizon (above, and optionally a reflection below). The alpha falls off along an S-curve
     * over four rings (it was one straight ramp, whose ends showed as a line at the horizon and another at the top).
     */
    private static void horizonGlow(Mesh m, int color, float aBottom, float height, float below) {
        float[] f = {0f, .18f, .4f, .66f, 1f};
        for (int i = 0; i < 90; i++) {
            float a0 = i * TAU / 90, a1 = (i + 1) * TAU / 90;
            for (int k = 0; k + 1 < f.length; k++) {
                int lo = alpha(color, aBottom * glowAt(f[k])), hi = alpha(color, aBottom * glowAt(f[k + 1]));
                m.ae(a0, height * f[k], lo); m.ae(a1, height * f[k], lo);
                m.ae(a1, height * f[k + 1], hi); m.ae(a0, height * f[k + 1], hi);
            }
            if (below > 0) {
                for (int k = 0; k + 1 < f.length; k++) {
                    int lo = alpha(color, aBottom * .6f * glowAt(f[k])), hi = alpha(color, aBottom * .6f * glowAt(f[k + 1]));
                    m.ae(a0, -below * f[k], lo); m.ae(a1, -below * f[k], lo);
                    m.ae(a1, -below * f[k + 1], hi); m.ae(a0, -below * f[k + 1], hi);
                }
            }
        }
    }

    /** 1 at the horizon, 0 at the top, flat at both ends (same total light as a straight ramp). */
    private static float glowAt(float f) {
        return 1f - f * f * (3 - 2 * f);
    }

    // ----------------------------------------------------------------- Winter Snowfall

    private void buildSnow(Mesh m, int primary) {
        Random r = new Random(1221);
        horizonGlow(m, 0xFFDCEBFF, 120, .42f, 0f);
        emit(m, 1f, breathe(0f, .25f, .12f), null);
        wisps(m, r, 26, new int[] {0xFF9DB4D8, 0xFFC4D4EE, 0xFF7D96C0}, .35f, .8f, 14, 34);
        emit(m, .18f, breathe(1f, .2f, .15f), null);
        scatterStars(m, r, 0xFFE6F0FF, 2, 240, .05f);
        int[] flake = {primary, 0xFFD6E6FF, 0xFFFFFFFF};
        fall(m, r, 560, 78f, -3.2f, .02f, null, sway(.035f, .35f, 0f),
                (mm, rr, az, y, rho) -> speck(mm, az, y, rho, .26f + rr.nextFloat() * .16f, .26f + rr.nextFloat() * .16f, flake[rr.nextInt(3)], between(rr, 150, 235), .25f));
        fall(m, r, 280, 52f, -5.4f, .025f, null, sway(.05f, .5f, 1.7f),
                (mm, rr, az, y, rho) -> speck(mm, az, y, rho, .38f + rr.nextFloat() * .22f, .38f + rr.nextFloat() * .22f, flake[rr.nextInt(3)], between(rr, 170, 245), .3f));
        fall(m, r, 120, 30f, -8.5f, .03f, null, sway(.07f, .7f, 3.1f),
                (mm, rr, az, y, rho) -> speck(mm, az, y, rho, .5f + rr.nextFloat() * .3f, .5f + rr.nextFloat() * .3f, 0xFFFFFFFF, between(rr, 190, 255), .35f));
    }

    // ---------------------------------------------------------------- Cherry Blossom

    private void buildSakura(Mesh m, int primary) {
        Random r = new Random(404);
        horizonGlow(m, 0xFFFFD2C2, 170, .5f, 0f);
        emit(m, 1f, breathe(0f, .3f, .15f), null);
        float[] rows = {.07f, .17f, .3f, .46f, .66f};
        for (int row = 0; row < rows.length; row++) {
            int count = 15 - row * 2;
            for (int i = 0; i < count; i++) {
                float az = (i + r.nextFloat() * .8f) * TAU / count, el = rows[row] + (r.nextFloat() - .5f) * .05f;
                float length = (.28f + r.nextFloat() * .36f) * (1f + row * .12f), thick = .03f + r.nextFloat() * .035f;
                puff(m, az, el, 0, -thick * .3f, length, thick * 1.7f, mix(0xFFFFD0DC, 0xFFFF9EC0, row / 4f), 150 - row * 14, r);
                puff(m, az, el, length * .1f, thick * .5f, length * .8f, thick, mix(0xFFFFEFF4, 0xFFFFB8D2, row / 6f), 120 - row * 12, r);
            }
            emit(m, .2f + row * .08f, breathe(row * 1.1f, .3f, .15f), null);
        }
        scatterStars(m, r, 0xFFFFFFFF, 1, 90, .05f);
        int[] petal = {0xFFFFB3CC, 0xFFFFD0E0, 0xFFFF93B8, 0xFFFFF0F5};
        for (int layer = 0; layer < 3; layer++) {
            float rho = 70f - layer * 20f, size = .5f + layer * .22f;
            fall(m, r, 210 - layer * 40, rho, -(2.2f + layer * 1.6f), .04f, null, sway(.06f + layer * .03f, .45f + layer * .15f, layer * 2.1f),
                    (mm, rr, az, y, rh) -> speck(mm, az, y, rh, size * (.7f + rr.nextFloat() * .7f), size * (.45f + rr.nextFloat() * .4f), petal[rr.nextInt(4)], between(rr, 170, 250), .4f));
        }
    }

    // ---------------------------------------------------------------- Deep Ocean

    /** A soft light shaft: bright in the middle, fading to nothing at both sides and with depth (no hard edges). */
    private static void beam(Mesh m, float az, float topEl, float botEl, float wTop, float wBot, float slant, int color, float aTop, float aBot) {
        float kTop = 1f / Math.max(.12f, (float) Math.cos(topEl)), kBot = 1f / Math.max(.12f, (float) Math.cos(botEl));
        int top = alpha(color, aTop), bot = alpha(color, aBot), edgeTop = alpha(color, 0), edgeBot = alpha(color, 0);
        float bAz = az + slant;
        m.ae(az - wTop * kTop, topEl, edgeTop); m.ae(az, topEl, top); m.ae(bAz, botEl, bot); m.ae(bAz - wBot * kBot, botEl, edgeBot);
        m.ae(az, topEl, top); m.ae(az + wTop * kTop, topEl, edgeTop); m.ae(bAz + wBot * kBot, botEl, edgeBot); m.ae(bAz, botEl, bot);
    }

    private void buildOcean(Mesh m, int primary) {
        Random r = new Random(808);
        int cyan = 0xFF5FE8E0, aqua = 0xFF2AA9D0, pale = 0xFFCFFFF6;
        // the bright surface far above, rippling
        for (int group = 0; group < 3; group++) {
            for (int i = 0; i < 34; i++) {
                float az = r.nextFloat() * TAU, el = 1.0f + r.nextFloat() * .55f, size = .09f + r.nextFloat() * .17f;
                puff(m, az, el, 0, 0, size * (1.2f + r.nextFloat() * .8f), size, mix(cyan, pale, r.nextFloat()), 26 + r.nextFloat() * 34, r);
            }
            emit(m, .08f + group * .06f, breathe(group * 2.3f, .5f + group * .3f, .6f), sway(.06f, .2f + group * .08f, group * 1.6f));
        }
        // soft shafts of sunlight slanting down from the surface, three depths that sway out of step
        for (int depth = 0; depth < 3; depth++) {
            for (int i = 0; i < 9; i++) {
                float az = r.nextFloat() * TAU, top = 1.5f, bottom = .1f + depth * .12f;
                float wTop = .03f + depth * .02f + r.nextFloat() * .03f, wBot = wTop * (3f + r.nextFloat() * 2f);
                beam(m, az, top, bottom, wTop, wBot, .05f + r.nextFloat() * .16f, mix(pale, aqua, depth * .3f), 52 + r.nextFloat() * 30 - depth * 8, 0);
            }
            emit(m, .05f + depth * .04f, breathe(depth * 1.7f, .35f + depth * .15f, .55f), sway(.05f, .17f + depth * .06f, depth * 2.2f));
        }
        // glowing water near the horizon, so the deep fades into blue-green dark instead of a line
        horizonGlow(m, 0xFF1FB5B8, 70, .55f, .3f);
        emit(m, 1f, breathe(.4f, .3f, .2f), null);
        // bioluminescence far below: drifting soft orbs
        int[] glow = {0xFF3DF5E0, 0xFF6A8CFF, 0xFFB45CFF, 0xFF3DFF9A};
        for (int group = 0; group < 4; group++) {
            for (int i = 0; i < 16; i++) {
                float az = r.nextFloat() * TAU, el = .02f + r.nextFloat() * .65f, size = .008f + r.nextFloat() * .012f;
                int c = glow[(group + i) % 4];
                orb(m, az, el, size, c, 255, .5f);
                orb(m, az, el, size * 5f, c, 70, 0f);
            }
            final float ph = group * 1.4f;
            emit(m, .1f + group * .03f, breathe(ph, .5f + group * .22f, .85f), sway(.04f, .13f + group * .04f, ph));
        }
        // plankton glints and rising bubbles
        scatterStars(m, r, 0xFFBFFFF4, 2, 180, .05f);
        fall(m, r, 120, 74f, 3.4f, .03f, null, sway(.05f, .3f, 0f),
                (mm, rr, az, y, rho) -> speck(mm, az, y, rho, .2f + rr.nextFloat() * .2f, .2f + rr.nextFloat() * .2f, 0xFFD8FFFF, between(rr, 80, 160), .28f));
        fall(m, r, 60, 40f, 5.6f, .04f, null, sway(.07f, .45f, 2f),
                (mm, rr, az, y, rho) -> speck(mm, az, y, rho, .4f + rr.nextFloat() * .35f, .4f + rr.nextFloat() * .35f, 0xFFE6FFFF, between(rr, 70, 150), .3f));
        fall(m, r, 260, 66f, -1.4f, .02f, null, sway(.04f, .25f, 1f),      // marine snow drifting down
                (mm, rr, az, y, rho) -> speck(mm, az, y, rho, .1f + rr.nextFloat() * .08f, .1f + rr.nextFloat() * .08f, 0xFFA9DCE6, between(rr, 60, 130), .25f));
    }
    // ------------------------------------------------------------------- Inferno

    private void buildInferno(Mesh m, int primary) {
        Random r = new Random(666);
        horizonGlow(m, 0xFFFF5A12, 235, .55f, .3f);
        emit(m, 1f, breathe(0f, .9f, .28f), null);
        horizonGlow(m, 0xFFFFB347, 130, .18f, 0f);
        emit(m, 1f, breathe(2f, 1.3f, .4f), null);
        // heavy smoke lit orange from underneath
        for (int i = 0; i < 26; i++) {
            float az = r.nextFloat() * TAU, el = .06f + r.nextFloat() * .55f, size = .2f + r.nextFloat() * .3f;
            puff(m, az, el, 0, -size * .35f, size * 1.7f, size * .7f, 0xFFFF6A1A, 34 + r.nextFloat() * 26, r);
            puff(m, az, el, 0, size * .15f, size * 1.5f, size * .75f, mix(0xFF160807, 0xFF3A130C, r.nextFloat()), 200, r);
        }
        emit(m, .22f, breathe(1f, .5f, .22f), null);
        for (int i = 0; i < 18; i++) {
            float az = r.nextFloat() * TAU, el = .7f + r.nextFloat() * .7f, size = .3f + r.nextFloat() * .3f;
            puff(m, az, el, 0, 0, size * 1.6f, size, mix(0xFF1A0808, 0xFF3A140D, r.nextFloat()), 170, r);
        }
        emit(m, .15f, null, null);
        int[] ember = {0xFFFFD27A, 0xFFFF8A2A, 0xFFFF5A1A};
        for (int layer = 0; layer < 3; layer++) {
            float size = .24f + layer * .12f;
            fall(m, r, 300 - layer * 70, 74f - layer * 22f, 6f + layer * 5f, .03f, breathe(layer * 1.4f, 2.6f + layer, .25f), sway(.06f, .7f, layer * 1.3f),
                    (mm, rr, az, y, rho) -> speck(mm, az, y, rho, size * (.7f + rr.nextFloat() * .9f), size * (1f + rr.nextFloat() * 1.4f), ember[rr.nextInt(3)], between(rr, 170, 255), .15f));
        }
    }

    // --------------------------------------------------------------- Digital Rain

    private void buildMatrix(Mesh m, int primary) {
        Random r = new Random(1999);
        horizonGlow(m, primary, 70, .35f, .2f);
        emit(m, 1f, breathe(0f, .5f, .3f), null);
        for (int layer = 0; layer < 3; layer++) {
            float rho = 76f - layer * 22f, width = .08f + layer * .05f;
            int count = 340 - layer * 80;
            final float spd = -(7f + layer * 6f);
            for (int i = 0; i < count; i++) {
                float az = r.nextFloat() * TAU, y = FIELD_BOTTOM + r.nextFloat() * FIELD_PERIOD, len = 8f + r.nextFloat() * 22f * (1f + layer * .3f);
                int head = mix(primary, 0xFFFFFFFF, .7f), tail = alpha(primary, 0);
                int bright = alpha(head, between(r, 150, 255)), body = alpha(primary, between(r, 90, 170));
                for (int copy = 0; copy < 2; copy++) {
                    float yy = y + copy * FIELD_PERIOD, rr = rho * (.94f + r.nextFloat() * .12f);
                    // bright leading cell, then a long fading tail above it
                    streak(m, az, yy, rr, width, 1.6f + layer * .7f, bright, bright);
                    streak(m, az, yy + 1.6f + layer * .7f, rr, width * .75f, len, body, tail);
                }
            }
            emitRising(m, .02f, null, null, t -> (float) (((t * Math.abs(spd)) % FIELD_PERIOD) * Math.signum(spd)));
        }
        scatterStars(m, r, primary, 1, 120, .03f);
    }

    // ---------------------------------------------------------------- Golden Hour

    private void buildGolden(Mesh m, int primary) {
        Random r = new Random(1203);
        float sunAz = 1.1f;
        horizonGlow(m, 0xFFFFE0A0, 200, .5f, .15f);
        emit(m, 1f, breathe(0f, .25f, .1f), null);
        puff(m, sunAz, .1f, 0, 0, 1.1f, .6f, 0xFFFFF0C0, 110, r);    // the hidden sun's glow (no disc)
        puff(m, sunAz, .12f, 0, 0, .45f, .26f, 0xFFFFFFE0, 120, r);
        emit(m, 0f, breathe(1f, .3f, .12f), null);
        // soft rays fanning up from behind the horizon
        for (int i = 0; i < 16; i++) {
            float a = sunAz + (i - 7.5f) * .12f + (r.nextFloat() - .5f) * .05f, w = .02f + r.nextFloat() * .03f;
            m.ae(a - w * .4f, .08f, alpha(0xFFFFE9B0, 90)); m.ae(a + w * .4f, .08f, alpha(0xFFFFE9B0, 90));
            m.ae(a + w * 3.2f + (a - sunAz) * .35f, 1.0f, alpha(0xFFFFD27A, 0)); m.ae(a - w * 3.2f + (a - sunAz) * .35f, 1.0f, alpha(0xFFFFD27A, 0));
        }
        emit(m, 0f, breathe(2f, .5f, .55f), null);
        float[] rows = {.07f, .17f, .3f, .46f, .66f, .9f, 1.12f, 1.32f};
        for (int row = 0; row < rows.length; row++) {
            int count = Math.max(7, 17 - row * 2);
            for (int i = 0; i < count; i++) {
                float az = (i + r.nextFloat() * .8f) * TAU / count, el = rows[row] + (r.nextFloat() - .5f) * .05f;
                float length = (.26f + r.nextFloat() * .4f) * (1f + row * .12f), thick = .03f + r.nextFloat() * .04f;
                puff(m, az, el, 0, -thick * .3f, length, thick * 1.6f, mix(0xFFFFB866, 0xFFFFE8B8, row / 5f), 160 - row * 12, r);
                puff(m, az, el, length * .08f, thick * .55f, length * .85f, thick, mix(0xFFFFF2D0, 0xFFE8B8C8, row / 6f), 130 - row * 10, r);
            }
            emit(m, .16f + row * .07f, breathe(row * 1.2f, .3f, .14f), null);
        }
        // the top of the sky: a ring of soft golden puffs around the zenith so nothing shows through overhead
        for (int i = 0; i < 9; i++) {
            float az = i * TAU / 9 + r.nextFloat() * .3f, el = 1.42f + (r.nextFloat() - .5f) * .08f;
            puff(m, az, el, 0, 0, .55f + r.nextFloat() * .25f, .16f, mix(0xFFFFD9A0, 0xFFF2C6B8, r.nextFloat()), 120, r);
        }
        emit(m, .7f, breathe(9f, .3f, .1f), null);
    }

    // -------------------------------------------------------------------- Vortex

    private void buildVortex(Mesh m, int primary, int secondary) {
        Random r = new Random(314);
        wisps(m, r, 22, new int[] {primary, secondary, 0xFF6A3FFF}, .3f, .7f, 10, 26);
        emit(m, .25f, breathe(0f, .3f, .25f), null);
        for (int pass = 0; pass < 2; pass++) {
            boolean inner = pass == 1;
            int arms = inner ? 5 : 8;
            for (int arm = 0; arm < arms; arm++) {
                float base = arm * TAU / arms + (inner ? .4f : 0f);
                float pa = 0, pe = 0, pw = 0; int pc = 0;
                for (int i = 0; i <= 80; i++) {
                    float u = i / 80f;
                    float el = (inner ? 1.5f : 1.45f) - u * (inner ? 1.0f : 1.25f);
                    float az = base + (inner ? -1 : 1) * (u * 5.4f + (float) Math.sin(u * 9 + arm) * .08f);
                    float width = (inner ? .006f : .008f) + u * (inner ? .02f : .036f);
                    int color = mix(primary, secondary, u);
                    float fade = (float) Math.sin(Math.PI * Math.min(1f, u * 1.15f)) * (1f - u * .35f);
                    int col = alpha(color, (inner ? 230 : 190) * Math.max(0, fade));
                    if (i > 0) ribbon(m, pa, pe, az, el, (pw + width) / 2f, pc, col);
                    pa = az; pe = el; pw = width; pc = col;
                }
            }
            emit(m, inner ? -1.6f : 1.1f, breathe(pass * 1.5f, .5f, .25f), null);
        }
        puff(m, 0f, 1.5f, 0, 0, .55f, .55f, lighten(primary, .5f), 90, r);
        puff(m, 0f, 1.5f, 0, 0, .25f, .25f, 0xFFFFFFFF, 90, r);
        emit(m, 0f, breathe(0f, 1.1f, .35f), null);
        scatterStars(m, r, 0xFFFFFFFF, 2, 300, .07f);
        shootingStars(m, r, primary);
    }

    // ================================================================ four more skies

    // ----------------------------------------------------------------------- Prism

    private void buildPrism(Mesh m, int primary) {
        Random r = new Random(7777);
        horizonGlow(m, 0xFFFFF4E8, 110, .5f, 0f);
        emit(m, 1f, breathe(0f, .25f, .08f), null);
        // soft pastel light bleeding across the dome
        wisps(m, r, 20, new int[] {0xFFFFC8E6, 0xFFC8D8FF, 0xFFFFF0C0, 0xFFD2FFE9}, .3f, .75f, 22, 48);
        emit(m, .12f, breathe(1f, .22f, .2f), null);
        // two rainbows (the second one fainter, colours reversed), built as soft bands that fade at both edges
        int[] bands = {0xFFFF4D4D, 0xFFFF9A3D, 0xFFFFE347, 0xFF55E36A, 0xFF4DB8FF, 0xFF6A5CFF, 0xFFB45CFF};
        for (int bow = 0; bow < 2; bow++) {
            float radius = bow == 0 ? .78f : .98f, bandWidth = bow == 0 ? .034f : .036f, alpha = bow == 0 ? 190 : 80;
            float az0 = .75f + bow * .02f, el0 = -.3f;
            for (int band = 0; band < bands.length; band++) {
                int color = bands[bow == 0 ? band : bands.length - 1 - band];
                float rm = radius - band * bandWidth * .92f * (bow == 0 ? 1 : -1);
                for (int i = 0; i < 70; i++) {
                    float t0 = .12f + i * (float) Math.PI * .76f / 70, t1 = .12f + (i + 1) * (float) Math.PI * .76f / 70;
                    float f0 = (float) Math.sin(Math.PI * i / 70.0), f1 = (float) Math.sin(Math.PI * (i + 1) / 70.0);
                    float a0 = alpha * (.35f + .65f * f0), a1 = alpha * (.35f + .65f * f1);
                    m.tp(az0, el0, (rm - bandWidth) * (float) Math.cos(t0), (rm - bandWidth) * (float) Math.sin(t0), alpha(color, 0));
                    m.tp(az0, el0, rm * (float) Math.cos(t0), rm * (float) Math.sin(t0), alpha(color, a0));
                    m.tp(az0, el0, rm * (float) Math.cos(t1), rm * (float) Math.sin(t1), alpha(color, a1));
                    m.tp(az0, el0, (rm - bandWidth) * (float) Math.cos(t1), (rm - bandWidth) * (float) Math.sin(t1), alpha(color, 0));
                    m.tp(az0, el0, rm * (float) Math.cos(t0), rm * (float) Math.sin(t0), alpha(color, a0));
                    m.tp(az0, el0, (rm + bandWidth) * (float) Math.cos(t0), (rm + bandWidth) * (float) Math.sin(t0), alpha(color, 0));
                    m.tp(az0, el0, (rm + bandWidth) * (float) Math.cos(t1), (rm + bandWidth) * (float) Math.sin(t1), alpha(color, 0));
                    m.tp(az0, el0, rm * (float) Math.cos(t1), rm * (float) Math.sin(t1), alpha(color, a1));
                }
            }
            emit(m, 0f, breathe(bow * 2f, .3f, .22f), null);
        }
        // fluffy white clouds with blue shadows
        float[] rows = {.08f, .2f, .36f, .56f, .8f, 1.08f};
        for (int row = 0; row < rows.length; row++) {
            int count = 8 - row / 2;
            for (int i = 0; i < count; i++) {
                float az = (i + r.nextFloat() * .8f) * TAU / count, el = rows[row] + (r.nextFloat() - .5f) * .05f, size = .1f + r.nextFloat() * .1f;
                for (int k = 0; k < 4; k++) {
                    float ox = (k - 1.5f) * size * .8f, oy = (float) Math.sin(k * 1.7f) * size * .25f;
                    puff(m, az, el, ox, oy - size * .18f, size * 1.3f, size * .7f, 0xFFA8BDE6, 120, r);
                    puff(m, az, el, ox, oy + size * .1f, size * 1.15f, size * .72f, 0xFFFFFFFF, 150, r);
                }
            }
            emit(m, .1f + row * .05f, breathe(row * 1.1f, .25f, .08f), null);
        }
        // prism sparkles
        int[] sparkle = {0xFFFFFFFF, 0xFFFFD0F0, 0xFFD0F0FF, 0xFFFFF4C0};
        for (int group = 0; group < 3; group++) {
            for (int i = 0; i < 70; i++) {
                float az = r.nextFloat() * TAU, el = .05f + r.nextFloat() * 1.3f;
                glint(m, az, el, .004f + r.nextFloat() * .006f, sparkle[r.nextInt(4)], 255, .1f);
            }
            emit(m, .1f, breathe(group * 2.2f, 1.6f + group * .8f, .9f), null);
        }
    }

    // --------------------------------------------------------------------- Rainfall

    private void buildRain(Mesh m, int primary) {
        Random r = new Random(2468);
        horizonGlow(m, 0xFF8EA0BE, 150, .45f, .2f);
        emit(m, 1f, breathe(0f, .3f, .12f), null);
        // layered grey overcast
        for (int layer = 0; layer < 3; layer++) {
            for (int i = 0; i < 30; i++) {
                float az = r.nextFloat() * TAU, el = .25f + layer * .4f + r.nextFloat() * .45f, size = .3f + r.nextFloat() * .3f;
                puff(m, az, el, 0, 0, size * 2f, size * .8f, mix(0xFF1B2230, 0xFF4B5870, r.nextFloat() * (.5f + layer * .15f)), 175 - layer * 15, r);
            }
            emit(m, .12f + layer * .06f, breathe(layer * 1.6f, .22f, .1f), null);
        }
        // veils of rain falling from the cloud base, slow and soft
        for (int i = 0; i < 46; i++) {
            float az = r.nextFloat() * TAU, w = .05f + r.nextFloat() * .09f;
            beam(m, az, .5f, .26f, w, w * 1.2f, -.015f, 0xFF98A8C4, 0, 40);
            beam(m, az, .26f, 0f, w * 1.2f, w * 1.5f, -.015f, 0xFF98A8C4, 40, 6);
        }
        emit(m, .5f, breathe(1f, .5f, .3f), sway(.04f, .2f, 0f));
        // drops: three depths, fast, thin
        int drop = 0xFFC8D8F0;
        float[] rho = {78f, 52f, 30f}, width = {.03f, .05f, .08f}, len = {6f, 8f, 11f}, speed = {-70f, -95f, -130f};
        int[] count = {620, 330, 130};
        for (int layer = 0; layer < 3; layer++) {
            final float spd = speed[layer];
            for (int i = 0; i < count[layer]; i++) {
                float az = r.nextFloat() * TAU, y = FIELD_BOTTOM + r.nextFloat() * FIELD_PERIOD, rr = rho[layer] * (.92f + r.nextFloat() * .16f);
                float l = len[layer] * (.7f + r.nextFloat() * .6f);
                int head = alpha(drop, 50 + r.nextFloat() * 60), tail = alpha(drop, 0);
                for (int copy = 0; copy < 2; copy++) streak(m, az, y + copy * FIELD_PERIOD, rr, width[layer], l, head, tail);
            }
            emitRising(m, .01f, null, null, t -> (float) (((t * Math.abs(spd)) % FIELD_PERIOD) * Math.signum(spd)));
        }
        // far-off lightning lighting the cloud from inside, soft and rare
        double[] periods = {8.7, 13.1};
        for (int k = 0; k < periods.length; k++) {
            double period = periods[k], offset = k * 3.9;
            puff(m, r.nextFloat() * TAU, .55f + r.nextFloat() * .3f, 0, 0, .9f, .5f, 0xFFB4C8FF, 70, r);
            emit(m, .2f, lightning(t -> {
                double tt = (t + offset) % period;
                if (tt < .06) return 1f;
                if (tt < .14) return .1f;
                if (tt < .24) return .8f;
                if (tt < .6) return (float) (.45 * (1 - (tt - .24) / .36));
                return 0f;
            }), null);
        }
    }

    // ------------------------------------------------------------------ Cosmic Rift

    private void buildRift(Mesh m, int primary, int secondary) {
        Random r = new Random(9090);
        wisps(m, r, 30, new int[] {secondary, 0xFF5B2CFF, primary}, .3f, .8f, 12, 32);
        emit(m, .15f, breathe(0f, .35f, .3f), null);
        scatterStars(m, r, 0xFFFFFFFF, 2, 380, .08f);
        float riftAz = .6f;
        // the rift: a jagged tear climbing the sky, with a white core, a cyan edge and a magenta halo
        List<float[]> rough = new ArrayList<>();
        float a = riftAz, e = -.05f;
        rough.add(new float[] {a, e});
        for (int i = 0; i < 12; i++) {
            a += (r.nextFloat() - .5f) * .2f;
            e += .12f + r.nextFloat() * .05f;
            rough.add(new float[] {a, e});
        }
        List<float[]> path = smooth(rough, 6);
        int np = path.size();
        for (int ring = 0; ring < 4; ring++) {
            float base = new float[] {.22f, .1f, .04f, .012f}[ring];
            int color = new int[] {secondary, secondary, primary, 0xFFFFFFFF}[ring];
            float peak = new float[] {60, 110, 190, 255}[ring];
            float[] w = new float[np], al = new float[np];
            for (int i = 0; i < np; i++) {
                float taper = (float) Math.sin(Math.PI * i / (np - 1)) * .8f + .2f;
                float wobble = 1f + .25f * (float) Math.sin(i * .9f + ring);
                w[i] = base * taper * wobble;
                al[i] = peak * (.55f + .45f * taper);
            }
            softStrip(m, path, w, color, al);
        }        emit(m, .06f, breathe(0f, 1.2f, .35f), null);
        // branching arcs of energy that flicker around it
        for (int group = 0; group < 4; group++) {
            for (int b = 0; b < 4; b++) {
                float[] from = path.get(6 + r.nextInt(np - 14));
                float ba = from[0], be = from[1], dir = r.nextBoolean() ? 1 : -1;
                float pa = ba, pe = be;
                for (int i = 0; i < 9; i++) {
                    float na = pa + dir * (.02f + r.nextFloat() * .035f), ne = pe + (r.nextFloat() - .3f) * .035f;
                    softRibbon(m, pa, pe, na, ne, .03f, primary, 150, 150);
                    softRibbon(m, pa, pe, na, ne, .008f, 0xFFFFFFFF, 255, 230);
                    pa = na; pe = ne;
                }
            }
            final double period = 1.3 + group * .55, offset = group * .7;
            emit(m, .06f, lightning(t -> {
                double tt = (t + offset) % period;
                return tt < .08 ? 1f : tt < .15 ? .15f : tt < .26 ? .85f : 0f;
            }), null);
        }
        // sparks and dust drawn toward the tear
        for (int group = 0; group < 3; group++) {
            for (int i = 0; i < 90; i++) {
                float[] p = path.get(r.nextInt(path.size()));
                float az = p[0] + (float) r.nextGaussian() * .16f, el = p[1] + (float) r.nextGaussian() * .1f;
                glint(m, az, el, .003f + r.nextFloat() * .006f, mix(primary, secondary, r.nextFloat()), 255, .15f);
            }
            emit(m, .06f, breathe(group * 1.8f, 1.1f + group * .5f, .8f), sway(.03f, .4f, group));
        }
        shootingStars(m, r, primary);
    }

    // --------------------------------------------------------------- Meteor Shower

    private void buildMeteors(Mesh m, int primary) {
        Random r = new Random(4711);
        horizonGlow(m, 0xFFFF9A5C, 95, .3f, 0f);
        emit(m, 1f, breathe(0f, .3f, .15f), null);
        // a faint Milky Way
        float nx = .3f, ny = .85f, nz = .42f, nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= nl; ny /= nl; nz /= nl;
        float ux = -nz, uz = nx, ul = (float) Math.sqrt(ux * ux + uz * uz);
        ux /= ul; uz /= ul;
        float vx = ny * uz, vy = nz * ux - nx * uz, vz = -nx * 0 - ny * ux;
        for (int i = 0; i < 1500; i++) {
            float phi = r.nextFloat() * TAU, spread = (float) r.nextGaussian() * .12f;
            float x = (float) Math.cos(phi) * ux + (float) Math.sin(phi) * vx + spread * nx;
            float y = (float) Math.sin(phi) * vy + spread * ny;
            float z = (float) Math.cos(phi) * uz + (float) Math.sin(phi) * vz + spread * nz;
            float el = (float) Math.asin(Math.clamp(y / (float) Math.sqrt(x * x + y * y + z * z), -1f, 1f));
            glint(m, (float) Math.atan2(z, x), el, .0017f + r.nextFloat() * .0018f, STAR_TINTS[r.nextInt(3)], 60 + r.nextInt(130), .2f);
        }
        emit(m, .5f, null, null);
        scatterStars(m, r, 0xFFFFFFFF, 3, 560, .1f);
        // meteors: each crosses the sky on its own schedule with a long fading tail
        double[] periods = {2.9, 3.7, 4.4, 5.3, 6.1, 7.0, 7.9, 9.2, 10.6, 12.1};
        for (int k = 0; k < periods.length; k++) {
            float az = r.nextFloat() * TAU, el = .35f + r.nextFloat() * .8f;
            float dirA = (r.nextBoolean() ? 1 : -1), tailLen = .22f + r.nextFloat() * .22f, slope = .22f + r.nextFloat() * .25f;
            int head = mix(primary, 0xFFFFFFFF, .75f), warm = alpha(primary, 150), tail = alpha(mix(primary, 0xFFFF7A3D, .5f), 0);
            // a slanted ribbon: bright head at the front, cooling to nothing behind
            float tx = -dirA * tailLen, ty = slope * tailLen;
            m.tp(az, el, 0, .003f, head); m.tp(az, el, 0, -.003f, head);
            m.tp(az, el, tx * .35f, ty * .35f - .002f, warm); m.tp(az, el, tx * .35f, ty * .35f + .002f, warm);
            m.tp(az, el, tx * .35f, ty * .35f + .002f, warm); m.tp(az, el, tx * .35f, ty * .35f - .002f, warm);
            m.tp(az, el, tx, ty - .0004f, tail); m.tp(az, el, tx, ty + .0004f, tail);
            glint(m, az, el, .012f, 0xFFFFFFFF, 255, .25f);
            glint(m, az, el, .05f, primary, 90, 0f);
            double period = periods[k], offset = k * 1.37;
            final float speedA = dirA * .5f, speedY = -slope * .5f * 18f;
            emitRising(m, 1f, t -> {
                double tt = (t + offset) % period;
                return tt < 1.0 ? (float) Math.sin(Math.PI * tt / 1.0) : 0f;
            }, t -> (float) (((t + offset) % period) * speedA * .5), t -> (float) (((t + offset) % period) * speedY * .5));
        }
    }
    // ------------------------------------------------------------------ Black Hole

    /** A band of an ellipse around (az, el), tilted, between two radius factors, each with its own colour. */
    private static void discBand(Mesh m, float az, float el, float rx, float ry, float tilt, float f0, float f1,
                                 int c0, int c1, float from, float to, int steps) {
        float ct = (float) Math.cos(tilt), st = (float) Math.sin(tilt);
        for (int i = 0; i < steps; i++) {
            float t0 = from + (to - from) * i / steps, t1 = from + (to - from) * (i + 1) / steps;
            float[] ts = {t0, t0, t1, t1};
            float[] fs = {f0, f1, f1, f0};
            int[] cs = {c0, c1, c1, c0};
            for (int k = 0; k < 4; k++) {
                float px = rx * fs[k] * (float) Math.cos(ts[k]), py = ry * fs[k] * (float) Math.sin(ts[k]);
                m.tp(az, el, px * ct - py * st, px * st + py * ct, cs[k]);
            }
        }
    }

    @FunctionalInterface private interface Pt { float[] at(float theta, float u); }
    @FunctionalInterface private interface Cl { int at(float theta, float u); }

    /** A curved sheet: {@code theta} runs around, {@code u} across (at the given sample positions); every vertex gets its own place and colour. */
    private static void sheet(Mesh m, float az, float el, float tilt, float from, float to, int steps, float[] us, Pt pt, Cl cl) {
        float ct = (float) Math.cos(tilt), st = (float) Math.sin(tilt);
        for (int i = 0; i < steps; i++) {
            float t0 = from + (to - from) * i / steps, t1 = from + (to - from) * (i + 1) / steps;
            for (int j = 0; j + 1 < us.length; j++) {
                float[] ts = {t0, t0, t1, t1}, ks = {us[j], us[j + 1], us[j + 1], us[j]};
                for (int k = 0; k < 4; k++) {
                    float[] p = pt.at(ts[k], ks[k]);
                    m.tp(az, el, p[0] * ct - p[1] * st, p[0] * st + p[1] * ct, cl.at(ts[k], ks[k]));
                }
            }
        }
    }

    /** Relativistic beaming: the side of the disc turning toward us (theta = PI, the left) is much brighter than the receding side. */
    private static float beaming(float theta) {
        float side = .5f - .5f * (float) Math.cos(theta);
        return .28f + .72f * (float) Math.pow(side, 1.25);
    }

    /** Accretion disc colour: white-hot at the inner edge, through orange, to deep red; the dim side is also redder. */
    private static int discHeat(float u, float beam) {
        int c = u < .22f ? mix(0xFFFFF6E2, 0xFFFFBE66, u / .22f) : mix(0xFFFFBE66, 0xFFC4441A, (u - .22f) / .78f);
        return mix(c, 0xFFA83414, (1f - beam) * .6f);
    }

    private static final float[] DISC_U = {0f, .025f, .07f, .14f, .25f, .4f, .6f, .8f, 1f};

    /**
     * Black Hole, in the style of a real render: a pure black shadow with a razor-thin photon ring, a thin accretion disc seen
     * nearly edge-on (its far side bent up and over the shadow by gravity, a dimmer copy under it), one side of the disc
     * brighter than the other from relativistic beaming, fine streaks in the disc, and a sharp, dense starfield.
     */
    private void buildBlackHole(Mesh m, int primary) {
        Random r = new Random(1915);
        wisps(m, r, 9, new int[] {0xFF1B2250, 0xFF2B1B40, 0xFF132A48}, .35f, .8f, 6, 14);
        emit(m, .2f, breathe(0f, .3f, .2f), null);
        // sharp pin-prick stars (no big diamond halos): a dense field, plus a few brighter ones with a small round glow
        for (int group = 0; group < 3; group++) {
            for (int i = 0; i < 380; i++) {
                float sa = r.nextFloat() * TAU, se = (float) Math.asin(-.4 + r.nextFloat() * 1.4);
                int tint = mix(0xFFFFFFFF, STAR_TINTS[r.nextInt(STAR_TINTS.length)], .6f);
                boolean bright = r.nextFloat() < .05f;
                float size = bright ? .0042f + r.nextFloat() * .0025f : .0016f + r.nextFloat() * .0022f;
                glint(m, sa, se, size, tint, bright ? 255 : 140 + r.nextInt(110), .3f);
                if (bright) orb(m, sa, se, size * 4.5f, tint, 46, 0f);
            }
            emit(m, 1f, breathe(group * 2.1f, 1.1f + group * .55f, .35f), null);
        }
        float az = 1.0f, el = .55f, tilt = -.12f, hole = .17f, outer = .95f, ratio = .1f;
        float inner = hole * 1.06f;
        // the faintest warm haze around the whole thing
        puff(m, az, el, 0, 0, .8f, .3f, 0xFFFF8A3D, 14, r);
        emit(m, .03f, breathe(0f, .5f, .1f), null);

        // disc geometry shared by both halves: an ellipse; u = 0 at the inner edge, 1 at the outer edge
        Pt discPt = (t, u) -> {
            float rad = inner + (outer - inner) * u;
            return new float[] {rad * (float) Math.cos(t), rad * ratio * (float) Math.sin(t)};
        };
        Cl discCl = (t, u) -> {
            float beam = beaming(t);
            float fade = (float) Math.pow(1f - u, 1.05f);
            return alpha(discHeat(u, beam), 255 * fade * (.4f + .6f * beam));
        };
        // 1) the far half of the disc (behind the hole) and its fine streaks
        sheet(m, az, el, tilt, 0, (float) Math.PI, 56, DISC_U, discPt, discCl);
        emit(m, .03f, breathe(1f, 1.1f, .08f), null);
        streaks(m, r, az, el, tilt, inner, outer, ratio, true);
        emit(m, .03f, breathe(.4f, 1.5f, .35f), null);

        // 2) the far side of the disc as gravity bends it: a ring hugging the shadow, thick over the top and thin underneath
        float[] ringU = {0f, .03f, .08f, .16f, .3f, .5f, .75f, 1f};
        sheet(m, az, el, tilt, 0, TAU, 120, ringU, (t, u) -> {
            float top = (float) Math.sin(t);
            float reach = .22f + .8f * smooth(-.35f, 1f, top);
            float rad = hole * (1.02f + u * reach * 1.5f);
            return new float[] {rad * (float) Math.cos(t), rad * (float) Math.sin(t)};
        }, (t, u) -> {
            float top = (float) Math.sin(t), beam = beaming(t);
            float fade = (float) Math.pow(1f - u, 1.5f) * (.4f + .6f * smooth(-.5f, 1f, top));
            return alpha(discHeat(u * .4f, beam), 255 * fade * (.5f + .5f * beam));
        });
        float[] arcU = {0f, .08f, .25f, .6f, 1f};     // and a crisp, thin bright arc right on top of that soft halo
        sheet(m, az, el, tilt, 0, TAU, 120, arcU, (t, u) -> {
            float rad = hole * (1.012f + u * (.1f + .22f * smooth(-.35f, 1f, (float) Math.sin(t))));
            return new float[] {rad * (float) Math.cos(t), rad * (float) Math.sin(t)};
        }, (t, u) -> {
            float topFactor = smooth(-.5f, 1f, (float) Math.sin(t)), beam = beaming(t);
            return alpha(discHeat(u * .3f, beam), 255 * (float) Math.pow(1f - u, 1.6f) * (.5f + .5f * beam) * (.5f + .5f * topFactor));
        });
        emit(m, .03f, breathe(2f, 1.2f, .08f), null);

        // 3) the shadow: nothing at all, with a thin photon ring right at its edge
        discBand(m, az, el, hole, hole, 0, 0f, 1f, 0xFF000000, 0xFF000000, 0, TAU, 56);
        sheet(m, az, el, 0, 0, TAU, 96, new float[] {0f, .35f, 1f}, (t, u) -> {
            float rad = hole * (.995f + u * .075f);
            return new float[] {rad * (float) Math.cos(t), rad * (float) Math.sin(t)};
        }, (t, u) -> alpha(mix(0xFFFFFFFF, 0xFFFFE6C0, u), 255 * (1f - u) * (.55f + .45f * beaming(t))));
        emit(m, .03f, null, null);

        // 4) the near half of the disc, crossing in front of the shadow
        sheet(m, az, el, tilt, (float) Math.PI, TAU, 56, DISC_U, discPt, discCl);
        emit(m, .03f, breathe(3f, 1.3f, .08f), null);
        streaks(m, r, az, el, tilt, inner, outer, ratio, false);
        emit(m, .03f, breathe(1.7f, 1.6f, .35f), null);
    }

    /** Thin bright arcs inside one half of the disc: the turbulence you see in the film-style renders. */
    private static void streaks(Mesh m, Random r, float az, float el, float tilt, float inner, float outer, float ratio, boolean far) {
        for (int i = 0; i < 26; i++) {
            float u = .04f + r.nextFloat() * .7f, span = .5f + r.nextFloat() * 1.5f;
            float from = (far ? .08f : (float) Math.PI + .08f) + r.nextFloat() * ((float) Math.PI - .16f - span * .5f);
            float to = Math.min(from + span, (far ? 0f : (float) Math.PI) + (float) Math.PI - .06f);
            float width = .012f + r.nextFloat() * .02f, strength = 90 + r.nextFloat() * 120;
            sheet(m, az, el, tilt, from, to, 12, new float[] {u, u + width}, (t, k) -> {
                float rad = inner + (outer - inner) * k;
                return new float[] {rad * (float) Math.cos(t), rad * ratio * (float) Math.sin(t)};
            }, (t, k) -> {
                float edge = (float) Math.sin(Math.PI * (t - from) / Math.max(1e-3f, to - from));       // arcs taper to nothing at both ends
                return alpha(mix(discHeat(u, beaming(t)), 0xFFFFFFFF, .45f), strength * edge * beaming(t) * (1f - u));
            });
        }
    }

    // ------------------------------------------------------------- Lantern Festival

    /**
     * Tempest: a painterly storm. No lightning and no flat bands -- the whole sky is brushed with long curved strokes
     * that follow a few slow swirls, dark masses underneath, paler streaks on top, with one side of the sky catching
     * more light. Several stroke layers turn at different speeds, so the forms visibly streak past each other.
     */
    private void buildTempest(Mesh m, int primary, int secondary) {
        brushSky(m, primary, secondary, new BrushLook(7331, 6, 70, new int[] {110, 120, 130, 90}, .22f, 1f, 1f, 150, 1.1f, .3f));
    }

    /** Overcast: a high, pale, silver-white and light-grey sky, gentle swirls, a broad bright break. */
    private void buildOvercast(Mesh m, int primary, int secondary) {
        brushSky(m, primary, secondary, new BrushLook(2468, 4, 40, new int[] {80, 90, 100, 70}, .02f, 1.7f, 2.6f, 110, 4.2f, .4f));
    }

    /** Squall: near-black slate with stark white streaks, more and tighter swirls, a narrow hard break of light. */
    private void buildSquall(Mesh m, int primary, int secondary) {
        brushSky(m, primary, secondary, new BrushLook(9137, 7, 70, new int[] {95, 100, 110, 80}, .32f, 1.1f, 1.5f, 140, 2.6f, .22f));
    }

    /**
     * Brooding Grey: a low lid of soft, lumpy grey cloud, darkest overhead, lighter and hazier toward the horizon, with a
     * pale bright band all the way round where the cloud thins out.
     */
    private void buildBrooding(Mesh m, int primary, int secondary) {
        Random r = new Random(5813);
        int dark = mix(secondary, 0xFF000000, .15f), mid = mix(secondary, primary, .35f), light = mix(secondary, primary, .7f);
        horizonGlow(m, 0xFFF4F7FB, 240, .26f, .14f);                      // the pale band where the cloud thins out
        emit(m, 0f, null, null);
        for (int pass = 0; pass < 3; pass++) {                             // big soft masses, then medium lumps, then light tops
            int count = new int[] {120, 260, 160}[pass];
            for (int i = 0; i < count; i++) {
                float az = r.nextFloat() * TAU, el = (float) Math.asin(r.nextFloat()) * 1.02f;   // even over the dome
                if (el < .05f) continue;
                float up = Math.clamp(el / 1.4f, 0f, 1f);                  // 0 at the horizon, 1 overhead
                float size = (new float[] {.32f, .16f, .09f}[pass]) * (.7f + r.nextFloat() * .6f);
                int color = switch (pass) {
                    case 0 -> mix(mid, dark, up * .8f + r.nextFloat() * .2f);
                    case 1 -> mix(mix(light, mid, up), dark, r.nextFloat() * .55f);
                    default -> mix(light, primary, r.nextFloat() * .4f * (1 - up));
                };
                float a = (new float[] {150, 120, 70}[pass]) * (.7f + r.nextFloat() * .3f);
                puff(m, az, Math.min(el, 1.5f), 0, 0, size * 1.5f, size, color, a, r);
            }
            emit(m, .1f + pass * .06f, breathe(pass * 1.7f, .12f, .1f), sway(.015f, .07f + pass * .02f, pass));
        }
    }

    /**
     * Majestic Clouds: a deep blue sky with towering, sunlit cumulus that tower up from the horizon and reach overhead,
     * cream-white where the light hits and blue-grey in shadow, thin cirrus wisps high up, a soft cyan haze on the
     * horizon and slowly twinkling specks of light in the blue.
     */
    private void buildMajestic(Mesh m, int primary, int secondary) {
        Random r = new Random(6060);
        int lit = primary, shade = secondary, cream = 0xFFFFF1CC, haze = 0xFFC8F0FF, steel = 0xFF3E5E80;

        // 1) bright cyan haze along the horizon and the sun's glow
        horizonGlow(m, haze, 150, .45f, .2f);
        float sunAz = .7f;
        puff(m, sunAz, .55f, 0, 0, .9f, .55f, 0xFFFFF6DE, 70, r);
        puff(m, sunAz, .55f, 0, 0, .3f, .22f, 0xFFFFFFF4, 120, r);
        emit(m, .05f, breathe(0f, .2f, .12f), null);

        // 2) thin cirrus wisps high in the blue
        for (int i = 0; i < 26; i++) {
            float az = r.nextFloat() * TAU, el = .45f + r.nextFloat() * .6f;
            float length = .5f + r.nextFloat() * .9f, wave = .02f + r.nextFloat() * .04f, phase = r.nextFloat() * TAU;
            List<float[]> rough = new ArrayList<>();
            for (int k = 0; k <= 6; k++) {
                float t = k / 6f;
                rough.add(new float[] {az + t * length / Math.max(.3f, (float) Math.cos(el)), Math.clamp(el + wave * (float) Math.sin(phase + t * 3.7f), .1f, 1.5f)});
            }
            List<float[]> path = smooth(rough, 4);
            int n = path.size();
            float broad = .012f + r.nextFloat() * .03f, peak = 40 + r.nextFloat() * 55;
            float[] width = new float[n], alphaAt = new float[n];
            for (int k = 0; k < n; k++) {
                float t = k / (float) (n - 1), taper = (float) Math.sin(t * Math.PI);
                width[k] = broad * (.3f + .7f * taper);
                alphaAt[k] = peak * taper;
            }
            softStrip(m, path, width, mix(0xFFFFFFFF, haze, r.nextFloat() * .5f), alphaAt);
        }
        emit(m, .25f, breathe(1f, .18f, .2f), sway(.02f, .1f, 0f));

        // 3) high soft cloud banks so the top of the sky is not empty
        for (int i = 0; i < 9; i++) {
            float az = r.nextFloat() * TAU, el = .95f + r.nextFloat() * .5f, size = .16f + r.nextFloat() * .2f;
            puff(m, az, Math.min(el, 1.48f), 0, 0, size * 1.7f, size, mix(cream, 0xFFFFFFFF, r.nextFloat() * .5f), 60 + r.nextFloat() * 50, r);
        }
        emit(m, .12f, breathe(.5f, .14f, .15f), null);

        // 4) towering cumulus: far (low, smaller) and near (huge, reaching high), lit cream on top, blue-grey underneath
        int[] towers = {6, 5};
        float[] towerSpin = {.08f, .16f};
        for (int layer = 0; layer < 2; layer++) {
            float near = layer;
            for (int i = 0; i < towers[layer]; i++) {
                float az = (i + r.nextFloat() * .7f) * TAU / towers[layer];
                float el = .05f + r.nextFloat() * (.18f + .2f * near);
                float size = (.6f + near * .55f) * (.8f + r.nextFloat() * .5f);
                tower(m, r, az, el, size, mix(cream, 0xFFFFFFFF, .25f), steel, 190 + near * 60);
                if (near > 0 && r.nextFloat() < .6f) tower(m, r, az + .12f, el + size * .45f, size * .7f, 0xFFFFFFFF, mix(steel, shade, .5f), 210);   // a second storey
            }
            emit(m, towerSpin[layer], breathe(layer * 1.3f, .12f, .1f), sway(.02f + layer * .01f, .08f + layer * .03f, layer * 2f));
        }

        // 5) a few twinkling clusters of light specks in the blue
        for (int c = 0; c < 6; c++) {
            float az = r.nextFloat() * TAU, el = .45f + r.nextFloat() * .7f;
            for (int i = 0; i < 26; i++) {
                float da = (float) (r.nextGaussian() * .05f), de = (float) (r.nextGaussian() * .04f);
                orb(m, az + da, Math.min(1.5f, el + de), .003f + r.nextFloat() * .005f, mix(haze, 0xFFFFFFFF, r.nextFloat()), 120 + r.nextFloat() * 120, .1f);
            }
        }
        for (int i = 0; i < 90; i++) {
            orb(m, r.nextFloat() * TAU, .3f + r.nextFloat() * 1.15f, .002f + r.nextFloat() * .003f, 0xFFE8FBFF, 80 + r.nextFloat() * 100, .1f);
        }
        emit(m, .02f, breathe(2f, 1.1f, .6f), null);
    }

    /** The knobs that make the painterly storm sky into different skies (the swirl count, stroke counts, light position ...). */
    private record BrushLook(long seed, int eyes, int masses, int[] strokes, float shadowChance, float peak, float lightWeight,
                             int mottle, float lightAz, float lightEl) {}

    private void brushSky(Mesh m, int primary, int secondary, BrushLook look) {
        Random r = new Random(look.seed());
        int black = mix(secondary, 0xFF000000, .35f), dark = secondary, slate = mix(secondary, primary, .28f);
        int grey = mix(secondary, primary, .62f), pale = mix(primary, 0xFFFFFFFF, .18f);
        // the swirls every stroke bends around: azimuth, elevation, reach, turning direction and strength
        float[][] eyes = new float[look.eyes()][];
        for (int i = 0; i < eyes.length; i++) {
            eyes[i] = new float[] {i * TAU / eyes.length + r.nextFloat() * .7f, .22f + r.nextFloat() * .85f,
                    .42f + r.nextFloat() * .38f, (r.nextBoolean() ? 1f : -1f) * (.9f + r.nextFloat() * .9f)};
        }
        float lightAz = look.lightAz(), lightEl = look.lightEl();      // the side of the sky the light breaks through on

        // 1) heavy masses: big soft blobs that give the strokes something dark to sit on
        for (int i = 0; i < look.masses(); i++) {
            float az = r.nextFloat() * TAU, el = -.25f + r.nextFloat() * 1.75f, size = .34f + r.nextFloat() * .42f;
            puff(m, az, Math.min(el, 1.5f), 0, 0, size * 1.7f, size * .8f, mix(black, slate, r.nextFloat() * .7f), 150 + r.nextFloat() * 70, r);
        }
        emit(m, .22f, null, null);

        // 2) brush strokes in four layers, back (broad, dark, slow) to front (thin, pale, fast)
        float[] layerSpin = {.35f, -.28f, .62f, .95f};
        int[] layerCount = look.strokes();
        for (int layer = 0; layer < 4; layer++) {
            float depth = layer / 3f;
            for (int s = 0; s < layerCount[layer]; s++) {
                float az = r.nextFloat() * TAU, el = -.08f + r.nextFloat() * 1.28f;
                int steps = 7 + r.nextInt(7);
                float stride = .05f + r.nextFloat() * .05f;
                float heading = (r.nextFloat() - .5f) * .5f;          // mostly sideways, like wind
                List<float[]> rough = new ArrayList<>();
                for (int k = 0; k <= steps; k++) {
                    rough.add(new float[] {az, el});
                    float fx = (float) Math.cos(heading), fy = (float) Math.sin(heading) * .45f;
                    for (float[] eye : eyes) {                       // each swirl pushes the stroke around itself
                        float cosEl = Math.max(.25f, (float) Math.cos(el));
                        float dx = (float) Math.atan2(Math.sin(az - eye[0]), Math.cos(az - eye[0])) * cosEl, dy = el - eye[1];
                        float d2 = dx * dx + dy * dy, pull = eye[3] * (float) Math.exp(-d2 / (eye[2] * eye[2]));
                        float d = (float) Math.sqrt(d2) + .08f;
                        fx += -dy / d * pull;
                        fy += dx / d * pull;
                    }
                    float len = (float) Math.hypot(fx, fy) + 1e-4f;
                    az += fx / len * stride / Math.max(.3f, (float) Math.cos(el));
                    el = Math.clamp(el + fy / len * stride, -.12f, 1.3f);
                }
                // a stroke caught in the middle of a swirl just spins on the spot and would draw as a spiky knot: drop it
                float[] first = rough.getFirst(), last = rough.getLast();
                float travelled = (float) Math.hypot((last[0] - first[0]) * Math.cos(first[1]), last[1] - first[1]);
                if (travelled < stride * steps * .45f) continue;
                List<float[]> path = smooth(rough, 3);
                int n = path.size();
                float broad = (.11f - .07f * depth) * (.6f + r.nextFloat() * .9f);
                // how much light this stroke catches: more toward the bright side and in the front layers
                float towardLight = (float) Math.exp(-Math.pow(Math.atan2(Math.sin(az - lightAz), Math.cos(az - lightAz)), 2) / .9f
                        - Math.pow(el - lightEl, 2) / .5f);
                float tone = Math.clamp(r.nextFloat() * (.25f + .45f * depth) + towardLight * (.35f + .4f * depth) * look.lightWeight(), 0f, 1f);
                int color = tone < .5f ? mix(dark, grey, tone * 2f) : mix(grey, pale, (tone - .5f) * 2f);
                if (r.nextFloat() < look.shadowChance() - .1f * depth) color = mix(black, dark, r.nextFloat());      // deep shadow strokes
                float peak = ((120f - 40f * depth) * (.55f + r.nextFloat() * .6f) + towardLight * 50f) * look.peak();
                float[] width = new float[n], alphaAt = new float[n];
                for (int k = 0; k < n; k++) {
                    float t = k / (float) (n - 1), taper = (float) Math.sin(t * Math.PI);
                    width[k] = broad * (.35f + .65f * taper);
                    alphaAt[k] = peak * taper * taper;
                }
                softStrip(m, path, width, color, alphaAt);
            }
            // mottling: small soft dabs travelling with this layer, so the strokes read as cloud and not as silk
            for (int i = 0; i < look.mottle(); i++) {
                float az = r.nextFloat() * TAU, el = -.05f + r.nextFloat() * 1.3f, size = .05f + r.nextFloat() * .11f;
                float towardLight = (float) Math.exp(-Math.pow(Math.atan2(Math.sin(az - lightAz), Math.cos(az - lightAz)), 2) / .9f - Math.pow(el - lightEl, 2) / .5f);
                int dab = r.nextFloat() < .55f ? mix(black, slate, r.nextFloat()) : mix(slate, pale, r.nextFloat() * (.35f + .65f * towardLight));
                puff(m, az, el, 0, 0, size * (1.4f + r.nextFloat()), size, dab, 34 + r.nextFloat() * 50, r);
            }
            emit(m, layerSpin[layer], breathe(layer * 1.7f, .12f + .05f * layer, .22f), sway(.02f + .015f * layer, .07f + .03f * layer, layer * 2.1f));
        }

        // 3) the zenith, where the stroke coordinates pinch: closed with slow dark cloud instead
        for (int i = 0; i < 26; i++) {
            float az = r.nextFloat() * TAU, el = 1.18f + r.nextFloat() * .38f, size = .2f + r.nextFloat() * .26f;
            puff(m, az, Math.min(el, 1.55f), 0, 0, size * 1.5f, size, mix(black, grey, r.nextFloat() * .55f), 120 + r.nextFloat() * 60, r);
        }
        emit(m, .5f, breathe(.4f, .1f, .2f), null);

        // 4) the break in the cloud: a soft pale glow low on the bright side, and haze along the whole horizon
        puff(m, lightAz, lightEl, 0, 0, .95f, .42f, pale, 62, r);
        puff(m, lightAz + .25f, lightEl - .08f, 0, 0, .5f, .2f, 0xFFDADDE4, 40, r);
        emit(m, .22f, breathe(0f, .18f, .3f), null);
        horizonGlow(m, mix(slate, grey, .4f), 120, .16f, .1f);
        emit(m, 0f, null, null);
    }

    /** One cauliflower cumulus tower: a shaded base, a domed mass, many small bumps lit from the upper left, dark crevices, bright crown bumps. */
    private static void tower(Mesh m, Random r, float az, float el, float s, int lit, int shade, float a) {
        for (int i = 0; i < 5; i++) {                                  // the flat, shaded underside
            float x = (r.nextFloat() * 2 - 1) * .5f * s;
            puff(m, az, el, x, s * .02f, s * (.28f + r.nextFloat() * .2f), s * .1f, mix(shade, lit, .1f), a * .8f, r);
        }
        for (int i = 0; i < 12; i++) {                                 // the mass everything else sits on
            float x = (r.nextFloat() * 2 - 1) * .5f * s, u = x / (.6f * s);
            float edge = s * (.1f + .5f * (1 - u * u)), y = edge * (.25f + .5f * r.nextFloat()), t = y / edge;
            float size = s * (.12f + .08f * r.nextFloat());
            puff(m, az, el, x, y, size * 1.5f, size, mix(shade, lit, .25f + t * .35f), a * .95f, r);
        }
        for (int i = 0; i < 52; i++) {                                 // medium bumps filling the dome: lighter toward the top and the left
            float x = (r.nextFloat() * 2 - 1) * .6f * s, u = x / (.6f * s);
            float edge = s * (.12f + .62f * (1 - u * u) * (.8f + .2f * r.nextFloat()));
            float y = edge * (.2f + .8f * r.nextFloat()), t = y / edge;
            float size = s * (.085f + .07f * r.nextFloat()) * (1.1f - .35f * t);
            float light = Math.clamp(.15f + .6f * t - .25f * u, 0f, 1f);
            int color = light > .7f ? mix(lit, 0xFFFFFFFF, (light - .7f) / .3f * .8f) : mix(shade, lit, light / .7f);
            puff(m, az, el, x, y, size * 1.2f, size, color, a * (.6f + .4f * t), r);
        }
        for (int i = 0; i < 22; i++) {                                 // crisp bright bumps along and just under the crown
            float x = (r.nextFloat() * 2 - 1) * .5f * s, u = x / (.6f * s);
            float y = s * (.12f + .62f * (1 - u * u)) * (.74f + .26f * r.nextFloat());
            float size = s * (.03f + .05f * r.nextFloat());
            puff(m, az, el, x, y, size * 1.3f, size, mix(lit, 0xFFFFFFFF, .55f + .25f * r.nextFloat()), a * .8f, r);
        }
    }

    /**
     * Ribbon Sky: a lavender-to-magenta sky. Pink rays fan out of one point on the horizon, long soft ribbons streak
     * across the sky, and cumulus towers with white tops sit on three layers that drift past each other at different
     * speeds. A deeper magenta haze arches below the horizon.
     */
    private void buildRibbonSky(Mesh m, int primary, int secondary) {
        Random r = new Random(4242);
        int lit = primary, shade = secondary, pink = 0xFFFF8CCB, lilac = 0xFFC9A6F0, violet = 0xFF9A78E0;
        int magenta = mix(secondary, 0xFFD04FB0, .4f), blush = 0xFFFFD6EE;
        float focusAz = 1.2f;

        // 1) a pink glow all along the horizon
        horizonGlow(m, pink, 120, .6f, .3f);
        emit(m, .8f, breathe(0f, .3f, .2f), null);
        puff(m, focusAz, .1f, 0, 0, 1.4f, .5f, pink, 120, r);          // brightest right at the focus
        puff(m, focusAz, .14f, 0, 0, .6f, .24f, blush, 110, r);
        emit(m, 0f, breathe(.8f, .28f, .25f), null);

        // 2) rays fanning out of the focus (two sets, shimmering out of step)
        for (int set = 0; set < 2; set++) {
            for (int i = 0; i < 14; i++) {
                float a = focusAz + (i * 2 + set - 13.5f) * .17f + (r.nextFloat() - .5f) * .05f, w = .03f + r.nextFloat() * .05f;
                beam(m, a, 1.3f, .02f, w * .5f, w * 3.2f, (a - focusAz) * .25f, i % 3 == 0 ? blush : pink, 0, 36 + r.nextFloat() * 34);
                beam(m, a, .02f, -.2f, w * 3.2f, w * 3.6f, (a - focusAz) * .08f, pink, 36, 0);
            }
            emit(m, 0f, breathe(set * 2.1f, .33f + set * .12f, .5f), sway(.012f, .2f, set));
        }

        // 3) long soft ribbons streaking across the sky
        float[] ribbonSpin = {.4f, -.3f, .6f};
        for (int layer = 0; layer < 3; layer++) {
            for (int s = 0; s < 15; s++) {
                float az = r.nextFloat() * TAU, el = .02f + r.nextFloat() * 1.0f;
                float length = .7f + r.nextFloat() * 1.0f, wave = .03f + r.nextFloat() * .06f, phase = r.nextFloat() * TAU;
                List<float[]> rough = new ArrayList<>();
                for (int k = 0; k <= 7; k++) {
                    float t = k / 7f;
                    rough.add(new float[] {az + t * length / Math.max(.4f, (float) Math.cos(el)),
                            Math.clamp(el + wave * (float) Math.sin(phase + t * 4.2f), -.05f, 1.35f)});
                }
                List<float[]> path = smooth(rough, 4);
                int n = path.size();
                float broad = .035f + r.nextFloat() * .06f, peak = 60 + r.nextFloat() * 60;
                int color = switch (r.nextInt(4)) { case 0 -> blush; case 1 -> lilac; case 2 -> pink; default -> mix(lilac, lit, .5f); };
                float[] width = new float[n], alphaAt = new float[n];
                for (int k = 0; k < n; k++) {
                    float t = k / (float) (n - 1), taper = (float) Math.sin(t * Math.PI);
                    width[k] = broad * (.3f + .7f * taper);
                    alphaAt[k] = peak * taper * taper;
                }
                softStrip(m, path, width, color, alphaAt);
            }
            emit(m, ribbonSpin[layer], breathe(layer * 1.9f, .22f + layer * .07f, .3f), sway(.03f, .13f + layer * .05f, layer * 2.4f));
        }

        // 4) violet cloud wash high up, so the top of the sky is soft rather than flat
        for (int i = 0; i < 26; i++) {
            float az = r.nextFloat() * TAU, el = .7f + r.nextFloat() * .8f, size = .22f + r.nextFloat() * .3f;
            puff(m, az, Math.min(el, 1.5f), 0, 0, size * 1.6f, size, mix(violet, lilac, r.nextFloat()), 70 + r.nextFloat() * 50, r);
        }
        emit(m, .15f, breathe(.6f, .16f, .25f), null);

        // 5) cumulus towers, far (low, small, slow) to near (big, brighter, faster)
        int[] towers = {7, 6, 4};
        float[] towerSpin = {.1f, .2f, .32f};
        for (int layer = 0; layer < 3; layer++) {
            float near = layer / 2f;
            for (int i = 0; i < towers[layer]; i++) {
                float az = (i + r.nextFloat() * .8f) * TAU / towers[layer];
                float el = .1f + r.nextFloat() * (.28f + .22f * near) + near * .06f;
                float s = (.5f + near * .22f) * (.8f + r.nextFloat() * .5f);
                tower(m, r, az, el, s, mix(lit, lilac, .35f - near * .25f), mix(shade, violet, .45f - near * .3f), 150 + near * 80);
            }
            emit(m, towerSpin[layer], breathe(layer * 1.5f, .14f, .12f), sway(.025f + layer * .012f, .09f + layer * .03f, layer * 1.7f));
        }

        // 6) deep magenta haze arching along and below the horizon
        for (int i = 0; i < 44; i++) {
            float az = r.nextFloat() * TAU, el = -.04f + r.nextFloat() * .16f, length = .5f + r.nextFloat() * .5f, thick = .04f + r.nextFloat() * .07f;
            puff(m, az, el, 0, 0, length, thick, mix(magenta, violet, r.nextFloat() * .6f), 120 + r.nextFloat() * 60, r);
        }
        emit(m, .18f, breathe(.3f, .2f, .2f), null);
        for (int i = 0; i < 56; i++) {
            float az = r.nextFloat() * TAU, el = -.15f - r.nextFloat() * .95f, length = .7f + r.nextFloat() * .7f, thick = .14f + r.nextFloat() * .2f;
            puff(m, az, el, 0, 0, length, thick, mix(magenta, mix(shade, violet, .5f), r.nextFloat()), 110 + r.nextFloat() * 70, r);
        }
        emit(m, .12f, breathe(1.1f, .18f, .2f), sway(.02f, .1f, 0f));
        scatterStars(m, r, 0xFFFFFFFF, 1, 90, .02f);
        emit(m, 1f, breathe(0f, .8f, .5f), null);
    }

    private void buildLanterns(Mesh m, int primary) {
        Random r = new Random(815);
        horizonGlow(m, 0xFFFF8A3D, 120, .4f, .15f);
        emit(m, 1f, breathe(0f, .4f, .15f), null);
        wisps(m, r, 14, new int[] {0xFF5A3A7A, 0xFF7A3A5A, 0xFF3A3F8A}, .35f, .75f, 10, 26);
        emit(m, .12f, breathe(1f, .25f, .2f), null);
        scatterStars(m, r, 0xFFFFFFFF, 3, 420, .08f);
        int[] paper = {primary, 0xFFFFC46B, 0xFFFF8F4D, 0xFFFFD98A};
        float[] rho = {80f, 56f, 34f}, size = {.42f, .75f, 1.25f}, speed = {1.6f, 2.5f, 3.6f};
        int[] count = {230, 120, 46};
        for (int layer = 0; layer < 3; layer++) {
            final float s = size[layer];
            fall(m, r, count[layer], rho[layer], speed[layer], .04f + layer * .02f, breathe(layer * 1.9f, 1.4f + layer * .5f, .16f),
                    sway(.05f + layer * .02f, .3f + layer * .1f, layer * 2f),
                    (mm, rr, az, y, rh) -> {
                        int c = paper[rr.nextInt(4)];
                        float k = s * (.75f + rr.nextFloat() * .5f);
                        speck(mm, az, y, rh, k * 2.6f, k * 2.9f, c, 46, 0f);                 // the glow around it
                        speck(mm, az, y, rh, k * .62f, k * .85f, mix(c, 0xFFFFF2C8, .35f), 255, .7f);   // the paper lantern
                        speck(mm, az, y - k * .55f, rh, k * .28f, k * .22f, 0xFFFFFFE0, 255, .4f);        // the flame at its base
                    });
        }
    }
    // ---------------------------------------------------------------------------------------------
    // Building blocks for the moon, sun and comet skies. All pure CPU, used only by the build methods below.
    // ---------------------------------------------------------------------------------------------

    /** A filled disc (fan of quads) centred at tangent-plane offset (ox, oy) from (az, el). Odd segment counts are rounded up. */
    private static void disc(Mesh m, float az, float el, float ox, float oy, float radius, int centre, int edge, int segments) {
        int n = Math.max(4, segments + (segments & 1));

        for (int q = 0; q < n / 2; q++) {
            m.tp(az, el, ox, oy, centre);

            for (int s = 0; s < 3; s++) {
                double ang = (2 * q + s) % n * (Math.PI * 2) / n;
                m.tp(az, el, ox + (float)Math.cos(ang) * radius, oy + (float)Math.sin(ang) * radius, edge);
            }
        }
    }

    /** An annulus around (az, el) from radius r0 (colour inner) to r1 (colour outer). */
    private static void ring(Mesh m, float az, float el, float r0, float r1, int inner, int outer, int segments) {
        for (int j = 0; j < segments; j++) {
            double t0 = j * (Math.PI * 2) / segments;
            double t1 = (j + 1) * (Math.PI * 2) / segments;
            float c0 = (float)Math.cos(t0);
            float s0 = (float)Math.sin(t0);
            float c1 = (float)Math.cos(t1);
            float s1 = (float)Math.sin(t1);
            m.tp(az, el, r0 * c0, r0 * s0, inner);
            m.tp(az, el, r0 * c1, r0 * s1, inner);
            m.tp(az, el, r1 * c1, r1 * s1, outer);
            m.tp(az, el, r1 * c0, r1 * s0, outer);
        }
    }

    /**
     * A smooth radial glow: concentric bands between radii[i] and radii[i + 1], fading from alphas[i] to alphas[i + 1].
     * A first radius of 0 makes the innermost band a filled disc.
     */
    private static void glow(Mesh m, float az, float el, int color, float[] radii, float[] alphas, int segments) {
        for (int i = 0; i + 1 < radii.length; i++) {
            int inner = alpha(color, alphas[i]);
            int outer = alpha(color, alphas[i + 1]);
            if (radii[i] <= 0.0F) {
                disc(m, az, el, 0.0F, 0.0F, radii[i + 1], inner, outer, segments);
            } else {
                ring(m, az, el, radii[i], radii[i + 1], inner, outer, segments);
            }
        }
    }

    /** An opaque full moon: limb-darkened disc, soft maria, small craters, one bright ray crater and an anti-aliased rim. */
    private static void moon(Mesh m, Random r, float az, float el, float radius, int lit, int limb, int mare) {
        disc(m, az, el, 0.0F, 0.0F, radius, alpha(lit, 255.0F), alpha(limb, 255.0F), 40);
        float[][] maria = new float[][]{{-0.32F, 0.28F, 0.3F}, {0.16F, 0.38F, 0.22F}, {0.3F, -0.04F, 0.26F}, {-0.1F, -0.3F, 0.2F}, {-0.44F, -0.1F, 0.15F}};

        for (float[] p : maria) {
            puff(m, az, el, p[0] * radius, p[1] * radius, p[2] * radius * 1.25F, p[2] * radius, mare, 70.0F + r.nextFloat() * 35.0F, r);
        }

        for (int i = 0; i < 9; i++) {
            float ang = r.nextFloat() * (float) (Math.PI * 2);
            float d = (float)Math.sqrt(r.nextFloat()) * 0.7F * radius;
            float size = radius * (0.04F + r.nextFloat() * 0.07F);
            disc(m, az, el, (float)Math.cos(ang) * d, (float)Math.sin(ang) * d, size, alpha(mare, 80.0F), alpha(mare, 25.0F), 10);
        }

        disc(m, az, el, -0.06F * radius, -0.56F * radius, radius * 0.04F, alpha(lighten(lit, 0.6F), 210.0F), alpha(lit, 0.0F), 8);
        ring(m, az, el, radius, radius * 1.07F, alpha(limb, 255.0F), alpha(limb, 0.0F), 40);
    }

    /**
     * scatterStars with a configurable tint mix and spin, and stars fading out within {@code fade} radians of (avoidAz, avoidEl)
     * (fully gone inside {@code clear}). Emits one twinkling layer per group.
     */
    private void starsAround(
        Mesh m,
        Random r,
        int tint,
        float tintMix,
        int groups,
        int perGroup,
        float brightChance,
        float spin,
        float avoidAz,
        float avoidEl,
        float clear,
        float fade
    ) {
        float cx = (float)(Math.cos(avoidEl) * Math.cos(avoidAz));
        float cy = (float)Math.sin(avoidEl);
        float cz = (float)(Math.cos(avoidEl) * Math.sin(avoidAz));

        for (int group = 0; group < groups; group++) {
            for (int i = 0; i < perGroup; i++) {
                float el = (float)Math.asin(-0.4 + r.nextFloat() * 1.4);
                float az = r.nextFloat() * (float) (Math.PI * 2);
                boolean bright = r.nextFloat() < brightChance;
                int c = mix(tint, STAR_TINTS[r.nextInt(STAR_TINTS.length)], tintMix);
                float size = bright ? 0.0052F + r.nextFloat() * 0.0042F : 0.0022F + r.nextFloat() * 0.0026F;
                float base = bright ? 255.0F : 150 + r.nextInt(100);
                float dot = (float)(Math.cos(el) * Math.cos(az)) * cx + (float)Math.sin(el) * cy + (float)(Math.cos(el) * Math.sin(az)) * cz;
                float k = smooth(clear, fade, (float)Math.acos(Math.clamp(dot, -1.0F, 1.0F)));
                if (!(k < 0.03F)) {
                    glint(m, az, el, size, c, base * k, 0.28F);
                    if (bright) {
                        glint(m, az, el, size * 4.2F, c, 52.0F * k, 0.0F);
                        glint(m, az, el, size * 9.0F, c, 22.0F * k, 0.0F);
                    }
                }
                if (i == perGroup / 3 || i == perGroup * 2 / 3) this.emit(m, spin, twinkle(group, i * 3 / perGroup), null);
            }

            this.emit(m, spin, twinkle(group, 2), null);
        }
    }

    /** Thin feathered cirrus streaks (as in buildMajestic). Does not emit. */
    private static void cirrus(
        Mesh m,
        Random r,
        int count,
        float elMin,
        float elMax,
        float lenMin,
        float lenMax,
        float broadMin,
        float broadMax,
        float peakMin,
        float peakMax,
        int c0,
        int c1
    ) {
        for (int i = 0; i < count; i++) {
            float az = r.nextFloat() * (float) (Math.PI * 2);
            float el = between(r, elMin, elMax);
            float length = between(r, lenMin, lenMax);
            float wave = 0.02F + r.nextFloat() * 0.04F;
            float phase = r.nextFloat() * (float) (Math.PI * 2);
            List<float[]> rough = new ArrayList<>();

            for (int k = 0; k <= 6; k++) {
                float t = k / 6.0F;
                rough.add(
                    new float[]{az + t * length / Math.max(0.3F, (float)Math.cos(el)), Math.clamp(el + wave * (float)Math.sin(phase + t * 3.7F), 0.04F, 1.5F)}
                );
            }

            List<float[]> path = smooth(rough, 4);
            int n = path.size();
            float broad = between(r, broadMin, broadMax);
            float peak = between(r, peakMin, peakMax);
            float[] width = new float[n];
            float[] alphaAt = new float[n];

            for (int k = 0; k < n; k++) {
                float t = (float)k / (n - 1);
                float taper = (float)Math.sin(t * Math.PI);
                width[k] = broad * (0.3F + 0.7F * taper);
                alphaAt[k] = peak * taper;
            }

            softStrip(m, path, width, mix(c0, c1, r.nextFloat()), alphaAt);
        }
    }

    /**
     * The (az, el) of the point at tangent-plane offset (dx, dy) from (az, el), using the same basis as Mesh.tp.
     * The azimuth is unwrapped to stay within PI of {@code az}, so paths built from it never jump across the seam.
     */
    private static float[] skyPoint(float az, float el, float dx, float dy) {
        float ce = (float)Math.cos(el);
        float se = (float)Math.sin(el);
        float ca = (float)Math.cos(az);
        float sa = (float)Math.sin(az);
        float x = ce * ca - dx * sa - dy * se * ca;
        float y = se + dy * ce;
        float z = ce * sa + dx * ca - dy * se * sa;
        float len = (float)Math.sqrt(x * x + y * y + z * z);
        float a = (float)Math.atan2(z, x);
        float unwrapped = az + (float)Math.atan2(Math.sin(a - az), Math.cos(a - az));
        return new float[]{unwrapped, (float)Math.asin(Math.clamp(y / Math.max(len, 1.0E-6F), -1.0F, 1.0F))};
    }

    private static float[] scaled(float[] values, float k) {
        float[] out = new float[values.length];

        for (int i = 0; i < values.length; i++) {
            out[i] = values[i] * k;
        }

        return out;
    }

    /** A Milky-Way-like band of haze and micro stars around the great circle with normal (nx, ny, nz). Does not emit. */
    private static void starBand(Mesh m, Random r, float nx, float ny, float nz, int haze, int micro, int tint) {
        float nl = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= nl;
        ny /= nl;
        nz /= nl;
        float ux = -nz;
        float uz = nx;
        float ul = (float)Math.sqrt(ux * ux + uz * uz);
        ux /= ul;
        uz /= ul;
        float vx = ny * uz;
        float vy = nz * ux - nx * uz;
        float vz = -ny * ux;

        for (int i = 0; i < haze + micro; i++) {
            boolean cloud = i < haze;
            float phi = r.nextFloat() * (float) (Math.PI * 2);
            float spread = (float)r.nextGaussian() * (cloud ? 0.13F : 0.11F);
            float x = (float)Math.cos(phi) * ux + (float)Math.sin(phi) * vx + spread * nx;
            float y = (float)Math.sin(phi) * vy + spread * ny;
            float z = (float)Math.cos(phi) * uz + (float)Math.sin(phi) * vz + spread * nz;
            float el = (float)Math.asin(Math.clamp(y / (float)Math.sqrt(x * x + y * y + z * z), -1.0F, 1.0F));
            float az = (float)Math.atan2(z, x);
            if (cloud) {
                glint(m, az, el, 0.15F + r.nextFloat() * 0.16F, mix(tint, -6442753, 0.55F), 14 + r.nextInt(16), 0.0F);
            } else {
                glint(m, az, el, 0.0017F + r.nextFloat() * 0.0016F, STAR_TINTS[r.nextInt(2)], 70 + r.nextInt(120), 0.2F);
            }
        }
    }

    /** The lightning flash envelope used by buildStorm: a double strike then a fading afterglow, once per period. */
    private static Curve flash(double period, double offset) {
        return lightning(t -> {
            double tt = (t + offset) % period;
            if (tt < 0.07) {
                return 1.0F;
            } else if (tt < 0.13) {
                return 0.15F;
            } else if (tt < 0.22) {
                return 0.95F;
            } else {
                return tt < 0.42 ? (float)(0.55 * (1.0 - (tt - 0.22) / 0.2)) : 0.0F;
            }
        });
    }

    // ---------------------------------------------------------------------------------------------
    // New skies.
    // ---------------------------------------------------------------------------------------------

    private void buildMoonlit(Mesh m, int primary, int secondary) {
        Random r = new Random(2501L);
        float moonAz = 0.95F;
        float moonEl = 0.6F;
        float moonR = 0.095F;
        int navy = 0xFF1B2C55;
        horizonGlow(m, mix(secondary, navy, 0.45F), 85.0F, 0.42F, 0.12F);
        this.emit(m, 0.0F, breathe(0.0F, 0.22F, 0.1F), null);
        this.wisps(m, r, 12, new int[]{0xFF22355F, 0xFF2B3F6E, mix(secondary, navy, 0.6F)}, 0.4F, 0.85F, 10.0F, 24.0F);
        this.emit(m, 0.15F, breathe(1.0F, 0.18F, 0.18F), null);
        this.starsAround(m, r, primary, 0.65F, 3, 380, 0.07F, 1.0F, moonAz, moonEl, 0.16F, 0.75F);
        int halo = mix(primary, secondary, 0.4F);
        glow(
            m,
            moonAz,
            moonEl,
            halo,
            new float[]{moonR * 0.9F, moonR * 1.5F, moonR * 2.4F, moonR * 4.0F, moonR * 6.5F, moonR * 10.0F},
            new float[]{120.0F, 62.0F, 30.0F, 14.0F, 6.0F, 0.0F},
            40
        );
        ring(m, moonAz, moonEl, 0.36F, 0.39F, alpha(halo, 0.0F), alpha(halo, 16.0F), 48);
        ring(m, moonAz, moonEl, 0.39F, 0.43F, alpha(halo, 16.0F), alpha(halo, 0.0F), 48);
        this.emit(m, 1.0F, breathe(0.5F, 0.35F, 0.12F), null);
        moon(m, r, moonAz, moonEl, moonR, lighten(primary, 0.3F), mix(primary, secondary, 0.3F), mix(primary, 0xFF4A5672, 0.62F));
        this.emit(m, 1.0F, null, null);
        cirrus(m, r, 16, 0.2F, 0.9F, 0.5F, 1.1F, 0.01F, 0.03F, 22.0F, 50.0F, mix(primary, secondary, 0.5F), primary);
        this.emit(m, 0.6F, breathe(1.0F, 0.15F, 0.2F), sway(0.02F, 0.08F, 0.0F));
        int body = mix(secondary, 0xFF0C1430, 0.72F);
        int edge = mix(secondary, primary, 0.5F);
        float[] rows = new float[]{0.05F, 0.12F, 0.21F};

        for (int row = 0; row < rows.length; row++) {
            int count = 14 - row * 3;

            for (int i = 0; i < count; i++) {
                float az = (i + r.nextFloat() * 0.8F) * (float) (Math.PI * 2) / count;
                float el = rows[row] + (r.nextFloat() - 0.5F) * 0.04F;
                float length = (0.35F + r.nextFloat() * 0.4F) * (1.0F + row * 0.15F);
                float thick = 0.02F + r.nextFloat() * 0.025F;
                puff(m, az, el, 0.0F, 0.0F, length, thick * 1.5F, body, 150.0F - row * 25.0F, r);
                puff(m, az, el, length * 0.05F, thick * 0.7F, length * 0.8F, thick * 0.6F, edge, 45.0F - row * 8.0F, r);
            }

            this.emit(m, 0.25F + row * 0.08F, breathe(row * 1.3F, 0.2F, 0.12F), sway(0.012F, 0.06F, row));
        }
    }

    private void buildBloodMoon(Mesh m, int primary, int secondary) {
        Random r = new Random(6613L);
        float moonAz = 0.75F;
        float moonEl = 0.42F;
        float moonR = 0.12F;
        horizonGlow(m, secondary, 150.0F, 0.38F, 0.15F);
        horizonGlow(m, mix(primary, 0xFFFF8A3A, 0.3F), 60.0F, 0.1F, 0.0F);
        this.emit(m, 0.0F, breathe(0.0F, 0.3F, 0.15F), null);
        this.wisps(m, r, 10, new int[]{0xFF3A0A10, 0xFF2A060C, mix(secondary, -16777216, 0.4F)}, 0.4F, 0.9F, 14.0F, 30.0F);
        this.emit(m, 0.15F, breathe(1.0F, 0.2F, 0.2F), null);
        this.starsAround(m, r, mix(primary, 0xFFFFD6C8, 0.6F), 0.3F, 2, 240, 0.04F, 1.0F, moonAz, moonEl, 0.22F, 0.9F);
        int haze = mix(primary, secondary, 0.55F);
        glow(
            m,
            moonAz,
            moonEl,
            haze,
            new float[]{moonR * 0.9F, moonR * 1.3F, moonR * 2.0F, moonR * 3.2F, moonR * 5.0F, moonR * 8.0F},
            new float[]{170.0F, 100.0F, 48.0F, 22.0F, 9.0F, 0.0F},
            40
        );
        this.emit(m, 1.0F, breathe(0.3F, 0.4F, 0.18F), null);
        moon(m, r, moonAz, moonEl, moonR, mix(primary, 0xFFFFB48A, 0.3F), mix(primary, secondary, 0.55F), mix(primary, 0xFF1A0204, 0.55F));
        this.emit(m, 1.0F, null, null);
        // Near-black cloud wisps: they only read as silhouettes against the moon glow and the horizon haze.
        int dark = mix(secondary, -16777216, 0.92F);
        int underglow = mix(secondary, primary, 0.25F);

        for (int i = 0; i < 9; i++) {
            boolean crossing = i == 0;
            float az = crossing ? moonAz - 0.32F : r.nextFloat() * (float) (Math.PI * 2);
            float el = crossing ? moonEl - moonR * 0.55F : between(r, 0.05F, 0.4F);
            float length = crossing ? 0.42F : between(r, 0.3F, 0.65F);
            float thick = crossing ? 0.016F : between(r, 0.02F, 0.04F);
            puff(m, az, el, 0.0F, -thick * 0.6F, length, thick * 1.3F, underglow, 50.0F, r);
            puff(m, az, el, 0.0F, 0.0F, length * 0.9F, thick, dark, between(r, 170.0F, 215.0F), r);

            for (int k = 0; k < 3; k++) {
                puff(m, az, el, between(r, -0.5F, 0.5F) * length, between(r, -0.4F, 0.9F) * thick, length * 0.3F, thick * 0.75F, dark, 150.0F, r);
            }
        }

        this.emit(m, 0.6F, null, sway(0.05F, 0.05F, 0.0F));
    }

    private void buildPastelDawn(Mesh m, int primary, int secondary) {
        Random r = new Random(7272L);
        float sunAz = 0.55F;
        int peach = primary;
        int rose = 0xFFFFB6CB;
        int lilac = secondary;
        int cream = 0xFFFFF3E2;
        horizonGlow(m, peach, 140.0F, 0.45F, 0.12F);
        horizonGlow(m, rose, 45.0F, 0.85F, 0.0F);
        this.emit(m, 0.0F, breathe(0.0F, 0.2F, 0.08F), null);
        puff(m, sunAz, 0.07F, 0.0F, 0.0F, 1.25F, 0.45F, mix(peach, rose, 0.3F), 90.0F, r);
        glow(
            m,
            sunAz,
            0.075F,
            0xFFFFF9F0,
            new float[]{0.0F, 0.045F, 0.07F, 0.15F, 0.32F, 0.65F},
            new float[]{255.0F, 240.0F, 140.0F, 60.0F, 22.0F, 0.0F},
            32
        );
        this.emit(m, 0.0F, breathe(1.0F, 0.25F, 0.08F), null);

        for (int i = 0; i < 10; i++) {
            float a = sunAz + (i - 4.5F) * 0.17F + (r.nextFloat() - 0.5F) * 0.05F;
            float w = 0.02F + r.nextFloat() * 0.03F;
            beam(m, a, 0.95F, 0.03F, w * 0.6F, w * 3.0F, (a - sunAz) * 0.26F, cream, 0.0F, 26.0F);
        }

        this.emit(m, 0.0F, breathe(2.0F, 0.3F, 0.45F), null);
        float starAz = 0.1F;
        float starEl = 0.62F;
        glint(m, starAz, starEl, 0.006F, -1, 255.0F, 0.3F);
        glint(m, starAz, starEl, 0.026F, cream, 50.0F, 0.0F);
        glint(m, starAz, starEl, 0.06F, cream, 18.0F, 0.0F);
        this.emit(m, 1.0F, breathe(0.0F, 1.3F, 0.25F), null);
        // Lavender stratus lit from below by the low sun: a deeper lilac body with a bright peach-cream underside.
        int body = mix(lilac, 0xFF8A7CB8, 0.3F);
        float[] rows = new float[]{0.05F, 0.12F, 0.21F, 0.33F, 0.48F, 0.68F};

        for (int row = 0; row < rows.length; row++) {
            int count = 13 - row * 2;

            for (int i = 0; i < count; i++) {
                float az = (i + r.nextFloat() * 0.8F) * (float) (Math.PI * 2) / count;
                float el = rows[row] + (r.nextFloat() - 0.5F) * 0.04F;
                float length = (0.3F + r.nextFloat() * 0.38F) * (1.0F + row * 0.12F);
                float thick = 0.016F + r.nextFloat() * 0.024F + row * 0.004F;
                float a = 165.0F - row * 14.0F;
                puff(m, az, el, 0.0F, thick * 0.25F, length, thick * 1.3F, mix(body, rose, row * 0.06F), a * 0.75F, r);
                puff(m, az, el, length * 0.05F, -thick * 0.45F, length * 0.82F, thick * 0.6F, mix(mix(peach, cream, 0.45F), rose, row * 0.1F), a * 0.85F, r);
            }

            this.emit(m, 0.18F + row * 0.06F, breathe(row * 1.2F, 0.25F, 0.1F), null);
        }

        cirrus(m, r, 10, 0.85F, 1.3F, 0.5F, 1.0F, 0.012F, 0.03F, 25.0F, 55.0F, mix(lilac, -1, 0.5F), rose);
        this.emit(m, 0.5F, breathe(0.7F, 0.15F, 0.15F), sway(0.02F, 0.08F, 1.0F));
    }

    private void buildClearDay(Mesh m, int primary, int secondary) {
        Random r = new Random(8128L);
        float sunAz = 1.05F;
        float sunEl = 0.78F;
        int shade = mix(secondary, 0xFF6F86A8, 0.3F);
        horizonGlow(m, 0xFFEAF3FF, 170.0F, 0.3F, 0.15F);
        horizonGlow(m, -1, 80.0F, 0.07F, 0.0F);
        this.emit(m, 0.0F, null, null);
        glow(
            m,
            sunAz,
            sunEl,
            0xFFFFFAEE,
            new float[]{0.0F, 0.03F, 0.045F, 0.08F, 0.16F, 0.32F, 0.62F},
            new float[]{255.0F, 255.0F, 190.0F, 100.0F, 50.0F, 22.0F, 0.0F},
            40
        );
        this.emit(m, 0.0F, breathe(0.0F, 0.3F, 0.05F), null);
        cirrus(m, r, 18, 0.45F, 1.2F, 0.5F, 1.2F, 0.012F, 0.035F, 35.0F, 80.0F, primary, mix(primary, secondary, 0.3F));
        this.emit(m, 0.22F, breathe(1.0F, 0.15F, 0.15F), sway(0.02F, 0.08F, 0.0F));
        float[] rows = new float[]{0.24F, 0.36F, 0.52F};

        for (int row = 0; row < rows.length; row++) {
            int count = 6 - row;

            for (int i = 0; i < count; i++) {
                float az = (i + r.nextFloat() * 0.8F) * (float) (Math.PI * 2) / count + row * 0.7F;
                float el = rows[row] + (r.nextFloat() - 0.5F) * 0.06F;
                float size = 0.06F + r.nextFloat() * 0.06F;

                for (int k = 0; k < 4; k++) {
                    float ox = (k - 1.5F) * size * 0.8F;
                    float oy = (float)Math.sin(k * 1.7F + i) * size * 0.25F;
                    puff(m, az, el, ox, oy - size * 0.2F, size * 1.3F, size * 0.55F, shade, 110.0F, r);
                    puff(m, az, el, ox, oy + size * 0.08F, size * 1.1F, size * 0.7F, primary, 170.0F, r);
                }
            }

            this.emit(m, 0.12F + row * 0.05F, breathe(row * 1.1F, 0.2F, 0.06F), sway(0.01F, 0.06F, row));
        }

        int[] towers = new int[]{5, 4};

        for (int layer = 0; layer < 2; layer++) {
            float near = layer;

            for (int i = 0; i < towers[layer]; i++) {
                float az = (i + r.nextFloat() * 0.7F) * (float) (Math.PI * 2) / towers[layer] + layer * 0.4F;
                float el = 0.02F + r.nextFloat() * (0.08F + 0.1F * near);
                float size = (0.38F + near * 0.32F) * (0.8F + r.nextFloat() * 0.45F);
                tower(m, r, az, el, size, mix(primary, -1, 0.3F), shade, 200.0F + near * 45.0F);
            }

            this.emit(m, 0.08F + layer * 0.06F, breathe(layer * 1.3F, 0.12F, 0.06F), sway(0.015F, 0.07F + layer * 0.03F, layer * 2.0F));
        }
    }

    private void buildCottonCandy(Mesh m, int primary, int secondary) {
        // Few shadow masses and mottle dabs keep brushSky light; its darker zenith cap is then veiled in pastel blue.
        this.brushSky(m, primary, secondary, new BrushLook(4747L, 5, 14, new int[]{90, 100, 110, 80}, 0.0F, 1.6F, 2.4F, 50, 0.9F, 0.45F));
        Random r = new Random(4748L);
        int veil = mix(secondary, -1, 0.3F);

        for (int i = 0; i < 22; i++) {
            float az = r.nextFloat() * (float) (Math.PI * 2);
            float el = 1.1F + r.nextFloat() * 0.42F;
            float size = 0.22F + r.nextFloat() * 0.26F;
            puff(m, az, Math.min(el, 1.52F), 0.0F, 0.0F, size * 1.5F, size, mix(veil, primary, r.nextFloat() * 0.3F), 90.0F + r.nextFloat() * 50.0F, r);
        }

        this.emit(m, 0.5F, breathe(0.4F, 0.1F, 0.15F), null);
        horizonGlow(m, mix(primary, -1, 0.45F), 80.0F, 0.28F, 0.1F);
        this.emit(m, 0.0F, breathe(0.0F, 0.25F, 0.12F), null);
        int[] sparkle = new int[]{-1, mix(primary, -1, 0.6F), mix(secondary, -1, 0.6F), 0xFFFFF4FA};

        for (int group = 0; group < 3; group++) {
            for (int i = 0; i < 45; i++) {
                float az = r.nextFloat() * (float) (Math.PI * 2);
                float el = 0.05F + r.nextFloat() * 1.3F;
                glint(m, az, el, 0.004F + r.nextFloat() * 0.006F, sparkle[r.nextInt(sparkle.length)], 255.0F, 0.1F);
            }

            this.emit(m, 0.3F, breathe(group * 2.2F, 1.4F + group * 0.7F, 0.9F), null);
        }
    }

    private void buildEmberStorm(Mesh m, int primary, int secondary) {
        this.brushSky(
            m,
            mix(mix(primary, 0xFFC81E1E, 0.6F), secondary, 0.15F),
            secondary,
            new BrushLook(6661L, 6, 70, new int[]{95, 105, 115, 80}, 0.3F, 0.9F, 1.1F, 110, 0.9F, 0.12F)
        );
        Random r = new Random(6662L);
        horizonGlow(m, mix(primary, 0xFFFF2A10, 0.35F), 120.0F, 0.24F, 0.12F);
        this.emit(m, 0.0F, breathe(0.0F, 0.9F, 0.3F), null);
        horizonGlow(m, mix(primary, 0xFFFFC060, 0.4F), 70.0F, 0.07F, 0.0F);
        this.emit(m, 0.0F, breathe(1.7F, 1.6F, 0.45F), null);
        int[] ember = new int[]{mix(primary, 0xFFFFE08A, 0.55F), primary, mix(primary, 0xFFFF2A10, 0.5F)};

        for (int layer = 0; layer < 3; layer++) {
            float size = 0.22F + layer * 0.1F;
            this.fall(
                m,
                r,
                190 - layer * 55,
                74.0F - layer * 22.0F,
                5.0F + layer * 4.5F,
                0.03F,
                breathe(layer * 1.4F, 2.6F + layer, 0.3F),
                sway(0.07F, 0.6F, layer * 1.3F),
                (mm, rr, az, y, rho) -> {
                    int c = ember[rr.nextInt(ember.length)];
                    float w = size * (0.6F + rr.nextFloat() * 0.8F);
                    float h = size * (1.0F + rr.nextFloat() * 1.2F);
                    speck(mm, az, y, rho, w * 3.2F, h * 2.4F, c, 34.0F, 0.0F);
                    speck(mm, az, y, rho, w, h, mix(c, -1, 0.2F), between(rr, 170.0F, 255.0F), 0.2F);
                }
            );
        }

        double[] periods = new double[]{7.9, 11.3, 15.1};

        for (int k = 0; k < periods.length; k++) {
            float az = 0.4F + k * 2.1F + r.nextFloat() * 0.6F;
            puff(m, az, 0.5F, 0.0F, 0.0F, 0.7F, 0.45F, mix(primary, 0xFFFF2020, 0.5F), 60.0F, r);
            puff(m, az, 0.46F, 0.0F, 0.0F, 0.3F, 0.22F, 0xFFFFB09A, 100.0F, r);
            bolt(m, r, az, 0xFFFFE6DA, 0xFFFF3A24);
            this.emit(m, 0.55F, flash(periods[k], k * 3.3 + 1.1), null);
        }
    }

    private void buildComet(Mesh m, int primary, int secondary) {
        Random r = new Random(1986L);
        horizonGlow(m, 0xFF1E2E5C, 70.0F, 0.3F, 0.0F);
        this.emit(m, 0.0F, breathe(0.0F, 0.25F, 0.12F), null);
        this.wisps(m, r, 14, new int[]{0xFF1A2550, 0xFF2A2058, 0xFF14305A}, 0.4F, 0.85F, 8.0F, 20.0F);
        this.emit(m, 0.5F, breathe(0.0F, 0.3F, 0.2F), null);
        starBand(m, r, -0.35F, 0.8F, 0.5F, 70, 1300, primary);
        this.emit(m, 1.0F, null, null);
        this.scatterStars(m, r, -1, 3, 420, 0.08F);
        float headAz = 0.95F;
        float headEl = 0.33F;
        int steps = 32;
        int n = steps + 1;
        // Tangent-plane directions at the head (x toward +az, y up): the dust tail bends away from the straight ion tail.
        float ux = -0.52F;
        float uy = 0.854F;
        float px = 0.854F;
        float py = 0.52F;
        float ionX = -0.4F;
        float ionY = 0.917F;
        List<float[]> ionPath = new ArrayList<>();
        List<float[]> dustPath = new ArrayList<>();
        float[] ionWidth = new float[n];
        float[] ionAlpha = new float[n];
        float[] dustWidth = new float[n];
        float[] dustAlpha = new float[n];

        for (int i = 0; i < n; i++) {
            float s = (float)i / steps;
            ionPath.add(skyPoint(headAz, headEl, ionX * 1.25F * s, ionY * 1.25F * s));
            ionWidth[i] = 0.005F + 0.018F * s;
            ionAlpha[i] = (float)Math.pow(1.0F - s, 1.2);
            float bend = -0.32F * s * s;
            dustPath.add(skyPoint(headAz, headEl, ux * s + px * bend, uy * s + py * bend));
            dustWidth[i] = 0.012F + 0.15F * (float)Math.pow(s, 0.8);
            dustAlpha[i] = (float)Math.pow(1.0F - s, 0.9);
        }

        int ion = mix(primary, 0xFF6FB8FF, 0.4F);
        softStrip(m, ionPath, scaled(ionWidth, 2.5F), ion, scaled(ionAlpha, 55.0F));
        softStrip(m, ionPath, scaled(ionWidth, 0.6F), mix(ion, -1, 0.4F), scaled(ionAlpha, 120.0F));

        for (int k = 0; k < 2; k++) {
            float ang = k == 0 ? 0.07F : -0.06F;
            float dx = ionX * (float)Math.cos(ang) - ionY * (float)Math.sin(ang);
            float dy = ionX * (float)Math.sin(ang) + ionY * (float)Math.cos(ang);
            float length = 0.95F + 0.12F * k;
            List<float[]> streamer = new ArrayList<>();
            float[] width = new float[n];
            float[] alphaAt = new float[n];

            for (int i = 0; i < n; i++) {
                float s = (float)i / steps;
                streamer.add(skyPoint(headAz, headEl, dx * length * s, dy * length * s));
                width[i] = 0.003F + 0.004F * s;
                alphaAt[i] = 50.0F * (float)Math.pow(1.0F - s, 1.3);
            }

            softStrip(m, streamer, width, ion, alphaAt);
        }

        softStrip(m, dustPath, scaled(dustWidth, 2.0F), mix(secondary, primary, 0.2F), scaled(dustAlpha, 50.0F));
        softStrip(m, dustPath, dustWidth, secondary, scaled(dustAlpha, 110.0F));
        softStrip(m, dustPath, scaled(dustWidth, 0.35F), lighten(secondary, 0.5F), scaled(dustAlpha, 190.0F));
        glow(
            m,
            headAz,
            headEl,
            mix(primary, -1, 0.35F),
            new float[]{0.0F, 0.014F, 0.035F, 0.075F, 0.15F, 0.28F},
            new float[]{255.0F, 230.0F, 130.0F, 55.0F, 20.0F, 0.0F},
            24
        );
        glint(m, headAz, headEl, 0.012F, -1, 255.0F, 0.3F);
        this.emit(m, 1.0F, breathe(0.0F, 0.5F, 0.08F), null);
        this.shootingStars(m, r, primary);
    }

    private void buildPolarNight(Mesh m, int primary, int secondary) {
        Random r = new Random(6006L);
        horizonGlow(m, mix(primary, 0xFF2B4F9A, 0.65F), 70.0F, 0.32F, 0.1F);
        this.emit(m, 0.0F, breathe(0.0F, 0.35F, 0.25F), null);
        this.wisps(m, r, 14, new int[]{0xFF18264A, 0xFF1F2F5C, 0xFF16203F}, 0.4F, 0.85F, 10.0F, 24.0F);
        this.emit(m, 0.15F, breathe(1.0F, 0.2F, 0.15F), null);
        this.scatterStars(m, r, 0xFFDDE6FF, 3, 380, 0.07F);
        this.curtains(m, mix(secondary, 0xFF4F7BFF, 0.5F), secondary, 1.0F, 0.45F, 9191L);
        this.curtains(m, primary, secondary, 1.0F, 1.0F, 7171L);

        for (int group = 0; group < 2; group++) {
            for (int i = 0; i < 40; i++) {
                float az = r.nextFloat() * (float) (Math.PI * 2);
                float base = 0.13F + r.nextFloat() * 0.1F;
                float top = base + 0.12F + r.nextFloat() * 0.18F;
                float w = 0.003F + r.nextFloat() * 0.003F;
                int c = mix(primary, -1, 0.4F);
                ray(m, az, base, top, w, c, 110.0F, secondary);
            }

            this.emit(m, 1.0F + group * 0.18F, breathe(group * 2.4F + 0.7F, 1.6F + group * 0.8F, 0.95F), sway(0.04F, 0.5F, group));
        }

        int[] flake = new int[]{mix(primary, -1, 0.8F), 0xFFDDE8FF, -1};
        this.fall(
            m,
            r,
            420,
            78.0F,
            -2.6F,
            0.02F,
            null,
            sway(0.035F, 0.35F, 0.0F),
            (mm, rr, az, y, rho) -> speck(
                mm, az, y, rho, 0.24F + rr.nextFloat() * 0.14F, 0.24F + rr.nextFloat() * 0.14F, flake[rr.nextInt(3)], between(rr, 130.0F, 215.0F), 0.25F
            )
        );
        this.fall(
            m,
            r,
            200,
            52.0F,
            -4.2F,
            0.025F,
            null,
            sway(0.05F, 0.5F, 1.7F),
            (mm, rr, az, y, rho) -> speck(
                mm, az, y, rho, 0.36F + rr.nextFloat() * 0.2F, 0.36F + rr.nextFloat() * 0.2F, flake[rr.nextInt(3)], between(rr, 150.0F, 235.0F), 0.3F
            )
        );
        this.fall(
            m,
            r,
            80,
            30.0F,
            -6.5F,
            0.03F,
            null,
            sway(0.07F, 0.7F, 3.1F),
            (mm, rr, az, y, rho) -> speck(
                mm, az, y, rho, 0.48F + rr.nextFloat() * 0.28F, 0.48F + rr.nextFloat() * 0.28F, flake[rr.nextInt(3)], between(rr, 170.0F, 250.0F), 0.35F
            )
        );
    }

    @Override public void close() {
        if (buffer != null) buffer.close();
        buffer = null;
        if (image != null) image.close();
        image = null;
        key = null;
        layers.clear();
        totalQuads = 0;
    }

    public static int colorAt(SkyPreset preset, long millis, float tickDelta) {
        return SkyColorMath.colorAt(preset, millis);
    }
}
