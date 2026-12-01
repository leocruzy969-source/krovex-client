package com.krovex.client.gui.kx.screens;

import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.screen.ProgressScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Screens opened by "/krovexui preview <name>" so their look can be checked in game without the real event. */
public final class KxPreview {
    private KxPreview() {}

    public static Screen make(String which, Screen back) {
        return switch (which) {
            case "loading" -> new MessageScreen(Text.translatable("menu.savingLevel"));
            case "progress" -> {
                ProgressScreen p = new ProgressScreen(false);
                p.setTitle(Text.translatable("menu.loadingLevel"));
                p.setTask(Text.translatable("menu.working"));
                p.progressStagePercentage(42);
                yield p;
            }
            case "disconnected" -> new DisconnectedScreen(back, Text.translatable("disconnect.lost"),
                    Text.literal("Preview: this is where the reason given by the server is shown."));
            case "update-downloading" -> new KxUpdateScreen(KxUpdateScreen.State.DOWNLOADING, back);
            case "update-ready" -> new KxUpdateScreen(KxUpdateScreen.State.READY, back);
            case "update-updated" -> new KxUpdateScreen(KxUpdateScreen.State.UPDATED, back);
            case "update-failed" -> new KxUpdateScreen(KxUpdateScreen.State.FAILED, back);
            case "crash" -> {
                try {
                    java.nio.file.Path f = java.nio.file.Files.createTempFile("krovex-crash-preview", ".txt");
                    java.nio.file.Files.writeString(f, "---- Minecraft Crash Report ----\nTime: preview\nDescription: Preview of the Krovex crash screen\n\n"
                            + "java.lang.RuntimeException: Preview only, nothing crashed\n\tat com.example.Preview.run(Preview.java:1)\n");
                    f.toFile().deleteOnExit();
                    yield new KxCrashScreen(f, back);
                } catch (java.io.IOException e) { yield back; }
            }
            default -> back;
        };
    }
}
