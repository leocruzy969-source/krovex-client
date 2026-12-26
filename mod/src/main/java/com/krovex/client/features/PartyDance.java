package com.krovex.client.features;

import com.krovex.client.gui.deck.DeckDanceHint;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.scoreboard.AbstractTeam;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Party dances: somebody near you dances (the last four emotes), one key joins in with the same dance. Everybody is in step
 * without any message, because a dance follows the clock on the wall ({@link EmoteDuo#wall}). Picture only, like every emote.
 * Only dancers you can really see are named: never somebody invisible, a spectator or a player behind a wall.
 */
public final class PartyDance {
    private PartyDance() {}

    public static KeyBinding KEY;
    /** Dancers this close count (blocks). */
    private static final double RANGE = 10;
    /** So many dancing together bring out the notes at their feet. */
    private static final int PARTY = 3;

    /** The dancers near you, nearest first, without yourself. */
    private static final List<PlayerEntity> NEAR = new ArrayList<>();
    /** Who was seen dancing when: only somebody new brings the note back, not the same one from behind a pillar. */
    private static final Map<UUID, Long> TOLD = new HashMap<>();
    private static int ticks;
    private static Object world;
    private static boolean broken;
    /** {@code company}: other players were there when your dance began. */
    private static boolean wasDancing, company;
    private static long lastBeat, wantUntil;
    // the note: until when the current one is worth reading, what was drawn last, how far it is faded in
    private static long hintUntil, sayUntil, lastFrame;
    private static String say = "", drawn = "";
    private static float shown;

    public static void register(KeyBinding.Category category) {
        KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.dance-along", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_SEMICOLON, category));
        HudRenderCallback.EVENT.register((context, counter) -> {
            if (broken) return;
            try { frame(context); } catch (RuntimeException e) { off(e); }
        });
    }

    private static void off(RuntimeException e) {
        broken = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Krovex dance along is off until the next start", e);
    }

    /** How many others are dancing near you, where you can see them. */
    public static int near(MinecraftClient mc) { return mc == null || mc.world == null ? 0 : NEAR.size(); }

    /** The line for the HUD, "" = nothing to say. */
    public static String hint() {
        if (System.nanoTime() < sayUntil) return say;
        if (NEAR.isEmpty()) return Emotes.dancing() && company && why().isEmpty() ? "Krovex players near you can dance along" : "";
        String who = name(NEAR.getFirst());
        int more = NEAR.size() - 1;
        if (Emotes.dancing()) return "Dancing with " + who + others(more);
        String key = KEY == null || KEY.isUnbound() ? "" : KEY.getBoundKeyLocalizedText().getString();
        if (more > 0) return who + others(more) + " are dancing" + (key.isEmpty() ? "" : ". Press " + key + " to dance along");
        return key.isEmpty() ? who + " is dancing" : "Press " + key + " to dance along with " + who;
    }

    private static String others(int more) { return more <= 0 ? "" : more == 1 ? " and 1 other" : " and " + more + " others"; }

    /** Why no dance can be shared at all, "" = it can. */
    private static String why() {
        return !Features.flag("capes", "online", true) ? "Turn on sharing in Cosmetics to dance together"
                : CapeSync.localOnly() ? "This account can't share dances" : "";
    }

    /** The name over the head; where the server hides that one, it is not told here either. */
    private static String name(PlayerEntity p) {
        var team = p.getScoreboardTeam();
        return team != null && team.getNameTagVisibilityRule() != AbstractTeam.VisibilityRule.ALWAYS ? "somebody" : p.getName().getString();
    }

    /** Every client tick, right after {@link Emotes#tick}. */
    public static void tick(MinecraftClient mc) {
        if (broken) return;
        try { step(mc); } catch (RuntimeException e) { off(e); }
    }

    private static void step(MinecraftClient mc) {
        boolean pressed = false;
        if (KEY != null) while (KEY.wasPressed()) pressed = true;
        if (world != mc.world || mc.player == null) {
            world = mc.world;
            NEAR.clear();
            TOLD.clear();
            wantUntil = hintUntil = sayUntil = 0;
            wasDancing = company = false;
        }
        if (mc.world == null || mc.player == null) return;
        long now = System.nanoTime();
        boolean dancing = Emotes.dancing();
        boolean fresh = false;
        if (pressed || ++ticks % 4 == 0) fresh = look(mc, now);
        else if (!NEAR.isEmpty()) NEAR.removeIf(p -> !shows(p));           // gone or out of sight since then
        if (fresh || dancing && !wasDancing) hintUntil = now + (dancing ? 3_500_000_000L : 8_000_000_000L);
        else if (wasDancing && !dancing) hintUntil = 0;                    // just stopped: nobody asks again at once
        if (dancing && !wasDancing) company = mc.world.getPlayers().stream().anyMatch(p -> p != mc.player && !(p instanceof PreviewActor));
        wasDancing = dancing;
        if (pressed && mc.currentScreen == null) {
            if (dancing) Emotes.stop();
            else if (NEAR.isEmpty()) tell(why().isEmpty() ? "Nobody near you is dancing" : why(), now);
            else wantUntil = now + 1_500_000_000L;
        }
        // pressed while still walking: it starts as soon as you stand
        if (wantUntil != 0) {
            if (now > wantUntil || NEAR.isEmpty() || mc.currentScreen != null) {
                if (now > wantUntil) tell("Stand still to dance", now);
                wantUntil = 0;
            }
            else if (Emotes.still(mc)) {
                wantUntil = 0;
                Emotes.play(Emotes.danceOf(NEAR.getFirst()));
            }
        }
        notes(mc);
    }

    private static void tell(String text, long now) {
        say = text;
        sayUntil = now + 2_000_000_000L;
    }

    /** Dancing, and there to be seen (never somebody invisible or a spectator). */
    private static boolean shows(PlayerEntity p) { return Emotes.danceOf(p) >= 0 && !p.isRemoved() && !p.isInvisible() && !p.isSpectator(); }

    /** Finds the dancers near you; true = one of them was not there for the last two minutes. */
    private static boolean look(MinecraftClient mc, long now) {
        NEAR.clear();
        if (!Emotes.anyDance()) return false;
        boolean fresh = false;
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player || p instanceof PreviewActor || !shows(p) || p.squaredDistanceTo(mc.player) > RANGE * RANGE || !mc.player.canSee(p)) continue;
            NEAR.add(p);
            Long before = TOLD.put(p.getUuid(), now);
            fresh |= before == null || now - before > 120_000_000_000L;
        }
        if (NEAR.size() > 1) NEAR.sort(Comparator.comparingDouble(p -> p.squaredDistanceTo(mc.player)));
        return fresh;
    }

    /** Three or more together: a coloured note at everybody's feet on every beat, the same colours on every PC. */
    private static void notes(MinecraftClient mc) {
        long beat = beat();
        if (beat == lastBeat) return;
        lastBeat = beat;
        boolean me = Emotes.dancing() && !mc.player.isInvisible() && !mc.player.isSpectator();
        if (NEAR.size() + (me ? 1 : 0) < PARTY || mc.isPaused()) return;
        if (me) note(mc, mc.player, beat);
        for (int i = 0; i < NEAR.size() && i < 16; i++) note(mc, NEAR.get(i), beat);
    }

    private static void note(MinecraftClient mc, PlayerEntity p, long beat) {
        int who = p.getUuid().hashCode() & 7;
        double a = (beat * 3 + who) * Math.PI / 4;
        // the first speed of a note particle is its colour (0..1)
        mc.world.addParticleClient(ParticleTypes.NOTE, p.getX() + Math.cos(a) * .55, p.getY() + .15, p.getZ() + Math.sin(a) * .55,
                Math.floorMod(beat * 5 + who * 3, 24L) / 24.0, 0, 0);
    }

    private static long beat() { return (long) Math.floor(EmoteDuo.wall() * 2); }

    private static void frame(DrawContext context) {
        long now = System.nanoTime();
        float dt = Math.min(.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null || mc.options.hudHidden) { shown = 0; return; }
        String text = now < sayUntil || now < hintUntil ? hint() : "";
        if (text.isEmpty() && shown <= 0) return;
        if (!text.isEmpty()) drawn = text;
        shown = Math.clamp(shown + (text.isEmpty() ? -dt : dt) / .22f, 0f, 1f);
        float on = NEAR.isEmpty() ? 0 : 1 - (float) (EmoteDuo.wall() * 2 - Math.floor(EmoteDuo.wall() * 2));
        DeckDanceHint.draw(context, drawn, EmoteDuo.soft(shown), on * on);
    }
}
