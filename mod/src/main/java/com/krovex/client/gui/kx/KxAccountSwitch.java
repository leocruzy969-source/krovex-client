package com.krovex.client.gui.kx;

import com.krovex.client.account.Account;
import com.krovex.client.account.AccountException;
import com.krovex.client.account.Accounts;
import com.krovex.client.mixin.MinecraftClientSessionAccess;
import com.krovex.client.mixin.MinecraftClientUserApiAccess;
import com.krovex.client.mixin.RealmsClientAccess;
import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.yggdrasil.ProfileResult;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.SocialInteractionsManager;
import net.minecraft.client.realms.RealmsClient;
import net.minecraft.client.realms.RealmsPeriodicCheckers;
import net.minecraft.client.session.ProfileKeys;
import net.minecraft.client.session.Session;
import net.minecraft.client.session.report.AbuseReportContext;
import net.minecraft.client.session.report.ReporterEnvironment;
import net.minecraft.client.session.telemetry.TelemetryManager;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Switches the game to another account ({@link Accounts}) without a restart (only in the menus, never in a world).
 * Everything the game set up from its start-up account is made again for the new one, the same way the game does it
 * when it starts: the session, the Mojang user API (chat signing, blocked players, server joins), the profile and
 * skin, chat keys, the social and report screens, Realms and telemetry.
 *
 * This class never reads the login the game was started with: to go back to that account it puts the game's own objects
 * (session and Mojang user API) back in place.
 */
public final class KxAccountSwitch {
    private KxAccountSwitch() {}

    private static final Accounts ACCOUNTS = new Accounts(Accounts.home(MinecraftClient.getInstance().runDirectory.toPath()));
    /** What the launcher (any launcher) started the game with. Kept in memory only, so the player can go back to it. */
    private static final Session START = MinecraftClient.getInstance().getSession();
    private static final UserApiService START_API = ((MinecraftClientUserApiAccess) MinecraftClient.getInstance()).krovex$userApi();
    private static final boolean START_OFFLINE = !KxAccount.hasSessionToken();
    private static final String START_ID = "start";

    /** Last switch, for the account screen: running, then an error text or null. */
    private static volatile boolean busy;
    private static volatile String lastError;
    private static volatile boolean signInAgain;
    private static volatile String target;

    public static Accounts accounts() { return ACCOUNTS; }
    public static boolean busy() { return busy; }
    /** The account (id) the running or last switch is for. */
    public static String target() { return target; }
    public static String lastError() { return lastError; }
    /** The last switch failed because that account has to sign in again. */
    public static boolean signInAgain() { return signInAgain; }
    public static void clearError() { lastError = null; signInAgain = false; }

    /** The Krovex accounts, plus the one the game was started with when it is not one of them. Blocks. */
    public static List<Account> list() throws AccountException {
        List<Account> out = new ArrayList<>(ACCOUNTS.list());
        if (out.stream().noneMatch(KxAccountSwitch::isStart))
            out.add(0, new Account(START_ID, START.getUsername(), START.getUuidOrNull() == null ? null : START.getUuidOrNull().toString(), null, START_OFFLINE));
        return out;
    }

    /** Only known from this game's launcher: it cannot be removed here. */
    public static boolean fromLauncher(Account a) { return a.id().equals(START_ID); }

    /** The name only counts for offline accounts: a Microsoft account may have a new one that the list does not know yet. */
    public static boolean playing(Account a) {
        Session s = MinecraftClient.getInstance().getSession();
        return a.playerId().equals(s.getUuidOrNull()) && (!a.offline() || a.name().equals(s.getUsername()));
    }

    /** In a world or on a server, or on the way into one (the old account is already being used for it). */
    public static boolean inGame() {
        var mc = MinecraftClient.getInstance();
        return mc.world != null || mc.getServer() != null || mc.currentScreen instanceof ConnectScreen;
    }

    /** Blocks. This account needs a new Microsoft sign-in before the game can switch to it. */
    public static boolean signedOut(Account a) { return !a.offline() && !isStart(a) && !ACCOUNTS.signedIn(a); }

    private static boolean isStart(Account a) {
        return a.offline() == START_OFFLINE && a.playerId().equals(START.getUuidOrNull()) && (!a.offline() || a.name().equals(START.getUsername()));
    }

