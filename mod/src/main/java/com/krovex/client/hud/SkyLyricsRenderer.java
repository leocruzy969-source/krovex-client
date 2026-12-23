package com.krovex.client.hud;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/** Draws a {@link SkyLyricsScene} with the graphics card. All of it is one vertex buffer and one shader. */
final class SkyLyricsRenderer {
    /** {@code accent} = colour, {@code day} = how bright the sky is (0..1), {@code alpha} = all of it, {@code through} = how much shows behind blocks. */
    record Paint(int accent, float day, float glow, boolean outline, float alpha, float through) {}

    /** A colour that can shine: never too dark, so that the light of the letters shows whatever colour was picked. */
    static int glowing(int rgb) {
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f, most = Math.max(r, Math.max(g, b));
        if (most < .02f) return 0xFFBFBFBF;
        float k = Math.max(1, .92f / most);
        r = Math.min(1, r * k); g = Math.min(1, g * k); b = Math.min(1, b * k);
        float light = .299f * r + .587f * g + .114f * b, lift = light < .34f ? (.34f - light) / (1 - light) : 0;
        r += (1 - r) * lift; g += (1 - g) * lift; b += (1 - b) * lift;
        return 0xFF000000 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    /** How far the letters reach back (em). */
    static final float THICK = .30f;

    private static final BlendFunction LIGHT = new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ZERO, DestFactor.ONE);
    private static RenderPipeline front, behind, over;

    private static RenderPipeline pipeline(String name, DepthTestFunction depth) {
        return RenderPipeline.builder().withLocation(Identifier.of("krovex-client", "pipeline/" + name))
                .withVertexShader(Identifier.of("krovex-client", "core/sky_lyrics")).withFragmentShader(Identifier.of("krovex-client", "core/sky_lyrics"))
                .withSampler("LetterSampler").withUniform("KrovexSkyLyrics", UniformType.UNIFORM_BUFFER)
                .withDepthTestFunction(depth).withDepthWrite(false).withCull(false).withBlend(LIGHT)
                .withVertexFormat(VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS).build();
    }

    private static final int BLOCK = 256, USES = 3;
    private GpuBuffer numbers;
    private final GpuBuffer[] shapes = new GpuBuffer[3];
    private final int[] numbersUsed = {0};
    private int turn;
    private boolean checked;

    private record Picture(GpuTexture texture, GpuTextureView view) {
        void close() { view.close(); texture.close(); }
    }
    private record Old(Picture picture, long frame) {}
    private final List<Old> old = new ArrayList<>();
    private long frames;

    /** Once a frame, before anything is drawn: sends new pictures and this frame's shapes to the graphics card. */
    void prepare(SkyLyricsScene scene) {
        var device = RenderSystem.getDevice();
        if (!checked) {
            front = pipeline("sky_lyrics", DepthTestFunction.LEQUAL_DEPTH_TEST);
            behind = pipeline("sky_lyrics_behind", DepthTestFunction.GREATER_DEPTH_TEST);
            over = pipeline("sky_lyrics_over", DepthTestFunction.NO_DEPTH_TEST);
            for (RenderPipeline p : List.of(front, behind, over)) if (!device.precompilePipeline(p).isValid()) throw new IllegalStateException(p.getLocation() + " is not valid here");
            checked = true;
        }
        frames++;
        numbersUsed[0] = 0;
        var encoder = device.createCommandEncoder();
        for (SkyLyricsScene.Line l : scene.lines) {
            if (l.picture != null || l.sheet == null || l.sheet.image() == null) continue;
            NativeImage image = l.sheet.image();
            GpuTexture t = device.createTexture("Krovex sky letters", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, image.getWidth(), image.getHeight(), 1, 1);
            encoder.writeToTexture(t, image, 0, 0, 0, 0, image.getWidth(), image.getHeight(), 0, 0);
            l.picture = new Picture(t, device.createTextureView(t));
            image.close();
            l.sheet = new SkyLetters.Sheet(null, l.sheet.words(), l.sheet.millis());
        }
        retire(scene);
        ByteBuffer data = scene.vertices();
        if (!data.hasRemaining()) return;
        turn = (turn + 1) % shapes.length;
        if (shapes[turn] == null || shapes[turn].size() < data.remaining()) {
            if (shapes[turn] != null) shapes[turn].close();
            shapes[turn] = device.createBuffer(() -> "Krovex sky lyrics", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(1 << 17, data.remaining() * 3L / 2));
        }
        encoder.writeToBuffer(shapes[turn].slice(0, data.remaining()), data);
        if (numbers == null) numbers = device.createBuffer(() -> "Krovex sky lyrics numbers", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, (long) BLOCK * USES * shapes.length);
    }

