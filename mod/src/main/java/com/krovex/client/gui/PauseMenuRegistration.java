package com.krovex.client.gui;

import net.fabricmc.api.ClientModInitializer;

/**
 * Formerly swapped vanilla's pause screen for {@link EscapeMenuScreen} and restyled Options with {@link OptionsStyle}.
 * Since the GUI rebuild both are Krovex screens chosen by the Custom menu setting (KxSwap: KxPauseScreen,
 * KxOptionsScreen); the old classes stay in the source but are no longer used. Kept as an entrypoint so the
 * fabric.mod.json entry stays valid.
 */
public final class PauseMenuRegistration implements ClientModInitializer {
    @Override
    public void onInitializeClient() { }
}
