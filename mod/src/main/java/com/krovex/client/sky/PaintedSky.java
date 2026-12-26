package com.krovex.client.sky;

import com.krovex.client.features.Features;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

/**
 * Skies painted per pixel by a fragment shader ({@code shaders/sky/<name>.fsh}, shared parts in
 * {@code shaders/include/sky_paint.glsl}) on a plain sphere around the player. Everything in them is worked out from the
 * direction looked at, so they look the same at every height (nothing runs together straight above you), and "Animate"
 * moves what is IN the sky (clouds roll, curtains wave, stars twinkle): the sky itself never turns.
 * <p>
 * If a shader cannot be used on somebody's graphics card, {@link SkyRenderer} draws its older version made of shapes.
 */
final class PaintedSky {
    private PaintedSky() {}

    /** Shader name and the three background colours (the last one is also the fog colour, see sky_paint.glsl finish()). */
    record Look(String shader, SkyRenderer.Palette palette) {}

    private static final Map<SkyPreset.Kind, Look> LOOKS = new EnumMap<>(SkyPreset.Kind.class);

    private static void look(SkyPreset.Kind kind, String shader, int zenith, int mid, int horizon) {
        LOOKS.put(kind, new Look(shader, new SkyRenderer.Palette(zenith, mid, horizon)));
    }

