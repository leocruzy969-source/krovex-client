package com.krovex.client.hud;

import com.krovex.client.gui.kx.Kx;
import com.krovex.theme.KrovexTheme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.Identifier;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The HUD modules in the redesign's look (design/hud-redesign/RedesignModules.dc.html), laid out in design px through
 * {@link Glass}: the 36px chips (FPS, Ping, Coordinates, CPS), Player Ping Display, Potion Timers and the Equipped Item
 * Indicator. Each method returns the module's GUI rectangle (for the HUD editor) or null when there is nothing to show.
 */
final class HudWidgets {
    private HudWidgets() {}

    // icons of the design, in its 16-unit viewBox (SVG arcs are supported; "s" curves rewritten as C)
    static final String BOLT = "M9 1 3 9h4l-1 6 7-8H9z";
    static final String PIN = "M8 1A5 5 0 0 0 3 6C3 10 8 15 8 15C8 15 13 10 13 6A5 5 0 0 0 8 1ZM8 8A2 2 0 1 1 8 4A2 2 0 0 1 8 8Z";
    static final String BARS = "M1 9h3v5H1zM6 6h3v8H6zM11 2h3v12h-3z";
    static final String CURSOR = "M3 1v12l3-3 2 5 2-1-2-5h4z";

    /** Measures with the exact units the module will be drawn at (font cuts depend on them). */
    static <T> T measure(DrawContext c, HudElementLayout layout, Supplier<T> f) {
        if (Glass.preview != null) return f.get();         // menu preview: already inside a Kx frame
        float gs = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        Kx.beginHud(c, gs * .5f * layout.scale());
        try { return f.get(); } finally { Kx.endOverlay(); }
    }

    // ------------------------------------------------------------------ chips

