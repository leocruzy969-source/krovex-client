package com.krovex.client.visuals;

import com.krovex.client.features.Features;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.sky.SkyRenderer;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * The Storm Shader's own falling weather: rain, snow, Krovex logos or the player's picture. Off unless "Falling weather" is on.
 * The pieces are real shapes in the world, drawn right after it with the depth of the blocks (hidden behind walls, never under a
 * roof), or, with "Flat on the screen", an overlay. {@link StormPieces} works out where they are, {@link StormGround} where they
 * land, {@link StormPicture} makes the pictures. They are drawn before the storm's colour grade, so they get its colours too.
 */
public final class StormWeather {
    public static final String ID = Puddles.ID;
    public static final String[] KINDS = {"Rain", "Snow", "Krovex logo", "My picture"};
    // the settings (module values of "puddles"); "rain" is the old key of the rain switch, so who had it on keeps it
    public static final String ON = "rain", KIND = "fall", AMOUNT = "fallamount", SPEED = "fallspeed", SIZE = "fallsize",
            DIRECTION = "falldir", WIND = "fallwind", OPACITY = "fallopacity", TUMBLE = "fallspin", OVERLAY = "falloverlay";

    private static final int MOST_INDICES = Math.max(StormPieces.MOST, StormPieces.MOST_CARD_QUADS) * 6;

    private StormWeather() {}

    /** What the weather asks the world. Its own interface so it can be tried without a game. */
    interface Place extends StormGround.Source {
        /** 0..1: daylight on things under the open sky (night is about .25). */
        float daylight(float tick);
        /** 0..1: how open to the sky the eye is; the storm's fog uses the same number. */
        float open(Vec3d eye);
    }

    static final class WorldPlace implements Place {
        final java.lang.ref.WeakReference<ClientWorld> of;     // weak: a world you left must not stay in memory
        private final BlockPos.Mutable pos = new BlockPos.Mutable();

        WorldPlace(ClientWorld world) { of = new java.lang.ref.WeakReference<>(world); }

        @Override public long column(int x, int z) {
            ClientWorld world = of.get();
            if (world == null) return StormGround.pack(-1e6f, 0, false);
            int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
            pos.set(x, y - 1, z);
            var block = world.getBlockState(pos);
            FluidState fluid = block.getFluidState();
            float solid = (float) block.getCollisionShape(world, pos).getMax(Direction.Axis.Y), wet = fluid.isEmpty() ? 0 : fluid.getHeight(world, pos);
            boolean water = wet > 0 && !(solid > wet);
            float part = water ? wet : solid > 0 ? Math.min(1, solid) : 1;       // a fence is 1.5 high only for walking
            pos.setY(y);
            var on = world.getBlockState(pos);                                   // snow layers are not in the height map
            if (on.isOf(net.minecraft.block.Blocks.SNOW)) { part = 1 + on.get(net.minecraft.block.SnowBlock.LAYERS) / 8f; water = false; }
            return StormGround.pack(y - 1 + part, world.getLightLevel(LightType.BLOCK, pos), water);
        }

        @Override public float daylight(float tick) {
            return MinecraftClient.getInstance().gameRenderer.getCamera().getEnvironmentAttributeInterpolator().get(EnvironmentAttributes.SKY_LIGHT_FACTOR_VISUAL, tick);
        }

        @Override public float open(Vec3d eye) {
            ClientWorld world = of.get();
            if (world == null) return 0f;
            return Math.clamp((world.getLightLevel(LightType.SKY, BlockPos.ofFloored(eye)) / 15f - .2f) / .5f, 0f, 1f);
        }
    }

    private static Place place;
    private static final StormPieces pieces = new StormPieces();
    private static final StormGround ground = new StormGround();
    private static final StormPieces.Clock clock = new StormPieces.Clock();
    private static final StormPieces.View view = new StormPieces.View();
    private static final StormPieces.Air air = new StormPieces.Air();
    private static long last;
    private static Vec3d eyeBefore;
    private static float shown;
    private static boolean failed;

