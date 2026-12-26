package com.krovex.client.features;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The emote animations: where every body part is at time t. Only maths (no game classes), so each one can be drawn and
 * checked outside the game. {@link Emotes#pose} puts the result on the player model.
 *
 * <p>Model space, in pixels: -x = the player's right, -z = forward, y DOWN (neck 0, hips 12, ground 24). The body is built
 * like a small rig: the torso turns about the hips and takes the neck and the shoulders with it, feet stay where they are
 * put and the legs reach for them (a crouch makes them a little shorter, there are no knees), and arms point at a spot:
 * on the head, on the torso, or anywhere.
 */
public final class EmotePoses {
    private EmotePoses() {}

    /** Length of each emote in seconds, same order as Outfits.EMOTE_KEYS. Never over 6 (the cape server forgets them
     *  then), except the dances: 8 is how long one runs where nothing keeps it going. */
    static final float[] SECONDS = {3.0f, 3.0f, 2.8f, 2.8f, 3.3f, 3.4f, 2.6f, 2.6f, 3.4f, 3.4f, 3.8f, 3.8f, 3.6f, 4.0f, 5.6f,
            3.2f, 5.0f, 4.2f, 3.6f, 2.6f, 3.0f, 2.6f, 8, 8, 8, 8};

    /** Duo emotes (since 0.1.314): with a player facing you doing the same one, both hands meet (see {@link EmoteDuo}). */
    public static final int FIRST_DUO = 19;
    public static boolean duo(int index) { return index >= FIRST_DUO && index < FIRST_DANCE; }

    /** Party dances (since 0.1.355): they loop, and everybody's clock is the time of day, so all dancers are in step. */
    public static final int FIRST_DANCE = 22;
    public static boolean dance(int index) { return index >= FIRST_DANCE && index < SECONDS.length; }
    /** One loop of a dance in seconds: 8 beats of half a second. It ends in the pose it starts with. */
    public static final float LOOP = 4;
    /** Where in the loop every dancer is right now (seconds since 1970, with fractions). */
    public static float clock(double unixSeconds) { return (float) (unixSeconds - Math.floor(unixSeconds / LOOP) * LOOP); }

    /** When the hands meet, seconds into each duo emote (high five, handshake, fist bump). */
    public static final float[] CONTACT = {1.0f, .95f, .9f};

    public static final int BODY = 0, HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 3, RIGHT_LEG = 4, LEFT_LEG = 5;

    private static final float PI = (float) Math.PI, GROUND = 24, HAND = 9;

    /** The result: origin, rotation and length of the six parts (indexes above). One per call site, reused every frame. */
    public static final class Rig {
        public final Vector3f[] at = new Vector3f[6];
        public final Quaternionf[] turn = new Quaternionf[6];
        public final float[] length = new float[6];

        // what an emote sets
        private float hipX, drop, hipZ, lift, spin;
        private float bodyPitch, bodyYaw, bodyRoll, headPitch, headYaw, headRoll, shrug;
        private final float[] foot = new float[6];                  // right x, z, up; left x, z, up
        private float twistR, twistL;                               // legs turned about themselves (dances)
        private final Vector3f hips = new Vector3f();
        /** Duo emotes: the spot on the right arm that touches the other hand (pixels of the arm). */
        final Vector3f palm = new Vector3f();

        public Rig() { for (int i = 0; i < 6; i++) { at[i] = new Vector3f(); turn[i] = new Quaternionf(); } }

        private void clear() {
            twistR = twistL = 0;
            hipX = drop = hipZ = lift = spin = bodyPitch = bodyYaw = bodyRoll = headPitch = headYaw = headRoll = shrug = 0;
            feet(2.1f, 0, 2.1f, 0);
            java.util.Arrays.fill(length, 1);
        }

        /** Feet on the ground: distance from the middle line and z of the right and the left one. */
        private void feet(float rx, float rz, float lx, float lz) {
            foot[0] = -rx; foot[1] = rz; foot[2] = 0;
            foot[3] = lx; foot[4] = lz; foot[5] = 0;
        }

        /** Torso, neck and shoulders from the values set so far; the arms come after it. */
        private void torso() {
            hips.set(hipX, 12 + drop - lift, hipZ);
            Quaternionf q = turn[BODY].rotationZYX(bodyRoll, bodyYaw, bodyPitch);
            q.transform(at[BODY].set(0, -12, 0)).add(hips);
            at[HEAD].set(at[BODY]);
            turn[HEAD].rotationZYX(headRoll, headYaw, headPitch);
            q.transform(at[RIGHT_ARM].set(-5, -10 - shrug, 0)).add(hips);
            q.transform(at[LEFT_ARM].set(5, -10 - shrug, 0)).add(hips);
        }

        /** An arm in a direction seen from the torso. */
        private void arm(int part, float x, float y, float z) {
            Vector3f d = turn[BODY].transform(new Vector3f(x, y, z)).normalize();
            turn[part].rotationTo(0, 1, 0, d.x, d.y, d.z);
        }

        /** A hand on a spot (model space): the arm points there and reaches it, a touch longer or shorter if needed. */
        private void hand(int part, Vector3f spot) {
            Vector3f d = new Vector3f(spot).sub(at[part]);
            length[part] = Math.clamp(d.length() / HAND, .84f, 1.12f);
            d.normalize();
            turn[part].rotationTo(0, 1, 0, d.x, d.y, d.z);
        }

        /** The {@link #palm} on a spot (model space), without twisting the arm sideways; it gets at most 15% longer. */
        private void reach(int part, Vector3f spot) {
            Vector3f v = new Vector3f(spot).sub(at[part]);
            float side = palm.x * palm.x + palm.z * palm.z;
            length[part] = Math.clamp((float) Math.sqrt(Math.max(1, v.lengthSquared() - side)) / palm.y, .72f, 1.15f);
            Vector3f a = new Vector3f(palm.x, palm.y * length[part], palm.z).normalize(), b = v.normalize();
            Vector3f a2 = new Vector3f(1, 0, 0).fma(-a.x, a).normalize(), b2 = new Vector3f(1, 0, 0).fma(-b.x, b).normalize();
            Matrix3f from = new Matrix3f(a, a2, a.cross(a2, new Vector3f())), to = new Matrix3f(b, b2, b.cross(b2, new Vector3f()));
            to.mul(from.transpose()).getNormalizedRotation(turn[part]);
        }

        /** Duo emotes: the body at the contact ({@code k} = how much of it): the right shoulder comes forward, the head looks at the other one. */
        private void stance(int kind, float k, float rise, float bend, float higher) {
            bodyYaw = (kind == 0 ? -.42f : kind == 1 ? -.3f : -.4f) * k;
            bodyPitch = (kind == 0 ? .08f : .1f) * k + .05f * bend;
            bodyRoll = (kind == 0 ? .12f : 0) * k;
            headYaw = (kind == 0 ? .5f : kind == 1 ? .3f : .25f) * k;
            headPitch = (kind == 0 ? -.12f : kind == 1 ? .06f : .03f) * k - (float) Math.atan(higher / 20) * .7f * k;
            shrug = (kind == 0 ? .9f : 0) * k;
            drop = bend - Math.min(rise, .8f);               // on tiptoe first, then a hop
            lift = Math.max(0, rise - .8f);
            torso();
        }

        /** The whole figure turned about its middle line, then moved over the ground. */
        private void place(float yaw, float x, float z) {
            for (int i = 0; i < 6; i++) {
                at[i].rotateY(yaw).add(x, 0, z);
                turn[i].rotateLocalY(yaw);
            }
        }

        /** Moves a part from the arm pose it has now toward the one {@code other} gives it. */
        private void toward(int part, float k, Runnable other) {
            if (k <= 0) return;
            Quaternionf q = new Quaternionf(turn[part]);
            float l = length[part];
            length[part] = 1;
            other.run();
            turn[part].set(q.slerp(turn[part], Math.min(1, k)));
            length[part] = mix(l, length[part], Math.min(1, k));
        }

        private Vector3f onHead(float x, float y, float z) { return turn[HEAD].transform(new Vector3f(x, y, z)).add(at[HEAD]); }
        private Vector3f onBody(float x, float y, float z) { return turn[BODY].transform(new Vector3f(x, y, z)).add(at[BODY]); }
        private Vector3f spot(float x, float y, float z) { return new Vector3f(x, y, z); }

        /** Legs from the hips to the feet, then the whole figure turned about its middle line. */
        private void finish() {
            for (int i = 0; i < 2; i++) {
                int part = RIGHT_LEG + i;
                at[part].set(hips).add(i == 0 ? -1.9f : 1.9f, 0, 0);
                Vector3f d = new Vector3f(foot[i * 3], GROUND - lift - foot[i * 3 + 2], foot[i * 3 + 1]).sub(at[part]);
                length[part] = Math.clamp(d.length() / 12, .66f, 1.1f);
                d.normalize();
                turn[part].rotationTo(0, 1, 0, d.x, d.y, d.z);
                float twist = i == 0 ? twistR : twistL;
                if (twist != 0) turn[part].rotateY(twist);
            }
            if (spin != 0) for (int i = 0; i < 6; i++) { at[i].rotateY(spin); turn[i].rotateLocalY(spin); }
        }
    }

    // ------------------------------------------------------------------ timing

    private static float mix(float a, float b, float k) { return a + (b - a) * k; }
    private static float sin(float a) { return (float) Math.sin(a); }
    private static float cos(float a) { return (float) Math.cos(a); }

    /** 0 to 1 between {@code from} and {@code to}, soft at both ends. */
    private static float ease(float t, float from, float to) {
        float k = Math.clamp((t - from) / (to - from), 0, 1);
        return k * k * k * (k * (k * 6 - 15) + 10);
    }

    /** 0, up to 1 between a and b, back to 0 between c and d. */
    private static float hold(float t, float a, float b, float c, float d) { return ease(t, a, b) * (1 - ease(t, c, d)); }

    /** A quick move that shoots a little past its end and settles: 0 before {@code from}, then to 1. */
    private static float snap(float t, float from, float speed) {
        float u = (t - from) * speed;
        return u <= 0 ? 0 : 1 - (float) Math.exp(-4.2f * u) * (cos(5.2f * u) + .8f * sin(5.2f * u));
    }

    /** One jump between a and b: 0 to 1 to 0, like a thrown ball. */
    private static float arc(float t, float a, float b) {
        float k = (t - a) / (b - a);
        return k <= 0 || k >= 1 ? 0 : 4 * k * (1 - k);
    }

    /** A short dip around {@code at} (the bend before a jump, the give of a landing). */
    private static float dip(float t, float at, float width) {
        float k = Math.abs(t - at) / width;
        return k >= 1 ? 0 : .5f + .5f * cos(k * PI);
    }

    /** How much of the emote shows at {@code t}: in from the normal pose and back to it. A dance only comes in: whoever stops it fades it out. */
    public static float weight(int index, float t) {
        if (dance(index)) return ease(t, 0, .35f);
        float len = SECONDS[index];
        return t <= 0 || t >= len ? 0 : ease(t, 0, .24f) * (1 - ease(t, len - .34f, len));
    }

    // ------------------------------------------------------------------ the emotes

    /** Poses {@code r} for emote {@code index} at {@code t} seconds. {@code lookPitch / lookYaw}: where the player looks (radians).
     *  For a dance {@code t} is the {@link #clock}. */
    public static void pose(Rig r, int index, float t, float lookPitch, float lookYaw) { pose(r, index, t, lookPitch, lookYaw, null); }

    /** The same; {@code meet} = the one who joins a duo emote, null = nobody. */
    public static void pose(Rig r, int index, float t, float lookPitch, float lookYaw, EmoteDuo.Meet meet) {
        r.clear();
        float len = SECONDS[index];
        float breath = sin(t * 2.6f);
        r.bodyPitch = .012f * breath;
        switch (index) {
            case 0 -> wave(r, t, len);
            case 1 -> clap(r, t, len);
            case 2 -> dab(r, t);
            case 3 -> salute(r, t);
            case 4 -> cheer(r, t);
            case 5 -> facepalm(r, t, len);
            case 6 -> point(r, t, lookPitch, lookYaw);
            case 7 -> shrug(r, t);
            case 8 -> tpose(r, t);
            case 9 -> bow(r, t);
            case 10 -> think(r, t);
            case 11 -> flex(r, t);
            case 12 -> laugh(r, t);
            case 13 -> jacks(r, t);
            case 14 -> twerk(r, t);
            case 15 -> spin(r, t);
            case 16 -> sit(r, t);
            case 17 -> headbang(r, t);
            case 18 -> victory(r, t);
            case 22 -> groove(r, beat(t));
            case 23 -> shuffle(r, beat(t));
            case 24 -> robot(r, beat(t));
            case 25 -> disco(r, beat(t));
            default -> {
                duo(r, index - FIRST_DUO, t, meet);
                return;
            }
        }
        r.finish();
    }

    /** Weight on the left leg, a big friendly wave from the shoulder, the other hand on the hip. */
    private static void wave(Rig r, float t, float len) {
        float up = snap(t, .08f, 2.6f), s = sin((t - .25f) * 12.5f) * ease(t, .2f, .5f) * (1 - ease(t, len - .7f, len - .3f));
        r.hipX = .9f * up;
        r.drop = .15f + .15f * Math.abs(s);
        r.bodyRoll = -.05f * up - .035f * s;
        r.headRoll = -.13f * up + .05f * s;
        r.headPitch = -.08f * up;
        r.headYaw = .12f * up;
        r.feet(2.6f, -.6f, 2.2f, .2f);
        r.torso();
        r.arm(RIGHT_ARM, -.1f, 1, 0);
        r.toward(RIGHT_ARM, up, () -> r.arm(RIGHT_ARM, -.66f - .36f * s, -1, -.22f));
        r.hand(LEFT_ARM, r.onBody(6.3f, 10.2f, -1.4f));
    }

    /** Hands meet in front of the chest, quick and hard, the body keeps the beat. */
    private static void clap(Rig r, float t, float len) {
        float beat = t * 3.4f, open = (float) Math.pow(Math.abs(sin(beat * PI)), .75f);
        float sway = sin(beat * PI / 2);
        r.drop = .35f + .5f * (1 - open);
        r.hipX = .55f * sway;
        r.bodyRoll = .035f * sway;
        r.bodyYaw = .06f * sway;
        r.bodyPitch += .07f;
        r.headPitch = .02f + .11f * (1 - open);
        r.headRoll = .07f * sway;
        r.feet(2.8f, -.2f, 2.8f, .2f);
        r.torso();
        float rise = .7f * sin(t * 2.1f);
        r.hand(RIGHT_ARM, r.onBody(-.8f - 5.2f * open, 4 - rise, -8.4f + 1.2f * open));
        r.hand(LEFT_ARM, r.onBody(.8f + 5.2f * open, 4.2f - rise, -8.4f + 1.2f * open));
    }

    /** Wind up, dab to one side, hold it, swing through and dab to the other. */
    private static void dab(Rig r, float t) {
        float one = snap(t, .32f, 3.4f) * (1 - ease(t, 1.2f, 1.42f)), two = snap(t, 1.42f, 3.4f);
        float wind = dip(t, .28f, .22f) + dip(t, 1.36f, .2f);
        float side = one - two, on = Math.min(1.1f, one + two);            // + = to the left, - = to the right
        r.drop = 1.2f * wind + .7f * on;
        r.hipX = -1.1f * side;
        r.bodyRoll = -.17f * side;
        r.bodyYaw = -.16f * side;
        r.bodyPitch += .13f * on;
        r.headPitch = .62f * on;
        r.headYaw = -.42f * side;
        r.headRoll = .12f * side;
        r.feet(3.6f, 0, 3.6f, 0);
        r.torso();
        r.arm(RIGHT_ARM, -.25f, 1, -.25f);
        r.arm(LEFT_ARM, .25f, 1, -.25f);
        r.toward(RIGHT_ARM, one, () -> r.arm(RIGHT_ARM, .70f, -.50f, -.80f));   // across the face
        r.toward(LEFT_ARM, one, () -> r.arm(LEFT_ARM, 1, -.72f, .06f));          // straight up and out
        r.toward(LEFT_ARM, two, () -> r.arm(LEFT_ARM, -.70f, -.50f, -.80f));
        r.toward(RIGHT_ARM, two, () -> r.arm(RIGHT_ARM, -1, -.72f, .06f));
    }

    /** Heels together with a stamp, hand sharp to the brow, held still, then cut away. */
    private static void salute(Rig r, float t) {
        float stamp = arc(t, .1f, .42f), up = snap(t, .42f, 3.6f), cut = ease(t, 2.05f, 2.2f);
        r.drop = .5f * dip(t, .45f, .12f);
        r.bodyPitch = -.05f * ease(t, .1f, .5f);
        r.headPitch = -.06f * up;
        r.feet(2 + 1.4f * (1 - ease(t, .1f, .42f)), 0, 2, 0);
        r.foot[2] = 2.6f * stamp;
        r.foot[1] = -1.2f * stamp;
        r.torso();
        r.arm(LEFT_ARM, .05f, 1, 0);
        r.arm(RIGHT_ARM, -.05f, 1, 0);
        r.toward(RIGHT_ARM, up, () -> r.hand(RIGHT_ARM, r.onHead(-5, -5.4f, -4.6f)));
        r.toward(RIGHT_ARM, cut, () -> r.arm(RIGHT_ARM, -.35f, .35f, -1));
        r.toward(RIGHT_ARM, ease(t, 2.22f, 2.5f), () -> r.arm(RIGHT_ARM, -.05f, 1, 0));
    }

    /** Three real jumps with both fists in the air, the last one the biggest. */
    private static void cheer(Rig r, float t) {
        float a = arc(t, .42f, .87f), b = arc(t, 1.12f, 1.57f), c = arc(t, 1.85f, 2.45f);
        float air = a + b + c, jump = 3.4f * a + 3.4f * b + 5.6f * c;
        float bend = dip(t, .34f, .16f) + dip(t, .99f, .18f) + 1.2f * dip(t, 1.71f, .2f) + dip(t, 2.56f, .2f);
        float pump = sin(t * 17) * (1 - air);
        r.lift = jump;
        r.drop = 1.9f * bend;
        r.bodyPitch = .17f * bend - .10f * air;
        r.headPitch = -.32f + .25f * bend;
        r.headRoll = .07f * sin(t * 4.4f);
        r.feet(2.6f + .9f * air, 0, 2.6f + .9f * air, 0);
        r.foot[2] = 1.5f * air;
        r.foot[5] = 1.1f * air;
        r.foot[1] = 1.8f * c;
        r.foot[4] = 1.4f * c;
        r.torso();
        float down = .75f * bend, up = ease(t, .1f, .42f);
        r.arm(RIGHT_ARM, -.3f, 1, 0);
        r.arm(LEFT_ARM, .3f, 1, 0);
        r.toward(RIGHT_ARM, up, () -> r.arm(RIGHT_ARM, -.5f - down, -1 + .9f * down, -.2f + .1f * pump));
        r.toward(LEFT_ARM, up, () -> r.arm(LEFT_ARM, .5f + down, -1 + .9f * down, -.2f - .1f * pump));
    }

    /** Looks up in disbelief, the hand lands on the face, everything sinks, the head shakes. */
    private static void facepalm(Rig r, float t, float len) {
        float sigh = hold(t, .05f, .4f, .42f, .62f), hit = snap(t, .5f, 3.6f), sink = ease(t, .62f, 1.2f);
        float shake = sin((t - 1) * 5.2f) * hold(t, 1, 1.35f, len - .8f, len - .4f);
        r.drop = .9f * sink;
        r.bodyPitch = -.10f * sigh + .19f * sink;
        r.headPitch = -.42f * sigh + .34f * hit + .16f * sink;
        r.headYaw = .17f * shake;
        r.hipX = -.5f * sink;
        r.feet(2.5f, -.5f, 2.5f, .5f);
        r.torso();
        r.arm(RIGHT_ARM, -.35f, 1, -.35f * sigh);
        r.toward(RIGHT_ARM, hit, () -> r.hand(RIGHT_ARM, r.onHead(-.2f, -3.9f, -6.3f)));
        r.arm(LEFT_ARM, .2f, 1, 0);
        r.toward(LEFT_ARM, ease(t, .3f, .8f), () -> r.hand(LEFT_ARM, r.onBody(6.3f, 10.2f, -1.4f)));
    }

    /** Pulls the arm back, steps in and points exactly where you look. */
    private static void point(Rig r, float t, float lookPitch, float lookYaw) {
        float back = hold(t, .05f, .32f, .34f, .5f), go = snap(t, .4f, 3.2f);
        float yaw = Math.clamp(lookYaw, -.9f, .9f), pitch = Math.clamp(lookPitch, -1.2f, 1.1f);
        r.hipZ = .7f * back - 1.9f * go;
        r.drop = .5f * back + 1.1f * go;
        r.bodyYaw = -.38f * back + .24f * go;
        r.bodyPitch = -.06f * back + .12f * go;
        r.headYaw = yaw;
        r.headPitch = pitch;
        r.feet(2.5f, 1.5f * go, 2.5f, -3.8f * go);
        r.foot[5] = 1.6f * arc(t, .36f, .58f);
        r.torso();
        r.arm(RIGHT_ARM, -.2f, 1, 0);
        r.toward(RIGHT_ARM, back, () -> r.arm(RIGHT_ARM, -.75f, .15f, .65f));
        r.toward(RIGHT_ARM, go, () -> {
            Vector3f d = new Quaternionf().rotationZYX(0, yaw, pitch).transform(new Vector3f(0, 0, -20)).add(r.at[HEAD]).add(0, -2, 0);
            r.hand(RIGHT_ARM, d);
            r.length[RIGHT_ARM] = 1;
        });
        r.hand(LEFT_ARM, r.onBody(6.3f, 10.2f, -1.4f));
    }

    /** Shoulders up, arms out, head on one side, and once more to the other side. */
    private static void shrug(Rig r, float t) {
        float a = snap(t, .12f, 3) * (1 - ease(t, 1.05f, 1.3f)), b = snap(t, 1.3f, 3) * (1 - ease(t, 2.15f, 2.4f));
        float up = a + .85f * b, side = a - b;
        r.shrug = 1.5f * up;
        r.drop = .5f * up;
        r.hipX = .6f * side;
        r.bodyRoll = .04f * side;
        r.bodyPitch -= .04f * up;
        r.headRoll = .24f * side;
        r.headPitch = -.05f * up;
        r.headYaw = .12f * side;
        r.feet(2.7f, 0, 2.7f, 0);
        r.torso();
        r.arm(RIGHT_ARM, -.12f, 1, 0);
        r.arm(LEFT_ARM, .12f, 1, 0);
        r.toward(RIGHT_ARM, up, () -> r.arm(RIGHT_ARM, -.85f, .42f, -.5f));
        r.toward(LEFT_ARM, up, () -> r.arm(LEFT_ARM, .85f, .42f, -.5f));
    }

    /** Arms out, then it leaves the ground and slowly turns all the way round. */
    private static void tpose(Rig r, float t) {
        float out = snap(t, .06f, 4), up = hold(t, .45f, 1, 2.45f, 2.9f);
        r.lift = (3.6f + .5f * sin(t * 3.4f)) * up;
        r.drop = .6f * dip(t, 2.94f, .14f);
        r.spin = 2 * PI * ease(t, .75f, 2.6f);
        r.bodyPitch = 0;
        r.feet(1.95f, 0, 1.95f, 0);
        r.torso();
        r.arm(RIGHT_ARM, -.15f, 1, 0);
        r.arm(LEFT_ARM, .15f, 1, 0);
        r.toward(RIGHT_ARM, out, () -> r.arm(RIGHT_ARM, -1, .001f, 0));
        r.toward(LEFT_ARM, out, () -> r.arm(LEFT_ARM, 1, .001f, 0));
    }

    /** Steps back, sweeps one arm out and the other across the belly, bends low, comes up again. */
    private static void bow(Rig r, float t) {
        float open = hold(t, .1f, .55f, .7f, 1.1f), down = hold(t, .6f, 1.2f, 2.1f, 2.75f), step = ease(t, .15f, .55f) * (1 - ease(t, 2.5f, 2.95f));
        r.bodyPitch = -.09f * open + .95f * down;
        r.hipZ = 2.6f * down;
        r.drop = 1.1f * down;
        r.headPitch = -.12f * open + 1.05f * down;
        r.headYaw = .1f * open;
        r.feet(2.4f, 3.6f * step, 2.3f, -1 * step);
        r.foot[2] = 1.3f * (arc(t, .15f, .55f) + arc(t, 2.5f, 2.95f));
        r.torso();
        r.arm(RIGHT_ARM, -.12f, 1, 0);
        r.arm(LEFT_ARM, .12f, 1, 0);
        r.toward(RIGHT_ARM, open, () -> r.arm(RIGHT_ARM, -1, -.1f, -.35f));
        r.toward(RIGHT_ARM, down, () -> r.hand(RIGHT_ARM, r.onBody(1.4f, 8, -4.6f)));
        r.toward(LEFT_ARM, Math.max(.5f * open, down), () -> r.arm(LEFT_ARM, .95f, .3f, .42f));
    }

    /** Hand on the chin, eyes wandering, a foot tapping, until the idea comes. */
    private static void think(Rig r, float t) {
        float idea = snap(t, 2.72f, 3.4f), pose = ease(t, .05f, .45f) * (1 - Math.min(1, idea));
        float look = sin((t - .4f) * 2.5f) * pose, tap = Math.max(0, sin((t - .5f) * 13)) * hold(t, .5f, .7f, 2.3f, 2.5f);
        float pop = arc(t, 2.74f, 3.04f);
        r.hipX = .9f * pose;
        r.lift = 1.7f * pop;
        r.drop = .9f * dip(t, 2.64f, .14f) + .5f * dip(t, 3.08f, .12f) + .3f * pose;
        r.bodyPitch += .05f * pose - .05f * idea;
        r.bodyYaw = .1f * look;
        r.headYaw = -.38f * look;
        r.headPitch = -.15f * pose - .05f * Math.abs(look) - .2f * idea;
        r.headRoll = -.13f * pose;
        r.feet(2.9f, -1.2f, 2.2f, .5f);
        r.foot[2] = .9f * tap;
        r.torso();
        r.arm(RIGHT_ARM, -.12f, 1, 0);
        r.arm(LEFT_ARM, .12f, 1, 0);
        r.toward(RIGHT_ARM, pose, () -> r.hand(RIGHT_ARM, r.onHead(-1, .2f, -5.8f)));
        r.toward(LEFT_ARM, pose, () -> r.hand(LEFT_ARM, r.onBody(-2.6f, 7.4f, -4.4f)));
        r.toward(RIGHT_ARM, idea, () -> r.arm(RIGHT_ARM, -.22f, -1, -.35f));       // "I've got it"
        r.toward(LEFT_ARM, idea * .6f, () -> r.hand(LEFT_ARM, r.onBody(6.3f, 10.2f, -1.4f)));
    }

    /** Three strongman poses: both arms up, chest out over the fists, then a side pose with a look at the arm. */
    private static void flex(Rig r, float t) {
        float a = snap(t, .12f, 3) * (1 - ease(t, 1.1f, 1.35f)), b = snap(t, 1.35f, 3) * (1 - ease(t, 2.25f, 2.5f)), c = snap(t, 2.5f, 3);
        float pump = .5f + .5f * sin(t * 13);
        r.drop = .5f * a + 1.7f * b + 1 * c - .25f * pump;
        r.bodyPitch += -.10f * a + .26f * b - .03f * c;
        r.bodyYaw = .42f * c;
        r.bodyRoll = -.07f * c;
        r.hipX = -.7f * c;
        r.headPitch = -.06f * a + .02f * b;
        r.headYaw = .5f * a * sin((t - .3f) * 4) + .75f * c;
        r.shrug = .7f * a * pump + .9f * b * pump;
        r.feet(3.5f + .4f * b, 0, 3.5f + .4f * b, -.8f * c);
        r.torso();
        r.arm(RIGHT_ARM, -.25f, 1, 0);
        r.arm(LEFT_ARM, .25f, 1, 0);
        r.toward(RIGHT_ARM, a, () -> r.arm(RIGHT_ARM, -1, -.75f - .16f * pump, -.05f));
        r.toward(LEFT_ARM, a, () -> r.arm(LEFT_ARM, 1, -.75f - .16f * pump, -.05f));
        r.toward(RIGHT_ARM, b, () -> r.hand(RIGHT_ARM, r.onBody(-2, 8 - .5f * pump, -6.4f)));
        r.toward(LEFT_ARM, b, () -> r.hand(LEFT_ARM, r.onBody(2, 8 - .5f * pump, -6.4f)));
        r.toward(RIGHT_ARM, c, () -> r.arm(RIGHT_ARM, -1, -.62f - .18f * pump, -.1f));
        r.toward(LEFT_ARM, c, () -> r.hand(LEFT_ARM, r.onBody(1.4f, 6.6f, -5.2f)));
    }

    /** Head thrown back, holding the belly, then bent over slapping the knee. */
    private static void laugh(Rig r, float t) {
        float over = hold(t, 1.35f, 1.75f, 2.75f, 3.15f), back = ease(t, .05f, .4f) * (1 - over);
        float ha = Math.abs(sin(t * 10.5f)), slap = (float) Math.pow(Math.abs(sin((t - 1.7f) * 7)), .8f);
        r.drop = .3f + .5f * ha + 1.5f * over;
        r.hipZ = 1.7f * over;
        r.bodyPitch = (-.13f + .05f * ha) * back + (.60f + .07f * ha) * over;
        r.bodyRoll = .04f * sin(t * 3.1f);
        r.headPitch = (-.50f + .13f * ha) * back + (.30f + .16f * ha) * over;
        r.headRoll = .10f * sin(t * 3.1f);
        r.shrug = .6f * ha;
        r.feet(2.9f, -1 * over, 2.9f, .6f * over);
        r.torso();
        r.hand(RIGHT_ARM, r.onBody(-1.8f, 7.6f, -4.9f));
        r.hand(LEFT_ARM, r.onBody(1.8f, 8.4f, -4.9f));
        r.toward(RIGHT_ARM, over, () -> r.hand(RIGHT_ARM, r.spot(-3.4f, 15.5f - 4.6f * slap, -4.6f - 1.4f * slap)));
    }

    /** The real exercise: jumps, feet out and in, hands together over the head. */
    private static void jacks(Rig r, float t) {
        float f = 1.45f, raw = (t - .18f) * f, end = (float) Math.floor((4.0f - .36f - .18f) * f);
        float u = Math.clamp(raw, 0, end);
        float phase = u - (float) Math.floor(u), open = ease(phase, .08f, .42f) * (1 - ease(phase, .58f, .92f));
        float hop = arc(phase, .06f, .44f) + arc(phase, .56f, .94f), land = dip(phase, .5f, .1f) + dip(phase, 0, .1f) + dip(phase, 1, .1f);
        if (raw <= 0 || raw >= end) { hop = open = 0; land = dip(raw, raw <= 0 ? 0 : end, .1f); }
        r.lift = 2.5f * hop;
        r.drop = .85f * land;
        r.headPitch = -.07f + .07f * land;
        r.feet(2 + 3.9f * open, 0, 2 + 3.9f * open, 0);
        r.torso();
        float a = mix(.10f, 2.92f, open);                                  // angle of the arms from straight down
        r.arm(RIGHT_ARM, -sin(a), cos(a), -.10f);
        r.arm(LEFT_ARM, sin(a), cos(a), -.10f);
    }

    /** Twerk: low, hands on the knees, shoulders still while the hips bounce; side to side, then round, and a finish. */
    private static void twerk(Rig r, float t) {
        float low = ease(t, .1f, .55f) * (1 - ease(t, 4.75f, 5.1f));
        float slow = hold(t, .45f, .65f, 1.75f, 1.95f), sides = hold(t, 1.75f, 1.95f, 3.15f, 3.35f), fast = hold(t, 3.15f, 3.35f, 4.65f, 4.85f);
        float b1 = sin(t * 2 * PI * 2.4f), b2 = sin(t * 2 * PI * 4), lr = sin(t * 2 * PI * 1.2f);
        float bounce = slow * b1 + sides * .55f * b2 + fast * .85f * b2;
        float sway = sides * lr + fast * .25f * lr;
        float done = snap(t, 5, 3.2f);
        // the shoulders stay where they are: the hips hang from them, so only they move
        r.bodyPitch = (.80f + .17f * bounce) * low;
        r.bodyRoll = -.16f * sway * low;
        r.bodyYaw = .15f * sway * low;
        float calm = .80f * low;
        r.hipZ = 3.6f * low + 12 * (sin(r.bodyPitch) - sin(calm));
        r.drop = 2.9f * low - 12 * (cos(calm) - cos(r.bodyPitch));
        r.hipX = 1.9f * sway * low;
        // looks ahead, over one shoulder in the middle part, up at the end
        float glance = hold(t, 2, 2.3f, 2.95f, 3.2f);
        r.headPitch = .12f * low - .05f * bounce * low - .12f * done;
        r.headYaw = .85f * glance;
        r.headRoll = .05f * sway;
        r.feet(2.2f + 2.1f * low, -.8f * low, 2.2f + 2.1f * low, -.8f * low);
        r.torso();
        r.arm(RIGHT_ARM, -.12f, 1, 0);
        r.arm(LEFT_ARM, .12f, 1, 0);
        r.toward(RIGHT_ARM, low, () -> r.hand(RIGHT_ARM, r.spot(-4.4f, 16.6f, .4f)));
        r.toward(LEFT_ARM, low, () -> r.hand(LEFT_ARM, r.spot(4.4f, 16.6f, .4f)));
        // the last part: one hand in the air
        float wave = hold(t, 3.4f, 3.7f, 4.5f, 4.75f);
        r.toward(RIGHT_ARM, wave, () -> r.arm(RIGHT_ARM, -.55f - .25f * lr, -.75f, -1));
    }

    /** A small bend, up on the toes, arms out, one full turn pulling the arms in on the way, and a "ta-da" at the end. */
    private static void spin(Rig r, float t) {
        float bend = dip(t, .32f, .18f) + dip(t, 2.5f, .2f), toes = hold(t, .38f, .58f, 2.3f, 2.48f);
        float out = ease(t, .12f, .42f), in = hold(t, .95f, 1.3f, 1.85f, 2.2f), tada = snap(t, 2.55f, 3.2f);
        r.spin = 2 * PI * ease(t, .45f, 2.35f);
        r.lift = 1.3f * toes;
        r.drop = 1.2f * bend;
        r.bodyPitch += .08f * bend - .04f * toes;
        r.headPitch = -.08f * toes - .1f * tada;
        r.headRoll = .06f * in;
        r.feet(1.9f + .9f * tada, 0, 1.9f + .9f * tada, 0);
        r.foot[2] = r.foot[5] = 1.3f * toes;
        r.torso();
        r.arm(RIGHT_ARM, -.12f, 1, 0);
        r.arm(LEFT_ARM, .12f, 1, 0);
        r.toward(RIGHT_ARM, out * (1 - Math.min(1, tada)), () -> r.arm(RIGHT_ARM, -1, .12f, -.15f));
        r.toward(LEFT_ARM, out * (1 - Math.min(1, tada)), () -> r.arm(LEFT_ARM, 1, .12f, -.15f));
        r.toward(RIGHT_ARM, in, () -> r.hand(RIGHT_ARM, r.onBody(-.8f, 5, -4.4f)));
        r.toward(LEFT_ARM, in, () -> r.hand(LEFT_ARM, r.onBody(.8f, 5.4f, -4.4f)));
        r.toward(RIGHT_ARM, tada, () -> r.arm(RIGHT_ARM, -.75f, -.75f, -.3f));
        r.toward(LEFT_ARM, tada, () -> r.arm(LEFT_ARM, .75f, -.75f, -.3f));
    }

    /** Sits down on the ground, legs out in front, hands on the lap; leans back on the hands, looks around, gets up. */
    private static void sit(Rig r, float t) {
        float down = ease(t, .1f, .95f) * (1 - ease(t, 4.15f, 4.85f));
        float lean = hold(t, 1.9f, 2.4f, 3.4f, 3.9f), look = sin((t - 1.1f) * 1.4f) * hold(t, 1, 1.4f, 3.9f, 4.2f);
        float kick = Math.max(0, sin((t - 1.2f) * 5)) * hold(t, 1.1f, 1.3f, 1.8f, 1.95f);
        r.drop = 9.4f * down;
        r.hipZ = 1.5f * down;
        r.bodyPitch = .1f * dip(t, .35f, .3f) - .08f * down - .22f * lean;
        r.headPitch = .1f * down + .12f * lean;
        r.headYaw = .5f * look;
        r.feet(2.6f, -9.5f * down, 2.5f, -9.2f * down);
        r.foot[2] = 1.6f * kick * down;
        r.foot[5] = 1.6f * Math.max(0, sin((t - 1.2f) * 5 + PI)) * hold(t, 1.1f, 1.3f, 1.8f, 1.95f) * down;
        r.torso();
        r.arm(RIGHT_ARM, -.12f, 1, 0);
        r.arm(LEFT_ARM, .12f, 1, 0);
        r.toward(RIGHT_ARM, down, () -> r.hand(RIGHT_ARM, r.onBody(-2.8f, 11, -6.6f)));
        r.toward(LEFT_ARM, down, () -> r.hand(LEFT_ARM, r.onBody(2.8f, 11, -6.6f)));
        r.toward(RIGHT_ARM, lean, () -> r.arm(RIGHT_ARM, -.3f, 1, .75f));
        r.toward(LEFT_ARM, lean, () -> r.arm(LEFT_ARM, .3f, 1, .75f));
    }

    /** Wide stance, head and shoulders banging to the beat; rock horns in the air, then air guitar. */
    private static void headbang(Rig r, float t) {
        float on = ease(t, .1f, .5f) * (1 - ease(t, 3.7f, 4.05f));
        float beat = .5f + .5f * sin(t * 2 * PI * 2.2f - PI / 2);
        float horns = hold(t, .2f, .5f, 1.95f, 2.3f), guitar = hold(t, 2.05f, 2.4f, 3.65f, 3.95f);
        float strum = sin(t * 2 * PI * 4.4f);
        r.drop = (.5f + .9f * beat) * on;
        r.bodyPitch += (.06f + .2f * beat) * on;
        r.bodyRoll = .05f * sin(t * PI * 1.1f) * on;
        r.headPitch = (-.25f + .75f * beat) * on;
        r.headRoll = .08f * sin(t * PI * 1.1f) * on;
        r.feet(2.1f + 1.6f * on, -.4f * on, 2.1f + 1.6f * on, .6f * on);
        r.torso();
        r.arm(RIGHT_ARM, -.15f, 1, 0);
        r.arm(LEFT_ARM, .15f, 1, 0);
        r.toward(RIGHT_ARM, horns, () -> r.arm(RIGHT_ARM, -.38f, -1, -.35f - .3f * beat));
        r.toward(LEFT_ARM, horns, () -> r.hand(LEFT_ARM, r.onBody(6.3f, 10.2f, -1.4f)));
        r.toward(LEFT_ARM, guitar, () -> r.arm(LEFT_ARM, .95f, .25f, -.55f));          // the neck of the guitar
        r.toward(RIGHT_ARM, guitar, () -> r.hand(RIGHT_ARM, r.onBody(-.6f, 9.4f + 1.4f * strum, -4.8f)));
    }

    // ------------------------------------------------------------------ duo emotes

    /** The height the hands go for when nobody is there (pixels over the ground). */
    private static final float[] ALONE = {32.4f, 17.9f, 21.7f};

    /**
     * Duo emotes: get ready, both hands meet at {@link #CONTACT} on the line between the two players, let go. With a
     * partner ({@code m}) the whole drawn figure turns to them and walks to its place beside that line, so the hands really touch.
     */
    private static void duo(Rig r, int kind, float t, EmoteDuo.Meet m) {
        float hit = CONTACT[kind], ready = EmoteDuo.WAIT[kind], near = m == null ? 0 : EmoteDuo.soft(m.close);
        float y = 24 - (m == null ? ALONE[kind] : mix(ALONE[kind], m.height, near)), higher = m == null ? 0 : m.higher * near;
        // the stance at the contact: it says where the shoulder is, and so where to stand
        float middle = kind == 1 ? 1 : m != null && m.slim ? -.5f : -1;
        r.palm.set(middle, kind == 2 ? 10 : 8, kind == 0 ? 2 : 0);
        r.stance(kind, 1, 0, 0, higher);
        float over = r.at[RIGHT_ARM].y - y, up = kind == 2 ? 8.6f : 8.3f, rise = 0, bend = 0;
        if (over > up) { rise = Math.min(over - up, 7); over = up; }
        if (over < -5) { bend = Math.min(-5 - over, 3.4f); over += bend; }
        r.stance(kind, 1, rise, bend, higher);
        over = r.at[RIGHT_ARM].y - y;
        float reach = r.palm.y * 1.03f, ahead = (float) Math.sqrt(Math.max(kind == 0 ? 7 : 4, reach * reach + r.palm.z * r.palm.z - over * over));
        float line = r.at[RIGHT_ARM].x + middle, stand = ahead - r.at[RIGHT_ARM].z;
        Vector3f spot = r.spot(line, y, -stand);
        if (kind != 1) for (int i = 0; i < 14; i++) {        // the part of the hand that is in front there
            r.reach(RIGHT_ARM, spot);
            Vector3f l = r.turn[RIGHT_ARM].transformInverse(new Vector3f(0, 0, -1));
            r.palm.y = mix(r.palm.y, kind == 2 ? 10 : 8 + 2 * Math.clamp((l.y - .18f) / .4f, 0, 1), .5f);
            r.palm.z = mix(r.palm.z, 2 * Math.clamp(l.z / .4f, -1, 1), .5f);
            reach = r.palm.y * 1.03f;
            ahead = (float) Math.sqrt(Math.max(kind == 0 ? 7 : 4, reach * reach + r.palm.z * r.palm.z - over * over));
            stand = ahead - r.at[RIGHT_ARM].z;
            spot.z = -stand;
        }

        // the moves
        float till = hit + (kind == 0 ? .1f : kind == 1 ? 1.15f : .07f), in = ease(t, .08f, ready - .03f);
        float k = Math.clamp((t - ready - .02f) / (hit - ready - .02f), 0, 1);
        float go = kind == 1 ? ease(t, ready, hit) : k * k, back = ease(t, till, till + (kind == 2 ? .3f : .45f));
        float at = ease(t, ready, hit - .02f) * (1 - ease(t, till, till + .55f)), touch = go * (1 - back);
        float down = kind == 0 ? ease(t, 1.75f, 2.35f) : kind == 1 ? ease(t, 2.2f, 2.75f) : ease(t, 1.05f, 1.35f);
        float raised = in * (1 - down), free = 1 - at;
        r.clear();
        r.stance(kind, at, rise * at, bend * at, higher);
        float shake = kind == 1 ? sin((t - hit) * 2 * PI * 2.4f) * hold(t, hit, hit + .15f, hit + .95f, hit + 1.15f) : 0;
        float boom = kind == 2 ? hold(t, 1.02f, 1.3f, 2.0f, 2.5f) : 0;
        r.bodyPitch += .012f * sin(t * 2.6f) * free - (kind == 0 ? .05f : 0) * raised * free - .06f * boom;
        r.bodyYaw += (kind == 0 ? .16f : 0) * raised * free;
        r.headPitch += (kind == 0 ? -.1f * raised * free : 0) + .03f * shake - .1f * boom;
        r.lift += kind == 2 ? .8f * arc(t, 1.05f, 1.45f) : 0;
        r.feet(2.3f, .3f, 2.3f, -1.3f * raised);
        float walk = m == null ? 0 : m.step * (1 - ease(t, till + .1f, till + (kind == 1 ? .75f : .95f)));
        if (walk > 0 && walk < 1) {                          // steps on the way
            float way = Math.abs(m.far / 2 - stand), steps = Math.max(1, Math.round(way / 8)), p = walk * steps * PI, big = Math.min(1, way / 6) * sin(walk * PI);
            for (int i = 0; i < 2; i++) {
                float s = i == 0 ? 1 : -1;
                r.foot[i * 3 + 1] += 3.6f * s * sin(p) * big;
                r.foot[i * 3 + 2] += 1.6f * Math.max(0, s * cos(p)) * big;
            }
        }
        r.torso();
        // right arm: hangs, gets ready, reaches the spot
        float pitch = kind == 0 ? -3.25f : kind == 1 ? -1.05f : -1.2f;
        r.turn[RIGHT_ARM].set(r.turn[BODY]).rotateZ(mix(.06f, kind == 0 ? -.1f : .1f, raised)).rotateX(pitch * raised);
        r.length[RIGHT_ARM] = 1 - (kind == 2 ? .16f * raised : 0);
        spot.y += 1.3f * shake;
        r.toward(RIGHT_ARM, touch, () -> r.reach(RIGHT_ARM, spot));
        r.arm(LEFT_ARM, .08f, 1, 0);
        if (kind == 0) r.toward(LEFT_ARM, raised * .6f, () -> r.hand(LEFT_ARM, r.onBody(5.6f, 9.5f, -.6f)));
        if (boom > 0) {
            r.toward(RIGHT_ARM, boom, () -> r.arm(RIGHT_ARM, -.9f, -.65f, -.2f));
            r.toward(LEFT_ARM, boom, () -> r.arm(LEFT_ARM, .9f, -.65f, -.2f));
        }
        r.finish();
        if (m == null || walk <= 0) return;
        float turn = m.turn * EmoteDuo.soft(walk * 1.5f), c = cos(m.turn), s = sin(m.turn), way = m.far / 2 - stand;
        r.place(turn, (m.dirX * way - c * line) * walk, (m.dirZ * way + s * line) * walk);
    }

    /** Fists in, a little jump into a V with both arms, held with a shake, then two "yes!" fist pumps. */
    private static void victory(Rig r, float t) {
        float load = hold(t, .08f, .4f, .42f, .6f), v = snap(t, .55f, 3) * (1 - ease(t, 2.0f, 2.3f));
        float hop = arc(t, .58f, 1.0f), shake = sin(t * 26) * hold(t, 1.05f, 1.2f, 1.8f, 1.95f);
        float pumps = hold(t, 2.05f, 2.3f, 3.15f, 3.4f), pump = .5f - .5f * cos((t - 2.3f) * 2 * PI * 1.25f);
        r.lift = 2.6f * hop;
        r.drop = 1.8f * load + 1.1f * dip(t, 1.04f, .14f) + .7f * pump * pumps;
        r.bodyPitch += .16f * load - .08f * v + .12f * pump * pumps;
        r.headPitch = .12f * load - .35f * v - .1f * pumps;
        r.headRoll = .04f * shake;
        r.hipX = -.6f * pumps;
        r.feet(2.6f + .6f * v, 0, 2.6f + .6f * v, 0);
        r.foot[2] = r.foot[5] = 1.4f * hop;
        r.torso();
        r.arm(RIGHT_ARM, -.12f, 1, 0);
        r.arm(LEFT_ARM, .12f, 1, 0);
        r.toward(RIGHT_ARM, load, () -> r.hand(RIGHT_ARM, r.onBody(-2.4f, 6, -5.2f)));
        r.toward(LEFT_ARM, load, () -> r.hand(LEFT_ARM, r.onBody(2.4f, 6, -5.2f)));
        r.toward(RIGHT_ARM, v, () -> r.arm(RIGHT_ARM, -.62f, -1, -.18f + .06f * shake));
        r.toward(LEFT_ARM, v, () -> r.arm(LEFT_ARM, .62f, -1, -.18f - .06f * shake));
        r.toward(RIGHT_ARM, pumps, () -> r.arm(RIGHT_ARM, -.45f, -1 + 1.25f * pump, -.35f - .4f * pump));
        r.toward(LEFT_ARM, pumps, () -> r.hand(LEFT_ARM, r.onBody(6.3f, 10.2f, -1.4f)));
    }

    // ------------------------------------------------------------------ party dances: b = beats, 0 to 8, then from the start again

    private static float beat(float t) { return (t - (float) Math.floor(t / LOOP) * LOOP) * 2; }

    /** A value for each beat (the last one goes on to the first), moving in the last {@code move} of the beat before it. */
    private static float keys(float b, float move, float[] v) {
        int i = (int) b % v.length;
        float k = ease(b - (int) b, 1 - move, 1);
        return mix(v[i], v[(i + 1) % v.length], k);
    }

    /** The same for the direction of an arm (x, y, z for each beat, seen from the torso). */
    private static void armKeys(Rig r, int part, float b, float move, float[] v) {
        int i = (int) b % 8 * 3, n = (i + 3) % 24;
        float k = ease(b - (int) b, 1 - move, 1);
        r.arm(part, mix(v[i], v[n], k), mix(v[i + 1], v[n + 1], k), mix(v[i + 2], v[n + 2], k));
    }

    /** A foot that steps from spot to spot (x and z for each beat) and is in the air only on the way. */
    private static void stepKeys(Rig r, int foot, float b, float move, float high, float[] x, float[] z) {
        int i = (int) b % 8, n = (i + 1) % 8;
        float way = Math.min(1, (Math.abs(x[n] - x[i]) + Math.abs(z[n] - z[i])) / 3);
        r.foot[foot * 3] = keys(b, move, x);
        r.foot[foot * 3 + 1] = keys(b, move, z);
        r.foot[foot * 3 + 2] = high * way * arc(b - (int) b, 1 - move, 1);
    }

    /** 1 on the beat, 0 between two beats. */
    private static float onBeat(float b) { return .5f + .5f * cos(b * 2 * PI); }

    private static final float[] GROOVE_RX = {-2.4f, -7.4f, -7.4f, -7.4f, -2.4f, -2.4f, 3.2f, -2.4f}, GROOVE_LX = {2.4f, 2.4f, -3.2f, 2.4f, 2.4f, 7.4f, 7.4f, 7.4f},
            GROOVE_RZ = {0, -.6f, -.6f, -.6f, 0, 0, -1.8f, 0}, GROOVE_LZ = {0, 0, -1.8f, 0, 0, -.6f, -.6f, -.6f},
            GROOVE_HIP = {0, -3, -5.8f, -3, 0, 3, 5.8f, 3}, GROOVE_TURN = {0, .2f, .38f, .15f, 0, -.2f, -.38f, -.15f},
            GROOVE_R = {.1f, 1, -.75f, -.9f, .5f, -.5f, -.75f, -1, -.35f, -.9f, .5f, -.4f, .1f, 1, -.75f, -.5f, .6f, -.8f, .3f, -.12f, -1, -.4f, .7f, -.6f},
            GROOVE_L = {-.1f, 1, -.75f, .5f, .6f, -.8f, -.3f, -.12f, -1, .4f, .7f, -.6f, -.1f, 1, -.75f, .9f, .5f, -.5f, .75f, -1, -.35f, .9f, .5f, -.4f};

    /** Groove: side step and touch, right and left, both arms swinging low past the knees and up to the side. Soft and round. */
    private static void groove(Rig r, float b) {
        float down = onBeat(b), late = b < .12f ? b + 7.88f : b - .12f;            // the head comes a little after the body
        r.hipX = keys(b, .9f, GROOVE_HIP);
        r.drop = .7f + 1.2f * down;
        r.bodyYaw = keys(b, .9f, GROOVE_TURN);
        r.bodyRoll = .045f * r.hipX * .6f + .06f * sin(b * PI / 2);
        r.bodyPitch = .05f + .1f * down;
        r.headYaw = 1.1f * keys(late, .9f, GROOVE_TURN);
        r.headRoll = -.03f * keys(late, .9f, GROOVE_HIP);
        r.headPitch = -.06f + .16f * onBeat(late);
        r.shrug = .6f * (1 - down);
        stepKeys(r, 0, b, .8f, 1.6f, GROOVE_RX, GROOVE_RZ);
        stepKeys(r, 1, b, .8f, 1.6f, GROOVE_LX, GROOVE_LZ);
        r.torso();
        armKeys(r, RIGHT_ARM, b, .95f, GROOVE_R);
        armKeys(r, LEFT_ARM, b, .95f, GROOVE_L);
    }

    /** One foot of the running step: p 0 to .5 through the air to the front, .5 to 1 sliding back over the floor. */
    private static void run(Rig r, int foot, float p) {
        p -= (float) Math.floor(p);
        float k = p < .5f ? ease(p, 0, .42f) : 1 - ease(p, .5f, 1);
        r.foot[foot * 3 + 1] = mix(4.2f, -4.6f, k);
        r.foot[foot * 3 + 2] = p < .5f ? 4.2f * arc(p, 0, .46f) : 0;
    }

    /** Shuffle: four quick running steps on the spot, a kick to each side, then a whole turn on one foot. Fast feet, fists pumping. */
    private static void shuffle(Rig r, float b) {
        float kick = hold(b, 3.7f, 4.1f, 5.8f, 6.1f), turn = hold(b, 5.9f, 6.3f, 7.45f, 7.95f), run = 1 - Math.min(1, kick + turn);
        float right = hold(b, 4.05f, 4.5f, 4.6f, 5), left = hold(b, 4.95f, 5.5f, 5.6f, 6), step = cos(b * PI);
        r.lift = .9f * (1 - onBeat(b)) * (1 - turn) + .5f * turn;
        r.drop = 1.1f + 1.1f * onBeat(b) - .8f * turn;
        r.bodyPitch = .2f * run + .05f * kick;
        r.hipZ = 1.2f * run;
        r.hipX = 2 * right - 2 * left;
        r.bodyRoll = .2f * right - .2f * left;
        r.bodyYaw = .26f * step * run;
        r.headPitch = -.1f * run + .1f * onBeat(b);
        r.headYaw = .5f * right - .5f * left;
        r.spin = 2 * PI * ease(b, 6.05f, 7.75f);
        run(r, 0, b / 2);
        run(r, 1, b / 2 + .5f);
        float stay = 1 - run;
        r.foot[0] = -2.3f - 6.4f * right + .6f * left;
        r.foot[3] = 2.3f + 6.4f * left - .6f * right;
        for (int i = 0; i < 2; i++) {
            r.foot[i * 3 + 1] *= 1 - stay;
            r.foot[i * 3 + 2] = r.foot[i * 3 + 2] * (1 - stay) + 4.2f * (i == 0 ? right : left);
        }
        r.foot[5] += 3 * turn;                             // the turn is on the right foot, the left one is pulled up
        r.foot[4] -= 2.2f * turn;
        r.twistR = -.5f * left;
        r.twistL = .5f * right;
        r.torso();
        r.arm(RIGHT_ARM, -.25f, .75f - .45f * step, -.5f - .75f * step);
        r.arm(LEFT_ARM, .25f, .75f + .45f * step, -.5f + .75f * step);
        r.toward(RIGHT_ARM, kick, () -> r.arm(RIGHT_ARM, -.75f + .2f * right - .3f * left, .75f - .5f * left - .9f * right, -.45f));
        r.toward(LEFT_ARM, kick, () -> r.arm(LEFT_ARM, .75f - .2f * left + .3f * right, .75f - .5f * right - .9f * left, -.45f));
        r.toward(RIGHT_ARM, turn, () -> r.hand(RIGHT_ARM, r.onBody(-2.8f, 4.6f, -7)));
        r.toward(LEFT_ARM, turn, () -> r.arm(LEFT_ARM, .55f, -1, -.12f));
        r.toward(RIGHT_ARM, .8f * dip(b, 7.6f, .35f), () -> r.arm(RIGHT_ARM, -.35f, .4f, -1));     // round the body, not through it
    }

    private static final float[] ROBOT_R = {0, 0, -1, -.1f, 1, 0, 0, 0, -1, -1, 0, 0, -.2f, 1, 0, -.2f, 1, 0, -.2f, 1, 0, -1, 0, 0},
            ROBOT_L = {.1f, 1, 0, 0, 0, -1, 0, 0, -1, 1, 0, 0, .2f, 1, 0, .2f, 1, 0, .2f, 1, 0, .1f, 1, 0},
            ROBOT_TURN = {.4f, -.4f, 0, 0, 0, 0, 0, .25f}, ROBOT_HEAD = {-.6f, .6f, 0, .7f, 0, 0, 0, -.5f},
            ROBOT_BEND = {0, 0, 0, -.06f, .85f, .85f, .55f, 0}, ROBOT_LEAN = {0, 0, 0, .12f, 0, 0, 0, -.1f},
            ROBOT_RX = {-2.4f, -2.4f, -2.4f, -3.6f, -3.6f, -3.6f, -3.6f, -2.4f}, ROBOT_LX = {2.4f, 2.4f, 2.4f, 2.4f, 3.6f, 3.6f, 3.6f, 3.6f},
            ROBOT_RZ = {-1.5f, 1.5f, 0, 0, 0, 0, 0, 0}, ROBOT_LZ = {1.5f, -1.5f, 0, 0, 0, 0, 0, 0};

    /** Robot: every move is short and hard and stops dead with a shiver; then it runs down, the arms dangle, and it winds up again. */
    private static void robot(Rig r, float b) {
        float f = b - (int) b, shiver = (float) Math.exp(-9 * f) * sin(f * 40), half = b + .5f >= 8 ? b - 7.5f : b + .5f;
        float dangle = hold(b, 3.75f, 4, 6.75f, 7);
        r.bodyYaw = keys(b, .24f, ROBOT_TURN) + .035f * shiver;
        r.bodyPitch = keys(b, .24f, ROBOT_BEND) + .03f * shiver;
        r.bodyRoll = keys(b, .24f, ROBOT_LEAN);
        r.headYaw = keys(half, .22f, ROBOT_HEAD);                                // the head turns between the beats
        r.headPitch = .75f * r.bodyPitch + .06f * shiver;
        r.headRoll = r.bodyRoll;
        r.hipZ = 3 * r.bodyPitch;
        r.drop = .4f + .35f * Math.abs(shiver) + .6f * dangle;
        stepKeys(r, 0, b, .3f, 1.2f, ROBOT_RX, ROBOT_RZ);
        stepKeys(r, 1, b, .3f, 1.2f, ROBOT_LX, ROBOT_LZ);
        r.torso();
        armKeys(r, RIGHT_ARM, b, .24f, ROBOT_R);
        armKeys(r, LEFT_ARM, b, .24f, ROBOT_L);
        // no power: the arms hang straight down from the bent shoulders and swing out
        float swing = b < 4 ? 0 : .95f * (float) Math.exp(-.45f * (b - 4)) * sin((b - 4) * PI * 1.5f);
        r.toward(RIGHT_ARM, dangle, () -> r.hand(RIGHT_ARM, r.spot(-.05f, 9, -.1f).add(0, 0, -9 * swing).add(r.at[RIGHT_ARM])));
        r.toward(LEFT_ARM, dangle, () -> r.hand(LEFT_ARM, r.spot(.05f, 9, -.1f).add(0, 0, 9 * swing).add(r.at[LEFT_ARM])));
        r.length[RIGHT_ARM] = r.length[LEFT_ARM] = 1;
    }

    private static final float[] DISCO_SIDE = {1, -.8f, 1, -.8f, 0, 0, -1, .8f},
            DISCO_R = {-.9f, -1, -.35f, .62f, .75f, -1.25f, -.9f, -1, -.35f, .62f, .75f, -1.25f, 0, .3f, -1, 0, .3f, -1, -.5f, .8f, -.3f, -.6f, .7f, -.3f},
            DISCO_L = {.6f, .7f, -.3f, .5f, .8f, -.3f, .6f, .7f, -.3f, .5f, .8f, -.3f, 0, .3f, -1, 0, .3f, -1, .9f, -1, -.35f, -.62f, .75f, -1.25f};

    /** Disco: hip out, the finger up to the sky and down across to the other hip, arms rolling round each other, then the other side. */
    private static void disco(Rig r, float b) {
        float side = keys(b, .7f, DISCO_SIDE), down = onBeat(b), roll = hold(b, 3.3f, 3.9f, 5.2f, 5.8f);     // side: + = up on the right
        float leftOne = hold(b, 5.2f, 5.9f, 7.2f, 7.9f), rightOne = 1 - Math.min(1, roll + leftOne);
        float way = b * PI * 2;
        r.hipX = 2.1f * side + 1.1f * roll * sin(b * PI);
        r.drop = .9f + .8f * down + 1.3f * roll;
        r.bodyRoll = -.15f * side;
        r.bodyYaw = .2f * side;
        r.bodyPitch = .04f - .1f * Math.max(0, Math.abs(side) - .82f) * 5 * (1 - roll) + .14f * roll;
        r.headYaw = .55f * side + .25f * roll * sin(b * PI);
        r.headPitch = -.16f * Math.max(0, side * (rightOne - leftOne)) * 2 + .1f * roll + .06f * down;
        r.headRoll = -.1f * side;
        // the weight is on one leg, the other foot is out on its toes
        r.feet(4 + .9f * Math.max(0, side), -.7f * Math.max(0, side), 4 + .9f * Math.max(0, -side), -.7f * Math.max(0, -side));
        r.foot[2] = 1 * Math.max(0, side) * (1 - down);
        r.foot[5] = 1 * Math.max(0, -side) * (1 - down);
        r.twistR = .35f * side;
        r.twistL = .35f * side;
        r.torso();
        armKeys(r, RIGHT_ARM, b, .7f, DISCO_R);
        armKeys(r, LEFT_ARM, b, .7f, DISCO_L);
        r.toward(LEFT_ARM, rightOne, () -> r.hand(LEFT_ARM, r.onBody(6.6f, 10.2f, -1.4f)));                  // the other hand on the hip
        r.toward(RIGHT_ARM, leftOne, () -> r.hand(RIGHT_ARM, r.onBody(-6.6f, 10.2f, -1.4f)));
        r.toward(LEFT_ARM, .8f * dip(b, 7.42f, .4f), () -> r.arm(LEFT_ARM, .35f, .6f, -1));                 // round the body, not through it
        r.toward(RIGHT_ARM, roll, () -> r.hand(RIGHT_ARM, r.onBody(-2.6f, 5.2f + 2.3f * sin(way), -7 + 2 * cos(way))));
        r.toward(LEFT_ARM, roll, () -> r.hand(LEFT_ARM, r.onBody(2.6f, 5.2f - 2.3f * sin(way), -7 - 2 * cos(way))));
    }
}
