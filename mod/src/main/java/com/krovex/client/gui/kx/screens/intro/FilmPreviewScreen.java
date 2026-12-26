package com.krovex.client.gui.kx.screens.intro;

import com.krovex.client.gui.kx.KxPrefs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * Shows a loading screen film from the settings, with about 3 s of pretended loading. Any key or click goes back, and so does
 * the end of the film. It has its own player: the real launch intro is not touched.
 */
public final class FilmPreviewScreen extends Screen {
    private static final float LOADING = 3f;

    private final Screen parent;
    private final FilmPlayer film;
    private long lastNanos;
    private float time;
    private boolean over;

    private FilmPreviewScreen(Screen parent, FilmPlayer film) {
        super(Text.literal("Loading screen"));
        this.parent = parent;
        this.film = film;
    }

    /** Plays the film {@code key} and comes back to {@code parent}. False = there is nothing to show (Classic, or its files are missing). */
    public static boolean open(Screen parent, String key) {
        if (!IntroStyle.valid(key) || IntroStyle.CLASSIC.equals(key)) return false;
        FilmPlayer film;
        try { film = FilmPlayer.open(key, KxPrefs.get().reduceAnimations); }
        catch (RuntimeException | LinkageError | OutOfMemoryError e) { return false; }
        if (film == null) return false;
        MinecraftClient.getInstance().setScreen(new FilmPreviewScreen(parent, film));
        return true;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xFF070A14);
        if (over) return;
        long now = System.nanoTime();
        float took = lastNanos == 0 ? 0 : (now - lastNanos) / 1e9f;
        lastNanos = now;
        time += Math.min(.1f, took);
        // loading comes in uneven steps, like the real one
        float share = Math.min(1, time / LOADING), step = share * 5 % 1;
        float loading = Math.min(1, ((int) (share * 5) + step * step) / 5);
        try { over = !film.draw(context, took, loading, time >= LOADING) || film.clock().done(); }
        catch (RuntimeException | LinkageError | OutOfMemoryError e) {
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Loading screen preview stopped: {}", e.toString());
            over = true;
        }
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    /** Not from render: a screen must not change in the middle of a frame. */
    @Override public void tick() { if (over) close(); }

    @Override public boolean mouseClicked(Click click, boolean doubled) { close(); return true; }
    @Override public boolean keyPressed(KeyInput input) { close(); return true; }
    @Override public void close() { if (client != null) client.setScreen(parent); }
    @Override public void removed() { film.close(); }
}
