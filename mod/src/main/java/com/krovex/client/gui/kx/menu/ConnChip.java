package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.CapeSync;
import com.krovex.client.gui.kx.Kx;

/** The small "Connected / Not connected to Krovex" chip on the Cosmetics and Friends pages, with the reason on hover. */
final class ConnChip {
    private ConnChip() {}

    static final float H = 32;

    /** Width the chip will take. */
    static float width() { return Kx.textW(CapeSync.connectionLabel(), Kx.sz(12), 700) + 40; }

    /** Draws the chip with its right edge at {@code right}; also starts a sign-in when none was tried yet. */
    static void draw(String id, float right, float y) {
        CapeSync.wakeSignIn();
        CapeSync.Conn c = CapeSync.connection();
        String label = CapeSync.connectionLabel();
        float w = width(), x = right - w;
        int dot = switch (c) {
            case CONNECTED -> 0xFF4ADE80;
            case CONNECTING -> 0xFFFBBF24;
            case NOT_CONNECTED -> 0xFFF87171;
            default -> 0xFF9CA3AF;
        };
        int edge = c == CapeSync.Conn.NOT_CONNECTED ? 0x66F87171 : 0x33FFFFFF;
        Kx.box(x, y, w, H, H / 2, Kx.solid(c == CapeSync.Conn.NOT_CONNECTED ? 0x40F87171 : 0x26FFFFFF), 1, edge);
        Kx.rectRaw(x + 14, y + H / 2 - 4, 8, 8, 4, dot);
        Kx.textBox(label, x + 30, y + (H - Kx.sz(12)) / 2, Kx.sz(12), 700, 0xFFFFFFFF);
        if (Kx.hover(id + "#tip", x, y, w, H)) Kx.tip(CapeSync.connectionDetail(), x, y + H, false);
    }
}
