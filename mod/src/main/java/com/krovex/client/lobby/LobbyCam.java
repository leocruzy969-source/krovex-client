package com.krovex.client.lobby;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Where the lobby camera stands and looks. Blocks, y up, +x east, +z south (like the game).
 *
 * @param ex,ey,ez the eye
 * @param tx,ty,tz the point it looks at (picture centre before the shift)
 * @param fov      vertical field of view in degrees
 * @param shiftX   moves the picture sideways by this part of half its width (lens shift, no turn): +.2 = everything a bit to the right
 * @param shiftY   the same up (+) and down (-), part of half its height
 * @param focus    distance in blocks that is sharp
 * @param blur     how fast it gets blurry behind (and in front of) the focus: 0 = all sharp, 1 = strong
 */
public record LobbyCam(float ex, float ey, float ez, float tx, float ty, float tz, float fov, float shiftX, float shiftY, float focus, float blur) {

    /** Between this camera (t = 0) and {@code b} (t = 1); the caller eases t. */
    public LobbyCam to(LobbyCam b, float t) {
        if (t <= 0) return this;
        if (t >= 1) return b;
        return new LobbyCam(m(ex, b.ex, t), m(ey, b.ey, t), m(ez, b.ez, t), m(tx, b.tx, t), m(ty, b.ty, t), m(tz, b.tz, t),
                m(fov, b.fov, t), m(shiftX, b.shiftX, t), m(shiftY, b.shiftY, t), m(focus, b.focus, t), m(blur, b.blur, t));
    }

    private static float m(float a, float b, float t) { return a + (b - a) * t; }

    /** Projection x view for a picture {@code aspect} wide (depth -1..1, OpenGL clip space; y up). */
    public Matrix4f matrix(float aspect) {
        Matrix4f p = new Matrix4f().setPerspective((float) Math.toRadians(fov), aspect, .05f, 512f);
        Matrix4f shift = new Matrix4f().translation(shiftX, shiftY, 0);
        return shift.mul(p).lookAt(ex, ey, ez, tx, ty, tz, 0, 1, 0);
    }

    /** Where a point is in a picture of w x h pixels (y down): {x, y, distance along the view}; distance &lt;= 0 = behind the camera. */
    public float[] project(float x, float y, float z, float w, float h) {
        Vector4f v = matrix(w / h).transform(new Vector4f(x, y, z, 1));
        if (v.w <= .001f) return new float[] {0, 0, -1};
        return new float[] {(v.x / v.w * .5f + .5f) * w, (.5f - v.y / v.w * .5f) * h, v.w};
    }

    /** The direction (unit) through a pixel of a w x h picture, for clicks and for looking at the mouse. */
    public Vector3f ray(float px, float py, float w, float h) {
        Matrix4f inv = matrix(w / h).invert();
        float nx = px / w * 2 - 1, ny = 1 - py / h * 2;
        Vector4f far = inv.transform(new Vector4f(nx, ny, 1, 1));
        far.div(far.w);
        return new Vector3f(far.x - ex, far.y - ey, far.z - ez).normalize();
    }
}
