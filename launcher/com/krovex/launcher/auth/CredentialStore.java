package com.krovex.launcher.auth;

import com.krovex.launcher.model.AccountStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The Microsoft sign-ins (refresh tokens), one encrypted file per account in {@code <krovex home>/credentials}:
 * 12 bytes IV, then AES-256-GCM text and tag; the key is {@code .key} next to them. The running game reads and writes
 * the same files (mod: client.account.AccountFiles), under the same lock. Keep both sides the same.
 */
public final class CredentialStore {
    private final Path home, tokensDir, keyFile;

    public CredentialStore(Path krovexHome) {
        this.home = krovexHome;
        this.tokensDir = krovexHome.resolve("credentials");
        this.keyFile = tokensDir.resolve(".key");
    }

    public void storeRefreshToken(String accountId, String refreshToken) throws IOException {
        AccountStore.locked(home, () -> {
            Files.createDirectories(tokensDir);
            byte[] key = Files.exists(keyFile) ? Files.readAllBytes(keyFile) : new byte[0];
            if (key.length != 32 && key.length != 16) {              // none yet (or damaged: nothing can be read with it)
                key = random(32);
                AccountStore.replace(keyFile, key);
            }
            byte[] iv = random(12);
            byte[] secret = crypt(Cipher.ENCRYPT_MODE, key, iv, refreshToken.getBytes(StandardCharsets.UTF_8));
            byte[] all = Arrays.copyOf(iv, 12 + secret.length);
            System.arraycopy(secret, 0, all, 12, secret.length);
            AccountStore.replace(tokenFile(accountId), all);
            return null;
        });
    }

    /** Null when this account has no stored sign-in. */
    public String loadRefreshToken(String accountId) throws IOException {
        return AccountStore.locked(home, () -> {
            Path file = tokenFile(accountId);
            if (!Files.exists(file) || !Files.exists(keyFile)) return null;
            byte[] all = Files.readAllBytes(file);
            if (all.length < 12 + 16) throw new IOException("The stored sign-in is damaged; please sign in again.");
            return new String(crypt(Cipher.DECRYPT_MODE, Files.readAllBytes(keyFile), Arrays.copyOf(all, 12),
                    Arrays.copyOfRange(all, 12, all.length)), StandardCharsets.UTF_8);
        });
    }

    public void deleteRefreshToken(String accountId) throws IOException {
        AccountStore.locked(home, () -> Files.deleteIfExists(tokenFile(accountId)));
    }

    private Path tokenFile(String accountId) {
        return tokensDir.resolve(accountId.replaceAll("[^a-zA-Z0-9_-]", "_") + ".bin");
    }

    private static byte[] crypt(int mode, byte[] key, byte[] iv, byte[] text) throws IOException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            return cipher.doFinal(text);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException("The stored sign-in could not be used; please sign in again.");
        }
    }

    private static byte[] random(int n) {
        byte[] b = new byte[n];
        new SecureRandom().nextBytes(b);
        return b;
    }
}