    /** Gets a login for {@code account} and switches to it. {@code done} runs on the render thread. */
    public static void switchTo(Account account, Runnable done) {
        var mc = MinecraftClient.getInstance();
        if (busy) return;
        clearError();
        target = account.id();
        if (inGame()) { lastError = LEAVE; done.run(); return; }
        busy = true;
        CompletableFuture.supplyAsync(() -> {
            String login;
            try { login = login(account); }
            catch (AccountException e) { throw new CompletionException(e); }
            // the profile (skin) is fetched here, off the render thread, so the menus never wait for Mojang
            ProfileResult profile = null;
            if (!account.offline()) {
                try { profile = mc.getApiServices().sessionService().fetchProfile(account.playerId(), true); } catch (RuntimeException ignored) { }
            }
            return new Ready(login, profile);
        }, Util.getIoWorkerExecutor()).whenComplete((ready, error) -> mc.execute(() -> {
            try {
                if (error != null) fail(error);
                else if (inGame()) lastError = LEAVE;
                else {
                    apply(account, ready.login(), ready.profile());
                    // the launcher follows, but not to an offline account: it cannot start the game with one
                    if (!fromLauncher(account) && !account.offline()) Util.getIoWorkerExecutor().execute(() -> ACCOUNTS.setActive(account));
                }
            } catch (RuntimeException e) {
                lastError = "Could not switch: " + e.getClass().getSimpleName();
            } finally {
                busy = false;
                done.run();
            }
        }));
    }

    private static final String LEAVE = "Leave the world to switch accounts.";

    /** {@code login} null = go back to what the game was started with. */
    private record Ready(String login, ProfileResult profile) {}

    /** Blocks. The login for {@code a}, or null for the account the game was started with. */
    private static String login(Account a) throws AccountException {
        if (fromLauncher(a)) return null;
        if (a.offline()) return "0";
        try { return ACCOUNTS.login(a); }
        catch (AccountException e) {
            if (e.signInAgain && isStart(a)) return null;             // no stored sign-in, but the game was started with it
            throw e;
        }
    }

    private static void fail(Throwable t) {
        while (t instanceof CompletionException && t.getCause() != null) t = t.getCause();
        signInAgain = t instanceof AccountException a && a.signInAgain;
        lastError = t instanceof AccountException ? t.getMessage() : "Could not switch. Try again.";
    }

    /** Render thread only. */
    private static void apply(Account a, String login, ProfileResult profile) {
        var mc = MinecraftClient.getInstance();
        var access = (MinecraftClientSessionAccess) mc;
        boolean offline = a.offline();
        // the name Mojang has now: the list still holds the old one after a rename
        String name = profile == null ? a.name() : profile.profile().name();
        Session session = login == null ? START : new Session(name, a.playerId(), login,
                offline ? Optional.empty() : Optional.of("0"), Optional.of("krovex-launcher"));
        UserApiService api = login == null ? START_API : UserApiService.OFFLINE;
        if (login != null && !offline) {
            try { api = new YggdrasilAuthenticationService(access.krovex$proxy()).createUserApiService(login); }
            catch (RuntimeException e) { api = UserApiService.OFFLINE; }
        }
        final UserApiService userApi = api;
        access.krovex$setSession(session);
        access.krovex$setUserApi(userApi);
        access.krovex$setUserProperties(CompletableFuture.supplyAsync(() -> {
            try { return userApi.fetchProperties(); } catch (Exception e) { return UserApiService.OFFLINE_PROPERTIES; }
        }, Util.getDownloadWorkerExecutor()));
        access.krovex$setGameProfile(CompletableFuture.completedFuture(profile));   // null = the game uses the name and id
        access.krovex$setSocial(new SocialInteractionsManager(mc, userApi));
        access.krovex$setProfileKeys(offline ? ProfileKeys.MISSING : ProfileKeys.create(userApi, session, mc.runDirectory.toPath()));
        access.krovex$setAbuseReports(AbuseReportContext.create(ReporterEnvironment.ofIntegratedServer(), userApi));
        access.krovex$setTelemetry(new TelemetryManager(mc, userApi, session));
        RealmsClientAccess.krovex$setInstance(null);
        com.krovex.client.features.CapeSync.accountChanged();      // capes, friends and messages follow the new account
        access.krovex$setRealmsCheckers(new RealmsPeriodicCheckers(RealmsClient.createRealmsClient(mc)));
    }
}
