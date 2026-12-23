package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.fog.FogData;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.world.World;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.Vector4f;

/**
 * Dimension Fog: distance and colour of the normal air fog, per dimension (Overworld, Nether, End). Only the
 * atmospheric fog is changed: water, lava, powder snow, blindness and darkness fog stay vanilla, because the game picks
 * exactly one fog kind per frame and the atmospheric one only runs when none of those apply.
 *
 * <p>How: after AtmosphericFogModifier.applyStartEndModifier the environmental fog in the FogData is scaled
 * ({@link #applyAtmospheric}) and the factor left in {@link #pending}; FogRenderer.applyFog then sets the render distance
 * fog, which {@link #applyRenderDistance} scales in the same FogData before the game or Sodium reads it. Distance 0% = fog
 * off: every distance is pushed far out. Where another mod removed the fog, 100% and more leave it removed, and less than
 * 100% counts from Minecraft's own numbers. Colour: FogRenderer.getFogColor (end), only while no Krovex sky is active (a
 * sky's horizon colour wins).
 */
public final class DimensionFog {
    private DimensionFog() {}

    public static final String ID = "dimension-fog";
    /** Value-key prefixes per dimension: Overworld, Nether, End. */
    public static final String[] DIMS = {"ow", "nether", "end"};
    public static final String[] COLOURS = ModuleColour.withCustom("Vanilla", "Theme colour", "Black", "White", "Grey",
            "Blue", "Red", "Purple", "Orange", "Green");
    /** RGB of the plain colours, from index 2 (Black) on. */
    private static final int[] RGB = {0x050507, 0xF2F4F8, 0x8A8F99, 0x5B8CFF, 0xB0302A, 0x7A4FD8, 0xE07A2E, 0x4FB86A};
    /** "Far away" for fog off: past any render distance. */
    private static final float FAR = 1_000_000f;
    /** A fog further away than this is no fog: another mod (No Fog, Sodium Extra) switched it off. */
    private static final float GONE = 100_000f;
    /** Sodium Extra hides its fog shape in both render distance numbers: up to three times this on top of them. */
    private static final float SHAPE = 1_048_576f;

    /** Factor from the atmospheric pass of this frame for the render distance fog; NaN = leave vanilla. */
    private static float pending = Float.NaN;

    /** 0 Overworld, 1 Nether, 2 End, -1 any other dimension (left vanilla). */
    public static int dim(World world) {
        if (world == null || !Features.on(ID)) return -1;
        var key = world.getRegistryKey();
        if (key == World.OVERWORLD) return 0;
        if (key == World.NETHER) return 1;
        if (key == World.END) return 2;
        return -1;
    }

    /** Distance factor 0..2 for a dimension (1 = vanilla, 0 = off). */
    private static float factor(int d) {
        return (float) Math.clamp(Features.value(ID, DIMS[d] + "dist", 1), 0, 2);
    }

    /** How far this world's own fog is moved right now: 1 = vanilla, 0 = no fog. */
    public static float distance(World world) {
        int d = dim(world);
        return d < 0 ? 1 : factor(d);
    }

    /** After the atmospheric fog modifier (and what other mods did to it): scale the environmental fog. */
    public static void applyAtmospheric(FogData fog, Camera camera, ClientWorld world, float viewDistance, float tickProgress) {
        pending = Float.NaN;
        int d = dim(world);
        if (d < 0 || fog == null) return;
        float f = factor(d);
        if (Math.abs(f - 1) < .005f) return;
        pending = f;
        if (f <= .005f) {
            fog.environmentalStart = FAR;
            fog.environmentalEnd = FAR;
            fog.cloudEnd = FAR;
            return;
        }
        if (f < 1) bringBack(fog, camera, viewDistance, tickProgress);
        if (fog.environmentalEnd < GONE) {
            fog.environmentalStart *= f;
            fog.environmentalEnd *= f;
        }
        if (fog.cloudEnd < GONE) fog.cloudEnd *= f;
        if (f < 1) fog.skyEnd *= f;
    }

    /** Gives every distance another mod switched off Minecraft's own number again (AtmosphericFogModifier), to count from. */
    private static void bringBack(FogData fog, Camera camera, float viewDistance, float tickProgress) {
        var here = camera.getEnvironmentAttributeInterpolator();
        if (fog.environmentalEnd > GONE) {
            fog.environmentalStart = here.get(EnvironmentAttributes.FOG_START_DISTANCE_VISUAL, tickProgress);
            fog.environmentalEnd = here.get(EnvironmentAttributes.FOG_END_DISTANCE_VISUAL, tickProgress);
        }
        if (fog.skyEnd > GONE) fog.skyEnd = Math.min(viewDistance, here.get(EnvironmentAttributes.SKY_FOG_END_DISTANCE_VISUAL, tickProgress));
        if (fog.cloudEnd > GONE) {
            fog.cloudEnd = Math.min(MinecraftClient.getInstance().options.getCloudRenderDistance().getValue() * 16,
                    here.get(EnvironmentAttributes.CLOUD_FOG_END_DISTANCE_VISUAL, tickProgress));
        }
    }

    /** The render distance fog, once per frame: all of it is set in {@code fog} and nobody has read it yet. */
    public static void applyRenderDistance(FogData fog, int viewDistance) {
        float f = pending;
        pending = Float.NaN;
        if (Float.isNaN(f)) return;
        if (f <= .005f) {
            fog.renderDistanceStart = FAR;
            fog.renderDistanceEnd = FAR;
            return;
        }
        float shape = fog.renderDistanceEnd < 4 * SHAPE ? (float) Math.floor(fog.renderDistanceEnd / SHAPE) * SHAPE : 0;
        float start = fog.renderDistanceStart - shape, end = fog.renderDistanceEnd - shape;
        if (end > GONE) {
            if (f > 1) return;
            end = viewDistance * 16;                               // the same two lines as in FogRenderer.applyFog
            start = end - Math.clamp(end / 10, 4, 64);
        }
        fog.renderDistanceStart = shape + start * f;
        fog.renderDistanceEnd = shape + end * f;
    }

    /** The fog colour, or null to keep vanilla. Only for the normal air fog. */
    public static Vector4f colour(Camera camera, ClientWorld world, Vector4f vanilla) {
        int d = dim(world);
        if (d < 0 || camera == null || vanilla == null) return null;
        Entity e = camera.getFocusedEntity();
        if (e instanceof LivingEntity le && (le.hasStatusEffect(StatusEffects.BLINDNESS) || le.hasStatusEffect(StatusEffects.DARKNESS))) return null;
        int i = (int) Math.clamp(Math.round(Features.value(ID, DIMS[d] + "colour", 0)), 0, COLOURS.length - 1);
        if (i == 0) return null;
        int rgb;
        if (i == 1) rgb = Features.accent() & 0xFFFFFF;
        else if (ModuleColour.isCustom(COLOURS, i)) rgb = (int) Math.round(Features.value(ID, DIMS[d] + "custom", ModuleColour.DEF)) & 0xFFFFFF;
        else rgb = RGB[Math.min(i - 2, RGB.length - 1)];
        float k = 1;
        if (d == 0) {
            // follow day / night / rain: vanilla's own brightness (a clear day is about 1, night about 0.1)
            float max = Math.max(vanilla.x, Math.max(vanilla.y, vanilla.z));
            k = Math.clamp(max / .75f, .12f, 1f);
        }
        return new Vector4f((rgb >> 16 & 255) / 255f * k, (rgb >> 8 & 255) / 255f * k, (rgb & 255) / 255f * k, vanilla.w);
    }
}