    /** The chip: 36px glass, accent icon, big bold value, small dim letter-spaced label. */
    static Rectangle chip(DrawContext c, HudElementLayout layout, String moduleId, String icon, String value, String label) {
        float[] m = measure(c, layout, () -> new float[] {Glass.w(value, 16, 700), Glass.spacedW(label, 11, 600, .08f)});
        float w = Glass.quant(13 + 16 + 9 + m[0] + 9 + m[1] + 13), h = 36;
        float k = Glass.strength(moduleId);
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 12);
            Glass.icon16(icon, 13, 10, 16, Glass.accent);
            Glass.mid(value, 13 + 16 + 9, h / 2, 16, 700, Glass.text);
            Glass.spaced(label, 13 + 16 + 9 + m[0] + 9, h / 2 + .5f, 11, 600, Glass.dim, .08f);
        });
    }

    static Rectangle ping(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        int ping = latency(client);
        if (ping < 0) {
            if (!editor) return null;
            ping = 42;
        }
        return chip(c, layout, "ping", BARS, Integer.toString(ping), "MS");
    }

    static int latency(MinecraftClient client) {
        var connection = client.getNetworkHandler();
        var entry = connection == null || client.player == null || client.isInSingleplayer()
                ? null : connection.getPlayerListEntry(client.player.getUuid());
        return entry == null ? -1 : entry.getLatency();
    }

    // ------------------------------------------------------------------ player ping

    /** Face, name, signal bars, ms of the player you last hit. */
    static Rectangle playerPing(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        java.util.UUID id = PlayerPingTracker.current();
        net.minecraft.client.network.PlayerListEntry entry = id == null || client.getNetworkHandler() == null ? null
                : client.getNetworkHandler().getPlayerListEntry(id);
        net.minecraft.entity.player.SkinTextures skin;
        String name;
        int ping;
        if (entry != null) {
            skin = entry.getSkinTextures();
            name = entry.getProfile().name();
            ping = entry.getLatency();
        } else if (editor && client.player != null) {
            skin = client.player.getSkin();
            name = client.player.getGameProfile().name();
            ping = 42;
        } else {
            return null;
        }
        String num = Integer.toString(ping);
        float[] m = measure(c, layout, () -> new float[] {Glass.w(name, 15, 700), Glass.w(num, 14, 600), Glass.w(" ms", 11, 600)});
        float w = Glass.quant(8 + 28 + 10 + m[0] + 10 + 16 + 10 + m[1] + m[2] + 14), h = 42;
        float k = Glass.strength("player-ping");
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 14);
            Glass.rect(7, 6, 30, 30, 10, 0x4DFFFFFF);                       // 1px light frame around the face
            int fx = Math.round(Kx.px(8)), fy = Math.round(Kx.px(7)), fs = Math.round(Kx.px(28));
            net.minecraft.client.gui.PlayerSkinDrawer.draw(c, skin, fx, fy, fs);
            float x = 8 + 28 + 10;
            Glass.mid(name, x, h / 2, 15, 700, Glass.text);
            x += m[0] + 10;
            Glass.icon16(BARS, x, 13, 16, Glass.accent);
            x += 16 + 10;
            Glass.mid(num, x, h / 2, 14, 600, Glass.text);
            Glass.mid(" ms", x + m[1], h / 2 + 1.5f, 11, 600, Glass.dim);
        });
    }

    // ------------------------------------------------------------------ potion timers

    private record Row(Identifier sprite, String name, String level, String time, float fraction, boolean urgent) {}

    /** The longest duration seen for each running effect (the ring is time left of that). */
    private static final Map<String, Integer> LONGEST = new HashMap<>();
    private static final int MAX_ROWS = 8;

    static Rectangle potions(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        List<StatusEffectInstance> effects = new ArrayList<>();
        if (client.player != null) effects.addAll(client.player.getStatusEffects());
        boolean sample = false;
        if (effects.isEmpty() && editor) {
            sample = true;
            effects.add(new StatusEffectInstance(StatusEffects.SPEED, 20 * 90, 1));
            effects.add(new StatusEffectInstance(StatusEffects.STRENGTH, 20 * 45));
            effects.add(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 20 * 8));
        }
        if (effects.isEmpty()) { LONGEST.clear(); return null; }
        if (effects.size() > MAX_ROWS) effects = effects.subList(0, MAX_ROWS);
        List<Row> rows = new ArrayList<>();
        java.util.Set<String> live = new java.util.HashSet<>();
        for (StatusEffectInstance e : effects) {
            String key = e.getEffectType().getIdAsString() + "#" + e.getAmplifier();
            live.add(key);
            int d = e.getDuration();
            float fraction;
            if (e.isInfinite()) fraction = 1f;
            else if (sample) fraction = new float[] {.8f, .5f, .12f}[rows.size() % 3];
            else {
                int longest = Math.max(d, LONGEST.getOrDefault(key, d));
                LONGEST.put(key, longest);
                fraction = longest <= 0 ? 0 : d / (float) longest;
            }
            Identifier sprite = e.getEffectType().getKey()
                    .map(k -> k.getValue().withPrefixedPath("mob_effect/")).orElse(Identifier.ofVanilla("mob_effect/speed"));
            rows.add(new Row(sprite, e.getEffectType().value().getName().getString(),
                    e.getAmplifier() > 0 ? roman(e.getAmplifier() + 1) : "",
                    e.isInfinite() ? "∞" : clock(d / 20), fraction, !e.isInfinite() && d <= 20 * 10));
        }
        if (!sample) LONGEST.keySet().retainAll(live);
        float[] m = measure(c, layout, () -> {
            float name = 0, time = 0, badge = 0;
            for (Row r : rows) {
                name = Math.max(name, Glass.w(r.name(), 14, 600));
                time = Math.max(time, Glass.w(r.time(), 14, 700));
                if (!r.level().isEmpty()) badge = Math.max(badge, badgeW(r.level()));
            }
            return new float[] {name, time, badge};
        });
        float inner = 6 + 32 + 11 + Math.min(m[0], 200) + 11 + (m[2] > 0 ? m[2] + 11 : 0) + m[1] + 6;
        float w = Glass.quant(Math.max(250, 16 + inner)), h = 8 + rows.size() * 40 + (rows.size() - 1) * 4 + 8;
        float k = Glass.strength("potion-timers");
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 16);
            float y = 8;
            for (Row r : rows) {
                if (r.urgent()) {
                    Glass.glow(-6, y - 8, w + 12, 56, 0x26FF5050);
                    Glass.rect(8, y, w - 16, 40, 11, 0x1FFF5050);
                    Glass.outline(8, y, w - 16, 40, 11, 1, 0x59FF6B6B);
                }
                int arc = r.urgent() ? 0xFFFF6B6B : Glass.accent;
                Glass.ring(14, y + 4, 32, 3, r.fraction(), 0x24FFFFFF, arc);
                if (com.krovex.client.features.HudAlpha.get() >= .5f) {
                    int sx = Math.round(Kx.px(20)), sy = Math.round(Kx.px(y + 10)), ss = Math.round(Kx.px(20));
                    c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, r.sprite(), sx, sy, ss, ss);
                }
                float timeW = Glass.w(r.time(), 14, 700), tx = w - 8 - 6 - timeW;
                Glass.mid(r.time(), tx, y + 20, 14, 700, r.urgent() ? 0xFFFF8A8A : Glass.text);
                float nameRight = tx - 11;
                if (!r.level().isEmpty()) {
                    // roomy badge (text + 18% + padding) so "II" / "256" never spill out, whatever the theme font
                    float bw = badgeW(r.level()), bx = tx - 11 - bw;
                    Glass.rect(bx, y + 10, bw, 20, 7, Glass.alpha(Glass.accent, .35f));
                    Glass.centre(r.level(), bx + bw / 2, y + 20, 11, 700, Glass.text);
                    nameRight = bx - 11;
                }
                float nx = 8 + 6 + 32 + 11;
                Glass.mid(Glass.fit(r.name(), nameRight - nx, 14, 600), nx, y + 20, 14, 600, Glass.text);
                y += 44;
            }
        });
    }

    // ------------------------------------------------------------------ equipped item

    /** Ring around the item = attack ready, bar = durability, READY badge or the percentage. */
    static Rectangle heldItem(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor, boolean showPercent) {
        net.minecraft.item.ItemStack stack = client.player == null ? net.minecraft.item.ItemStack.EMPTY : client.player.getMainHandStack();
        if (stack.isEmpty()) {
            if (!editor) return null;
            stack = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_SWORD);
        }
        final net.minecraft.item.ItemStack shown = stack;
        float ready = 1f;
        if (client.player != null && !editor) {
            ready = client.player.getAttackCooldownProgress(0f);
            try { ready = Math.min(ready, 1f - client.player.getItemCooldownManager().getCooldownProgress(shown, 0f)); }
            catch (RuntimeException ignored) { /* attack cooldown alone */ }
        }
        final float progress = Math.clamp(ready, 0f, 1f);
        final boolean isReady = progress >= .99f;
        String name = shown.getName().getString();
        String badge = !showPercent ? "" : isReady ? "READY" : Math.round(progress * 100) + "%";
        boolean damageable = shown.isDamageable();
        String footer = damageable ? (shown.getMaxDamage() - shown.getDamage()) + " / " + shown.getMaxDamage()
                : shown.getCount() > 1 ? "x" + shown.getCount() : "";
        float durability = damageable ? (shown.getMaxDamage() - shown.getDamage()) / (float) shown.getMaxDamage() : 1f;
        // the READY / percent pill is sized from the widest it can get ("READY" or "100%"), so it never jumps or spills
        float[] m = measure(c, layout, () -> new float[] {Glass.w(name, 16, 700), badge.isEmpty() ? 0
                : Math.max(Glass.spacedW("READY", 11, 800, .08f), Glass.spacedW("100%", 11, 800, .08f)) * 1.18f + 22});
        float w = Glass.quant(Math.clamp(10 + 54 + 13 + m[0] + 12 + m[1] + 16, 310, 420)), h = 80;
        float k = Glass.strength("equipped-item-indicator");
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 18);
            Glass.ring(10, 10, 54, 4, progress, 0x24FFFFFF, Glass.accent);
            if (com.krovex.client.features.HudAlpha.get() >= .5f) {
                var mx = c.getMatrices();
                mx.pushMatrix();
                mx.translate(Kx.px(21), Kx.px(21));
                mx.scale(Kx.px(32) / 16f, Kx.px(32) / 16f);
                c.drawItem(shown, 0, 0);
                mx.popMatrix();
            }
            float x = 77, right = w - 16, top = (h - 56) / 2f;
            if (m[1] > 0) {
                float bx = right - m[1];
                Glass.rect(bx, top + 9 - 12, m[1], 24, 12, isReady ? Glass.alpha(Glass.accent, .45f) : 0x1FFFFFFF);
                float tw = Glass.spacedW(badge, 11, 800, .08f);
                Glass.spaced(badge, bx + (m[1] - tw) / 2f, top + 9, 11, 800, Glass.text, .08f);
            }
            Glass.mid(Glass.fit(name, right - x - (m[1] > 0 ? m[1] + 10 : 0), 16, 700), x, top + 9, 16, 700, Glass.text);
            float by = top + 18 + 10;
            if (damageable) {
                Glass.rect(x, by, right - x, 5, 2.5f, 0x24FFFFFF);
                float fw = (right - x) * Math.clamp(durability, 0f, 1f);
                if (fw > 1) Glass.rect(x, by, Math.max(5, fw), 5, 2.5f, Glass.grad(90, Glass.accent, Glass.mix(Glass.accent, 0xFFFFFFFF, .5f)));
            }
            // count / durability: readable size (was 11px dim)
            Glass.mid(footer, x, damageable ? by + 5 + 8 + 7 : by + 7, 14, 700, Glass.alpha(Glass.text, .85f));
        });
    }

    /** Width of a potion level badge: measured text + 18% (theme fonts draw a little wider than measured) + padding. */
    private static float badgeW(String level) { return Glass.w(level, 11, 700) * 1.18f + 16; }

    static String clock(int seconds) {
        return (seconds / 60) + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    private static String roman(int n) {
        String[] numerals = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n >= 0 && n < numerals.length ? numerals[n] : Integer.toString(n);
    }

}
