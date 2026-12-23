package com.krovex.client.lobby;

import com.krovex.client.lobby.LobbyLook.Pass;
import com.krovex.client.lobby.LobbyLook.Sizes;
import com.krovex.client.lobby.things.LobbyThings;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPreviews;
import com.krovex.client.sky.SkyWindow;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.GpuQuery;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.InactivityFpsLimiter.LimitReason;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws one lobby frame on the graphics card: the painted sky, what the water mirrors, the blocks with their baked light, people,
 * water, the air, the blur of the lens and a last pass into a picture as big as the window, which is then laid over the
 * screen. All numbers come from {@link LobbyLook}, {@link LobbyGeometry} and {@link LobbyAir}. Throws when something does not work here;
 * {@link LobbyStage} then gives up for the session.
 */
final class LobbyRenderer {
    private static final boolean VULKAN = FabricLoader.getInstance().isModLoaded("vulkanmod");
    private static final Identifier ID = Identifier.of("krovex-client", "lobby_title");
    private static final int BLOCK = 256;                   // room for one uniform block (they must start at multiples of this)
    private static final int FIRES = 2 + Pass.values().length, PARTS = FIRES + 2;       // the block with the fires is two of them long
    /** The most quads of one draw call: the game's shared list of corner numbers never has to be longer than this. */
    private static final int RUN = 16384;

    /** A place ready to go to the graphics card; one that nobody shows any more must be given back with {@link #free}. {@code packs} = the resource packs it was made with, {@code props} = where the pictures of moving things start in the atlas. */
    record Loaded(String key, LobbyScene scene, LobbyGround ground, LobbyGeometry.Blocks blocks, LobbyAtlas atlas, int props, Object packs) {
        /** The same with this object of its scene. */
        Loaded with(LobbyScene s) { return new Loaded(key, s, ground, blocks, atlas, props, packs); }

        /** Frees the vertices and pictures, which are outside the Java heap. */
        void free() {
            blocks.free();
            atlas.free();
        }
    }

    // ------------------------------------------------------------------ loading (any thread)

    /** Reads a place and the block pictures of the packs in use; null when there is none with this key. */
    static Loaded load(String key, LobbyFiles files, Object packs) throws java.io.IOException {
        LobbyPlaces.Loaded place = LobbyPlaces.load(key, files);
        return place == null ? null : load(key, place, files, packs);
    }

    /** The second half of it: pictures and vertices of a place that is there already. */
    static Loaded load(String key, LobbyPlaces.Loaded place, LobbyFiles files, Object packs) {
        LobbyMesh mesh = place.mesh();
        String[] props = LobbyThings.TEXTURES, names = java.util.Arrays.copyOf(mesh.textures, mesh.textures.length + props.length);
        int[] tints = java.util.Arrays.copyOf(mesh.tints, names.length);
        System.arraycopy(props, 0, names, mesh.textures.length, props.length);
        java.util.Arrays.fill(tints, mesh.tints.length, tints.length, 0xFFFFFF);
        LobbyAtlas atlas = new LobbyAtlas(names, tints, name -> LobbyPictures.read(files, name));
        try {
            return new Loaded(key, place.scene(), place.ground(), LobbyGeometry.blocks(mesh, atlas, place.scene().play), atlas, mesh.textures.length, packs);
        } catch (Throwable e) {
            atlas.free();
            throw e;
        }
    }

