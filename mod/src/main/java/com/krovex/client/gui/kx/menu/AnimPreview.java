package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.PlayerAnims;
import com.krovex.client.features.anim.AnimDemo;
import com.krovex.client.features.anim.AnimIn;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.modules.ModuleState;

/** The Player Animations preview: your own player going through every movement with the styles picked right now. */
final class AnimPreview {
    private AnimPreview() {}

    private static final AnimIn IN = new AnimIn();

    static void draw(ModuleState s, float x, float y, float w, float h) {
        var ps = VisualPreviews.playerState();
        if (ps == null) return;
        float t = System.nanoTime() / 1_000_000L % (long) (AnimDemo.LENGTH * 1000) / 1000f;
        float up = AnimDemo.fill(IN, t);
        PlayerAnims.preview(ps, t);
        // a slow turn between seeing the front and the back
        float yaw = -35 + 185 * (.5f - .5f * (float) Math.cos(System.nanoTime() / 1e9 % 22 / 22 * Math.PI * 2));
        float tall = 3.1f, unit = h / tall;
        VisualPreviews.model(ps, x, y + unit * (.2f - up), w, h, tall, VisualPreviews.view(yaw, -8));
        Kx.chip(AnimDemo.name(t), x + 10, y + 10);
    }
}
