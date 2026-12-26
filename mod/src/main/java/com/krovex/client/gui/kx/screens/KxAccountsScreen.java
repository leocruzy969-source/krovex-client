package com.krovex.client.gui.kx.screens;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.account.Account;
import com.krovex.client.account.AccountException;
import com.krovex.client.account.Accounts;
import com.krovex.client.features.CapeSync;
import com.krovex.client.features.DiscordPresence;
import com.krovex.client.gui.deck.DeckAccounts;
import com.krovex.client.gui.deck.DeckAccounts.Tone;
import com.krovex.client.gui.deck.DeckFigure;
import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckLine;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxAccountSwitch;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.pause.PauseModel;
import com.krovex.client.lobby.MenuFigure;
import com.krovex.client.lobby.MenuFigureSkins;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * The in-game account window (opened from the player card on the Krovex title screens). Lists the player's Krovex
 * accounts (the same list as in the Krovex launcher) and the one the game was started with, switches between them
 * without restarting the game, and adds new ones: with a Microsoft sign-in, or an offline one for players who have a
 * Microsoft account here. Also shows what is connected (Discord, Krovex). Switching only works in the menus, never in a
 * world. {@link DeckAccounts} draws it.
 */
public final class KxAccountsScreen extends Screen {
    private static final long LOOK_AGAIN_NS = 2_000_000_000L;          // the launcher can change the list too
    /** The second press of a double click must not hit what the first one brought up. */
    private static final long QUICK_NS = 400_000_000L;
    private static long closedAt = System.nanoTime() - QUICK_NS;

    /** Read off the render thread: the accounts, and the ids of those that have to sign in again. */
    private record Loaded(List<Account> accounts, Set<String> signedOut) {}

    private final Screen parent;
    private final Accounts store = KxAccountSwitch.accounts();
    private final DeckAccounts window = new DeckAccounts();
    // drawn by Krovex itself: the game's entity renderer needs no world here, but not every mod that hooks it knows that
    private final MenuFigure player = new MenuFigure(Util.getMainWorkerExecutor(), Util.getIoWorkerExecutor());
    private final MenuFigureSkins clothes = new MenuFigureSkins(player);
    private final DeckFigure picture = new DeckFigure();
    private boolean dragging;                                          // the player is being turned with the mouse
    private float dragX;
    private final long openedAt = System.nanoTime();
    private volatile Loaded loaded;
    private volatile String loadError;
    private volatile boolean loading;
    private volatile long loadedAt;
    private DeckAccounts.View view;                                    // what is on screen now
    private Accounts.Step lastStep;
    private String signInFor;                                          // the account whose "Sign in again" was pressed; null = the add row
    private Account asking, removing;                                  // the open question
    private long askedAt;
    private String troubleWith, trouble;                               // the account that could not be removed, and why
    private DeckLine typing;                                           // the name of a new offline account
    private String typingError;
    private static final Map<UUID, CompletableFuture<Optional<SkinTextures>>> SKINS = new ConcurrentHashMap<>();

    public KxAccountsScreen(Screen parent) {
        super(Text.literal("Accounts"));
        this.parent = parent;
        SKINS.values().removeIf(f -> f.isCompletedExceptionally() || f.isDone() && f.join().isEmpty());   // no internet last time: ask again
        store.clearStatus();
        PauseModel.showBack();                                         // only seen when the player cannot be drawn here
        player.face(MenuFigureSkins.backFirst() ? 205 : 25);
        load();
    }

    // ------------------------------------------------------------------ what a click does

    private void load() {
        if (loading) return;
        loading = true;
        CompletableFuture.runAsync(() -> {
            try {
                List<Account> list = KxAccountSwitch.list();
                loaded = new Loaded(list, list.stream().filter(KxAccountSwitch::signedOut).map(Account::id).collect(Collectors.toSet()));
                loadError = null;
            } catch (AccountException e) {
                loadError = e.getMessage();
            } finally {
                loadedAt = System.nanoTime();
                loading = false;
            }
        }, Util.getIoWorkerExecutor());
    }

    /** Something new starts: what was said about the last thing goes away. */
    private void fresh() {
        troubleWith = trouble = typingError = null;
        typing = null;
        if (!store.status().running()) signInFor = null;               // a running sign-in keeps its row
        store.clearStatus();
        KxAccountSwitch.clearError();
    }

    private void signIn(String account) {
        fresh();
        signInFor = account;
        store.add(url -> Util.getOperatingSystem().open(url));
    }

    private void switchTo(Account a) {
        if (KxAccountSwitch.busy()) return;
        fresh();
        KxAccountSwitch.switchTo(a, this::load);
    }

