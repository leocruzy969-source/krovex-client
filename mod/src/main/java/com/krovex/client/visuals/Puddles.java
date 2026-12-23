package com.krovex.client.visuals;

import com.krovex.client.features.DimensionFog;
import com.krovex.client.features.Features;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyRenderer;
import com.krovex.client.sky.SkyWindow;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.util.OptionalInt;

/**
 * Reflective Puddles: a post-process over the finished world (before the hand and the HUD are drawn). The shader reads
 * the depth buffer to find flat, upward-facing ground, lays organic noise-shaped puddles on it and fills them with a
 * mirror image of what is above them. The mirror is taken from the frame itself, so whatever sky is on screen -- vanilla
 * or any Krovex sky preset from {@link SkyRenderer} -- is what the water shows; where the mirrored direction is off
 * screen it shows a small picture of the same painted sky seen straight up (or, for other skies, their plain colours).
 * Nothing here knows about individual presets.
 * <p>
 * The water looks the same whatever the player does (stand, jump, fly): the shader's world pass is told nothing about the
 * player. Only the wet hand in the grade pass knows whether you stand in a puddle.
 */
public final class Puddles {
    public static final String ID = "puddles";

    private static RenderPipeline pipeline;
    private static GpuTexture copy;
    private static GpuTextureView copyView;
    /** VulkanMod only: the pass draws here (not onto the screen, which would re-attach the depth it reads), then this is copied onto the screen. */
    private static GpuTexture out;
    private static GpuTextureView outView;
    private static int copyWidth, copyHeight;
    private static final int CONFIG_BYTES = 288;
    private static final GpuBuffer[] configs = new GpuBuffer[2];
    private static boolean failed;

    private static final Matrix4f view = new Matrix4f(), projection = new Matrix4f();
    private static Vec3d cameraPos = Vec3d.ZERO;
    private static boolean captured, known;      // known: some world frame's matrices are here (project() also works after the pass)

    /** How wet the ground still is: climbs while it rains, dries slowly afterwards. */
    private static float wetness;
    private static long lastNanos;

    private Puddles() {}

    private static RenderPipeline pipeline() {
        if (pipeline == null) {
            pipeline = RenderPipeline.builder()
                    .withLocation(Identifier.of("krovex-client", "pipeline/puddles"))
                    .withVertexShader(Identifier.of("krovex-client", "core/grade_quad"))
                    .withFragmentShader(Identifier.of("krovex-client", "post/puddles"))
                    .withSampler("InSampler")
                    .withSampler("DepthSampler")
                    .withSampler("SkySampler")
                    .withSampler("NoiseSampler")
                    .withUniform("PuddleConfig", UniformType.UNIFORM_BUFFER)
                    .withoutBlend()
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withCull(false)
                    .withVertexFormat(VertexFormats.EMPTY, FrameCopy.MODE)
                    .build();
        }
        return pipeline;
    }

    /** Called at the start of the world render with the matrices that frame is drawn with. */
    public static void capture(Matrix4f positionMatrix, Matrix4f projectionMatrix, Vec3d camera) {
        view.set(positionMatrix);
        projection.set(projectionMatrix);
        cameraPos = camera;
        captured = known = true;
    }

    /**
     * Projects a world position with the matrices of the last world frame. Writes the screen position as fractions of
     * the window (0..1, y down) into {@code out} and returns false when the point is behind the camera.
     */
    public static boolean project(double x, double y, double z, float[] out) {
        if (!known) return false;
        org.joml.Vector4f v = new org.joml.Vector4f((float) (x - cameraPos.x), (float) (y - cameraPos.y), (float) (z - cameraPos.z), 1f);
        view.transform(v);
        projection.transform(v);
        if (v.w <= 0.05f) return false;
        out[0] = (v.x / v.w) * .5f + .5f;
        out[1] = 1f - ((v.y / v.w) * .5f + .5f);
        return true;
    }

    public static Vec3d cameraPos() { return cameraPos; }

    /** Half a window height, seen at a distance of one block, is 1 / this many blocks (the zoom is in it). */
    public static float lens() { return known && projection.m11() > .1f ? projection.m11() : 1.43f; }

    /** The matrices of the last world frame (camera-relative world space -> view -> clip). Copies, safe to change. */
    public static Matrix4f viewMatrix() { return new Matrix4f(view); }
    public static Matrix4f projectionMatrix() { return new Matrix4f(projection); }

