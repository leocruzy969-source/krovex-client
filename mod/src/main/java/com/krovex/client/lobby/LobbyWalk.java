package com.krovex.client.lobby;

import java.util.List;

/**
 * Your own feet in the lobby: speeding up, stopping, turning, steps, jumps, the way to a clicked spot, sitting down and
 * getting up. Moves a point over a {@link LobbyGround}; only numbers, no game. Render thread.
 */
final class LobbyWalk {
    static final float WALK = 3.5f, RUN = 5.8f;
    /** How fast the speed gets to where it should be (per second): speeding up, stopping, in the air. */
    private static final float GO = 11, STOP = 15, AIR = 4;
    /** Slowing down before the end of a way, blocks per second squared. */
    private static final float BRAKE = 15;
    private static final float GRAVITY = 27, JUMP = 7.9f, TURN = 13, DEG = (float) (Math.PI / 180);
    private static final float ROOM = .52f;
    static final float SIT_TIME = .42f;

    /** Feet; {@code floor} = the ground under them. */
    float x, y, z, yaw, floor;
    /** Blocks per second over the ground. */
    float vx, vz;
    boolean flying;
    /** 0 = standing, 1 = on the seat. */
    float seated;
    /** Seconds since the feet came back down after a jump, and how hard that was (blocks per second). */
    float landed = 9, impact;

    private LobbyGround ground;
    private float vy;
    private float wishX, wishZ;
    private boolean wishRun, wishJump;

    private List<float[]> way;
    private int corner;
    private boolean wayRun;
    private Runnable there;
    private float left, stuck;
    private int tries;
    private boolean slipping;
    private float endX, endY, endZ;
    /** What to look at when the way ends (NaN = nothing in particular). */
    private float faceX = Float.NaN, faceZ, faceTime;

    private float[] seat;                                     // x, y, z, yaw while sitting or on the way down
    private float backX, backY, backZ;                        // where one stood before
    private boolean up;                                       // getting up again

    /** Others that stand around: x, z pairs. */
    final float[] others = new float[32];
    int othersCount;
    /** They walk by themselves (a shared Lobby): you make room only while you walk, nobody pushes you around. */
    boolean live;

    void ground(LobbyGround g) {
        ground = g;
        drop();
    }

    /** Puts you somewhere, standing still. */
    void put(float x, float y, float z, float yaw) {
        this.x = x;
        this.y = floor = y;
        this.z = z;
        this.yaw = yaw;
        vx = vz = vy = 0;
        flying = false;
        seat = null;
        seated = 0;
        landed = 9;
        drop();
    }

    /** Forgets the way and what should happen at its end. */
    private void drop() {
        way = null;
        there = null;
        faceX = Float.NaN;
    }

    boolean onWay() { return way != null; }
    boolean sitting() { return seat != null && !up; }
    /** Does anybody want to move right now? */
    boolean wishes() { return wishX != 0 || wishZ != 0 || wishJump; }
    float speed() { return (float) Math.hypot(vx, vz); }
    /** Where the way ends; null = there is none. */
    float[] end() { return way == null ? null : way.getLast(); }

    /** The direction one wants to go in (any length up to 1); 0, 0 = no key. */
    void wish(float x, float z, boolean run, boolean jump) {
        wishX = x;
        wishZ = z;
        wishRun = run;
        wishJump = jump;
        if (x != 0 || z != 0) drop();
    }

    /** Goes to a spot about as high as you are. */
    boolean go(float toX, float toZ, boolean run, Runnable then) { return go(toX, seat == null ? floor : backY, toZ, run, then); }

    /** Goes there; {@code then} runs on arrival. False = one cannot get there (nothing changes then). */
    boolean go(float toX, float toY, float toZ, boolean run, Runnable then) {
        if (ground == null) return false;
        float sx = seat == null ? x : backX, sy = seat == null ? floor : backY, sz = seat == null ? z : backZ;
        List<float[]> found = ground.path(sx, sy, sz, toX, toY, toZ);
        if (found == null) return false;
        stand();
        way = found;
        corner = 1;
        wayRun = run;
        there = then;
        faceX = Float.NaN;
        faceTime = stuck = 0;
        left = Float.MAX_VALUE;
        tries = 0;
        slipping = false;
        endX = toX;
        endY = toY;
        endZ = toZ;
        return true;
    }

