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
        float w = chipW(m), h = 36;
        float k = Glass.strength(moduleId);
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 12);
            Glass.icon16(icon, 13, 10, 16, HudContrast.accent());
            Glass.mid(value, 13 + 16 + 9, h / 2, 16, 700, Glass.text);
            Glass.spaced(label, 13 + 16 + 9 + m[0] + 9, h / 2 + .5f, 11, 600, Glass.dim, .08f);
        });
    }

    private static float chipW(float[] m) { return Glass.quant(13 + 16 + 9 + m[0] + 9 + m[1] + 13); }

    /** The GUI rectangle a chip would take on the real HUD, without drawing it. */
    static Rectangle chipArea(DrawContext c, HudElementLayout layout, String value, String label) {
        float[] m = measure(c, layout, () -> new float[] {Glass.w(value, 16, 700), Glass.spacedW(label, 11, 600, .08f)});
        return Glass.area(c, layout, chipW(m), 36);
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
            Glass.icon16(BARS, x, 13, 16, HudContrast.accent());
            x += 16 + 10;
            Glass.mid(num, x, h / 2, 14, 600, Glass.text);
            Glass.mid(" ms", x + m[1], h / 2 + 1.5f, 11, 600, Glass.dim);
        });
    }

    // ------------------------------------------------------------------ party

    private record Member(net.minecraft.entity.player.SkinTextures skin, String name, String where, int dot, boolean leader) {}

    private static java.util.UUID uuidOf(String plain) {
        try {
            String s = plain.replace("-", "");
            return java.util.UUID.fromString(s.substring(0, 8) + "-" + s.substring(8, 12) + "-" + s.substring(12, 16) + "-" + s.substring(16, 20) + "-" + s.substring(20));
        } catch (RuntimeException e) { return null; }
    }

    private static Member member(MinecraftClient client, String plain, String name, boolean leader) {
        java.util.UUID id = uuidOf(plain);
        var net = client.getNetworkHandler();
        var entry = id == null || net == null ? null : net.getPlayerListEntry(id);
        var skin = entry != null ? entry.getSkinTextures()
                : cachedSkin(id, name);
        if (entry != null) return new Member(skin, name, "Here", 0xFF4ADE80, leader);
        com.krovex.client.features.Friends.Friend f = com.krovex.client.features.Friends.friend(plain);
        // members are often no friends of yours: then only the party is known, not whether or where they play
        if (f == null || !f.mutual()) return new Member(skin, name, "In the party", 0xFF9AA3B5, leader);
        if (f.online()) {
            String server = com.krovex.client.features.FriendWorld.place(f.server());
            return new Member(skin, name, server == null || server.isBlank() ? "Online" : server, 0xFFFACC15, leader);
        }
        return new Member(skin, name, "Offline", 0xFF6B7280, leader);
    }

    /** Party HUD: your party (leader with a crown), each with face, name and where they are. */
    static Rectangle party(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        java.util.List<Member> rows = new java.util.ArrayList<>();
        String me = client.player != null ? client.player.getGameProfile().name() : client.getSession().getUsername();
        var mySkin = client.player != null ? client.player.getSkin() : defaultSkin(null, "Friend");
        var party = com.krovex.client.features.Party.everyone();
        if (!party.isEmpty()) {
            for (var p : party)
                rows.add(p.you() ? new Member(mySkin, me, "You", 0xFF4ADE80, p.leader()) : member(client, p.uuid(), p.name(), p.leader()));
        } else if (editor) {
            rows.add(new Member(mySkin, me, "You", 0xFF4ADE80, true));
            rows.add(new Member(defaultSkin(null, "Friend"), "Friend", "Here", 0xFF4ADE80, false));
            rows.add(new Member(defaultSkin(null, "Friend"), "Friend 2", "Online", 0xFFFACC15, false));
        } else {
            return null;
        }
        String title = "PARTY \u00b7 " + rows.size();
        float[] m = measure(c, layout, () -> {
            float nw = 0, ww = 0;
            for (Member r : rows) { nw = Math.max(nw, Glass.w(r.name(), 13, 700) + (r.leader() ? 16 : 0)); ww = Math.max(ww, Glass.w(r.where(), 11, 600)); }
            return new float[] {nw, ww, Glass.spacedW(title, 11, 600, .08f)};
        });
        float rowH = 26, top = 30;
        float w = Glass.quant(Math.max(12 + m[2] + 12, 10 + 20 + 9 + Math.max(m[0], m[1] + 12) + 12)), h = top + rows.size() * rowH + 6;
        float k = Glass.strength("party-hud");
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            Glass.panel(0, 0, w, h, 12);
            Glass.spaced(title, 12, 15, 11, 600, Glass.dim, .08f);
            for (int i = 0; i < rows.size(); i++) {
                Member r = rows.get(i);
                float y = top + i * rowH;
                int fx = Math.round(Kx.px(10)), fy = Math.round(Kx.px(y + 1)), fs = Math.round(Kx.px(20));
                net.minecraft.client.gui.PlayerSkinDrawer.draw(c, r.skin(), fx, fy, fs);
                float x = 10 + 20 + 9;
                if (r.leader()) { Glass.icon16(CROWN, x, y + 1, 12, HudContrast.accent()); x += 16; }
                Glass.text(r.name(), x, y - 1, 13, 700, Glass.text);
                Glass.rect(10 + 20 + 9, y + 15.5f, 6, 6, 3, r.dot());
                Glass.text(r.where(), 10 + 20 + 9 + 10, y + 12.5f, 11, 600, Glass.dim);
            }
        });
    }

    private static final Map<java.util.UUID, Supplier<net.minecraft.entity.player.SkinTextures>> SKINS = new HashMap<>();

    /** The face of somebody who is not on this server: the game loads it once, a default one stands there until then. */
    private static net.minecraft.entity.player.SkinTextures cachedSkin(java.util.UUID id, String name) {
        if (id == null || id.version() != 4) return defaultSkin(id, name);
        try {
            return SKINS.computeIfAbsent(id, k -> {
                var s = MinecraftClient.getInstance().getPlayerSkinCache().getSupplier(net.minecraft.component.type.ProfileComponent.ofDynamic(k));
                return () -> s.get().getTextures();
            }).get();
        } catch (RuntimeException e) {
            return defaultSkin(id, name);
        }
    }

    private static net.minecraft.entity.player.SkinTextures defaultSkin(java.util.UUID id, String name) {
        return net.minecraft.client.util.DefaultSkinHelper.getSkinTextures(
                new com.mojang.authlib.GameProfile(id != null ? id : new java.util.UUID(0, 0), name == null || name.isEmpty() ? "Player" : name));
    }

    static final String CROWN = "M2 12h12l1-8-4 3-3-5-3 5-4-3z";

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
                Glass.mid(r.time(), tx, y + 20, 14, 700, r.urgent() ? HudContrast.warning(0xFFFF8A8A) : Glass.text);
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

    // ------------------------------------------------------------------ clock and saturation

    static final String CLOCK = "M8 1A7 7 0 1 0 8 15A7 7 0 1 0 8 1ZM7.2 3.5h1.6v4.2l2.8 1.7-.8 1.4-3.6-2.2Z";
    static final String DROP = "M8 1C8 1 3 7 3 10A5 5 0 0 0 13 10C13 7 8 1 8 1Z";

    /** The real time: "14:32" + TIME, or "2:32" + PM (12-hour); optional seconds. */
    static Rectangle clock(DrawContext c, HudElementLayout layout) {
        var now = java.time.LocalTime.now();
        boolean twelve = com.krovex.client.features.Features.value("clock", "format", 0) >= .5;
        boolean seconds = com.krovex.client.features.Features.flag("clock", "seconds", false);
        int h = now.getHour();
        String value = (twelve ? Integer.toString(h % 12 == 0 ? 12 : h % 12) : String.format("%02d", h))
                + String.format(":%02d", now.getMinute()) + (seconds ? String.format(":%02d", now.getSecond()) : "");
        return chip(c, layout, "clock", CLOCK, value, twelve ? (h < 12 ? "AM" : "PM") : "TIME");
    }

    /** Food saturation (and optionally the hunger bar) of your player. */
    static Rectangle saturation(DrawContext c, net.minecraft.client.MinecraftClient client, HudElementLayout layout, boolean editor) {
        if (com.krovex.client.features.Features.value("saturation", "style", 0) < .5) return null;   // "Hunger bar" look: drawn on the hunger bar instead
        float sat;
        int food;
        if (client.player == null) {
            if (!editor) return null;
            sat = 5.6f;
            food = 18;
        } else {
            sat = client.player.getHungerManager().getSaturationLevel();
            food = client.player.getHungerManager().getFoodLevel();
        }
        boolean hunger = com.krovex.client.features.Features.flag("saturation", "hunger", false);
        String value = String.format(java.util.Locale.ROOT, "%.1f", sat) + (hunger ? " \u00B7 " + food : "");
        return chip(c, layout, "saturation", DROP, value, hunger ? "SAT \u00B7 FOOD" : "SATURATION");
    }

    // ------------------------------------------------------------------ toggle sprint label

    static final String RUN = "M3 3h4l5 5-5 5H3l5-5z";

    /** "SPRINTING · TOGGLED" chip while Toggle Sprint holds sprint (or sneak) for you. */
    static Rectangle sprint(DrawContext c, HudElementLayout layout, boolean editor) {
        String label = com.krovex.client.features.ToggleSprint.label();
        if (!editor && (label == null || !com.krovex.client.features.Features.flag("toggle-sprint", "label", true))) return null;
        return chip(c, layout, "toggle-sprint", RUN, label == null ? "SPRINTING" : label, "TOGGLED");
    }

    // ------------------------------------------------------------------ armor status

    private static final net.minecraft.entity.EquipmentSlot[] ARMOR = {net.minecraft.entity.EquipmentSlot.HEAD,
            net.minecraft.entity.EquipmentSlot.CHEST, net.minecraft.entity.EquipmentSlot.LEGS, net.minecraft.entity.EquipmentSlot.FEET};

    /** Armor Status sizes (HUD design px, 2 per GUI px): item icon and durability text. */
    private static final int AIC = 40, AFS = 20;

    // ------------------------------------------------------------------ item counter

    private static final Object[][] COUNTED = {
            {"pearls", net.minecraft.item.Items.ENDER_PEARL},
            {"wind", net.minecraft.item.Items.WIND_CHARGE},
            {"totems", net.minecraft.item.Items.TOTEM_OF_UNDYING},
            {"gapples", net.minecraft.item.Items.GOLDEN_APPLE},
            {"arrows", net.minecraft.item.Items.ARROW},
            {"potions", net.minecraft.item.Items.SPLASH_POTION},
            {"xp", net.minecraft.item.Items.EXPERIENCE_BOTTLE},
            {"cobwebs", net.minecraft.item.Items.COBWEB}};

    private static boolean counts(String key, net.minecraft.item.ItemStack st) {
        var it = st.getItem();
        return switch (key) {
            case "gapples" -> it == net.minecraft.item.Items.GOLDEN_APPLE || it == net.minecraft.item.Items.ENCHANTED_GOLDEN_APPLE;
            case "arrows" -> it == net.minecraft.item.Items.ARROW || it == net.minecraft.item.Items.SPECTRAL_ARROW || it == net.minecraft.item.Items.TIPPED_ARROW;
            case "potions" -> it == net.minecraft.item.Items.SPLASH_POTION || it == net.minecraft.item.Items.LINGERING_POTION || it == net.minecraft.item.Items.POTION;
            default -> false;
        };
    }

    /** Item Counter: how many pearls, wind charges, totems, golden apples, arrows, potions... are in your inventory. */
    static Rectangle items(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        String id = "item-counter";
        var player = client.player;
        boolean hideZero = com.krovex.client.features.Features.flag(id, "hidezero", true);
        List<net.minecraft.item.ItemStack> icons = new ArrayList<>();
        List<Integer> nums = new ArrayList<>();
        for (Object[] row : COUNTED) {
            String key = (String) row[0];
            if (!com.krovex.client.features.Features.flag(id, key, !key.equals("xp") && !key.equals("cobwebs"))) continue;
            net.minecraft.item.Item item = (net.minecraft.item.Item) row[1];
            int n = 0;
            net.minecraft.item.ItemStack shown = null;
            if (player != null) {
                var inv = player.getInventory();
                for (int i = 0; i < inv.size(); i++) {
                    var st = inv.getStack(i);
                    if (st.isEmpty()) continue;
                    if (st.getItem() == item || counts(key, st)) { n += st.getCount(); if (shown == null) shown = st; }
                }
            }
            if (editor && n == 0) n = switch (key) { case "pearls" -> 16; case "totems" -> 3; case "arrows" -> 64; default -> 8; };
            if (n == 0 && hideZero) continue;
            icons.add(shown != null ? shown.copyWithCount(1) : new net.minecraft.item.ItemStack(item));
            nums.add(n);
        }
        if (icons.isEmpty()) return null;
        int n = icons.size();
        boolean horizontal = Math.round(com.krovex.client.features.Features.value(id, "layout", 0)) == 0;
        boolean plain = Math.round(com.krovex.client.features.Features.value(id, "look", 0)) == 1;
        float w = horizontal ? 6 + n * (AIC + 2) + 4 : 6 + AIC + 6, h = horizontal ? 6 + AIC + 6 : 6 + n * (AIC + 2) + 4;
        float k = Glass.strength(id);
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            if (!plain) Glass.panel(0, 0, w, h, 14);
            for (int i = 0; i < n; i++) {
                float ix = horizontal ? 6 + i * (AIC + 2) : 6, iy = horizontal ? 6 : 6 + i * (AIC + 2);
                if (com.krovex.client.features.HudAlpha.get() < .5f) continue;
                var mx = c.getMatrices();
                mx.pushMatrix();
                mx.translate(Kx.px(ix), Kx.px(iy));
                mx.scale(Kx.px(AIC) / 16f, Kx.px(AIC) / 16f);
                c.drawItem(icons.get(i), 0, 0);
                int count = nums.get(i);
                c.drawStackOverlay(client.textRenderer, icons.get(i), 0, 0, count > 999 ? "999+" : Integer.toString(count));
                mx.popMatrix();
            }
        });
    }

    /** Durability colour like the vanilla bar: green when new, through yellow and orange, red when nearly broken. */
    static int durabilityColour(float frac) {
        float h = Math.clamp(frac, 0f, 1f) / 3f;
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(h, .78f, 1f) & 0xFFFFFF);
    }

    private static boolean isArmorPiece(net.minecraft.item.ItemStack st) {
        return st.contains(net.minecraft.component.DataComponentTypes.EQUIPPABLE);
    }

    /** Each worn armor piece (and the held item if asked) with its durability as a percent, numbers or a bar. */
    static Rectangle armor(DrawContext c, MinecraftClient client, HudElementLayout layout, boolean editor) {
        List<net.minecraft.item.ItemStack> items = new ArrayList<>();
        var player = client.player;
        if (player != null) for (var slot : ARMOR) { var st = player.getEquippedStack(slot); if (!st.isEmpty()) items.add(st); }
        if (player != null && com.krovex.client.features.Features.flag("armor-status", "hand", false)
                && !player.getMainHandStack().isEmpty() && player.getMainHandStack().isDamageable()) items.add(player.getMainHandStack());
        if (items.isEmpty()) {
            if (!editor) return null;
            net.minecraft.item.Item[] sample = {net.minecraft.item.Items.DIAMOND_HELMET, net.minecraft.item.Items.DIAMOND_CHESTPLATE,
                    net.minecraft.item.Items.DIAMOND_LEGGINGS, net.minecraft.item.Items.DIAMOND_BOOTS};
            float[] worn = {.1f, .35f, .62f, .85f};
            for (int i = 0; i < 4; i++) {
                var st = new net.minecraft.item.ItemStack(sample[i]);
                st.setDamage(Math.round(st.getMaxDamage() * worn[i]));
                items.add(st);
            }
        }
        int mode = (int) Math.round(com.krovex.client.features.Features.value("armor-status", "text", 0));
        boolean horizontal = Math.round(com.krovex.client.features.Features.value("armor-status", "layout", 0)) == 1;
        int n = items.size();
        String[] texts = new String[n];
        float[] frac = new float[n];
        for (int i = 0; i < n; i++) {
            var st = items.get(i);
            boolean unbreakable = st.contains(net.minecraft.component.DataComponentTypes.UNBREAKABLE);
            if (st.getMaxDamage() > 0 && !unbreakable) {
                int left = st.getMaxDamage() - st.getDamage();
                frac[i] = left / (float) st.getMaxDamage();
                texts[i] = mode == 1 ? left + "/" + st.getMaxDamage() : mode >= 2 ? "" : Math.round(frac[i] * 100) + "%";
            } else if (unbreakable || st.getItem() instanceof net.minecraft.item.Item && isArmorPiece(st)) {
                // unbreakable gear (common on PvP servers) never loses durability: say so instead of showing nothing
                frac[i] = 1f;
                texts[i] = mode >= 2 ? "" : "∞";
            } else {
                frac[i] = -1;
                texts[i] = st.getCount() > 1 ? "x" + st.getCount() : "";
            }
        }
        float[] tw = measure(c, layout, () -> {
            float[] out = new float[n];
            for (int i = 0; i < n; i++) out[i] = Glass.w(texts[i], AFS, 800) * 1.12f;
            return out;
        });
        float maxT = 0;
        for (float v : tw) maxT = Math.max(maxT, v);
        final float textCol = mode == 2 ? 56 : maxT;
        float w, h;
        boolean iconsOnly = mode == 3;
        if (iconsOnly) {                                  // just the armor, packed tight (Ukus Armor HUD look)
            if (horizontal) { w = 6 + n * (AIC + 2) + 4; h = 6 + AIC + 6; }
            else { w = 6 + AIC + 6; h = 6 + n * (AIC + 2) + 4; }
        } else if (horizontal) { float cw = Math.max(AIC + 4, textCol + 6); w = 6 + n * cw + 6; h = mode == 2 ? 6 + AIC + 10 + 6 : 6 + AIC + 2 + AFS + 6; }
        else { w = Glass.quant(8 + AIC + 8 + textCol + 12); h = 6 + n * (AIC + 4) + 6; }
        float k = Glass.strength("armor-status");
        final boolean plain = Math.round(com.krovex.client.features.Features.value("armor-status", "look", 0)) == 1;
        final boolean tinted = com.krovex.client.features.Features.flag("armor-status", "tint", true);
        final float W = w, H = h;
        return Glass.place(c, layout, w, h, () -> {
            Glass.k = k;
            if (!plain) Glass.panel(0, 0, W, H, 14);
            float cellW = horizontal ? (W - 12) / n : 0;
            for (int i = 0; i < n; i++) {
                float ix, iy, tx, ty;
                if (iconsOnly) {
                    ix = horizontal ? 6 + i * (AIC + 2) : 6; iy = horizontal ? 6 : 6 + i * (AIC + 2); tx = ix; ty = iy;
                } else if (horizontal) { ix = 6 + i * cellW + cellW / 2 - AIC / 2f; iy = 6; tx = 6 + i * cellW + cellW / 2; ty = 6 + AIC + 2 + AFS / 2f; }
                else { ix = 8; iy = 6 + i * (AIC + 4) + 2; tx = 8 + AIC + 8; ty = iy + AIC / 2f; }
                if (com.krovex.client.features.HudAlpha.get() >= .5f) {
                    var mx = c.getMatrices();
                    mx.pushMatrix();
                    mx.translate(Kx.px(ix), Kx.px(iy));
                    mx.scale(Kx.px(AIC) / 16f, Kx.px(AIC) / 16f);
                    c.drawItem(items.get(i), 0, 0);
                    if (iconsOnly) c.drawStackOverlay(MinecraftClient.getInstance().textRenderer, items.get(i), 0, 0);   // vanilla durability bar
                    mx.popMatrix();
                }
                int col = frac[i] < 0 ? Glass.text : tinted ? durabilityColour(frac[i])
                        : frac[i] < .2f ? 0xFFFF6B6B : frac[i] < .45f ? 0xFFFBBF24 : Glass.text;
                if (mode == 2 && frac[i] >= 0) {
                    float bw = horizontal ? cellW - 10 : textCol, bx = horizontal ? tx - bw / 2 : tx, by = horizontal ? 8 + AIC + 4 : ty - 3.5f;
                    Glass.rect(bx, by, bw, 7, 3.5f, 0x40000000);
                    float fw = bw * Math.clamp(frac[i], 0f, 1f);
                    if (fw > 1) Glass.rect(bx, by, Math.max(7, fw), 7, 3.5f, tinted ? col : frac[i] < .2f ? 0xFFFF6B6B : Glass.accent);
                } else if (!texts[i].isEmpty()) {
                    if (plain) {                                // no panel behind: a dark shadow keeps it readable
                        if (horizontal) Glass.centre(texts[i], tx + 2, ty + 2, AFS, 800, 0xC0000000);
                        else Glass.mid(texts[i], tx + 2, ty + 2, AFS, 800, 0xC0000000);
                    }
                    int shown = col == Glass.text ? col : HudContrast.warning(col);
                    if (horizontal) Glass.centre(texts[i], tx, ty, AFS, 800, shown);
                    else Glass.mid(texts[i], tx, ty, AFS, 800, shown);
                }
            }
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
