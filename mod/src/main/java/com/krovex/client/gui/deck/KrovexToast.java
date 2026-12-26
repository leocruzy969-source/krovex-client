package com.krovex.client.gui.deck;

import com.krovex.client.features.FriendChat;
import com.krovex.client.gui.deck.DeckHits.Cursor;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.screens.KxPauseScreen;
import com.krovex.client.gui.kx.screens.KxSocialScreen;
import com.krovex.client.gui.kx.screens.KxTitleScreen;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.client.toast.Toast;
import net.minecraft.client.toast.ToastManager;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;
import org.slf4j.LoggerFactory;

/**
 * Every Krovex notification: a card with a picture of what it is about (a friend's face, the place that was saved, an icon) and two lines.
 * It waits in Minecraft's own queue of toasts. On a title screen and in the pause menu it stands top middle, left of the corner buttons, and a
 * click on news from a friend opens the talk ({@link KxSocialScreen#talk}); while playing and in other menus it slides in where Minecraft's
 * toasts do and takes no mouse. The card is painted on a worker ({@link ToastPicture}) and only queued when it is ready. When anything goes
 * wrong Minecraft's plain box shows the same words.
 */
public final class KrovexToast implements Toast {
    /** The small mark at a friend's face. */
    public enum Mark { ONLINE, CHAT, SERVER, PARTY, REQUEST, ACCEPTED }
    public record Who(String uuid, String name) {}

    /**
     * {@code talk} = whose talk a click opens on a title screen ("" = the friends list, null = no click). {@code there} = the second line where a
     * click works, {@code line} = anywhere else. {@code picture} = a png that is shown instead of the icon when it can be read.
     */
    record News(Object key, String talk, List<Who> who, Mark mark, String icon, boolean warning, Path picture, String title, String there, String line, Runnable plain) {}

    private static final float GAP = 12, LOBBY_BAR = 54;
    private static final long SHOW_MS = 5000, FRIEND_MS = 6000, HOVER_MS = 20_000, SKIN_WAIT_MS = 1500;
    public static final String I_WARN = "M12 4L21.500 20H2.500zM12 10v4.500M12 17.300h.01";

    /** All that are shown, wait in the queue or are being painted. Render thread, like everything here that does not say otherwise. */
    private static final Map<Object, KrovexToast> LIVE = new HashMap<>();
    /** The ones drawn in the last frame or so. */
    private static final List<KrovexToast> UP = new ArrayList<>();

    private News news;
    private List<Supplier<SkinTextures>> skins = List.of();
    private List<Object> skinIds = List.of();
    private long skinsAt;

    ToastPicture picture;
    ToastPicture.Spec painted;
    private ToastPicture.Spec asked;
    private News paintedNews;
    DeckGfx.Tex tex;
    /** {@code queued} = handed to Minecraft, {@code broken} = the plain box took over. */
    private boolean queued, gone, over, broken;
    /** Manager time now, and when the last news came: the same news again starts the wait again. */
    private long time, from;
    float in;
    int slot;
    private float hover, top = Float.NaN;
    private int places;
    /** In window pixels. */
    private float[] box = new float[4];
    private long drawnAt;

    KrovexToast(News news) { this.news = news; }

    // ------------------------------------------------------------------ what can be told (any thread)

    /** News from friends; one key per friend, so the newest replaces what the card said before. */
    public static void friends(List<Who> who, Mark mark, String title, String there, String line) {
        String talk = who.size() == 1 ? who.get(0).uuid : "";
        show(new News("friend:" + talk, talk, List.copyOf(who.size() > 3 ? who.subList(0, 3) : who), mark, LobbyKit.I_PEOPLE, false, null, title, there, line, null));
    }

    /** Somebody wants to be your friend: a click opens the friends list, where the request is answered. */
    public static void request(List<Who> who, String title, String there, String line) {
        show(new News("request:" + (who.size() == 1 ? who.get(0).uuid : ""), "", List.copyOf(who.size() > 3 ? who.subList(0, 3) : who), Mark.REQUEST, LobbyKit.I_PEOPLE, false, null, title, there, line, null));
    }

    /** Something about a server's place in the Lobby, with its card picture. */
    public static void place(String key, Path picture, String title, String line) { show(new News("place:" + key, null, List.of(), null, LobbyKit.I_WORLD, false, picture, title, line, line, null)); }

    /** From Krovex itself (its K). */
    public static void krovex(String title, String line) { show(new News("krovex", null, List.of(), null, null, false, null, title, line, line, null)); }