    /** On arrival you turn to this spot. */
    void face(float x, float z) {
        if (way == null) return;
        faceX = x;
        faceZ = z;
    }

    void stop() { drop(); wishX = wishZ = 0; }

    void sit(float x, float y, float z, float yaw) {
        if (seat == null) {
            backX = this.x;
            backY = floor;
            backZ = this.z;
        }
        drop();
        seat = new float[] {x, y, z, yaw};
        up = false;
        vx = vz = vy = 0;
        flying = false;
    }

    void stand() { if (seat != null) up = true; }

    // ------------------------------------------------------------------ moving on

    void step(float dt) {
        landed += dt;
        if (seat != null) { rest(dt); return; }
        // small even steps: the same way at 30 and at 240 pictures a second
        int n = Math.max(1, (int) Math.ceil(dt * 120));
        for (int i = 0; i < n; i++) tick(dt / n);
    }

    /** Down on the seat, or up from it. */
    private void rest(float dt) {
        if (!up && (wishX != 0 || wishZ != 0 || wishJump)) up = true;
        seated = Math.clamp(seated + (up ? -dt : dt) / SIT_TIME, 0f, 1f);
        float k = seated * seated * (3 - 2 * seated), side = Math.min(1, k * 1.25f);
        x = backX + (seat[0] - backX) * side;
        z = backZ + (seat[2] - backZ) * side;
        y = floor = backY + (seat[1] - backY) * k + .10f * (float) Math.sin(Math.PI * k);
        yaw += wrap(seat[3] - yaw) * ease(dt, 11);
        if (up && seated == 0) {
            seat = null;
            up = false;
            y = floor = backY;
        }
    }

    private void tick(float h) {
        if (ground == null) return;
        float wantX = wishX, wantZ = wishZ, most = wishRun ? RUN : WALK;
        boolean jump = wishJump, moving = wantX != 0 || wantZ != 0;
        if (!moving && way != null) {
            float[] to = way.get(corner);
            if (slipping) {
                vx = vz = 0;
                slipping = !slip(to, h);
                fall(h);
                return;
            }
            float dx = to[0] - x, dz = to[2] - z, d = (float) Math.hypot(dx, dz);
            // corners are cut a little, only not in front of a jump: that one starts from the right spot
            while (corner < way.size() - 1 && d < (way.get(corner + 1)[1] - to[1] > LobbyGround.STEP ? .07f : .10f + speed() * .035f) && Math.abs(to[1] - floor) <= LobbyGround.STEP) {
                to = way.get(++corner);
                dx = to[0] - x;
                dz = to[2] - z;
                d = (float) Math.hypot(dx, dz);
            }
            float rest = d;
            for (int i = corner + 1; i < way.size(); i++) rest += (float) Math.hypot(way.get(i)[0] - way.get(i - 1)[0], way.get(i)[2] - way.get(i - 1)[2]);
            if (rest < .035f || corner == way.size() - 1 && d < .12f && speed() < .3f) {
                arrive(h);
                if (way == null) return;
            } else {
                if (!progress(rest, h)) return;
                most = Math.min(wayRun ? RUN : WALK, .18f + (float) Math.sqrt(2 * BRAKE * rest) * .62f);
                wantX = dx / d;
                wantZ = dz / d;
                moving = true;
                jump |= to[1] - floor > LobbyGround.STEP && d < .95f;
            }
        }
        float k = ease(h, flying ? AIR : moving ? GO : STOP), len = (float) Math.hypot(wantX, wantZ), scale = len > 1 ? most / len : most;
        if (!flying || moving) {
            // on the way to a spot the sideways part goes away at once: no circles around it
            if (way != null && moving && !flying) {
                float on = vx * wantX + vz * wantZ, side = ease(h, 26);
                float ox = vx - wantX * on, oz = vz - wantZ * on;
                vx -= ox * side;
                vz -= oz * side;
                if (on > most) { vx -= wantX * (on - most); vz -= wantZ * (on - most); }
            }
            vx += (wantX * scale - vx) * k;
            vz += (wantZ * scale - vz) * k;
        }
        if (!moving && !flying && speed() < .03f) vx = vz = 0;
        if (vx != 0 || vz != 0) slide(vx * h, vz * h, moving, h);
        if (moving && !flying && Float.isNaN(at(x, z))) slip(ground.around(x, floor, z, 3), h);
        if (jump && !flying && ground.fits(x, floor + .45f, z)) {
            flying = true;
            vy = JUMP;
            y = Math.max(y, floor);
        }
        fall(h);
        friends(h);
        if (moving && speed() > .25f) yaw += wrap((float) Math.atan2(-vx, vz) / DEG - yaw) * ease(h, TURN);
    }

