package com.krovex.client.visuals;

import com.krovex.client.features.MaceColours;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyPreviews;
import com.krovex.client.sky.SkyWindow;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.Vector2f;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The pictures of Weapon Skins. A finished weapon model keeps its shape: its quads are pointed at a finer copy of the
 * picture they use, painted by shaders/post/weapon_skin.fsh on the graphics card. The blade or head ({@link SkinShapes})
 * becomes a window with a sky or another moving look in it, everything else is copied. So every resource pack works,
 * animated and 3D ones too. All painting is done in the client tick, 15 times a second, and only for what was drawn
 * a moment ago. Until a picture is ready the normal weapon shows.
 */
public final class SkinPainter {
    private SkinPainter() {}

    /** How big it is shown: in your own hand close up, in a slot, in a hand seen from outside, or big in a menu. */
    public static final int HAND = 0, SLOT = 1, FAR = 2, MENU = 3;
    /** The style that needs a sky. */
    public static final int SKY = 1;

    /** One look, kept by whoever wears it; its values can change at any time. Compared by identity. */
    public static final class Skin {
        public volatile int style, rgb;
        public volatile SkyPreset sky;
        public volatile float strength = 1;
        /** Yours: it glows a little in the dark. Other players' weapons get the light the game gives them. */
        public final boolean mine;

        public Skin(boolean mine) { this.mine = mine; }
    }

    /** Where a painted weapon can be found, for menus: the picture and the part of it that is the weapon, in pixels. */
    public record Shown(Identifier id, int x, int y, int w, int h, int sheetW, int sheetH) {}

    /** The painted front of a shield ({@link ShieldPainter}): its picture, and the size of that in the pack's pixels with the border. */
    public record Front(Identifier id, int w, int h) {
        @Override public int hashCode() { return System.identityHashCode(this); }
        @Override public boolean equals(Object o) { return o == this; }
    }

