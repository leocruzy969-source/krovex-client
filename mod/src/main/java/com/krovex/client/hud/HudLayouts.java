package com.krovex.client.hud;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.kx.KxPrefs;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Switching the HUD layout of the active config: with one key (nothing bound by default), from the Layouts screen, or, when
 * turned on, by the title of the scoreboard. In the game the widgets fade out and in (0.1 s each) and a small pill names the
 * layout. It reads the scoreboard and draws; nothing is ever sent.
 */
public final class HudLayouts {
    private HudLayouts() {}

    public static KeyBinding KEY;
    private static final long HALF = 100, PILL = 1500;

    private static String pending;                     // the layout to use once the widgets have faded out
    private static long fadeStart;                     // of the half running now, 0 = no fade
    private static long pillAt;                        // 0 = no pill
    private static int ticks;
    private static final HudAutoPick AUTO = new HudAutoPick();

    public static void register(KeyBinding.Category category) {
        KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.hud_layout", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
        HudRenderCallback.EVENT.register((context, counter) -> frame(context));
    }

    private static HudProfileStore store() { return KrovexClientMod.hudProfileStore(); }
    private static long now() { return System.nanoTime() / 1_000_000L; }

    /** The switches of the HUD modules as they are now. */
    public static Map<String, Boolean> live() {
        Map<String, Boolean> m = new LinkedHashMap<>();
        var modules = KrovexClientMod.moduleStateStore();
        if (modules != null) for (String id : HudLayout.MODULES) m.put(id, modules.stateFor(id).switchedOn());
        return m;
    }

    /** Is this element drawn while {@code layout} is in use? (Not counting "nothing to show right now".) */
    public static boolean shown(HudLayout layout, String id) {
        var modules = KrovexClientMod.moduleStateStore();
        var music = KrovexClientMod.musicPreferences();
        if (!layout.element(id).visible() || modules == null) return false;
        boolean card = music != null && music.enabled() && music.hudLyricsEnabled();
        return switch (id) {
            case HudLayout.MUSIC_CARD -> card;
            case HudLayout.MUSIC_PILL -> music != null && music.enabled() && !(card && layout.element(HudLayout.MUSIC_CARD).visible());
            case HudLayout.SPRINT -> modules.stateFor(id).switchedOn() && modules.stateFor(id).flag("label", true);
            default -> {
                boolean now = modules.stateFor(id).switchedOn();
                boolean on = layout == store().active().inUse() ? now : layout.modules().getOrDefault(id, now);
                // Saturation can also be drawn on the hunger bar only (its "Show" setting): no widget then
                yield on && !(id.equals("saturation") && modules.stateFor(id).value("style", 0) < .5);
            }
        };
    }

    // ------------------------------------------------------------------ switching

    /** The player picks a layout (Layouts screen, HUD editor): at once, and an automatic switch no longer goes back. */
    public static void use(String layout) {
        pending = null;
        fadeStart = 0;
        store().setAutoReturn(null);
        apply(layout);
        store().save();
    }

    private static void apply(String layout) {
        var profiles = store();
        Map<String, Boolean> want = profiles.active().useLayout(layout, live());
        if (want == null) return;
        var modules = KrovexClientMod.moduleStateStore();
        boolean changed = false;
        for (var e : want.entrySet()) {
            var s = modules.stateFor(e.getKey());
            if (s.switchedOn() == e.getValue()) continue;
            s.setEnabled(e.getValue());
            changed = true;
        }
        if (changed) modules.save();
        profiles.save();
    }

    /** The key: the next layout, going round; pressed again during the fade it goes one further. */
    private static void next() {
        HudProfile p = store().active();
        pillAt = now();
        if (p.layouts().size() < 2) return;            // the pill says how to add one
        var all = p.layouts();
        HudLayout from = pending == null ? null : p.findLayout(pending);
        int i = all.indexOf(from == null ? p.inUse() : from);
        store().setAutoReturn(null);
        fadeTo(all.get((i + 1) % all.size()).name());
    }