    private void remove(Account a) {
        if (a.id().equals(signInFor)) store.cancel();                  // its sign-in would bring it back
        fresh();
        work(() -> store.remove(a), error -> {
            if (error == null) Kx.toast("Removed " + a.name() + ".");
            else { troubleWith = a.id(); trouble = error; }
        });
    }

    private void addOffline() {
        if (typing == null) return;                                    // it was added a moment ago
        String name = typing.text().strip();
        work(() -> store.addOffline(name), error -> {
            if (error == null) typing = null;
            typingError = error;
        });
    }

    private interface Work { void run() throws AccountException; }

    /** Runs off the render thread, then {@code after} on it (null = it worked), and reads the list again. */
    private void work(Work work, java.util.function.Consumer<String> after) {
        CompletableFuture.supplyAsync(() -> {
            try { work.run(); return Optional.<String>empty(); }
            catch (AccountException e) { return Optional.of(e.getMessage()); }
        }, Util.getIoWorkerExecutor()).thenAcceptAsync(error -> { after.accept(error.orElse(null)); load(); }, MinecraftClient.getInstance());
    }

    private void ask(Account to, Account away) {
        asking = to;
        removing = away;
        askedAt = System.nanoTime();
    }

    // ------------------------------------------------------------------ what is shown

    private DeckAccounts.View view() {
        var mc = MinecraftClient.getInstance();
        Accounts.Status signIn = store.status();
        Loaded now = loaded;
        List<Account> list = now == null ? List.of() : now.accounts();
        boolean inWorld = KxAccountSwitch.inGame(), running = signIn.running(), failed = signIn.step() == Accounts.Step.FAILED;
        boolean busy = KxAccountSwitch.busy(), idle = !busy && !inWorld;
        // kept outside this screen: the window may be closed and opened again while a switch runs
        String target = KxAccountSwitch.target(), why = KxAccountSwitch.signInAgain() ? null : KxAccountSwitch.lastError();
        var v = new DeckAccounts.View();
        v.close = act(this::close);
        if (inWorld) v.notice = "Leave the world to switch accounts.";
        else if (now == null) v.notice = loadError != null ? loadError : "Loading\u2026";
        v.noticeBad = !inWorld && now == null && loadError != null;
        v.turning = dragging || PauseModel.turning();
        v.locked = busy;
        v.signInBusy = busy || running;

        for (Account a : list) {
            boolean active = KxAccountSwitch.playing(a), out = !active && now.signedOut().contains(a.id());
            boolean here = a.id().equals(signInFor), bad = true;
            String line;
            if (here && running) { line = signIn.text(); bad = false; }
            else if (here && failed) line = signIn.text();
            else if (a.id().equals(troubleWith)) line = trouble;
            else if (why != null && a.id().equals(target)) line = why;
            else if (out) line = "Signed out. Sign in again to play online.";
            else { line = busy && a.id().equals(target) ? "Switching\u2026" : active ? playing() : kind(a); bad = false; }
            v.rows.add(new DeckAccounts.Row(a.id(), a.name(), skin(a), line, bad ? Tone.BAD : Tone.PLAIN, active, out, here && running,
                    idle && !active && !out ? act(() -> ask(a, null)) : null,
                    out && store.canSignIn() && !inWorld ? act(() -> { if (idle && !running) signIn(a.id()); }) : null,
                    KxAccountSwitch.fromLauncher(a) || inWorld ? null : act(() -> { if (idle) ask(null, a); })));
        }

        boolean add = signInFor == null || list.stream().noneMatch(a -> a.id().equals(signInFor));
        v.signingIn = add && running;
        v.add = idle && !running && store.canSignIn() ? act(() -> signIn(null)) : null;
        v.cancel = act(store::cancel);
        if (signIn.url() != null) v.copyLink = act(() -> {                     // the browser did not open? paste it in one
            mc.keyboard.setClipboard(signIn.url());
            Kx.toast("Link copied. Open it in your browser.");
        });
        if (!store.canSignIn()) v.addLine = "Not available in this build";
        else if (add && signIn.step() != Accounts.Step.IDLE) v.addLine = signIn.text();
        v.addTone = !add ? Tone.PLAIN : failed ? Tone.BAD : signIn.step() == Accounts.Step.DONE ? Tone.GOOD : Tone.PLAIN;

        // an offline account is an extra for players who own the game: a Microsoft account has to be here first
        boolean owner = list.stream().anyMatch(a -> !a.offline());
        v.offline = idle && owner ? act(() -> { fresh(); typing = new DeckLine(16); }) : null;
        v.typing = typing;
        v.offlineAdd = act(this::addOffline);
        v.offlineCancel = act(() -> { typing = null; typingError = null; });
        v.offlineBad = typingError != null;
        if (typing != null) v.offlineLine = typingError != null ? typingError : "For offline servers and LAN worlds. 3 to 16 letters, numbers or _.";
        else if (now != null && !owner) v.offlineLine = "Add a Microsoft account first";

        connected(v);
        shown(v, list);
        if (asking != null) {
            Account a = asking;
            v.question = new DeckAccounts.Question(skin(a), "Are you sure you'd like to switch to " + a.name() + "?", null,
                    "Don't allow", "Allow", false, act(() -> ask(null, null)), act(() -> { if (asking == a) { ask(null, null); switchTo(a); } }), askedAt);
        } else if (removing != null) {
            Account a = removing;
            v.question = new DeckAccounts.Question(skin(a), "Remove " + a.name() + "?",
                    (a.offline() ? "It also leaves" : "This also signs " + a.name() + " out of") + " the Krovex launcher. You can add the account again any time.",
                    "Cancel", "Remove", true, act(() -> ask(null, null)), act(() -> { if (removing == a) { ask(null, null); remove(a); } }), askedAt);
        }
        return v;
    }