    private static final boolean VULKAN = FabricLoader.getInstance().isModLoaded("vulkanmod");
    private static final int SKY_SIZE = 320;
    private static final long SEEN_NS = 300_000_000L, FREE_NS = 30_000_000_000L;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Krovex weapon skins");
        t.setDaemon(true);
        return t;
    });

    /** One model: its quads as the game made them, and the same quads on our pictures. */
    private record Look(BakedQuad[] from, List<BakedQuad> to, List<BakedQuad> glow, Source source) {
        // each one is made once and kept: the slots ask for this many times a frame, and a big model has hundreds of quads
        @Override public int hashCode() { return System.identityHashCode(this); }
        @Override public boolean equals(Object o) { return o == this; }

        boolean is(List<BakedQuad> quads) {
            if (quads.size() != from.length) return false;
            for (int i = 0; i < from.length; i++) if (quads.get(i) != from[i]) return false;
            return true;
        }
    }

    private record Wanted(List<BakedQuad> quads, int kind) {}

    /** What the inventory's item cache tells pictures apart by (it draws them anew every frame, so no version). */
    private record Stamp(int target, Object of) {}

    /** The pack's picture(s) of one weapon, side by side with a one pixel border round each. */
    private static final class Source {
        int slot, w, h, kind;
        boolean flat, behind;                                // behind: its picture moved on while nobody saw it
        List<MaceColours.Part> parts;
        SkinShapes.Window[][] windows;                       // per part and frame
        SkinShapes.Window main;                              // the one the axis is taken from
        int mainX;
        Identifier id;
        NativeImageBackedTexture item;
        final Map<Integer, Plan> plans = new HashMap<>();
        long used;
    }

    /** What the shader has to know of every fine pixel, worked out once off the render thread. */
    private static final class Plan {
        int k;
        Identifier id;
        NativeImageBackedTexture texture;
        volatile int[][][] pixels;                           // per part and frame
        int[] shown;                                         // the frame of each part that is in the texture
    }

    private static final class Target {
        int number;
        Source source;
        Plan plan;
        Skin skin;
        Front front;                                         // a shield's
        Identifier id;
        Canvas canvas;
        GpuBuffer config;
        boolean ready;
        long seen, painted;
        int look;                                            // what was painted last, for when nothing moves
    }

    /** A live sky, shared by everything that shows it. */
    private static final class Sky {
        Skin first;
        SkyPreset preset;
        Identifier id;
        Canvas canvas;
        long seen, painted, asked;
        double flow = 20;
        boolean ready;
    }

    private static final class Canvas extends AbstractTexture {
        Canvas(String name, int w, int h, FilterMode filter) {
            var device = RenderSystem.getDevice();
            glTexture = device.createTexture(name, GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, w, h, 1, 1);
            glTextureView = device.createTextureView(glTexture);
            sampler = RenderSystem.getSamplerCache().get(filter);
        }

        GpuTextureView view() { return glTextureView; }
    }

    private static final Map<BakedQuad, Look> looks = new IdentityHashMap<>();       // render thread only, like all of this
    private static final List<Source> sources = new ArrayList<>();
    private static final List<Wanted> wanted = new ArrayList<>();
    private static final List<Target> targets = new ArrayList<>();
    private static final Map<String, Sky> skies = new HashMap<>();
    private static Sprite shieldWanted, shieldNo;                                     // to be copied; cannot be copied
    private static RenderPipeline pipeline;
    private static boolean broken, warned;
    private static int ticks;
    private static final long START = System.nanoTime();
    private static Target last;

    public static boolean broken() { return broken; }

    public static void fail(Throwable e) {
        broken = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Weapon Skins switched off for this session", e);
    }

    // ------------------------------------------------------------------ drawing

    /** Swaps the picture of the layers {@code from} to {@code to} (not included) of a weapon that is about to be drawn. */
    public static void dress(ItemRenderState state, ItemRenderState.LayerRenderState[] layers, int from, int to, int kind, Skin skin, int size,
                             boolean shine) {
        last = null;
        if (broken || skin == null || skin.style <= 0) return;
        try {
            for (int i = from; i < to && i < layers.length; i++) {
                List<BakedQuad> quads = layers[i].getQuads();
                if (quads.isEmpty()) continue;
                Look look = looks.get(quads.get(0));
                if (look == null || !look.is(quads)) {
                    if (wanted.size() < 24) wanted.add(new Wanted(List.copyOf(quads), kind));
                    continue;
                }
                Source source = look.source;
                if (source == null) continue;                // a picture that cannot be copied: the normal weapon
                long now = System.nanoTime();
                source.used = now;
                Target t = target(source, skin, fine(source, size));
                if (t == null) continue;
                t.seen = now;
                if (!t.ready) continue;
                quads.clear();
                quads.addAll(skin.mine ? look.glow : look.to);
                layers[i].setRenderLayer(MaceColours.layer(t.id));
                // the usual shine is as big as the atlas makes it and would be tiny specks here: this one goes by the item's own size
                if (shine) layers[i].setGlint(ItemRenderState.Glint.SPECIAL);
                state.markAnimated();                        // a slot shows the picture as it is now, every frame
                state.addModelKey(new Stamp(t.number, look));
                last = t;
            }
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** The front of a shield whose whole picture is {@code sprite}, or null while there is none (the normal shield shows). */
    static Front front(Sprite sprite, Skin skin, int size) {
        if (broken || skin == null || skin.style <= 0 || sprite == shieldNo) return null;
        Source source = null;
        for (Source s : sources) if (s.kind == SkinShapes.SHIELD && s.parts.get(0).sprite == sprite) source = s;
        if (source == null) {
            shieldWanted = sprite;
            return null;
        }
        long now = System.nanoTime();
        source.used = now;
        Target t = target(source, skin, fine(source, size));
        if (t == null) return null;
        t.seen = now;
        if (!t.ready) return null;
        return t.front != null ? t.front : (t.front = new Front(t.id, source.w, source.h));
    }

    /** Forgets what {@link #shown} knows. */
    public static void look() { last = null; }

    /** The picture the last {@link #dress} put on a weapon since {@link #look}, or null when it is still the normal one. */
    public static Shown shown() {
        Target t = last;
        if (t == null || t.source.parts.size() != 1 || !t.source.flat) return null;
        int k = t.plan.k;
        MaceColours.Part p = t.source.parts.get(0);
        return new Shown(t.id, k, k, p.w * k, p.h * k, t.source.w * k, t.source.h * k);
    }

    /** How many times as fine as the pack's picture. */
    private static int fine(Source s, int size) {
        int w = s.parts.get(0).w;
        int k = switch (size) {
            case HAND -> Math.min(20, Math.round(640f / w));
            case MENU -> Math.min(12, Math.round(384f / w));
            case SLOT -> (int) Math.ceil(16f * MinecraftClient.getInstance().getWindow().getScaleFactor() / w);
            default -> Math.min(7, Math.round(224f / w));
        };
        int frames = 1;
        for (MaceColours.Part p : s.parts) frames = Math.max(frames, p.frames.length);
        while (k > 1 && ((long) s.w * k * s.h * k > 1_200_000 || (long) s.w * k * s.h * k * frames > 4_000_000)) k--;
        return Math.max(1, k);
    }

    private static Target target(Source source, Skin skin, int k) {
        for (Target t : targets) if (t.source == source && t.skin == skin && t.plan.k == k) return t;
        if (targets.size() >= (skin.mine ? 96 : 64)) return null;         // a full hub never takes your own weapon's place
        Target t = new Target();
        while (taken(t.number)) t.number++;
        t.id = Identifier.of("krovex-client", "weapon_skins/" + t.number);
        t.source = source;
        t.skin = skin;
        t.plan = source.plans.computeIfAbsent(k, n -> plan(source, n));
        targets.add(t);
        return t;
    }

    private static boolean taken(int number) {
        for (Target t : targets) if (t.number == number) return true;
        return false;
    }

    private static Plan plan(Source s, int k) {
        Plan p = new Plan();
        p.k = k;
        p.id = Identifier.of("krovex-client", "weapon_skins/plan_" + s.slot + "_" + k);
        p.shown = new int[s.parts.size()];
        Arrays.fill(p.shown, -1);
        SkinShapes.Window[][] windows = s.windows;
        WORKER.execute(() -> {
            int[][][] all = new int[windows.length][][];
            for (int i = 0; i < windows.length; i++) {
                all[i] = new int[windows[i].length][];
                for (int f = 0; f < all[i].length; f++) all[i][f] = SkinShapes.plan(windows[i][f], k);
            }
            p.pixels = all;
        });
        return p;
    }

    // ------------------------------------------------------------------ once a client tick

    public static void tick(MinecraftClient mc) {
        if (broken) return;
        if (mc.getOverlay() != null) { wanted.clear(); shieldWanted = shieldNo = null; return; }      // a resource reload is running
        if (wanted.isEmpty() && shieldWanted == null && sources.isEmpty()) return;
        try {
            long now = System.nanoTime();
            dropOld(mc, now);
            for (Wanted w : wanted) build(mc, w);
            wanted.clear();
            if (shieldWanted != null) shield(shieldWanted);
            shieldWanted = null;
            for (Source s : sources) {
                boolean moved = false;
                for (MaceColours.Part p : s.parts) moved |= p.step();
                if (now - s.used >= SEEN_NS) { s.behind |= moved; continue; }
                if (moved || s.behind || s.item == null) { item(mc, s); s.behind = false; }
            }
            if (++ticks % 4 != 0) paint(mc, now);            // 15 times a second
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    private static void paint(MinecraftClient mc, long now) {
        List<Target> due = new ArrayList<>();
        boolean still = Kx.reduced();
        for (Target t : targets) {
            if (now - t.seen > SEEN_NS || t.source.item == null || !plan(mc, t.source, t.plan)) continue;
            if (t.skin.style <= 0) continue;
            due.add(t);
        }
        if (due.isEmpty()) return;
        due.sort(Comparator.comparing((Target t) -> !t.skin.mine).thenComparingLong(t -> t.painted));
        for (Target t : due) if (t.skin.style == SKY) sky(t.skin).seen = now;
        List<Sky> behind = new ArrayList<>();
        for (Sky s : skies.values()) if (s.seen == now) behind.add(s);
        behind.sort(Comparator.comparingLong(s -> s.painted));
        for (int i = 0; i < behind.size() && i < 3; i++) live(mc, behind.get(i), now, still);
        int left = 24;
        for (Target t : due) {
            if (left == 0) break;
            Sky sky = t.skin.style == SKY ? sky(t.skin) : null;
            GpuTextureView picture = null;
            boolean up = true;
            if (sky != null && sky.ready) {
                picture = sky.canvas.view();
                up = !VULKAN;                                // the live one starts at its bottom
            } else if (sky != null) {
                Identifier card = SkyPreviews.get(sky.preset);                        // its shader does not work here, or a picture of your own
                if (card != null) picture = mc.getTextureManager().getTexture(card).getGlTextureView();
                up = false;
                if (picture == null) {
                    if (sky.asked == 0) sky.asked = now;
                    if (now - sky.asked < 3_000_000_000L) continue;                    // a moment: it is being made
                }
            }
            int look = Arrays.hashCode(new int[] {t.skin.style, t.skin.rgb, Math.round(t.skin.strength * 100), sky == null ? 0 : sky.preset.hashCode(),
                    picture == null ? 0 : 1, Arrays.hashCode(t.plan.shown)});
            if (still && t.ready && look == t.look) continue;
            draw(mc, t, picture, up, still);
            t.look = look;
            t.painted = now;
            left--;
        }
    }

    /** Which sky a look shows. Two looks with the same sky share its picture. */
    private static Sky sky(Skin skin) {
        SkyPreset p = skin.sky;
        String key = p.isImageSky() ? "image" : p.kind().name() + Integer.toHexString(p.primaryColorArgb()) + Integer.toHexString(p.secondaryColorArgb());
        Sky s = skies.get(key);
        if (s == null) {
            s = new Sky();
            int n = 0;
            while (named(n)) n++;
            s.id = Identifier.of("krovex-client", "weapon_skins/sky_" + n);
            skies.put(key, s);
        }
        s.preset = p;
        return s;
    }

    private static boolean named(int n) {
        for (Sky s : skies.values()) if (s.id.getPath().equals("weapon_skins/sky_" + n)) return true;
        return false;
    }

    private static void live(MinecraftClient mc, Sky s, long now, boolean still) {
        if (s.preset.isImageSky() || !SkyWindow.viewLive(s.preset)) { s.ready = false; return; }
        if (still && s.ready) return;
        if (s.canvas == null) {
            s.canvas = new Canvas("Krovex weapon sky", SKY_SIZE, SKY_SIZE, FilterMode.LINEAR);
            mc.getTextureManager().registerTexture(s.id, s.canvas);
        }
        double dt = s.painted == 0 ? 0 : Math.min(.5, (now - s.painted) / 1e9);
        if (s.preset.animationEnabled() && !still) s.flow += dt * (s.preset.lowMotion() ? Math.min(.25f, s.preset.animationSpeed()) : s.preset.animationSpeed());
        s.ready = SkyWindow.draw(s.preset, s.canvas.view(), s.flow, SkinView.axes(still ? 0 : seconds()), s.id.getPath());
        s.painted = now;
    }

    private static double seconds() { return (System.nanoTime() - START) / 1e9 % 3600; }

    private static void draw(MinecraftClient mc, Target t, GpuTextureView sky, boolean up, boolean still) {
        RenderPipeline pipe = pipeline();
        Source s = t.source;
        int k = t.plan.k;
        if (t.canvas == null) {
            t.canvas = new Canvas("Krovex weapon skin", s.w * k, s.h * k, FilterMode.NEAREST);
            mc.getTextureManager().registerTexture(t.id, t.canvas);
        }
        var device = RenderSystem.getDevice();
        var encoder = device.createCommandEncoder();
        // one for each picture: VulkanMod writes them all before it draws, so a shared one would hold the last numbers
        if (t.config == null) t.config = device.createBuffer(() -> "Krovex weapon skin", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 96);
        SkinShapes.Window m = s.main;
        int c = t.skin.rgb;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            encoder.writeToBuffer(t.config.slice(), Std140Builder.onStack(stack, 96)
                    .putVec4(still ? 20 : (float) seconds(), t.skin.strength, VULKAN ? 1 : 0, t.skin.style)
                    .putVec4((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, k < 6 ? 4 : 1)
                    .putVec4((m.metal() >> 16 & 255) / 255f, (m.metal() >> 8 & 255) / 255f, (m.metal() & 255) / 255f, up ? 1 : 0)
                    .putVec4(s.w, s.h, s.kind, sky == null ? 0 : 1)
                    .putVec4(s.mainX + m.x(), 1 + m.y(), m.dx(), m.dy())
                    .putVec4(Math.max(1, m.length()), 1f / k, 0, 0)
                    .get());
        }
        var near = RenderSystem.getSamplerCache().get(FilterMode.NEAREST);
        try (var pass = encoder.createRenderPass(() -> "Krovex weapon skin", t.canvas.view(), OptionalInt.empty())) {
            pass.setPipeline(pipe);
            pass.setUniform("KrovexSkin", t.config.slice());
            pass.bindTexture("ItemSampler", s.item.getGlTextureView(), near);
            pass.bindTexture("PlanSampler", t.plan.texture.getGlTextureView(), near);
            pass.bindTexture("SkySampler", sky == null ? t.plan.texture.getGlTextureView() : sky, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
        t.ready = true;
    }

    private static RenderPipeline pipeline() {
        if (pipeline != null) return pipeline;
        RenderPipeline p = RenderPipeline.builder()
                .withLocation(Identifier.of("krovex-client", "pipeline/weapon_skin"))
                .withVertexShader(Identifier.of("krovex-client", "core/grade_quad"))
                .withFragmentShader(Identifier.of("krovex-client", "post/weapon_skin"))
                .withSampler("ItemSampler")
                .withSampler("PlanSampler")
                .withSampler("SkySampler")
                .withUniform("KrovexSkin", UniformType.UNIFORM_BUFFER)
                .withoutBlend()
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withCull(false)
                .withVertexFormat(VertexFormats.EMPTY, FrameCopy.MODE)
                .build();
        if (!RenderSystem.getDevice().precompilePipeline(p).isValid()) throw new IllegalStateException("the weapon skin shader is not valid here");
        return pipeline = p;
    }

    // ------------------------------------------------------------------ the pack's pictures

    private static void dropOld(MinecraftClient mc, long now) {
        var textures = mc.getTextureManager();
        for (int i = sources.size() - 1; i >= 0; i--) {
            Source s = sources.get(i);
            boolean old = now - s.used > FREE_NS;
            for (MaceColours.Part p : s.parts)
                old |= !(textures.getTexture(p.sprite.getAtlasId()) instanceof SpriteAtlasTexture a) || a.getSprite(p.sprite.getContents().getId()) != p.sprite;
            if (!old) continue;
            sources.remove(i);
            looks.values().removeIf(l -> l.source == s || l.source == null);
            for (Target t : targets) if (t.source == s) t.seen = 0;
            if (s.item != null) textures.destroyTexture(s.id);
            for (Plan p : s.plans.values()) if (p.texture != null) textures.destroyTexture(p.id);
        }
        if (looks.size() > 256) looks.clear();               // a mod that makes new quads all the time
        targets.removeIf(t -> {
            if (t.seen != 0 && now - t.seen <= FREE_NS) return false;
            if (t.canvas != null) textures.destroyTexture(t.id);
            if (t.config != null) t.config.close();
            return true;
        });
        skies.values().removeIf(s -> {
            if (now - s.seen <= FREE_NS) return false;
            if (s.canvas != null) textures.destroyTexture(s.id);
            return true;
        });
    }

    private static void build(MinecraftClient mc, Wanted want) {
        List<BakedQuad> quads = want.quads;
        Look known = looks.get(quads.get(0));
        if (known != null && known.is(quads)) return;
        List<Sprite> sprites = new ArrayList<>();
        boolean flat = false;
        for (BakedQuad q : quads) {
            if (!sprites.contains(q.sprite())) sprites.add(q.sprite());
            flat |= whole(q);
        }
        Source source = null;
        for (Source s : sources) if (s.kind == want.kind && s.flat == flat && s.parts.stream().map(p -> p.sprite).toList().equals(sprites)) source = s;
        if (source == null) {
            try {
                source = copy(sprites, want.kind, flat);
                sources.add(source);
            } catch (ReflectiveOperationException | RuntimeException e) {
                if (!warned) org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Weapon Skins: this pack's weapon stays as it is: {}", e.toString());
                warned = true;
            }
        }
        List<BakedQuad> to = new ArrayList<>(), glow = new ArrayList<>();
        if (source != null) {
            source.used = System.nanoTime();
            for (BakedQuad q : quads) {
                MaceColours.Part p = source.parts.get(sprites.indexOf(q.sprite()));
                long a = move(q.packedUV0(), source, p), b = move(q.packedUV1(), source, p), c = move(q.packedUV2(), source, p), d = move(q.packedUV3(), source, p);
                to.add(new BakedQuad(q.position0(), q.position1(), q.position2(), q.position3(), a, b, c, d,
                        q.tintIndex(), q.face(), q.sprite(), q.shade(), q.lightEmission()));
                glow.add(new BakedQuad(q.position0(), q.position1(), q.position2(), q.position3(), a, b, c, d,
                        q.tintIndex(), q.face(), q.sprite(), q.shade(), Math.max(7, q.lightEmission())));
            }
        }
        looks.put(quads.get(0), new Look(quads.toArray(new BakedQuad[0]), List.copyOf(to), List.copyOf(glow), source));
    }

    /** The quad shows its whole picture: a flat item, not the side of a 3D model. */
    private static boolean whole(BakedQuad q) {
        Sprite s = q.sprite();
        float u0 = 9, v0 = 9, u1 = -9, v1 = -9;
        for (int i = 0; i < 4; i++) {
            float u = Vector2f.getX(q.getTexcoords(i)), v = Vector2f.getY(q.getTexcoords(i));
            u0 = Math.min(u0, u);
            v0 = Math.min(v0, v);
            u1 = Math.max(u1, u);
            v1 = Math.max(v1, v);
        }
        return u1 - u0 > (s.getMaxU() - s.getMinU()) * .96f && v1 - v0 > (s.getMaxV() - s.getMinV()) * .96f;
    }

    /** A texture position in the game's atlas, as the same position in our picture. */
    private static long move(long uv, Source s, MaceColours.Part p) {
        float u = (Vector2f.getX(uv) - p.sprite.getMinU()) / (p.sprite.getMaxU() - p.sprite.getMinU());
        float v = (Vector2f.getY(uv) - p.sprite.getMinV()) / (p.sprite.getMaxV() - p.sprite.getMinV());
        return Vector2f.toLong((p.x + u * p.w) / s.w, (1 + v * p.h) / s.h);
    }

    private static Source copy(List<Sprite> sprites, int kind, boolean flat) throws ReflectiveOperationException {
        Source s = new Source();
        while (used(s.slot)) s.slot++;
        s.kind = kind;
        s.flat = flat;
        s.parts = new ArrayList<>();
        s.windows = new SkinShapes.Window[sprites.size()][];
        long pixels = 0;
        for (Sprite sprite : sprites) {
            MaceColours.Part p = MaceColours.part(sprite, s.w + 1);
            s.w += p.w + 2;
            s.h = Math.max(s.h, p.h + 2);
            pixels += (long) p.w * p.h * p.frames.length;
            s.parts.add(p);
        }
        if (s.w > 4096 || s.h > 4096 || pixels > 1_100_000) throw new IllegalStateException("picture too big");
        for (int i = 0; i < sprites.size(); i++) {
            MaceColours.Part p = s.parts.get(i);
            s.windows[i] = new SkinShapes.Window[p.frames.length];
            for (int f = 0; f < p.frames.length; f++) {
                SkinShapes.Window w = s.windows[i][f] = SkinShapes.window(p.frames[f], p.w, kind, flat);
                if (s.main == null && w.any()) { s.main = w; s.mainX = p.x; }
            }
        }
        if (s.main == null) throw new IllegalStateException("no blade found");
        s.id = Identifier.of("krovex-client", "weapon_skins/item_" + s.slot);
        return s;
    }

    /** Copies the front of the shield, which is a part of its unfolded picture (12 x 22 at 1, 1 of 64 x 64). */
    private static void shield(Sprite sprite) {
        for (Source s : sources) if (s.kind == SkinShapes.SHIELD && s.parts.get(0).sprite == sprite) return;
        try {
            MaceColours.Part p = MaceColours.part(sprite, 1);
            int n = p.w / 64, w = 12 * n, h = 22 * n;
            if (n == 0 || p.w != n * 64 || p.h != p.w || (long) w * h * p.frames.length > 1_100_000) throw new IllegalStateException("shield picture " + p.w + " x " + p.h);
            Source s = new Source();
            while (used(s.slot)) s.slot++;
            s.kind = SkinShapes.SHIELD;
            s.w = w + 2;
            s.h = h + 2;
            s.mainX = 1;
            s.parts = List.of(p);
            s.windows = new SkinShapes.Window[][] {new SkinShapes.Window[p.frames.length]};
            for (int f = 0; f < p.frames.length; f++) {
                int[] front = new int[w * h];
                for (int y = 0; y < h; y++) System.arraycopy(p.frames[f], (y + n) * p.w + n, front, y * w, w);
                p.frames[f] = front;
                s.windows[0][f] = SkinShapes.shield(front, w);
            }
            p.w = w;
            p.h = h;
            s.main = s.windows[0][0];
            s.id = Identifier.of("krovex-client", "weapon_skins/item_" + s.slot);
            s.used = System.nanoTime();
            sources.add(s);
        } catch (ReflectiveOperationException | RuntimeException e) {
            shieldNo = sprite;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Shield Skins: this pack's shield stays as it is: {}", e.toString());
        }
    }

    private static boolean used(int slot) {
        for (Source s : sources) if (s.slot == slot) return true;
        return false;
    }

    /** Puts the pack's pixels of this moment into the texture the shader reads. */
    private static void item(MinecraftClient mc, Source s) {
        if (s.item == null) {
            s.item = new NativeImageBackedTexture(() -> "Krovex weapon", s.w, s.h, true);
            mc.getTextureManager().registerTexture(s.id, s.item);
        }
        for (MaceColours.Part p : s.parts) p.write(s.item.getImage());
        s.item.upload();
    }

    /** Brings the plan up to the frame that shows; false while it is still being worked out. */
    private static boolean plan(MinecraftClient mc, Source s, Plan plan) {
        if (plan.pixels == null) return false;
        boolean changed = false;
        for (int i = 0; i < plan.shown.length; i++) changed |= plan.shown[i] != s.parts.get(i).frame();
        if (!changed) return true;
        int k = plan.k;
        if (plan.texture == null) {
            plan.texture = new NativeImageBackedTexture(() -> "Krovex weapon plan", s.w * k, s.h * k, true);
            mc.getTextureManager().registerTexture(plan.id, plan.texture);
        }
        NativeImage out = plan.texture.getImage();
        for (int i = 0; i < plan.shown.length; i++) {
            MaceColours.Part p = s.parts.get(i);
            plan.shown[i] = p.frame();
            int[] px = plan.pixels[i][plan.shown[i]];
            int w = p.w * k, h = p.h * k;
            for (int y = -k; y < h + k; y++) for (int x = -k; x < w + k; x++)
                out.setColorArgb(p.x * k + x, k + y, px[Math.clamp(y, 0, h - 1) * w + Math.clamp(x, 0, w - 1)]);
        }
        plan.texture.upload();
        return true;
    }
}
