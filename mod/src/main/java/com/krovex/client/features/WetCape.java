package com.krovex.client.features;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.math.BlockPos;

/**
 * "Wet in the rain" (Cosmetics, flag "wet" on the capes module state, default OFF): a Krovex cape standing in the rain
 * soaks up over a few seconds (darker, a little blue, hangs heavier) and dries again over about 20 seconds. Only how
 * you see capes; nothing is sent. Used by KrovexWavyCapeMixin, so it applies to Krovex capes drawn wavy.
 */
public final class WetCape {
    private WetCape() {}

    private static final Map<Integer, float[]> WET = new HashMap<>();   // entity id -> {wetness, last time in ms}

    /** 0 (dry) .. 1 (soaked) for the player in {@code state}; 0 while the setting is off. */
    public static float wetness(PlayerEntityRenderState state) {
        if (!Features.flag("capes", "wet", false)) { if (!WET.isEmpty()) WET.clear(); return 0; }
        var mc = MinecraftClient.getInstance();
        if (mc.world == null) return 0;
        boolean rain;
        try { rain = mc.world.hasRain(BlockPos.ofFloored(state.x, state.y + 1.6, state.z)); }
        catch (RuntimeException e) { rain = false; }
        long now = System.currentTimeMillis();
        float[] w = WET.computeIfAbsent(state.id, k -> new float[] {0, now});
        float dt = Math.min(1f, (now - w[1]) / 1000f);
        w[1] = now;
        w[0] = rain ? Math.min(1, w[0] + dt / 3f) : Math.max(0, w[0] - dt / 20f);
        if (WET.size() > 256) WET.clear();
        return w[0];
    }

    /** Vertex colour for the cape: white when dry, darker and slightly blue when soaked. */
    public static int tint(float wet) {
        if (wet <= 0) return 0xFFFFFFFF;
        int r = Math.round(255 * (1 - .5f * wet)), g = Math.round(255 * (1 - .45f * wet)), b = Math.round(255 * (1 - .32f * wet));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
