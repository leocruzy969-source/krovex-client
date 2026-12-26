package com.krovex.client.lobby;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.LobbyMemory;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.lobby.LobbyPeople.Person;
import com.krovex.client.lobby.LobbyPeople.Pointer;
import com.krovex.client.lobby.live.LobbyLive;
import com.krovex.client.lobby.place.SpawnStore;
import com.krovex.client.lobby.things.LobbyActions;
import com.krovex.client.lobby.things.LobbyThings;
import com.krovex.client.lobby.things.Thing;
import com.krovex.client.sky.SkyPreset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.InputUtil;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * The 3D lobby behind the Lobby title screen: one place, your sky, you and your friends. The pages only use this class.
 * Render thread only. {@link LobbyFlight} moves the camera, {@link LobbyPeople} the people, {@link LobbyThings} what one can
 * use, {@link LobbyFx} sparks and the like; {@link LobbyRenderer} draws. This class only passes things on between them.
 */
public final class LobbyStage {
    /** PLAY = the normal view. WARDROBE = the camera goes close to you. PAGE = PLAY, strongly blurred and dark, behind a full page. */
    public enum View { PLAY, WARDROBE, PAGE }

    /** A name plate: the person and the point above their head in WINDOW pixels, their distance in blocks and 0..1 visibility. */
    public record Tag(Person person, float x, float y, float distance, float alpha) {}

    /** A word in the scene (what a thing does, a hit number): its middle in WINDOW pixels. */
    public record Word(String text, float x, float y, int argb, float alpha) {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("krovex-client");
    private static final SkyPreset CLEAR = SkyPreset.clearDay();
    private static final LobbyStage IT = new LobbyStage();
    public static LobbyStage get() { return IT; }

    private final LobbyPeople people = new LobbyPeople();
    private final LobbyFlight flight = new LobbyFlight();
    private final LobbyFx fx = new LobbyFx();
    private final LobbyThings things = new LobbyThings(people, fx);
    private final PropMesh props = new PropMesh();
    { people.clap = (x, y, z) -> fx.burst(LobbyFx.Kind.SPARKS, x, y, z, 0xFFB050, .45f); }
    private final LobbyShared shared = new LobbyShared(people, things);
    private LobbyGround ground;
    private LobbyRenderer renderer;
    private CompletableFuture<LobbyRenderer.Loaded> loading;
    private String loadingKey, shownKey;                    // what was asked for last, and for the scene on screen
    private String shownVisit = "";                         // whose place that is: "" = your own
    private Object packs;                                   // the resource packs of the scene on screen
    private boolean failed, hooked, open, waited, changing;     // changing = the old scene goes dark, another one comes
    private long previous;
    private double seconds;
    private int width = 1, height = 1;
    private LobbyCam cam;                                   // of the last frame
    private final List<Tag> tags = new ArrayList<>();
    private final List<Word> words = new ArrayList<>();

    /** What the mouse and keys do here; {@link #input(boolean, boolean)} explains the order. */
    private boolean free, keys, pressed, dragged, run;
    private float pressX, pressY, lastX, lastY;
    private Thing hover;
    private float[] goal;                                   // where the light on the ground is, and how much of it is left
    private float marked;
    private float lifted;                                   // seconds the real button has been up while a press goes on

    /** What the things ask for when you get to them; not any more once something else is open over the lobby. */
    private record Asked(LobbyActions to, BooleanSupplier may) implements LobbyActions {
        @Override public void wardrobe() { if (may.getAsBoolean()) to.wardrobe(); }
        @Override public void social() { if (may.getAsBoolean()) to.social(); }
        @Override public void servers() { if (may.getAsBoolean()) to.servers(); }
        @Override public void music() { if (may.getAsBoolean()) to.music(); }
        @Override public int news() { return to.news(); }
        @Override public boolean musicPlaying() { return to.musicPlaying(); }
    }

    public LobbyPeople people() { return people; }

    /** What the things may ask of the screen around the lobby. */
    public void actions(LobbyActions a) { things.actions(new Asked(a, () -> keys)); }

