package com.krovex.client.features;

import net.minecraft.world.World;

/**
 * Weather Changer module: the weather you SEE (rain or snow falling, dark sky, fog) is the one picked here. Only the
 * picture changes: World.isRaining() / isThundering() keep answering with the real weather (see the mixin), so nothing
 * the game predicts from weather (a Riptide trident, for one) behaves differently from the server.
 */
public final class WeatherChanger {
    private WeatherChanger() {}

    public static final String ID = "weather-changer";
    public static final String[] NAMES = {"Clear", "Rain", "Thunder", "Snow"};

    /** -1 = show the real weather; otherwise an index into NAMES. Client worlds with an open sky only. */
    public static int forced(World world) {
        if (world == null || !world.isClient() || !Features.on(ID)) return -1;
        var dimension = world.getDimension();
        if (!dimension.hasSkyLight() || dimension.hasCeiling()) return -1;
        return (int) Math.clamp(Math.round(Features.value(ID, "weather", 0)), 0, NAMES.length - 1);
    }
}