    /** At the end of the way: turn to what is there, then it happens. */
    private void arrive(float h) {
        faceTime += h;
        if (!Float.isNaN(faceX) && Math.hypot(faceX - x, faceZ - z) > .2) {
            float to = wrap((float) Math.atan2(x - faceX, faceZ - z) / DEG - yaw);
            yaw += to * ease(h, TURN);
            if (Math.abs(to) > 14 && faceTime < .6f) return;
        }
        Runnable then = there;
        // the last bit of the turn goes on by itself
        float fx = faceX, fz = faceZ;
        drop();
        if (then != null) then.run();
        if (way == null && seat == null && !Float.isNaN(fx)) look(fx, fz);
    }

    /** Turns to this spot where you stand. */
    void look(float x, float z) {
        lastX = x;
        lastZ = z;
        lastTime = .6f;
    }

    private float lastX = Float.NaN, lastZ, lastTime;

    /** False when the way had to be given up (somebody or something stands in it that was not there). */
    private boolean progress(float rest, float h) {
        if (rest < left - .02f) { left = rest; stuck = 0; return true; }
        stuck += h;
        if (stuck < .7f) return true;
        stuck = 0;
        if (rest < .9f) {                                     // a friend stands right there: close enough
            Runnable then = there;
            drop();
            if (then != null) then.run();
            return false;
        }
        List<float[]> other = tries > 2 ? null : ground.path(x, floor, z, endX, endY, endZ);
        if (other == null) { drop(); return false; }
        slipping = ++tries > 1;
        way = other;
        corner = 1;
        left = Float.MAX_VALUE;
        return false;
    }

    /** Where a body gets to at (nx, nz): its floor, or NaN when it cannot be there. */
    private float at(float nx, float nz) {
        float h = flying ? ground.stand(nx, y, nz, .12f, y) : ground.stand(nx, floor, nz, LobbyGround.STEP, -1e6f);
        if (Float.isNaN(h) || floor - h > LobbyGround.HOP) return Float.NaN;
        // over an edge the whole body has to fit before it falls
        return flying || floor - h <= LobbyGround.STEP || ground.fits(nx, floor, nz) ? h : Float.NaN;
    }

