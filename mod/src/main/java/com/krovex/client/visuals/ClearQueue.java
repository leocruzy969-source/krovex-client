package com.krovex.client.visuals;

import com.krovex.client.features.ClearShield;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.TexturedRenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.MovingBlockRenderState;
import net.minecraft.client.render.command.ModelCommandRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.command.RenderCommandQueue;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.BlockStateModel;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Draws one shield see-through (Transparent Shield). Everything queued here is one thing made of pieces that lie exactly
 * on each other: handle, plate, banner patterns, a skin. Blending them one after the other would make a banner more solid
 * than a plain shield, so the pieces are kept and drawn the other way round: the topmost first, each one below it a hair
 * further from the eye (scaled about the eye: nothing moves on the screen). The depth test then lets exactly one piece
 * through per pixel, and the shine, which only lands on what was drawn at the same depth, still works. Two exceptions:
 * the handle comes first when you look from behind, where it stands in front of the plate, and a colour gradient of a
 * banner comes after what is under it, because that has to show through. Faces that look away are left out here, because
 * the see-through layer of the game draws both sides.
 * The layer uses the game's own entity_translucent pipeline, so shader mods and other renderers know it.
 */
public final class ClearQueue implements OrderedRenderCommandQueue {
    /** How much further each piece below lies (share of the distance to the eye). */
    private static final float STEP = 2e-4f;
    /** The orders after everything else: a texture that comes later lies on top and is drawn earlier. */
    private static final int LAST = 4, SHINE = LAST + 1, HANDLE = 1;

    private static final Map<Identifier, RenderLayer> LAYERS = new HashMap<>();          // render thread only
    private static final Map<RenderLayer, Identifier> TEXTURES = new HashMap<>();
    private static final Identifier NONE = Identifier.of("krovex-client", "none");
    private static final Pattern SAMPLER = Pattern.compile("Sampler0=[^,}]*?([a-z0-9_.-]+:[a-z0-9_./-]+)");

    private final OrderedRenderCommandQueue to;
    private final float alpha;
    private final List<Piece> pieces = new ArrayList<>(4);
    private final List<Identifier> textures = new ArrayList<>(2);
    private boolean shine, others;

    public ClearQueue(OrderedRenderCommandQueue to, float alpha) {
        this.to = to;
        this.alpha = alpha;
    }

    /** What a piece draws, at the moment the queue is really drawn. */
    private interface Drawing { void draw(MatrixStack at, VertexConsumer out); }

    private static final class Piece {
        final Identifier texture;
        final MatrixStack.Entry at;
        final Drawing drawing;
        final boolean soft, first;                           // a gradient; the handle seen from behind
        Drawing shine;                                       // what the shine lies on (it may need other places in the picture), or null

        Piece(Identifier texture, MatrixStack.Entry at, Drawing drawing, boolean shines, boolean soft, boolean first) {
            this.texture = texture;
            this.at = at;
            this.drawing = drawing;
            this.soft = soft;
            this.first = first;
            shine = shines ? drawing : null;
        }
    }

    /** Tells which picture a layer of our own shows. Without it the layer's description is read once. */
    public static void know(RenderLayer layer, Identifier texture) {
        if (layer != null && texture != null) TEXTURES.put(layer, texture);
    }

    private static Identifier texture(RenderLayer layer) {
        Identifier id = TEXTURES.get(layer);
        if (id == null) {
            Matcher m = SAMPLER.matcher(layer.toString());
            Identifier read = m.find() ? Identifier.tryParse(m.group(1)) : null;
            if (TEXTURES.size() > 256) TEXTURES.clear();
            TEXTURES.put(layer, id = read == null ? NONE : read);
        }
        return id == NONE ? null : id;
    }

    /** Like entity_translucent, but not sorted from back to front: our order is the point. */
    private static RenderLayer layer(Identifier texture) {
        return LAYERS.computeIfAbsent(texture, id -> RenderLayer.of("krovex_clear_shield", RenderSetup.builder(RenderPipelines.ENTITY_TRANSLUCENT)
                .texture("Sampler0", id).useLightmap().useOverlay().build()));
    }

    private int faded(int argb) { return Math.round((argb >>> 24) * alpha) << 24 | argb & 0xFFFFFF; }

