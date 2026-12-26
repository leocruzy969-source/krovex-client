package com.krovex.client.features.grass;

import com.krovex.client.features.Features;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.world.LevelLoadingScreen;
import net.minecraft.client.render.model.BlockStateModel;
import net.minecraft.util.math.BlockPos;
import org.slf4j.LoggerFactory;

/** The sides of grass blocks join up with the grass around them instead of showing dirt. Picture only. */
public final class BetterGrass {
    private BetterGrass() {}

    public static final String ID = "better-grass";
    /** Pick, saved by index: only append. */
    public static final String MODE = "mode";
    public static final String[] MODES = {"Fancy", "Fast", "Full"};
    public static final int FANCY = 0, FAST = 1, FULL = 2;
    /** Switches: which blocks join. */
    public static final String GRASS = "grass", PATH = "path", PODZOL = "podzol", MYCELIUM = "mycelium", NYLIUM = "nylium", SNOWY = "snowy";
    /** Switch: snow goes on under plants and fences that stand in it. */
    public static final String SNOW_UNDER = "snowunder";

    /** Another mod already does this: then this module does nothing (see OtherMods). */
    private static final boolean TAKEN = FabricLoader.getInstance().isModLoaded("lambdabettergrass")
            || FabricLoader.getInstance().isModLoaded("bettergrassify");

    public static boolean taken() { return TAKEN; }
    public static boolean on() { return !TAKEN && Features.on(ID); }

    // ---- what the chunk builders read ----

    /** One set of settings; a new one is made for every change. Chunk builders (worker threads) read this and nothing else. */
    public record Live(boolean on, int mode, int kinds, boolean snowUnder) {
        public boolean joins(int kind) { return (kinds >> kind & 1) != 0; }
    }

    private static final Live OFF = new Live(false, FANCY, 0, false);
    private static volatile Live live = OFF;
    private static volatile boolean broken;

    /** The hill of the live preview has the settings to itself, so looking at it never draws the whole world again. */
    private record Shown(Live set, BlockPos from, BlockPos to) {
        boolean has(BlockPos p) {
            return p.getX() >= from.getX() && p.getX() <= to.getX() && p.getZ() >= from.getZ() && p.getZ() <= to.getZ()
                    && p.getY() >= from.getY() && p.getY() <= to.getY();
        }
    }
    private static volatile Shown shown;

    /** The settings the world is drawn with right now (never null, off after an error). */
    static Live live() { return live; }

    /** The settings for the block at this place. Read them once per block. */
    static Live live(BlockPos pos) {
        Shown s = shown;
        return s != null && s.has(pos) ? s.set : live;
    }

    /** The preview's hill stands between these two corners (as if the module were on) until {@link #hide}. */
    public static void show(MinecraftClient client, BlockPos from, BlockPos to) {
        if (TAKEN || broken) return;
        Shown s = shown, now = new Shown(settings(), from, to);
        if (now.equals(s)) return;
        shown = now;
        if (s != null) client.worldRenderer.scheduleBlockRenders(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ());
    }

    public static void hide() { shown = null; }

    /** Something went wrong while a chunk was built: normal grass until the next resource load, one line in the log. */
    static void fail(Throwable e) {
        synchronized (BetterGrass.class) {
            live = OFF;
            shown = null;
            if (broken) return;
            broken = true;
        }
        LoggerFactory.getLogger("krovex-client").warn("Better Grass is off for now, normal grass is drawn", e);
    }

    /** Once at start, before the first resource load. The models are always wrapped, so on and off need no reload. */
    public static void register() {
        if (TAKEN) return;
        ModelLoadingPlugin.register(ctx -> {
            broken = false;                              // new models, new try; tick() switches it on again
            ctx.modifyBlockModelAfterBake().register(ModelModifier.WRAP_PHASE, (model, c) -> {
                try {
                    BlockStateModel mine = JoinModel.wrapIfNeeded(model, c.state(), c);
                    return mine != model ? mine : SnowUnder.wrapIfNeeded(model, c.state(), c);
                } catch (RuntimeException | LinkageError e) {
                    fail(e);
                    return model;
                }
            });
        });
    }

    // ---- client thread ----

    private static final long WAIT = 400;                 // ms after the last change before the chunks are drawn again
    private static Live wanted = OFF;
    private static long changed;
    private static boolean drawn;                         // the world on screen was built while the module was on

    private static boolean sw(String key) { return Features.flag(ID, key, true); }

    private static Live read() { return broken || !on() ? OFF : settings(); }

    /** What is picked in the menu, also while the module is off. */
    public static Live settings() {
        int kinds = 0;
        if (sw(GRASS)) kinds |= 1 << GrassRules.GRASS;
        if (sw(PATH)) kinds |= 1 << GrassRules.PATH;
        if (sw(PODZOL)) kinds |= 1 << GrassRules.PODZOL;
        if (sw(MYCELIUM)) kinds |= 1 << GrassRules.MYCELIUM;
        if (sw(NYLIUM)) kinds |= 1 << GrassRules.CRIMSON | 1 << GrassRules.WARPED;
        if (sw(SNOWY)) kinds |= 1 << GrassRules.SNOW;
        boolean under = sw(SNOW_UNDER);
        if (kinds == 0 && !under) return OFF;
        int mode = Math.clamp(Math.round(Features.value(ID, MODE, FANCY)), 0, MODES.length - 1);
        return new Live(true, mode, kinds, under);
    }

    /** Every client tick, also in menus: takes over changed settings and draws the chunks again once they stand still. */
    public static void tick(MinecraftClient client) {
        if (TAKEN) return;
        Live now = read();
        if (client.world == null) { live = wanted = now; drawn = now.on(); return; }
        if (!now.equals(wanted)) { wanted = now; changed = System.currentTimeMillis(); }
        boolean stale = !wanted.equals(live) || drawn && !wanted.on();
        if (!stale || System.currentTimeMillis() - changed < WAIT) return;
        if (client.getOverlay() != null || client.currentScreen instanceof LevelLoadingScreen) return;
        live = wanted;
        drawn = wanted.on();
        client.worldRenderer.reload();
    }
}
