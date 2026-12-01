package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.stat.StatHandler;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Krovex Statistics (design/new-screens/Statistics.dc.html), painted over vanilla's StatsScreen: vanilla still requests
 * the stats from the server and keeps its Done button (pressed from here). The numbers are read from the player's own
 * StatHandler, the same data vanilla lists: General (every custom stat), Blocks (mined), Items (crafted / used / picked
 * up / dropped / broken), Mobs (killed / killed by).
 */
public final class KxStatsSkin {
    private KxStatsSkin() {}

    public static boolean handles(Screen s) { return s != null && s.getClass() == net.minecraft.client.gui.screen.StatsScreen.class; }

    private record Row(String name, String value, ItemStack icon) {}
    private static final String[] TABS = {"General", "Blocks", "Items", "Mobs"};
    private static final Map<Screen, int[]> TAB = new WeakHashMap<>();
    private static List<Row> cache = List.of();
    private static int cacheTab = -1;
    private static long cacheAt;

    public static void draw(Screen s, float age) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Kx.rect(0, 0, Kx.W, Kx.H, 0, 0xFF12072B);
        Kx.blob(Kx.W / 2, Kx.H / 2 - 40, 420, 90, 0x59E879F9);
        int[] tab = TAB.computeIfAbsent(s, k -> new int[] {0});
        float pw = 760, ph = Math.min(732, Kx.H - 100), pad = 26, px = (Kx.W - pw) / 2, py = Math.max(40, (Kx.H - ph) / 2);
        Kx.enter(age, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        float x = px + pad, y = py + pad, w = pw - 2 * pad;
        KxHost.title(s.getTitle().getString(), "Your numbers in this world", x, y);
        ClickableWidget done = KxHost.find(s, "gui.done");
        if (KxHost.btn("stats-done", "Done", x + w - 140, y + 4, 140, 46, true, true)) {
            if (done != null) KxHost.press(done); else KxHost.later(s::close);
        }
        y += 54 + 14;
        float tx = x;
        for (int i = 0; i < TABS.length; i++) {
            float tw = Kx.textW(TABS[i], 13, 700) + 36;
            boolean on = tab[0] == i, over = Kx.hover("stats-tab-" + i, tx, y, tw, 36);
            Kx.box(tx, y, tw, 36, 8, on ? Kx.grad(145, 0xFFA78BFA, 0xFF7C3AED) : Kx.solid(over ? 0xD82A1560 : 0xB81A0B3D), 1, 0x33FFFFFF);
            Kx.textC(TABS[i], tx + tw / 2, y + 10, 13, 700, 0xFFFFFFFF, Kx.Font.BODY);
            if (Kx.area("stats-tab-" + i, tx, y, tw, 36)) { tab[0] = i; Kx.scrollTo("stats-list", 0); }
            tx += tw + 8;
        }
        y += 36 + 14;
        List<Row> rows = rows(mc, tab[0]);
        float listH = py + ph - pad - y, rowH = 44, gap = 8;
        if (rows.isEmpty()) Kx.textC(mc.player == null ? "No statistics" : "Nothing here yet", x + w / 2, y + 30, 14, 600, 0xFFD6CCF7, Kx.Font.BODY);
        float off = Kx.beginScroll("stats-list", x, y, w, listH, rows.size() * (rowH + gap));
        for (int i = 0; i < rows.size(); i++) {
            float ry = y + i * (rowH + gap) - off;
            if (ry + rowH < y || ry > y + listH) continue;
            Row r = rows.get(i);
            if (i % 2 == 0) Kx.rect(x, ry, w - 10, rowH, 12, 0x12FFFFFF);
            float nx = x + 16;
            if (r.icon() != null && !r.icon().isEmpty()) {
                var m = Kx.c.getMatrices();
                m.pushMatrix();
                m.translate(Kx.px(x + 12), Kx.px(ry + 10));
                m.scale(Kx.px(24) / 16f, Kx.px(24) / 16f);
                Kx.c.drawItem(r.icon(), 0, 0);
                m.popMatrix();
                nx = x + 12 + 24 + 12;
            }
            float vw = Kx.textW(r.value(), 14, 800);
            Kx.textFit(r.name(), nx, ry + 13, w - 10 - (nx - x) - vw - 32, 14, 700, 0xFFFFFFFF, false);
            Kx.text(r.value(), x + w - 10 - 16 - vw, ry + 13, 14, 800, 0xFFE9D5FF);
        }
        Kx.endScroll();
        Kx.endEnter();
    }

    /** The rows of a tab, rebuilt at most once a second (stats arrive from the server). */
    private static List<Row> rows(MinecraftClient mc, int tab) {
        long now = System.nanoTime();
        if (tab == cacheTab && now - cacheAt < 1_000_000_000L) return cache;
        cacheTab = tab;
        cacheAt = now;
        List<Row> out = new ArrayList<>();
        if (mc.player == null) return cache = out;
        StatHandler h = mc.player.getStatHandler();
        switch (tab) {
            case 0 -> {
                for (var id : Registries.CUSTOM_STAT) {
                    var stat = Stats.CUSTOM.getOrCreateStat(id);
                    String name = Text.translatable("stat." + id.toString().replace(':', '.')).getString();
                    out.add(new Row(name, stat.format(h.getStat(stat)), null));
                }
            }
            case 1 -> {
                for (Block b : Registries.BLOCK) {
                    int mined = h.getStat(Stats.MINED.getOrCreateStat(b));
                    if (mined > 0) out.add(new Row(b.getName().getString(), "Mined " + fmt(mined), new ItemStack(b.asItem())));
                }
            }
            case 2 -> {
                for (Item it : Registries.ITEM) {
                    int crafted = h.getStat(Stats.CRAFTED.getOrCreateStat(it)), used = h.getStat(Stats.USED.getOrCreateStat(it)),
                            picked = h.getStat(Stats.PICKED_UP.getOrCreateStat(it)), dropped = h.getStat(Stats.DROPPED.getOrCreateStat(it)),
                            broken = h.getStat(Stats.BROKEN.getOrCreateStat(it));
                    if (crafted + used + picked + dropped + broken == 0) continue;
                    List<String> parts = new ArrayList<>();
                    if (crafted > 0) parts.add("Crafted " + fmt(crafted));
                    if (used > 0) parts.add("Used " + fmt(used));
                    if (picked > 0) parts.add("Picked up " + fmt(picked));
                    if (dropped > 0) parts.add("Dropped " + fmt(dropped));
                    if (broken > 0) parts.add("Broken " + fmt(broken));
                    out.add(new Row(it.getName().getString(), String.join(" · ", parts), new ItemStack(it)));
                }
            }
            default -> {
                for (EntityType<?> e : Registries.ENTITY_TYPE) {
                    int killed = h.getStat(Stats.KILLED.getOrCreateStat(e)), by = h.getStat(Stats.KILLED_BY.getOrCreateStat(e));
                    if (killed + by == 0) continue;
                    String v = (killed > 0 ? "Killed " + fmt(killed) : "") + (killed > 0 && by > 0 ? " · " : "") + (by > 0 ? "Killed you " + fmt(by) : "");
                    ItemStack egg = new ItemStack(net.minecraft.item.SpawnEggItem.forEntity(e) != null ? net.minecraft.item.SpawnEggItem.forEntity(e) : net.minecraft.item.Items.AIR);
                    out.add(new Row(e.getName().getString(), v, egg));
                }
            }
        }
        return cache = out;
    }

    private static String fmt(int n) { return String.format(java.util.Locale.ROOT, "%,d", n); }
}
