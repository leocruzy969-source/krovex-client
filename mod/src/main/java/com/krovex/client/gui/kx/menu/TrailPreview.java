package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.Features;
import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The trail on the Cosmetics preview: the preview model walks in place, and small copies of the trail's particles
 * (the game's own particle pictures, drawn flat in the menu) drift away behind it as if it were walking forward.
 * Real particles are never spawned and nothing is sent anywhere: this is only a picture on the page.
 * Positions are in the model's own space (x sideways, y up, z along its back), projected like the hitbox preview,
 * so the trail stays behind the model while it turns.
 */
final class TrailPreview {
    private TrailPreview() {}

    /** Which way "behind" is along z in the model's space. */
    private static final float BACK = 1f;
    /** How fast the model "walks" (blocks per second): the trail is left behind at this speed. */
    private static final float WALK = 1.6f;
    private static final int MAX = 80;

    private static final class P {
        float x, y, z, vx, vy, vz, age, life, size;
        int colour, frames, frame0;
        String tex;
    }

    private static final List<P> LIVE = new ArrayList<>();
    private static final Random RNG = new Random();
    private static int trail = -1;
    private static long lastNanos;
    private static float spawnTimer;

    /** Steps the trail by real time; spawns while {@code walking}. Call once per frame before drawing. */
    static void step(int picked, boolean walking) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Math.min(.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        if (picked != trail) { LIVE.clear(); trail = picked; }
        if (picked <= 0) return;
        for (int i = LIVE.size() - 1; i >= 0; i--) {
            P p = LIVE.get(i);
            p.age += dt;
            if (p.age >= p.life) { LIVE.remove(i); continue; }
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.z += (p.vz + (walking ? WALK * BACK : 0)) * dt;
        }
        if (!walking) return;
        float every = picked == 2 ? .30f : picked == 4 ? .25f : .15f;     // like the real trail: hearts and notes are fewer
        spawnTimer += dt;
        while (spawnTimer >= every) {
            spawnTimer -= every;
            if (LIVE.size() < MAX) LIVE.add(make(picked));
        }
    }

    /** Forgets the particles (the page is not showing a walking model). */
    static void clear() { LIVE.clear(); lastNanos = 0; }

    private static P make(int t) {
        P p = new P();
        p.x = (RNG.nextFloat() - .5f) * .35f;
        p.y = .12f + RNG.nextFloat() * .55f;
        p.z = BACK * (.35f + RNG.nextFloat() * .15f);
        p.life = 1f;
        p.size = .12f;
        p.colour = 0xFFFFFFFF;
        p.frames = 1;
        switch (t) {
            case 1 -> { p.tex = "generic_"; p.frames = 8; p.colour = Features.accentBright() | 0xFF000000; p.vy = .15f; p.life = .9f; p.size = .11f; }
            case 2 -> { p.tex = "heart"; p.y += .5f; p.vy = .35f; p.size = .2f; p.life = 1f; }
            case 3 -> { p.tex = "flame"; p.vy = .2f; p.life = .55f; p.size = .1f; }
            case 4 -> { p.tex = "note"; p.y += .6f; p.vy = .25f; p.size = .2f; p.life = .9f;
                p.colour = 0xFF000000 | java.awt.Color.HSBtoRGB(RNG.nextFloat(), .85f, 1f) & 0xFFFFFF; }
            case 5 -> { if (RNG.nextInt(3) == 0) { p.tex = "glitter_"; p.frames = 8; } else { p.tex = "glow"; p.colour = 0xFFFFFFFF; }
                p.vy = .1f; p.life = 1.1f; p.size = .1f; }
            case 6 -> { p.tex = "generic_"; p.frames = 8; p.y += .5f; p.vx = (RNG.nextFloat() - .5f) * .4f; p.vz = (RNG.nextFloat() - .5f) * .4f;
                p.vy = -.15f; p.life = 1.3f; p.size = .1f; p.colour = 0xFFF2F6FF; }
            case 7 -> { p.tex = "bubble_pop_"; p.frames = 5; p.y += .3f; p.vy = .4f; p.life = .45f; p.size = .15f; }
            case 8 -> { p.tex = "cherry_"; p.frame0 = RNG.nextInt(12); p.frames = 0; p.y += .9f; p.vy = -.45f;
                p.vx = (RNG.nextFloat() - .5f) * .3f; p.life = 1.3f; p.size = .15f; }
            case 9 -> { p.tex = "glow"; p.colour = RNG.nextInt(4) == 0 ? 0xFF9DFFE4 : 0xFFCDE6FF; p.y += .3f;
                p.vx = (RNG.nextFloat() - .5f) * .6f; p.vz = (RNG.nextFloat() - .5f) * .6f; p.vy = .4f; p.life = .6f; p.size = .09f; }
            default -> { int g = 70 + RNG.nextInt(50); p.tex = "generic_"; p.frames = 8; p.colour = 0xFF000000 | g << 16 | g << 8 | g;
                p.vy = .2f; p.life = 1.1f; p.size = .16f; }
        }
        return p;
    }

    /**
     * Draws the particles that are {@code behind} the model (further from the viewer) or the ones in front of it,
     * projected like the model in the box (x, y, w, h) with the turn {@code q}.
     */
    static void draw(PlayerEntityRenderState ps, Quaternionf q, float x, float y, float w, float h, float blocksTall, boolean behind) {
        if (LIVE.isEmpty()) return;
        float[] c = VisualPreviews.place(x, y, w, h, blocksTall);
        Matrix3x2f back = new Matrix3x2f(Kx.c.getMatrices()).invert();
        float[] o = VisualPreviews.project(ps, q, c, back, 0, 0, 0), up = VisualPreviews.project(ps, q, c, back, 0, 1, 0);
        float unitsPerBlock = (float) Math.hypot(up[0] - o[0], up[1] - o[1]);   // design units per block, whatever the menu's scale
        for (P p : LIVE) {
            float depth = q.transform(new Vector3f(p.x, p.y, p.z)).z;
            if ((depth > 0) != behind) continue;                         // +z of the turned point = away from the viewer
            float[] d = VisualPreviews.project(ps, q, c, back, p.x, p.y, p.z);
            float k = p.age / p.life;
            float alpha = k < .15f ? k / .15f : k > .6f ? 1 - (k - .6f) / .4f : 1;
            int frame = p.frames > 1 ? Math.min(p.frames - 1, (int) (k * p.frames)) : 0;
            String name = p.frames > 1 ? p.tex + (p.tex.startsWith("generic") || p.tex.startsWith("glitter") ? p.frames - 1 - frame : frame)
                    : p.frames == 0 ? p.tex + p.frame0 : p.tex;
            float size = 1.5f * p.size * unitsPerBlock * (p.tex.startsWith("generic") ? 1.4f - .4f * k : 1f);
            int a = Math.round(((p.colour >>> 24) & 0xFF) * Math.clamp(alpha, 0, 1));
            sprite(Identifier.ofVanilla("textures/particle/" + name + ".png"), d[0], d[1], size, a << 24 | p.colour & 0xFFFFFF);
        }
    }

    private static void sprite(Identifier id, float cx, float cy, float size, int colour) {
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(Kx.px(cx - size / 2), Kx.px(cy - size / 2));
        float k = Kx.px(size) / 16f;
        m.scale(k, k);
        Kx.c.drawTexture(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, 16, 16, 16, 16, Kx.raw(colour));
        m.popMatrix();
    }
}
