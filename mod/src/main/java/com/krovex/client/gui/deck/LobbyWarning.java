package com.krovex.client.gui.deck;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerWarningScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.DirectionalLayoutWidget;
import net.minecraft.client.gui.widget.LayoutWidget;
import net.minecraft.screen.ScreenTexts;

/** Minecraft's own online play warning, going on to {@code then} instead of its server list. */
public final class LobbyWarning extends MultiplayerWarningScreen {
    private final Runnable then;

    LobbyWarning(Screen parent, Runnable then) {
        super(parent);
        this.then = then;
    }

    @Override protected LayoutWidget getLayout() {
        DirectionalLayoutWidget row = DirectionalLayoutWidget.horizontal().spacing(8);
        row.add(ButtonWidget.builder(ScreenTexts.PROCEED, b -> {
            if (checkbox.isChecked()) {
                client.options.skipMultiplayerWarning = true;
                client.options.write();
            }
            then.run();
        }).build());
        row.add(ButtonWidget.builder(ScreenTexts.BACK, b -> close()).build());
        return row;
    }
}