    // ------------------------------------------------------------------ what others ask

    /** 0..1: how much RAIN the storm itself is showing (rings and ripples in the puddles follow it); 0 for snow, logos, pictures or off. */
    public static float rain() {
        if (failed || !Features.flag(ID, ON, false) || kind() != StormPieces.RAIN) return 0f;
        return Puddles.storm() * Math.min(1f, .35f + (float) Features.value(ID, AMOUNT, .5));
    }

    /**
     * 0..1: how much the game's own rain and snow step aside, because the storm's weather falls instead (they would look doubled).
     * Only the picture: the sound of the rain stays. 0 whenever the storm's weather is not on the screen.
     */
    public static float hidesVanilla() {
        return shown > 0 && System.nanoTime() - last < 500_000_000L ? shown : 0f;
    }

    // ------------------------------------------------------------------ settings

    public static final String NOTE = "Reflections mirror your sky. Falling weather shows with the storm and stays outside: nothing falls under a roof.";
    private static final String[] WINDS = {"North", "North-east", "East", "South-east", "South", "South-west", "West", "North-west"};

    /** Which of the settings below are shown now; changes when the list of controls does. */
    public static int shownControls() { return !Features.flag(ID, ON, false) ? -1 : kind(); }

    /** The falling weather part of the Storm Shader's settings. Without {@code all}: only what matters for what falls now. */
    public static void controls(List<ModuleSpecs.Control> l, boolean all) {
        l.add(new ModuleSpecs.Flag("Falling weather", ON, false));
        int shown = shownControls();
        if (!all && shown < 0) return;
        boolean card = shown >= StormPieces.LOGO;
        l.add(new ModuleSpecs.Pick("What falls", KIND, KINDS));
        if (all || shown == StormPieces.PICTURE) l.add(new ModuleSpecs.Buttons(new String[] {"Choose picture"}, new Runnable[] {StormPicture::choose}));
        l.add(new ModuleSpecs.Slider("Amount", AMOUNT, .05, 1, .5, .05, StormWeather::percent));
        l.add(new ModuleSpecs.Slider("Falling speed", SPEED, .25, 3, 1, .05, StormWeather::times));
        l.add(new ModuleSpecs.Slider("Size", SIZE, .4, 3, 1, .05, StormWeather::times));
        l.add(new ModuleSpecs.Slider("Wind", WIND, 0, 1, .25, .05, StormWeather::percent));
        l.add(new ModuleSpecs.Slider("Wind blows to", DIRECTION, 0, 355, 45, 5, StormWeather::direction));
        l.add(new ModuleSpecs.Slider("Visibility", OPACITY, .1, 1, 1, .05, StormWeather::percent));
        if (all || card) l.add(new ModuleSpecs.Flag("Tumble while falling", TUMBLE, true));
        l.add(new ModuleSpecs.Flag("Flat on the screen (overlay)", OVERLAY, false));
    }

    private static String percent(double v) { return Math.round(v * 100) + "%"; }
    private static String times(double v) { return String.format(Locale.ROOT, "%.2fx", v); }
    /** 0 = north, 90 = east, as on a compass. */
    static String direction(double v) { return WINDS[(int) Math.round(v / 45) & 7] + " " + Math.round(v) + "\u00b0"; }

    private static int kind() { return Math.clamp(Math.round(Features.value(ID, KIND, 0)), 0, KINDS.length - 1); }

    // ------------------------------------------------------------------ a frame

