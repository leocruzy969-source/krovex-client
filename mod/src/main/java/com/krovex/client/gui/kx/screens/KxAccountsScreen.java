package com.krovex.client.gui.kx.screens;

import com.krovex.client.account.Account;
import com.krovex.client.account.AccountException;
import com.krovex.client.account.Accounts;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxAccount;
import com.krovex.client.gui.kx.KxAccountSwitch;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The in-game account switcher (opened from the player card on the Krovex title screens). Lists the player's Krovex
 * accounts (the same list as in the Krovex launcher) and the one the game was started with, switches between them
 * without restarting the game, and adds new ones with a Microsoft sign-in. Only in the menus: never while in a world.
 */
public final class KxAccountsScreen extends Screen {
    private static final long LOOK_AGAIN_NS = 2_000_000_000L;          // the launcher can change the list too

    private final Screen parent;
    private final Accounts store = KxAccountSwitch.accounts();
    private final long openedAt = System.nanoTime();
    private volatile List<Account> accounts;
    private volatile String loadError;
    private volatile boolean loading;
    private volatile long loadedAt;
    private Accounts.Step lastStep;
    private Account asking;                                            // the open "switch to ...?" question
    private long askedAt;
    private String switching;
    private volatile String note;                                      // the last thing that went well ("Switched to ...")
    private volatile String problem;                                   // or not
    private static final Map<UUID, Supplier<SkinTextures>> SKINS = new ConcurrentHashMap<>();

    public KxAccountsScreen(Screen parent) {
        super(Text.literal("Accounts"));
        this.parent = parent;
        store.clearStatus();
        KxAccountSwitch.clearError();
        load();
    }

    private void load() {
        if (loading) return;
        loading = true;
        CompletableFuture.runAsync(() -> {
            try { accounts = KxAccountSwitch.list(); loadError = null; }
            catch (AccountException e) { loadError = e.getMessage(); }
            finally { loadedAt = System.nanoTime(); loading = false; }
        }, Util.getIoWorkerExecutor());
    }

    private void clearNotes() {
        note = problem = null;
        store.clearStatus();
        KxAccountSwitch.clearError();
    }

    private void add() {
        clearNotes();
        store.add(url -> Util.getOperatingSystem().open(url));
    }

    private void switchTo(Account a) {
        clearNotes();
        switching = a.id();
        KxAccountSwitch.switchTo(a, () -> { note = KxAccountSwitch.lastError() == null ? "Switched to " + a.name() + "." : null; switching = null; load(); });
    }

