package com.krovex.client.gui.kx.screens;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.LobbyShell;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxBigText;
import com.krovex.client.gui.kx.KxBind;
import com.krovex.client.gui.kx.KxPaint;
import com.krovex.client.gui.kx.KxPaint.Gradient;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.KxScreen;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import com.krovex.client.gui.kx.screens.pause.PauseDock;
import com.krovex.client.gui.kx.screens.title.GatewayMusicCard;
import com.krovex.client.gui.kx.screens.title.GatewayTitle;
import com.krovex.client.gui.kx.screens.title.SceneRenderer;
import com.krovex.client.gui.kx.screens.title.SceneTitle;
import com.krovex.client.gui.kx.screens.title.TitleStyle;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerWarningScreen;
import net.minecraft.client.gui.screen.option.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screen.option.LanguageOptionsScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.realms.gui.screen.RealmsMainScreen;
import net.minecraft.text.Text;

/**
 * The Krovex title screen (design/new-gui/Title.dc.html): the active sky as the background, the KROVEX wordmark, the
 * three big cards (Singleplayer, Multiplayer, Realms), the button bar (Krovex Menu, Options, Language, Accessibility,
 * Quit Game), version and sky chips, the player card and the Custom menu corner switch. Every vanilla title action
 * is kept (Credits sits next to the version chip; Mods appears in the bar when Mod Menu is installed).
 *
 * All Krovex looks share this screen (Settings > Menu > Title screen): "Krovex classic" (drawn here, unchanged), "Scene"
 * (title.SceneTitle: a Minecraft landscape you can change), "Gateway" (title.GatewayTitle), "Dock" (pause.PauseDock) and
 * "Lobby" (gui.deck.LobbyShell: you and your friends in a 3D place). All read the setting every frame, so switching between
 * them is instant. "Vanilla" is Minecraft's own TitleScreen (KxSwap leaves it, title.VanillaTitleHook adds the switch).
 */
public final class KxTitleScreen extends KxScreen implements KxSwap.Custom {
    /** When set (the launch intro / first-launch setup), entrances start at this time instead of on open. */
    public static long revealAt;

    public KxTitleScreen() {
        super(Text.translatable("narrator.screen.title"), null);
        layoutHeight = 900f;
        if (!KxIntro.active()) revealAt = 0;          // later visits (back from a world): the normal open animation
        TitleStyle.closePicker();
        SceneRenderer.refreshPacks();
        if (TitleStyle.landscape()) SceneRenderer.prepare();   // start building the landscape now (during the intro if it plays)
        if (TitleStyle.lobby()) lobby();
    }

    /** Runs every time this screen is shown again (the same title is kept while Options is open): the packs may have changed. */
    @Override
    protected void init() {
        super.init();
        SceneRenderer.refreshPacks();
        GatewayTitle.findLastWorld();
    }

    @Override
    public void onDisplayed() {
        super.onDisplayed();
        if (shell != null) shell.shown();
    }

    @Override
    public void removed() {
        super.removed();
        if (shell == null) return;
        if (lobbyOn()) shell.hidden();
        else { shell.gone(); shell = null; }               // Vanilla was picked or Custom menu went off: nothing of it is drawn again
    }

    @Override
    public void onFilesDropped(java.util.List<java.nio.file.Path> files) {
        if (shell != null) shell.dropped(files);
    }

    @Override
    public void tick() {
        super.tick();
        if (lobbyOn()) lobby().tick();
    }

    /** The Lobby title, made when it is first needed; kept with this screen, so coming back finds the same page. */
    private LobbyShell shell;

    private LobbyShell lobby() {
        if (shell == null) shell = new LobbyShell(this);
        return shell;
    }

    /** The Lobby is what this screen shows now. */
    private static boolean lobbyOn() { return TitleStyle.lobby() && (KxPrefs.get().customMenu || com.krovex.client.lobby.live.LobbyLive.shows()); }

    /** A question, a menu or typing on the Lobby: Ctrl+K stays closed. */
    public boolean lobbyBusy() { return lobbyOn() && shell != null && shell.busy(); }

    /** Mouse and keys go to the Lobby, unless a Kx question lies over it or a key is being bound. */
    private static boolean lobbyInput() { return lobbyOn() && !Kx.confirmOpen() && !KxBind.capturing(); }