    /** Something that is another object after the resource packs changed (then the scene is loaded again with the new pictures); null = the game is still loading. */
    static Object packs() {
        try {
            return MinecraftClient.getInstance().getTextureManager().getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE).getGlTexture();
        } catch (IllegalStateException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ on the graphics card

    private static final class Holder extends net.minecraft.client.texture.AbstractTexture {
        void set(GpuTexture t, GpuTextureView v, GpuSampler s) { glTexture = t; glTextureView = v; sampler = s; }
        @Override public void close() { }
    }

    /** A picture that is drawn into. */
    private static final class Target implements AutoCloseable {
        final GpuTexture color;
        final GpuTextureView view;
        GpuTexture depth;
        GpuTextureView depthView;

        Target(String name, int w, int h, boolean withDepth) {
            color = make(name, TextureFormat.RGBA8, w, h);
            view = RenderSystem.getDevice().createTextureView(color);
            if (withDepth) deepen();
        }

        private static GpuTexture make(String name, TextureFormat format, int w, int h) {
            return RenderSystem.getDevice().createTexture("Krovex lobby " + name, GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, format, w, h, 1, 1);
        }

        /** Gives it a depth. */
        void deepen() {
            depth = make("depth", TextureFormat.DEPTH32, color.getWidth(0), color.getHeight(0));
            depthView = RenderSystem.getDevice().createTextureView(depth);
        }

        boolean fits(int w, int h, boolean withDepth) { return color.getWidth(0) == w && color.getHeight(0) == h && depth != null == withDepth; }

        @Override public void close() {
            view.close();
            color.close();
            if (depth == null) return;
            depthView.close();
            depth.close();
        }
    }

    /** A picture that is only read; what it is made from is not kept. */
    private static final class Picture implements AutoCloseable {
        final GpuTexture texture;
        final GpuTextureView view;

        Picture(String name, int w, int h) {
            var device = RenderSystem.getDevice();
            texture = device.createTexture("Krovex lobby " + name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, w, h, 1, 1);
            view = device.createTextureView(texture);
        }

        /** Sends it: {@code argb} row by row, the last one first when {@code turned}. */
        void send(int[] argb, boolean turned) {
            int w = texture.getWidth(0), h = texture.getHeight(0);
            try (NativeImage img = new NativeImage(w, h, false)) {
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setColorArgb(x, turned ? h - 1 - y : y, argb[y * w + x]);
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, img);
            }
        }

        @Override public void close() {
            view.close();
            texture.close();
        }
    }

    private Loaded shown;
    private GpuBuffer blocks, uniforms;
    private GpuTexture atlas;
    private GpuTextureView atlasView;
    private GpuSampler atlasSampler;
    private int[] runs;                                     // pieces of the place the camera sees (see LobbyGeometry.runs)
    private int[] frameOf;                                  // the frame every moving tile shows now
    private final GpuBuffer[] moving = new GpuBuffer[3];    // people, shadows and air: another buffer every frame
    private int turn;
    private ByteBuffer vertices;                            // the same on our side
    private Sizes sizes;
    /**
     * The scene and the finished picture are always there, the others only while something needs them. {@code sky} is null when
     * the sky is painted into {@code out}: it is read before that gets the finished picture. {@code half} is what the water
     * mirrors (then it has a depth), and after the scene is drawn the small copy for the blur.
     */
    private Target scene, out, sky, half, blur, pageA, pageB;
    /** The full scene picture on its way back after a page: colours in one frame, depth in the next, so that neither takes long. */
    private Target back;
    private int halfUsed, blurUsed, pageUsed;               // the last frame that needed them
    private Holder holder;

    private static final class Person {
        final Picture picture = new Picture("person", FigureMesh.TEX, FigureMesh.TEX);
        int version = -1, seen;
    }
    private final Map<FigureMesh, Person> figures = new IdentityHashMap<>();
    private int frame;