    public static void config(String title, String line) { show(new News("config", null, List.of(), null, LobbyKit.I_SLIDERS, false, null, title, line, line, null)); }

    /** Something did not work. {@code plain} = Minecraft's own box for it, null = the usual one with the same words. */
    public static void warn(String key, String title, String line, Runnable plain) { show(new News("warn:" + key, null, List.of(), null, I_WARN, true, null, title, line, line, plain)); }

    private static boolean warm;

    /**
     * Loads what a card needs (fonts, theme, classes: some 100 ms the first time) while a title screen opens, so the first card of a session costs
     * nothing in the middle of a fight. Render thread.
     */
    public static void warm() {
        if (warm) return;
        warm = true;
        try {
            DeckTheme.refresh();
            var c = LobbyKit.toastColours();
            var a = art(new News("warm", null, List.of(), null, null, false, null, "K", "K", "K", null), List.of());
            WORK.execute(() -> {
                try { ToastPicture.paint(new ToastPicture.Spec(true, 1, 400, false), c, a, "Krovex", "Krovex"); }
                catch (Throwable e) { LoggerFactory.getLogger("krovex-client").warn("Krovex: notification cards could not be prepared", e); }
            });
        } catch (RuntimeException | LinkageError e) {
            LoggerFactory.getLogger("krovex-client").warn("Krovex: notification cards could not be prepared", e);
        }
    }