    /** Called when the world is finished, before the hand: the pieces falling in the world. */
    public static void world(RenderTickCounter ticks) {
        var client = MinecraftClient.getInstance();
        float tick = ticks == null ? 1 : ticks.getTickProgress(false), storm = Puddles.storm() * seen(client, tick);
        if (failed || storm < .02f || client.world == null || !Features.flag(ID, ON, false)) {
            shown = 0;
            last = 0;
            return;
        }
        try {
            draw(client, storm, client.isPaused(), tick);
            shown = Math.min(1, storm * 1.5f);
        } catch (RuntimeException | LinkageError e) {      // never crash the game over some rain: off for this session
            failed = true;
            shown = 0;
            free();
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Falling storm weather disabled: {}", e.toString());
        }
    }

    /** 0 when the game itself hides the world: head in lava or powder snow, Blindness, Darkness (and no overlay rain under water). */
    private static float seen(MinecraftClient client, float tick) {
        var camera = client.gameRenderer.getCamera();
        var in = camera.getSubmersionType();
        if (in == net.minecraft.block.enums.CameraSubmersionType.LAVA || in == net.minecraft.block.enums.CameraSubmersionType.POWDER_SNOW
                || in == net.minecraft.block.enums.CameraSubmersionType.WATER && Features.flag(ID, OVERLAY, false)) return 0f;
        if (!(camera.getFocusedEntity() instanceof net.minecraft.entity.LivingEntity e)) return 1f;
        return 1f - Math.clamp(Math.max(e.getEffectFadeFactor(net.minecraft.entity.effect.StatusEffects.BLINDNESS, tick),
                e.getEffectFadeFactor(net.minecraft.entity.effect.StatusEffects.DARKNESS, tick)), 0f, 1f);
    }

    private static void draw(MinecraftClient client, float storm, boolean paused, float tick) {
        boolean calm = KxPrefs.get().reduceAnimations;
        int kind = kind();
        var look = new StormPieces.Look(kind, value(AMOUNT, .5, 0, 1), value(SPEED, 1, .1, 5), value(SIZE, 1, .2, 5),
                (float) Math.toRadians(Features.value(ID, DIRECTION, 45)), value(WIND, .25, 0, 1), value(OPACITY, 1, 0, 1), !calm && Features.flag(ID, TUMBLE, true));
        if (look.amount() <= 0 || look.opacity() <= 0) return;
        boolean overlay = Features.flag(ID, OVERLAY, false), card = kind >= StormPieces.LOGO;
        StormPicture.Card picture = !card ? null : kind == StormPieces.LOGO ? StormPicture.logo() : StormPicture.own();
        if (card && picture == null) return;                // still being drawn or read
        if (place == null || place instanceof WorldPlace w && w.of.get() != client.world) { place = new WorldPlace(client.world); eyeBefore = null; }

        // the camera
        var target = client.getFramebuffer();
        Matrix4f turn = Puddles.viewMatrix(), lens = Puddles.projectionMatrix();
        Vec3d eye = Puddles.cameraPos();
        long now = System.nanoTime();
        double dt = last == 0 ? 0 : Math.min(.1, (now - last) / 1e9);
        last = now;
        view.x = eye.x;
        view.y = eye.y;
        view.z = eye.z;
        view.rx = turn.m00();
        view.ry = turn.m10();
        view.rz = turn.m20();
        view.ux = turn.m01();
        view.uy = turn.m11();
        view.uz = turn.m21();
        view.fx = -turn.m02();
        view.fy = -turn.m12();
        view.fz = -turn.m22();
        view.pixel = 2 / Math.max(.1f, Math.abs(lens.m11())) / Math.max(1, target.textureHeight);
        speed(eye, dt);
        if (!paused) clock.step(look, dt, view);

        // the light
        float day = Math.clamp(place.daylight(tick), 0f, 1f);
        air.storm = storm;
        air.light = .26f + .74f * day;
        float open = place.open(eye), fog = (float) Features.value(ID, "haze", 1.0) * open * (.8f + .2f * storm);
        air.fog = .075f * fog * fog + .01f * fog;           // as thick as the fog in post/puddles.fsh
        colour();

        long start = System.nanoTime();
        if (overlay) {
            float aspect = target.textureWidth / (float) Math.max(1, target.textureHeight);
            view.pixel = 2f / Math.max(1, target.textureHeight);
            matrix.identity().m00(1 / aspect).m22(0);
            pieces.overlay(look, view, clock, air, aspect, picture);
        } else {
            matrix.set(lens).mul(turn);
            matrix.get(view.m);
            ground.begin(place, now / 1_000_000L);
            switch (kind) {
                case StormPieces.RAIN -> pieces.rain(look, view, clock, air, ground);
                case StormPieces.SNOW -> pieces.snow(look, view, clock, air, ground);
                default -> pieces.cards(look, view, clock, air, ground, picture);
            }
        }
        spent = System.nanoTime() - start;
        if (pieces.quads > 0) send(target, card, overlay, picture);
    }

