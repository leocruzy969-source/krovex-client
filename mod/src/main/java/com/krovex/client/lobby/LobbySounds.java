package com.krovex.client.lobby;

import com.krovex.client.features.Outfits;
import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;

/**
 * The quiet sounds of the lobby: Minecraft's own, in the UI category, off with KxPrefs.lobbySounds. Render thread.
 * Minecraft's recordings differ a lot in loudness (the bell is stored twelve times louder than the rest), so each volume here
 * is chosen after measuring its file: at 1 they all sound about equally loud, steps clearly quieter.
 */
public final class LobbySounds {
    private LobbySounds() {}

    /** STEP sounds like the ground of the place, PET like the pet you wear, BLAST has some crackle after it. */
    public enum Sound {
        STEP(SoundEvents.BLOCK_GRASS_STEP, .30f, 1, .12f), STIR(SoundEvents.BLOCK_CAMPFIRE_CRACKLE, 1, 1, .10f), SWITCH(SoundEvents.BLOCK_COPPER_BULB_TURN_ON, .70f, 1, 0),
        BELL(SoundEvents.BLOCK_BELL_USE, .045f, 1, 0), NOTE(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), .15f, 1, 0), SIT(SoundEvents.BLOCK_WOOL_FALL, .25f, .9f, .06f),
        HIT(SoundEvents.ENTITY_ARMOR_STAND_HIT, .13f, 1, .10f), SWING(SoundEvents.ENTITY_PLAYER_ATTACK_WEAK, .15f, 1, .08f), LAUNCH(SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, .25f, 1, .06f),
        BLAST(SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST_FAR, .50f, 1, .08f), THROW(SoundEvents.ENTITY_SNOWBALL_THROW, .12f, .55f, .06f), SNOW(SoundEvents.BLOCK_SNOW_BREAK, .50f, 1, .10f),
        LEAVES(SoundEvents.BLOCK_CHERRY_LEAVES_BREAK, .90f, 1, .10f), PET(SoundEvents.ENTITY_ALLAY_ITEM_GIVEN, .80f, 1, .06f);

        private final SoundEvent event;
        private final float volume, pitch, vary;            // vary = how much the pitch differs from time to time
        private long last;

        Sound(SoundEvent event, float volume, float pitch, float vary) {
            this.event = event;
            this.volume = volume;
            this.pitch = pitch;
            this.vary = vary;
        }
    }

    public static void play(Sound s) { play(s, 1, 1); }

    /** What one walks on in the place that is shown. */
    private static SoundEvent ground = SoundEvents.BLOCK_STONE_STEP;
    private static float loud = .08f;

    /** Another place is on screen: steps sound like its ground. */
    static void enter(LobbyScene scene) {
        switch (scene.key) {
            case "campfire", "cherry" -> ground(Sound.STEP.event, Sound.STEP.volume);
            case "village" -> ground(SoundEvents.BLOCK_SNOW_STEP, .10f);
            case "cave" -> ground(SoundEvents.BLOCK_MOSS_STEP, .20f);
            default -> {                                     // the arena and most spawns; what drifts in the air tells of snow or grass
                if (scene.air.equals("snow")) ground(SoundEvents.BLOCK_SNOW_STEP, .10f);
                else if (scene.air.equals("petals") || scene.air.equals("leaves") || scene.air.equals("fireflies")) ground(Sound.STEP.event, Sound.STEP.volume);
                else ground(SoundEvents.BLOCK_STONE_STEP, .08f);
            }
        }
    }

    private static void ground(SoundEvent step, float volume) {
        ground = step;
        loud = volume;
    }

    /** {@code volume} and {@code pitch} 1 = as usual. */
    public static void play(Sound s, float volume, float pitch) {
        if (!KxPrefs.get().lobbySounds) return;
        long now = System.nanoTime();
        if (s.last != 0 && now - s.last < 45_000_000L) return;      // two at once are only louder
        s.last = now;
        SoundManager out = MinecraftClient.getInstance().getSoundManager();
        float by = pitch * (1 + s.vary * ((float) Math.random() - .5f));
        switch (s) {
            case STEP -> play(out, ground, loud * volume, by, 0);
            case PET -> pet(out, volume, by);
            case BLAST -> {
                play(out, s.event, s.volume * volume, s.pitch * by, 0);
                play(out, SoundEvents.ENTITY_FIREWORK_ROCKET_TWINKLE_FAR, .14f * volume, by, 14);
            }
            default -> play(out, s.event, s.volume * volume, s.pitch * by, 0);
        }
    }

    private static void pet(SoundManager out, float volume, float pitch) {
        switch (Outfits.PET_KEYS[Outfits.myPet()]) {
            case "slime" -> play(out, SoundEvents.ENTITY_SLIME_SQUISH_SMALL, .35f * volume, pitch, 0);
            case "cat" -> play(out, SoundEvents.ENTITY_CAT_PURREOW, .90f * volume, pitch, 0);
            case "bird" -> play(out, SoundEvents.ENTITY_PARROT_AMBIENT, .30f * volume, pitch, 0);
            case "robot" -> play(out, SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), .10f * volume, 1.6f * pitch, 0);
            case "minik" -> play(out, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), .40f * volume, 1.4f * pitch, 0);
            case "dragon" -> play(out, SoundEvents.ENTITY_ENDER_DRAGON_GROWL, .05f * volume, 1.9f * pitch, 0);
            case "bee" -> play(out, SoundEvents.ENTITY_BEE_POLLINATE, .90f * volume, 1.2f * pitch, 0);
            case "fox" -> play(out, SoundEvents.ENTITY_FOX_AMBIENT, .40f * volume, 1.1f * pitch, 0);
            case "penguin" -> play(out, SoundEvents.ENTITY_CHICKEN_AMBIENT, .45f * volume, 1.4f * pitch, 0);
            case "duck" -> play(out, SoundEvents.ENTITY_CHICKEN_AMBIENT, .45f * volume, .8f * pitch, 0);
            default -> play(out, Sound.PET.event, Sound.PET.volume * volume, pitch, 0);
        }
    }

    private static void play(SoundManager out, SoundEvent event, float volume, float pitch, int ticks) {
        var sound = PositionedSoundInstance.ui(event, pitch, volume);
        if (ticks > 0) out.play(sound, ticks); else out.play(sound);
    }
}
