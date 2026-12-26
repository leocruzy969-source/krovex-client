package com.krovex.client.gui.kx.screens;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.gui.deck.DeckGfx;
import com.krovex.client.gui.deck.DeckHits;
import com.krovex.client.gui.deck.DeckPauseKit;
import com.krovex.client.gui.deck.DeckType;
import com.krovex.client.gui.deck.DeckType.Style;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.modules.ModuleDefinition;
import com.krovex.client.modules.ModuleRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.Perspective;
import net.minecraft.text.Text;

/**
 * "See it in game": the menu gets out of the way and the real game stays on screen with the module on, so it looks
 * exactly as it will when played. Drag to look around, switch the module off and on to compare, Done goes back. The
 * module's switch and the camera view are put back as they were.
 */
public final class KxLiveViewScreen extends Screen {
    private final Screen back;
    private final String id;
    private boolean wasOn;
    private Perspective wasView;
    private boolean opened;
    private long nextHurt;

    public KxLiveViewScreen(Screen back, String id) {
        super(Text.literal("Live preview"));
        this.back = back;
        this.id = id;
    }

    /** Switching this one reloads the resource packs, so the preview leaves it as it is. */
    private boolean switchable() { return !id.equals("small-held-items"); }

    @Override
    protected void init() {
        if (opened) return;
        opened = true;
        com.krovex.client.features.Stage.end(client);
        var state = KrovexClientMod.moduleStateStore().stateFor(id);
        wasOn = state.switchedOn();
        if (switchable()) state.setEnabled(true);
        wasView = client.options.getPerspective();
        switch (id) {
            case "player-outline", "hitboxes", "hit-colour" -> client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            case "sheathed" -> {                            // what you do not have is shown as an example
                client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
                com.krovex.client.features.Sheathed.examples = true;
            }
            case "own-nametag", "3d-skin" -> client.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
            case "glint-colour" -> {                        // an enchanted item in your hand, picture only
                client.options.setPerspective(Perspective.FIRST_PERSON);
                com.krovex.client.features.CombatVisuals.preview = "glint";
            }
            case "mace-colours" -> {                        // a Density mace in your main hand, a Breach one in the other
                client.options.setPerspective(Perspective.FIRST_PERSON);
                com.krovex.client.features.CombatVisuals.preview = "mace";
            }
            case "weapon-skins" -> {                        // your weapons with their looks, one in each hand
                client.options.setPerspective(Perspective.FIRST_PERSON);
                com.krovex.client.features.CombatVisuals.preview = "skins";
            }
            case "shield-skins" -> {                        // your own eyes only see the back of it
                client.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
                com.krovex.client.features.CombatVisuals.preview = com.krovex.client.features.CombatVisuals.SHIELD_LOOK;
            }
            case "transparent-shield" -> {                  // a shield in your other hand, held and raised in turn
                client.options.setPerspective(Perspective.FIRST_PERSON);
                com.krovex.client.features.CombatVisuals.preview = com.krovex.client.features.CombatVisuals.SHIELD_LOOK;
            }
            case "skin-totem" -> {                          // a totem in each hand, picture only
                client.options.setPerspective(Perspective.FIRST_PERSON);
                com.krovex.client.features.CombatVisuals.preview = com.krovex.client.features.CombatVisuals.TOTEM;
            }
            case "hand-animations" -> {                     // your hand swings and draws by itself
                client.options.setPerspective(Perspective.FIRST_PERSON);
                com.krovex.client.features.CombatVisuals.preview = com.krovex.client.features.HandAnims.PREVIEW;
            }
            case "small-held-items" -> {                    // your hand as the pack would draw it, without loading it
                client.options.setPerspective(Perspective.FIRST_PERSON);
                com.krovex.client.features.CombatVisuals.preview = "held";
            }
            default -> { }
        }
    }

    @Override
    public void removed() {
        var store = KrovexClientMod.moduleStateStore();
        var state = store.stateFor(id);
        com.krovex.client.features.CombatVisuals.preview = null;
        com.krovex.client.features.Sheathed.examples = false;
        if (state.enabled() != wasOn) {
            state.setEnabled(wasOn);
            store.save();
        }
        if (wasView != null) client.options.setPerspective(wasView);
        opened = false;
    }

