package com.krovex.client.features;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

import java.util.ArrayList;
import java.util.List;

/**
 * Krovex shoulder pets: small creatures built from coloured boxes (no Mojang textures), sitting on the player's
 * shoulder with a little idle motion. Drawn from Outfits.render (the player layer OutfitFeature), in the body's model space,
 * so they follow the body exactly. Your own pet is the "capes" module value "pet" (index into Outfits.PET_KEYS);
 * other Krovex players' pets come from the cape server (CapeSync.petOf).
 */
public final class Pets {
    private Pets() {}

    /** Display names, same order as {@link Outfits#PET_KEYS}. */
    public static final String[] NAMES = {"None", "Slime", "Cat", "Bird", "Ghost", "Robot", "Mini K",
            "Dragon", "Bee", "Fox", "Penguin", "Duck"};

    private static int worn(PlayerEntityRenderState state) {
        if (Outfits.isFigure(state)) return Outfits.myPet();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null && state.id == mc.player.getId()) return Outfits.myPet();
        if (mc.world == null) return 0;
        var e = mc.world.getEntityById(state.id);
        if (!(e instanceof PlayerEntity p)) return 0;
        return CapeSync.petOf(p.getUuid());
    }

    static void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state,
                       BipedEntityModel<PlayerEntityRenderState> model) {
        int pet = worn(state);
        if (pet <= 0 || pet >= NAMES.length) return;
        // left shoulder; the right one when a parrot already sits on the left; nowhere when both are taken
        int side;
        if (state.leftShoulderParrotVariant == null) side = 1;
        else if (state.rightShoulderParrotVariant == null) side = -1;
        else return;
        Identifier tex = Outfits.white();
        float age = state.age;
        List<float[]> boxes = new ArrayList<>();
        float bob = 0, yaw = (float) Math.sin(age * .045f + pet) * 12, squash = 0, roll = 0;
        boolean glow = false;
        switch (pet) {
            case 1 -> { slime(boxes); squash = (float) Math.sin(age * .16f) * .07f; yaw *= .4f; }
            case 2 -> cat(boxes, age);
            case 3 -> bird(boxes, age);
            case 4 -> { ghost(boxes, age); bob = 1.6f + (float) Math.sin(age * .09f) * .7f; glow = true; }
            case 5 -> robot(boxes, age);
            case 6 -> { miniK(boxes); bob = 1.2f + (float) Math.sin(age * .1f) * .5f; yaw = (float) Math.sin(age * .05f) * 28; }
            case 7 -> dragon(boxes, age);
            case 8 -> { bee(boxes, age); bob = 2.2f + (float) Math.sin(age * .13f) * .8f; }
            case 9 -> fox(boxes, age);
            case 11 -> { duck(boxes, age); roll = (float) Math.sin(age * .12f) * 4; yaw *= .8f; }
            default -> { penguin(boxes, age); roll = (float) Math.sin(age * .14f) * 6; yaw *= .5f; }
        }
        boolean chest = state.equippedChestStack != null && !state.equippedChestStack.isEmpty();
        model.setAngles(state);
        matrices.push();
        model.getRootPart().applyTransform(matrices);
        model.body.applyTransform(matrices);
        matrices.translate(side * 6f / 16f, -(chest ? 1.1f : .1f) / 16f - bob / 16f, 0);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));
        if (roll != 0) matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(roll));
        matrices.scale(.9f * (1 + squash), .9f * (1 - squash), .9f * (1 + squash));
        int l = glow ? 0xF000F0 : light;
        queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(tex), (entry, vc) -> Outfits.emit(entry, vc, l, boxes));
        matrices.pop();
    }

    // ------------------------------------------------------------------ shapes (pixels; seat at the origin, -y up, -z = face)

    private static void b(List<float[]> out, float x0, float y0, float z0, float x1, float y1, float z1, int rgb) {
        Outfits.box(out, Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1), Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1), rgb);
    }

    private static void slime(List<float[]> o) {
        int green = 0x6FCF5B, lightG = 0x93E57E, dark = 0x1E3A1A;
        b(o, -3, -5, -3, 3, 0, 3, green);
        b(o, -2.4f, -5.35f, -2.4f, 2.4f, -5, 2.4f, lightG);
        b(o, -2.1f, -3.7f, -3.2f, -.9f, -2.5f, -3, dark);
        b(o, .9f, -3.7f, -3.2f, 2.1f, -2.5f, -3, dark);
        b(o, -.7f, -1.7f, -3.2f, .7f, -1.2f, -3, dark);
    }

    private static void cat(List<float[]> o, float age) {
        int fur = 0xE8943A, pale = 0xFFF1DC, dark = 0xB86A1E, eye = 0x3FBF5A, nose = 0xF29BB0;
        b(o, -1.8f, -3.6f, -1.4f, 1.8f, 0, 2.6f, fur);                   // body, sitting
        b(o, -1.1f, -2.6f, -1.6f, 1.1f, 0, -1.4f, pale);                  // chest
        b(o, -2.3f, -7.1f, -3, 2.3f, -3.6f, .7f, fur);                    // head
        b(o, -2.3f, -8.3f, -1.6f, -1, -7.1f, -.5f, dark);                 // ears
        b(o, 1, -8.3f, -1.6f, 2.3f, -7.1f, -.5f, dark);
        b(o, -1.7f, -6, -3.15f, -.8f, -5.1f, -3, eye);
        b(o, .8f, -6, -3.15f, 1.7f, -5.1f, -3, eye);
        b(o, -1, -4.9f, -3.3f, 1, -3.8f, -3, pale);                       // muzzle
        b(o, -.35f, -4.9f, -3.45f, .35f, -4.4f, -3.3f, nose);
        float sway = (float) Math.sin(age * .12f);                        // tail: three pieces that sway
        for (int k = 0; k < 3; k++) {
            float x = sway * k * .55f;
            b(o, x - .5f, -1.2f - k * 1.3f, 2.6f + k * .5f, x + .5f, .1f - k * 1.3f, 3.6f + k * .5f, k == 2 ? dark : fur);
        }
    }

    private static void bird(List<float[]> o, float age) {
        int blue = 0x3BA7F0, deep = 0x1F6FC2, belly = 0xDDF1FF, beak = 0xF7A531, dark = 0x10202E;
        b(o, -1.7f, -4, -2, 1.7f, -.7f, 2, blue);                         // body
        b(o, -1.1f, -3.2f, -2.2f, 1.1f, -.9f, -2, belly);
        b(o, -1.5f, -6.4f, -2.7f, 1.5f, -4, .1f, blue);                   // head
        b(o, -.5f, -5.3f, -3.8f, .5f, -4.6f, -2.7f, beak);
        b(o, -1.65f, -5.8f, -1.9f, -1.5f, -5.1f, -1.2f, dark);            // eyes on the sides
        b(o, 1.5f, -5.8f, -1.9f, 1.65f, -5.1f, -1.2f, dark);
        float flap = Math.max(0, (float) Math.sin(age * .07f) - .75f) * 4;   // mostly folded, a quick flutter now and then
        float lift = flap * (.5f + .5f * (float) Math.sin(age * 1.6f)) * 1.6f;
        b(o, -2.3f - lift * .5f, -3.7f - lift, -1.4f, -1.7f, -1.3f - lift, 1.6f, deep);
        b(o, 1.7f, -3.7f - lift, -1.4f, 2.3f + lift * .5f, -1.3f - lift, 1.6f, deep);
        b(o, -.9f, -1.8f, 2, .9f, -1.2f, 3.8f, deep);                     // tail
        b(o, -.9f, -.7f, -.4f, -.4f, 0, .1f, beak);                       // feet
        b(o, .4f, -.7f, -.4f, .9f, 0, .1f, beak);
    }

    private static void ghost(List<float[]> o, float age) {
        int white = 0xF4F6FF, shade = 0xCDD3EE, dark = 0x1B1B2E;
        b(o, -2.3f, -6.2f, -2.3f, 2.3f, -1.2f, 2.3f, white);
        b(o, -1.9f, -6.6f, -1.9f, 1.9f, -6.2f, 1.9f, white);
        int step = (int) (age * .12f) & 1;                                // the ragged hem flickers
        for (int i = 0; i < 4; i++) {
            float x0 = -2.3f + i * 1.15f;
            float len = ((i + step) & 1) == 0 ? 1.1f : .5f;
            b(o, x0, -1.2f, -2.3f, x0 + 1.15f, -1.2f + len, 2.3f, ((i + step) & 1) == 0 ? white : shade);
        }
        b(o, -1.5f, -4.9f, -2.45f, -.6f, -3.6f, -2.3f, dark);
        b(o, .6f, -4.9f, -2.45f, 1.5f, -3.6f, -2.3f, dark);
        b(o, -.5f, -3, -2.45f, .5f, -2.3f, -2.3f, dark);
    }

    private static void robot(List<float[]> o, float age) {
        int body = 0x8E97A8, head = 0xC3CAD6, visor = 0x10202E, eye = 0x38E1FF, bolt = 0x5B6474;
        b(o, -2, -3.2f, -1.6f, 2, 0, 1.6f, body);
        b(o, -.9f, -2.4f, -1.75f, .9f, -1, -1.6f, bolt);                  // chest plate
        b(o, -2.8f, -2.9f, -.6f, -2, -.8f, .6f, bolt);                    // arms
        b(o, 2, -2.9f, -.6f, 2.8f, -.8f, .6f, bolt);
        b(o, -2.5f, -6.8f, -2.2f, 2.5f, -3.4f, 2.2f, head);
        b(o, -2, -6, -2.35f, 2, -4.4f, -2.2f, visor);
        boolean blink = ((int) age) % 70 < 3;
        if (!blink) {
            b(o, -1.5f, -5.7f, -2.45f, -.6f, -4.8f, -2.35f, eye);
            b(o, .6f, -5.7f, -2.45f, 1.5f, -4.8f, -2.35f, eye);
        }
        b(o, -.25f, -8.3f, -.25f, .25f, -6.8f, .25f, bolt);               // antenna with a blinking lamp
        b(o, -.6f, -9.3f, -.6f, .6f, -8.3f, .6f, ((int) (age / 12)) % 2 == 0 ? 0xFF4A4A : 0x7A1F1F);
    }

    private static void dragon(List<float[]> o, float age) {
        int green = 0x3FAE6A, deep = 0x2A7F52, belly = 0xE8D58A, horn = 0xF2EBD0, eye = 0xFFD23A, dark = 0x14261B;
        b(o, -1.7f, -3.4f, -1.6f, 1.7f, 0, 2.4f, green);                  // body
        b(o, -1.1f, -2.6f, -1.8f, 1.1f, 0, -1.6f, belly);
        b(o, -1.5f, -6.4f, -3.4f, 1.5f, -3.4f, -.4f, green);              // head
        b(o, -1.1f, -5, -4.8f, 1.1f, -3.7f, -3.4f, deep);                 // snout
        b(o, -.9f, -4.9f, -4.9f, -.5f, -4.5f, -4.8f, dark);               // nostrils
        b(o, .5f, -4.9f, -4.9f, .9f, -4.5f, -4.8f, dark);
        b(o, -1.6f, -5.8f, -3, -1.5f, -5, -2.2f, eye);                    // eyes on the sides
        b(o, 1.5f, -5.8f, -3, 1.6f, -5, -2.2f, eye);
        b(o, -1.3f, -7.8f, -1.2f, -.7f, -6.4f, -.6f, horn);               // horns
        b(o, .7f, -7.8f, -1.2f, 1.3f, -6.4f, -.6f, horn);
        for (int k = 0; k < 3; k++)                                       // back spikes
            b(o, -.3f, -4.2f, -.6f + k * 1.1f, .3f, -3.4f, k * 1.1f, deep);
        float flap = (float) Math.sin(age * .18f) * 1.2f;                 // wings: slow beats
        b(o, -5.2f, -5.2f - flap, .2f, -1.7f, -2.6f, .7f, deep);
        b(o, 1.7f, -5.2f - flap, .2f, 5.2f, -2.6f, .7f, deep);
        b(o, -5.2f, -5.6f - flap, .1f, -4.6f, -2.2f - flap * .5f, .8f, dark);
        b(o, 4.6f, -5.6f - flap, .1f, 5.2f, -2.2f - flap * .5f, .8f, dark);
        float sway = (float) Math.sin(age * .1f);                         // tail: three pieces, the tip is a spade
        for (int k = 0; k < 3; k++) {
            float x = sway * k * .5f;
            b(o, x - .6f + k * .1f, -1.6f, 2.4f + k * 1.2f, x + .6f - k * .1f, -.4f, 3.6f + k * 1.2f, k == 2 ? deep : green);
        }
    }

    private static void bee(List<float[]> o, float age) {
        int yellow = 0xF7C531, black = 0x2A1F10, wing = 0xEAF6FF, eye = 0x0E0A06;
        for (int k = 0; k < 5; k++)                                       // striped body, front to back
            b(o, -2, -4, -2.5f + k, 2, -1, -1.5f + k, k % 2 == 0 ? yellow : black);
        b(o, -1.8f, -3.9f, -3.5f, 1.8f, -1.2f, -2.5f, yellow);            // face
        b(o, -1.5f, -3.4f, -3.65f, -.7f, -2.4f, -3.5f, eye);
        b(o, .7f, -3.4f, -3.65f, 1.5f, -2.4f, -3.5f, eye);
        b(o, -1, -5.2f, -3.6f, -.7f, -3.9f, -3.3f, black);                // feelers
        b(o, .7f, -5.2f, -3.6f, 1, -3.9f, -3.3f, black);
        b(o, -.3f, -2.8f, 2.5f, .3f, -2.2f, 3.4f, black);                 // sting
        float beat = (float) Math.sin(age * 2.6f) * 1.3f;                 // wings: fast beats
        b(o, -4.4f, -4.9f - beat, -1.2f, -1, -4.5f, 1.2f, wing);
        b(o, 1, -4.9f - beat, -1.2f, 4.4f, -4.5f, 1.2f, wing);
    }

    private static void fox(List<float[]> o, float age) {
        int fur = 0xE2762B, white = 0xFFF7EC, dark = 0x2B1A12, deep = 0xB5551A;
        b(o, -1.8f, -3.4f, -1.4f, 1.8f, 0, 2.6f, fur);                    // body, sitting
        b(o, -1.2f, -2.8f, -1.6f, 1.2f, 0, -1.4f, white);                 // chest
        b(o, -2.3f, -6.8f, -2.8f, 2.3f, -3.4f, .6f, fur);                 // head
        b(o, -2.3f, -4.6f, -2.95f, -1, -3.4f, -2.8f, white);              // cheeks
        b(o, 1, -4.6f, -2.95f, 2.3f, -3.4f, -2.8f, white);
        b(o, -1, -4.9f, -4.4f, 1, -3.6f, -2.8f, white);                   // snout
        b(o, -.4f, -4.9f, -4.6f, .4f, -4.4f, -4.4f, dark);                // nose
        b(o, -1.7f, -5.9f, -2.95f, -.9f, -5.1f, -2.8f, dark);             // eyes
        b(o, .9f, -5.9f, -2.95f, 1.7f, -5.1f, -2.8f, dark);
        b(o, -2.3f, -8, -1.4f, -.9f, -6.8f, -.4f, fur);                   // ears with dark tips
        b(o, .9f, -8, -1.4f, 2.3f, -6.8f, -.4f, fur);
        b(o, -2, -8.8f, -1.3f, -1.2f, -8, -.5f, dark);
        b(o, 1.2f, -8.8f, -1.3f, 2, -8, -.5f, dark);
        float sway = (float) Math.sin(age * .09f);                        // bushy tail, white tip
        for (int k = 0; k < 3; k++) {
            float x = sway * k * .6f, r = k == 1 ? 1.1f : .85f;
            b(o, x - r, -2.2f - k * .9f, 2.6f + k * 1.3f, x + r, -.1f - k * .9f, 3.9f + k * 1.3f, k == 2 ? white : k == 1 ? fur : deep);
        }
    }

    private static void penguin(List<float[]> o, float age) {
        int dark = 0x1D2733, white = 0xF6F8FC, orange = 0xF59B23, eye = 0x0B0F14;
        b(o, -2, -5.2f, -1.6f, 2, -.4f, 1.8f, dark);                      // body
        b(o, -1.4f, -4.6f, -1.8f, 1.4f, -.6f, -1.6f, white);              // belly
        b(o, -1.8f, -7.9f, -1.7f, 1.8f, -5.2f, 1.7f, dark);               // head
        b(o, -1.4f, -7, -1.85f, -.3f, -5.6f, -1.7f, white);               // face patches
        b(o, .3f, -7, -1.85f, 1.4f, -5.6f, -1.7f, white);
        b(o, -1, -6.7f, -1.95f, -.6f, -6.2f, -1.85f, eye);
        b(o, .6f, -6.7f, -1.95f, 1, -6.2f, -1.85f, eye);
        b(o, -.5f, -6.1f, -2.7f, .5f, -5.5f, -1.7f, orange);              // beak
        float flip = Math.max(0, (float) Math.sin(age * .14f)) * .9f;     // flippers lift a little as it rocks
        b(o, -2.6f - flip, -4.8f, -.7f, -2, -1.6f - flip, .9f, dark);
        b(o, 2, -4.8f, -.7f, 2.6f + flip, -1.6f - flip, .9f, dark);
        b(o, -1.6f, -.4f, -2.2f, -.4f, 0, .4f, orange);                   // feet
        b(o, .4f, -.4f, -2.2f, 1.6f, 0, .4f, orange);
    }

    private static void duck(List<float[]> o, float age) {
        int yellow = 0xFFD23A, light = 0xFFE88A, deep = 0xF0B322, orange = 0xF58A1F, dark = 0xD96E10, eye = 0x14100A;
        b(o, -2.1f, -3.6f, -2, 2.1f, -.6f, 2.4f, yellow);                 // body
        b(o, -1.7f, -3.2f, -2.4f, 1.7f, -.8f, -2, light);                 // chest
        b(o, -1.3f, -4.2f, 2, 1.3f, -2.4f, 3.2f, yellow);                 // tail, turned up
        b(o, -.8f, -4.8f, 2.7f, .8f, -3.6f, 3.6f, deep);
        float nod = (float) Math.sin(age * .12f) * .2f;                   // the head nods as it waddles
        float y = -3.6f + nod;
        b(o, -1.7f, y - 3.4f, -2.7f, 1.7f, y, .6f, yellow);               // head
        b(o, -1.3f, y - 3.7f, -2.3f, 1.3f, y - 3.4f, .2f, light);
        b(o, -.3f, y - 4.5f, -1, .3f, y - 3.7f, -.4f, deep);              // a tuft
        b(o, -1.85f, y - 2.6f, -2.1f, -1.7f, y - 1.7f, -1.2f, eye);       // eyes on the sides
        b(o, 1.7f, y - 2.6f, -2.1f, 1.85f, y - 1.7f, -1.2f, eye);
        float quack = Math.sin(age * .05f) > .9 ? Math.max(0, (float) Math.sin(age * 1.1f)) * .6f : 0;   // now and then
        b(o, -1.1f, y - 1.7f, -4.4f, 1.1f, y - 1.1f, -2.7f, orange);      // a flat, wide bill
        b(o, -.9f, y - 1.1f + quack, -4.1f, .9f, y - .75f + quack, -2.7f, dark);
        float flap = Math.max(0, (float) Math.sin(age * .06f) - .8f) * 5; // the wings flutter now and then
        float lift = flap * (.5f + .5f * (float) Math.sin(age * 1.4f)) * 1.3f;
        b(o, -2.7f - lift * .5f, -3.2f - lift, -1.2f, -2.1f, -1.3f - lift, 1.8f, deep);
        b(o, 2.1f, -3.2f - lift, -1.2f, 2.7f + lift * .5f, -1.3f - lift, 1.8f, deep);
        b(o, -1.6f, -.6f, -1.8f, -.4f, 0, .2f, orange);                   // feet
        b(o, .4f, -.6f, -1.8f, 1.6f, 0, .2f, orange);
    }

    /** The Krovex K as a little floating letter in the theme colour. */
    private static void miniK(List<float[]> o) {
        int main = Features.accentBright() & 0xFFFFFF;
        int deep = Outfits.mix(main, 0x000000, .3f), pale = Outfits.mix(main, 0xFFFFFF, .35f);
        float z0 = -.8f, z1 = .8f;
        b(o, -2.4f, -7, z0, -1, 0, z1, main);                             // the stem
        b(o, -2.4f, -7, z0 - .1f, -1.9f, 0, z0, pale);
        for (int k = 0; k < 3; k++) {                                     // upper and lower arm, in steps
            float x0 = -1 + k * 1.1f;
            b(o, x0, -4.6f - k * 1.2f, z0, x0 + 1.3f, -3.2f - k * 1.2f, z1, k == 2 ? pale : main);
            b(o, x0, -3.8f + k * 1.2f, z0, x0 + 1.3f, -2.4f + k * 1.2f, z1, k == 2 ? deep : main);
        }
    }
}