    private static void show(News n) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!mc.isOnThread()) { mc.execute(() -> show(n)); return; }
        try {
            LIVE.values().removeIf(t -> {
                KrovexToast q = t.gone || !t.queued ? null : mc.getToastManager().getToast(KrovexToast.class, t.news.key);
                // Minecraft may have emptied its queue; an older card with this key that is still sliding out hides ours from getToast
                boolean lost = t.gone || t.queued && q != t && (q == null || !q.gone);
                if (lost && !t.gone) { t.gone = true; t.free(); }
                return lost;
            });
            KrovexToast up = LIVE.get(n.key);
            if (up == null) LIVE.put(n.key, up = new KrovexToast(n));
            up.news = n;
            up.meet(mc);
        } catch (RuntimeException | LinkageError e) {
            KrovexToast t = LIVE.remove(n.key);
            if (t != null) t.gone = true;
            plain(n, e);
        }
    }

    private static void plain(News n, Throwable why) {
        LoggerFactory.getLogger("krovex-client").warn("Krovex: a notification is shown in Minecraft's own box", why);
        if (n.plain != null) { n.plain.run(); return; }
        SystemToast.show(MinecraftClient.getInstance().getToastManager(), SystemToast.Type.PERIODIC_NOTIFICATION, Text.literal(n.title), Text.literal(n.line));
    }

    // ------------------------------------------------------------------ faces

    /** Waits a moment for the skins that are not known yet, then paints. */
    private void meet(MinecraftClient mc) {
        List<Supplier<SkinTextures>> l = new ArrayList<>();
        List<CompletableFuture<?>> wait = new ArrayList<>();
        for (Who w : news.who) {
            UUID id = LobbyNotes.uuid(w.uuid);
            if (id == null) { l.add(() -> null); continue; }
            var cache = mc.getPlayerSkinCache();
            var profile = ProfileComponent.ofDynamic(id);
            var skin = cache.getSupplier(profile);
            l.add(() -> {
                var here = mc.getNetworkHandler() == null ? null : mc.getNetworkHandler().getPlayerListEntry(id);        // on the same server: the skin it shows
                return here != null ? here.getSkinTextures() : skin.get().getTextures();
            });
            if (mc.getNetworkHandler() == null || mc.getNetworkHandler().getPlayerListEntry(id) == null) wait.add(cache.getFuture(profile).copy());
        }
        skins = l;
        News n = news;
        CompletableFuture<Void> all = CompletableFuture.allOf(wait.toArray(new CompletableFuture<?>[0]));
        if (all.isDone()) { paint(mc); return; }
        all.completeOnTimeout(null, SKIN_WAIT_MS, TimeUnit.MILLISECONDS).whenComplete((v, e) -> mc.execute(() -> {
            if (news == n && !gone) paint(mc);
        }));
    }

    private List<Object> skinIds() {
        List<Object> l = new ArrayList<>(skins.size());
        for (Supplier<SkinTextures> s : skins) {
            SkinTextures t = s.get();
            l.add(t == null || t.body() == null ? "" : t.body().texturePath());
        }
        return l;
    }

    // ------------------------------------------------------------------ painting

    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "Krovex cards");
        t.setDaemon(true);
        return t;
    });
    static { WORK.allowCoreThreadTimeOut(true); }

    private void paint(MinecraftClient mc) {
        try {
            paint(mc, spec(mc));
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    private void paint(MinecraftClient mc, ToastPicture.Spec sp) {
        asked = sp;
        skinIds = skinIds();
        News n = news;
        DeckTheme.refresh();
        ToastPicture.Colours c = LobbyKit.toastColours();
        ToastPicture.Art art = art(n, skins);
        boolean there = !sp.game() && n.talk != null;
        WORK.execute(() -> {
            try {
                ToastPicture p = ToastPicture.paint(sp, c, n.picture == null ? art : pictured(art, n.picture), n.title, there ? n.there : n.line);
                mc.execute(() -> ready(n, sp, p));
            } catch (Throwable e) {                                   // also a broken font or no memory: only a note is lost, never the game
                mc.execute(() -> { if (news == n) fail(e); });
            }
        });
    }

    static ToastPicture.Art art(News n, List<Supplier<SkinTextures>> skins) {
        List<int[]> faces = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < n.who.size(); i++) { faces.add(DeckHeads.pixels(skins.get(i).get())); names.add(n.who.get(i).name); }
        boolean logo = n.icon == null;
        if (logo) DeckMenuScreen.kLogo(1, 1);                         // so that class is not loaded by the worker
        String mark = n.mark == null ? null : switch (n.mark) { case ONLINE -> null; case CHAT -> LobbyKit.I_CHAT; case SERVER -> LobbyKit.I_GLOBE; case PARTY -> LobbyKit.I_CROWN; case REQUEST -> LobbyKit.I_PLUS; case ACCEPTED -> LobbyKit.I_CHECK; };
        return new ToastPicture.Art(faces, names, n.mark == Mark.ONLINE ? LobbyKit.GREEN : 0, mark, n.icon, n.warning, logo, null);
    }

    private static ToastPicture.Art pictured(ToastPicture.Art a, Path file) {
        BufferedImage img = null;
        try (var in = Files.newInputStream(file)) {
            img = javax.imageio.ImageIO.read(in);
        } catch (java.io.IOException | RuntimeException e) {
            // no picture: the icon
        }
        return new ToastPicture.Art(a.faces(), a.names(), a.dot(), a.mark(), a.icon(), a.warning(), a.logo(), img);
    }

    private void ready(News n, ToastPicture.Spec sp, ToastPicture p) {
        if (n != news || gone) return;                                // newer news is being painted
        free();
        picture = p;
        painted = sp;
        if (n != paintedNews) from = time;
        paintedNews = n;
        if (queued) return;
        queued = true;
        try {
            MinecraftClient.getInstance().getToastManager().add(this);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    private void fail(Throwable e) {
        if (broken) return;
        broken = gone = true;
        free();
        LIVE.remove(news.key, this);
        plain(news, e);
    }

    private void free() {
        DeckGfx.drop(tex);
        tex = null;
    }

    // ------------------------------------------------------------------ where and how big

    /** The screens where a click on it does something: every title and pause menu, and Social over one. */
    public static boolean on(Screen s) {
        return s instanceof KxTitleScreen || s instanceof KxSocialScreen || s != null && s.getClass() == TitleScreen.class || KxPauseScreen.pauseMenu(s);
    }

    private ToastPicture.Spec spec(MinecraftClient mc) {
        var win = mc.getWindow();
        boolean game = !on(mc.currentScreen);
        float corner = game || DeckSocial.openOver(mc.currentScreen) ? Float.NaN : TitleStyle.cornerLeft();
        return spec(win.getFramebufferWidth(), win.getFramebufferHeight(), win.getScaleFactor(), game, corner, news.talk != null, places);
    }

    /** {@code corner} = where the corner buttons begin on a title (NaN = they are covered), {@code places} = toast places it got (0 = not yet). */
    static ToastPicture.Spec spec(int w, int h, int gui, boolean game, float corner, boolean click, int places) {
        w = Math.max(1, w);
        h = Math.max(1, h);
        if (game) {
            // like a toast at GUI scale 2, and never smaller
            float u = Math.max(Math.max(1, gui / 2f), h / 1600f);
            if (places > 0) u = Math.min(u, places * 32 * gui / 64f);  // the GUI scale was changed meanwhile
            return new ToastPicture.Spec(true, u, Math.max(210, Math.min(400, Math.min(w * .6f, w - 16) / u)), false);
        }
        float u = Math.max(1, Math.min(w / 1280f, h / 800f)), room = Float.isNaN(corner) ? 390 : corner / u - 2 * GAP;
        return new ToastPicture.Spec(false, u, Math.round(Math.clamp(room, 200, 390)), click);
    }

    /** GUI pixels of a card's place in Minecraft's column: 64 card units. There are 5 places of 32, and one that needs more would never come up. */
    static int guiHeight(float unit, int gui) { return Math.clamp((int) Math.ceil(64 * unit / gui - .01f), 1, 160); }

    /** Its place on the right side; {@code in} = how much of it is there (0..1). */
    static float[] gamePlace(ToastPicture p, float unit, int windowW, int gui, int slot, float in) {
        return new float[] {windowW - (p.cw + 6 * unit) * in, slot * 32 * gui + 5 * unit, p.cw, p.ch};
    }

    // ------------------------------------------------------------------ the mouse

    /** The left button went down on a title: true = it was on news from a friend, and nothing below may get it. */
    public static boolean click() {
        if (Kx.confirmOpen()) return false;
        old();
        for (KrovexToast t : UP) {
            if (t.news.talk == null || t.painted.game() || !t.under()) continue;
            t.gone = true;
            Kx.blip();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.send(() -> KxSocialScreen.talk(t.news.talk.isEmpty() ? null : LobbyNotes.uuid(t.news.talk)));
            return true;
        }
        return false;
    }

    /** Forgets the ones that are no longer drawn. */
    private static void old() {
        long now = System.nanoTime();
        UP.removeIf(t -> t.gone || now - t.drawnAt > 200_000_000L);
    }

    private boolean under() {
        float x = DeckGfx.physX(DeckGfx.mouseX()), y = DeckGfx.physY(DeckGfx.mouseY());
        return x >= box[0] && y >= box[1] && x < box[0] + box[2] && y < box[1] + box[3];
    }

    // ------------------------------------------------------------------ Minecraft's toast queue

    @Override public Object getType() { return news.key; }

    @Override
    public Visibility getVisibility() {
        double wait = MinecraftClient.getInstance().getToastManager().getNotificationDisplayTimeMultiplier();
        return gone || time - from > (over ? HOVER_MS : (news.talk != null ? FRIEND_MS : SHOW_MS) * wait) ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public void update(ToastManager manager, long time) {
        this.time = time;
        if (time < from) from = time;                                 // newer news brought it back while it slid out: Minecraft counts from 0 again
        if ((news.mark == Mark.CHAT || news.mark == Mark.SERVER) && FriendChat.isViewing(news.talk)) gone = true;       // that talk shows it (it says nothing about parties)
        if (news.mark == Mark.REQUEST && news.who.size() == 1 && !LobbyNotes.waits(news.who.get(0).uuid)) gone = true;           // it was just answered
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options.hudHidden && on(mc.currentScreen)) from = time;                // Spotlight hides the HUD, and cards with it: it waits until it can be seen
        if (System.nanoTime() - drawnAt > 300_000_000L) over = false;                 // not drawn (F1): a mouse that was on it does not hold it
    }

    @Override
    public void onFinishedRendering() {
        free();
        UP.remove(this);
        if (!gone && news != paintedNews) {                           // newer news is being painted: it comes up with that
            queued = false;
            time = from = drawnAt = 0;
            places = 0;
            return;
        }
        gone = true;
        LIVE.remove(news.key, this);
    }

    /** The place in Minecraft's column is always the one it has while playing; on a title the cards stack by their real height. */
    @Override
    public int getHeight() {
        var win = MinecraftClient.getInstance().getWindow();
        float u = spec(win.getFramebufferWidth(), win.getFramebufferHeight(), win.getScaleFactor(), true, 0, false, places).unit();
        return guiHeight(u, win.getScaleFactor());
    }

    @Override
    public int getRequiredSpaceCount() {
        if (places == 0) places = (getHeight() + 31) / 32;
        return places;
    }

    @Override
    public int getWidth() {
        return picture == null || !painted.game() ? 160 : (int) Math.ceil((picture.cw + 6 * painted.unit()) / MinecraftClient.getInstance().getWindow().getScaleFactor());
    }

    @Override public float getXPos(int scaledWindowWidth, float visible) { in = visible; return scaledWindowWidth - getWidth() * visible; }
    @Override public float getYPos(int topIndex) { slot = topIndex; return topIndex * 32; }

    @Override
    public void draw(DrawContext context, TextRenderer font, long startTime) {
        if (broken || picture == null) return;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            long now = System.nanoTime();
            float dt = drawnAt == 0 ? 0 : Math.min(.1f, (now - drawnAt) / 1e9f);
            ToastPicture.Spec want = spec(mc);
            boolean stale = painted.game() != want.game() || painted.unit() != want.unit() || painted.arrow() != want.arrow()
                    || painted.maxW() != want.maxW() && Math.min(painted.maxW(), picture.natural) != Math.min(want.maxW(), picture.natural);
            if (now - skinsAt > 250_000_000L) { skinsAt = now; stale |= !news.who.isEmpty() && !skinIds.equals(skinIds()) && news == paintedNews; }
            if (!gone && stale && (!want.equals(asked) || painted.equals(want))) paint(mc, want);
            if (tex == null) tex = DeckGfx.keep(picture.w, picture.h, picture.rgba);
            float extra = DeckGfx.frameExtraLeft();
            DeckGfx.setFrameExtraLeft(0);
            DeckGfx.begin(context, mc.mouse.getScaledX(mc.getWindow()), mc.mouse.getScaledY(mc.getWindow()));
            try {
                int w = DeckGfx.physW(), g = mc.getWindow().getScaleFactor();
                if (painted.game()) { over = false; game(w, g); }
                else {
                    boolean live = news.talk != null && on(mc.currentScreen) && !Kx.confirmOpen();
                    over = live && in > .6f && under();
                    float mid = Float.NaN, corner = TitleStyle.cornerLeft();
                    if (DeckSocial.openOver(mc.currentScreen)) mid = DeckGfx.physX((LobbyKit.frame(0).l() + LobbyKit.frame(0).drawer().x()) / 2);
                    title(mid, corner, DeckSocial.lobby(mc.currentScreen) ? LOBBY_BAR * DeckGfx.s() : 0, live, dt);
                    if (over) DeckHits.setCursor(Cursor.HAND);
                }
            } finally {
                DeckGfx.end();
                DeckGfx.setFrameExtraLeft(extra);                      // clicks before the next frame are looked up in the frame of the screen below
                DeckGfx.computeFrame(DeckGfx.physW(), DeckGfx.physH());
            }
            drawnAt = now;
            old();
            if (!UP.contains(this)) UP.add(this);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    /** On the right, one of Minecraft's places. */
    void game(int windowW, int gui) {
        box = gamePlace(picture, painted.unit(), windowW, gui, slot, DeckAnim.reduced() ? 1 : in);
        card(box[0], box[1], DeckAnim.reduced() ? in : 1);
    }

    /** Top middle. {@code mid} = the middle of what an open drawer leaves free (NaN = none), {@code corner} = where the corner buttons begin, {@code down} = room for the Lobby's bar. */
    void title(float mid, float corner, float down, boolean live, float dt) {
        float u = painted.unit(), gap = GAP * u, w = picture.cw, h = picture.ch, show = DeckAnim.reduced() ? 1 : in;
        float x = Float.isNaN(mid) ? Math.max(gap, Math.min((DeckGfx.physW() - w) / 2, corner - gap - w)) : mid - w / 2;
        float to = gap + down;
        for (KrovexToast t : UP) if (t != this && t.slot < slot && !t.gone && !t.painted.game()) to += t.box[3] + 8 * u;
        top = Float.isNaN(top) || DeckAnim.reduced() ? to : top + (to - top) * Math.min(1, dt * 12);
        hover = Math.clamp(hover + (over ? dt : -dt) / .15f, 0, 1);
        box = new float[] {x, top, w, h};
        float y = top - (1 - show) * (h + gap), a = Math.clamp(in * 1.4f, 0, 1);
        card(x, y, a);
        if (!painted.arrow()) return;
        // in the engine's units: only the moving parts are drawn by it
        float s = DeckGfx.s(), k = u / s, dx = (x - DeckGfx.physX(0)) / s, dy = (y - DeckGfx.physY(0)) / s, dw = w / s, dh = h / s;
        DeckGfx.pushAlpha(a);
        if (hover > 0) DeckGfx.box(dx, dy, dw, dh, 18 * k, DeckControls.solid(LobbyKit.white(.07 * hover)), 0, 0);
        if (live) DeckGfx.icon(LobbyKit.I_NEXT, dx + dw - (32 - 2 * hover) * k, dy + dh / 2 - 8 * k, 16 * k, 2, DeckTheme.lerp(LobbyKit.MUTED, LobbyKit.WHITE, hover));
        DeckGfx.popAlpha();
    }

    private void card(float x, float y, float opacity) { DeckGfx.picture(tex, Math.round(x) - picture.pad, Math.round(y) - picture.pad, opacity); }
}
