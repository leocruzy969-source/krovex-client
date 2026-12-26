package com.krovex.client.lobby;

import com.krovex.client.lobby.LobbyStage.View;

/**
 * Where the lobby camera is right now: the views and the moves between them, the wheel zoom, the flight into a scene that
 * opens, a slow drift and a small shift with the mouse. On the Play view it follows you softly and can be dragged around you,
 * and it stays out of the blocks. Only numbers and time, no game.
 */
final class LobbyFlight {
    private static final float MOVE = .9f, DARK = .35f, INTRO = 1.6f, SHORT = 1.25f;

    private LobbyScene scene;
    private View view = View.PLAY;
    private LobbyCam from, now;
    private float move = 1;                                 // 0..1 of the move between two views
    private float zoom, zoomGoal;                           // -1 = closest, 0 = play, 1 = far
    private float intro = 1, introTime = INTRO, introPart;  // 0..1 of the flight in, its seconds, how far out it starts
    private float dark = 1, page, sideX, sideY;
    private float aside, asideGoal;                         // the picture moved sideways, part of half its width
    private boolean leaving, uiStays;
    private double clock;

    /** Around you: degrees from the scene's own view, sideways and up. */
    private float turn, turnGoal, tilt, tiltGoal;
    private static final float LOW = -12, HIGH = 62, HEAD = 1.55f;
    private LobbyGround ground;
    private float[] others;
    private int othersCount;
    /** You, and the point the camera follows; how far that is from your place counts. {@code waits} = you still walk in: it looks at your place. */
    private float youX, youY, youZ, atX, atY, atZ, nearest, waited;
    private boolean waits;
    /** How much of the way from your head to the camera is free (1 = all), how much of it is used now (and how fast that gets less), and how far it is lifted off the ground. */
    private float reach = 1, lift, blocked, hidden, pull;
    /** The part of the way the picture really uses: it glides after {@link #reach}, never faster than {@link #GLIDE}; and how fast it goes now, blocks a second. */
    private float used = 1, glide;
    /** The Wardrobe looks at you from this side (degrees from the scene's own); chosen when it opens. */
    private float around;

    LobbyScene scene() { return scene; }
    View view() { return view; }

    void view(View v, boolean reduced) {
        if (v == view) return;
        view = v;
        // PAGE looks at the same picture as PLAY: no camera move between those two
        from = now;
        move = now == null || reduced ? 1 : 0;
        if (v == View.WARDROBE && scene != null) around = side();
        if (v == View.PLAY) return;
        // a page is open: behind it the view goes back to the scene's own side
        turn = LobbyWalk.wrap(turn);
        turnGoal = tiltGoal = zoomGoal = 0;
        if (v == View.WARDROBE || reduced) turn = tilt = zoom = 0;
    }

    void zoom(float amount) { zoomGoal = Math.clamp(zoomGoal + amount, -1f, 1f); }

    /** Moves the picture sideways (- = left); eased in {@link #step}. */
    void aside(float part) { asideGoal = part; }

    /** Turns the PLAY camera around you, degrees (+ = the mouse went right / down). */
    void orbit(float yaw, float pitch) {
        turnGoal += yaw;
        tiltGoal = Math.clamp(tiltGoal + pitch, LOW - own(), HIGH - own());
    }

    /** How high the scene's own view looks down on you, degrees. */
    private float own() {
        LobbyCam p = scene == null ? null : scene.play;
        return p == null ? 0 : (float) Math.toDegrees(Math.atan2(p.ey() - p.ty(), Math.hypot(p.ex() - p.tx(), p.ez() - p.tz())));
    }

    /** Where you are now: the PLAY camera comes along. */
    void follow(float x, float y, float z) {
        youX = x;
        youY = y;
        youZ = z;
    }

    /** The blocks the camera must stay out of. */
    void ground(LobbyGround g) { ground = g; }

    /** Where the others stand (x, z pairs, the first {@code count} of them): the Wardrobe does not look at you through a friend. */
    void others(float[] xz, int count) {
        others = xz;
        othersCount = count;
    }

