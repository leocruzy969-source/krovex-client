package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Freelook module: hold Left Alt (a normal KeyBinding) to swing the camera around your player in third person while
 * your player keeps facing and moving the same way. The mouse turns only the camera (KrovexFreelookLookMixin on
 * Entity.changeLookDirection), the camera uses those angles (KrovexFreelookCameraMixin on Camera.update), and the
 * perspective you had comes back when you let go. Off by default: some servers do not allow it.
 * The key on its card is this hold key (KxKeys.binding). Switching the module on with no key set brings Left Alt back,
 * and while it is on, a separate Freelook mod on the same key stays quiet: two cameras on one key fight each other.
 */
public final class Freelook {
    private Freelook() {}

    public static final String ID = "freelook";
    public static KeyBinding KEY;

    private static boolean active, toggled, wasDown, preview;
    private static float yaw, pitch;
    private static Perspective before;

    static final String OTHER_KEY = "freelook.key.activate";     // the name in options.txt of the other mod's key
    private static KeyBinding other;
    private static boolean started, wasOn, silence;

    public static void register(KeyBinding.Category category) {
        KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.freelook", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, category));
    }

    /** True for the other Freelook mod's key while Krovex's is on and uses the same key. */
    public static boolean replaces(KeyBinding binding) { return silence && binding == other; }

    /** True while the module is on but no key would start it. */
    public static boolean noKey() { return wasOn && KEY != null && KEY.isUnbound(); }

    private static void keys(MinecraftClient mc) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null || KEY == null) return;
        boolean on = store.stateFor(ID).switchedOn();
        if (!started) {
            started = true;
            other = KeyBinding.byId(OTHER_KEY);
        } else if (on && !wasOn && KEY.isUnbound()) {
            KEY.setBoundKey(KEY.getDefaultKey());
            KeyBinding.updateKeysByCode();
            mc.options.write();
        }
        wasOn = on;
        silence = on && other != null && !KEY.isUnbound() && KEY.getBoundKeyTranslationKey().equals(other.getBoundKeyTranslationKey());
    }

    public static boolean active() { return active || preview; }

    /** The settings preview: the camera looks this way, with no key held. */
    public static void preview(float cameraYaw, float cameraPitch) {
        preview = true;
        yaw = cameraYaw;
        pitch = cameraPitch;
    }

    public static void previewEnd() { preview = false; }
    public static float yaw() { return yaw; }
    public static float pitch() { return pitch; }

    /** The mouse turned: move the camera instead of the player. */
    public static void turn(double dx, double dy) {
        if (Features.flag(ID, "invert", false)) dy = -dy;
        yaw += (float) dx * .15f;
        pitch = Math.clamp(pitch + (float) dy * .15f, -90f, 90f);
    }

    public static void tick(MinecraftClient mc) {
        keys(mc);
        boolean down = KEY != null && KEY.isPressed();
        boolean want;
        if (mc.player == null || mc.currentScreen != null || !Features.on(ID)) { want = false; toggled = false; }
        else if (Features.flag(ID, "hold", true)) want = down;
        else {
            if (down && !wasDown) toggled = !toggled;
            want = toggled;
        }
        wasDown = down;
        if (want && !active) {
            active = true;
            yaw = mc.player.getYaw();
            pitch = mc.player.getPitch();
            before = mc.options.getPerspective();
            if (before.isFirstPerson()) mc.options.setPerspective(Perspective.THIRD_PERSON_BACK);
        } else if (!want && active) {
            active = false;
            if (before != null) mc.options.setPerspective(before);
            before = null;
        }
    }
}