    /** Starts loading (off the render thread); call it when the title may show soon. Safe to call again. */
    public void prepare() {
        if (failed || loading != null || open || LobbyRenderer.packs() == null) return;
        if (!hooked) {                                      // up to 100 MB on the graphics card: not needed while playing
            hooked = true;
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(this::release));
        }
        load(shared.place(scene()));
    }

    /** Every client tick, before {@link LobbyLive#tick}: a shared Lobby goes on when another screen covers the title. */
    public static void tick() {
        if (LobbyLive.state() == LobbyLive.State.OFF) { IT.shared.tick(); return; }
        LobbyLive.scene(IT.shared);
        if (LobbyLive.hosting()) LobbyLive.showing(IT.shared.mine(IT.scene(), own()));
        IT.shared.tick();
    }

    private void load(String key) {
        Object now = LobbyRenderer.packs();
        loadingKey = key;
        loading = CompletableFuture.supplyAsync(() -> {
            try {
                return read(key, LobbyFiles.GAME, now);
            } catch (java.io.IOException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        });
    }

    /** Reads a place; one that is not here (a shared config, a deleted spawn) or whose file is broken or too big for the memory becomes the first one. */
    static LobbyRenderer.Loaded read(String key, LobbyFiles files, Object packs) throws java.io.IOException {
        LobbyRenderer.Loaded loaded = null;
        try {
            loaded = LobbyRenderer.load(key, files, packs);
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
            if (!LobbyPlaces.server(key)) throw e;
            LOG.warn("The saved spawn of a server cannot be shown", e);
        }
        return loaded != null || key.equals(LobbyScene.KEYS[0]) ? loaded : LobbyRenderer.load(LobbyScene.KEYS[0], files, packs);
    }

    /** Draws the lobby over the whole window ({@code mouse} in window pixels, or -1). False = not (yet) possible: draw another backdrop. */
    public boolean draw(DrawContext ctx, float mouseX, float mouseY) {
        if (failed) return false;
        try {
            prepare();
            if (!open && loading == null) return false;     // the game itself is not ready yet
            boolean reduced = Kx.reduced();
            arrive(reduced);
            if (!open) { waited = true; return false; }
            var window = MinecraftClient.getInstance().getWindow();
            width = Math.max(1, window.getFramebufferWidth());
            height = Math.max(1, window.getFramebufferHeight());
            long now = System.nanoTime();
            float dt = previous == 0 ? 0 : Math.min(.1f, (now - previous) / 1e9f);
            previous = now;
            seconds += dt;
            boolean mouse = mouseX >= 0 && mouseY >= 0;
            cam = flight.step(dt, mouse ? mouseX / width * 2 - 1 : 0, mouse ? mouseY / height * 2 - 1 : 0, reduced);
            Pointer look = pointer(mouseX, mouseY, mouse);
            input(look, mouseX, mouseY, dt);
            fx.step(dt, reduced);
            shared.frame(dt);
            people.present(flight.view() == View.WARDROBE ? flight.scene().you.yaw() + flight.around() : Float.NaN);
            var figures = people.frame(flight.scene(), seconds, dt, cam, look);
            float[] you = people.where();
            if (you != null) flight.follow(you[0], people.floor(), you[2]);
            people.tell();
            shared.match().frame();
            people.around(flight);
            mark(dt, reduced);
            props.clear();
            things.look(cam);
            things.frame(seconds, dt, hover, props, reduced);
            renderer.draw(ctx, new LobbyRenderer.Frame(sky(), cam, figures, props, fx, seconds, dt, flight.page(), flight.pageLight(), flight.brightness(), reduced));
            plates();
            words.clear();
            float in = flight.tags();
            for (var l : fx.labels()) collect(l.text(), l.x(), l.y(), l.z(), l.argb(), l.alpha() * in);
            if (hover != null) collect(things.word(hover), hover.x(), hover.y() + hover.h() + .3f, hover.z(), 0xFFFFFFFF, in);
            return true;
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            LOG.warn("The Lobby title screen cannot be drawn here", e);
            try { release(); } catch (RuntimeException ignored) { }       // whatever was not made yet
            return false;
        }
    }

    /**
     * Puts a scene that has finished loading on screen, and loads it again when the resource packs changed. One at a time:
     * whoever clicks through the places quickly gets the last one, and the ones in between are never started.
     */
    private void arrive(boolean reduced) {
        String want = shared.place(scene()), visit = shared.visit();
        boolean right = want.equals(shownKey) && visit.equals(shownVisit);
        shared.want(right ? want : null);
        if (open && changing == right) {
            changing = !changing;
            if (changing) flight.leave(); else flight.stay();
        }
        if (loading != null && loading.isDone() && !want.equals(loadingKey)) forget();
        if (loading == null) {
            Object now = LobbyRenderer.packs();
            if (!open || changing || now != null && now != packs) load(want);
        }
        if (loading == null || !want.equals(loadingKey)) return;
        if (!loading.isDone() || changing && !flight.left()) return;
        var next = loading.join();
        loading = null;
        if (next == null) throw new IllegalStateException("no lobby scene");
        boolean same = open && !changing;                    // only with other block pictures
        LobbyScene old = flight.scene();
        // a server's place is made anew then: everything on screen keeps the one it has, with you and its lamps as they are
        if (same && next.scene() != old && next.scene().key.equals(old.key) && next.scene().fires.size() == old.fires.size()) next = next.with(old);
        if (renderer == null) renderer = new LobbyRenderer();
        renderer.use(next);
        ground = next.ground();
        flight.ground(ground);
        people.ground(ground);
        if (LobbyPlaces.server(next.key())) SpawnStore.used(LobbyPlaces.id(next.key()));
        if (packs != null && packs != next.packs()) LobbySkins.packsChanged();
        packs = next.packs();
        shownKey = loadingKey;
        if (!same) shared.shown(shownKey, !visit.isEmpty());
        shared.track(next.scene(), ground);
        shownVisit = visit;
        if (same && next.scene() == old) return;
        LobbySounds.enter(next.scene());
        // the very first time the pages may already be there over the plain backdrop: they stay
        flight.enter(next.scene(), !open, !open && waited, reduced);
        people.enter(next.scene(), !reduced);
        float[] you = shared.guest() ? people.where() : null;
        if (you != null) flight.start(you[0], you[1], you[2]);
        things.enter(next.scene());
        shared.entered();
        fx.clear();
        open = true;
        waited = changing = false;
    }

    /** Nobody wants what is being loaded any more: its memory goes as soon as it is there. */
    private void forget() {
        if (loading != null) loading.thenAccept(l -> { if (l != null) l.free(); });
        loading = null;
    }

    /** The sky to show: the active one; with skies off (Vanilla) a clear day, the painted sky closest to Minecraft's own. */
    private static SkyPreset own() {
        var store = KrovexClientMod.skyPresetStore();
        SkyPreset p = store != null && store.enabled() ? store.active() : null;
        return p == null || p.isVanilla() ? CLEAR : p;
    }

    /** The host's while you see their place, else your own. */
    private SkyPreset sky() {
        SkyPreset theirs = shared.sky();
        return theirs == null ? own() : theirs;
    }

    /** It cannot be drawn on this PC (then the title uses the plain backdrop and hides the scene chooser). */
    public boolean broken() { return failed; }

    /** True when there is a place to look at, or there will be none on this PC. */
    public boolean ready() { return open || failed; }

    /** The camera moves there by itself. Behind a page nobody walks on: it would open what you were walking to over that page. */
    public void view(View v) {
        if (v != View.PLAY && v != flight.view()) people.halt();
        flight.view(v, Kx.reduced());
    }
    public View view() { return flight.view(); }

    /** Mouse wheel on the free part of the Play view: up (+) = closer, down (-) = further. */
    public void zoom(float amount) { if (flight.view() == View.PLAY) flight.zoom(-amount * .22f); }

    /** Moves the picture sideways by this part of half the window's width, softly (- = left): a drawer covers the right part. */
    public void aside(float part) { flight.aside(part); }

    // ------------------------------------------------------------------ mouse and keys

    /**
     * Before {@link #draw}, every frame: {@code free} = the mouse is not on any page part, {@code keys} = nobody types and no
     * question or menu is open, so W A S D, the arrows, Shift and Space move you.
     */
    public void input(boolean free, boolean keys) {
        this.free = free;
        this.keys = keys;
    }

    /**
     * The left button went down where no page part is (window pixels); {@code run} = a double click or Shift. Letting go without
     * moving is a click: a thing is used, else you walk to the ground there. Moving first looks around instead.
     */
    public void press(float x, float y, boolean run) {
        if (!open || flight.view() != View.PLAY) return;
        pressed = true;
        lifted = 0;
        dragged = false;
        this.run = run;
        pressX = lastX = x;
        pressY = lastY = y;
    }

    /** The left button came up. */
    public void letGo() {
        if (pressed && !dragged && open && cam != null) click(pointer(pressX, pressY, true));
        pressed = false;
    }

    private void click(Pointer p) {
        float[] at = ground.hit(p.ex(), p.ey(), p.ez(), p.dx(), p.dy(), p.dz(), 60);
        Thing t = things.at(p, at == null ? 60 : at[3] + .5f);
        if (t != null) {
            things.use(t);
            people.face(t.x(), t.z());
            return;
        }
        at = ground.walk(p.ex(), p.ey(), p.ez(), p.dx(), p.dy(), p.dz(), 60);
        if (at != null) people.walkTo(at[0], at[1], at[2], run, null);
    }

    /** A soft spot of light where you are walking to, gone when you are there. */
    private void mark(float dt, boolean reduced) {
        float[] to = people.goal();
        if (to != null && to != goal) {
            goal = to;
            marked = reduced ? .5f : 1;
        }
        marked = Math.max(0, marked - dt / (to == null ? .25f : 1.4f));
        if (goal != null && marked > 0) fx.light(goal[0], goal[1] + .06f, goal[2], .30f + .22f * marked, 0xFFF1D6, .34f * marked);
    }

    /** The thing under the mouse, or null (then no hand cursor). */
    public Thing hover() { return hover; }

    private void input(Pointer look, float x, float y, float dt) {
        boolean play = flight.view() == View.PLAY;
        // another screen got the end of the press (a moment later: with some mods the news of it comes late)
        if (pressed && (lifted = held() ? 0 : lifted + dt) > .25f) pressed = false;
        if (pressed && look.valid()) {
            if (!dragged && Math.hypot(x - pressX, y - pressY) > Math.max(5, height / 160f)) dragged = true;
            if (dragged) flight.orbit((x - lastX) * 200 / height, (y - lastY) * 200 / height);
            lastX = x;
            lastY = y;
        }
        hover = null;
        if (play && free && !pressed && look.valid()) {
            float[] at = ground.hit(look.ex(), look.ey(), look.ez(), look.dx(), look.dy(), look.dz(), 60);
            hover = things.at(look, at == null ? 60 : at[3] + .5f);
        }
        float forward = 0, side = 0;
        boolean fast = false, jump = false;
        if (play && keys) {
            forward = (down(GLFW.GLFW_KEY_W) || down(GLFW.GLFW_KEY_UP) ? 1 : 0) - (down(GLFW.GLFW_KEY_S) || down(GLFW.GLFW_KEY_DOWN) ? 1 : 0);
            side = (down(GLFW.GLFW_KEY_D) || down(GLFW.GLFW_KEY_RIGHT) ? 1 : 0) - (down(GLFW.GLFW_KEY_A) || down(GLFW.GLFW_KEY_LEFT) ? 1 : 0);
            fast = down(GLFW.GLFW_KEY_LEFT_SHIFT);
            jump = down(GLFW.GLFW_KEY_SPACE);
        }
        people.steer(forward, side, fast, jump, cam);
    }

    private static boolean held() { return GLFW.glfwGetMouseButton(MinecraftClient.getInstance().getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS; }
    private static boolean down(int key) { return InputUtil.isKeyPressed(MinecraftClient.getInstance().getWindow(), key); }

    /** Words to draw this frame. */
    public List<Word> words() { return words; }

    private void collect(String text, float x, float y, float z, int argb, float alpha) {
        float[] w = cam.project(x, y, z, width, height);
        if (w[2] > .3f && alpha > .01f) words.add(new Word(text, w[0], w[1], argb, alpha));
    }

    /** Race: your next ring in the picture: side (0 = in it, -1 / 1 = turn left / right), its top in WINDOW pixels x, y, how far you are from it; null = none. */
    public float[] nextRing() {
        var m = shared.match();
        if (cam == null || !m.plays(com.krovex.client.lobby.games.Match.Kind.RACE)) return null;
        var rings = m.track();
        int n = m.gate();
        if (n < 0 || n >= Math.min(rings.size(), m.gates())) return null;
        float[] g = rings.get(n), w = cam.project(g[0], g[1] + 2.4f, g[2], width, height), you = people.above(people.me());
        float far = you == null ? w[2] : (float) Math.hypot(you[0] - g[0], you[2] - g[2]);
        if (w[2] > .3f) return new float[] {w[0] < width * .04f ? -1 : w[0] > width * .96f ? 1 : 0, w[0], w[1], far};
        var d = cam.ray(width / 2f, height / 2f, width, height);
        return new float[] {d.x * (g[2] - cam.ez()) - d.z * (g[0] - cam.ex()) < 0 ? -1 : 1, 0, 0, far};
    }

    /** The saved scene key (KxPrefs.lobbyScene), and picking another one: dark, the camera flies in, you walk to your place. */
    public String scene() { return KxPrefs.get().lobbyScene; }

    public void scene(String key) {
        KxPrefs.get().lobbyScene = key;
        KxPrefs.get().save();                               // draw() notices
    }

    /** 1 = normal; goes to 0 and back while a scene opens: the pages fade with it. */
    public float shown() { return failed || !open ? 1 : flight.shown(); }

    /** Name plates to draw this frame, far ones first. */
    public List<Tag> tags() { return tags; }

    private void plates() {
        tags.clear();
        float in = flight.tags();
        for (Person p : people.list()) {
            float[] at = people.above(p.uuid());
            if (at == null) continue;
            float[] w = cam.project(at[0], at[1], at[2], width, height);
            boolean seen = w[2] > .3f && w[0] > 0 && w[0] < width && w[1] > 0 && w[1] < height;
            tags.add(new Tag(p, w[0], w[1], w[2], seen ? in : 0));
        }
        tags.sort(Comparator.comparingDouble(t -> -t.distance()));
    }

    private Pointer pointer(float x, float y, boolean valid) {
        if (!valid || cam == null) return new Pointer(0, 0, 0, 0, 0, 1, false);
        Vector3f d = cam.ray(x, y, width, height);
        return new Pointer(cam.ex(), cam.ey(), cam.ez(), d.x, d.y, d.z, true);
    }

    /** The person under this window pixel, or null: also when a block or a thing is in front of them. */
    public Person at(float x, float y) {
        if (failed || !open || cam == null || ground == null) return null;
        Pointer p = pointer(x, y, true);
        float[] block = ground.hit(p.ex(), p.ey(), p.ez(), p.dx(), p.dy(), p.dz(), 60);
        Person who = people.hit(p, block == null ? 60 : block[3] + .3f);
        if (who != null && things.aims(who)) return null;   // with a snowball in your hand you throw it at them
        return who == null || things.covers(p, people.met()) ? null : who;
    }

    /** Frees the big textures (a world was joined). */
    public void release() {
        people.release();
        shared.release();
        shownVisit = "";
        if (renderer != null) renderer.close();
        renderer = null;
        forget();
        LobbyMemory.drop();
        shownKey = null;
        flight.ground(null);                                // some MB of the place
        open = waited = changing = false;
        previous = 0;
        ground = null;
        hover = null;
        goal = null;
        marked = 0;
        pressed = false;
        fx.clear();
        tags.clear();
        words.clear();
    }
}
