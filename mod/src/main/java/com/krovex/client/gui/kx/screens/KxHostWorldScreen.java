package com.krovex.client.gui.kx.screens;

import com.krovex.client.features.Friends;
import com.krovex.client.features.HostWorld;
import com.krovex.client.features.Party;
import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckHostWorld;
import com.krovex.client.gui.deck.DeckHostWorld.Person;
import com.krovex.client.gui.deck.DeckTheme;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.menu.KxMenuScreen;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.OpenToLanScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;
import net.minecraft.world.GameMode;

/** The Host World card ({@link HostWorld} does the work, {@link DeckHostWorld} draws it), opened from the Host World row of the pause menus. */
public final class KxHostWorldScreen extends Screen {
    /** The second press of a double click must not hit what the first one brought up. */
    private static final long QUICK_NS = 400_000_000L;
    private static final GameMode[] MODES = {GameMode.SURVIVAL, GameMode.CREATIVE, GameMode.ADVENTURE, GameMode.SPECTATOR};
    private static final String[] MODE_NAMES = {"Survival", "Creative", "Adventure", "Spectator"};

    private final Screen parent;
    private final DeckHostWorld window = new DeckHostWorld();
    private long openedAt, shownAt;
    private boolean drawn, hosting;

    private KxHostWorldScreen(Screen parent) {
        super(Text.literal("Host World"));
        this.parent = parent;
    }

    public static void open(Screen pause) { MinecraftClient.getInstance().setScreen(new KxHostWorldScreen(pause)); }

    @Override
    public void onDisplayed() {
        shownAt = System.nanoTime();
        if (openedAt == 0) openedAt = shownAt;
        drawn = false;
    }

    // ------------------------------------------------------------------ what is shown

    private DeckHostWorld.View view() {
        MinecraftClient mc = MinecraftClient.getInstance();
        var v = new DeckHostWorld.View();
        v.close = act(this::close);
        v.hosting = HostWorld.hosting();
        v.open = HostWorld.open();
        v.again = HostWorld.again();
        v.busy = HostWorld.starting() || HostWorld.closing();
        v.missing = v.hosting ? "" : HostWorld.missing();
        v.trouble = HostWorld.trouble().equals(v.missing) ? "" : HostWorld.trouble();
        if (!v.missing.isEmpty() && !Friends.on()) {
            v.fixLabel = "Friends";
            v.fix = act(() -> KxMenuScreen.open(this, "Friends"));
        }
        if (mc.getServer() != null) v.world = mc.getServer().getSaveProperties().getLevelName();
        v.who = HostWorld.who().ordinal();
        v.pickWho = i -> { Kx.blip(); HostWorld.who(HostWorld.Who.values()[i]); };
        v.whoLine = whoLine(HostWorld.who(), Friends.shareServer(), Party.inParty(), v.hosting);
        v.modes = MODE_NAMES;
        for (int i = 0; i < MODES.length; i++) if (MODES[i] == HostWorld.mode()) v.mode = i;
        v.pickMode = i -> { Kx.blip(); HostWorld.mode(MODES[i]); };
        v.cheats = HostWorld.cheats();
        v.cheatsPress = act(() -> HostWorld.cheats(!HostWorld.cheats()));
        v.max = HostWorld.max();
        v.pickMax = n -> { Kx.blip(); HostWorld.max(n); };
        v.start = act(HostWorld::start);
        v.stop = act(HostWorld::stop);
        boolean opened = mc.getServer() == null || mc.getServer().isRemote();
        v.lan = opened ? null : act(() -> mc.setScreen(new OpenToLanScreen(this)));
        if (v.hosting) people(v);
        return v;
    }

    /** What the choice means, in one line. */
    static String whoLine(HostWorld.Who who, boolean shown, boolean party, boolean hosting) {
        return switch (who) {
            case FRIENDS -> shown ? "Your friends see a Join button next to your name." : "Your friends don't see where you play, so invite them.";
            case PARTY -> party ? "Everybody in your party gets an invite." : "You are not in a party. Start one on the Friends page.";
            case INVITED -> hosting ? "Only friends you invite here can join." : "After you start, invite the friends you want.";
        };
    }