    /** False = not one of ours (no picture found, or an error): the caller queues it the normal way. */
    private boolean add(MatrixStack matrices, RenderLayer layer, Sprite sprite, boolean part, boolean glint, Drawing drawing) {
        if (ClearShield.broken()) return false;
        try {
            boolean onlyShine = layer == RenderLayers.entityGlint();         // the shine of a banner or a skin, for the piece before it
            if (onlyShine) {
                if (pieces.isEmpty()) return false;
                pieces.getLast().shine = drawing;
            } else {
                Identifier texture = sprite != null ? sprite.getAtlasId() : texture(layer);
                if (texture == null) return false;
                String name = sprite == null ? "" : sprite.getContents().getId().getPath();
                boolean first = part && pieces.isEmpty() && behind(matrices.peek());
                // a banner's pieces shine as a whole (that comes as a piece of its own), a part says it itself
                Piece piece = new Piece(texture, matrices.peek().copy(), drawing, glint || !part, name.endsWith("/gradient") || name.endsWith("/gradient_up"), first);
                pieces.add(piece);
                if (first) to.getBatchingQueue(HANDLE).submitCustom(matrices, layer(texture), (at, out) -> drawHandle(piece, out));
                else if (!textures.contains(texture)) {
                    textures.add(texture);
                    to.getBatchingQueue(Math.max(HANDLE + 1, LAST - textures.size() + 1)).submitCustom(matrices, layer(texture), (at, out) -> draw(texture, out));
                }
            }
            if ((glint || onlyShine) && !shine) {
                shine = true;
                to.getBatchingQueue(SHINE).submitCustom(matrices, RenderLayers.entityGlint(), (at, out) -> draw(null, out));
            }
            return true;
        } catch (RuntimeException | LinkageError e) {
            ClearShield.fail(e);
            return false;
        }
    }

    /** The eye is on the handle's side of the plate (which lies from -2 to -1 of 16 along z). */
    private static boolean behind(MatrixStack.Entry at) {
        return new Matrix4f(at.getPositionMatrix()).invert().transformPosition(new Vector3f()).z > -1 / 16f;
    }

    /** All pieces of one picture, or all of them for the shine. */
    private void draw(Identifier texture, VertexConsumer out) {
        try {
            if (texture != null) drawOthers();
            MatrixStack stack = new MatrixStack();
            Facing facing = new Facing(out);
            int top = pieces.size() - 1;
            for (int i = top; i >= 0; i--) {
                Piece p = pieces.get(i);
                if (texture == null ? p.shine != null : !p.first && !p.soft && texture.equals(p.texture)) draw(p, texture == null ? p.shine : p.drawing, top - i, stack, facing);
            }
            if (texture != null) for (int i = 0; i <= top; i++) {
                Piece p = pieces.get(i);
                if (p.soft && texture.equals(p.texture)) draw(p, p.drawing, top - i, stack, facing);
            }
        } catch (RuntimeException | LinkageError e) {
            ClearShield.fail(e);
        }
    }

    private void drawHandle(Piece p, VertexConsumer out) {
        try {
            drawOthers();
            draw(p, p.drawing, 0, new MatrixStack(), new Facing(out));
        } catch (RuntimeException | LinkageError e) {
            ClearShield.fail(e);
        }
    }

    private static void draw(Piece p, Drawing drawing, int below, MatrixStack stack, Facing out) {
        stack.peek().copy(p.at);
        stack.peek().getPositionMatrix().scaleLocal(p.first ? 1 - STEP : 1 + below * STEP);       // a banner brings the handle once more: that one lies below
        drawing.draw(stack, out);
    }

    /** Items, chests, beds and signs wait in buffers of their own until the very end. Draws them now, or the shield would cut them out instead of letting them through. */
    private void drawOthers() {
        if (others) return;
        others = true;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;                              // a test without a game
        VertexConsumerProvider.Immediate all = mc.getBufferBuilders().getEntityVertexConsumers();
        all.draw(TexturedRenderLayers.getEntitySolid());
        all.draw(TexturedRenderLayers.getEntityCutout());
        all.draw(TexturedRenderLayers.getBeds());
        all.draw(TexturedRenderLayers.getShulkerBoxes());
        all.draw(TexturedRenderLayers.getSign());
        all.draw(TexturedRenderLayers.getHangingSign());
        all.draw(TexturedRenderLayers.getChest());
        all.draw(TexturedRenderLayers.getItemTranslucentCull());
        all.draw(TexturedRenderLayers.getBlockTranslucentCull());
    }

    /** Lets only the faces through that look at the eye. Decided once per quad, so a buffer never gets half of one. */
    private static final class Facing implements VertexConsumer {
        private final VertexConsumer out;
        private int corner;
        private boolean seen;

        Facing(VertexConsumer out) { this.out = out; }

        @Override
        public void vertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            if ((corner++ & 3) == 0) seen = x * nx + y * ny + z * nz < 0;
            if (seen) out.vertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
        }

