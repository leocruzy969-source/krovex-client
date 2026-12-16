package com.krovex.client.gui.kx.screens.pause;

import net.minecraft.client.gui.render.state.TexturedQuadGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import org.joml.Matrix3x2f;

import java.lang.ref.WeakReference;

/**
 * The real alpha fade of the new pause screen's big player model. In 1.21.11 a GUI entity is drawn into its own
 * offscreen texture (SpecialGuiElementRenderer / EntityGuiElementRenderer) and that texture is then blitted to the GUI
 * as ONE TexturedQuadGuiElementRenderState with one colour. For the pause model only:
 * <ol>
 *   <li>{@link PauseModel} marks its fresh render state with {@link #mark} (where the fade starts / ends, GUI px);</li>
 *   <li>KrovexGuiEntityFadeMixin (SpecialGuiElementRenderer.renderElement HEAD) sees the marked state, builds the same
 *       quad vanilla builds and remembers it here ({@link #claim});</li>
 *   <li>KrovexFadeQuadMixin (TexturedQuadGuiElementRenderState.setupVertices HEAD) emits that one quad as a solid part
 *       plus thin strips whose vertex colour goes from 1 to 0 alpha ({@link #emit}). The pipeline
 *       (GUI_TEXTURED_PREMULTIPLIED_ALPHA) multiplies the texture by the vertex colour, so the model itself fades.</li>
 * </ol>
 * Every other GUI entity (inventory, Cosmetics preview ...) is never marked and stays untouched. If a hook is missing
 * at runtime (require = 0) the model is simply drawn unfaded. Render thread only.
 */
public final class PauseFade {
    private PauseFade() {}

    /** Strips over the fading part (vertex colours interpolate inside each, so the ramp is smooth). */
    private static final int STRIPS = 14;

    private static WeakReference<EntityRenderState> marked = new WeakReference<>(null);
    private static float markStart, markEnd;

    private static TexturedQuadGuiElementRenderState pendingQuad;
    private static float quadStart, quadEnd;

    /** Marks {@code state} (the one about to go to DrawContext.addEntity): solid down to {@code startY}, 0 at {@code endY} (GUI px). */
    public static void mark(EntityRenderState state, float startY, float endY) {
        marked = new WeakReference<>(state);
        markStart = startY;
        markEnd = Math.max(startY + 1, endY);
    }

    /** Fade range for {@code state} ({start, end}) when it is the marked one, else null. */
    public static float[] rangeFor(EntityRenderState state) {
        if (state == null || marked.get() != state) return null;
        return new float[] {markStart, markEnd};
    }

    /** Remembers the blit quad built for the marked state. */
    public static void claim(TexturedQuadGuiElementRenderState quad, float[] range) {
        pendingQuad = quad;
        quadStart = range[0];
        quadEnd = range[1];
    }

    /**
     * Emits the faded vertices for {@code quad} when it is the claimed one (then returns true and the caller skips
     * vanilla's 4 vertices). Same vertex order as vanilla (TL, BL, BR, TR per quad).
     */
    public static boolean emit(TexturedQuadGuiElementRenderState quad, VertexConsumer vc) {
        // kept (not cleared) so a second setupVertices of the same quad fades too; the next claim replaces it
        if (pendingQuad == null || pendingQuad != quad) return false;
        Matrix3x2f pose = quad.pose();
        float x1 = quad.x1(), y1 = quad.y1(), x2 = quad.x2(), y2 = quad.y2();
        float u1 = quad.u1(), u2 = quad.u2(), v1 = quad.v1(), v2 = quad.v2();
        if (y2 <= y1) return true;
        float start = Math.max(y1, Math.min(y2, quadStart));
        float end = quadEnd;
        // solid part
        if (start > y1) strip(vc, pose, x1, x2, y1, start, 1f, 1f, y1, y2, u1, u2, v1, v2);
        // fading part (nothing is drawn below end)
        float stop = Math.min(y2, end);
        if (stop > start) {
            float span = end - quadStart;
            for (int i = 0; i < STRIPS; i++) {
                float ya = start + (stop - start) * i / STRIPS, yb = start + (stop - start) * (i + 1) / STRIPS;
                float aa = alphaAt((ya - quadStart) / span), ab = alphaAt((yb - quadStart) / span);
                if (aa <= 0 && ab <= 0) continue;
                strip(vc, pose, x1, x2, ya, yb, aa, ab, y1, y2, u1, u2, v1, v2);
            }
        }
        return true;
    }

    /** 1 at t = 0, 0 at t = 1, eased at both ends (smoothstep). */
    private static float alphaAt(float t) {
        if (t <= 0) return 1;
        if (t >= 1) return 0;
        return 1 - t * t * (3 - 2 * t);
    }

    private static void strip(VertexConsumer vc, Matrix3x2f pose, float x1, float x2, float ya, float yb, float aTop, float aBottom,
                              float y1, float y2, float u1, float u2, float v1, float v2) {
        float va = v1 + (v2 - v1) * (ya - y1) / (y2 - y1), vb = v1 + (v2 - v1) * (yb - y1) / (y2 - y1);
        int ct = pm(aTop), cb = pm(aBottom);
        vc.vertex(pose, x1, ya).texture(u1, va).color(ct);
        vc.vertex(pose, x1, yb).texture(u1, vb).color(cb);
        vc.vertex(pose, x2, yb).texture(u2, vb).color(cb);
        vc.vertex(pose, x2, ya).texture(u2, va).color(ct);
    }

    /** White at alpha a, premultiplied (the pipeline is premultiplied: colour = (a, a, a, a)). */
    private static int pm(float a) {
        int v = Math.round(Math.max(0, Math.min(1, a)) * 255);
        return v << 24 | v << 16 | v << 8 | v;
    }
}
