package com.krovex.client.lobby;

import com.krovex.client.features.EmoteDuo;
import com.krovex.client.features.EmotePoses;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How somebody in the lobby stands, walks or sits at one moment: origin, rotation and length of the six body parts, in the
 * game's model space like {@link EmotePoses} (pixels; -x = the player's right, -z = forward, y DOWN: neck 0, hips 12,
 * ground 24). An emote is laid over it with its own weight. Only maths.
 */
final class LobbyPose {
    static final int BODY = EmotePoses.BODY, HEAD = EmotePoses.HEAD, RIGHT_ARM = EmotePoses.RIGHT_ARM,
            LEFT_ARM = EmotePoses.LEFT_ARM, RIGHT_LEG = EmotePoses.RIGHT_LEG, LEFT_LEG = EmotePoses.LEFT_LEG;
    private static final float PI = (float) Math.PI, UNIT = .9375f / 16;
    /** Half a step in pixels and the part of a cycle (two steps) a foot is on the ground: walking and running. */
    private static final float STEP = 7.2f, RUN_STEP = 8.6f, DOWN = .5f, RUN_DOWN = .37f;

    /** How far the body gets in one full cycle while each foot stays put on the ground; {@code run} 0 = walking .. 1 = running. */
    static float cycle(float run) { return 2 * mix(STEP, RUN_STEP, run) / mix(DOWN, RUN_DOWN, run) * UNIT; }

    final Vector3f[] at = new Vector3f[6];
    final Quaternionf[] turn = new Quaternionf[6];
    final float[] length = new float[6];
    /** How far the cape stands off (radians) and how much it ripples (pixels at its lower edge). */
    float capeOut, capeWave;
    /**
     * What else goes on, all 0 = nothing: running, in the air, the bend after a jump, how far a swing of the right arm is
     * (0..1), ducking away from something that burst. Set before {@link #set}.
     */
    float run, air, bent, swing, duck;

    private final Vector3f hips = new Vector3f(), tmp = new Vector3f();
    private final Quaternionf bend = new Quaternionf();
    private final EmotePoses.Rig rig = LobbyShapes.rig();

    LobbyPose() { for (int i = 0; i < 6; i++) { at[i] = new Vector3f(); turn[i] = new Quaternionf(); } }

