package com.krovex.client.account;

import com.krovex.theme.json.Json;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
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
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The Krovex launcher's own account files, so the game and the launcher share one list, open or not:
 * {@code <krovex home>/accounts.json} (names, ids, the active one; no logins) and {@code credentials/<id>.bin} (the
 * Microsoft sign-in of one account: 12 bytes IV, then AES-256-GCM text and tag, key in {@code credentials/.key}).
 * The launcher does the same in its AccountStore / CredentialStore: keep both sides the same. Every change takes the
 * shared lock ({@code accounts.lock}), reads the file again, changes one entry and replaces the file in one step.
 * Nothing in here is ever logged. No Minecraft classes; all calls block.
 */
public final class AccountFiles {
    private static final ReentrantLock GATE = new ReentrantLock();   // threads of this game; the lock file is for the launcher
    private static final int LOCK_WAIT_MS = 3000, STEP_MS = 25, TRIES = 20;

    private final Path home, file, tokens, keyFile;

    public AccountFiles(Path home) {
        this.home = home;
        this.file = home.resolve("accounts.json");
        this.tokens = home.resolve("credentials");
        this.keyFile = tokens.resolve(".key");
    }

    // ------------------------------------------------------------------ the list

    /** The accounts in the launcher's order; empty when there is no file yet (nothing is created). */
    public List<Account> list() throws IOException {
        List<Account> out = new ArrayList<>();
        for (Map<String, Object> m : entries(read())) {
            if (!(m.get("accountId") instanceof String id) || !(m.get("minecraftUsername") instanceof String name) || name.isBlank()) continue;
            out.add(new Account(id, name, str(m, "minecraftUuid"), str(m, "skinUrl"), offline(m)));
        }
        return out;
    }

    /**
     * Adds or updates an account with its sign-in. The active account stays; without one that can start the game (the launcher
     * cannot play with an offline account) this one becomes active.
     */
    public void put(Account a, String refreshToken) throws IOException {
        locked(() -> {
            if (refreshToken != null) storeToken(a.id(), refreshToken);
            Map<String, Object> root = read();
            List<Map<String, Object>> list = entries(root);
            int i = index(list, a.id());
            if (i < 0) list.add(map(a)); else list.get(i).putAll(map(a));
            int active = index(list, root.get("activeAccountId"));
            if (!a.offline() && (active < 0 || offline(list.get(active)))) root.put("activeAccountId", a.id());
            write(root, list);
            return null;
        });
    }

    /** Same, but only while the account is still in the list: false when it was removed in the meantime. */
    public boolean update(Account a, String refreshToken) throws IOException {
        return locked(() -> {
            if (index(entries(read()), a.id()) < 0) return false;
            put(a, refreshToken);
            return true;
        });
    }

    /** The account the launcher plays with next. Nothing happens when it is not in the list. */
    public void setActive(String id) throws IOException {
        locked(() -> {
            Map<String, Object> root = read();
            List<Map<String, Object>> list = entries(root);
            if (index(list, id) < 0) return null;
            root.put("activeAccountId", id);
            write(root, list);
            return null;
        });
    }

    /** Signs an account out, here and in the launcher. */
    public void remove(String id) throws IOException {
        locked(() -> {
            Files.deleteIfExists(tokenFile(id));
            Map<String, Object> root = read();
            List<Map<String, Object>> list = entries(root);
            list.removeIf(m -> id.equals(m.get("accountId")));
            if (id.equals(root.get("activeAccountId")))
                root.put("activeAccountId", list.stream().filter(m -> !offline(m)).map(m -> m.get("accountId")).findFirst().orElse(null));
            write(root, list);
            return null;
        });
    }

    private static boolean offline(Map<String, Object> entry) { return Boolean.TRUE.equals(entry.get("offline")); }

    private Map<String, Object> read() throws IOException {
        for (int left = TRIES; ; left--) {
            try {
                return Files.exists(file) ? Json.parseObject(Files.readString(file, StandardCharsets.UTF_8)) : new LinkedHashMap<>();
            } catch (NoSuchFileException e) {
                return new LinkedHashMap<>();
            } catch (IOException e) {
                if (left <= 0) throw e;
            } catch (RuntimeException e) {                           // half written by an older launcher: look again
                if (left <= 0) {
                    Files.copy(file, home.resolve("accounts.json.broken"), StandardCopyOption.REPLACE_EXISTING);
                    return new LinkedHashMap<>();
                }
            }
            pause();
        }
    }

