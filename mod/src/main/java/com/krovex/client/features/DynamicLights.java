package com.krovex.client.features;

import com.krovex.client.gui.kx.menu.ModuleSpecs;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BlockStateComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightingView;
import net.minecraft.world.chunk.light.LightingProvider;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Dynamic Lights: a torch or lantern in a hand lights up the ground around it, on your screen only.
 *
 * <p>The light is a layer of its own ({@link LightField}) that lies over the light the game stores. Whoever asks the client
 * world for block light gets the brighter of the two (KrovexDynamicLightMixin), so every renderer, the entities and your own
 * hand get it without a hook of their own. The stored light is never written: nothing can be left behind when the module goes
 * off, when the server sends new light or when you change worlds. The light of a singleplayer server is another object and
 * stays as it is, so mobs spawn exactly where they always did.
 */
public final class DynamicLights {
    private DynamicLights() {}

    public static final String ID = "dynamic-lights";

    /** The line under the module's preview. */
    public static final String NOTE = "Only you see the light: mobs still spawn as if it were dark. Walls stop it like they stop a real torch. "
            + "It rests in full daylight, where it could not be seen.";

    /** Another mod already does this: then this module does nothing (see OtherMods). */
    private static final boolean TAKEN = FabricLoader.getInstance().isModLoaded("lambdynlights")
            || FabricLoader.getInstance().isModLoaded("ryoamiclights") || FabricLoader.getInstance().isModLoaded("sodiumdynamiclights");

    private static final int MAX = 16;                     // lights at once, the nearest ones
    private static final double RANGE = 56;