    /** Sends a loaded scene to the graphics card in place of the one before; its big data is freed, also when that fails. */
    void use(Loaded next) {
        quality = 1;                                       // another place may be lighter: it goes down again by itself
        slow = 0;
        pace.start();
        var device = RenderSystem.getDevice();
        dropScene();
        LobbyAtlas a = next.atlas();
        try {
            blocks = device.createBuffer(() -> "Krovex lobby blocks", GpuBuffer.USAGE_VERTEX, next.blocks().data());
            atlas = device.createTexture("Krovex lobby pictures", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, a.width, a.height, 1, LobbyAtlas.LEVELS);
            atlasView = device.createTextureView(atlas);
            var encoder = device.createCommandEncoder();
            for (int l = 0; l < LobbyAtlas.LEVELS; l++) tile(encoder, a.levels[l], a.width >> l, a.height >> l, l, 0, 0);
        } finally {
            next.free();
        }
        frameOf = new int[a.moving.size()];
        if (atlasSampler == null) {
            atlasSampler = device.createSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST,
                    Math.min(4, device.getMaxSupportedAnisotropy()), OptionalDouble.of(LobbyAtlas.LEVELS - 1));
        }
        shown = new Loaded(next.key(), next.scene(), null, next.blocks().sent(), a, next.props(), next.packs());
        runs = new int[next.blocks().from().length * 2];
    }

    private void tile(CommandEncoder encoder, ByteBuffer px, int w, int h, int level, int x, int y) {
        // only a view of the bytes: closing it would free memory that is not its own
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, w, h, false, MemoryUtil.memAddress(px));
        encoder.writeToTexture(atlas, img, level, 0, x, y, w, h, 0, 0);
        java.lang.ref.Reference.reachabilityFence(px);
    }

    // ------------------------------------------------------------------ the sky's picture and its light

    private Picture picture;                              // of a sky no shader paints
    private String pictureFor, shownSky, lightFor;
    private final float[] light = LobbyLook.FIRST_LIGHT.clone();
    private float[] lightGoal;
    private boolean lit;
    private float fade = 1;
    private double flow = 20;

    /** The light of the sky now (see {@link LobbyLook#lightOf}). */
    private void light(SkyPreset preset, float dt, boolean reduced) {
        String id = SkyPreviews.id(preset);
        if (!id.equals(lightFor)) {
            int[] px = SkyPreviews.pixels(preset);
            if (px != null) { lightGoal = LobbyLook.lightOf(px, SkyPreviews.W, SkyPreviews.H); lightFor = id; }
        }
        if (lightGoal == null) return;
        float k = !lit || reduced ? 1 : 1 - (float) Math.exp(-dt * 4);
        for (int i = 0; i < light.length; i++) light[i] += (lightGoal[i] - light[i]) * k;
        lit = true;
    }

    /** Paints the sky for this camera, or finds its preview picture; null while there is neither. */
    private GpuTextureView sky(SkyPreset preset, float dt, float[] axes, boolean reduced) {
        if (!preset.id().equals(shownSky)) { fade = shownSky == null || reduced ? 1 : 0; shownSky = preset.id(); flow = 20; }
        if (preset.animationEnabled()) flow += dt * (preset.lowMotion() ? Math.min(.25f, preset.animationSpeed()) : preset.animationSpeed());
        GpuTextureView from = null;
        GpuTextureView to = sky == null ? out.view : sky.view;
        if (SkyWindow.viewLive(preset) && SkyWindow.draw(preset, to, flow, axes)) from = to;
        else {
            int[] px = SkyPreviews.pixels(preset);
            if (px != null && !SkyPreviews.id(preset).equals(pictureFor)) {
                if (picture == null) picture = new Picture("sky picture", SkyPreviews.W, SkyPreviews.H);
                int[] solid = px.clone();
                for (int i = 0; i < solid.length; i++) solid[i] |= 0xFF000000;
                picture.send(solid, !VULKAN);              // stored bottom-up like a picture that was drawn, so that both are read the same way
                pictureFor = SkyPreviews.id(preset);
            }
            if (picture != null && SkyPreviews.id(preset).equals(pictureFor)) from = picture.view;
        }
        if (from != null) fade = Math.min(1, fade + dt / .6f);
        return from;
    }

    // ------------------------------------------------------------------ pipelines

    private static final BlendFunction OVER = new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ZERO, DestFactor.ONE);
    private static final BlendFunction SOFT = new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ZERO, DestFactor.ONE);

    private static final RenderPipeline SOLID = world("solid", "lobby", "lobby").withoutBlend().withDepthWrite(true).build();
    /** Water and glass a second time, only for how blurry they are and their depth. */
    private static final RenderPipeline MARK = world("mark", "lobby", "lobby").withoutBlend().withColorWrite(false, true).withDepthWrite(true).build();
    private static final RenderPipeline CLEAR = world("clear", "lobby", "lobby_clear").withSampler("SkySampler").withSampler("MirrorSampler")
            .withBlend(OVER).withDepthWrite(false).build();
    private static final RenderPipeline AIR = RenderPipeline.builder().withLocation(Identifier.of("krovex-client", "pipeline/lobby_air"))
            .withVertexShader(Identifier.of("krovex-client", "core/lobby_air")).withFragmentShader(Identifier.of("krovex-client", "core/lobby_air"))
            .withUniform("KrovexLobby", UniformType.UNIFORM_BUFFER).withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST).withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, VertexFormat.DrawMode.QUADS).withBlend(SOFT).withDepthWrite(false).build();
    private static final RenderPipeline SKY = post("sky", "SkySampler"), DOWN = post("down", "SceneSampler"), BLUR = post("blur", "HalfSampler"),
            PAGE = post("page", "FromSampler"), FINISH = post("finish", "SceneSampler", "BlurSampler", "PageSampler");
    private static final RenderPipeline[] ALL = {SOLID, MARK, CLEAR, AIR, SKY, DOWN, BLUR, PAGE, FINISH};
    private boolean checked;

    private static RenderPipeline.Builder world(String name, String vertex, String fragment) {
        return RenderPipeline.builder().withLocation(Identifier.of("krovex-client", "pipeline/lobby_" + name))
                .withVertexShader(Identifier.of("krovex-client", "core/" + vertex)).withFragmentShader(Identifier.of("krovex-client", "core/" + fragment))
                .withSampler("BlockSampler").withUniform("KrovexLobby", UniformType.UNIFORM_BUFFER).withUniform("KrovexLobbyFires", UniformType.UNIFORM_BUFFER)
                .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST).withCull(false)
                .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, VertexFormat.DrawMode.QUADS);
    }

    private static RenderPipeline post(String name, String... samplers) {
        var b = RenderPipeline.builder().withLocation(Identifier.of("krovex-client", "pipeline/lobby_post_" + name))
                .withVertexShader(Identifier.of("krovex-client", "core/grade_quad")).withFragmentShader(Identifier.of("krovex-client", "post/lobby_" + name));
        for (String s : samplers) b.withSampler(s);
        return b.withUniform("KrovexLobbyPost", UniformType.UNIFORM_BUFFER).withoutBlend().withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false).withCull(false).withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES).build();
    }

    // ------------------------------------------------------------------ a frame

    /** What one frame needs to know. */
    record Frame(SkyPreset sky, LobbyCam cam, List<FigureMesh> people, PropMesh props, LobbyFx fx, double seconds, float dt, float page, float pageLight, float bright, boolean reduced) {}

    /** Draws a frame into the {@code out} picture and lays that over the window. */
    void draw(DrawContext ctx, Frame f) {
        var window = MinecraftClient.getInstance().getWindow();
        var device = RenderSystem.getDevice();
        if (!checked) for (RenderPipeline p : ALL) if (!device.precompilePipeline(p).isValid()) throw new IllegalStateException(p.getLocation() + " is not valid here");
        checked = true;
        targets(Math.max(16, window.getFramebufferWidth()), Math.max(16, window.getFramebufferHeight()), f.page() >= COVERED);
        if (timed == null) timed = String.valueOf(device.getBackendName()).toLowerCase(java.util.Locale.ROOT).contains("opengl");
        if (!timed && covered <= REST) watch();
        GpuQuery timer = timed ? timer(device.createCommandEncoder()) : null;
        try {
            paint(device, f);
        } finally {
            stop(device.createCommandEncoder(), timer);     // left running it would break the game's own measuring
        }

        var m = ctx.getMatrices();                          // the title's Kx frame: one unit is already one pixel of the window
        m.pushMatrix();
        m.scale(sizes.w() / 1000f, sizes.h() / 1000f);
        ctx.drawTexturedQuad(ID, 0, 0, 1000, 1000, 0f, 1f, VULKAN ? 0f : 1f, VULKAN ? 1f : 0f);      // stored bottom-up, except on VulkanMod
        m.popMatrix();
    }

    private void paint(GpuDevice device, Frame f) {
        LobbyScene place = shown.scene();
        LobbyCam cam = f.cam();
        float aspect = sizes.w() / (float) sizes.h(), water = shown.blocks().water();
        light(f.sky(), f.dt(), f.reduced());
        GpuTextureView behind = sky(f.sky(), f.dt(), LobbyLook.sky(cam, place.play, aspect), f.reduced());
        boolean wet = !Float.isNaN(water) && cam.ey() > water, blurred = cam.blur() > .01f && f.page() < COVERED, paged = f.page() > .001f;
        if (wet || blurred) {
            half = fit(half, "half", sizes.halfW(), sizes.halfH(), !Float.isNaN(water));
            halfUsed = frame;
        }
        if (blurred) {
            blur = fit(blur, "blur", sizes.halfW(), sizes.halfH(), false);
            blurUsed = frame;
        }
        if (paged) {
            pageA = fit(pageA, "page", sizes.pageW(), sizes.pageH(), false);
            pageB = fit(pageB, "page 2", sizes.pageW(), sizes.pageH(), false);
            pageUsed = frame;
        }

        var encoder = device.createCommandEncoder();
        // everything is sent before the first pass: VulkanMod runs all uploads of a frame first anyway
        double t = f.reduced() ? 0 : f.seconds();
        if (uniforms == null) uniforms = device.createBuffer(() -> "Krovex lobby numbers", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, BLOCK * PARTS);
        ByteBuffer numbers = MemoryUtil.memCalloc((int) uniforms.size());
        try {
            write(numbers, 0, LobbyLook.world(cam, aspect, t, light, place.haze, wet ? water : Float.NaN, false, VULKAN));
            write(numbers, 1, LobbyLook.world(cam, aspect, t, light, place.haze, wet ? water : Float.NaN, wet, VULKAN));
            float skyShown = behind == null ? 0 : fade * fade * (3 - 2 * fade);
            for (Pass p : Pass.values()) write(numbers, 2 + p.ordinal(), LobbyLook.post(p, sizes, cam, f.page(), f.pageLight(), f.bright(), blurred, skyShown, light, VULKAN));
            write(numbers, FIRES, LobbyLook.fires(place.fires, place.fireLevel));
            encoder.writeToBuffer(uniforms.slice(), numbers);
        } finally {
            MemoryUtil.memFree(numbers);
        }
        for (int i = 0; i < frameOf.length; i++) {
            var m = shown.atlas().moving.get(i);
            int want = f.reduced() ? m.order()[0] : m.frame(f.seconds());
            if (want == frameOf[i]) continue;
            frameOf[i] = want;
            for (int l = 0; l < LobbyAtlas.LEVELS; l++) tile(encoder, m.pixels(want, l), m.cell() >> l, m.cell() >> l, l, m.x() >> l, m.y() >> l);
        }
        List<Drawn> people = new ArrayList<>();
        int room = (f.people().size() + LobbyAir.MOST + LobbyFx.MOST + f.props().quads) * 4;
        for (FigureMesh p : f.people()) room += p.count;
        ByteBuffer v = room(room * LobbyGeometry.VERTEX);
        int quads = 0;
        for (FigureMesh p : f.people()) {
            if (p.count < 4 || p.alpha <= 0) continue;
            LobbyGeometry.person(v, p);
            people.add(new Drawn(picture(p), quads, p.count / 4));
            quads += p.count / 4;
        }
        if (f.props().quads > 0) {
            LobbyGeometry.props(v, f.props(), shown.atlas(), shown.props());
            people.add(new Drawn(atlasView, quads, f.props().quads));
            quads += f.props().quads;
        }
        int shadowsAt = quads, shadows = LobbyGeometry.shadows(v, f.people(), .01f, .012f, .03f), airAt = shadowsAt + shadows;
        int air = LobbyAir.write(v, place, cam, t, light, f.reduced()) + f.fx().write(v, cam, light);
        GpuBuffer live = send(device, encoder, v.flip());
        forget();
        var quadIndices = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer index = quadIndices.getIndexBuffer(RUN * 6);
        var indexType = quadIndices.getIndexType();
        GpuSampler linear = RenderSystem.getSamplerCache().get(FilterMode.LINEAR), sharp = RenderSystem.getSamplerCache().get(FilterMode.NEAREST);
        int solid = shown.blocks().solid(), clear = shown.blocks().clear();
        Matrix4f view = LobbyLook.matrix(cam, aspect, false, 0);

        if (wet) try (var pass = encoder.createRenderPass(() -> "Krovex lobby mirror", half.view, OptionalInt.of(0), half.depthView, OptionalDouble.of(1))) {
            pass.setPipeline(SOLID);
            pass.setUniform("KrovexLobby", part(1));
            pass.setUniform("KrovexLobbyFires", uniforms.slice((long) FIRES * BLOCK, 2 * BLOCK));
            pass.setIndexBuffer(index, indexType);
            blocks(pass, LobbyLook.matrix(cam, aspect, true, water), water);
            people(pass, live, people, sharp);
        }
        readable(sky == null ? out : sky, half);
        try (var pass = encoder.createRenderPass(() -> "Krovex lobby", scene.view, OptionalInt.of(0xFF000000), scene.depthView, OptionalDouble.of(1))) {
            pass.setPipeline(SKY);
            pass.setUniform("KrovexLobbyPost", part(2 + Pass.SKY.ordinal()));
            pass.bindTexture("SkySampler", behind == null ? atlasView : behind, linear);
            pass.draw(0, 3);

            pass.setPipeline(SOLID);
            pass.setUniform("KrovexLobby", part(0));
            pass.setUniform("KrovexLobbyFires", uniforms.slice((long) FIRES * BLOCK, 2 * BLOCK));
            pass.setIndexBuffer(index, indexType);
            blocks(pass, view, -Float.MAX_VALUE);
            if (shadows > 0) {
                pass.setPipeline(AIR);
                pass.setVertexBuffer(0, live);
                quads(pass, shadowsAt, shadows);
                pass.setPipeline(SOLID);
            }
            people(pass, live, people, sharp);
            if (clear > 0) {
                pass.setPipeline(CLEAR);
                pass.bindTexture("SkySampler", behind == null ? atlasView : behind, linear);
                pass.bindTexture("MirrorSampler", half == null ? atlasView : half.view, linear);        // only read when there is a mirror picture
                pass.bindTexture("BlockSampler", atlasView, atlasSampler);
                pass.setVertexBuffer(0, blocks);
                quads(pass, solid, clear);
                pass.setPipeline(MARK);
                quads(pass, solid, clear);
            }
            if (air > 0) {
                pass.setPipeline(AIR);
                pass.setVertexBuffer(0, live);
                quads(pass, airAt, air);
            }
        }
        readable(scene);
        if (blurred) {
            pass(encoder, Pass.DOWN, DOWN, half, "SceneSampler", scene.view, linear);
            pass(encoder, Pass.BLUR, BLUR, blur, "HalfSampler", half.view, linear);
        }
        if (paged) {
            pass(encoder, Pass.PAGE_COPY, PAGE, pageA, "FromSampler", scene.view, linear);
            pass(encoder, Pass.PAGE_ACROSS, PAGE, pageB, "FromSampler", pageA.view, linear);
            pass(encoder, Pass.PAGE_DOWN, PAGE, pageA, "FromSampler", pageB.view, linear);
        }
        // the last pass names all three; one that is not there is not read either
        GpuTextureView soft = blurred ? blur.view : scene.view, page = paged ? pageA.view : scene.view;
        try (var pass = encoder.createRenderPass(() -> "Krovex lobby finish", out.view, OptionalInt.empty())) {
            pass.setPipeline(FINISH);
            pass.setUniform("KrovexLobbyPost", part(2 + Pass.FINISH.ordinal()));
            pass.bindTexture("SceneSampler", scene.view, linear);
            pass.bindTexture("BlurSampler", soft, linear);
            pass.bindTexture("PageSampler", page, linear);
            pass.draw(0, 3);
        }
        readable(out);
    }

    private record Drawn(GpuTextureView picture, int first, int quads) {}

    /** The solid blocks a camera sees. */
    private void blocks(RenderPass pass, Matrix4f seen, float above) {
        int n = LobbyGeometry.runs(shown.blocks(), seen, above, runs);
        if (n == 0) return;
        pass.bindTexture("BlockSampler", atlasView, atlasSampler);
        pass.setVertexBuffer(0, blocks);
        for (int i = 0; i < n; i++) quads(pass, runs[i * 2], runs[i * 2 + 1]);
    }

    /** Draws quads of the vertex buffer in use, in as many calls as the list of corner numbers needs. */
    private static void quads(RenderPass pass, int first, int count) {
        for (int i = 0; i < count; i += RUN) pass.drawIndexed((first + i) * 4, 0, Math.min(RUN, count - i) * 6, 1);
    }

    private static void people(RenderPass pass, GpuBuffer live, List<Drawn> people, GpuSampler sharp) {
        if (people.isEmpty()) return;
        pass.setVertexBuffer(0, live);
        for (Drawn d : people) {
            pass.bindTexture("BlockSampler", d.picture(), sharp);
            quads(pass, d.first(), d.quads());
        }
    }

    private void pass(CommandEncoder encoder, Pass which, RenderPipeline pipeline, Target to, String sampler, GpuTextureView from, GpuSampler linear) {
        try (var pass = encoder.createRenderPass(() -> "Krovex lobby " + which, to.view, OptionalInt.empty())) {
            pass.setPipeline(pipeline);
            pass.setUniform("KrovexLobbyPost", part(2 + which.ordinal()));
            pass.bindTexture(sampler, from, linear);
            pass.draw(0, 3);
        }
        readable(to);
    }

    private static java.lang.reflect.Method instance, endPass, image, readOnly;

    /**
     * VulkanMod only: what was drawn must be switched to "readable" before the pass that reads it starts; left to itself it does
     * that too late (see visuals/VkCompat). By reflection; when it does not work the picture is still tried.
     */
    private static void readable(Target... targets) {
        if (!VULKAN) return;
        try {
            if (readOnly == null) {
                Class<?> renderer = Class.forName("net.vulkanmod.vulkan.Renderer");
                instance = renderer.getMethod("getInstance");
                endPass = renderer.getMethod("endRenderPass");
                image = Class.forName("net.vulkanmod.render.engine.VkGpuTexture").getMethod("getVulkanImage");
                readOnly = Class.forName("net.vulkanmod.vulkan.texture.VulkanImage").getMethod("readOnlyLayout");
            }
            endPass.invoke(instance.invoke(null));
            for (Target t : targets) if (t != null) readOnly.invoke(image.invoke(t.color));
        } catch (ReflectiveOperationException | LinkageError ignored) { }
    }

    private GpuBufferSlice part(int i) { return uniforms.slice((long) i * BLOCK, BLOCK); }

    private static void write(ByteBuffer to, int part, float[] values) {
        for (int i = 0; i < values.length; i++) to.putFloat(part * BLOCK + i * 4, values[i]);
    }

    private ByteBuffer room(int bytes) {
        if (vertices == null || vertices.capacity() < bytes) {
            MemoryUtil.memFree(vertices);
            vertices = null;
            vertices = MemoryUtil.memAlloc(bytes * 5 / 4);
        }
        return vertices.clear();
    }

    private GpuBuffer send(GpuDevice device, CommandEncoder encoder, ByteBuffer data) {
        turn = (turn + 1) % moving.length;
        if (moving[turn] == null || moving[turn].size() < data.remaining()) {
            if (moving[turn] != null) moving[turn].close();
            moving[turn] = device.createBuffer(() -> "Krovex lobby people", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(data.remaining(), 1 << 14) * 3 / 2);
        }
        if (data.hasRemaining()) encoder.writeToBuffer(moving[turn].slice(0, data.remaining()), data);
        return moving[turn];
    }

    /** The picture of a person on the graphics card, sent again when it changed. */
    private GpuTextureView picture(FigureMesh f) {
        Person p = figures.computeIfAbsent(f, k -> new Person());
        p.seen = frame;
        if (p.version != f.pixelsVersion) p.picture.send(f.pixels, false);
        p.version = f.pixelsVersion;
        return p.picture.view;
    }

    /** Frees the pictures nothing needed for a while: of the blurs, the mirror and people who left. */
    private void forget() {
        frame++;
        if (half != null && frame - halfUsed > REST) half = drop(half);
        if (blur != null && frame - blurUsed > REST) blur = drop(blur);
        if (pageA != null && frame - pageUsed > REST) { pageA = drop(pageA); pageB = drop(pageB); }
        if (frame % 200 != 0) return;
        figures.values().removeIf(p -> {
            if (frame - p.seen < 400) return false;
            p.picture.close();
            return true;
        });
    }

    // ------------------------------------------------------------------ sizes and speed

    private float quality = 1;
    private Boolean timed;                                  // whether this graphics layer can tell how long the card takes
    private final Pace pace = new Pace();
    private GpuQuery running;
    private int slow, wait;

    /** Every now and then measures how long a frame takes on the graphics card: slow ones get a smaller picture. */
    private GpuQuery timer(CommandEncoder encoder) {
        if (running != null) {
            var ns = running.getValue();
            if (ns.isEmpty()) return null;
            running.close();
            running = null;
            slow = ns.getAsLong() > 9_000_000 ? slow + 1 : 0;
            if (slow >= 4 && quality > .5f) { quality -= .25f; slow = 0; }
            wait = 20;
        }
        if (wait > 0) { wait--; return null; }
        try {
            return running = encoder.timerQueryBegin();
        } catch (RuntimeException e) {                      // the F3 screen is measuring: leave it alone
            wait = 200;
            return null;
        }
    }

    private static void stop(CommandEncoder encoder, GpuQuery timer) {
        if (timer != null) encoder.timerQueryEnd(timer);
    }

    /**
     * For Vulkan (Polydium only measures the processor, VulkanMod nothing at all): looks at how fast frames follow each other.
     * When that stays slow it tries a smaller picture, and takes it back for good if that did not help: then something else is slow.
     */
    static final class Pace {
        private static final float SLOW = 21;               // ms per frame: under 48 frames a second (title screens stop at 60)
        private static final int REST = 45, SPAN = 40;      // frames that do not count after a change, frames looked at together
        private int count = -2 * REST, tired;
        private float sum, before;
        private boolean trying, done;

        /** Another place or window size: everything is open again. */
        void start() {
            count = -2 * REST;
            tired = 0;
            sum = before = 0;
            trying = done = false;
        }

        /** Takes the time since the frame before in; the quality to go on with. */
        float next(float ms, float quality) {
            if (done || ms > 250 || ++count <= 0) return quality;               // over 250 = something was loading
            sum += ms;
            if (count < SPAN) return quality;
            float mean = sum / SPAN;
            sum = 0;
            count = 0;
            if (trying) {
                trying = false;
                if (mean > before * .88f) { done = true; return quality + .25f; }
            }
            tired = mean > SLOW ? tired + 1 : 0;
            if (tired < 2 || quality <= .5f) return quality;
            before = mean;
            trying = true;
            tired = 1;
            count = -REST;
            return quality - .25f;
        }
    }

    private long frameBefore;

    private void watch() {
        long now = System.nanoTime();
        float ms = frameBefore == 0 ? 1000 : (now - frameBefore) / 1e6f;
        frameBefore = now;
        var client = MinecraftClient.getInstance();
        if (!client.isWindowFocused()) return;              // the game itself goes slower then
        var why = client.getInactivityFpsLimiter().getLimitReason();
        if (why == LimitReason.SHORT_AFK || why == LimitReason.LONG_AFK || why == LimitReason.WINDOW_ICONIFIED) return;
        quality = pace.next(ms, quality);
    }

    /** From here on a page covers everything, and after how many frames of something not being needed its memory goes. */
    private static final float COVERED = .999f;
    private static final int REST = 60;
    private int lastW, lastH, covered;

    /** The pictures every frame needs. Behind a page only a strong blur is seen: a small scene looks the same there. */
    private void targets(int w, int h, boolean page) {
        if (w != lastW || h != lastH) { lastW = w; lastH = h; quality = 1; slow = 0; pace.start(); }
        covered = page ? covered + 1 : 0;
        Sizes want = LobbyLook.sizes(w, h, quality), small = want.behindPage();
        if (covered > REST) want = small;
        else if (small.equals(sizes)) {
            if (back == null) {
                back = new Target("scene", want.sceneW(), want.sceneH(), false);
                return;
            }
            back.deepen();
            drop(scene);
            scene = back;
            back = null;
        }
        if (want.equals(sizes)) return;
        back = drop(back);
        sizes = want;
        scene = fit(scene, "scene", want.sceneW(), want.sceneH(), true);
        Target before = out;
        out = fit(out, "out", w, h, false);
        sky = want.skyW() == w && want.skyH() == h ? drop(sky) : fit(sky, "sky", want.skyW(), want.skyH(), false);
        if (out == before) return;
        if (holder == null) {
            holder = new Holder();
            MinecraftClient.getInstance().getTextureManager().registerTexture(ID, holder);
        }
        holder.set(out.color, out.view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
    }

    /** This picture, or a new one in its place when it has another size. */
    private static Target fit(Target t, String name, int w, int h, boolean withDepth) {
        if (t != null && t.fits(w, h, withDepth)) return t;
        drop(t);
        return new Target(name, w, h, withDepth);
    }

    // ------------------------------------------------------------------ freeing

    private static Target drop(Target t) {
        if (t != null) t.close();
        return null;
    }

    private void dropTargets() {
        for (Target t : new Target[] {scene, back, out, sky, half, blur, pageA, pageB}) drop(t);
        scene = back = out = sky = half = blur = pageA = pageB = null;
        sizes = null;
    }

    private void dropScene() {
        if (blocks != null) blocks.close();
        if (atlasView != null) atlasView.close();
        if (atlas != null) atlas.close();
        blocks = null;
        atlasView = null;
        atlas = null;
        shown = null;
    }

    /** Frees everything on the graphics card. */
    void close() {
        dropTargets();
        dropScene();
        if (atlasSampler != null) atlasSampler.close();
        atlasSampler = null;
        if (uniforms != null) uniforms.close();
        uniforms = null;
        for (int i = 0; i < moving.length; i++) {
            if (moving[i] != null) moving[i].close();
            moving[i] = null;
        }
        MemoryUtil.memFree(vertices);
        vertices = null;
        for (Person p : figures.values()) p.picture.close();
        figures.clear();
        if (picture != null) picture.close();
        picture = null;
        pictureFor = null;
        if (running != null) running.close();
        running = null;
    }
}