    /** Nanoseconds the last frame needed to work out the pieces (for tests). */
    static long spent;

    private static float value(String key, double def, double least, double most) { return (float) Math.clamp(Features.value(ID, key, def), least, most); }

    /** The camera's own speed, a little smoothed: rain leans toward you when you run or fly. */
    private static void speed(Vec3d eye, double dt) {
        if (dt > 0 && eyeBefore != null) {
            double x = (eye.x - eyeBefore.x) / dt, y = (eye.y - eyeBefore.y) / dt, z = (eye.z - eyeBefore.z) / dt, s = Math.sqrt(x * x + y * y + z * z);
            double k = s > 80 ? 0 : s > 32 ? 32 / s : 1;    // a teleport is not a speed
            float ease = (float) (1 - Math.exp(-dt * 7));
            view.vx += (float) (x * k - view.vx) * ease;
            view.vy += (float) (y * k - view.vy) * ease;
            view.vz += (float) (z * k - view.vz) * ease;
        }
        eyeBefore = eye;
    }

    /** Rain and snow take on some of the sky's colour, brighter than the sky itself so they can be seen against it. */
    private static void colour() {
        float r = .74f, g = .80f, b = .88f;
        var preset = SkyRenderer.activeCustom();
        if (preset != null) {
            int[] c = SkyRenderer.previewColors(preset.kind());
            float hr = (c[1] >> 16 & 255) + (c[2] >> 16 & 255), hg = (c[1] >> 8 & 255) + (c[2] >> 8 & 255), hb = (c[1] & 255) + (c[2] & 255), most = Math.max(60, Math.max(hr, Math.max(hg, hb)));
            r = r * .62f + .36f * hr / most;
            g = g * .62f + .36f * hg / most;
            b = b * .62f + .36f * hb / most;
        }
        air.r = r * air.light;
        air.g = g * air.light;
        air.b = b * air.light;
    }

    // ------------------------------------------------------------------ on the graphics card

