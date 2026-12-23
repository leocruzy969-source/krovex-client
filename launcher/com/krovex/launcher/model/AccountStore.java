package com.krovex.launcher.model;

import com.krovex.launcher.ui.LauncherVariant;
import com.krovex.theme.json.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The signed-in accounts ({@code <krovex home>/accounts.json}: names, ids and which one is active; no logins).
 * The running game writes the same file (mod: client.account.AccountFiles), so every change here takes the shared lock,
 * reads the file again, changes only its own entry and replaces the file in one step. Keep both sides the same.
 */
public final class AccountStore {
    private static final ReentrantLock GATE = new ReentrantLock();   // threads of this launcher; the lock file is for the game
    private static final int LOCK_WAIT_MS = 3000, STEP_MS = 25, TRIES = 20;

    private final Path home;
    private final Path file;
    private final List<MicrosoftAccount> accounts = new ArrayList<>();
    private String activeAccountId;
    private String stamp = "";

    public AccountStore(Path homeDir) {
        this.home = homeDir;
        this.file = homeDir.resolve("accounts.json");
    }

    public synchronized void load() {
        try {
            stamp = stampNow();
            read();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + file, e);
        }
    }

    /** Reads the file again if the game (or another launcher) changed it; true when the accounts are now different. */
    public synchronized boolean reloadIfChanged() {
        String now = stampNow();
        if (now.equals(stamp)) return false;
        String before = summary();
        try { read(); } catch (IOException e) { return false; }      // in use right now: the next look tries again
        stamp = now;
        return !before.equals(summary());
    }

    /** Saves the list as it is here. Changes go through the methods below, which read the file first. */
    public synchronized void save() {
        try { locked(home, () -> { write(); return null; }); }
        catch (IOException e) { throw new UncheckedIOException("Could not write " + file, e); }
    }

    public synchronized List<MicrosoftAccount> all() { return List.copyOf(accounts); }

    public synchronized Optional<MicrosoftAccount> active() {
        return accounts.stream().filter(a -> a.accountId().equals(activeAccountId)).findFirst();
    }

    /** Nothing happens when the account was removed in the meantime. */
    public synchronized void setActive(MicrosoftAccount account) {
        change(() -> { if (index(account.accountId()) >= 0) activeAccountId = account.accountId(); });
    }

    public synchronized void addOrUpdate(MicrosoftAccount account) {
        change(() -> {
            int i = index(account.accountId());
            if (i < 0) accounts.add(account); else accounts.set(i, account);
            int active = index(activeAccountId);
            if (canPlay(account) && (active < 0 || !canPlay(accounts.get(active)))) activeAccountId = account.accountId();
        });
    }

    /** Updates an account only while it is still in the list: false when it was removed in the meantime (in the game). */
    public synchronized boolean updateExisting(MicrosoftAccount account) {
        boolean[] found = {false};
        change(() -> {
            int i = index(account.accountId());
            if (i < 0) return;
            accounts.set(i, account);
            found[0] = true;
        });
        return found[0];
    }

    public synchronized void signOut(MicrosoftAccount account) {
        change(() -> {
            accounts.removeIf(a -> a.accountId().equals(account.accountId()));
            if (account.accountId().equals(activeAccountId))
                activeAccountId = accounts.stream().filter(AccountStore::canPlay).map(MicrosoftAccount::accountId).findFirst().orElse(null);
        });
    }

    /** The public launcher starts the game only with a Microsoft account; offline ones (added in the game) are for the game's own switcher. */
    private static boolean canPlay(MicrosoftAccount a) { return !a.isOffline() || LauncherVariant.offline(); }

    private int index(String id) {
        for (int i = 0; i < accounts.size(); i++) if (accounts.get(i).accountId().equals(id)) return i;
        return -1;
    }

    private void change(Runnable edit) {
        try {
            locked(home, () -> {
                read();
                String before = summary();
                edit.run();
                if (!before.equals(summary())) write();
                stamp = stampNow();
                return null;
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write " + file, e);
        }
    }

    // ------------------------------------------------------------------ the file

    /** Replaces the list with the file's; Minecraft logins (kept in memory only) stay with their account. */
    private void read() throws IOException {
        Map<String, Object> root = new LinkedHashMap<>();
        for (int left = TRIES; ; left--) {
            try {
                if (Files.exists(file)) root = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
                break;
            } catch (NoSuchFileException e) {
                break;
            } catch (IOException e) {
                if (left <= 0) throw e;
            } catch (RuntimeException e) {                           // half written by an older launcher: look again
                if (left <= 0) {
                    Files.copy(file, home.resolve("accounts.json.broken"), StandardCopyOption.REPLACE_EXISTING);
                    break;
                }
            }
            pause();
        }
        Map<String, MicrosoftAccount> known = new HashMap<>();
        for (MicrosoftAccount a : accounts) known.put(a.accountId(), a);
        accounts.clear();
        activeAccountId = root.get("activeAccountId") instanceof String s ? s : null;
        if (!(root.get("accounts") instanceof List<?> list)) return;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m) || !(m.get("accountId") instanceof String id)) continue;
            MicrosoftAccount a = fromMap(id, m), old = known.get(id);
            accounts.add(old != null && toMap(a).equals(toMap(old)) ? old : a);
        }
    }

    private void write() throws IOException {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("activeAccountId", activeAccountId);
        List<Object> list = new ArrayList<>();
        for (MicrosoftAccount a : accounts) list.add(toMap(a));
        root.put("accounts", list);
        replace(file, Json.write(root, true).getBytes(StandardCharsets.UTF_8));
    }

    private String summary() {
        StringBuilder s = new StringBuilder().append(activeAccountId);
        for (MicrosoftAccount a : accounts) s.append('\n').append(toMap(a));
        return s.toString();
    }

    private String stampNow() {
        try { return Files.getLastModifiedTime(file).toInstant() + ":" + Files.size(file); }
        catch (IOException e) { return ""; }
    }

    private static Map<String, Object> toMap(MicrosoftAccount a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("accountId", a.accountId());
        m.put("minecraftUsername", a.minecraftUsername());
        m.put("minecraftUuid", a.minecraftUuid());
        m.put("skinUrl", a.skinUrl());
        m.put("offline", a.isOffline());
        return m;
    }

    private static MicrosoftAccount fromMap(String id, Map<?, ?> m) {
        MicrosoftAccount a = new MicrosoftAccount(id);
        a.setMinecraftUsername(m.get("minecraftUsername") instanceof String s ? s : null);
        a.setMinecraftUuid(m.get("minecraftUuid") instanceof String s ? s : null);
        a.setSkinUrl(m.get("skinUrl") instanceof String s ? s : null);
        a.setOffline(Boolean.TRUE.equals(m.get("offline")));
        if (a.isOffline()) a.setMinecraftAccessToken("0", Long.MAX_VALUE);
        return a;
    }

    // ------------------------------------------------------------------ shared with CredentialStore

    public interface Work<T> { T run() throws IOException; }

    /** Runs {@code work} while no other launcher thread and no running game changes the accounts. */
    public static <T> T locked(Path home, Work<T> work) throws IOException {
        GATE.lock();
        try {
            if (GATE.getHoldCount() > 1) return work.run();
            Files.createDirectories(home);
            try (FileChannel channel = FileChannel.open(home.resolve("accounts.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 FileLock lock = take(channel)) {
                return work.run();
            }
        } finally {
            GATE.unlock();
        }
    }

    private static FileLock take(FileChannel channel) throws IOException {
        for (int waited = 0; ; waited += STEP_MS) {
            try {
                FileLock lock = channel.tryLock();
                if (lock != null) return lock;
            } catch (OverlappingFileLockException ignored) { }
            if (waited >= LOCK_WAIT_MS) throw new IOException("The accounts are in use by another program. Try again.");
            pause();
        }
    }

    /** Temp file first (only this user can read it), then it takes the old file's place in one step. */
    public static void replace(Path file, byte[] bytes) throws IOException {
        Path tmp = Files.createTempFile(file.getParent(), file.getFileName() + ".", ".tmp");
        try {
            Files.write(tmp, bytes);
            for (int left = TRIES; ; left--) {
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    return;
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                    return;
                } catch (IOException e) {
                    if (left <= 0) throw e;                           // a virus scanner can hold the old file for a moment
                }
                pause();
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void pause() throws IOException {
        try {
            Thread.sleep(STEP_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted");
        }
    }
}