    private static void people(DeckHostWorld.View v) {
        Set<String> in = new HashSet<>();
        for (HostWorld.Guest g : HostWorld.guests()) {
            in.add(g.uuid());
            v.guests.add(new Person(g.uuid(), g.name(), skin(g.uuid()), g.playing() ? "Playing" : "Joining\u2026", g.playing(), "Remove", act(() -> HostWorld.kick(g.uuid()))));
        }
        for (Friends.Friend f : Friends.friends()) {
            String id = f.uuid().replace("-", "");
            if (!f.mutual() || !f.online() || in.contains(id)) continue;
            boolean asked = HostWorld.invited(id);
            String line = f.offline() ? "Offline account, can't join" : f.server().isEmpty() ? "Online" : com.krovex.client.features.FriendWorld.line(f.server());
            v.friends.add(new Person(id, f.name(), skin(id), line, true, f.offline() ? null : asked ? "Invited" : "Invite", asked || !v.open ? null : act(() -> HostWorld.invite(id, f.name()))));
        }
    }

    /** A player's skin; the default one until Mojang answered. */
    static SkinTextures skin(String plain) {
        try {
            UUID id = UUID.fromString(plain.replace("-", "").replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
            try { return MinecraftClient.getInstance().getPlayerSkinCache().get(ProfileComponent.ofDynamic(id)).getTextures(); }
            catch (RuntimeException e) { return DefaultSkinHelper.getSkinTextures(id); }
        } catch (IllegalArgumentException e) { return null; }                  // a damaged id: a drawn letter
    }

    /** The click with its sound. */
    private static Runnable act(Runnable r) { return () -> { Kx.blip(); r.run(); }; }

    // ------------------------------------------------------------------ frame

    @Override public void render(DrawContext context, int mouseX, int mouseY, float delta) { KxHost.render(this, context, mouseX, mouseY, 900f, this::ui); }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        backdrop(this::applyBlur);
        if (hosting != HostWorld.hosting()) { hosting = !hosting; openedAt = System.nanoTime(); }       // the other card comes in
        deck(() -> window.frame(view(), (System.nanoTime() - openedAt) / 1e9f));
        drawn = true;
    }

    /** The world, soft and darker; in the menus the page every Krovex screen has. */
    static void backdrop(java.util.function.Consumer<DrawContext> blur) {
        if (MinecraftClient.getInstance().world == null) KxHost.background(.45f);
        if (!KxPrefs.get().reduceBlur) {
            Kx.c.createNewRootLayer();                                         // only finished layers are blurred
            try { blur.accept(Kx.c); } catch (IllegalStateException e) { }     // a frame can be blurred once: another mod already did
        }
        Kx.rect(0, 0, Kx.W, Kx.H, 0, 0x73060810);
    }

    static void deck(Runnable draw) {
        DeckTheme.refresh();
        DeckGfx.setFrameExtraLeft(0);
        float g = Math.max(1e-3f, Kx.guiScale());
        DeckGfx.begin(Kx.c, Kx.mx * Kx.u / g, Kx.my * Kx.u / g);
        try { draw.run(); } finally { DeckGfx.end(); }
    }

    // ------------------------------------------------------------------ input

    @Override public boolean shouldPause() { return parent == null || parent.shouldPause(); }
    @Override public void removed() { window.closed(); }
    @Override public void close() { MinecraftClient.getInstance().setScreen(MinecraftClient.getInstance().world == null ? null : parent); }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        // before the first frame the hits are still those of the screen before this one
        if (click.button() == 0 && drawn && System.nanoTime() - shownAt > QUICK_NS) DeckHits.press();
        return true;
    }

    @Override public boolean mouseReleased(Click click) { return true; }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { window.wheel((float) v); return true; }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (!window.key(input) && input.key() == 256) close();
        return true;
    }
}