    private void remove(Account a) {
        clearNotes();
        CompletableFuture.runAsync(() -> {
            try { store.remove(a); note = "Removed " + a.name() + "."; }
            catch (AccountException e) { problem = e.getMessage(); }
            load();
        }, Util.getIoWorkerExecutor());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        if (asking != null) Kx.modalComing();
        Accounts.Status signIn = store.status();
        if (signIn.step() != lastStep) { lastStep = signIn.step(); if (lastStep == Accounts.Step.DONE) loadedAt = 0; }
        if (System.nanoTime() - loadedAt > LOOK_AGAIN_NS || loadedAt == 0) load();
        float t = (System.nanoTime() - openedAt) / 1e9f;
        KxHost.background(.45f);
        float[] pr = KxHost.fitPanel(640, 640);
        float px = pr[0], py = pr[1], pw = pr[2], ph = pr[3], pad = 26;
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        KxHost.title("Accounts", "Switch accounts without restarting the game", x, y);
        if (KxHost.btn("acc-done", "Done", x + w - 120, y + 4, 120, 46, true, true)) close();
        y += 54 + 18;

        // the account the game uses now
        var mc = MinecraftClient.getInstance();
        Kx.glass(x, y, w, 70, 18);
        Kx.rect(x + 12 - 1, y + 14 - 1, 44, 44, 12, 0x66FFFFFF);
        KxAccount.face(x + 12, y + 14, 42);
        Kx.text(KxAccount.name(), x + 68, y + 16, 15, 800, 0xFFFFFFFF);
        Kx.text(KxAccount.online() ? "Playing now \u00b7 signed in" : "Playing now \u00b7 offline", x + 68, y + 38, 12, 500, 0xFFE6DEFB);
        y += 70 + 18;

        boolean idle = switching == null && !KxAccountSwitch.busy() && mc.world == null;
        Kx.text("Your accounts", x, y + 4, 14, 800, 0xFFD6CCF7);
        String addLabel = store.canSignIn() ? "Add account" : "Sign-in unavailable";
        float addW = store.canSignIn() ? 140 : 200;
        if (KxHost.btn("acc-add", addLabel, x + w - addW, y - 8, addW, 40, false, store.canSignIn() && idle && !signIn.running())) add();
        y += 44;

        float footH = 70, listH = py + ph - pad - footH - y;
        List<Account> list = accounts;
        if (mc.world != null) {
            Kx.textFit("Leave the world to switch accounts.", x, y + 8, w, 14, 700, 0xFFFFFFFF, false);
        } else if (list == null) {
            Kx.textFit(loadError != null ? loadError : "Loading your accounts\u2026", x, y + 8, w, 14, 700, 0xFFFFFFFF, false);
        } else {
            float rowH = 60, gap = 8;
            float off = Kx.beginScroll("acc-list", x, y, w, listH, list.size() * (rowH + gap));
            float rowW = list.size() * (rowH + gap) > listH ? w - 8 : w;
            for (int i = 0; i < list.size(); i++) {
                Account a = list.get(i);
                float ry = y + i * (rowH + gap) - off;
                if (ry + rowH < y || ry > y + listH) continue;
                boolean now = KxAccountSwitch.playing(a), removable = !KxAccountSwitch.fromLauncher(a);
                Kx.glass(x, ry, rowW, rowH, 16);
                if (now) Kx.outline(x, ry, rowW, rowH, 16, 1, 0xFFC4B5FD);
                face(a, x + 12, ry + 10, 40);
                float textW = rowW - 64 - 12 - 108 - (removable ? 100 : 0) - 12, right = x + rowW - 12;
                Kx.textFit(a.name(), x + 64, ry + 12, textW, 14, 800, 0xFFFFFFFF, false);
                Kx.textFit((a.offline() ? "Offline account" : "Microsoft account") + (removable ? "" : " \u00b7 from your launcher"), x + 64, ry + 33, textW, 12, 500, 0xFFD6CCF7, false);
                if (removable) {
                    if (Kx.pill("acc-remove-" + a.id(), "Remove", right - 92, ry + 10, 92, 40, Kx.Pill.SOFT, 16, idle))
                        Kx.confirmDanger("Remove " + a.name() + "?", "This also signs " + a.name() + " out of the Krovex launcher. You can add the account again any time.", "Remove", () -> remove(a));
                    right -= 100;
                }
                if (now) Kx.chip("Playing", right - 54 - Kx.chipW("Playing", 11) / 2, ry + 18);
                else if (KxHost.btn("acc-" + a.id(), a.id().equals(switching) ? "Switching" : "Switch", right - 108, ry + 10, 108, 40, false, idle)) {
                    asking = a;
                    askedAt = System.nanoTime();
                }
            }
            Kx.endScroll();
        }
        footer(signIn, x, py + ph - pad - footH + 14, w, idle);
        Kx.endEnter();
        if (asking != null) question();
    }

    /** The running sign-in with Cancel, else how the last thing went; below it where the sign-ins are. */
    private void footer(Accounts.Status signIn, float x, float y, float w, boolean idle) {
        String err = KxAccountSwitch.lastError() != null ? KxAccountSwitch.lastError() : problem;
        if (signIn.running()) {
            float right = x + w;
            if (KxHost.btn("acc-cancel", "Cancel", right - 90, y - 10, 90, 36, false, true)) store.cancel();
            right -= 100;
            if (signIn.url() != null) {                               // the browser did not open? paste the address in one
                if (KxHost.btn("acc-link", "Copy link", right - 100, y - 10, 100, 36, false, true)) {
                    MinecraftClient.getInstance().keyboard.setClipboard(signIn.url());
                    Kx.toast("Link copied. Open it in your browser.");
                }
                right -= 110;
            }
            Kx.textFit(signIn.text(), x, y, right - x, 13, 700, 0xFFFFFFFF, false);
        } else if (switching != null) {
            Kx.textFit("Switching\u2026", x, y, w, 13, 700, 0xFFFFFFFF, false);
        } else if (err != null) {
            boolean again = KxAccountSwitch.signInAgain() && store.canSignIn();
            problem(err, x, y, w - (again ? 110 : 0));
            if (again && KxHost.btn("acc-again", "Sign in", x + w - 100, y - 10, 100, 36, true, idle)) add();
        } else if (signIn.step() == Accounts.Step.FAILED) {
            problem(signIn.text(), x, y, w);
        } else if (note != null || signIn.step() == Accounts.Step.DONE) {
            Kx.textFit(note != null ? note : signIn.text(), x, y, w, 13, 700, 0xFF7EE2A8, false);
        }
        Kx.textFit("Accounts you add here are also signed in in the Krovex launcher.", x, y + 34, w, 12, 500, 0xFFD6CCF7, false);
    }