    /** Moves by (dx, dz), along walls and edges when they are in the way. */
    private void slide(float dx, float dz, boolean pushing, float h) {
        float f = at(x + dx, z + dz);
        if (!Float.isNaN(f)) { move(x + dx, z + dz, f); return; }
        float a = dx == 0 ? Float.NaN : at(x + dx, z), b = dz == 0 ? Float.NaN : at(x, z + dz);
        boolean alongX = !Float.isNaN(a) && (Float.isNaN(b) || Math.abs(dx) >= Math.abs(dz)), alongZ = !alongX && !Float.isNaN(b);
        if (alongX) { move(x + dx, z, a); vz *= 1 - ease(h, 30); }
        else if (alongZ) { move(x, z + dz, b); vx *= 1 - ease(h, 30); }
        else { vx *= 1 - ease(h, 30); vz *= 1 - ease(h, 30); }
        // a doorway missed by a little, or a post in the way: slip past
        if (!pushing) return;
        float big = Math.max(Math.abs(dx), Math.abs(dz)), small = Math.min(Math.abs(dx), Math.abs(dz));
        if (small > big * .5f) return;
        boolean ew = Math.abs(dx) > Math.abs(dz);
        float ahead = Math.signum(ew ? dx : dz) * Math.max(big, .06f), aside = big * .6f;
        for (float off = .1f; off < .6f; off += .12f) for (int s = -1; s <= 1; s += 2) {
            if (Float.isNaN(ew ? at(x + ahead, z + off * s) : at(x + off * s, z + ahead))) continue;
            float g = ew ? at(x, z + aside * s) : at(x + aside * s, z);
            if (!Float.isNaN(g)) { move(ew ? x : x + aside * s, ew ? z + aside * s : z, g); return; }
        }
    }

    /** Out of a corner without room (a seat, a narrow edge): straight there, whatever is in between. True on arrival. */
    private boolean slip(float[] to, float h) {
        if (to == null) return true;
        float d = (float) Math.hypot(to[0] - x, to[2] - z), k = Math.min(1, WALK * h / Math.max(d, 1e-3f));
        x += (to[0] - x) * k;
        z += (to[2] - z) * k;
        floor += (to[1] - floor) * k;
        return k == 1;
    }

    private void move(float nx, float nz, float f) {
        x = nx;
        z = nz;
        under(f);
    }

    /** The floor is at another height now: a step is taken softly, more than that is a small fall. */
    private void under(float f) {
        if (!flying && f < floor - LobbyGround.STEP) {
            flying = true;
            vy = 0;
        }
        floor = f;
    }

    private void fall(float h) {
        if (!flying) {
            y += (floor - y) * ease(h, 17);
            // a soft step down, except under something low: the head would go through it
            if (Math.abs(floor - y) < .002f || y > floor && !ground.fits(x, y, z)) y = floor;
            return;
        }
        float was = vy;
        vy -= GRAVITY * h;
        float to = y + (was + vy) / 2 * h;
        if (vy > 0 && !ground.fits(x, to, z)) { vy = 0; to = y; }     // the ceiling
        if (to <= floor && vy <= 0) {
            to = floor;
            flying = false;
            landed = 0;
            impact = -vy;
        }
        y = to;
    }

    /** Nobody walks through a friend: you go around them. */
    private void friends(float h) {
        if (live && !flying && way == null && wishX == 0 && wishZ == 0 && speed() < .1f) return;
        for (int i = 0; i < othersCount; i++) {
            float dx = x - others[i * 2], dz = z - others[i * 2 + 1], d = (float) Math.hypot(dx, dz);
            if (d >= ROOM || d < 1e-4f) continue;
            // out to the side one is on already; straight ahead of them: to the right
            float push = (ROOM - d) * ease(h, 30), side = speed() * h * .8f;
            float ox = dx / d, oz = dz / d, turn = vx * oz - vz * ox >= 0 ? 1 : -1;
            float nx = x + ox * push + oz * side * turn, nz = z + oz * push - ox * side * turn;
            float f = at(nx, nz);
            if (!Float.isNaN(f)) move(nx, nz, f);
        }
    }

    /** Turning on the spot: the rest of the turn after arriving, or to somebody one waves at. */
    void settle(float dt) {
        if (Float.isNaN(lastX) || lastTime <= 0 || wishes() || way != null || seat != null) { lastX = Float.NaN; return; }
        lastTime -= dt;
        if (Math.hypot(lastX - x, lastZ - z) > .2) yaw += wrap((float) Math.atan2(x - lastX, lastZ - z) / DEG - yaw) * ease(dt, TURN);
    }

    private static float ease(float dt, float speed) { return 1 - (float) Math.exp(-dt * speed); }
    static float wrap(float deg) { return deg - 360 * Math.round(deg / 360); }
}