    private static void fadeTo(String layout) {
        if (KxPrefs.get().reduceAnimations) { pending = null; fadeStart = 0; apply(layout); return; }
        if (pending == null) {
            // from the middle of a fade in: start as far as that one was, so nothing jumps
            float a = fade();
            fadeStart = now() - (long) ((1 - a) * HALF);
        }
        pending = layout;
    }

    /** What the overlay multiplies into every widget's alpha: 1 except for the 0.2 s of a switch. */
    public static float fade() {
        if (fadeStart == 0) return 1f;
        float t = Math.clamp((now() - fadeStart) / (float) HALF, 0f, 1f);
        return pending != null ? 1f - t : t;
    }

    private static void step(long slack) {
        if (fadeStart == 0 || now() - fadeStart < HALF + slack) return;
        if (pending == null) { fadeStart = 0; return; }
        String to = pending;
        pending = null;
        fadeStart = now();
        apply(to);
    }

    // ------------------------------------------------------------------ every frame / tick

    private static void frame(DrawContext context) {
        step(0);
        if (pillAt == 0) return;
        long age = now() - pillAt;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (age > PILL) { pillAt = 0; return; }
        if (mc.player == null || mc.currentScreen != null || mc.options.hudHidden) return;
        HudProfile p = store().active();
        String shown = pending != null && p.findLayout(pending) != null ? pending : p.inUse().name();
        int index = 0;
        for (int i = 0; i < p.layouts().size(); i++) if (p.layouts().get(i).name().equals(shown)) index = i;
        com.krovex.client.gui.deck.DeckHudPill.draw(context, shown, index, p.layouts().size(), age, PILL);
    }

    public static void tick(MinecraftClient client) {
        if (KEY == null || store() == null) return;
        if (client.player != null) while (KEY.wasPressed()) next();
        step(60);                                      // F1 hides the HUD, and with it the frames that finish a switch
        if (++ticks % 10 != 0) return;
        if (store().autoLayouts()) auto(client);
    }

    private static void auto(MinecraftClient client) {
        // never under an open editor or menu: the change is noticed as soon as the screen closes
        if (client.world != null && client.currentScreen != null) return;
        var profiles = store();
        HudProfile p = profiles.active();
        String back = profiles.autoReturn();
        if (back != null && p.findLayout(back) == null) { profiles.setAutoReturn(back = null); profiles.save(); }
        String to = AUTO.check(p, title(client), back);
        if (to == null) return;
        boolean returning = to.equals(back) && p.layoutForTitle(title(client)) == null;
        if (returning) profiles.setAutoReturn(null);
        else if (!to.equals(p.inUse().name()) && back == null) profiles.setAutoReturn(p.inUse().name());
        if (to.equals(p.inUse().name())) { profiles.save(); return; }
        if (client.world != null && client.currentScreen == null) {
            pillAt = now();
            fadeTo(to);
        } else {
            pending = null;
            fadeStart = 0;
            apply(to);
        }
    }

    /** The sidebar's title in plain lower-case letters, "" when there is none. */
    private static String title(MinecraftClient client) {
        if (client.world == null) return "";
        var objective = client.world.getScoreboard().getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
        return objective == null ? "" : HudLayout.plain(objective.getDisplayName().getString());
    }

    public static void renamed(String from, String to) { AUTO.renamed(from, to); }

    public static void setAuto(boolean on) {
        AUTO.reset();
        store().setAutoReturn(null);
        store().setAutoLayouts(on);
        store().save();
    }

    /** The active config is about to be left or stored for good: an automatic switch is taken back first. */
    public static void leaving() {
        var profiles = store();
        if (pending != null) { String to = pending; pending = null; fadeStart = 0; apply(to); }
        String back = profiles.autoReturn();
        if (back == null) return;
        profiles.setAutoReturn(null);
        apply(back);
        AUTO.reset();                                  // same config afterwards (a copy was made): the title may switch it again
        profiles.save();
    }
}