    private static void connected(DeckAccounts.View v) {
        DiscordPresence.Link link = DiscordPresence.link();
        v.discordOn = link == DiscordPresence.Link.SHOWN || link == DiscordPresence.Link.WAITING;
        boolean on = v.discordOn;
        v.discord = link == DiscordPresence.Link.UNAVAILABLE || link == DiscordPresence.Link.OFF_IN_LAUNCHER ? null : act(() -> {
            var modules = KrovexClientMod.moduleStateStore();
            modules.stateFor(DiscordPresence.ID).setEnabled(!on);
            modules.save();
        });
        v.discordLine = switch (link) {
            case SHOWN -> "Shows what you play on your profile";
            case WAITING -> "Shows what you play while the Discord app is open";
            case OFF -> "Off";
            case OFF_IN_LAUNCHER -> "Turned off in the Krovex launcher's settings";
            case UNAVAILABLE -> "Only on Windows";
        };
        if (CapeSync.inUse()) {
            CapeSync.wakeSignIn();
            v.krovexLine = CapeSync.connectionLabel();
            v.krovexDetail = CapeSync.connectionDetail();
            v.krovexDot = switch (CapeSync.connection()) {
                case CONNECTED -> 0xFF4ADE80;
                case CONNECTING -> 0xFFFBBF24;
                case NOT_CONNECTED -> 0xFFF87171;
                default -> 0xFF9CA3AF;
            };
        } else {                                                       // nobody is signed in just because this window opened
            v.krovexLine = "Not in use";
            v.krovexDetail = "Connects by itself when you wear a cosmetic, use Player Animations or turn on Friends.";
            v.krovexDot = 0xFF9CA3AF;
        }
        v.joinDiscord = act(() -> Util.getOperatingSystem().open(URI.create(KxCrashScreen.DISCORD)));
    }

    private SkinTextures figure;                                       // null = the account you play with

    /** The player on the left: the account the mouse (or the question) is on, else the one you play with. */
    private void shown(DeckAccounts.View v, List<Account> list) {
        figure = null;
        v.name = KxAccount.name();
        v.line = playing();
        String want = asking != null ? asking.id() : removing != null ? removing.id() : window.pointed();
        for (Account a : list) {
            if (!a.id().equals(want) || KxAccountSwitch.playing(a)) continue;
            figure = skin(a);
            if (figure == null) figure = DefaultSkinHelper.getSkinTextures(a.playerId());      // until the real one is here
            v.name = a.name();
            v.line = kind(a);
        }
    }

    private static String playing() { return KxAccount.online() ? "Playing now" : "Playing now, offline"; }

    private static String kind(Account a) {
        return a.offline() ? "Offline account" : KxAccountSwitch.fromLauncher(a) ? "From your launcher" : "Microsoft account";
    }

    /** The account's skin and cape; null until Mojang answered (or when it has none to give). */
    private static SkinTextures skin(Account a) {
        if (KxAccountSwitch.playing(a)) return KxAccount.skin();
        if (a.offline()) return DefaultSkinHelper.getSkinTextures(new GameProfile(a.playerId(), a.name()));
        var f = SKINS.computeIfAbsent(a.playerId(), id -> {
            var mc = MinecraftClient.getInstance();
            return CompletableFuture.supplyAsync(() -> mc.getApiServices().sessionService().fetchProfile(id, false), Util.getDownloadWorkerExecutor())
                    .thenCompose(r -> r == null ? CompletableFuture.completedFuture(Optional.empty()) : mc.getSkinProvider().fetchSkinTextures(r.profile()));
        });
        return f.isDone() && !f.isCompletedExceptionally() ? f.join().orElse(null) : null;
    }

    /** The click with its sound. */
    private static Runnable act(Runnable r) { return () -> { Kx.blip(); r.run(); }; }