    /** At most two lines. */
    private static void problem(String text, float x, float y, float w) {
        List<String> lines = Kx.wrap(text, w, 13, 700);
        if (lines.size() > 2) lines = List.of(lines.get(0), String.join(" ", lines.subList(1, lines.size())));
        for (int i = 0; i < lines.size(); i++) Kx.textFit(lines.get(i), x, y + i * 16, w, 13, 700, 0xFFFF8FA3, false);
    }

    /** "Are you sure you'd like to switch to ...?" (the look of Kx.drawConfirm, with Allow / Don't allow). */
    private void question() {
        Account a = asking;
        Kx.beginModal();
        float t = Kx.reduced() ? 1 : Kx.ease((System.nanoTime() - askedAt) / 1e9f / .45f);
        Kx.rectRaw(0, 0, Kx.W, Kx.H, 0, 0x99080218);
        float w = 460;
        List<String> lines = Kx.wrap("Are you sure you'd like to switch to " + a.name() + "?", w - 52 - 60, 19, 500);
        float textH = Math.max(44, lines.size() * 25.6f), h = 26 + textH + 26 + 44 + 26, x = (Kx.W - w) / 2, y = (Kx.H - h) / 2;
        Kx.pushAlpha(t);
        Kx.glass(x, y, w, h, 28, Kx.grad(160, 0xF7401E8C, 0xFA1A0B3D));
        face(a, x + 26, y + 26, 44);
        float ty = y + 26 + (textH - lines.size() * 25.6f) / 2;
        for (String l : lines) { Kx.head(l, x + 26 + 60, ty, 19, 500, 0xFFFFFFFF); ty += 25.6f; }
        float by = y + 26 + textH + 26, bw = (w - 52 - 10) / 2;
        boolean no = Kx.pill("acc-ask-no", "Don't allow", x + 26, by, bw, 44, Kx.Pill.GLASS) || Kx.consumeKey(256);
        boolean yes = Kx.pill("acc-ask-yes", "Allow", x + 26 + bw + 10, by, bw, 44, Kx.Pill.WHITE) || Kx.consumeKey(257) || Kx.consumeKey(335);
        Kx.popAlpha();
        Kx.endModal();
        if (no || yes) asking = null;
        if (yes && !no) switchTo(a);
    }

    /** Makes a player card clickable: a light hover, "Switch account" under the mouse, a click opens this screen. */
    public static void card(Screen screen, float x, float y, float w, float h) {
        boolean over = Kx.hover("kx-account-card", x, y, w, h);
        float f = Kx.fade("kx-account-card#h", over, .15f);
        if (f > 0) {
            Kx.rect(x, y, w, h, 20, ((int) (0x1A * f) << 24) | 0xFFFFFF);
            if (f > .5f) Kx.chip("Click to switch account", x + w - Kx.chipW("Click to switch account", 11), y + h + 8);
        }
        if (Kx.area("kx-account-card", x, y, w, h)) MinecraftClient.getInstance().setScreen(new KxAccountsScreen(screen));
    }

    /** The account's face: its real skin once Mojang answered, the default skin until then. */
    private static void face(Account a, float x, float y, float size) {
        UUID id = a.playerId();
        GameProfile fallback = new GameProfile(id, a.name());
        Supplier<SkinTextures> skin = a.offline() ? null : SKINS.computeIfAbsent(id, k -> {
            var mc = MinecraftClient.getInstance();
            CompletableFuture<Supplier<SkinTextures>> f = CompletableFuture.supplyAsync(() -> {
                var r = mc.getApiServices().sessionService().fetchProfile(k, false);
                return r == null ? null : mc.getSkinProvider().supplySkinTextures(r.profile(), false);
            }, Util.getDownloadWorkerExecutor());
            return () -> {
                Supplier<SkinTextures> s = f.getNow(null);
                return s == null ? null : s.get();
            };
        });
        SkinTextures tex = null;
        try { tex = skin == null ? null : skin.get(); } catch (RuntimeException ignored) { }
        if (tex == null) tex = DefaultSkinHelper.getSkinTextures(fallback);
        int s = Math.round(Kx.px(size));
        PlayerSkinDrawer.draw(Kx.c, tex, Math.round(Kx.px(x)), Math.round(Kx.px(y)), s);
    }

    @Override public void close() { MinecraftClient.getInstance().setScreen(parent); }
    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean keyPressed(KeyInput input) { return KxHost.key(input, () -> { if (asking != null) asking = null; else close(); }); }
}