    /** 0..1: how strongly the storm look shows this frame (weather level x how open the sky is), 0 = module off or no storm. */
    public static float storm() { return storm; }

    /** True if the effect hit a graphics error and switched itself off for this session. */
    public static boolean failed() { return failed; }

    /** 0..1: how much of the configured coverage is showing right now (weather link). */
    private static float level(MinecraftClient client, float dt) {
        float rain = client.world == null ? 0f : client.world.getRainGradient(1f);
        if (rain > .05f) wetness = Math.min(1f, wetness + dt / 9f);        // puddles fill in about nine seconds of rain
        else wetness = Math.max(0f, wetness - dt / 150f);                  // and take a couple of minutes to dry
        if (Features.flag(ID, "always", false)) return 1f;
        return Math.max(wetness, rain * .6f);
    }

    /** 0..1: how deep in a puddle the player's feet are (smoothed). Only for the wet hand in the grade pass, never for the water. */
    private static float standing;

    /**
     * Follows the puddle under the player: also while jumping or stepping down close above it, so the hand does not flicker
     * between wet and dry. Gets wet quickly, dries slowly.
     */
    private static void feet(MinecraftClient client, float coverage, float dt) {
        float target = 0f;
        var player = client.player;
        if (storm > 0f && player != null) {
            double x = player.getX(), y = player.getY(), z = player.getZ();
            boolean close = !client.world.isSpaceEmpty(new Box(x - .05, y - 1.6, z - .05, x + .05, y, z + .05));      // ground just below
            if (close) target = puddleMaskAt(x, z, coverage);
        }
        standing += (target - standing) * ease(dt, target > standing ? .4f : 1.8f);
    }

    /** Share of the way to go in this frame for something that needs about {@code seconds} to settle. */
    private static float ease(float dt, float seconds) { return 1f - (float) Math.exp(-dt / seconds); }

