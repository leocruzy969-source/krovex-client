package com.krovex.client.stats;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Kills and deaths for the Profile stats (user asked for them). A player you hit counts as your kill when it dies within
 * 5 seconds of your last hit; your own deaths count when your health reaches zero. Only counted on this PC.
 */
public final class CombatTracker {
    private CombatTracker() {}

    private static final Map<Integer, Long> HIT = new HashMap<>();
    private static boolean wasDead;

    public static void register() {
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient() && entity instanceof PlayerEntity && entity != player) HIT.put(entity.getId(), System.nanoTime());
            return ActionResult.PASS;
        });
    }

    public static void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) { HIT.clear(); wasDead = false; return; }
        long now = System.nanoTime();
        for (Iterator<Map.Entry<Integer, Long>> it = HIT.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (now - e.getValue() > 5_000_000_000L) { it.remove(); continue; }
            var ent = mc.world.getEntityById(e.getKey());
            if (ent instanceof LivingEntity le && (le.isDead() || le.getHealth() <= 0)) {
                KxStats.kill();
                com.krovex.client.features.KillEffects.onKill(mc, le);
                it.remove();
            }
        }
        boolean dead = mc.player.isDead() || mc.player.getHealth() <= 0;
        if (dead && !wasDead) KxStats.death();
        wasDead = dead;
    }
}
