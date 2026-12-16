package com.krovex.client.gui.kx;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/**
 * Base of every purple glass screen. BACK RULE: every screen remembers the screen it was opened from ({@link #parent})
 * and Done / Back / Cancel / Close / Escape all go back there, never to a fixed screen.
 * Draws the real background blur behind the panels (vanilla's menu blur of what is behind the screen), unless
 * Reduce blur is on, then hands the frame to {@link #ui()} in design units.
 */
public abstract class KxScreen extends Screen {
    protected final Screen parent;
    /** When this screen was opened (entrance animations count from here). */
    protected long openedAt = System.nanoTime();
    /** Design height the window maps to (the 1280 x 720 designs). */
    protected float layoutHeight = 720f;

    protected KxScreen(Text title, Screen parent) {
        super(title);
        this.parent = parent;
    }

    /** Seconds since the screen opened. */
    protected float age() { return (System.nanoTime() - openedAt) / 1e9f; }

    /** Draws the screen; called between Kx.begin and Kx.end, in design units. */
    protected abstract void ui();

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        drawBackdrop(context, mouseX, mouseY, delta);
        Kx.begin(context, mouseX, mouseY, layoutHeight);
        try {
            if (Kx.confirmOpen()) Kx.modalComing();
            ui();
            Kx.drawConfirm();
        } finally {
            Kx.end();
        }
    }

    /** The part behind the panels: the blurred world (or whatever is behind), or a solid dim with Reduce blur. */
    protected void drawBackdrop(DrawContext context, int mouseX, int mouseY, float delta) {
        if (client != null && client.world != null) {
            if (!KxPrefs.get().reduceBlur) context.applyBlur();
            context.fill(0, 0, width, height, Kx.themed(0x3812072B));
        } else {
            renderPanoramaBackground(context, delta);
            if (!KxPrefs.get().reduceBlur) context.applyBlur();
        }
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // drawn in render() so the blur happens exactly once per frame, below our panels
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        Kx.mousePressed(click.x(), click.y(), click.button());
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        Kx.mouseReleased(click.x(), click.y(), click.button());
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        Kx.scrolled(vertical);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (KxBind.capturing() && !Kx.confirmOpen()) {
            KxBind.key(input.key());
            return true;
        }
        if (input.key() == 256) {
            if (Kx.confirmOpen()) { Kx.key(256, input.modifiers()); return true; }
            if (Kx.hasFocus()) { Kx.clearFocus(); return true; }
            if (onEscape()) return true;
            close();
            return true;
        }
        Kx.key(input.key(), input.modifiers());
        return true;
    }

    /** Escape was pressed with nothing focused: return true to handle it (close a sub-page); false closes the screen. */
    protected boolean onEscape() { return false; }

    @Override
    public boolean charTyped(CharInput input) {
        if (input.isValidChar()) Kx.typed(input.asString());
        return true;
    }

    /** BACK RULE: go back to where this screen was opened from. */
    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() { return parent == null || parent.shouldPause(); }
}
