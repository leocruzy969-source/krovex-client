package com.krovex.launcher.auth;

import com.krovex.launcher.auth.CredentialStore;
import com.krovex.launcher.auth.MicrosoftAuthFlow;
import com.krovex.launcher.model.AccountStore;
import com.krovex.launcher.model.MicrosoftAccount;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public final class AccountManager {
    private final AccountStore accountStore;
    private final CredentialStore credentialStore;
    private final MicrosoftAuthFlow authFlow;

    public AccountManager(Path krovexHome, String azureClientId) {
        this.accountStore = new AccountStore(krovexHome);
        this.credentialStore = new CredentialStore(krovexHome);
        this.authFlow = new MicrosoftAuthFlow(azureClientId, this.credentialStore);
        this.accountStore.load();
    }

    public List<MicrosoftAccount> accounts() {
        return this.accountStore.all();
    }

    public Optional<MicrosoftAccount> activeAccount() {
        return this.accountStore.active();
    }

    /** Picks up accounts that were added, switched or removed in the game; true when something is different now. */
    public boolean reloadIfChanged() {
        return this.accountStore.reloadIfChanged();
    }

    public void setActive(MicrosoftAccount account) {
        this.accountStore.setActive(account);
    }

    /** Saves a change of an account that is still in the list (its new skin). */
    public void update(MicrosoftAccount account) {
        this.accountStore.updateExisting(account);
    }

    public boolean canSignInWithMicrosoft() {
        return authFlow.isConfigured();
    }

    public MicrosoftAccount signInNewAccount() throws MicrosoftAuthFlow.AuthException {
        MicrosoftAccount account = this.authFlow.signInInteractive();
        this.accountStore.addOrUpdate(account);
        return account;
    }

    public MicrosoftAccount addOfflineAccount(String username) {
        MicrosoftAccount account = MicrosoftAccount.createOffline(username);
        this.accountStore.addOrUpdate(account);
        return account;
    }

    /**
     * Minecraft logins are kept in memory only, per account manager. Several parts of the launcher make their own
     * manager (game launch) or ask often (Friends card, Skins page), so a login made by one is kept here for all of
     * them: without it every ask logged in to Minecraft again and Minecraft answered HTTP 429 (too many logins).
     */
    private record Login(String token, long until) {}
    private static final java.util.Map<String, Login> LOGINS = new java.util.concurrent.ConcurrentHashMap<>();
    /** After Minecraft said "too many logins": no new try before this time (ms). */
    private static volatile long waitUntil;
    private static final long KEEP_MS = 20L * 60 * 60 * 1000;          // Minecraft logins last 24 hours

    public MicrosoftAccount ensureFreshToken(MicrosoftAccount account) throws MicrosoftAuthFlow.AuthException {
        if (account.isOffline() || account.accessTokenValid()) {
            return account;
        }
        long now = System.currentTimeMillis();
        Login kept = LOGINS.get(account.accountId());
        if (kept != null && now < kept.until()) {
            account.setMinecraftAccessToken(kept.token(), kept.until());
            return account;
        }
        if (now < waitUntil) {
            long min = Math.max(1, (waitUntil - now + 59_999) / 60_000);
            throw new MicrosoftAuthFlow.AuthException("Minecraft asked to wait after too many sign-ins. Try again in " + min + " min.");
        }
        MicrosoftAccount refreshed;
        try {
            refreshed = this.authFlow.refresh(account);
        } catch (MicrosoftAuthFlow.AuthException error) {
            if (String.valueOf(error.getMessage()).contains("429")) waitUntil = now + 10 * 60_000L;
            throw error;
        }
        if (refreshed.minecraftAccessToken() != null) LOGINS.put(refreshed.accountId(), new Login(refreshed.minecraftAccessToken(), now + KEEP_MS));
        if (!this.accountStore.updateExisting(refreshed)) {
            // removed in the game while this was running: it stays signed out
            try { this.credentialStore.deleteRefreshToken(refreshed.accountId()); } catch (java.io.IOException ignored) { }
            throw new MicrosoftAuthFlow.AuthException("This account was removed. Add it again to play with it.");
        }
        return refreshed;
    }

    public void signOut(MicrosoftAccount account) {
        LOGINS.remove(account.accountId());
        if (!account.isOffline()) {
            try {
                this.credentialStore.deleteRefreshToken(account.accountId());
            }
            catch (Exception exception) {
                // empty catch block
            }
        }
        this.accountStore.signOut(account);
    }
}

