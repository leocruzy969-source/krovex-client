package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.KineticWeaponComponent;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Attack Indicator: your own weapon's timing at the crosshair, as a bar, a ring or a dot. Attack cooldown, spear charge and
 * bow draw each have their own switch. The cooldown uses the first place (top bar, inner ring); the item you are holding
 * down uses the second, so two can show at once. It follows the item in use, not a hand, so it is right for left-handed
 * players and off-hand items too.
 */
public final class AttackIndicator {
    private AttackIndicator() {}

    public static final String ID = "attack-indicator";

    /** The line under the module's preview. */
    public static final String NOTE = "Shows only your own item's timing. A spear fills while you raise it, then runs down: "
            + "first it can still knock riders off, then (yellow) push back, then (orange) only do damage.";

    private static final String[] STYLES = {"Bar", "Ring", "Dot"};
    private static final int BAR = 0, RING = 1;
    /** Saved as an index: never reorder. */
    private static final String[] READY = ModuleColour.withCustom("White", "Theme", "Green", "Yellow", "Red", "Cyan");
    private static final int[] READY_RGB = {0xFFFFFF, -1, 0x4DF06A, 0xFFE04A, 0xFF4B4B, 0x4BE3FF};
    private static final int STAGE_PUSH = 0xFFD84A, STAGE_DAMAGE = 0xFF8A3B;
    private static final long FLASH = 260;

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Pick("Style", "style", STYLES));
        l.add(new ModuleSpecs.Flag("Attack cooldown", "cooldown", true));
        l.add(new ModuleSpecs.Flag("Spear charge", "spear", true));
        l.add(new ModuleSpecs.Flag("Bow and crossbow draw", "bow", false));
        l.add(new ModuleSpecs.Flag("Show the spear's stages", "stages", true));
        l.add(new ModuleSpecs.Flag("Hide the normal one", "hide", true));
        l.add(new ModuleSpecs.Flag("Only while recharging", "recharging", true));
        l.add(new ModuleSpecs.Flag("Flash when ready", "flash", true));
        l.add(new ModuleSpecs.Pick("Colour", "colour", HitColour.NAMES));
        l.add(ModuleSpecs.pickerFor("colour", HitColour.NAMES));
        l.add(new ModuleSpecs.Pick("Colour when ready", "ready", READY));
        l.add(new ModuleSpecs.CustomColour("readycustom", "ready", READY.length - 1));
        l.add(new ModuleSpecs.Slider("Size", "size", .5, 2.5, 1, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Slider("Opacity", "opacity", .1, 1, 1, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Slider("Move left / right", "x", -60, 60, 0, 1, v -> Math.round(v) + " px"));
        l.add(new ModuleSpecs.Slider("Move up / down", "y", -60, 60, 0, 1, v -> Math.round(v) + " px"));
    }

    /** Once at start (after the keys of the modules). */
    public static void register() {
    }

    /** True while vanilla's own indicator under the crosshair is left out (KrovexAttackIndicatorMixin). */
    public static boolean hidesVanilla() {
        return Features.on(ID) && Features.flag(ID, "cooldown", true) && Features.flag(ID, "hide", true);
    }

    /** Every client tick, also in menus. */
    public static void tick(MinecraftClient client) {
        if (PICTURES.isEmpty()) return;
        long now = Util.getMeasuringTimeMs();
        // between frames, so nothing still waiting to be drawn loses its texture
        PICTURES.values().removeIf(p -> {
            if (now - p.used < 3000) return false;
            client.getTextureManager().destroyTexture(p.id);
            return true;
        });
    }

    // ---- what to show

    /** One source this frame. {@code fill} 0..1, its colour, and the flash after it became ready (1 = just now, 0 = none). */
    private record Part(float fill, int rgb, float flash, float[] marks) {}

    private static final float[] NO_MARKS = {};
    private static boolean coolWasReady = true, useWasReady = true;
    private static long coolReadyAt, useReadyAt;

    private static int charging() { return HitColour.colourFor(ID, (int) Math.round(Features.value(ID, "colour", 0))) & 0xFFFFFF; }

    private static int ready() {
        int i = (int) Math.clamp(Math.round(Features.value(ID, "ready", 0)), 0, READY.length - 1);
        if (ModuleColour.isCustom(READY, i)) return (int) Math.round(Features.value(ID, "readycustom", ModuleColour.DEF)) & 0xFFFFFF;
        return READY_RGB[i] < 0 ? Features.accentBright() & 0xFFFFFF : READY_RGB[i];
    }

    private static float flash(long readyAt, long now) {
        return Features.flag(ID, "flash", true) && now - readyAt < FLASH ? 1 - (now - readyAt) / (float) FLASH : 0;
    }

    /** The attack cooldown, or null when there is nothing to show. */
    private static Part cooldown(float progress, long now) {
        boolean full = progress >= 1;
        if (full && !coolWasReady) coolReadyAt = now;
        coolWasReady = full;
        if (!full) return new Part(progress, charging(), 0, NO_MARKS);
        float flash = flash(coolReadyAt, now);
        return flash <= 0 && Features.flag(ID, "recharging", true) ? null : new Part(1, ready(), flash, NO_MARKS);
    }

    /** A spear: filling while it is raised, then running down until it stops doing damage. All times in ticks. */
    private static Part spear(float used, float delay, float dismount, float push, float damage, long now) {
        float since = used - delay;
        if (since < 0) {
            useWasReady = false;
            return new Part(delay <= 0 ? 1 : Math.clamp(used / delay, 0f, 1f), charging(), 0, NO_MARKS);
        }
        if (!useWasReady) useReadyAt = now;
        useWasReady = true;
        float total = Math.max(damage, Math.max(dismount, push)), flash = flash(useReadyAt, now);
        if (total <= 0 || !Features.flag(ID, "stages", true)) return new Part(total > 0 && since >= total ? 0 : 1, ready(), flash, NO_MARKS);
        int rgb = since < dismount ? ready() : since < push ? STAGE_PUSH : STAGE_DAMAGE;
        return new Part(Math.clamp(1 - since / total, 0f, 1f), rgb, flash, new float[] {1 - dismount / total, 1 - push / total});
    }

    private static Part draw(float progress, long now) {
        boolean full = progress >= 1;
        if (full && !useWasReady) useReadyAt = now;
        useWasReady = full;
        return new Part(Math.clamp(progress, 0f, 1f), full ? ready() : charging(), full ? flash(useReadyAt, now) : 0, NO_MARKS);
    }

    private static float ticks(Optional<KineticWeaponComponent.Condition> c) {
        return c.map(KineticWeaponComponent.Condition::maxDurationTicks).orElse(0);
    }

    /** The item being held down (spear, bow, crossbow), or null. */
    private static Part using(ClientPlayerEntity player, float tickProgress, long now) {
        if (!player.isUsingItem()) { useWasReady = false; return null; }
        ItemStack stack = player.getActiveItem();
        float used = Math.max(0, player.getItemUseTime(tickProgress));
        KineticWeaponComponent k = stack.get(DataComponentTypes.KINETIC_WEAPON);
        if (k != null) return !Features.flag(ID, "spear", true) ? null
                : spear(used, k.delayTicks(), ticks(k.dismountConditions()), ticks(k.knockbackConditions()), ticks(k.damageConditions()), now);
        if (!Features.flag(ID, "bow", false)) return null;
        if (stack.getItem() instanceof BowItem) {
            float t = used / 20f;
            return draw((t * t + t * 2) / 3, now);                       // the arrow's power, as the bow works it out
        }
        if (stack.getItem() instanceof CrossbowItem) return draw(used / Math.max(1, CrossbowItem.getPullTime(stack, player)), now);
        return null;
    }

    /** Right after the crosshair (KrovexAttackIndicatorMixin). */
    public static void draw(DrawContext c, float tickProgress) {
        if (!Features.on(ID)) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity player = mc.player;
        if (player == null || player.isSpectator() || !mc.options.getPerspective().isFirstPerson()) return;
        long now = Util.getMeasuringTimeMs();
        Part first = Features.flag(ID, "cooldown", true) ? cooldown(player.getAttackCooldownProgress(tickProgress), now) : null;
        Part second = using(player, tickProgress, now);
        if (first == null && second == null) return;
        float gs = (float) mc.getWindow().getScaleFactor();
        c.createNewRootLayer();
        var m = c.getMatrices();
        m.pushMatrix();
        m.scale(1f / gs, 1f / gs);
        m.translate(mc.getWindow().getFramebufferWidth() / 2, mc.getWindow().getFramebufferHeight() / 2);
        paint(c, first, second, gs);
        m.popMatrix();
    }

    // ---- drawing, in screen pixels around the crosshair's centre; g = screen pixels per GUI pixel

    private static void paint(DrawContext c, Part first, Part second, float g) {
        int style = (int) Math.round(Features.value(ID, "style", 0));
        float size = (float) Math.clamp(Features.value(ID, "size", 1), .5, 2.5) * g, alpha = (float) Math.clamp(Features.value(ID, "opacity", 1), .1, 1);
        int x = Math.round((float) Features.value(ID, "x", 0) * g), y = Math.round((float) Features.value(ID, "y", 0) * g);
        // the second place is kept even while the first is empty, so nothing jumps; without the cooldown it moves up
        int row = Features.flag(ID, "cooldown", true) ? 1 : 0;
        if (first != null) {
            // with "only while recharging" the flash is also its way out; otherwise a ready one stays and the flash is a pulse
            boolean leaving = first.flash > 0 && Features.flag(ID, "recharging", true);
            one(c, first, style, 0, x, y, size, g, leaving ? alpha * Math.min(1, first.flash * 1.6f) : alpha);
        }
        if (second != null) one(c, second, style, row, x, y, size, g, alpha);
    }

    private static void one(DrawContext c, Part p, int style, int row, int x, int y, float size, float g, float alpha) {
        int rgb = p.flash > 0 ? PreviewKit.mix(p.rgb, 0xFFFFFF, p.flash * .7f) : p.rgb;
        int main = argb(alpha, rgb), track = argb(alpha * .5f, 0x000000), edge = argb(alpha * .75f, 0x000000);
        if (style == BAR) {
            int w = Math.max(8, Math.round(20 * size)), h = Math.max(2, Math.round(2.4f * size)), b = Math.max(1, Math.round(.5f * size));
            if (p.flash > 0) h += Math.round(p.flash * size);
            int left = x - w / 2, top = y + Math.round(10 * g + row * (2.4f * size + b * 2 + 2 * g));
            c.fill(left - b, top - b, left + w + b, top, edge);
            c.fill(left - b, top + h, left + w + b, top + h + b, edge);
            c.fill(left - b, top, left, top + h, edge);
            c.fill(left + w, top, left + w + b, top + h, edge);
            int end = left + Math.round(w * p.fill);
            c.fill(end, top, left + w, top + h, track);
            c.fill(left, top, end, top + h, main);
            for (float mark : p.marks) if (mark > .02f && mark < .98f) {
                int mx = left + Math.round(w * mark);
                c.fill(mx, top, mx + b, top + h, edge);
            }
            return;
        }
        int d;
        Picture full;
        if (style == RING) {
            float thick = 1.7f * size;
            d = Math.round(18 * size + row * (thick + 1.2f * size) * 2);
            full = picture(d, Math.round(thick * 2) / 2f);
        } else {
            d = Math.round(6 * size);
            full = picture(d, 0);
        }
        d = full.d;
        int left = x - d / 2, top = y - d / 2;
        if (style != RING) top += Math.round(12 * g + row * (6 * size + 2 * g));
        full.draw(c, left, top, STEPS - 1, track);
        int step = Math.round(p.fill * STEPS) - 1;
        if (step >= 0) full.draw(c, left, top, step, main);
    }

    private static int argb(float alpha, int rgb) { return Math.round(Math.clamp(alpha, 0f, 1f) * 255) << 24 | rgb & 0xFFFFFF; }

    // ---- the ring and the dot: one smooth white picture per filling step, coloured when drawn

    private static final int COLUMNS = 8, STEPS = 48;
    private static final Map<Long, Picture> PICTURES = new HashMap<>();
    private static int names;

    private static final class Picture {
        final Identifier id;
        final int d;
        long used;

        Picture(Identifier id, int d) { this.id = id; this.d = d; }

        void draw(DrawContext c, int x, int y, int step, int argb) {
            c.drawTexture(RenderPipelines.GUI_TEXTURED, id, x, y, step % COLUMNS * d, step / COLUMNS * d, d, d, COLUMNS * d, STEPS / COLUMNS * d, argb);
        }
    }

    /** {@code thick} 0 = a dot that grows, else a ring of that width that closes clockwise from the top. */
    private static Picture picture(int size, float thick) {
        int d = Math.clamp(size, 4, 260);
        Picture p = PICTURES.computeIfAbsent((long) d << 32 | Math.round(thick * 2), key -> {
            NativeImageBackedTexture texture = new NativeImageBackedTexture(() -> "krovex attack indicator", COLUMNS * d, STEPS / COLUMNS * d, false);
            NativeImage image = texture.getImage();
            float r = d / 2f;
            for (int y = 0; y < d; y++) for (int x = 0; x < d; x++) {
                float dx = x + .5f - r, dy = y + .5f - r, dist = (float) Math.hypot(dx, dy);
                double turn = Math.atan2(dx, -dy) / (Math.PI * 2);       // 0 at the top, clockwise
                if (turn < 0) turn++;
                float ring = Math.clamp(Math.min(r - dist, dist - (r - thick)) + .5f, 0f, 1f);
                for (int s = 0; s < STEPS; s++) {
                    float part = (s + 1f) / STEPS, a;
                    if (thick <= 0) a = Math.clamp(r * (float) Math.sqrt(part) - dist, 0f, 1f);
                    else a = s == STEPS - 1 ? ring : ring * Math.clamp((float) ((part - turn) * Math.PI * 2 * dist) + .5f, 0f, 1f);
                    image.setColorArgb(s % COLUMNS * d + x, s / COLUMNS * d + y, Math.round(a * 255) << 24 | 0xFFFFFF);
                }
            }
            texture.upload();
            Identifier id = Identifier.of("krovex-client", "attack_indicator_" + names++);
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
            return new Picture(id, d);
        });
        p.used = Util.getMeasuringTimeMs();
        return p;
    }

    // ---- preview

    /** The preview box in the module's settings (only in a world; Kx units; clipped). */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.6f);
        float g = Math.max(1, Kx.px(h) / 72f), t = Kx.time();
        var m = PreviewKit.at(x + w / 2, y + h * .46f, g);
        Kx.c.drawGuiTexture(RenderPipelines.GUI_TEXTURED, Identifier.ofVanilla("hud/crosshair"), -7, -7, 15, 15);
        m.popMatrix();
        if (!s.enabled()) { PreviewKit.note("Module is off", x, y); return; }
        // a sword swing every 1.6 s and an iron spear's charge (sped up), without touching the real timers
        boolean coolReady = coolWasReady, useReady = useWasReady;
        long coolAt = coolReadyAt, useAt = useReadyAt, now = Util.getMeasuringTimeMs();
        float swing = t % 1.6f / .65f;
        Part first = null, second = null;
        if (s.flag("cooldown", true)) {
            coolWasReady = true;
            coolReadyAt = swing < 1 ? 0 : now - (long) ((swing - 1) * 650);
            first = cooldown(Math.min(1, swing), now);
        }
        if (s.flag("spear", true)) {
            float used = t % 5f * 50;
            useWasReady = true;
            useReadyAt = used < 12 ? 0 : now - (long) ((used - 12) * 20);
            second = spear(used, 12, 50, 135, 225, now);
        } else if (s.flag("bow", false)) {
            float drawn = t % 1.8f;
            useWasReady = true;
            useReadyAt = drawn < 1 ? 0 : now - (long) ((drawn - 1) * 1000);
            second = draw((drawn * drawn + drawn * 2) / 3, now);
        }
        coolWasReady = coolReady; useWasReady = useReady; coolReadyAt = coolAt; useReadyAt = useAt;
        m = PreviewKit.at(x + w / 2, y + h * .46f, 1);
        paint(Kx.c, first, second, g);
        m.popMatrix();
    }
}