    private void write(Map<String, Object> root, List<Map<String, Object>> list) throws IOException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("activeAccountId", root.get("activeAccountId"));
        out.put("accounts", new ArrayList<Object>(list));
        String text = Json.write(out, true);
        if (Files.exists(file) && text.equals(Files.readString(file, StandardCharsets.UTF_8))) return;
        replace(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private static List<Map<String, Object>> entries(Map<String, Object> root) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (!(root.get("accounts") instanceof List<?> list)) return out;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            Map<String, Object> entry = new LinkedHashMap<>();
            m.forEach((k, v) -> entry.put(String.valueOf(k), v));
            out.add(entry);
        }
        return out;
    }

    private static int index(List<Map<String, Object>> list, Object id) {
        for (int i = 0; i < list.size(); i++) if (id != null && id.equals(list.get(i).get("accountId"))) return i;
        return -1;
    }

    private static Map<String, Object> map(Account a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("accountId", a.id());
        m.put("minecraftUsername", a.name());
        m.put("minecraftUuid", a.uuid());
        m.put("skinUrl", a.skinUrl());
        m.put("offline", a.offline());
        return m;
    }

    private static String str(Map<String, Object> m, String key) { return m.get(key) instanceof String s ? s : null; }

    // ------------------------------------------------------------------ the sign-ins

    /** The stored Microsoft sign-in, or null when there is none (or it cannot be read any more). */
    public String token(String id) throws IOException {
        if (!Files.exists(tokenFile(id))) return null;
        return locked(() -> {
            if (!Files.exists(tokenFile(id)) || !Files.exists(keyFile)) return null;
            byte[] all = Files.readAllBytes(tokenFile(id));
            if (all.length < 12 + 16) return null;
            try {
                return new String(crypt(Cipher.DECRYPT_MODE, Files.readAllBytes(keyFile), Arrays.copyOf(all, 12),
                        Arrays.copyOfRange(all, 12, all.length)), StandardCharsets.UTF_8);
            } catch (GeneralSecurityException | IllegalArgumentException e) {
                return null;
            }
        });
    }

    /** When this account's Microsoft sign-in was stored last (the file's time, nothing is read); 0 = there is none. */
    public long signInTime(String id) {
        try { return Files.getLastModifiedTime(tokenFile(id)).toMillis(); }
        catch (IOException e) { return 0; }
    }

    private void storeToken(String id, String token) throws IOException {
        Files.createDirectories(tokens);
        byte[] key = Files.exists(keyFile) ? Files.readAllBytes(keyFile) : new byte[0];
        if (key.length != 32 && key.length != 16) {                  // none yet (or damaged: nothing can be read with it)
            key = random(32);
            replace(keyFile, key);
        }
        byte[] iv = random(12), secret;
        try { secret = crypt(Cipher.ENCRYPT_MODE, key, iv, token.getBytes(StandardCharsets.UTF_8)); }
        catch (GeneralSecurityException e) { throw new IOException("This Java cannot store the sign-in."); }
        byte[] all = Arrays.copyOf(iv, 12 + secret.length);
        System.arraycopy(secret, 0, all, 12, secret.length);
        replace(tokenFile(id), all);
    }

    private Path tokenFile(String id) { return tokens.resolve(id.replaceAll("[^a-zA-Z0-9_-]", "_") + ".bin"); }

    private static byte[] crypt(int mode, byte[] key, byte[] iv, byte[] text) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        return cipher.doFinal(text);
    }

    private static byte[] random(int n) {
        byte[] b = new byte[n];
        new SecureRandom().nextBytes(b);
        return b;
    }

    // ------------------------------------------------------------------ lock and safe write (the launcher does the same)

    private interface Work<T> { T run() throws IOException; }

    private <T> T locked(Work<T> work) throws IOException {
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
    private static void replace(Path file, byte[] bytes) throws IOException {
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
