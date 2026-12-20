package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.config.ConfigFiles;
import com.krovex.client.gui.deck.DeckLine;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.HudScenes;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.mixin.CreativeSearchAccess;
import com.krovex.client.mixin.HandledScreenAccess;
import com.krovex.client.modules.ModuleState;
import com.krovex.theme.json.Json;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.EnchantmentLevelEntry;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.Potions;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Rarity;
import net.minecraft.util.WorldSavePath;
import org.joml.Vector2f;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * Inventory Tools: a search box, locked slots, labels on items, hotbar key names and a dot on new items. Everything is
 * drawing, except locks, which only ever STOP a click or drop of yours; nothing here clicks or sends anything.
 */
public final class InventoryTools {
    private InventoryTools() {}

    public static final String ID = "inventory-tools";

    /** The line under the module's preview. */
    public static final String NOTE = "Ctrl+F searches. Point at a slot and press L to lock it.";

    private static final String[] PLACE = {"Above", "Below"};
    private static final String[] DURABILITY = {"Off", "Percent", "Uses left"};
    private static final String[] SIZE = {"Small", "Large"};
    private static final String[] KEYS = {"Off", "On the HUD", "In the inventory", "Both"};

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        l.add(new ModuleSpecs.Flag("Search box", "search", true));
        l.add(new ModuleSpecs.Choice("Search box place", "place", PLACE));
        l.add(new ModuleSpecs.Flag("Keep the search", "keep", false));
        l.add(new ModuleSpecs.Flag("Lock slots", "locks", true));
        l.add(new ModuleSpecs.Flag("Also block moving", "lockmove", false));
        l.add(new ModuleSpecs.Flag("Labels on enchanted books", "books", true));
        l.add(new ModuleSpecs.Flag("Labels on potions", "potions", true));
        l.add(new ModuleSpecs.Flag("Fill bar on shulker boxes", "fill", true));
        l.add(new ModuleSpecs.Choice("Durability number", "durability", DURABILITY));
        l.add(new ModuleSpecs.Flag("Rarity colours behind items", "rarity", false));
        l.add(new ModuleSpecs.Choice("Label size", "labelsize", SIZE));
        l.add(new ModuleSpecs.Choice("Hotbar key names", "keynames", KEYS));
        l.add(new ModuleSpecs.Flag("Dot on new items", "newdot", false));
        l.add(new ModuleSpecs.Buttons(new String[] {"Unlock all slots here"}, new Runnable[] {InventoryTools::unlockAll}));
    }

    private static KeyBinding lockKey;

    private static boolean flag(String key, boolean def) { return Features.flag(ID, key, def); }
    private static int pick(String key) { return (int) Math.round(Features.value(ID, key, 0)); }

    /** Once at start (after the keys of the modules). */
    public static void register() {
        lockKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.krovex-client.lock-slot", InputUtil.Type.KEYSYM,
                InputUtil.GLFW_KEY_L, KrovexClientMod.KROVEX_MENU_KEY.getCategory()));
        com.krovex.client.gui.deck.DeckPalette.register();
        loadLocks();
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof HandledScreen<?>)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> !clicked(s, click.x(), click.y(), click.button()));
            // the release belongs to the press we took: the game would throw the item on the cursor
            ScreenMouseEvents.allowMouseRelease(screen).register((s, click) -> {
                boolean ours = tookPress;
                tookPress = false;
                return !ours;
            });
        });
    }

    /** Every client tick, also in menus. */
    public static void tick(MinecraftClient client) {
        if (client.currentScreen != lastScreen) {
            lastScreen = client.currentScreen;
            focused = tookPress = false;
            if (!(lastScreen instanceof HandledScreen<?>)) { box = null; boxOn = null; cursorFrom = -1; }
            if (!LINE.text().isEmpty() && !flag("keep", false)) LINE.set("");
        }
        if (client.player == null || client.world == null) {
            lockWorld = null;
            seenWorld = null;
            mask = 0;
            before = null;
            fresh = 0;
            wasInside = false;
            return;
        }
        if (lockWorld == null) {
            lockWorld = worldKey(client);
            mask = LOCKS.getOrDefault(lockWorld, 0L);
        }
        if (seenWorld != client.world) {                     // another dimension or server: nothing there counts as new
            seenWorld = client.world;
            before = null;
        }
        boolean inside = lastScreen instanceof HandledScreen<?>;
        if (inside != wasInside) {
            wasInside = inside;
            boolean dots = Features.on(ID) && flag("newdot", false);
            if (inside) fresh = dots && before != null ? findNew(client.player.getInventory()) : 0;
            else before = dots ? count(client.player.getInventory()) : null;
        }
    }

    private static Screen lastScreen;

    // ------------------------------------------------------------------------------------------------ search

    private static final DeckLine LINE = new DeckLine(40);
    private static final String HINT = "Search  Ctrl+F";
    private static boolean focused, tookPress;
    /** The search box in GUI units {x, y, w, h} and the screen it was drawn on; null = not on screen. */
    private static float[] box;
    private static Screen boxOn;
    private static int found;

    private static boolean searchable(Screen screen) {
        if (!(screen instanceof HandledScreen<?>) || !Features.on(ID) || !flag("search", true)) return false;
        if (screen instanceof CreativeInventoryScreen) {
            var own = ((CreativeSearchAccess) screen).krovex$searchBox();
            return own == null || !own.isVisible();
        }
        return true;
    }

    private static boolean typing(MinecraftClient mc) {
        if (!focused) return false;
        if (box != null && boxOn == mc.currentScreen && searchable(mc.currentScreen)) return true;
        focused = false;
        return false;
    }

    /** From Keyboard.onKey, before the screen. True = the key was typing in the search box. */
    public static boolean searchKey(MinecraftClient mc, int action, KeyInput input) {
        if (!focused || !typing(mc)) return false;
        int key = input.key();
        if (key >= 290 && key <= 314) return false;          // F1 to F25: screenshots, fullscreen
        if (action == 0) return false;                       // releases always go through, so no key stays held
        if (key == 256) {
            if (LINE.text().isEmpty()) focused = false;
            else LINE.set("");
        } else if (input.isEnter() || input.isTab()) focused = false;
        else LINE.key(input);
        return true;
    }

    /** From Keyboard.onChar, before the screen. */
    public static boolean searchChar(MinecraftClient mc, CharInput input) {
        if (!focused || !typing(mc)) return false;
        if (input.isValidChar()) LINE.type(input.asString());
        return true;
    }

    /** From HandledScreen.keyPressed, so never while a text box of that screen is being typed in. */
    public static boolean screenKey(HandledScreen<?> screen, KeyInput input) {
        if (!Features.on(ID)) return false;
        if (input.key() == InputUtil.GLFW_KEY_F && input.hasCtrl() && box != null && boxOn == screen && searchable(screen)) {
            focused = true;
            return true;
        }
        if (lockKey == null || !lockKey.matchesKey(input) || input.hasCtrl() || !flag("locks", true)) return false;
        int i = playerIndex(screen, ((HandledScreenAccess) screen).krovex$focusedSlot());
        if (i < 0) return false;
        mask ^= 1L << i;
        saveLocks();
        Kx.blip();
        return true;
    }

    private static boolean clicked(Screen screen, double x, double y, int button) {
        tookPress = false;
        if (box == null || boxOn != screen) return false;
        boolean in = x >= box[0] && y >= box[1] && x < box[0] + box[2] && y < box[1] + box[3];
        focused = in;
        if (!in) return false;
        if (button == 1) LINE.set("");
        tookPress = true;
        return true;
    }

    /** Where the search box goes: {x, y, w, h} for a panel at (left, top) of bw x bh, in a screen of this height. */
    private static float[] searchPlace(int left, int top, int bw, int bh, int tabs, int screenHeight) {
        var win = MinecraftClient.getInstance().getWindow();
        float gs = Math.max(1, win.getScaleFactor());
        float h = Math.max(14, Math.round(26 * Math.min(win.getFramebufferWidth() / 1280f, win.getFramebufferHeight() / 800f) / gs));
        float w = Math.min(bw, Math.max(110, h * 6.6f));
        float above = top - tabs - 3 - h, below = top + bh + tabs + 3;
        boolean fitsAbove = above >= 1, fitsBelow = below + h <= screenHeight - 1, wantBelow = pick("place") == 1;
        float x = left + bw - w, y;
        if (fitsBelow && (wantBelow || !fitsAbove)) y = below;
        else if (fitsAbove) y = above;
        else {                                                                  // a tall chest: in its title row
            h = 13;
            w = Math.min(w, bw * .5f);
            x = left + bw - w - 4;
            y = top + 3;
        }
        return new float[] {x, y, w, h};
    }

    /** The search box, in the screen's own coordinates. */
    public static void drawSearch(HandledScreen<?> screen, DrawContext c, int mouseX, int mouseY) {
        if (!searchable(screen)) { box = null; return; }
        float gs = Math.max(1, MinecraftClient.getInstance().getWindow().getScaleFactor());
        var at = (HandledScreenAccess) screen;
        float[] r = searchPlace(at.krovex$x(), at.krovex$y(), at.krovex$backgroundWidth(), at.krovex$backgroundHeight(),
                screen instanceof CreativeInventoryScreen ? 29 : 0, screen.height);       // its tabs stick out above and below
        float x = r[0], y = r[1], w = r[2], h = r[3];
        if (box == null) box = new float[4];
        box[0] = x; box[1] = y; box[2] = w; box[3] = h;
        boxOn = screen;
        boolean over = mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
        LINE.field(c, x * gs, y * gs, w * gs, h * gs, focused, over, HINT, LINE.text().isBlank() ? "" : Integer.toString(found));
    }

    /** What is searched in one item, and its label; built again now and then, because an item can change in place. */
    private static final class Info {
        long labelAt, textAt;
        String text = "", top = "", low = "";
        int colour;
        float fill = -1;
    }

    private static final Map<ItemStack, Info> INFO = new WeakHashMap<>();

    private static Info info(ItemStack stack) { return INFO.computeIfAbsent(stack, s -> new Info()); }

    private static String askedQuery = "";
    private static String[] words = {};

    private static void query(String q) {
        if (q.equals(askedQuery)) return;
        askedQuery = q;
        String t = q.trim().toLowerCase(Locale.ROOT);
        words = t.isEmpty() ? new String[0] : t.split("\\s+");
    }

    private static boolean matches(ItemStack stack) {
        Info in = info(stack);
        long now = System.currentTimeMillis();
        if (now - in.textAt > 1000) {
            in.textAt = now;
            StringBuilder b = new StringBuilder();
            describe(stack, b, 0);
            in.text = b.toString().toLowerCase(Locale.ROOT);
        }
        for (String w : words) if (!in.text.contains(w)) return false;
        return true;
    }

    private static void describe(ItemStack stack, StringBuilder b, int depth) {
        if (stack.isEmpty() || b.length() > 8000) return;
        b.append(stack.getName().getString()).append('\n').append(stack.getItem().getName().getString()).append('\n');
        var lore = stack.get(DataComponentTypes.LORE);
        if (lore != null) for (Text line : lore.lines()) b.append(line.getString()).append('\n');
        enchants(stack.get(DataComponentTypes.ENCHANTMENTS), b);
        enchants(stack.get(DataComponentTypes.STORED_ENCHANTMENTS), b);
        PotionContentsComponent potion = stack.get(DataComponentTypes.POTION_CONTENTS);
        if (potion != null) for (StatusEffectInstance e : potion.getEffects())
            b.append(e.getEffectType().value().getName().getString()).append(' ').append(e.getAmplifier() + 1).append('\n');
        if (depth >= 2) return;
        ContainerComponent inside = stack.get(DataComponentTypes.CONTAINER);
        if (inside != null) for (ItemStack s : inside.iterateNonEmpty()) describe(s, b, depth + 1);
        var bundle = stack.get(DataComponentTypes.BUNDLE_CONTENTS);
        if (bundle != null) for (ItemStack s : bundle.iterate()) describe(s, b, depth + 1);
    }

    /** "Sharpness V" and "Sharpness 5": people type either. */
    private static void enchants(ItemEnchantmentsComponent list, StringBuilder b) {
        if (list == null || list.isEmpty()) return;
        for (var e : list.getEnchantmentEntries())
            b.append(Enchantment.getName(e.getKey(), e.getIntValue()).getString()).append('\n')
             .append(e.getKey().value().description().getString()).append(' ').append(e.getIntValue()).append('\n');
    }

    // ------------------------------------------------------------------------------------------------ locked slots

    private static final Map<String, Long> LOCKS = new TreeMap<>();
    private static String lockWorld;
    private static Object seenWorld;
    /** Bit i = slot i of the player's inventory (0-8 hotbar, 9-35 main, 36-39 armour, 40 off hand). */
    private static long mask;
    /** The locked slot the stack on the cursor came from, or -1. */
    private static int cursorFrom = -1;
    private static int shakeSlot = -1;
    private static long shakeAt;

    private static Path file() { return KrovexConfigPaths.configDir().resolve("slot-locks.json"); }

    private static void loadLocks() {
        Path file = file();
        if (!Files.isRegularFile(file)) return;
        try {
            for (var e : Json.parseObject(ConfigFiles.readText(file)).entrySet())
                if (e.getValue() instanceof List<?> l) {
                    long m = 0;
                    for (Object o : l) if (o instanceof Number n && n.intValue() >= 0 && n.intValue() <= 40) m |= 1L << n.intValue();
                    if (m != 0) LOCKS.put(e.getKey(), m);
                }
        } catch (IOException | RuntimeException e) {
            ConfigFiles.keepBroken(file, e);
        }
    }

    private static void saveLocks() {
        if (lockWorld == null) return;
        if (mask == 0) LOCKS.remove(lockWorld); else LOCKS.put(lockWorld, mask);
        Map<String, Object> out = new LinkedHashMap<>();
        LOCKS.forEach((k, m) -> {
            List<Object> l = new ArrayList<>();
            for (int i = 0; i <= 40; i++) if ((m >> i & 1) != 0) l.add(i);
            out.put(k, l);
        });
        String text = Json.write(out, true);
        Path file = file();
        saving = saving.handleAsync((a, b) -> { ConfigFiles.save(file, text); return null; });   // one after another, off this thread
    }

    private static CompletableFuture<Void> saving = CompletableFuture.completedFuture(null);

    private static void unlockAll() {
        if (lockWorld == null) { Kx.toast("Join a world first."); return; }
        mask = 0;
        saveLocks();
        Kx.toast("All slots unlocked in this world");
    }

    private static String worldKey(MinecraftClient mc) {
        if (mc.isIntegratedServerRunning() && mc.getServer() != null) {
            // the folder: two worlds can have the same name
            return "sp:" + mc.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().getFileName();
        }
        var entry = mc.getCurrentServerEntry();
        return entry == null ? "mp:unknown" : "mp:" + entry.address.toLowerCase(Locale.ROOT);
    }

    private static boolean locking() { return mask != 0 && Features.on(ID) && flag("locks", true); }
    private static boolean locked(int i) { return i >= 0 && i <= 40 && (mask >> i & 1) != 0; }

    /** The player inventory index behind a slot, or -1 for a slot of the chest, the crafting grid and so on. */
    private static int playerIndex(Screen screen, Slot slot) {
        if (slot == null || !(slot.inventory instanceof PlayerInventory)) return -1;
        int i = slot.getIndex();
        if (screen instanceof CreativeInventoryScreen c && c.isInventoryTabSelected()) {
            // this tab wraps the survival inventory's slots and numbers them by their place in that screen
            var player = MinecraftClient.getInstance().player;
            if (player == null || i < 0 || i >= player.playerScreenHandler.slots.size()) return -1;
            Slot real = player.playerScreenHandler.slots.get(i);
            if (!(real.inventory instanceof PlayerInventory)) return -1;
            i = real.getIndex();
        }
        return i >= 0 && i <= 40 ? i : -1;
    }

    /** From ClientPlayerInteractionManager.clickSlot. True = don't. */
    public static boolean blocksClick(int syncId, int slotId, int button, SlotActionType type, PlayerEntity player) {
        if (!locking() || player == null) return false;
        var handler = player.currentScreenHandler;
        if (handler == null || handler.syncId != syncId) return false;
        Slot slot = slotId >= 0 && slotId < handler.slots.size() ? handler.slots.get(slotId) : null;
        return blocked(null, slot, slotId, button, type, player, handler.getCursorStack(), handler.slots);
    }

    /** From CreativeInventoryScreen.onMouseClick. */
    public static boolean blocksCreativeClick(CreativeInventoryScreen screen, Slot slot, int slotId, int button, SlotActionType type) {
        PlayerEntity player = MinecraftClient.getInstance().player;
        if (!locking() || player == null) return false;
        var handler = screen.getScreenHandler();
        return blocked(screen, slot, slot == null ? slotId : slot.id, button, type, player, handler.getCursorStack(), handler.slots);
    }

    private static boolean blocked(Screen screen, Slot slot, int slotId, int button, SlotActionType type, PlayerEntity player,
                                   ItemStack cursor, List<Slot> slots) {
        if (cursor.isEmpty()) cursorFrom = -1;
        int i = playerIndex(screen, slot);
        boolean full = slot != null && slot.hasStack(), mine = full && locked(i);
        if (type == SlotActionType.THROW && mine) return deny(i);
        if (slotId == -999 && (type == SlotActionType.THROW || type == SlotActionType.PICKUP) && !cursor.isEmpty() && locked(cursorFrom))
            return deny(cursorFrom);
        boolean same = full && !cursor.isEmpty() && ItemStack.areItemsAndComponentsEqual(cursor, slot.getStack());
        if (flag("lockmove", false)) {
            switch (type) {
                case QUICK_MOVE -> { if (mine) return deny(i); }
                case PICKUP -> { if (mine && !same) return deny(i); }      // adding to the stack is fine
                case SWAP -> {
                    if (mine) return deny(i);
                    if (locked(button) && !player.getInventory().getStack(button).isEmpty()) return deny(button);
                }
                case PICKUP_ALL -> {                                        // a double click gathers the item from every slot
                    if (!cursor.isEmpty()) for (Slot s : slots) {
                        int at = playerIndex(screen, s);
                        if (locked(at) && ItemStack.areItemsAndComponentsEqual(cursor, s.getStack())) return deny(at);
                    }
                }
                default -> { }
            }
        }
        if (type == SlotActionType.PICKUP && full && !same) cursorFrom = mine ? i : -1;
        return false;
    }

    /** From ClientPlayerEntity.dropSelectedItem (the drop key in the world). */
    public static boolean blocksDrop(PlayerEntity player) {
        if (!locking()) return false;
        int i = player.getInventory().getSelectedSlot();
        if (!locked(i) || player.getInventory().getStack(i).isEmpty()) return false;
        MinecraftClient.getInstance().inGameHud.setOverlayMessage(Text.literal("This slot is locked"), false);
        return deny(i);
    }

    private static boolean deny(int i) {
        shakeSlot = i;
        shakeAt = System.currentTimeMillis();
        return true;
    }

    // ------------------------------------------------------------------------------------------------ new items

    private static boolean wasInside;
    private static Map<Item, Integer> before;
    private static long fresh;

    private static Map<Item, Integer> count(PlayerInventory inv) {
        Map<Item, Integer> m = new HashMap<>();
        for (int i = 0; i <= 40 && i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty()) m.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        return m;
    }

    /** Slots with an item you have more of than when the inventory was last closed (so moving things is not "new"). */
    private static long findNew(PlayerInventory inv) {
        Map<Item, Integer> now = count(inv);
        long m = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && now.get(s.getItem()) > before.getOrDefault(s.getItem(), 0)) m |= 1L << i;
        }
        return m;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** Under the items, in container coordinates. */
    public static void underSlots(HandledScreen<?> screen, DrawContext c) {
        if (!Features.on(ID) || !flag("rarity", false)) return;
        for (Slot s : screen.getScreenHandler().slots) if (s.isEnabled() && s.hasStack()) rarity(c, s.getStack(), s.x, s.y);
    }

    private static void rarity(DrawContext c, ItemStack stack, int x, int y) {
        Rarity r = stack.getRarity();
        Integer rgb = r == Rarity.COMMON ? null : r.getFormatting().getColorValue();
        if (rgb != null) c.fill(x, y, x + 16, y + 16, 0x66000000 | rgb);
    }

    /** Over the items, in container coordinates. */
    public static void overSlots(HandledScreen<?> screen, DrawContext c) {
        if (!Features.on(ID)) return;
        query(searchable(screen) ? LINE.text() : "");
        boolean searching = words.length > 0, locks = mask != 0 && flag("locks", true), keys = pick("keynames") >= 2;
        if (fresh != 0) {
            int i = playerIndex(screen, ((HandledScreenAccess) screen).krovex$focusedSlot());
            if (i >= 0) fresh &= ~(1L << i);
        }
        int n = 0;
        for (Slot s : screen.getScreenHandler().slots) {
            if (!s.isEnabled()) continue;
            ItemStack stack = s.getStack();
            int i = locks || keys || fresh != 0 ? playerIndex(screen, s) : -1;
            boolean hit = searching && !stack.isEmpty() && matches(stack);
            if (hit) n++;
            slot(c, stack, s.x, s.y, i, searching, hit, locks && locked(i), keys, i >= 0 && (fresh >> i & 1) != 0);
        }
        found = n;
    }

    private static void slot(DrawContext c, ItemStack stack, int x, int y, int i, boolean searching, boolean hit, boolean lock, boolean keys, boolean dot) {
        if (!stack.isEmpty()) labels(c, stack, x, y);
        if (keys && i >= 0 && i < 9) small(c, keyName(i), x, y, 0xFFFFFFFF, false);
        if (dot) {
            c.fill(x + 12, y, x + 16, y + 4, 0xFF000000);
            c.fill(x + 13, y + 1, x + 15, y + 3, 0xFF000000 | Features.accent());
        }
        if (searching && !stack.isEmpty()) {
            if (hit) {
                int a = 0xFF000000 | Features.accent();
                c.fill(x, y, x + 16, y + 1, a);
                c.fill(x, y + 15, x + 16, y + 16, a);
                c.fill(x, y + 1, x + 1, y + 15, a);
                c.fill(x + 15, y + 1, x + 16, y + 15, a);
            } else c.fill(x, y, x + 16, y + 16, 0xB8101014);
        }
        if (lock) lock(c, x, y, i);
    }

    /** GUI units per label pixel: whole screen pixels, so the small text stays sharp. */
    private static float labelScale() {
        if (previewPx > 0) return Math.max(1, Math.round(realLabelScale() * previewPx)) / previewPx;
        return realLabelScale();
    }

    /** Screen pixels per GUI unit while the preview is drawn, else 0. */
    private static float previewPx;

    private static float realLabelScale() {
        int gs = Math.max(1, MinecraftClient.getInstance().getWindow().getScaleFactor());
        int px = Math.max(1, Math.round(gs * .55f)) + (pick("labelsize") == 1 ? 1 : 0);
        return (float) Math.min(px, gs) / gs;
    }

    /** A small text in the top (or bottom) left corner of a slot. */
    private static void small(DrawContext c, String s, int x, int y, int argb, boolean bottom) {
        if (s.isEmpty()) return;
        var font = MinecraftClient.getInstance().textRenderer;
        float k = labelScale();
        if (font.getWidth(s) * k > 17) s = font.trimToWidth(s, (int) (17 / k));
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x, bottom ? y + 16 - 8 * k : y);
        m.scale(k, k);
        c.drawText(font, s, 0, 0, argb, true);
        m.popMatrix();
    }

    private static final String[] LOCK = {" ### ", "#   #", "#   #", "#####", "##.##", "#####"};

    private static void lock(DrawContext c, int x, int y, int i) {
        long t = System.currentTimeMillis() - shakeAt;
        boolean shaking = i == shakeSlot && t >= 0 && t < 380;
        float k = labelScale(), dx = shaking ? (float) Math.sin(t / 22.0) * 2f * (1 - t / 380f) : 0;
        if (shaking) c.fill(x, y, x + 16, y + 16, (int) (0x70 * (1 - t / 380f)) << 24 | 0xFF4040);
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x + 16 - 6 * k + dx, y);
        m.scale(k, k);
        c.fill(-1, 0, 6, 7, 0x99000000);
        int on = shaking ? 0xFFFF6B6B : 0xFFFFD36B;
        for (int row = 0; row < LOCK.length; row++) for (int a = 0; a < 5; ) {
            char p = LOCK[row].charAt(a);
            int b = a;
            while (b < 5 && LOCK[row].charAt(b) == p) b++;
            if (p != ' ') c.fill(a, row, b, row + 1, p == '#' ? on : 0xFF3A2A00);
            a = b;
        }
        m.popMatrix();
    }

    private static void labels(DrawContext c, ItemStack stack, int x, int y) {
        Info in = info(stack);
        long now = System.currentTimeMillis();
        if (now - in.labelAt > 500) {
            in.labelAt = now;
            label(stack, in);
        }
        small(c, in.top, x, y, in.colour, false);
        small(c, in.low, x, y, in.colour, true);
        if (in.fill >= 0) {
            c.fill(x + 1, y + 13, x + 15, y + 15, 0xFF000000);
            c.fill(x + 1, y + 13, x + 1 + Math.max(1, Math.round(14 * in.fill)), y + 14, in.fill >= .999f ? 0xFFFF6B6B : 0xFF6BD0FF);
        }
    }

    private static void label(ItemStack stack, Info in) {
        in.top = in.low = "";
        in.fill = -1;
        in.colour = 0xFFFFFFFF;
        ItemEnchantmentsComponent book = flag("books", true) ? stack.get(DataComponentTypes.STORED_ENCHANTMENTS) : null;
        if (book != null && !book.isEmpty()) {
            var e = book.getEnchantmentEntries().iterator().next();
            in.top = shortEnchant(e.getKey());
            in.low = (e.getKey().value().getMaxLevel() > 1 || e.getIntValue() > 1 ? Integer.toString(e.getIntValue()) : "")
                    + (book.getSize() > 1 ? " +" + (book.getSize() - 1) : "");
            in.colour = 0xFFFFE08A;
            return;
        }
        PotionContentsComponent potion = flag("potions", true) ? stack.get(DataComponentTypes.POTION_CONTENTS) : null;
        if (potion != null) {
            var it = potion.getEffects().iterator();
            if (it.hasNext()) {
                StatusEffectInstance e = it.next();
                in.top = shortEffect(e);
                in.low = e.getAmplifier() > 0 ? Integer.toString(e.getAmplifier() + 1) : "";
                in.colour = 0xFFBFE6FF;
                return;
            }
        }
        ContainerComponent inside = flag("fill", true) ? stack.get(DataComponentTypes.CONTAINER) : null;
        if (inside != null) {
            float sum = 0;
            for (ItemStack s : inside.iterateNonEmpty()) sum += Math.min(1f, s.getCount() / (float) Math.max(1, s.getMaxCount()));
            if (sum > 0) in.fill = Math.min(1f, sum / 27f);
        }
        int show = pick("durability");
        if (show != 0 && stack.isDamageable()) {
            int max = stack.getMaxDamage(), left = max - stack.getDamage();
            float part = left / (float) Math.max(1, max);
            in.top = show == 1 ? Math.max(left > 0 ? 1 : 0, Math.round(part * 100)) + "%" : Integer.toString(left);
            in.colour = part > .5f ? 0xFFFFFFFF : part > .2f ? 0xFFFFD36B : 0xFFFF7A7A;
        }
    }

    private static final Map<String, String> ENCHANTS = Map.ofEntries(
            Map.entry("protection", "Prot"), Map.entry("fire_protection", "FireP"), Map.entry("blast_protection", "BlstP"),
            Map.entry("projectile_protection", "ProjP"), Map.entry("feather_falling", "Feath"), Map.entry("respiration", "Resp"),
            Map.entry("aqua_affinity", "Aqua"), Map.entry("thorns", "Thorn"), Map.entry("depth_strider", "Depth"),
            Map.entry("frost_walker", "Frost"), Map.entry("soul_speed", "Soul"), Map.entry("swift_sneak", "Swift"),
            Map.entry("binding_curse", "Bind"), Map.entry("vanishing_curse", "Vanis"), Map.entry("sharpness", "Sharp"),
            Map.entry("bane_of_arthropods", "Bane"), Map.entry("knockback", "Knock"), Map.entry("fire_aspect", "FireA"),
            Map.entry("looting", "Loot"), Map.entry("sweeping_edge", "Sweep"), Map.entry("efficiency", "Effi"),
            Map.entry("silk_touch", "Silk"), Map.entry("unbreaking", "Unbr"), Map.entry("fortune", "Fort"),
            Map.entry("infinity", "Inf"), Map.entry("luck_of_the_sea", "Luck"), Map.entry("mending", "Mend"),
            Map.entry("loyalty", "Loyal"), Map.entry("impaling", "Impal"), Map.entry("riptide", "Ript"),
            Map.entry("channeling", "Chan"), Map.entry("multishot", "Multi"), Map.entry("quick_charge", "Quick"),
            Map.entry("piercing", "Pierc"), Map.entry("density", "Dens"), Map.entry("breach", "Brea"), Map.entry("wind_burst", "Wind"));

    private static final Map<String, String> EFFECTS = Map.ofEntries(
            Map.entry("slowness", "Slow"), Map.entry("mining_fatigue", "Fatig"), Map.entry("strength", "Str"),
            Map.entry("instant_health", "Heal"), Map.entry("instant_damage", "Harm"), Map.entry("jump_boost", "Jump"),
            Map.entry("regeneration", "Regen"), Map.entry("resistance", "Resis"), Map.entry("fire_resistance", "FireR"),
            Map.entry("water_breathing", "Water"), Map.entry("invisibility", "Invis"), Map.entry("night_vision", "Night"),
            Map.entry("weakness", "Weak"), Map.entry("poison", "Poisn"), Map.entry("health_boost", "HP+"),
            Map.entry("absorption", "Absor"), Map.entry("slow_falling", "Feath"), Map.entry("wind_charged", "Wind"),
            Map.entry("infested", "Infst"), Map.entry("oozing", "Ooze"), Map.entry("weaving", "Weave"));

    private static String shortEnchant(RegistryEntry<Enchantment> e) {
        String known = e.getKey().map(k -> ENCHANTS.get(k.getValue().getPath())).orElse(null);
        return known != null ? known : cut(e.value().description().getString());
    }

    private static String shortEffect(StatusEffectInstance e) {
        String known = e.getEffectType().getKey().map(k -> EFFECTS.get(k.getValue().getPath())).orElse(null);
        return known != null ? known : cut(e.getEffectType().value().getName().getString());
    }

    private static String cut(String s) { return s.codePointCount(0, s.length()) <= 5 ? s : s.substring(0, s.offsetByCodePoints(0, 5)); }

    // ------------------------------------------------------------------------------------------------ hotbar keys

    private static final String[] KEY_ID = new String[9], KEY_TEXT = new String[9];

    /** "1", "G", "M4": the key bound to a hotbar slot, short enough for its corner. */
    private static String keyName(int i) {
        KeyBinding b = MinecraftClient.getInstance().options.hotbarKeys[i];
        String id = b.getBoundKeyTranslationKey();
        if (!id.equals(KEY_ID[i])) {
            KEY_ID[i] = id;
            String s = b.isUnbound() ? "" : b.getBoundKeyLocalizedText().getString();
            if (id.startsWith("key.mouse.")) {
                String n = id.substring(10);
                s = switch (n) { case "left" -> "M1"; case "right" -> "M2"; case "middle" -> "M3"; default -> "M" + n; };
            } else if (s.length() > 3) {
                StringBuilder k = new StringBuilder();
                for (String w : s.split("\\s+")) if (!w.isEmpty()) k.append(Character.toUpperCase(w.charAt(0)));
                s = k.length() > 1 ? k.toString() : s.substring(0, 3);
            }
            KEY_TEXT[i] = s;
        }
        return KEY_TEXT[i];
    }

    /** Over the hotbar on the HUD. */
    public static void hudHotbar(DrawContext c) {
        if (!Features.on(ID)) return;
        int mode = pick("keynames");
        if (mode != 1 && mode != 3) return;
        int x = c.getScaledWindowWidth() / 2 - 88, y = c.getScaledWindowHeight() - 19;
        for (int i = 0; i < 9; i++) small(c, keyName(i), x + i * 20, y, 0xFFFFFFFF, false);
    }

    // ------------------------------------------------------------------------------------------------ preview

    private static ItemStack[] samples;
    private static Object samplesFor;
    private static final DeckLine SAMPLE_LINE = new DeckLine(40);

    /** Put in free slots when you carry nothing that gets a label. */
    private static ItemStack[] samples(MinecraftClient mc) {
        if (samples != null && samplesFor == mc.world) return samples;
        samplesFor = mc.world;
        return samples = new ItemStack[] {book(mc, Enchantments.SHARPNESS, 5), book(mc, Enchantments.MENDING, 1),
                PotionContentsComponent.createStack(Items.POTION, Potions.STRONG_SWIFTNESS),
                PotionContentsComponent.createStack(Items.SPLASH_POTION, Potions.STRONG_HEALING)};
    }

    private static ItemStack book(MinecraftClient mc, RegistryKey<Enchantment> key, int level) {
        return mc.world.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT).getOptional(key)
                .map(e -> EnchantmentHelper.getEnchantedBookWith(new EnchantmentLevelEntry(e, level))).orElseGet(() -> new ItemStack(Items.ENCHANTED_BOOK));
    }

    private static boolean labelled(ItemStack stack) {
        return stack.contains(DataComponentTypes.STORED_ENCHANTMENTS) || stack.contains(DataComponentTypes.POTION_CONTENTS);
    }

    /**
     * The preview in the module's settings (only in a world; Kx units; clipped): your own inventory screen, with everything
     * drawn by the same code and in the same places as when you press E.
     */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null || Kx.c == null) return;
        PlayerInventory inv = mc.player.getInventory();
        ItemStack[] items = new ItemStack[36];
        boolean own = false;
        for (int i = 0; i < 36; i++) {
            items[i] = inv.getStack(i);
            own |= labelled(items[i]);
        }
        if (!own) {
            int at = 9;
            for (ItemStack sample : samples(mc)) {
                while (at < 36 && !items[at].isEmpty()) at++;
                if (at < 36) items[at] = sample;
            }
        }
        // 4 s without a search, then something you carry gets typed
        String word = "sharp";
        if (own) for (ItemStack stack : items) if (labelled(stack)) { word = stack.getName().getString().toLowerCase(Locale.ROOT).split(" ")[0]; break; }
        long t = System.currentTimeMillis() % 8000;
        boolean search = flag("search", true), rarity = flag("rarity", false), keys = pick("keynames") >= 2, locks = flag("locks", true);
        String typed = !search || t < 4000 ? "" : word.substring(0, (int) Math.min(word.length(), (t - 4000) / 160));

        int sw = mc.getWindow().getScaledWidth(), sh = mc.getWindow().getScaledHeight(), left = (sw - 176) / 2, top = (sh - 166) / 2;
        float[] place = searchPlace(left, top, 176, 166, 0, sh);
        float from = top - 4, to = top + 170;                                  // the panel, and the search box when it is on
        if (search) { from = Math.min(from, place[1] - 4); to = Math.max(to, place[1] + place[3] + 4); }
        float srcH = Math.max(to - from, 184 * h / w), srcW = srcH * w / h;
        int gs = Math.max(1, mc.getWindow().getScaleFactor());
        String was = askedQuery;
        int[] n = {0};
        try {
            SAMPLE_LINE.set(typed);
            query(typed);
            previewPx = Kx.px(w) / srcW * gs;
            boolean searching = words.length > 0;
            int dot = 9;
            while (dot < 35 && items[dot].isEmpty()) dot++;
            int newest = dot;
            HudScenes.inventoryWith(x, y, w, h, sw / 2f - srcW / 2, (from + to) / 2 - srcH / 2, srcW, srcH,
                    slot -> {
                        int i = playerIndex(null, slot);
                        return i >= 0 && i < 36 ? items[i] : slot.getStack();
                    },
                    (c, slot, stack) -> { if (rarity && !stack.isEmpty()) rarity(c, stack, slot.x, slot.y); },
                    (c, slot, stack) -> {
                        int i = playerIndex(null, slot);
                        boolean hit = searching && !stack.isEmpty() && matches(stack);
                        if (hit) n[0]++;
                        slot(c, stack, slot.x, slot.y, i, searching, hit, locks && (mask != 0 ? locked(i) : i == 0), keys,
                                i >= 0 && flag("newdot", false) && (fresh != 0 ? (fresh >> i & 1) != 0 : i == newest));
                    },
                    c -> {
                        if (!search) return;
                        var m = c.getMatrices();
                        Vector2f a = m.transformPosition(place[0], place[1], new Vector2f());
                        Vector2f b = m.transformPosition(place[0] + place[2], place[1] + place[3], new Vector2f());
                        SAMPLE_LINE.field(c, a.x * gs, a.y * gs, (b.x - a.x) * gs, (b.y - a.y) * gs, !typed.isEmpty(), false, HINT,
                                searching ? Integer.toString(n[0]) : "");
                    });
        } finally {
            previewPx = 0;
            query(was);
        }
    }
}
