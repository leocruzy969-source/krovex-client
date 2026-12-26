package com.krovex.client.features.anim;

/** Minecraft's own pose from the same input, for drawing outside the game (in the game the real model is used). */
public final class AnimVanilla {
    private AnimVanilla() {}

    public static void pose(AnimPose p, AnimIn in) {
        for (int i = 0; i < 6; i++) p.length[i] = 1;
        float a = Math.min(1, in.move * (.55f + .45f * in.run)), s = in.stride;
        p.at[0].set(0, 0, 0); p.at[1].set(0, 0, 0);
        p.at[2].set(-5, 2, 0); p.at[3].set(5, 2, 0); p.at[4].set(-1.9f, 12, 0); p.at[5].set(1.9f, 12, 0);
        float legs = (float) Math.sin(s) * 1.4f * a, arms = (float) Math.sin(s) * a, sway = (float) Math.cos(in.time * 1.8f) * .05f + .05f, pitch = (float) Math.sin(in.time * 1.34f) * .05f;
        float body = 0;
        float ra = arms + pitch, la = -arms - pitch, rRoll = sway, lRoll = -sway;
        if (in.sneak > 0) {
            float k = in.sneak;
            body = .5f * k;
            ra += .4f * k; la += .4f * k;
            p.at[0].y = 3.2f * k; p.at[1].y = 4.2f * k; p.at[2].y = p.at[3].y = 2 + 3.2f * k;
            p.at[4].y = p.at[5].y = 12 + .2f * k; p.at[4].z = p.at[5].z = 4 * k;
            for (int i = 0; i < 6; i++) p.at[i].y += 2 * k;                 // the game draws the whole sneaking player 2 px lower
        }
        float yaw = 0;
        if (in.swing > 0) {
            float q = in.swing;
            yaw = (float) Math.sin(Math.sqrt(q) * Math.PI * 2) * .2f * (in.swingLeft ? -1 : 1);
            float f = 1 - (1 - q) * (1 - q) * (1 - q) * (1 - q), g = (float) Math.sin(f * Math.PI), h = (float) Math.sin(q * Math.PI) * -(in.lookPitch - .7f) * .75f;
            if (in.swingLeft) { la -= g * 1.2f + h; lRoll += (float) Math.sin(q * Math.PI) * .4f; } else { ra -= g * 1.2f + h; rRoll -= (float) Math.sin(q * Math.PI) * .4f; }
        }
        if (in.climb > 0) { ra -= .6f; la -= .6f; }
        ra -= .628f * in.seat; la -= .628f * in.seat;
        p.turn[0].rotationZYX(0, yaw, body);
        p.turn[1].rotationZYX(0, in.lookYaw, in.lookPitch);
        p.turn[2].rotationZYX(rRoll, yaw, ra);
        p.turn[3].rotationZYX(lRoll, yaw, la);
        float up = 1 - in.seat, sit = -1.4137f * in.seat;
        p.turn[4].rotationZYX(.005f + .0735f * in.seat, .314f * in.seat, sit - legs * up);
        p.turn[5].rotationZYX(-.005f - .0735f * in.seat, -.314f * in.seat, sit + legs * up);
    }
}