    /** Does somebody stand between you and a camera there? */
    private boolean between(float ex, float ez) {
        float dx = ex - youX, dz = ez - youZ, len = Math.max(.01f, (float) Math.hypot(dx, dz));
        for (int i = 0; i < othersCount; i++) {
            float ox = others[i * 2] - youX, oz = others[i * 2 + 1] - youZ, on = (ox * dx + oz * dz) / len;
            if (on > .2f && on < len + .5f && Math.abs(ox * dz - oz * dx) / len < .85f) return true;
        }
        return false;
    }

    /** The point the camera follows: x, z (tests). */
    float[] followed() { return new float[] {atX, atZ}; }

    /** How far the Wardrobe is turned around you, degrees: you turn along to face it. */
    float around() { return around; }

    /** Goes dark; {@link #left()} tells when the next scene can be shown. */
    void leave() { leaving = true; uiStays = false; }
    boolean left() { return leaving && dark >= 1; }
    /** The scene on screen stays after all: light again. */
    void stay() { leaving = false; }

    /** A scene is there: fly in. {@code first} = the short flight after the start; {@code keepUi} = the pages are already visible. */
    void enter(LobbyScene s, boolean first, boolean keepUi, boolean reduced) {
        scene = s;
        leaving = false;
        uiStays = keepUi;
        dark = 1;
        zoom = zoomGoal = 0;
        move = 1;
        intro = reduced ? 1 : 0;
        introTime = first ? SHORT : INTRO;
        introPart = first ? .30f : 1;
        now = null;
        turn = turnGoal = tilt = tiltGoal = lift = around = waited = 0;
        reach = 1;
        blocked = hidden = pull = glide = 0;
        used = 1;
        youX = atX = s.you.x();
        youY = atY = s.you.y();
        youZ = atZ = s.you.z();
        waits = true;
        nearest = Float.MAX_VALUE;
    }

    /** You are somewhere else than at your place when the scene opens: it looks at you there. */
    void start(float x, float y, float z) {
        youX = atX = x;
        youY = atY = y;
        youZ = atZ = z;
        waits = false;
    }

    /** Moves on by {@code dt} seconds and returns the camera; {@code mx, my} = the mouse, -1..1 from the middle. */
    LobbyCam step(float dt, float mx, float my, boolean reduced) {
        clock += dt;
        dark = leaving ? Math.min(1, dark + dt / DARK) : Math.max(0, dark - dt / (DARK * 1.3f));
        if (intro < 1) intro = Math.min(1, intro + dt / introTime);
        if (move < 1) move = Math.min(1, move + dt / MOVE);
        zoom += (zoomGoal - zoom) * (reduced ? 1 : 1 - (float) Math.exp(-dt * 7));
        float pageGoal = view == View.PAGE ? 1 : 0;
        page = reduced ? pageGoal : page + Math.clamp(pageGoal - page, -dt / .32f, dt / .32f);
        come(dt);
        float quick = reduced ? 1 : 1 - (float) Math.exp(-dt * (view == View.PLAY ? 20 : 5));
        turn += (turnGoal - turn) * quick;
        tilt += (tiltGoal - tilt) * quick;

        LobbyCam goal = view == View.WARDROBE ? wardrobe() : play(dt);
        LobbyCam cam = goal;
        if (move < 1 && from != null) cam = arc(from, goal, smooth(move), .05f);
        if (intro < 1) cam = arc(scene.play.to(scene.intro, introPart), cam, out(intro), 0);
        now = cam;
        aside += (asideGoal - aside) * (reduced ? 1 : 1 - (float) Math.exp(-dt * 9));
        cam = new LobbyCam(cam.ex(), cam.ey(), cam.ez(), cam.tx(), cam.ty(), cam.tz(), cam.fov(), cam.shiftX() + aside, cam.shiftY(), cam.focus(), cam.blur());
        if (reduced) return cam;
        // a hand-held feeling: the eye drifts a little and leans toward the mouse, the look stays on the same spot
        float k = 1 - (float) Math.exp(-dt * 4);
        sideX += (mx - sideX) * k;
        sideY += (my - sideY) * k;
        float size = cam.focus() * (view == View.WARDROBE ? .035f : .022f);
        float side = sideX * size + (float) Math.sin(clock * .31) * size * .30f, lift = -sideY * size * .5f + (float) Math.sin(clock * .23 + 1) * size * .18f;
        float dx = cam.tx() - cam.ex(), dz = cam.tz() - cam.ez(), len = Math.max(.001f, (float) Math.hypot(dx, dz));
        return new LobbyCam(cam.ex() - dz / len * side, cam.ey() + lift, cam.ez() + dx / len * side, cam.tx(), cam.ty(), cam.tz(),
                cam.fov(), cam.shiftX(), cam.shiftY(), cam.focus(), cam.blur());
    }