    static {
        // one line per painted sky: kind, shader file, colour straight up / in the middle / at the horizon (= fog)
        look(SkyPreset.Kind.TOPOGRAPHIC_LINES, "topographic", 0xFF05030D, 0xFF120A28, 0xFF241048);
        look(SkyPreset.Kind.THUNDERCLOUDS, "thunderclouds", 0xFF090C14, 0xFF171C2B, 0xFF353E58);
        look(SkyPreset.Kind.AURORA_RIBBONS, "aurora", 0xFF02050E, 0xFF06182A, 0xFF0B2E3B);
        look(SkyPreset.Kind.SYNTHWAVE, "synthwave", 0xFF07011A, 0xFF1E0538, 0xFF5A0F63);
        look(SkyPreset.Kind.DUSK, "dusk", 0xFF141039, 0xFF52306E, 0xFFDB7A62);
        look(SkyPreset.Kind.SNOWFALL, "snowfall", 0xFF14213D, 0xFF3C5683, 0xFFB7CCE6);
        look(SkyPreset.Kind.SAKURA, "sakura", 0xFF2E2150, 0xFFA85C97, 0xFFFFC2B0);
        look(SkyPreset.Kind.OCEAN, "ocean", 0xFF1394A8, 0xFF095A72, 0xFF031B2A);
        look(SkyPreset.Kind.INFERNO, "inferno", 0xFF0F0305, 0xFF45100C, 0xFFA63A12);
        look(SkyPreset.Kind.MATRIX, "digital_rain", 0xFF000805, 0xFF011309, 0xFF05321E);
        look(SkyPreset.Kind.GOLDEN_HOUR, "golden_hour", 0xFF6C7F96, 0xFFDDA06A, 0xFFF6BE74);
        look(SkyPreset.Kind.VORTEX, "vortex", 0xFF04010D, 0xFF120533, 0xFF2D0D5E);
        look(SkyPreset.Kind.RAINFALL, "rainfall", 0xFF161C28, 0xFF283244, 0xFF485670);
        look(SkyPreset.Kind.COSMIC_RIFT, "cosmic_rift", 0xFF040109, 0xFF0F0424, 0xFF2A0C46);
        look(SkyPreset.Kind.METEORS, "meteors", 0xFF02030C, 0xFF0A1230, 0xFF3E2B58);
        look(SkyPreset.Kind.BLACK_HOLE, "black_hole", 0xFF010106, 0xFF050818, 0xFF0D1232);
        look(SkyPreset.Kind.LANTERNS, "lanterns", 0xFF060A1C, 0xFF151A3C, 0xFF33284C);
        look(SkyPreset.Kind.EMBER_STORM, "ember_storm", 0xFF0C0607, 0xFF1E0D0C, 0xFF52190F);
        look(SkyPreset.Kind.POLAR_NIGHT, "polar_night", 0xFF030715, 0xFF081538, 0xFF16305E);
        look(SkyPreset.Kind.STARFIELD, "starfield", 0xFF02030A, 0xFF080D26, 0xFF121A45);
        look(SkyPreset.Kind.NEBULA, "nebula", 0xFF04030D, 0xFF0D0620, 0xFF1C0D3A);
        look(SkyPreset.Kind.GALAXY, "galaxy", 0xFF010208, 0xFF050818, 0xFF0A1030);
        look(SkyPreset.Kind.MOONLIT_NIGHT, "moonlit_night", 0xFF040A1E, 0xFF0B1A3C, 0xFF22396A);
        look(SkyPreset.Kind.BLOOD_MOON, "blood_moon", 0xFF080204, 0xFF19060A, 0xFF4A0E10);
        look(SkyPreset.Kind.COMET, "comet", 0xFF02040C, 0xFF070D22, 0xFF16244A);
        look(SkyPreset.Kind.PASTEL_DAWN, "pastel_dawn", 0xFF94B4E8, 0xFFC8B4E6, 0xFFFFCDB8);
        look(SkyPreset.Kind.PRISM, "prism", 0xFF5C93E4, 0xFFA9CBF6, 0xFFEFF6FF);
        look(SkyPreset.Kind.TEMPEST, "tempest", 0xFF0B0E11, 0xFF161B1D, 0xFF323B3B);
        look(SkyPreset.Kind.OVERCAST, "overcast", 0xFFA2A9B4, 0xFFBFC4CC, 0xFFDCDFE5);
        look(SkyPreset.Kind.SQUALL, "squall", 0xFF0A0C11, 0xFF161922, 0xFF2A2E39);
        look(SkyPreset.Kind.RIBBON_SKY, "ribbon_sky", 0xFF9C7AE0, 0xFFB680DA, 0xFFA85CB8);
        look(SkyPreset.Kind.MAJESTIC, "majestic", 0xFF0E3C7A, 0xFF2B6CA6, 0xFF9AD6EE);
        look(SkyPreset.Kind.BROODING, "brooding", 0xFF42464E, 0xFF686D76, 0xFF74757C);
        look(SkyPreset.Kind.CLEAR_DAY, "clear_day", 0xFF2A66CC, 0xFF5C9BE8, 0xFFC6DFF5);
        look(SkyPreset.Kind.COTTON_CANDY, "cotton_candy", 0xFF8CC0F2, 0xFFC9C6F2, 0xFFFFD0E4);
        look(SkyPreset.Kind.RINGED_GIANT, "ringed_giant", 0xFF04040F, 0xFF0D0D2A, 0xFF2A1F4E);
        look(SkyPreset.Kind.ORBITAL_RING, "orbital_ring", 0xFF03050F, 0xFF081430, 0xFF143258);
        look(SkyPreset.Kind.TOTAL_ECLIPSE, "total_eclipse", 0xFF04071A, 0xFF171A44, 0xFFC06A48);
        look(SkyPreset.Kind.SHATTERED_MOON, "shattered_moon", 0xFF030716, 0xFF0A1838, 0xFF1D3760);
        look(SkyPreset.Kind.HYPERSPACE, "hyperspace", 0xFF02030E, 0xFF070B2C, 0xFF14205C);
        look(SkyPreset.Kind.FIREWORKS, "fireworks", 0xFF050714, 0xFF10122E, 0xFF35264A);
        look(SkyPreset.Kind.STARRY_SWIRLS, "starry_swirls", 0xFF0B1A4A, 0xFF1B3F86, 0xFF5C86B0);
        look(SkyPreset.Kind.KALEIDOSCOPE, "kaleidoscope", 0xFF12072E, 0xFF241052, 0xFF3A1C78);
        look(SkyPreset.Kind.FORCE_FIELD, "force_field", 0xFF030818, 0xFF081C38, 0xFF0F3A5C);
        look(SkyPreset.Kind.JELLYFISH_DRIFT, "jellyfish_drift", 0xFF050A26, 0xFF0B1F4C, 0xFF17406E);
        look(SkyPreset.Kind.OPAL_CLOUDS, "opal_clouds", 0xFF10305E, 0xFF3B6E98, 0xFFE8B49C);
        look(SkyPreset.Kind.STAR_ATLAS, "star_atlas", 0xFF061026, 0xFF0B1E42, 0xFF16315C);
    }