    public static boolean taken() { return TAKEN; }

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Slider("Strength", "strength", .4, 1, 1, .05, ModuleSpecs::pct));
        l.add(new ModuleSpecs.Flag("Other players' torches", "players", true));
        l.add(new ModuleSpecs.Flag("Dropped items", "items", true));
        l.add(new ModuleSpecs.Flag("Fire, TNT and glowing mobs", "mobs", true));
        l.add(new ModuleSpecs.Flag("Torches go out under water", "water", true));
        l.add(new ModuleSpecs.Slider("Updates per second", "rate", 2, 10, 8, 1, v -> String.valueOf(Math.round(v))));
    }

    // ------------------------------------------------------------------ what the game reads (any thread)

    /** The client world's block light with the layer over it. A new one is made for every change. */
    private static final class Lit implements ChunkLightingView {
        final LightingProvider owner;
        final ChunkLightingView real;
        final Long2ObjectMap<byte[]> layer;

        Lit(LightingProvider owner, ChunkLightingView real, Long2ObjectMap<byte[]> layer) {
            this.owner = owner;
            this.real = real;
            this.layer = layer;
        }

        @Override public int getLightLevel(BlockPos pos) {
            int stored = real.getLightLevel(pos);
            byte[] own = layer.get(ChunkSectionPos.asLong(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4));
            return own == null ? stored : Math.max(stored, own[LightField.index(pos.getX(), pos.getY(), pos.getZ())]);
        }

        @Override public ChunkNibbleArray getLightSection(ChunkSectionPos pos) {
            ChunkNibbleArray stored = real.getLightSection(pos);
            byte[] own = layer.get(pos.asLong());
            return own == null ? stored : over(stored, own);
        }

        @Override public void checkBlock(BlockPos pos) { real.checkBlock(pos); }
        @Override public boolean hasUpdates() { return real.hasUpdates(); }
        @Override public int doLightUpdates() { return real.doLightUpdates(); }
        @Override public void setSectionStatus(ChunkSectionPos pos, boolean notReady) { real.setSectionStatus(pos, notReady); }
        @Override public void setColumnEnabled(net.minecraft.util.math.ChunkPos pos, boolean retain) { real.setColumnEnabled(pos, retain); }
        @Override public void propagateLight(net.minecraft.util.math.ChunkPos pos) { real.propagateLight(pos); }
    }

    /** A copy of a stored section with the layer over it; the stored one is only read. */
    static ChunkNibbleArray over(ChunkNibbleArray stored, byte[] own) {
        ChunkNibbleArray out = stored == null ? new ChunkNibbleArray() : stored.copy();
        for (int i = 0; i < own.length; i++) {
            if (own[i] == 0) continue;
            int x = i & 15, z = i >> 4 & 15, y = i >> 8;
            if (own[i] > out.get(x, y, z)) out.set(x, y, z, own[i]);
        }
        return out;
    }

    private static volatile Lit lit;

    /** What {@code provider.get(type)} answers: {@code real}, or the same with the layer over it. */
    public static ChunkLightingView view(LightingProvider provider, LightType type, ChunkLightingView real) {
        Lit now = lit;
        if (now == null || type != LightType.BLOCK || now.owner != provider || real instanceof Lit) return real;
        return now.real == real ? now : new Lit(provider, real, now.layer);
    }

    /** The light the game has stored, without the layer (the F3 screen: people check there where mobs can spawn). */
    public static int stored(int seen, LightType type, BlockPos pos) {
        Lit now = lit;
        return now == null || type != LightType.BLOCK ? seen : now.real.getLightLevel(pos);
    }

    // ------------------------------------------------------------------ once a tick

    private static ClientWorld world;
    private static long nextNanos;
    private static List<LightField.Source> last = List.of();
    private static int still;
    private static boolean failed;

    public static void tick(MinecraftClient mc) {
        if (TAKEN || failed) return;
        if (mc.world != world) {                          // another world: the old layer went with the old one
            world = mc.world;
            lit = null;
            last = List.of();
            nextNanos = 0;
        }
        if (world == null || mc.player == null) return;
        boolean on = Features.on(ID);
        if (!on && lit == null) return;
        long now = System.nanoTime();
        if (on && now < nextNanos) return;
        try {
            List<LightField.Source> sources = on ? sources(mc) : List.of();
            // nothing moved: look again now and then only, for a block that was placed or broken in the light
            if (sources.equals(last) && (sources.isEmpty() || ++still % 4 != 0)) { nextNanos = now + 100_000_000L; return; }
            last = sources;
            Long2ObjectMap<byte[]> layer = sources.isEmpty() ? null : LightField.spread(world, sources);
            publish(mc, layer == null || layer.isEmpty() ? null : layer);
            long took = System.nanoTime() - now;
            // a slow PC or a very open place gets fewer updates by itself
            nextNanos = now + Math.max((long) (1e9 / Math.clamp(Features.value(ID, "rate", 8), 2, 10)) - 25_000_000L, took * 30);
        } catch (RuntimeException e) {
            failed = true;
            try { publish(mc, null); } catch (RuntimeException ignored) { lit = null; }
            LoggerFactory.getLogger("krovex-client").warn("Dynamic Lights is off until the next start", e);
        }
    }

    /** Shows a new layer (null = none) and has the game draw the sections again whose picture changes. */
    private static void publish(MinecraftClient mc, Long2ObjectMap<byte[]> layer) {
        LightingProvider provider = world.getLightingProvider();
        Lit was = lit;
        ChunkLightingView real = provider.get(LightType.BLOCK);
        if (real instanceof Lit l) real = l.real;
        lit = layer == null ? null : new Lit(provider, real, layer);
        ChunkLightingView stored = real;
        LongOpenHashSet again = LightField.changed(was == null ? null : was.layer, layer, key -> stored.getLightSection(ChunkSectionPos.from(key)));
        for (long key : again) mc.worldRenderer.scheduleChunkRender(ChunkSectionPos.unpackX(key), ChunkSectionPos.unpackY(key), ChunkSectionPos.unpackZ(key));
    }

    // ------------------------------------------------------------------ what gives light

    private record Near(LightField.Source source, double distance) {}

    private static List<LightField.Source> sources(MinecraftClient mc) {
        double strength = Math.clamp(Features.value(ID, "strength", 1), .4, 1);
        boolean players = Features.flag(ID, "players", true), items = Features.flag(ID, "items", true), mobs = Features.flag(ID, "mobs", true);
        boolean day = daylight();
        Vec3d eye = mc.gameRenderer.getCamera().getCameraPos();
        List<Near> found = new ArrayList<>();
        for (Entity e : world.getEntities()) {
            int level = level(mc, e, players, items, mobs);
            if (level <= 0) continue;
            double d = e.getEntityPos().squaredDistanceTo(eye);
            if (d > RANGE * RANGE) continue;
            level = (int) Math.round(level * strength);
            BlockPos at = place(e);
            if (level < 2 || at == null || day && world.getLightLevel(LightType.SKY, at) >= 14) continue;
            found.add(new Near(new LightField.Source(at.getX(), at.getY(), at.getZ(), level), e == mc.player ? -1 : d));
        }
        found.sort(Comparator.comparingDouble(Near::distance));
        List<LightField.Source> out = new ArrayList<>();
        for (Near n : found) {
            if (out.size() == MAX) break;
            if (!out.contains(n.source)) out.add(n.source);
        }
        out.sort(Comparator.comparingInt(LightField.Source::x).thenComparingInt(LightField.Source::y).thenComparingInt(LightField.Source::z)
                .thenComparingInt(LightField.Source::level));       // two torches that swap places in the list are no change
        return out;
    }

    /** Full daylight under the open sky: block light is not visible there, so nothing has to be drawn again for it. */
    private static boolean daylight() {
        if (!world.getDimension().hasSkyLight()) return false;
        long time = Math.floorMod(world.getTimeOfDay(), 24000L);
        return time > 500 && time < 11500 && world.getRainGradient(1) < .2f;
    }

    private static int level(MinecraftClient mc, Entity e, boolean players, boolean items, boolean mobs) {
        if (e.isSpectator() || e.isRemoved()) return 0;
        boolean wet = e.isSubmergedIn(FluidTags.WATER);
        int level = 0;
        if (e == mc.player && Stage.showsTorch()) level = Stage.torchLit() ? 14 : 0;                                     // the settings preview
        else if (e == mc.player || players && e instanceof PlayerEntity || mobs && e instanceof LivingEntity && !(e instanceof PlayerEntity))
            level = Math.max(item(((LivingEntity) e).getMainHandStack(), wet), item(((LivingEntity) e).getOffHandStack(), wet));
        else if (e instanceof ItemEntity dropped) return items ? item(dropped.getStack(), e.isTouchingWater()) : 0;
        if (!mobs) return level;
        if (e.isOnFire() && !(e == mc.player && Stage.showsTorch())) level = Math.max(level, 14);
        return Math.max(level, glow(e.getType()));
    }

    private static int glow(EntityType<?> t) {
        if (t == EntityType.FIREBALL || t == EntityType.SMALL_FIREBALL || t == EntityType.DRAGON_FIREBALL) return 14;
        if (t == EntityType.END_CRYSTAL) return 12;
        if (t == EntityType.TNT || t == EntityType.BLAZE) return 10;
        if (t == EntityType.MAGMA_CUBE || t == EntityType.GLOW_SQUID || t == EntityType.SPECTRAL_ARROW || t == EntityType.EYE_OF_ENDER) return 8;
        return 0;
    }

    /** How brightly an item shines in a hand or on the ground, 0..15. A block shines as it would when placed. */
    static int item(ItemStack stack, boolean wet) {
        if (stack == null || stack.isEmpty()) return 0;
        Item i = stack.getItem();
        if (wet && Features.flag(ID, "water", true) && burns(i)) return 0;
        if (i == Items.LAVA_BUCKET) return 15;
        if (i == Items.GLOW_BERRIES || i == Items.FIRE_CHARGE) return i == Items.FIRE_CHARGE ? 10 : 12;
        if (i == Items.BLAZE_ROD || i == Items.NETHER_STAR) return 10;
        if (i == Items.GLOW_LICHEN) return 7;
        if (i == Items.SEA_PICKLE) return 6;
        if (i == Items.BLAZE_POWDER || i == Items.GLOWSTONE_DUST || i == Items.GLOW_INK_SAC || i == Items.PRISMARINE_CRYSTALS || i == Items.SPECTRAL_ARROW) return 7;
        if (!(i instanceof BlockItem block)) return 0;
        return stack.getOrDefault(DataComponentTypes.BLOCK_STATE, BlockStateComponent.DEFAULT).applyToState(block.getBlock().getDefaultState()).getLuminance();
    }

    private static boolean burns(Item i) {
        return i == Items.TORCH || i == Items.SOUL_TORCH || i == Items.COPPER_TORCH || i == Items.REDSTONE_TORCH || i == Items.CAMPFIRE || i == Items.SOUL_CAMPFIRE
                || i == Items.JACK_O_LANTERN || i == Items.BLAZE_ROD || i == Items.BLAZE_POWDER || i == Items.FIRE_CHARGE || i == Items.LAVA_BUCKET;
    }

    /** The block a light comes from: at the eyes, or at the feet when the head is in a block. Null = inside something solid. */
    private static BlockPos place(Entity e) {
        BlockPos at = BlockPos.ofFloored(e.getX(), e.getEyeY(), e.getZ());
        if (world.getBlockState(at).getOpacity() < 15) return at;
        at = BlockPos.ofFloored(e.getX(), e.getY() + .3, e.getZ());
        return world.getBlockState(at).getOpacity() < 15 ? at : null;
    }
}