    // ------------------------------------------------------------------ frame

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        Accounts.Step step = store.status().step();
        if (step != lastStep) {
            lastStep = step;
            if (step == Accounts.Step.DONE) { signInFor = null; loadedAt = 0; }
        }
        if (loadedAt == 0 || System.nanoTime() - loadedAt > LOOK_AGAIN_NS) load();
        view = view();
        boolean covered = view.question != null;
        if (covered) Kx.modalComing();
        KxHost.background(.45f);
        if (!KxPrefs.get().reduceBlur) {                               // soft, or it would fight with the words on the glass
            Kx.c.createNewRootLayer();                                 // only finished layers are blurred
            try { applyBlur(Kx.c); } catch (IllegalStateException e) { }   // a frame can be blurred once: another mod already did
        }

        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float g = Math.max(1e-3f, Kx.guiScale()), u = Math.max(1e-4f, Kx.u);
        double mx = Kx.mx * Kx.u / g, my = Kx.my * Kx.u / g;
        DeckGfx.begin(Kx.c, mx, my);
        try {
            DeckHits.begin();
            window.back(view, (System.nanoTime() - openedAt) / 1e9f);
        } finally {
            DeckGfx.end();
        }
        float[] f = window.figure();
        if (player.broken()) {
            float x = f[3] / u, y = f[4] / u, w = f[5] / u, h = f[6] / u;
            PauseModel.drawFigure(figure, f[0] / u, f[1] / u - 1.8f * f[2] / u, f[2] / u, x, y, w, h, x, y, w, h, !covered, 1.05f);   // past the feet: no fade
        } else player(f, u, !covered);
        var tip = window.tip();
        if (tip != null) Kx.tip(tip.text(), tip.x() / u, tip.y() / u, false);
        DeckGfx.begin(Kx.c, mx, my);
        try {
            window.front(view);
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    private static final String PLAYER = "kx-accounts-player";

    /** The player in {@code f} (see DeckAccounts.figure): turns by itself, or with the mouse that drags it. */
    private void player(float[] f, float u, boolean free) {
        if (free) Kx.clicked(PLAYER, f[3] / u, f[4] / u, f[5] / u, f[6] / u);
        boolean held = free && Kx.dragging(PLAYER);
        player.turn(held, held && dragging ? (Kx.mx - dragX) * .6f : 0, KxPrefs.get().reduceAnimations);
        dragging = held;
        dragX = Kx.mx;
        clothes.show(figure, f[2]);
        picture.draw(Kx.c, player, f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7]);
    }

    /** Makes a player card clickable: a light hover, "Switch account" under the mouse, a click opens this screen. */
    public static void card(Screen screen, float x, float y, float w, float h) {
        boolean over = Kx.hover("kx-account-card", x, y, w, h);
        float f = Kx.fade("kx-account-card#h", over, .15f);
        if (f > 0) {
            Kx.rect(x, y, w, h, 20, ((int) (0x1A * f) << 24) | 0xFFFFFF);
            if (f > .5f) Kx.chip("Click to switch account", x + w - Kx.chipW("Click to switch account", 11), y + h + 8);
        }
        if (Kx.area("kx-account-card", x, y, w, h) && System.nanoTime() - closedAt > QUICK_NS) MinecraftClient.getInstance().setScreen(new KxAccountsScreen(screen));
    }

    // ------------------------------------------------------------------ input

    @Override public void close() { MinecraftClient.getInstance().setScreen(parent); }

    @Override
    public void removed() {
        picture.close();
        closedAt = System.nanoTime();
        if (!KxAccountSwitch.busy()) KxAccountSwitch.clearError();      // it was on screen; one that comes later waits for the next visit
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        long now = System.nanoTime();
        if (doubled || now - openedAt < QUICK_NS || view != null && view.question != null && now - askedAt < QUICK_NS) return true;
        // before the first frame the hits are still those of the screen before this one
        if (click.button() == 0 && view != null && !DeckHits.press()) KxHost.click(click);     // nothing there: the player, drag to turn
        return true;
    }

    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { window.scroll(v); return true; }

    @Override
    public boolean keyPressed(KeyInput input) {
        boolean esc = input.key() == 256, enter = input.key() == 257 || input.key() == 335;
        var question = view == null ? null : view.question;
        if (question != null) {
            if (enter) question.onYes().run();
            else if (esc) question.onNo().run();
        } else if (typing != null) {
            if (esc) view.offlineCancel.run();
            else if (enter) { if (!typing.text().isBlank()) view.offlineAdd.run(); }
            else if (typing.key(input)) typingError = null;
        } else if (esc) close();
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (typing != null && (view == null || view.question == null) && input.isValidChar()) {
            typing.type(input.asString());
            typingError = null;
        }
        return true;
    }
}