    @Override
    protected boolean onEscape() { return TitleStyle.dock() && dock.escape() || SceneTitle.escape(); }

    /** The Dock title (the Dock pause screen with the title's buttons). */
    private final PauseDock dock = new PauseDock(this, () -> applyBlur(Kx.c));

    @Override
    public void render(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        if (KxIntro.active()) KxIntro.render(context, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        if (lobbyInput()) {
            if (click.button() == 0) lobby().press(doubled || click.hasShift());
            else if (click.button() == 1) lobby().rightPress();
            return true;
        }
        // a press outside the open switch list closes it here: the Scene's buttons are drawn before the switch and take
        // the press first, so the list would still be open when coming back from the screen they open
        if (TitleStyle.pickerOpen() && !TitleStyle.coversGui(click.x(), click.y())) TitleStyle.closePicker();
        // the Dock is deck drawing: its buttons answer through DeckHits; anything else (corner, editor, the player) is Kx
        else if (click.button() == 0 && TitleStyle.dock() && KxPrefs.get().customMenu && !TitleStyle.coversGui(click.x(), click.y())
                && !Kx.confirmOpen() && dock.mouseClicked()) return true;
        // the Gateway's music card is deck drawing too: its buttons answer through DeckHits, and a press on it stops there
        else if (click.button() == 0 && TitleStyle.gateway() && KxPrefs.get().customMenu && !Kx.confirmOpen()
                && GatewayMusicCard.mouseClicked()) return true;
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.gui.Click click) {
        if (shell != null && click.button() == 0) shell.release();
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!lobbyInput() || KxIntro.active()) return super.mouseScrolled(x, y, horizontal, vertical);
        lobby().wheel((float) vertical);
        return true;
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharInput input) {
        if (!lobbyInput() || KxIntro.active()) return super.charTyped(input);
        lobby().typed(input);
        return true;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        if (KxIntro.active()) { KxIntro.skip(); return true; }
        if (lobbyInput()) { lobby().key(input); return true; }
        return super.keyPressed(input);
    }

    @Override public Screen vanilla() { return new TitleScreen(); }
    @Override public boolean shouldPause() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void close() { }

    @Override
    protected void drawBackdrop(net.minecraft.client.gui.DrawContext context, int mouseX, int mouseY, float delta) {
        // drawn in ui(): the sky picture fills the whole screen
    }

    private boolean leaving;

    public float since() {
        long start = revealAt != 0 ? revealAt : openedAt;
        return (System.nanoTime() - start) / 1e9f;
    }