    private static final BlendFunction OVER = new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ZERO, DestFactor.ONE);
    private static final RenderPipeline[] PIPELINES = new RenderPipeline[4];
    private static final Matrix4f matrix = new Matrix4f();
    private static final GpuBuffer[] corners = new GpuBuffer[3], numbers = new GpuBuffer[3];
    private static int turn;
    private static GpuTexture texture;
    private static GpuTextureView textureView;
    private static GpuSampler sampler;
    private static StormPicture.Card sent;

    private static RenderPipeline pipeline(boolean card, boolean overlay) {
        int i = (card ? 1 : 0) + (overlay ? 2 : 0);
        if (PIPELINES[i] == null) {
            var b = RenderPipeline.builder()
                    .withLocation(Identifier.of("krovex-client", "pipeline/storm_" + (card ? "card" : "fall") + (overlay ? "_flat" : "")))
                    .withVertexShader(Identifier.of("krovex-client", "core/storm_fall"))
                    .withFragmentShader(Identifier.of("krovex-client", card ? "core/storm_card" : "core/storm_fall"))
                    .withUniform("KrovexFall", UniformType.UNIFORM_BUFFER);
            if (card) b.withSampler("PictureSampler");
            var made = b.withBlend(OVER)
                    .withDepthTestFunction(overlay ? DepthTestFunction.NO_DEPTH_TEST : DepthTestFunction.LEQUAL_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withCull(false)
                    .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, VertexFormat.DrawMode.QUADS)
                    .build();
            if (!RenderSystem.getDevice().precompilePipeline(made).isValid()) throw new IllegalStateException(made.getLocation() + " does not work here");
            PIPELINES[i] = made;
        }
        return PIPELINES[i];
    }

    private static void send(net.minecraft.client.gl.Framebuffer target, boolean card, boolean overlay, StormPicture.Card picture) {
        var device = RenderSystem.getDevice();
        var encoder = device.createCommandEncoder();
        var pipeline = pipeline(card, overlay);
        if (card) picture(encoder, picture);
        // everything is sent before the pass opens, and never into a buffer the graphics card may still be reading
        turn = (turn + 1) % corners.length;
        ByteBuffer data = pieces.data();
        if (corners[turn] == null || corners[turn].size() < data.remaining()) {
            if (corners[turn] != null) corners[turn].close();
            corners[turn] = device.createBuffer(() -> "Krovex storm pieces", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(1 << 17, data.remaining() * 5L / 4));
        }
        encoder.writeToBuffer(corners[turn].slice(0, data.remaining()), data);
        if (numbers[turn] == null) numbers[turn] = device.createBuffer(() -> "Krovex storm pieces view", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 64L);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            encoder.writeToBuffer(numbers[turn].slice(), Std140Builder.onStack(stack, 64).putMat4f(matrix).get());
        }
        var quads = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer index = quads.getIndexBuffer(MOST_INDICES);
        try (var pass = encoder.createRenderPass(() -> "Krovex storm weather", target.getColorAttachmentView(), OptionalInt.empty(), target.getDepthAttachmentView(), OptionalDouble.empty())) {
            pass.setPipeline(pipeline);
            pass.setUniform("KrovexFall", numbers[turn]);
            if (card) pass.bindTexture("PictureSampler", textureView, sampler);
            pass.setVertexBuffer(0, corners[turn]);
            pass.setIndexBuffer(index, quads.getIndexType());
            pass.drawIndexed(0, 0, pieces.quads * 6, 1);
        }
    }

    /** Sends the picture with its smaller copies, once. */
    private static void picture(CommandEncoder encoder, StormPicture.Card picture) {
        if (picture == sent && textureView != null) return;
        var device = RenderSystem.getDevice();
        if (textureView != null) textureView.close();
        if (texture != null) texture.close();
        texture = device.createTexture("Krovex storm picture", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, StormPicture.SIZE, StormPicture.SIZE, 1, StormPicture.LEVELS);
        textureView = device.createTextureView(texture);
        for (int l = 0; l < StormPicture.LEVELS; l++) {
            int size = StormPicture.SIZE >> l;
            int[] px = picture.levels()[l];
            try (NativeImage img = new NativeImage(size, size, false)) {
                for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) img.setColorArgb(x, y, px[y * size + x]);
                encoder.writeToTexture(texture, img, l, 0, 0, 0, size, size, 0, 0);
            }
        }
        if (sampler == null) sampler = device.createSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR,
                Math.min(4, device.getMaxSupportedAnisotropy()), OptionalDouble.of(StormPicture.LEVELS - 1));
        sent = picture;
    }

    private static void free() {
        try {
            for (int i = 0; i < corners.length; i++) {
                if (corners[i] != null) corners[i].close();
                if (numbers[i] != null) numbers[i].close();
                corners[i] = numbers[i] = null;
            }
            if (textureView != null) textureView.close();
            if (texture != null) texture.close();
            if (sampler != null) sampler.close();
        } catch (RuntimeException ignored) { }
        textureView = null;
        texture = null;
        sampler = null;
        sent = null;
    }
}
