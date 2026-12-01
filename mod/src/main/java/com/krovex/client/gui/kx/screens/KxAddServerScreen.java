package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.AddServerScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;

import java.util.List;

/**
 * Krovex Add Server / Edit Server screen (design/new-gui/AddServer.dc.html). It IS vanilla's AddServerScreen with the
 * same callback and ServerInfo, so Done saves exactly like vanilla and Cancel returns to the server list.
 */
public final class KxAddServerScreen extends AddServerScreen implements KxSwap.Custom {
    private final Screen back;
    private final Text titleText;
    private final BooleanConsumer callback;
    private final ServerInfo server;
    private final long openedAt = System.nanoTime();

    private KxAddServerScreen(Screen parent, Text title, BooleanConsumer callback, ServerInfo server) {
        super(parent, title, callback, server);
        this.back = parent;
        this.titleText = title;
        this.callback = callback;
        this.server = server;
    }

    /** The Krovex version of a vanilla AddServerScreen (same parent, title, callback and server). */
    public static Screen of(AddServerScreen s) {
        BooleanConsumer cb = KxHost.field(s, BooleanConsumer.class);
        ServerInfo info = KxHost.field(s, ServerInfo.class);
        if (cb == null || info == null) return s;
        return new KxAddServerScreen(KxHost.parentOf(s), s.getTitle(), cb, info);
    }

    @Override public Screen vanilla() { return new AddServerScreen(back, titleText, callback, server); }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        KxHost.render(this, context, mouseX, mouseY, 900f, this::ui);
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    private void ui() {
        float t = (System.nanoTime() - openedAt) / 1e9f;
        KxHost.background(.45f);
        float px = 440 + KxHost.ox(), pw = 560, pad = 26, ph = pad + 54 + 14 + 68 + 14 + 68 + 14 + 46 + 20 + 52 + pad;
        float py = 200;
        Kx.enter(t, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, w = pw - 2 * pad, y = py + pad;
        KxHost.title(getTitle().getString(), "Save a server to your list", x, y);
        y += 54 + 14;
        List<ClickableWidget> ws = KxHost.widgets(this);
        List<TextFieldWidget> fs = KxHost.fields(ws);
        if (fs.size() >= 2) {
            KxHost.bind(fs.get(0), "add-name", "Server Name", Text.translatable("selectServer.defaultName").getString(), x, y, w);
            y += 68 + 14;
            KxHost.bind(fs.get(1), "add-address", "Server Address", "Enter the address", x, y, w);
            y += 68 + 14;
        }
        ClickableWidget packs = KxHost.find(ws, "manageServer.resourcePack");
        if (KxHost.optionRow("add-packs", "Server Resource Packs", KxHost.valueOf(packs), x, y, w, KxHost.active(packs))) KxHost.press(packs);
        if (Kx.rightClickOn("add-packs", x, y, w, 46)) KxHost.press(packs, true);
        y += 46 + 20;
        ClickableWidget done = KxHost.find(ws, "gui.done"), cancel = KxHost.find(ws, "gui.cancel");
        float bw = (w - 10) / 2;
        if (KxHost.btn("add-done", "Done", x, y, bw, 52, true, KxHost.active(done))) KxHost.press(done);
        if (KxHost.btn("add-cancel", "Cancel", x + bw + 10, y, bw, 52, false, KxHost.active(cancel))) KxHost.press(cancel);
        Kx.endEnter();
        KxCorner.draw(this);
    }

    @Override public boolean mouseClicked(Click click, boolean doubled) { return KxHost.click(click); }
    @Override public boolean mouseReleased(Click click) { return KxHost.release(click); }
    @Override public boolean mouseScrolled(double x, double y, double h, double v) { return KxHost.scroll(v); }
    @Override public boolean mouseDragged(Click click, double dx, double dy) { return true; }
    @Override public boolean charTyped(CharInput input) { return KxHost.chars(input); }

    @Override
    public boolean keyPressed(KeyInput input) {
        if ((input.key() == 257 || input.key() == 335) && !Kx.confirmOpen()) {
            Kx.clearFocus();
            KxHost.press(this, "gui.done");
            return true;
        }
        if (input.key() == 258 && !Kx.confirmOpen()) return true;     // Tab: fields are focused by clicking
        return KxHost.key(input, this::close);
    }
}
