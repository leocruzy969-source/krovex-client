package com.krovex.client.gui.deck;

import com.krovex.client.account.AccountException;
import com.krovex.client.account.SkinShelf;
import com.krovex.client.account.SkinShelf.Skin;
import com.krovex.client.account.SkinUpload;
import com.krovex.client.account.SkinUpload.Problem;
import com.krovex.client.gui.deck.LobbyCloset.Cloth;
import com.krovex.client.gui.deck.LobbyCloset.Sign;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * What the skins side of the Wardrobe knows and does: the shelf, the skin being tried on, other players' skins, putting one on.
 * Files and network run one after the other on one background thread; the results are taken over on the render thread.
 */
final class LobbySkins {
    /** A skin that is tried on. {@code file} = its file on the shelf, null when it is not there. */
    record Trying(String name, BufferedImage picture, Cloth cloth, boolean slim, String file) {}

    private interface Job { Runnable run() throws Exception; }

    private static final int RECENT = 6;
    /** One thread for everything here; it ends by itself when there is nothing to do. */
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "krovex-skins");
        t.setDaemon(true);
        return t;
    });
    static { WORKER.allowCoreThreadTimeOut(true); }

    private final LobbyCloset closet;
    private SkinShelf shelf;

    /** null while the folder is read for the first time. */
    List<Skin> skins;
    Trying trying;
    /** What is going on ("Putting it on..."), or null. */
    String busy;
    /** When that began. */
    long busyAt;
    /** Is {@link #busy} or {@link #problem} about a player that is looked up? It is said next to the name then. */
    boolean looking;
    /** The last thing that went wrong, or null. */
    String problem;
    Sign sign;
    /** What the account wears at Mojang; asked for only when the player opens the Minecraft capes. */
    SkinUpload.Profile account;
    /** The last players looked up, newest first (this session only). */
    final ArrayDeque<SkinUpload.Found> recent = new ArrayDeque<>();

    /** What Minecraft said last is good for a few minutes, so opening the page again asks for nothing. */
    private static final long KNOWN_NS = 300_000_000_000L;
    private static SkinUpload.Profile known;
    private static String knownOf;
    private static long knownAt;

    private void know(SkinUpload.Profile p) {
        account = known = p;
        knownOf = closet.account();
        knownAt = System.nanoTime();
    }

    /** Runs when a cape was put on: shows your back. */
    Runnable onCape = () -> {};

    LobbySkins(LobbyCloset closet) { this.closet = closet; }

    /** The page opened: the list may have changed in the launcher, the account may be another one. */
    void open() {
        problem = null;
        account = closet.account().equals(knownOf) && System.nanoTime() - knownAt < KNOWN_NS ? known : null;
        work(() -> {
            Sign s = closet.sign();
            return () -> sign = s;
        });
        reload();
    }

    private void reload() { shelf(s -> {}); }

    // ------------------------------------------------------------------ trying on

    void tryOn(String name, BufferedImage picture, boolean slim, String file) {
        problem = null;
        int[] px = SkinShelf.shown(picture);
        trying = new Trying(name, picture, new Cloth(SkinShelf.look(px), px), slim, file);
        closet.tryOn(trying.cloth, slim);
    }

    void tryOn(Skin s) { tryOn(s.name(), s.picture(), s.slim(), s.file()); }
    void tryOn(SkinUpload.Found f) { tryOn(f.name(), f.picture(), f.slim(), null); }

    void arms(boolean slim) {
        if (trying == null || trying.slim == slim) return;
        trying = new Trying(trying.name, trying.picture, trying.cloth, slim, trying.file);
        closet.tryOn(trying.cloth, slim);
        String file = trying.file;
        if (file != null) shelf(s -> s.arms(file, slim));
    }

    void stopTrying() {
        if (trying == null) return;
        trying = null;
        problem = null;
        closet.tryOn(null, false);
    }

    // ------------------------------------------------------------------ the shelf

    private interface Change { void on(SkinShelf s) throws IOException; }

    /** Changes the shelf and reads it again. */
    private void shelf(Change c) {
        work(() -> {
            if (shelf == null) shelf = new SkinShelf(closet.home());
            String wrong = null;
            try { c.on(shelf); } catch (IOException e) { wrong = "The skins folder could not be changed. Is the disk full or the file open?"; }
            List<Skin> all = null;
            try { all = shelf.list(); } catch (IOException e) { wrong = "Your saved skins could not be read right now."; }
            List<Skin> got = all;
            String say = wrong;
            return () -> {
                skins = got == null ? skins == null ? List.of() : skins : got;
                if (say != null) problem = say;
            };
        });
    }

    void rename(String file, String name) {
        if (!name.isBlank()) shelf(s -> s.rename(file, name));
    }

    void delete(String file) {
        if (trying != null && file.equals(trying.file)) stopTrying();
        shelf(s -> s.delete(file));
    }

    /** Keeps the skin that is tried on. */
    void keep() {
        Trying t = trying;
        if (t == null || t.file != null) return;
        shelf(s -> {
            String file = s.add(t.name, t.picture, t.slim);
            closet.run(() -> {
                if (trying == t) trying = new Trying(t.name, t.picture, t.cloth, t.slim, file);
                LobbyKit.toast(t.name + " is in your skins now");
            });
        });
    }

    /** Opens a file window; a good skin goes on the shelf and is tried on. */
    void pick() {
        network("Waiting for the file window\u2026", () -> {
            Path file = closet.pickPng();
            return file == null ? () -> {} : read(file);
        });
    }

    void add(Path file) { network("Reading " + file.getFileName(), () -> read(file)); }

    private Runnable read(Path file) throws IOException {
        BufferedImage p = Files.size(file) > 1 << 18 ? null : SkinShelf.picture(Files.readAllBytes(file));
        if (!SkinShelf.valid(p)) return () -> problem = "That is not a Minecraft skin. A skin is a PNG of 64 x 64 (or 64 x 32) pixels.";
        String name = file.getFileName().toString().replaceFirst("(?i)\\.png$", "").replace('_', ' ').strip();
        return () -> {
            tryOn(name.isEmpty() ? "Skin" : name, p, SkinShelf.looksSlim(p), null);
            keep();
        };
    }

    // ------------------------------------------------------------------ Mojang

    void find(String name) {
        if (busy != null) return;
        network("Looking for " + name + "\u2026", () -> {
            SkinUpload.Found f = SkinUpload.byName(name);
            return () -> {
                recent.removeIf(r -> r.name().equalsIgnoreCase(f.name()));
                recent.addFirst(f);
                while (recent.size() > RECENT) recent.removeLast();
                tryOn(f);
            };
        });
        looking = true;
    }

    /** Puts the skin that is tried on on the account. The one worn until now is kept on the shelf. */
    void wear() {
        Trying t = trying;
        if (t == null) return;
        LobbyCloset.Me before = closet.me();
        network("Putting it on\u2026", () -> {
            String login = closet.login();
            if (shelf == null) shelf = new SkinShelf(closet.home());
            if (before != null) keepOld(login, SkinShelf.look(before.skin().argb()));
            SkinUpload.Profile now = SkinUpload.wear(login, t.picture, t.slim);
            return () -> {
                know(now);
                closet.changed(t.cloth, t.slim, now);
                if (trying == t) stopTrying();
                else if (trying == null) closet.tryOn(null, false);
                LobbyKit.toast("You wear " + t.name + " now");
                reload();
            };
        });
    }

    /** The skin worn until now, when it is not saved yet: Mojang throws it away. */
    private void keepOld(String login, String look) throws Problem {
        try {
            for (Skin s : shelf.list()) if (SkinShelf.look(SkinShelf.shown(s.picture())).equals(look)) return;
            SkinUpload.Profile p = SkinUpload.profile(login);
            BufferedImage old = SkinUpload.texture(p.skinUrl());
            if (SkinShelf.valid(old)) shelf.add("My last skin", old, p.slim());
        } catch (IOException e) {
            closet.run(() -> LobbyKit.toastFailed("Your last skin could not be saved"));
        }
    }

    /** Asks Mojang for the capes of the account, then runs {@code then}. */
    void capes(Runnable then) {
        if (account != null) { then.run(); return; }
        network("Asking Minecraft for your capes\u2026", () -> {
            SkinUpload.Profile p = SkinUpload.profile(closet.login());
            return () -> { know(p); then.run(); };
        });
    }

    /** {@code c} null = no cape. A Krovex cape comes off for it: it would hide it. */
    void wearCape(SkinUpload.Cape c) {
        if (c != null && c.active()) {                         // on already, only not seen
            seen(c);
            return;
        }
        network(c == null ? "Taking the cape off\u2026" : "Putting on " + c.name() + "\u2026", () -> {
            SkinUpload.Profile p = SkinUpload.cape(closet.login(), c == null ? null : c.id());
            Cloth cloth = c == null ? null : cloth(capePicture(c.url()));
            return () -> {
                know(p);
                if (c == null || cloth != null) closet.minecraftCape(cloth);
                closet.changed(null, false, p);
                if (c == null) LobbyKit.toast("Your Minecraft cape is off");
                else seen(c);
            };
        });
    }

    private void seen(SkinUpload.Cape c) {
        LobbyCloset.Look l = closet.look();
        if (l.cape() >= 0) closet.wear(l.cape(-1), true);
        onCape.run();
        LobbyKit.toast("You wear the " + c.name() + " cape" + (l.wings() > 0 ? ". Your wings hide it" : ""));
    }

    /** Pictures of Minecraft capes by address: the cards and the figure use the same one, so each is loaded once. */
    private static final java.util.Map<String, BufferedImage> CAPES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Blocks; null when it can't be loaded. */
    static BufferedImage capePicture(String url) {
        BufferedImage had = CAPES.get(url);
        if (had == null && (had = SkinUpload.texture(url)) != null) CAPES.put(url, had);
        return had;
    }

    private static Cloth cloth(BufferedImage b) {
        int k = b == null ? 0 : b.getWidth() / 64;
        if (k < 1 || b.getHeight() < 32 * k) return null;
        int[] px = new int[64 * 32];
        for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) px[y * 64 + x] = b.getRGB(x * k, y * k);
        return new Cloth("cape:mc" + java.util.Arrays.hashCode(px), px);
    }

    // ------------------------------------------------------------------ one thing at a time

    /** A job the player waits for: only one, and what goes wrong is said. */
    private void network(String what, Job job) {
        if (busy != null) return;
        busy = what;
        busyAt = System.nanoTime();
        looking = false;
        problem = null;
        WORKER.execute(() -> {
            Runnable end;
            try { end = job.run(); }
            catch (AccountException e) {
                end = () -> { problem = e.getMessage(); if (e.signInAgain) sign = Sign.MISSING; };
            } catch (Problem e) {
                end = () -> problem = e.getMessage();
            } catch (Exception | LinkageError e) {
                end = () -> problem = "That did not work. Try again.";
            }
            Runnable last = end;
            closet.run(() -> { busy = null; last.run(); });
        });
    }

    private void work(Job job) {
        WORKER.execute(() -> {
            try { closet.run(job.run()); }
            catch (Exception | LinkageError e) { closet.run(() -> problem = "Your saved skins could not be read right now."); }
        });
    }
}