    /** 1 in a puddle, 0 on dry ground: the same shapes the shader draws. */
    private static float puddleMaskAt(double worldX, double worldZ, float coverage) {
        float threshold = .74f + (.27f - .74f) * Math.clamp(coverage, 0f, 1f);
        float t = Math.clamp((StormNoise.field(worldX, worldZ) - threshold) / .03f, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** How strongly the storm look shows this frame (0 = not at all); set by the world pass, read by the grade pass. */
    private static float storm;
    /** 0..1: how open to the sky the camera is (0 = no fog pass); the fog uses it instead of the weather. */
    private static float fogOpen;
    /** The same, eased: the light level under the camera goes in steps, which must not show as jumps. */
    private static float open;
    /** 0..1: how much puddle water the weather allows (without {@link #open}: puddles never grow or shrink because the camera moved). */
    private static float coverage;

    /** Called right after the world is drawn (and before the hand): puddles, fog, sky dimming and glow. */
    public static void render() {
        var client = MinecraftClient.getInstance();
        storm = 0f;
        fogOpen = 0f;
        if (failed || !captured || client.world == null || !Features.on(ID)) return;
        captured = false;
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0f : Math.min(.25f, (now - lastNanos) / 1e9f);
        boolean first = lastNanos == 0 || now - lastNanos > 1_000_000_000L;      // just joined, switched on or came back: no fading in
        lastNanos = now;
        float level = level(client, dt);
        if (!client.world.getDimension().hasSkyLight()) return;
        // only where the sky can reach: no storm or fog deep inside caves or buildings
        float light = client.world.getLightLevel(LightType.SKY, BlockPos.ofFloored(cameraPos)) / 15f;
        light = Math.clamp((light - .2f) / .5f, 0f, 1f);
        open = first ? light : open + (light - open) * ease(dt, .35f);
        if (open < .02f) return;
        // the fog shows in any weather (the Fog slider), so the pass also runs when there is no rain at all
        fogOpen = Features.value(ID, "haze", 1.0) > .01 ? open : 0f;
        if (level < .02f && fogOpen < .02f) return;
        storm = level < .02f ? 0f : level * open;
        coverage = storm > 0f ? (float) Features.value(ID, "density", .55) * level : 0f;
        feet(client, coverage, dt);
        if (!VkCompat.depthMissing()) draw(client, 0f);
    }

    /**
     * Called just before the HUD is drawn (the hand is on screen by now): the storm's colour grade over the whole
     * view, so the hand and held item match the world instead of staying bright.
     */
    public static void grade(MinecraftClient client) {
        if (failed || storm < .02f || client.world == null || !Features.on(ID)) { standing = 0f; return; }
        draw(client, 1f);
    }

    /** Distance (blocks) at which the land has faded into the game's own fog, and the puddles on it. The storm's fog hides them in the shader. */
    private static float puddleRange(MinecraftClient client) {
        if (client.options == null) return 1.0e6f;                  // the offline picture tool has none
        float fog = DimensionFog.distance(client.world);
        return fog <= .005f ? 1.0e6f : client.options.getClampedViewDistance() * 16f * fog;
    }

    // ------------------------------------------------------------------ the sky from below, for the water

    /** Size of the sky picture, and how far it reaches to each side at height 1 (7 = down to 8 degrees above the horizon). */
    private static final int SKY_SIZE = 576;
    private static final float SKY_REACH = 7f;
    private static final float[] SKY_AXES = {0, 1, 0, 0, SKY_REACH, 0, 0, 0, 0, 0, -SKY_REACH, 0};
    private static GpuTexture skyMap;
    private static GpuTextureView skyMapView;
    private static String skyMapOf;
    private static int skyMapAge;

    /**
     * Keeps a small picture of the painted sky, seen straight up, so puddles can mirror the part of the sky that is not on the
     * screen. Painted again every fourth frame (the clouds move slowly). Null for skies without a shader (vanilla, pictures).
     */
    private static GpuTextureView skyMap(com.mojang.blaze3d.systems.GpuDevice device) {
        SkyPreset preset = SkyRenderer.activeCustom();
        if (preset == null || coverage <= .001f || !SkyWindow.viewLive(preset)) { skyMapOf = null; return null; }
        if (skyMap == null) {
            skyMap = device.createTexture("Krovex storm sky", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING,
                    com.mojang.blaze3d.textures.TextureFormat.RGBA8, SKY_SIZE, SKY_SIZE, 1, 1);
            skyMapView = device.createTextureView(skyMap);
        }
        if (!preset.id().equals(skyMapOf) || ++skyMapAge >= 4) {
            if (!SkyWindow.draw(preset, skyMapView, SkyRenderer.seconds(), SKY_AXES)) { skyMapOf = null; return null; }
            skyMapOf = preset.id();
            skyMapAge = 0;
        }
        return skyMapView;
    }

    /**
     * Colours of the sky (up, at the horizon) for the water where neither the screen nor the sky picture shows it. Vanilla's are
     * the ones the game itself draws its sky and fog with right now (biome, time of day, weather).
     */
    private static int[] mirrorColours(MinecraftClient client, int[] storm) {
        if (SkyRenderer.activeCustom() != null || client.gameRenderer == null || client.gameRenderer.getCamera() == null) return storm;
        try {
            var now = client.gameRenderer.getCamera().getEnvironmentAttributeInterpolator();
            return new int[] {now.get(net.minecraft.world.attribute.EnvironmentAttributes.SKY_COLOR_VISUAL, 1f),
                    now.get(net.minecraft.world.attribute.EnvironmentAttributes.FOG_COLOR_VISUAL, 1f)};
        } catch (RuntimeException e) {
            return storm;       // not known yet (the first frame in a world)
        }
    }

    private static com.mojang.blaze3d.textures.GpuTexture ownDepthTexture;
    private static com.mojang.blaze3d.textures.GpuTextureView ownDepthView;

    /**
     * The view of the depth buffer the world was really drawn with. VulkanMod overrides getDepthAttachment() to return
     * its own depth image but leaves getDepthAttachmentView() pointing at an unused, empty texture (puddles and fog
     * then never showed), so when the two disagree a view of the real one is made here.
     */
    private static com.mojang.blaze3d.textures.GpuTextureView depthView(net.minecraft.client.gl.Framebuffer target, com.mojang.blaze3d.systems.GpuDevice device) {
        var texture = target.getDepthAttachment();
        var view = target.getDepthAttachmentView();
        if (texture == null || (view != null && view.texture() == texture)) return view;
        if (ownDepthTexture != texture || ownDepthView == null || ownDepthView.isClosed()) {
            if (ownDepthView != null && !ownDepthView.isClosed()) ownDepthView.close();
            ownDepthView = device.createTextureView(texture);
            ownDepthTexture = texture;
        }
        return ownDepthView;
    }

    /** One full-screen pass of the storm shader. mode 0 = the world pass (needs depth), 1 = the colour grade. */
    private static void draw(MinecraftClient client, float mode) {
        try {
            var target = client.getFramebuffer();
            int w = target.textureWidth, h = target.textureHeight;
            var device = RenderSystem.getDevice();
            var depthView = depthView(target, device);
            if (depthView == null) return;
            GpuTextureView noise = StormNoise.view(device);
            if (noise == null) return;
            if (copy == null || copyWidth != w || copyHeight != h) {
                releaseCopy();
                copy = device.createTexture("Krovex storm copy", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING,
                        target.getColorAttachment().getFormat(), w, h, 1, 1);
                copyView = device.createTextureView(copy);
                if (VkCompat.ACTIVE) {
                    out = device.createTexture("Krovex storm out", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING,
                            target.getColorAttachment().getFormat(), w, h, 1, 1);
                    outView = device.createTextureView(out);
                }
                copyWidth = w;
                copyHeight = h;
            }
            int slot = mode < .5f ? 0 : 1;
            if (configs[slot] == null) configs[slot] = device.createBuffer(() -> "Krovex storm config", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, CONFIG_BYTES);

            float reflectivity = (float) Features.value(ID, "reflect", .85);
            float rain = client.world.getRainGradient(1f);
            boolean grading = Features.flag(ID, "grade", true);
            int tint = 0xFF3E6F86;       // a fixed cold storm blue: the theme colour must never tint the game
            int[] sky = skyColours(client);
            int[] mirror = slot == 0 ? mirrorColours(client, sky) : sky;
            GpuTextureView skyPicture = slot == 0 ? skyMap(device) : null;
            // VulkanMod builds every projection with a 0..1 depth range (zZeroToOne); the shader expects OpenGL's -1..1
            // (z = depth * 2 - 1), so there the clip z is remapped (z' = 2z - w), which keeps distances and fog right
            var toScreen = VkCompat.ACTIVE
                    ? new Matrix4d().m22(2).m32(-1).mul(new Matrix4d(projection)).mul(new Matrix4d(view))
                    : new Matrix4d(projection).mul(new Matrix4d(view));
            // the eye is not exactly at the camera position while the view bobs or tilts: everything is counted from the real eye
            var toWorld = new Matrix4d(toScreen).invert();
            double ex = toWorld.m20() / toWorld.m23(), ey = toWorld.m21() / toWorld.m23(), ez = toWorld.m22() / toWorld.m23();
            toScreen.translate(ex, ey, ez);
            toWorld.translateLocal(-ex, -ey, -ez);
            double pixel = 2.0 / h * Math.sqrt(toWorld.m10() * toWorld.m10() + toWorld.m11() * toWorld.m11() + toWorld.m12() * toWorld.m12());
            float time = (float) ((System.nanoTime() / 1e9) % 3600.0);

            boolean vkRoute = VkCompat.usable() && outView != null;   // VulkanMod: draw into out, depth sampled upside down (Extra.w = 2)
            var encoder = device.createCommandEncoder();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var data = Std140Builder.onStack(stack, CONFIG_BYTES)
                        // Ray: the way to a pixel (x: to the right edge, y: to the top edge, w: through the middle), per block of distance;
                        // its fourth numbers give 1 / distance from the depth, worked out here because the shader is not exact enough for it
                        .putVec4((float) toWorld.m00(), (float) toWorld.m01(), (float) toWorld.m02(), (float) (toWorld.m33() + toWorld.m23()))
                        .putVec4((float) toWorld.m10(), (float) toWorld.m11(), (float) toWorld.m12(), (float) (-2 * toWorld.m23()))
                        .putVec4((float) pixel, 0f, 0f, 0f)
                        .putVec4((float) toWorld.m30(), (float) toWorld.m31(), (float) toWorld.m32(), 0f)
                        .putMat4f(new Matrix4f(toScreen))
                        .putVec4((float) ((cameraPos.x + ex) % 4096.0), (float) (cameraPos.y + ey), (float) ((cameraPos.z + ez) % 4096.0), time)
                        .putVec4(coverage, reflectivity, storm, rain)
                        .putVec4((sky[0] >> 16 & 255) / 255f, (sky[0] >> 8 & 255) / 255f, (sky[0] & 255) / 255f, 1f)
                        .putVec4((sky[1] >> 16 & 255) / 255f, (sky[1] >> 8 & 255) / 255f, (sky[1] & 255) / 255f, 1f)
                        .putVec4((float) Features.value(ID, "sky", .35), (float) Features.value(ID, "haze", 1.0),
                                (float) Features.value(ID, "glow", .65), StormWeather.rain())
                        .putVec4(grading ? (float) Features.value(ID, "saturation", .65) : 1f, grading ? (float) Features.value(ID, "brightness", .95) : 1f,
                                grading ? (float) Features.value(ID, "contrast", 1.05) : 1f, grading ? (float) Features.value(ID, "tint", .30) : 0f)
                        .putVec4((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, mode)
                        // the world pass gets no "standing": the water must not know what the player does
                        .putVec4(slot == 0 ? 0f : standing, puddleRange(client), fogOpen, VkCompat.depthMissing() ? 1f : vkRoute ? 2f : 0f)
                        .putVec4((mirror[0] >> 16 & 255) / 255f, (mirror[0] >> 8 & 255) / 255f, (mirror[0] & 255) / 255f, skyPicture == null ? 0f : 1f)
                        .putVec4((mirror[1] >> 16 & 255) / 255f, (mirror[1] >> 8 & 255) / 255f, (mirror[1] & 255) / 255f, 1f)
                        .get();
                encoder.writeToBuffer(configs[slot].slice(), data);
            }
            FrameCopy.copy(encoder, target.getColorAttachmentView(), copyView);   // drawn, not copyTextureToTexture (a no-op on VulkanMod)
            GpuTextureView dest = target.getColorAttachmentView();
            boolean viaOut = vkRoute;
            if (viaOut) {
                if (!VkCompat.makeReadable(depthView.texture(), copy, StormNoise.texture(), skyPicture == null ? null : skyMap)) return;
                var depthOnly = VkCompat.depthOnlyView(depthView.texture());
                if (VkCompat.depthMissing()) return;
                if (depthOnly != null) depthView = depthOnly;
                dest = outView;
            }
            try (var pass = encoder.createRenderPass(() -> "Krovex storm", dest, OptionalInt.empty())) {
                pass.setPipeline(pipeline());
                pass.bindTexture("InSampler", copyView, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
                pass.bindTexture("DepthSampler", depthView, RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
                pass.bindTexture("SkySampler", skyPicture == null ? copyView : skyPicture, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
                pass.bindTexture("NoiseSampler", noise, RenderSystem.getSamplerCache().getRepeated(FilterMode.LINEAR, true));
                pass.setUniform("PuddleConfig", configs[slot]);
                pass.draw(0, 3);
            }
            if (viaOut) FrameCopy.copy(encoder, outView, target.getColorAttachmentView(), true);   // the third draw of the chain: flip it back
        } catch (RuntimeException | LinkageError e) {
            failed = true;      // a graphics problem must never crash the game: switch the effect off for this session
            storm = 0f;
            releaseCopy();
            if (skyMapView != null) skyMapView.close();
            if (skyMap != null) skyMap.close();
            skyMapView = null;
            skyMap = null;
            for (int i = 0; i < configs.length; i++) if (configs[i] != null) { configs[i].close(); configs[i] = null; }
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Storm shader disabled: {}", e.toString());
        }
    }

    /** Zenith and horizon colour of the sky that is showing: the active Krovex preset's own palette, or vanilla's by time of day. */
    private static int[] skyColours(MinecraftClient client) {
        SkyPreset preset = SkyRenderer.activeCustom();
        if (preset != null) {
            int[] colours = SkyRenderer.previewColors(preset.kind());
            return new int[] {colours[0], colours[2]};
        }
        long time = client.world.getTimeOfDay() % 24000L;
        float day = (float) Math.clamp(Math.cos((time - 6000L) / 24000.0 * 2 * Math.PI) * 1.6 + .55, .06, 1.0);
        float dull = 1f - client.world.getRainGradient(1f) * .55f;
        return new int[] {scale(0xFF3F74C8, day * dull), scale(0xFFB4D2F0, day * dull)};
    }

    private static int scale(int argb, float f) {
        int r = Math.round((argb >> 16 & 255) * f), g = Math.round((argb >> 8 & 255) * f), b = Math.round((argb & 255) * f);
        return 0xFF000000 | Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
    }

    private static void releaseCopy() {
        if (copyView != null) copyView.close();
        if (copy != null) copy.close();
        copyView = null;
        copy = null;
        if (outView != null) outView.close();
        if (out != null) out.close();
        outView = null;
        out = null;
    }
}