    /**
     * @param t         seconds, with an offset of its own per person (so nobody breathes in step)
     * @param walk      0 = standing .. 1 = walking, {@code cycle} = steps so far (1 = two steps)
     * @param sit       0 = standing .. 1 = on a seat whose top is the ground the figure is put on
     * @param hop       0..1, how high a small jump is right now
     * @param headPitch radians, down is +; {@code headYaw} to the player's right is +, both seen from the body
     */
    void set(float t, float walk, float cycle, float sit, float hop, float headPitch, float headYaw) {
        float idle = (1 - walk) * (1 - sit);
        float breath = sin(t * 1.9f), side = soft(sin(t * .31f) * 2.2f), p = cycle * 2 * PI;

        float lift = 5.5f * hop;
        float stand = 1 - sit, ground = 1 - air, far = mix(STEP, RUN_STEP, run), down = mix(DOWN, RUN_DOWN, run);
        float hit = swing > 0 && swing < 1 ? 1 : 0, twist = hit * sin((float) Math.sqrt(swing) * 2 * PI) * .2f;
        float hipX = .75f * side * idle, hipZ = -1.2f * sit + 1.1f * duck * stand;
        // walking the body is lowest with both feet down, running highest between two steps
        float drop = (.12f + .1f * breath) * idle + walk * ground * mix(.55f * (1 + cos(2 * p)), .9f * (1 - cos(2 * p + .5f)), run) + 9.7f * sit + (2.6f * bent + 1.7f * duck) * stand;
        float bodyPitch = .012f * breath + mix(.07f, .21f, run) * walk + (.09f + .03f * sin(t * .4f)) * sit + .12f * bent + .22f * duck;
        float bodyYaw = headYaw * .16f * (1 - walk) + mix(.09f, .16f, run) * cos(p) * walk + twist;
        float bodyRoll = -.03f * side * idle;

        hips.set(hipX, 12 + drop - lift, hipZ);
        turn[BODY].rotationZYX(bodyRoll, bodyYaw, bodyPitch);
        turn[BODY].transform(at[BODY].set(0, -12, 0)).add(hips);
        at[HEAD].set(at[BODY]);
        turn[HEAD].rotationZYX(.02f * side * idle, headYaw, headPitch + .015f * breath * idle + .3f * duck);
        for (int i = 0; i < 2; i++) {
            int arm = RIGHT_ARM + i, leg = RIGHT_LEG + i;
            float s = i == 0 ? -1 : 1, phase = cycle + (i == 0 ? 0 : .5f);
            phase -= (float) Math.floor(phase);
            turn[BODY].transform(at[arm].set(5 * s, -10 - .12f * breath, 0)).add(hips);
            // arms: hang, sway a little, swing against the legs
            float pitch = sin(t * 1.34f + i * 2.1f) * .045f * (1 - walk) + mix(.62f, .98f, run) * s * -cos(p) * walk * ground - .35f * hop - .3f * run * walk - (.25f + .3f * i) * air;
            float roll = -s * (.06f + .025f * breath + .03f * walk + .35f * hop + .42f * air + .12f * bent), aside = 0;
            if (i == 0 && hit > 0) {
                float back = 1 - swing, up = sin((1 - back * back * back * back) * PI);
                pitch -= up * 1.2f + sin(swing * PI) * .75f * (.7f - headPitch);
                roll -= sin(swing * PI) * .4f;
                aside = twist * 2;
            }
            if (duck > 0) {                                  // both hands in front of the face
                pitch = mix(pitch, -1.95f, duck);
                roll = mix(roll, s * .42f, duck);
            }
            turn[arm].rotationZYX(roll, aside, pitch);
            if (sit < 1) turn[BODY].mul(turn[arm], turn[arm]);
            length[arm] = 1;
            if (sit > 0) {                                   // hands on the knees
                turn[BODY].transform(tmp.set(3 * s, .9f + .15f * breath, -7.2f)).add(hips).sub(at[arm]);
                float l = tmp.length();
                bend.rotationTo(0, 1, 0, tmp.x / l, tmp.y / l, tmp.z / l);
                turn[arm].slerp(bend, sit);
                length[arm] = mix(1, Math.clamp(l / 9.5f, .84f, 1.1f), sit);
            }
            // feet: standing a little apart; walking, the one on the ground goes back exactly as fast as the body goes on
            float z = s * .35f * (1 - walk), up = 0;
            if (phase < down) z += walk * ground * (-far + phase / down * 2 * far);
            else {
                float k = (phase - down) / (1 - down);
                z += walk * ground * (far - 2 * far * k * k * (3 - 2 * k));
                up = walk * ground * mix(2.4f, 4.6f, run) * sin(k * PI);
            }
            if (air > 0) {                                   // one leg ahead, both a little drawn up
                z += air * (s < 0 ? -3.4f : 2.6f);
                up += air * (s < 0 ? 2.4f : .8f);
            }
            float x = 2.05f * s + .2f * s * idle, y = 24 - lift - up;
            if (sit > 0) {                                   // legs over the edge of the seat, one swings now and then
                float swing = Math.max(0, sin(t * .7f + i * PI)) * sin(t * 3.1f) * 1.1f;
                x = mix(x, 2.5f * s, sit);
                y = mix(y, 25.6f - swing, sit);
                z = mix(z, -11.6f, sit);
            }
            at[leg].set(hips).add(1.9f * s, 0, 0);
            tmp.set(x, y, z).sub(at[leg]);
            float l = tmp.length();
            length[leg] = Math.clamp(l / 12, .72f, 1.12f);
            turn[leg].rotationTo(0, 1, 0, tmp.x / l, tmp.y / l, tmp.z / l);
        }
        length[BODY] = length[HEAD] = 1;
        capeOut = rad(6 + 1.5f * sin(t * .9f)) + rad(20 + 13 * run) * walk + rad(17) * sit + rad(26) * Math.max(hop, air);
        capeWave = .8f + (1.1f + .7f * run) * walk + .6f * Math.max(hop, air) - .5f * sit;
    }

    /**
     * Lays emote {@code index} at {@code s} seconds over the pose, {@code much} of it (0..1); somebody who sits only uses the
     * upper body. {@code meet} = the one who joins a high five, null = nobody. False when it is over.
     */
    boolean emote(int index, float s, float much, float sit, float headPitch, float headYaw, EmoteDuo.Meet meet) {
        return emote(index, s, s, much, sit, headPitch, headYaw, meet);
    }

    /** The same with a clock of its own for the steps: a dance is where the wall clock says, {@code s} only fades it in. */
    boolean emote(int index, float s, float step, float much, float sit, float headPitch, float headYaw, EmoteDuo.Meet meet) {
        if (rig == null) return false;
        float w = EmotePoses.weight(index, s) * much;
        if (w <= 0) return s < .1f;
        EmotePoses.pose(rig, index, step, headPitch, headYaw, meet);
        boolean seated = sit > .5f;
        for (int i = 0; i < 6; i++) {
            if (seated && (i == BODY || i >= RIGHT_LEG)) continue;
            if (!seated) {
                at[i].lerp(rig.at[i], w);
                length[i] = mix(length[i], rig.length[i], w);
            }
            turn[i].slerp(rig.turn[i], w);
        }
        capeOut += rad(5) * w;
        capeWave += .7f * w;
        return true;
    }

    private static float soft(float v) { return v / (float) Math.sqrt(1 + v * v); }
    private static float mix(float a, float b, float k) { return a + (b - a) * k; }
    private static float sin(float a) { return (float) Math.sin(a); }
    private static float cos(float a) { return (float) Math.cos(a); }
    private static float rad(float d) { return d * PI / 180; }
}
