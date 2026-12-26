package com.krovex.client.gui.kx.menu;

import com.krovex.client.features.PlayerAnims;
import com.krovex.client.features.anim.AnimDemo;
import com.krovex.client.features.anim.AnimIn;
import com.krovex.client.features.anim.AnimMixer;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.modules.ModuleState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Arm;

/** The Player Animations preview: your own player going through every movement with the styles picked right now. */
final class AnimPreview {
    private AnimPreview() {}

    private static final AnimIn IN = new AnimIn();
    private static final int HELD = AnimMixer.SLOTS - AnimMixer.EAT;
    private static final int[] PICKED = new int[HELD];
    private static double start;
    private static long last;

    /**
     * The moment of the demo to show: the usual scene, then only the parts whose style is not Vanilla. A style of those that was
     * just picked is shown at once.
     */
    private static float moment(ModuleState s) {
        long now = System.nanoTime();
        boolean fresh = now - last > 1_000_000_000L;                        // the page was just opened
        last = now;
        int n = 0, jump = -1;
        int[] parts = new int[HELD];
        for (int i = 0; i < HELD; i++) {
            int style = (int) Math.round(s.value(PlayerAnims.key(AnimMixer.EAT + i), 0));
            if (style > 0) {
                if (!fresh && style != PICKED[i]) jump = n;
                parts[n++] = i;
            }
            PICKED[i] = style;
        }
        double time = now / 1e9;
        if (jump >= 0) start = time - AnimDemo.LENGTH - jump * AnimDemo.PART;
        double t = (time - start) % (AnimDemo.LENGTH + n * AnimDemo.PART);
        if (t < 0) t = 0;
        if (t < AnimDemo.LENGTH || n == 0) return (float) Math.min(t, AnimDemo.LENGTH - 1e-3);
        double u = t - AnimDemo.LENGTH;
        int k = Math.min(n - 1, (int) (u / AnimDemo.PART));
        return (float) (AnimDemo.LENGTH + parts[k] * AnimDemo.PART + Math.min(u - k * AnimDemo.PART, AnimDemo.PART - 1e-3));
    }

    /** Something to eat, drink or read in the hand of the figure (the picture only). */
    private static void hold(PlayerEntityRenderState ps, int part) {
        if (part < 0) return;
        var mc = MinecraftClient.getInstance();
        boolean left = ps.mainArm == Arm.LEFT;
        ps.rightHandItemState.clear();
        ps.leftHandItemState.clear();
        if (part > 2 || mc.player == null) return;
        ItemStack stack = new ItemStack(part == 0 ? Items.GOLDEN_APPLE : part == 1 ? Items.HONEY_BOTTLE : Items.FILLED_MAP);
        mc.getItemModelManager().updateForLivingEntity(left ? ps.leftHandItemState : ps.rightHandItemState, stack,
                left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, mc.player);
    }

    static void draw(ModuleState s, float x, float y, float w, float h) {
        var ps = VisualPreviews.playerState();
        if (ps == null) return;
        float t = moment(s);
        hold(ps, AnimDemo.held(t));
        float up = AnimDemo.fill(IN, t);
        PlayerAnims.preview(ps, t);
        // a slow turn between seeing the front and the back
        float yaw = -35 + 185 * (.5f - .5f * (float) Math.cos(System.nanoTime() / 1e9 % 22 / 22 * Math.PI * 2));
        float tall = 3.1f, unit = h / tall;
        VisualPreviews.model(ps, x, y + unit * (.2f - up), w, h, tall, VisualPreviews.view(yaw, -8));
        Kx.chip(AnimDemo.name(t), x + 10, y + 10);
    }
}