    /** The look of a painted sky, or null for the skies built from shapes. */
    static Look of(SkyPreset.Kind kind) { return LOOKS.get(kind); }

    // ------------------------------------------------------------------ drawing

    private static final int CONFIG_BYTES = 64;
    private static final Map<String, RenderPipeline> PIPELINES = new HashMap<>();      // by shader name
    private static final Set<String> FAILED = new HashSet<>();
    /** One for each use (the sky overhead, every sky in a cape or a title): VulkanMod writes them all before it draws, so a shared one would hold the last numbers. */
    private static final Map<String, GpuBuffer> CONFIGS = new HashMap<>();
    private static GpuBuffer sphere;
    private static NativeImageBackedTexture noise;
    private static int sphereQuads;

    /** True when this sky is painted and its shader works here (checked once; a failure is remembered for the session). */
    static boolean usable(SkyPreset.Kind kind) {
        Look look = LOOKS.get(kind);
        return look != null && pipeline(look.shader()) != null;
    }

    private static RenderPipeline pipeline(String shader) {
        if (FAILED.contains(shader)) return null;
        try {
            RenderPipeline pipe = PIPELINES.get(shader);
            if (pipe == null) {
                pipe = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
                        .withLocation(Identifier.of("krovex-client", "pipeline/sky_" + shader))
                        .withVertexShader(Identifier.of("krovex-client", "core/sky_paint"))
                        .withFragmentShader(Identifier.of("krovex-client", "sky/" + shader))
                        .withSampler("NoiseSampler")
                        .withUniform("KrovexSky", UniformType.UNIFORM_BUFFER)
                        .withCull(false)
                        .build();
                PIPELINES.put(shader, pipe);
            }
            if (RenderSystem.getDevice().precompilePipeline(pipe).isValid()) return pipe;
            failed(shader, "it is not valid here");
        } catch (Throwable e) {
            failed(shader, e.toString());
        }
        return null;
    }

    static void fail(SkyPreset.Kind kind, String why) { failed(LOOKS.get(kind).shader(), why); }

    private static void failed(String shader, String why) {
        FAILED.add(shader);
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Sky shader {} cannot be used, the sky is drawn without it: {}", shader, why);
    }

    /** Draws the sky with the given (already scaled) sky matrix. {@code seconds} = its animation clock. */
    static void draw(SkyPreset preset, Matrix4f matrix, double seconds) {
        Look look = LOOKS.get(preset.kind());
        RenderPipeline pipe = pipeline(look.shader());
        if (pipe != null) draw(pipe, preset, matrix, seconds, look.palette().horizon());
    }

