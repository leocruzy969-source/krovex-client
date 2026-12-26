package com.krovex.client.features;

import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import com.krovex.client.visuals.GameView;
import com.krovex.client.visuals.MacePaint;
import com.krovex.client.visuals.SpritePaint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.texture.SpriteContents;
import net.minecraft.client.util.math.Vector2f;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.HeldItemContext;
import net.minecraft.util.Identifier;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mace Colours: your own Density mace is red and your Breach mace is blue (both can be changed). The finished model of a
 * mace (KrovexMaceColoursMixin) keeps its shape and every pixel's shading: its quads are pointed at our own small copy of
 * the picture they use, with the colour in it. So any resource pack works, animated and 3D ones too. The copies are made
 * and repainted in the client tick, never while something is being drawn; until one is there the normal mace shows.
 * Only your own maces: what somebody else holds is never coloured, that would tell you their enchantment.
 */
public final class MaceColours {
    private MaceColours() {}

    public static final String ID = "mace-colours";
    public static final String NOTE = "Only you see it, and only on your own maces. The colour never shows what other players hold. "
            + "Works with any resource pack mace.";
    public static final int DENSITY = 0, BREACH = 1;
    private static final String[] KEYS = {"density", "breach"};
    public static final int[] DEFAULTS = {0xFF3B3B, 0x3B6BFF};

    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.CustomColour("density", null, 0, "Density colour", DEFAULTS[DENSITY]));
        l.add(new ModuleSpecs.CustomColour("breach", null, 0, "Breach colour", DEFAULTS[BREACH]));
        l.add(new ModuleSpecs.Slider("Strength", "strength", .2, 1, 1, .05, ModuleSpecs::pct));
    }

    // ------------------------------------------------------------------ which maces

    /** Pictures for the settings (never in your inventory): their place says which kind they are. */
    private static final class Show { static final ItemStack[] MACES = {show(), show()}; }
    private static boolean previewing;                       // the settings preview is drawing: colour them with the module off too
    private static boolean broken;

    private static ItemStack show() {
        ItemStack mace = new ItemStack(Items.MACE);
        mace.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        return mace;
    }

    /** The mace "See it in game" puts in your hand (picture only). */
    public static ItemStack shown(int kind) { return Show.MACES[kind]; }

    /** {@link #DENSITY}, {@link #BREACH}, or -1 to leave this item alone. Called for every item drawn: the cheap checks come first. */
    public static int kind(ItemStack stack, ItemDisplayContext ctx, HeldItemContext holder) {
        if (broken || stack == null || !stack.isOf(Items.MACE) || !(previewing || Features.on(ID))) return -1;
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null || !mc.isOnThread()) return -1;
            for (int i = 0; i < Show.MACES.length; i++) if (stack == Show.MACES[i]) return i;
            LivingEntity owner = holder == null ? null : holder.getEntity();
            switch (ctx) {
                case GUI -> { if (owner != null && owner != mc.player || heldByOther(mc, stack)) return -1; }
                case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> {
                    if (owner != mc.player) return -1;
                }
                default -> { return -1; }                    // on the ground, in a frame, on a shelf: not in your hands
            }
            for (var e : stack.getEnchantments().getEnchantments()) {
                if (e.matchesKey(Enchantments.DENSITY)) return DENSITY;
                if (e.matchesKey(Enchantments.BREACH)) return BREACH;
            }
        } catch (RuntimeException e) {
            fail(e);
        }
        return -1;
    }

    /** Some HUD mods draw what another player holds as an icon: that stays uncoloured as well. */
    static boolean heldByOther(MinecraftClient mc, ItemStack stack) {
        if (mc.world == null) return false;
        for (AbstractClientPlayerEntity p : mc.world.getPlayers())
            if (p != mc.player && (p.getMainHandStack() == stack || p.getOffHandStack() == stack)) return true;
        return false;
    }

    private static void fail(Throwable e) {
        broken = true;
        org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Mace Colours switched off for this session", e);
    }

    // ------------------------------------------------------------------ drawing

    /** One model: its quads as the game made them, and the same quads on our picture. */
    private record Look(BakedQuad[] from, List<BakedQuad> to, Sheet sheet) {
        boolean is(List<BakedQuad> quads) {
            if (quads.size() != from.length) return false;
            for (int i = 0; i < from.length; i++) if (quads.get(i) != from[i]) return false;
            return true;
        }
    }

    /** What the inventory's item cache tells pictures apart by. */
    private record Stamp(int slot, int kind, int version) {}

    private static final Map<BakedQuad, Look> looks = new IdentityHashMap<>();
    private static final List<Sheet> sheets = new ArrayList<>();
    private static final List<List<BakedQuad>> wanted = new ArrayList<>();

    /** Swaps the picture of the layers {@code from} to {@code to} (not included) of a mace that is about to be drawn. */
    public static void colour(ItemRenderState state, ItemRenderState.LayerRenderState[] layers, int from, int to, int kind) {
        if (broken) return;
        try {
            for (int i = from; i < to && i < layers.length; i++) {
                List<BakedQuad> quads = layers[i].getQuads();
                if (quads.isEmpty()) continue;
                Look look = looks.get(quads.get(0));
                if (look == null || !look.is(quads)) {
                    if (wanted.size() < 8) wanted.add(List.copyOf(quads));
                    continue;
                }
                Sheet sheet = look.sheet;
                if (sheet == null) continue;                 // a picture that cannot be copied: the normal mace
                sheet.used[kind] = System.nanoTime();
                if (!sheet.ready[kind]) continue;
                quads.clear();
                quads.addAll(look.to);
                layers[i].setRenderLayer(layer(sheet.ids[kind]));
                // a moving or shining icon is drawn new every frame anyway: one place for it, not one per repaint
                state.addModelKey(new Stamp(sheet.slot, kind, state.isAnimated() ? 0 : sheet.version[kind]));
            }
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** Like the item's own layer. With "Fabulous" transparency the enchantment shine only lands on the main picture. */
    public static RenderLayer layer(Identifier texture) {
        return MinecraftClient.usesImprovedTransparency() ? RenderLayers.entityTranslucent(texture) : RenderLayers.itemEntityTranslucentCull(texture);
    }

    // ------------------------------------------------------------------ the coloured pictures

    /** One sprite of the model inside our picture, with all its animation frames (Weapon Skins uses it too). */
    public static final class Part {
        public Sprite sprite;
        public int w, h, x;                                  // size, and where it sits in our picture
        public int[][] frames;                               // the pack's pixels, one entry per different frame
        int[][][] painted = new int[2][][];                  // per kind, the same frames in colour
        int[] order = {0}, times = {1};                      // the animation: which frame, for how many ticks
        boolean smooth;                                      // fades from frame to frame
        int at, ticks;

        public boolean step() {
            if (order.length < 2) return false;
            boolean next = ++ticks >= times[at];
            if (next) { at = (at + 1) % order.length; ticks = 0; }
            return next || smooth;
        }

        /** The frame that shows. */
        public int frame() { return order[at]; }

        /** The pack's own pixels of this moment, with the border round them. */
        public void write(NativeImage out) { write(out, frames); }

        private void write(NativeImage out, int[][] from) {
            int[] now = from[order[at]], next = smooth ? from[order[(at + 1) % order.length]] : now;
            float f = smooth ? ticks / (float) times[at] : 0;
            for (int y = -1; y <= h; y++) for (int px = -1; px <= w; px++) {
                int i = Math.clamp(y, 0, h - 1) * w + Math.clamp(px, 0, w - 1);
                out.setColorArgb(x + px, 1 + y, f == 0 || now[i] == next[i] ? now[i] : fade(now[i], next[i], f));
            }
        }
    }

    /** The picture(s) of one mace model in one texture per kind. */
    private static final class Sheet {
        int slot, w, h;
        final List<Part> parts = new ArrayList<>();
        MacePaint.Plan plan;
        final Identifier[] ids = new Identifier[2];
        final NativeImageBackedTexture[] textures = new NativeImageBackedTexture[2];
        final boolean[] ready = new boolean[2], behind = {true, true};
        final int[] version = new int[2], colour = {-1, -1};
        final long[] used = new long[2];
        long repainted;
    }

    private static Field animation;
    private static boolean animationKnown, warned;
    private static int versions;

    /** Once a client tick: makes the pictures that were asked for, moves animated ones on, repaints after a colour change. */
    public static void tick(MinecraftClient mc) {
        if (broken) return;
        if (mc.getOverlay() != null) { wanted.clear(); return; }                     // a resource reload is running
        if (wanted.isEmpty() && sheets.isEmpty()) return;
        try {
            dropOld(mc);
            for (List<BakedQuad> quads : wanted) build(mc, quads);
            wanted.clear();
            long now = System.nanoTime();
            float strength = (float) Math.clamp(Features.value(ID, "strength", 1), .2, 1);
            for (Sheet s : sheets) {
                boolean moved = false;
                for (Part p : s.parts) moved |= p.step();
                for (int k = 0; k < 2; k++) {
                    if (now - s.used[k] > 1_000_000_000L) { s.behind[k] = true; continue; }     // nobody looks at it
                    int rgb = (int) Math.round(Features.value(ID, KEYS[k], DEFAULTS[k])) & 0xFFFFFF;
                    int want = Math.round(strength * 100) << 24 | rgb;
                    boolean recolour = want != s.colour[k]
                            && (s.colour[k] == -1 || pixels(s) < 100_000 || now - s.repainted > 250_000_000L);
                    if (recolour) {
                        int f = 0;
                        for (Part p : s.parts) {
                            p.painted[k] = new int[p.frames.length][];
                            for (int i = 0; i < p.frames.length; i++, f++)
                                p.painted[k][i] = MacePaint.paint(p.frames[i], s.plan.metal()[f], s.plan.gain(), rgb, strength);
                        }
                        s.colour[k] = want;
                        s.repainted = now;
                    }
                    if (recolour || moved || s.behind[k]) upload(mc, s, k);
                }
            }
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    private static int pixels(Sheet s) {
        int n = 0;
        for (Part p : s.parts) n += p.w * p.h * p.frames.length;
        return n;
    }

    /** Pictures of an earlier resource pack go; all of them go once the module has been off for a while. */
    private static void dropOld(MinecraftClient mc) {
        boolean idle = !Features.on(ID);
        long now = System.nanoTime();
        for (int i = sheets.size() - 1; i >= 0; i--) {
            Sheet s = sheets.get(i);
            boolean old = idle && now - Math.max(s.used[0], s.used[1]) > 10_000_000_000L;
            for (Part p : s.parts)
                old |= !(mc.getTextureManager().getTexture(p.sprite.getAtlasId()) instanceof SpriteAtlasTexture a)
                        || a.getSprite(p.sprite.getContents().getId()) != p.sprite;
            if (!old) continue;
            sheets.remove(i);
            looks.values().removeIf(l -> l.sheet == s || l.sheet == null);
            for (int k = 0; k < 2; k++) if (s.textures[k] != null) mc.getTextureManager().destroyTexture(s.ids[k]);
        }
        if (looks.size() > 64) looks.clear();                // a mod that makes new quads all the time
    }

    private static void build(MinecraftClient mc, List<BakedQuad> quads) {
        Look known = looks.get(quads.get(0));
        if (known != null && known.is(quads)) return;
        List<Sprite> sprites = new ArrayList<>();
        for (BakedQuad q : quads) if (!sprites.contains(q.sprite())) sprites.add(q.sprite());
        Sheet sheet = null;
        for (Sheet s : sheets) if (s.parts.stream().map(p -> p.sprite).toList().equals(sprites)) sheet = s;
        if (sheet == null) {
            try {
                sheet = copy(sprites);
                sheets.add(sheet);
            } catch (ReflectiveOperationException | RuntimeException e) {
                if (!warned) org.slf4j.LoggerFactory.getLogger("krovex-client").warn("Mace Colours: this pack's mace stays as it is: {}", e.toString());
                warned = true;
            }
        }
        List<BakedQuad> to = new ArrayList<>();
        if (sheet != null) for (BakedQuad q : quads) {
            Part p = sheet.parts.get(sprites.indexOf(q.sprite()));
            to.add(new BakedQuad(q.position0(), q.position1(), q.position2(), q.position3(), move(q.packedUV0(), sheet, p), move(q.packedUV1(), sheet, p),
                    move(q.packedUV2(), sheet, p), move(q.packedUV3(), sheet, p), q.tintIndex(), q.face(), q.sprite(), q.shade(), q.lightEmission()));
        }
        looks.put(quads.get(0), new Look(quads.toArray(new BakedQuad[0]), List.copyOf(to), sheet));
    }

    /** A texture position in the game's atlas, as the same position in our picture. */
    private static long move(long uv, Sheet s, Part p) {
        float u = (Vector2f.getX(uv) - p.sprite.getMinU()) / (p.sprite.getMaxU() - p.sprite.getMinU());
        float v = (Vector2f.getY(uv) - p.sprite.getMinV()) / (p.sprite.getMaxV() - p.sprite.getMinV());
        return Vector2f.toLong((p.x + u * p.w) / s.w, (1 + v * p.h) / s.h);
    }

    /** Our own copy of the pack's pixels, side by side with a one pixel border round each. */
    private static Sheet copy(List<Sprite> sprites) throws ReflectiveOperationException {
        Sheet s = new Sheet();
        while (taken(s.slot)) s.slot++;
        List<int[]> all = new ArrayList<>();
        List<Integer> widths = new ArrayList<>();
        for (Sprite sprite : sprites) {
            Part p = part(sprite, s.w + 1);
            s.w += p.w + 2;
            s.h = Math.max(s.h, p.h + 2);
            for (int[] f : p.frames) { all.add(f); widths.add(p.w); }
            s.parts.add(p);
        }
        if (s.w > 8192 || s.h > 4096 || pixels(s) > 8_000_000) throw new IllegalStateException("picture too big");
        s.plan = MacePaint.plan(all.toArray(new int[0][]), widths.stream().mapToInt(i -> i).toArray());
        for (int k = 0; k < 2; k++) s.ids[k] = Identifier.of("krovex-client", "mace_colours/" + s.slot + "_" + KEYS[k]);
        return s;
    }

    /** The pack's picture(s) of a sprite, to be put at {@code x}. */
    public static Part part(Sprite sprite, int x) throws ReflectiveOperationException {
        Part p = new Part();
        p.sprite = sprite;
        p.w = sprite.getContents().getWidth();
        p.h = sprite.getContents().getHeight();
        p.x = x;
        frames(p, SpritePaint.original(sprite));
        return p;
    }

    private static boolean taken(int slot) {
        for (Sheet s : sheets) if (s.slot == slot) return true;
        return false;
    }

    // found by type, like SpritePaint: the names differ between the development and the real game
    private static void frames(Part p, NativeImage strip) throws ReflectiveOperationException {
        Object anim = null;
        if (!animationKnown) {
            for (Field f : SpriteContents.class.getDeclaredFields())
                if (!Modifier.isStatic(f.getModifiers()) && f.getType().getName().startsWith(SpriteContents.class.getName() + "$")) { f.setAccessible(true); animation = f; }
            animationKnown = true;
        }
        if (animation != null) anim = animation.get(p.sprite.getContents());
        int columns = Math.max(1, strip.getWidth() / p.w);
        List<Integer> index = new ArrayList<>(List.of(0));
        if (anim != null) {
            for (Field f : anim.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                if (f.getType() == boolean.class) p.smooth = f.getBoolean(anim);
                if (f.getType() != List.class) continue;
                List<?> list = (List<?>) f.get(anim);
                p.order = new int[list.size()];
                p.times = new int[list.size()];
                index.clear();
                for (int i = 0; i < p.order.length; i++) {
                    Object frame = list.get(i);
                    int[] v = new int[2];                                                // (index, time)
                    int c = 0;
                    for (Field n : frame.getClass().getDeclaredFields()) {
                        if (Modifier.isStatic(n.getModifiers()) || n.getType() != int.class || c == 2) continue;
                        n.setAccessible(true);
                        v[c++] = n.getInt(frame);
                    }
                    if (!index.contains(v[0])) index.add(v[0]);
                    p.order[i] = index.indexOf(v[0]);
                    p.times[i] = Math.max(1, v[1]);
                }
            }
        }
        p.frames = new int[index.size()][p.w * p.h];
        for (int i = 0; i < p.frames.length; i++) {
            int ox = index.get(i) % columns * p.w, oy = index.get(i) / columns * p.h;
            for (int y = 0; y < p.h; y++) for (int x = 0; x < p.w; x++) p.frames[i][y * p.w + x] = strip.getColorArgb(ox + x, oy + y);
        }
    }

    private static void upload(MinecraftClient mc, Sheet s, int k) {
        if (s.textures[k] == null) {
            s.textures[k] = new NativeImageBackedTexture(() -> "Krovex mace " + KEYS[k], s.w, s.h, true);
            mc.getTextureManager().registerTexture(s.ids[k], s.textures[k]);
        }
        NativeImage out = s.textures[k].getImage();
        for (Part p : s.parts) p.write(out, p.painted[k]);
        s.textures[k].upload();
        s.ready[k] = true;
        s.behind[k] = false;
        s.version[k] = ++versions;                           // never used twice, or the item cache shows an old colour
    }

    private static int fade(int a, int b, float f) {
        int out = a & 0xFF000000;                            // like the game: only the colour fades
        for (int sh = 16; sh >= 0; sh -= 8) out |= Math.round((a >> sh & 255) + ((b >> sh & 255) - (a >> sh & 255)) * f) << sh;
        return out;
    }

    // ------------------------------------------------------------------ settings preview

    /** Both maces of the pack you use, in their colours (also while the module is off). */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        GameView.fill(x, y, w, h, 1.2f);
        Kx.rect(x, y, w, h, 14, 0x66101018);
        float gap = w * .06f, size = Math.min((w - gap * 3) / 2, h * .6f), left = x + (w - size * 2 - gap) / 2, top = y + Math.max(32, (h - size) / 2 - 8);
        previewing = true;
        try {
            for (int k = 0; k < 2; k++) {
                float ix = left + k * (size + gap);
                Kx.rect(ix, top, size, size, 12, 0x99101018);
                Kx.outline(ix, top, size, size, 12, 1, 0x40FFFFFF);
                var m = PreviewKit.at(ix + size * .1f, top + size * .1f, Kx.px(size * .8f) / 16f);
                Kx.c.drawItem(Show.MACES[k], 0, 0);
                m.popMatrix();
                String name = k == DENSITY ? "Density" : "Breach";
                Kx.text(name, ix + (size - Kx.textW(name, 12, 700)) / 2, top + size + 7, 12, 700, 0xFFFFFFFF);
            }
        } finally {
            previewing = false;
        }
        PreviewKit.note(s.enabled() ? "Your own maces" : "Module is off: normal maces", x, y);
    }
}