        @Override public VertexConsumer vertex(float x, float y, float z) { out.vertex(x, y, z); return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { out.color(r, g, b, a); return this; }
        @Override public VertexConsumer color(int argb) { out.color(argb); return this; }
        @Override public VertexConsumer texture(float u, float v) { out.texture(u, v); return this; }
        @Override public VertexConsumer overlay(int u, int v) { out.overlay(u, v); return this; }
        @Override public VertexConsumer light(int u, int v) { out.light(u, v); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { out.normal(x, y, z); return this; }
        @Override public VertexConsumer lineWidth(float w) { out.lineWidth(w); return this; }
    }

    /** Makes the colours of a piece that draws itself see-through. */
    private static final class Faded implements VertexConsumer {
        private final VertexConsumer out;
        private final float alpha;

        Faded(VertexConsumer out, float alpha) { this.out = out; this.alpha = alpha; }

        private int fade(int argb) { return Math.round((argb >>> 24) * alpha) << 24 | argb & 0xFFFFFF; }

        @Override
        public void vertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            out.vertex(x, y, z, fade(color), u, v, overlay, light, nx, ny, nz);
        }

        @Override public VertexConsumer vertex(float x, float y, float z) { out.vertex(x, y, z); return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { out.color(r, g, b, Math.round(a * alpha)); return this; }
        @Override public VertexConsumer color(int argb) { out.color(fade(argb)); return this; }
        @Override public VertexConsumer texture(float u, float v) { out.texture(u, v); return this; }
        @Override public VertexConsumer overlay(int u, int v) { out.overlay(u, v); return this; }
        @Override public VertexConsumer light(int u, int v) { out.light(u, v); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { out.normal(x, y, z); return this; }
        @Override public VertexConsumer lineWidth(float w) { out.lineWidth(w); return this; }
    }

    // ------------------------------------------------------------------ what a shield is made of

    /** One wrapper = one shield: its pieces stay together whatever order they ask for. */
    @Override public RenderCommandQueue getBatchingQueue(int order) { return this; }

    @Override
    public void submitModelPart(ModelPart part, MatrixStack matrices, RenderLayer layer, int light, int overlay, Sprite sprite, boolean sheeted,
                                boolean glint, int tint, ModelCommandRenderer.CrumblingOverlayCommand cracks, int outline) {
        int argb = faded(tint);
        if (!add(matrices, layer, sprite, true, glint, (at, out) -> part.render(at, sprite == null ? out : sprite.getTextureSpecificVertexConsumer(out), light, overlay, argb)))
            to.submitModelPart(part, matrices, layer, light, overlay, sprite, sheeted, glint, tint, cracks, outline);
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, MatrixStack matrices, RenderLayer layer, int light, int overlay, int tint,
                                Sprite sprite, int outline, ModelCommandRenderer.CrumblingOverlayCommand cracks) {
        int argb = faded(tint);
        if (!add(matrices, layer, sprite, false, false, (at, out) -> {
            model.setAngles(state);
            model.render(at, sprite == null ? out : sprite.getTextureSpecificVertexConsumer(out), light, overlay, argb);
        })) to.submitModel(model, state, matrices, layer, light, overlay, tint, sprite, outline, cracks);
    }

    @Override
    public void submitCustom(MatrixStack matrices, RenderLayer layer, Custom custom) {
        if (!add(matrices, layer, null, false, false, (at, out) -> custom.render(at.peek(), new Faded(out, alpha)))) to.submitCustom(matrices, layer, custom);
    }

    // ------------------------------------------------------------------ nothing a shield uses: passed on as it is

    @Override public void submitCustom(LayeredCustom custom) { to.submitCustom(custom); }

    @Override
    public void submitShadowPieces(MatrixStack m, float radius, List<EntityRenderState.ShadowPiece> list) { to.submitShadowPieces(m, radius, list); }

    @Override
    public void submitLabel(MatrixStack m, Vec3d at, int y, Text text, boolean seen, int light, double distance, CameraRenderState camera) {
        to.submitLabel(m, at, y, text, seen, light, distance, camera);
    }

    @Override
    public void submitText(MatrixStack m, float x, float y, OrderedText text, boolean shadow, TextRenderer.TextLayerType type, int light, int color, int back, int outline) {
        to.submitText(m, x, y, text, shadow, type, light, color, back, outline);
    }

    @Override public void submitFire(MatrixStack m, EntityRenderState state, Quaternionf turn) { to.submitFire(m, state, turn); }
    @Override public void submitLeash(MatrixStack m, EntityRenderState.LeashData data) { to.submitLeash(m, data); }
    @Override public void submitBlock(MatrixStack m, BlockState state, int light, int overlay, int outline) { to.submitBlock(m, state, light, overlay, outline); }
    @Override public void submitMovingBlock(MatrixStack m, MovingBlockRenderState state) { to.submitMovingBlock(m, state); }

    @Override
    public void submitBlockStateModel(MatrixStack m, RenderLayer layer, BlockStateModel model, float r, float g, float b, int light, int overlay, int outline) {
        to.submitBlockStateModel(m, layer, model, r, g, b, light, overlay, outline);
    }

    @Override
    public void submitItem(MatrixStack m, ItemDisplayContext ctx, int light, int overlay, int outline, int[] tints, List<BakedQuad> quads, RenderLayer layer,
                           ItemRenderState.Glint glint) {
        to.submitItem(m, ctx, light, overlay, outline, tints, quads, layer, glint);
    }
}
