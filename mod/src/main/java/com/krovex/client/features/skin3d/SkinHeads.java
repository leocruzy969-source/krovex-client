package com.krovex.client.features.skin3d;

import com.krovex.client.features.Features;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.block.entity.SkullBlockEntityModel;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.texture.PlayerSkinCache;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3D Skin on player heads: placed, as items and worn. All three go through one method of the game that only knows a
 * render layer, so the skin behind a layer is remembered when the layer is made. Everything that is not a plain player
 * head with a normal skin is left exactly as it was.
 */
public final class SkinHeads {
    private SkinHeads() {}

    /** On the head model (mixin): its hat part, or null when it has none. */
    public interface Hat {
        ModelPart krovexHat();
    }

    /** A head block is smaller than a block and often stands next to others: a little thinner than on a player. */
    private static final double THINNER = .7;
    /** Blocks for this many faces between two drawings; the heads after that stay flat (a hall full of heads). */
    private static final int BUDGET = 40000;
    /** A matrix this big (squared) is an item picture on the screen, not something in the world. */
    private static final float ON_SCREEN = 4;

    /** Layers live as long as the game keeps them, which is always, one per skin. */
    private static final Map<RenderLayer, Identifier> SKINS = new ConcurrentHashMap<>();
    private static boolean broken, hooked, drawn = true, on;
    private static int faces;
    private static float thickness, far;

    /** Also remembered while the module is off: the game asks for a layer only once per head. */
    public static void remember(RenderLayer layer, Identifier skin) {
        if (layer != null && skin != null) SKINS.put(layer, skin);
    }

    /** The head model posed itself, so the switch for its flat hat works (without it the hat would be drawn twice). */
    public static void hooked() { hooked = true; }

    /** What is queued instead of the plain state: the same numbers, and the blocks that replace the flat hat. */
    public static final class State extends SkullBlockEntityModel.SkullModelState implements OrderedRenderCommandQueue.Custom {
        private final SkinMesh mesh;
        private final float size;
        private final int light;

        private State(SkullBlockEntityModel.SkullModelState from, SkinMesh mesh, float size, int light) {
            poweredTicks = from.poweredTicks;
            yaw = from.yaw;
            pitch = from.pitch;
            this.mesh = mesh;
            this.size = size;
            this.light = light;
        }

        @Override
        public void render(MatrixStack.Entry at, VertexConsumer out) {
            drawn = true;
            if (broken) return;
            try {
                mesh.emit(SkinMesh.Part.HAT, at, out, size, light, OverlayTexture.DEFAULT_UV, -1);
            } catch (RuntimeException | LinkageError e) {
                stop(e);
            }
        }
    }

    /** The state to queue for this head, or null = leave it alone. */
    public static State state(Object model, Object plain, MatrixStack matrices, RenderLayer layer, int light, int outline, boolean cracks) {
        if (broken || !hooked || Skin3D.taken()) return null;
        if (drawn || faces == 0) {   // the first head after a drawing: settings are read once, not per head
            drawn = false;
            faces = 0;
            settings();
        }
        if (!on) return null;
        // A glowing outline and the cracks of a block being broken follow the game's own shape.
        if (outline != 0 || cracks || !(model instanceof Hat head) || !(plain instanceof SkullBlockEntityModel.SkullModelState from)) return null;
        Identifier skin = layer == null ? null : SKINS.get(layer);
        if (skin == null) return null;
        try {
            ModelPart hat = head.krovexHat();
            if (hat == null || SkinBoxes.kind(hat) != SkinBoxes.HAT) return null;
            Matrix4f at = matrices.peek().getPositionMatrix();
            boolean screen = onScreen(at);
            if (!screen && tooFar(at)) return null;
            SkinMesh mesh = SkinMesh.of(skin, false);
            if (mesh == null || !mesh.has(SkinMesh.Part.HAT)) return null;
            int quads = mesh.quads(SkinMesh.Part.HAT);
            if (quads <= 0 || !screen && faces + quads > BUDGET) return null;   // a picture on the screen is drawn once and kept
            faces += quads;
            return new State(from, mesh, thickness, light);
        } catch (RuntimeException | LinkageError e) {
            stop(e);
            return null;
        }
    }

    private static void settings() {
        on = Skin3D.on() && Features.flag(Skin3D.ID, Skin3D.HEADS, true);
        if (!on) return;
        thickness = (float) (THINNER * Math.clamp(Features.value(Skin3D.ID, Skin3D.HEAD_SIZE, Skin3D.HEAD_SIZE_DEFAULT), Skin3D.HEAD_SIZE_MIN, Skin3D.HEAD_SIZE_MAX));
        float blocks = (float) Math.clamp(Features.value(Skin3D.ID, Skin3D.DISTANCE, Skin3D.DISTANCE_DEFAULT), Skin3D.DISTANCE_MIN, Skin3D.DISTANCE_MAX);
        far = blocks * blocks;
    }

    private record Look(float thickness) {}
    private static Look look = new Look(0);

    /**
     * The game draws an item in a slot once and keeps that picture for as long as the item's key stays the same. So a head
     * gets one word more in its key once its blocks are ready, or it would stay flat (or 3D after the module is off).
     */
    public static Object itemKey(Object data) {
        if (broken || !hooked || Skin3D.taken() || !(data instanceof PlayerSkinCache.Entry entry)) return null;
        try {
            settings();
            if (!on || entry.getTextures() == null) return null;
            SkinMesh mesh = SkinMesh.of(entry.getTextures().body().texturePath(), false);
            if (mesh == null || !mesh.has(SkinMesh.Part.HAT)) return null;
            if (look.thickness != thickness) look = new Look(thickness);
            return look;
        } catch (RuntimeException | LinkageError e) {
            stop(e);
            return null;
        }
    }

    /** Queues the blocks, turned like the head itself (it has no offset of its own). */
    public static void queue(State state, MatrixStack matrices, OrderedRenderCommandQueue queue, RenderLayer layer) {
        matrices.push();
        try {
            matrices.multiply(new Quaternionf().rotationZYX(0, (float) Math.toRadians(state.yaw), (float) Math.toRadians(state.pitch)));
            queue.submitCustom(matrices, layer, state);
        } catch (RuntimeException | LinkageError e) {
            stop(e);
        } finally {
            matrices.pop();
        }
    }

    private static boolean onScreen(Matrix4f m) { return m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02() > ON_SCREEN; }

    /** In the world the matrix still starts at the camera, so its offset is the distance. */
    private static boolean tooFar(Matrix4f m) {
        return m.m30() * m.m30() + m.m31() * m.m31() + m.m32() * m.m32() > far;
    }

    private static void stop(Throwable e) {
        if (broken) return;
        broken = true;
        LoggerFactory.getLogger("krovex-client").warn("3D Skin: player heads stay flat until the next start", e);
    }
}