    /** Pictures of lines that are gone live a few frames longer: the graphics card may still be using them. */
    private void retire(SkyLyricsScene scene) {
        for (Iterator<SkyLyricsScene.Line> it = scene.dead.iterator(); it.hasNext(); ) {
            SkyLyricsScene.Line l = it.next();
            if (l.sheet == null && !l.failed) continue;                 // still being made
            if (l.sheet != null && l.sheet.image() != null) l.sheet.image().close();
            if (l.picture instanceof Picture p) old.add(new Old(p, frames));
            l.sheet = null;
            l.picture = null;
            it.remove();
        }
        for (Iterator<Old> it = old.iterator(); it.hasNext(); ) {
            Old o = it.next();
            if (frames - o.frame < 5) break;
            o.picture.close();
            it.remove();
        }
    }

    /** Draws into the world. {@code depth} null = over everything (no depth to test against). */
    void draw(SkyLyricsScene scene, Matrix4f viewProj, Paint paint, GpuTextureView colour, GpuTextureView depth) {
        if (scene.quads() == 0) return;
        var device = RenderSystem.getDevice();
        var indices = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer index = indices.getIndexBuffer(scene.quads() * 6);
        CommandEncoder encoder = device.createCommandEncoder();
        boolean ghost = depth != null && paint.through > .01f;
        // all numbers go out before a pass opens
        GpuBufferSlice first = numbers(encoder, viewProj, paint, paint.alpha, 0), second = ghost ? numbers(encoder, viewProj, paint, paint.alpha * paint.through, 1) : null;
        try (RenderPass pass = depth == null ? encoder.createRenderPass(() -> "Krovex sky lyrics", colour, OptionalInt.empty())
                : encoder.createRenderPass(() -> "Krovex sky lyrics", colour, OptionalInt.empty(), depth, OptionalDouble.empty())) {
            if (ghost) run(pass, scene, behind, second, index, indices.getIndexType());
            run(pass, scene, depth == null ? over : front, first, index, indices.getIndexType());
        }
    }

    private void run(RenderPass pass, SkyLyricsScene scene, RenderPipeline pipeline, GpuBufferSlice numbers, GpuBuffer index, VertexFormat.IndexType type) {
        pass.setPipeline(pipeline);
        pass.setUniform("KrovexSkyLyrics", numbers);
        pass.setVertexBuffer(0, shapes[turn]);
        pass.setIndexBuffer(index, type);
        for (SkyLyricsScene.Run r : scene.runs) {
            if (!(r.line().picture instanceof Picture p)) continue;
            pass.bindTexture("LetterSampler", p.view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            pass.drawIndexed(0, r.first() * 6, r.count() * 6, 1);
        }
    }

    private final ByteBuffer block = ByteBuffer.allocateDirect(BLOCK).order(ByteOrder.nativeOrder());

    private GpuBufferSlice numbers(CommandEncoder encoder, Matrix4f viewProj, Paint p, float alpha, float ghost) {
        block.clear();
        ByteBuffer data = Std140Builder.intoBuffer(block).putMat4f(viewProj)
                .putVec4((p.accent >> 16 & 255) / 255f, (p.accent >> 8 & 255) / 255f, (p.accent & 255) / 255f, p.day)
                .putVec4(p.glow, p.outline ? 1 : 0, 0, THICK)
                .putVec4(alpha, ghost, 0, 0).get();
        int slot = turn * USES + Math.min(USES - 1, numbersUsed[0]++);
        GpuBufferSlice slice = numbers.slice((long) slot * BLOCK, BLOCK);
        encoder.writeToBuffer(numbers.slice((long) slot * BLOCK, data.remaining()), data);
        return slice;
    }

    void close(SkyLyricsScene scene) {
        scene.clear();
        frames += 10;
        retire(scene);
        for (Old o : old) o.picture.close();
        old.clear();
        for (int i = 0; i < shapes.length; i++) if (shapes[i] != null) { shapes[i].close(); shapes[i] = null; }
        if (numbers != null) numbers.close();
        numbers = null;
    }
}
