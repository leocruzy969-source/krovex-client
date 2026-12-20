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

    public MicrosoftAccount ensureFreshToken(MicrosoftAccount account) throws MicrosoftAuthFlow.AuthException {
        if (account.isOffline() || account.accessTokenValid()) {
            return account;
        }
        MicrosoftAccount refreshed = this.authFlow.refresh(account);
        if (!this.accountStore.updateExisting(refreshed)) {
            // removed in the game while this was running: it stays signed out
            try { this.credentialStore.deleteRefreshToken(refreshed.accountId()); } catch (java.io.IOException ignored) { }
            throw new MicrosoftAuthFlow.AuthException("This account was removed. Add it again to play with it.");
        }
        return refreshed;
    }

    public void signOut(MicrosoftAccount account) {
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