    /** The followed point goes after you: softly over the ground, slower up and down steps. */
    private void come(float dt) {
        LobbyScene.Spot home = scene.you;
        if (waits) {                                         // you are walking in: until you are there, or go somewhere else
            waited += dt;
            float d = (float) Math.hypot(youX - home.x(), youZ - home.z());
            nearest = Math.min(nearest, d);
            if (d > .05f && d < nearest + .25f && waited < 4 && d > 0) return;
            waits = false;
        }
        float k = 1 - (float) Math.exp(-dt * 6.5f), up = 1 - (float) Math.exp(-dt * 4.5f);
        atX += (youX - atX) * k;
        atY += (youY - atY) * up;
        atZ += (youZ - atZ) * k;
    }

    /** The PLAY camera with the wheel zoom: out to {@code far}, or a quarter closer to what is in focus. */
    private LobbyCam zoomed() {
        LobbyCam p = scene.play;
        if (zoom >= 0) return p.to(scene.far, zoom);
        float k = -zoom * .24f, dx = p.tx() - p.ex(), dy = p.ty() - p.ey(), dz = p.tz() - p.ez(), len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz), f = p.focus() * k / len;
        return new LobbyCam(p.ex() + dx * f, p.ey() + dy * f, p.ez() + dz * f, p.tx() + dx * f, p.ty() + dy * f, p.tz() + dz * f,
                p.fov(), p.shiftX(), p.shiftY(), p.focus() * (1 - k), p.blur());
    }

    /** The PLAY camera where you are, turned around you, and in front of whatever stands between you and it. */
    private LobbyCam play(float dt) {
        LobbyCam p = zoomed();
        LobbyScene.Spot home = scene.you;
        // from you: the way to the eye and to the point it looks at, both turned about the line you stand on
        float ex = p.ex() - home.x(), ey = p.ey() - home.y(), ez = p.ez() - home.z(), tx = p.tx() - home.x(), ty = p.ty() - home.y(), tz = p.tz() - home.z();
        if (tilt != 0) {
            float fx = ex - tx, fz = ez - tz, flat = (float) Math.hypot(fx, fz), far = (float) Math.hypot(flat, ey - ty);
            float was = (float) Math.atan2(ey - ty, flat), high = Math.clamp(was + tilt * RAD, LOW * RAD, HIGH * RAD), down = Math.clamp((high - was) / (HIGH * RAD - was), 0f, 1f);
            ty += (.9f - ty) * smooth(down);                 // from above one looks at you, not over your head
            float k = far * (float) Math.cos(high) / flat;
            ex = tx + fx * k;
            ez = tz + fz * k;
            ey = ty + far * (float) Math.sin(high);
        }
        if (turn != 0) {
            float s = (float) Math.sin(turn * RAD), c = (float) Math.cos(turn * RAD), x = ex, t = tx;
            ex = x * c - ez * s;
            ez = x * s + ez * c;
            tx = t * c - tz * s;
            tz = t * s + tz * c;
        }
        ex += atX;
        ey += atY;
        ez += atZ;
        tx += atX;
        ty += atY;
        tz += atZ;
        float focus = p.focus();
        boolean moved = turn != 0 || tilt != 0 || Math.abs(atX - home.x()) + Math.abs(atZ - home.z()) + Math.abs(atY - home.y()) > .02f;
        if (ground != null && (moved || reach < .999f || used < .999f || lift > .001f)) {
            // up the steps of a hill before it gets in the way
            float over = moved ? Math.clamp(ground.land(ex, ez, 1.5f, ey + 3) + .7f - ey, 0f, 3f) : 0;
            lift += Math.clamp((over - lift) * (1 - (float) Math.exp(-dt * 7)), -RISE * dt, RISE * dt);
            ey += lift;
            float px = atX, py = atY + HEAD, pz = atZ, dx = ex - px, dy = ey - py, dz = ez - pz, all = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= all;
            dy /= all;
            dz /= all;
            float free = moved ? ground.view(px, py, pz, ex, ey, ez) / all : 1;
            // something between you two: a tree you walk past changes nothing, what stays there brings the camera closer;
            // back out slowly, and only when it has been free for a moment
            hidden = free < reach - .01f ? hidden + dt : 0;
            blocked = free < reach + .02f && free < .995f ? .35f : Math.max(0, blocked - dt);
            if (free >= reach && blocked == 0) reach += (free - reach) * (1 - (float) Math.exp(-dt * 3));
            if (reach > .999f && free >= .999f) reach = 1;
            // what the camera would be in within half a second brings it closer already, softly
            float soon = hidden > .22f ? Math.min(reach, free) : reach, spin = Math.clamp((turnGoal - turn) * 1.6f, -18f, 18f) * RAD;
            for (int i = 1; moved && i <= 6; i++) {
                float a = i * AHEAD / 6, s = (float) Math.sin(spin * i), c = (float) Math.cos(spin * i);
                soon = Math.min(soon, ground.open(px + (youX - atX) * a, py + (youY - atY) * Math.min(1, a), pz + (youZ - atZ) * a, dx * c - dz * s, dy, dx * s + dz * c, reach * all) / all);
            }
            pull = soon < reach ? pull + ((reach - soon) * 11 - pull) * (1 - (float) Math.exp(-dt * 13)) : 0;
            reach = Math.max(soon, reach - pull * dt);
            if (moved) reach = Math.min(reach, ground.open(px, py, pz, dx, dy, dz, reach * all) / all);         // where it belongs is never in a block
            dx *= all;
            dy *= all;
            dz *= all;
            if (reach > free && ground.solid(px + dx * reach, py + dy * reach, pz + dz * reach, .14f)) reach = free;
            // a wall that came by surprise: the picture glides there quickly instead of jumping, even if that is through a corner of it
            float gap = (reach - used) * all;
            glide = Math.abs(gap) < .001f ? 0 : Math.min(GLIDE, Math.max(GLIDE * .4f, glide + GLIDE * 10 * dt));
            used = Math.abs(gap) <= glide * dt ? reach : used + Math.signum(gap) * glide * dt / all;
            float k = used;
            ex = px + dx * k;
            ey = py + dy * k;
            ez = pz + dz * k;
            // close to you the look goes to your head instead of over it
            float close = smooth(Math.clamp((3.4f - all * k) / 2.4f, 0f, 1f));
            tx += (px - tx) * close;
            ty += (py - ty) * close;
            tz += (pz - tz) * close;
            focus = Math.max(.6f, focus * k);
        }
        return new LobbyCam(ex, ey, ez, tx, ty, tz, p.fov(), p.shiftX(), p.shiftY(), focus, p.blur());
    }

    /** You are ahead of the point the camera follows; this many times that far it will be in about half a second. */
    private static final float AHEAD = 3.4f;
    /** The most the picture moves toward you or away because of a wall, and up or down because of the ground, blocks a second. */
    private static final float GLIDE = 12, RISE = 7;
    private static final float RAD = (float) (Math.PI / 180);

    /** The Wardrobe camera where you are, from the side {@link #around}. */
    private LobbyCam wardrobe() { return wardrobe(around, atX, atY, atZ); }

    private LobbyCam wardrobe(float turned, float x, float y, float z) {
        LobbyCam w = scene.wardrobe;
        LobbyScene.Spot home = scene.you;
        if (turned == 0 && x == home.x() && y == home.y() && z == home.z()) return w;
        float s = (float) Math.sin(turned * RAD), c = (float) Math.cos(turned * RAD), ex = w.ex() - home.x(), ez = w.ez() - home.z(), tx = w.tx() - home.x(), tz = w.tz() - home.z();
        return new LobbyCam(x + ex * c - ez * s, w.ey() - home.y() + y, z + ex * s + ez * c, x + tx * c - tz * s, w.ty() - home.y() + y, z + tx * s + tz * c,
                w.fov(), w.shiftX(), w.shiftY(), w.focus(), w.blur());
    }

    /** The points of you that should be seen: to the side, up. */
    private static final float[][] SEEN = {{0, 1.6f}, {-.25f, 1.15f}, {.25f, 1.15f}, {0, .75f}, {-.12f, .3f}, {.12f, .3f}};

    /** From which side the Wardrobe sees you best where you are: the scene's own when nothing is in the way there, else the closest one like that. */
    private float side() {
        LobbyScene.Spot home = scene.you;
        if (ground == null || Math.hypot(youX - home.x(), youZ - home.z()) < .4) return 0;
        float best = 0;
        int most = -99;
        for (int i = 0; i < 24; i++) {
            float a = ((i + 1) / 2) * 15 * ((i & 1) == 0 ? 1 : -1);
            LobbyCam w = wardrobe(a, youX, youY, youZ);
            float dx = w.ex() - youX, dz = w.ez() - youZ, len = Math.max(.01f, (float) Math.hypot(dx, dz));
            int free = between(w.ex(), w.ez()) ? -3 : 0;
            for (float[] p : SEEN) if (ground.seen(w.ex(), w.ey(), w.ez(), youX - dz / len * p[0], youY + p[1], youZ + dx / len * p[0], .35f)) free++;
            if (ground.solid(w.ex(), w.ey(), w.ez(), .16f)) free -= 12;
            if (free == SEEN.length) return a;
            if (free > most) { most = free; best = a; }
        }
        return best;
    }

    /** Between two cameras, with the eye lifted a little on the way. */
    private static LobbyCam arc(LobbyCam a, LobbyCam b, float t, float lift) {
        LobbyCam c = a.to(b, t);
        float far = (float) Math.sqrt(sq(a.ex() - b.ex()) + sq(a.ey() - b.ey()) + sq(a.ez() - b.ez()));
        float up = far * lift * (float) Math.sin(Math.PI * t);
        return up < .001f ? c : new LobbyCam(c.ex(), c.ey() + up, c.ez(), c.tx(), c.ty(), c.tz(), c.fov(), c.shiftX(), c.shiftY(), c.focus(), c.blur());
    }

    private static float sq(float v) { return v * v; }
    private static float smooth(float t) { return t * t * t * (t * (t * 6 - 15) + 10); }
    /** Starts at full speed and settles slowly. */
    private static float out(float t) { return 1 - (float) Math.pow(1 - t, 2.4); }

    /** 0..1: how much of the even blur of a full page lies over the picture (also while flying in). */
    float page() { return Math.max(smooth(page), intro < 1 && introPart == 1 ? 1 - smooth(Math.min(1, intro / .75f)) : 0); }

    /** Brightness of the blurred picture: dim behind a page, full while it only comes from the flight. */
    float pageLight() { return 1 - .40f * smooth(page); }

    /** 0 = dark (a scene is changing), 1 = normal. */
    float brightness() { return 1 - dark; }

    /** How visible the pages are: gone while it is dark, back when the camera has nearly arrived. */
    float shown() {
        if (uiStays) return 1;
        if (leaving) return 1 - Math.min(1, dark * 1.6f);
        return intro >= 1 ? 1 - Math.min(1, dark * 1.6f) : smooth(Math.clamp((intro - .52f) / .38f, 0f, 1f));
    }

    /** How much name plates belong here: not on full pages, not in the Wardrobe. */
    float tags() {
        float in = view == View.PLAY ? smooth(move) : move >= 1 ? 0 : 1 - smooth(Math.min(1, move * 2));
        return in * (1 - page) * shown();
    }
}
