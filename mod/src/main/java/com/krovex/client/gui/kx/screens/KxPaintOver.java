package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.KxPrefs;
import com.krovex.client.gui.kx.screens.title.ScenePhoto;
import com.krovex.client.gui.kx.screens.title.SceneRenderer;
import com.krovex.client.gui.kx.screens.title.SceneSpec;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The same technique as {@link KxSkin} for more vanilla screens: the screen stays vanilla's own object, Krovex paints its
 * design over it and presses its buttons. Register AFTER KxSkin: what is painted here covers what KxSkin painted. If a
 * painter ever fails, that screen is handed back to vanilla until it is opened again.
 */
public final class KxPaintOver {
    private KxPaintOver() {}

    public interface Ui { void draw(Screen s, float age); }

    /** {@code still}: a card without any input, for screens the game draws once and leaves standing (MessageScreen). */
    private record Paint(Ui ui, Predicate<Screen> when, boolean still) {}
    private static final Map<Class<? extends Screen>, Paint> PAINTS = new HashMap<>();

    private static boolean registered, stillFailed;

    /** Paints {@code ui} over every screen of exactly this class (other mods' subclasses keep their own look). */
    public static void add(Class<? extends Screen> type, Ui ui) { add(type, ui, s -> true); }

    public static void add(Class<? extends Screen> type, Ui ui, Predicate<Screen> when) { PAINTS.put(type, new Paint(ui, when, false)); }

    public static void register() {
        if (registered) return;
        registered = true;
        PAINTS.put(MessageScreen.class, new Paint((s, age) -> message(s), s -> true, true));
        KxRealmsSkin.add();

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            Paint p = PAINTS.get(screen.getClass());
            if (p == null) return;
            if (p.still()) {
                ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> { if (KxSwap.menusOn() && !stillFailed) still(p, s, ctx); });
                return;
            }
            long opened = System.nanoTime();
            boolean[] failed = {false};
            ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                boolean on = active(s, p, failed);
                ctx.createNewRootLayer();
                Kx.begin(ctx, mx, my, 900f);
                try {
                    if (on) {
                        if (Kx.confirmOpen()) Kx.modalComing();
                        p.ui().draw(s, (System.nanoTime() - opened) / 1e9f);
                        Kx.drawConfirm();
                    }
                } catch (RuntimeException e) {
                    failed[0] = true;
                    org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Krovex look failed on {}, showing vanilla's", s.getClass().getName(), e);
                    try { for (int i = 0; i < 16; i++) Kx.unclip(); } catch (RuntimeException none) { /* no clip left */ }
                    ctx.getMatrices().clear();                 // whatever the painter left pushed
                    ctx.getMatrices().pushMatrix();            // the one Kx.end pops
                } finally { Kx.end(); }
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (!p.when().test(s)) return true;
                Kx.mousePressed(click.x(), click.y(), click.button());
                boolean pass = !active(s, p, failed);
                if (!pass) KxHost.unfocusVanilla(s);       // a Krovex field click focuses it again on release
                return pass;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                if (!p.when().test(s)) return true;
                Kx.mouseReleased(click.x(), click.y(), click.button());
                return !active(s, p, failed);
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, sh, sv) -> {
                if (!active(s, p, failed)) return true;
                Kx.scrolled(sv);
                return false;
            });
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, input) -> {
                if (!active(s, p, failed)) return true;
                if (input.key() == 256 && !Kx.confirmOpen()) return true;          // Escape keeps vanilla's meaning
                if (s.getFocused() instanceof TextFieldWidget) return true;        // typing
                Kx.key(input.key(), input.modifiers());
                return false;
            });
        });
    }

    private static boolean active(Screen s, Paint p, boolean[] failed) {
        return !failed[0] && KxSwap.menusOn() && p.when().test(s);
    }

    /**
     * Draws a card that must be complete in its very first frame. Create World shows its MessageScreen for ONE frame and
     * then works; that frame is drawn while the title screen is still inside its own, so Kx.begin would inherit the
     * title's fade (and an entrance would stop at 0%): the old "black flash". The overlay frame starts at full opacity.
     */
    private static void still(Paint p, Screen s, DrawContext ctx) {
        ctx.createNewRootLayer();
        Kx.beginOverlay(ctx, 900f);
        try { p.ui().draw(s, 1f); }
        catch (RuntimeException e) {
            stillFailed = true;
            org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Krovex message card failed, showing the plain one", e);
        } finally { Kx.endOverlay(); }
    }

    // ------------------------------------------------------------------ the message card

    /** "Preparing for world creation...", "Saving world", "Reading world data...": a small glass card over the menu backdrop. */
    private static void message(Screen s) {
        backdrop();
        Text text = s.getTitle();
        List<String> keys = KxHost.keys(text);
        String key = keys.isEmpty() ? "" : keys.get(0);
        String title = key.startsWith("createWorld") ? "Create New World"
                : key.startsWith("selectWorld") ? "Opening your world"
                : key.equals("menu.savingLevel") ? "Leaving the world" : "One moment";
        float pad = 26, w = Math.min(480, Kx.W - 48), h = pad + 54 + 20 + 4 + pad, x = (Kx.W - w) / 2, y = (Kx.H - h) / 2 - 20;
        KxHost.panel(x, y, w, h);
        KxHost.title(title, Kx.fit(text.getString(), w - 2 * pad, 13, 500), x + pad, y + pad);
        bar(x + pad, y + h - pad - 4, w - 2 * pad);
    }

    /** A thin track with a light that glides to and fro (it stands in the middle with Reduce animations). */
    static void bar(float x, float y, float w) {
        float seg = w * .34f, t = (System.nanoTime() % 2_800_000_000L) / 1.4e9f;       // own clock: overlay frames have none
        float at = Kx.reduced() ? .5f : Kx.easeInOut(t < 1 ? t : 2 - t);
        Kx.rect(x, y, w, 4, 2, 0x29FFFFFF);
        Kx.rect(x + (w - seg) * at, y, seg, 4, 2, Kx.switchOn());
    }

    /**
     * KxHost.background for a frame that may be the only one for a while: only pictures that are ready are drawn. It never
     * asks the block world to be built (SceneRenderer.draw would).
     */
    private static void backdrop() {
        if (!KxSceneLook.on()) { KxHost.background(.45f); return; }
        float W = Kx.W, H = Kx.H, mx = Kx.px(W / 2);
        Kx.rect(0, 0, W, H, 0, Kx.BG);
        boolean photo = SceneSpec.photoStyle() && !ScenePhoto.missing(SceneSpec.current());
        if (!photo || !ScenePhoto.draw(Kx.c, Kx.px(W), Kx.px(H), mx, 1f)) SceneRenderer.drawFinished(Kx.c, Kx.px(W), Kx.px(H), 1f);
        Kx.rect(0, 0, W, H, 0, 0x4F07040F);                                            // the veil of KxSceneLook.backdrop(.45)
        Kx.box(0, 0, W * .6f, H, 0, Kx.grad(90, 0x6605030D, 0x0005030D), 0, 0);
        Kx.box(0, H * .7f, W, H * .3f, 0, Kx.grad(180, 0x00000000, 0x66000000), 0, 0);
    }
}