    @Override
    protected void ui() {
        if ((TitleStyle.vanilla() || !KxPrefs.get().customMenu && !lobbyOn()) && !leaving) {
            // "Vanilla" was picked, or Krovex screens turned off, while this screen was underneath (in Settings): show
            // Minecraft's own now
            leaving = true;
            client.send(() -> { leaving = false; if (client.currentScreen == this) client.setScreen(new TitleScreen()); });
        }
        if (TitleStyle.lobby()) { lobby().ui(since()); return; }
        if (shell != null) { shell.gone(); shell = null; }                 // another look was picked
        if (TitleStyle.scene()) { SceneTitle.ui(this, since()); return; }
        if (TitleStyle.dock()) { dock.ui(since()); return; }
        if (TitleStyle.gateway()) { GatewayTitle.ui(this, since()); return; }
        float W = Kx.W, H = Kx.H, t = since();
        // ---------------- background: follows the theme (purple / grey / custom hue)
        var skies = KrovexClientMod.skyPresetStore();
        var sky = skies != null && skies.enabled() ? skies.active() : null;
        // dark base first: while the sky fades up during the intro's hand-off, the screen behind is never black
        Kx.rect(0, 0, W, H, 0, Kx.BG);
        Kx.pushAlpha(Math.clamp((t + .15f) / .8f, 0f, 1f));      // the sky fades up from the start of the hand-off
        // always the theme backdrop: a chosen sky (e.g. grey Overcast) behind purple cards read as a mix of two themes;
        // the sky itself shows in-game and in the chip
        Gradient bg = Kx.backdrop();
        Kx.rectRaw(0, 0, W, H, 0, bg);
        KxPaint.glow(Kx.c, Kx.px(-120), Kx.px(520 - 60), Kx.px(W + 260), Kx.px(420), Kx.col(0x73F0ABFC));
        Kx.popAlpha();

        // ---------------- title switch, Social, Skins, Customize, player card (top right, same places on every title)
        enter(t, .1f, W - 260, 70);
        TitleStyle.corner(this);
        Kx.endEnter();

        // ---------------- sky chip (top left)
        Kx.chip("Sky: " + (sky == null || sky.isVanilla() ? "Vanilla" : sky.name()), 48, 52, Kx.CHIP, 12);

        // ---------------- wordmark
        enter(t, 0, W / 2, 190);
        Kx.shadow(W / 2 - 300, 150, 600, 90, 45, 12, 50, 0xB31A0B3D);
        KxBigText.drawCentered("KROVEX", W / 2, 120, 132, .06f, true, 0xFFFFFFFF);
        KxBigText.drawCentered("CLIENT · MINECRAFT 1.21.11", W / 2, 120 + 132 + 18, 16, .4f, "manrope_bold.ttf", 0xFFF3EEFF);
        Kx.endEnter();

        // ---------------- three cards
        float cx = 120, cwid = (W - 240 - 48) / 3, cy = 400, ch = 230;
        String[][] cards = {{"Singleplayer", "Your worlds", "M4 20l5-14 3 8 3-5 5 11z"},
                {"Multiplayer", "Servers and friends", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18"},
                {"Minecraft Realms", "Private realms", "M12 3l8 4v6c0 4-3.500 7-8 8c-4.500-1-8-4-8-8V7z"}};
        for (int i = 0; i < 3; i++) {
            float x = cx + i * (cwid + 24);
            enter(t, .08f * (i + 1), x + cwid / 2, cy + ch / 2);
            if (card("title-card-" + i, cards[i], x, cy, cwid, ch, i == 0)) act(i);
            Kx.endEnter();
        }

        // ---------------- button bar
        boolean modMenu = FabricLoader.getInstance().isModLoaded("modmenu");
        String[] bar = modMenu ? new String[] {"Krovex Menu", "Options", "Mods", "Language", "Accessibility", "Quit Game"}
                : new String[] {"Krovex Menu", "Options", "Language", "Accessibility", "Quit Game"};
        float[] bw = new float[bar.length];
        float total = 16 + 6 * (bar.length - 1);
        for (int i = 0; i < bar.length; i++) {
            bw[i] = Kx.textW(bar[i], 14, 700) + 40 + (i == 0 ? 10 + Kx.chipW(com.krovex.client.gui.kx.KxBind.menuChip(), 11) : 0);
            total += bw[i];
        }
        float bx = (W - total) / 2, by = 690;
        enter(t, .32f, W / 2, by + 32);
        Kx.glass(bx, by, total, 64, 34, Kx.grad(160, 0xB828125A, 0xC7160934));
        float x = bx + 8;
        for (int i = 0; i < bar.length; i++) {
            String id = "title-bar-" + i;
            boolean over = Kx.hover(id, x, by + 8, bw[i], 48);
            float hv = Kx.fade(id + "#h", over, .15f);
            if (i == 0) {
                Kx.shadow(x, by + 8, bw[i], 48, 24, 8, 22, 0x8C7C3AED);
                Kx.box(x, by + 8, bw[i], 48, 24, Kx.navOn(), 1, 0x66FFFFFF);
            }
            if (hv > 0) Kx.rect(x, by + 8, bw[i], 48, 24, (Math.round(hv * (i == 0 ? 0x2E : 0x1E)) << 24) | 0xFFFFFF);
            float tx = x + 20;
            Kx.text(bar[i], tx, by + 8 + 17, 14, 700, 0xFFFFFFFF);
            if (i == 0) Kx.chip(com.krovex.client.gui.kx.KxBind.menuChip(), tx + Kx.textW(bar[i], 14, 700) + 10, by + 8 + 12);
            if (Kx.area(id, x, by + 8, bw[i], 48)) barAction(bar[i]);
            x += bw[i] + 6;
        }
        Kx.endEnter();

        // ---------------- version chip + credits (bottom left)
        String ver = KxUpdateScreen.label();
        float vw = Kx.chip("Minecraft 1.21.11 · Fabric · Krovex " + ver, 48, H - 36 - 26, Kx.CHIP, 12);
        float crw = Kx.chipW("Credits", 12);
        if (Kx.hover("title-credits", 48 + vw + 8, H - 36 - 26, crw, 26)) Kx.tip("Copyright Mojang AB. Do not distribute! Credits and attribution", 48 + vw + 8, H - 62, false);
        Kx.chip("Credits", 48 + vw + 8, H - 36 - 26, Kx.CHIP, 12);
        if (Kx.area("title-credits", 48 + vw + 8, H - 36 - 26, crw, 26))
            openCredits();

    }

    /** Entrance like the design's .in / hand-off: opacity, 12px rise, scale .97, .5 s ease-out, after {@code delay}. */
    private static void enter(float t, float delay, float cx, float cy) {
        Kx.enter(t - delay, .5f, 12, .97f, cx, cy);
    }

    private boolean card(String id, String[] c, float x, float y, float w, float h, boolean primary) {
        boolean over = Kx.hover(id, x, y, w, h);
        float lift = Kx.fade(id + "#h", over, .15f);
        var m = Kx.c.getMatrices();
        m.pushMatrix();
        m.translate(0, Kx.px(-2 * lift));
        if (primary) {
            Kx.shadow(x, y, w, h, 30, 8, 22, 0x8C7C3AED);
            Kx.box(x, y, w, h, 30, Kx.navOn(), 1, 0x66FFFFFF);
        } else Kx.glass(x, y, w, h, 30);
        Kx.gloss(x, y, w, h, 30);
        if (lift > 0) Kx.rect(x, y, w, h, 30, (Math.round(lift * 0x26) << 24) | 0xFFFFFF);
        Kx.box(x + 26, y + 26, 56, 56, 18, Kx.solid(0x8C1A0B3D), 1, 0x59FFFFFF);
        Kx.icon(c[2], x + 26 + 14, y + 26 + 14, 28, 0xFFFFFFFF);
        Kx.head(c[0], x + 26, y + h - 26 - 20 - 6 - 30, 24, 500, 0xFFFFFFFF);
        Kx.text(c[1], x + 26, y + h - 26 - 20, 14, 600, 0xFFF3EEFF);
        m.popMatrix();
        return Kx.area(id, x, y, w, h);
    }

    /** Credits and attribution (vanilla's screen). */
    public void openCredits() { client.setScreen(new net.minecraft.client.gui.screen.option.CreditsAndAttributionScreen(this)); }

    /** 0 Singleplayer, 1 Multiplayer (with the disabled / banned checks), 2 Realms. */
    public void act(int card) {
        switch (card) {
            case 0 -> client.setScreen(new SelectWorldScreen(this));
            case 1 -> {
                Text why = multiplayerDisabled();
                if (why != null) { Kx.toastFailed(why.getString()); return; }
                client.setScreen(client.options.skipMultiplayerWarning ? new MultiplayerScreen(this) : new MultiplayerWarningScreen(this));
            }
            default -> client.setScreen(new RealmsMainScreen(this));
        }
    }

    /** Why this account cannot play online, or null. */
    public Text multiplayerDisabled() { return multiplayerDisabled(client); }

    /** The same words in the same order as Minecraft's own title screen: name ban, temporary ban, permanent ban, switched off. */
    public static Text multiplayerDisabled(MinecraftClient client) {
        if (client.isMultiplayerEnabled()) return null;
        if (client.isUsernameBanned()) return Text.translatable("title.multiplayer.disabled.banned.name");
        var banned = client.getMultiplayerBanDetails();
        if (banned == null) return Text.translatable("title.multiplayer.disabled");
        return Text.translatable(banned.expires() != null ? "title.multiplayer.disabled.banned.temporary" : "title.multiplayer.disabled.banned.permanent");
    }

    /** Krovex Menu, Options, Mods, Language, Accessibility; anything else quits the game. */
    public void barAction(String label) {
        switch (label) {
            case "Krovex Menu" -> client.setScreen(KxMenuScreen.open(this));
            case "Options" -> client.setScreen(new OptionsScreen(this, client.options));
            case "Mods" -> {
                try { client.setScreen((Screen) Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").getConstructor(Screen.class).newInstance(this)); }
                catch (ReflectiveOperationException | RuntimeException e) { Kx.toastFailed("Mod Menu could not be opened"); }
            }
            case "Language" -> client.setScreen(new LanguageOptionsScreen(this, client.options, client.getLanguageManager()));
            case "Accessibility" -> client.setScreen(new AccessibilityOptionsScreen(this, client.options));
            default -> client.scheduleStop();
        }
    }
}