    @Override
    public void tick() {
        // Damage Tint: flash your own player now and then (only on your screen; nothing is damaged)
        if (id.equals("hit-colour") && client.player != null && System.currentTimeMillis() >= nextHurt) {
            nextHurt = System.currentTimeMillis() + 1500;
            client.player.maxHurtTime = 10;
            client.player.hurtTime = 10;
        }
    }

    private String hint() {
        return switch (id) {
            case "saturation" -> client.player != null && client.player.getHungerManager().getSaturationLevel() <= 0
                    ? "Your saturation is 0: eat to see it." : "Look at your hunger bar (Survival).";
            case "custom-hotbar" -> "Look at your hotbar.";
            case "block-outline", "block-overlay" -> "Drag to aim at a block.";
            case "kill-effects", "totem-effects", "clean-explosions" -> "Press Play effect to watch it.";
            case "projectile-trails", "hit-particles", "item-physics" -> "Press Done, then throw or hit something to see it.";
            case "dynamic-lights" -> "Hold a torch or lantern in the dark, then drag.";
            case "loot-beams" -> "Press Done, then drop something to see it.";
            case "mace-colours" -> "Density and Breach, one in each hand.";
            case "weapon-skins" -> "Your skins, in your hands.";
            case "shield-skins" -> "Your shield, as others see it.";
            case "transparent-shield" -> "Look through your shield. Drag to turn.";
            case "skin-totem" -> "This is your totem in your hand.";
            case "motion-blur" -> "Drag to turn the camera.";
            case "better-grass" -> "Drag to look at a hill.";
            case "sheathed" -> "What you do not have is an example.";
            case "small-held-items" -> "This is your hand with the module on.";
            default -> "Drag to look around.";
        };
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        ModuleDefinition def = ModuleRegistry.byId(id);
        var state = KrovexClientMod.moduleStateStore().stateFor(id);
        DeckGfx.begin(context, mouseX, mouseY);
        try {
            DeckHits.begin();
            float[] win = DeckGfx.window();
            boolean blast = id.equals("clean-explosions"), totem = id.equals("totem-effects"), play = blast || totem || id.equals("kill-effects");
            float w = 320, h = play ? 250 : 196, x = win[0] + win[2] - w - 24, y = win[1] + 24;
            DeckPauseKit.panel(x, y, w, h);
            DeckHits.add("live:panel", x, y, w, h, DeckHits.Cursor.ARROW, null);
            float ix = x + 22, iw = w - 44, row = y + 30;
            DeckType.draw(Style.BUTTON, DeckPauseKit.fit(Style.BUTTON, def == null ? id : def.displayName(), iw), ix, row, 0xFFFFFFFF);
            row += 28;
            DeckType.draw(Style.CHIP, DeckPauseKit.fit(Style.CHIP, hint(), iw), ix, row, 0xB3FFFFFF);
            row += 24;
            if (switchable()) DeckPauseKit.primary("live:toggle", state.enabled() ? "Showing: on" : "Showing: off", ix, row, iw, 40, true,
                    () -> state.setEnabled(!state.enabled()));
            row += 50;
            if (play) {
                DeckPauseKit.primary("live:play", "Play effect", ix, row, iw, 40, true,
                        () -> {
                            if (blast) com.krovex.client.features.CleanExplosions.test(MinecraftClient.getInstance());
                            else if (totem) com.krovex.client.features.TotemEffects.test(MinecraftClient.getInstance());
                            else com.krovex.client.features.KillEffects.test(MinecraftClient.getInstance());
                        });
                row += 50;
            }
            DeckPauseKit.primary("live:done", "Done", ix, row, iw, 40, true, this::close);
            DeckHits.applyCursor();
        } finally {
            DeckGfx.end();
        }
    }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) DeckHits.press();
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (client.player != null && !"live:panel".equals(DeckHits.top())) {
            double gs = client.getWindow().getScaleFactor();
            client.player.changeLookDirection(dx * gs, dy * gs);
        }
        return true;
    }

    @Override public boolean keyPressed(KeyInput input) {
        if (input.key() == 256) close();
        return true;
    }

    @Override public void close() { Kx.clearFocus(); if (client != null) client.setScreen(back); }
    @Override public boolean shouldPause() { return false; }
}