    private static void draw(RenderPipeline pipe, SkyPreset preset, Matrix4f matrix, double seconds, int h) {
        if (sphere == null) buildSphere();
        if (noise == null) noise = noise();
        var device = RenderSystem.getDevice();
        var encoder = device.createCommandEncoder();
        GpuBuffer config = writeConfig(encoder, "world", preset, seconds, h);
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indexBuffer = indices.getIndexBuffer(sphereQuads * 6);
        var transforms = RenderSystem.getDynamicUniforms().write(matrix, new Vector4f(1, 1, 1, 1), new Vector3f(), new Matrix4f());
        var target = MinecraftClient.getInstance().getFramebuffer();
        try (var pass = encoder.createRenderPass(() -> "Krovex painted sky", target.getColorAttachmentView(), OptionalInt.empty(),
                target.getDepthAttachmentView(), OptionalDouble.empty())) {
            pass.setPipeline(pipe);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            pass.setUniform("KrovexSky", config.slice());
            pass.bindTexture("NoiseSampler", noise.getGlTextureView(), RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR));
            pass.setVertexBuffer(0, sphere);
            pass.setIndexBuffer(indexBuffer, indices.getIndexType());
            pass.drawIndexed(0, 0, sphereQuads * 6, 1);
        }
    }

    private static GpuBuffer writeConfig(com.mojang.blaze3d.systems.CommandEncoder encoder, String use, SkyPreset preset, double seconds, int h) {
        var device = RenderSystem.getDevice();
        GpuBuffer config = CONFIGS.computeIfAbsent(use, k -> device.createBuffer(() -> "Krovex painted sky config", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, CONFIG_BYTES));
        int a = preset.primaryColorArgb(), b = preset.secondaryColorArgb();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            encoder.writeToBuffer(config.slice(), Std140Builder.onStack(stack, CONFIG_BYTES)
                    .putVec4((float) seconds, Math.clamp(preset.intensity(), 0f, 1f), Features.noFlashing() ? 0f : preset.lowMotion() ? .25f : 1f, 0f)   // z = lightning strength
                    .putVec4((a >> 16 & 255) / 255f, (a >> 8 & 255) / 255f, (a & 255) / 255f, 1f)
                    .putVec4((b >> 16 & 255) / 255f, (b >> 8 & 255) / 255f, (b & 255) / 255f, 1f)
                    .putVec4((h >> 16 & 255) / 255f, (h >> 8 & 255) / 255f, (h & 255) / 255f, 1f)
                    .get());
        }
        return config;
    }

    // ------------------------------------------------------------------ the same skies in a flat picture (SkyWindow)

    private static final Map<String, RenderPipeline> FLAT = new HashMap<>();              // by vertex shader / sky shader
    private static final Set<String> FLAT_FAILED = new HashSet<>();
    private static final String FIXED = "sky_flat", VIEW = "sky_view";
    private static final Map<String, GpuBuffer> AXES = new HashMap<>();                   // one for each use, like CONFIGS

    static boolean flatUsable(SkyPreset.Kind kind) { return flat(FIXED, LOOKS.get(kind).shader()) != null; }
    static boolean viewUsable(SkyPreset.Kind kind) { return flat(VIEW, LOOKS.get(kind).shader()) != null; }

    /** The pipeline that paints a sky over a whole picture: seen from the fixed spot or, with {@link #VIEW}, through a camera. */
    private static RenderPipeline flat(String vertex, String shader) {
        String name = vertex + "_" + shader;
        if (FLAT_FAILED.contains(name)) return null;
        try {
            RenderPipeline pipe = FLAT.get(name);
            if (pipe == null) {
                var builder = RenderPipeline.builder()
                        .withLocation(Identifier.of("krovex-client", "pipeline/" + name))
                        .withVertexShader(Identifier.of("krovex-client", "core/" + vertex))
                        .withFragmentShader(Identifier.of("krovex-client", "sky/" + shader))
                        .withSampler("NoiseSampler")
                        .withUniform("KrovexSky", UniformType.UNIFORM_BUFFER)
                        .withoutBlend()
                        .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
                        .withDepthWrite(false)
                        .withCull(false)
                        .withVertexFormat(net.minecraft.client.render.VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES);
                if (vertex.equals(VIEW)) builder.withUniform("KrovexSkyView", UniformType.UNIFORM_BUFFER);
                pipe = builder.build();
                FLAT.put(name, pipe);
            }
            if (RenderSystem.getDevice().precompilePipeline(pipe).isValid()) return pipe;
            flatFailed(name, "it is not valid here");
        } catch (Throwable e) {
            flatFailed(name, e.toString());
        }
        return null;
    }

    static void failFlat(SkyPreset.Kind kind, String why) { flatFailed(FIXED + "_" + LOOKS.get(kind).shader(), why); }
    static void failView(SkyPreset.Kind kind, String why) { flatFailed(VIEW + "_" + LOOKS.get(kind).shader(), why); }

    private static void flatFailed(String name, String why) {
        FLAT_FAILED.add(name);
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Sky shader {} cannot be used for the title screen: {}", name, why);
    }

    static void drawFlat(SkyPreset preset, com.mojang.blaze3d.textures.GpuTextureView target, double seconds) { paint(FIXED, preset, target, seconds, null, ""); }

    /** {@code axes} = ahead, side, up (x, y, z, 0 each), see shaders/core/sky_view.vsh. */
    static void drawView(SkyPreset preset, com.mojang.blaze3d.textures.GpuTextureView target, double seconds, float[] axes, String use) { paint(VIEW, preset, target, seconds, axes, use); }

    private static void paint(String vertex, SkyPreset preset, com.mojang.blaze3d.textures.GpuTextureView target, double seconds, float[] axes, String use) {
        Look look = LOOKS.get(preset.kind());
        RenderPipeline pipe = flat(vertex, look.shader());
        if (pipe == null) return;
        if (noise == null) noise = noise();
        var device = RenderSystem.getDevice();
        var encoder = device.createCommandEncoder();
        GpuBuffer config = writeConfig(encoder, vertex + "_" + look.shader() + use, preset, seconds, look.palette().horizon());
        GpuBuffer view = axes == null ? null : AXES.computeIfAbsent(use, k -> device.createBuffer(() -> "Krovex sky view", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 48));
        if (axes != null) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer data = stack.malloc(48);
                for (float v : axes) data.putFloat(v);
                encoder.writeToBuffer(view.slice(), data.flip());
            }
        }
        try (var pass = encoder.createRenderPass(() -> "Krovex title sky", target, OptionalInt.empty())) {
            pass.setPipeline(pipe);
            pass.setUniform("KrovexSky", config.slice());
            if (axes != null) pass.setUniform("KrovexSkyView", view.slice());
            pass.bindTexture("NoiseSampler", noise.getGlTextureView(), RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
    }

    /** The noise picture for noise3() in sky_paint.glsl: red = random, green = red moved by (37, 239). Same as in tools/SkyGl. */
    private static NativeImageBackedTexture noise() {
        byte[] v = new byte[256 * 256];
        new Random(7).nextBytes(v);
        NativeImage image = new NativeImage(256, 256, false);
        for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) {
            image.setColorArgb(x, y, 0xFF000000 | (v[y * 256 + x] & 255) << 16 | (v[(y + 239 & 255) * 256 + (x + 37 & 255)] & 255) << 8);
        }
        return new NativeImageBackedTexture(() -> "Krovex sky noise", image);
    }

    /** A white sphere of radius R (the shader only needs the direction, so a coarse one is exact). */
    private static void buildSphere() {
        int segments = 24, rings = 12;
        sphereQuads = segments * rings;
        ByteBuffer data = ByteBuffer.allocateDirect(sphereQuads * 4 * 16).order(ByteOrder.nativeOrder());
        for (int i = 0; i < rings; i++) for (int j = 0; j < segments; j++) {
            put(data, i, j, rings, segments); put(data, i, j + 1, rings, segments);
            put(data, i + 1, j + 1, rings, segments); put(data, i + 1, j, rings, segments);
        }
        data.flip();
        sphere = RenderSystem.getDevice().createBuffer(() -> "Krovex sky sphere", GpuBuffer.USAGE_VERTEX, data);
    }

    private static void put(ByteBuffer data, int ring, int segment, int rings, int segments) {
        double el = Math.PI * (ring / (double) rings - .5), az = 2 * Math.PI * (segment % segments) / segments;
        double c = Math.cos(el) * SkyRenderer.R;
        data.putFloat((float) (c * Math.cos(az))).putFloat((float) (Math.sin(el) * SkyRenderer.R)).putFloat((float) (c * Math.sin(az))).putInt(-1);
    }
}
