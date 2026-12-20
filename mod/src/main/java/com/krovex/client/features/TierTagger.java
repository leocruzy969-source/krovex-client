package com.krovex.client.features;

import com.krovex.client.KrovexConfigPaths;
import com.krovex.client.features.tiers.TierData;
import com.krovex.client.features.tiers.TierData.Profile;
import com.krovex.client.features.tiers.TierData.Tier;
import com.krovex.client.features.tiers.TierList;
import com.krovex.client.features.tiers.TierMode;
import com.krovex.client.features.tiers.TierService;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.gui.kx.menu.ModuleSpecs;
import com.krovex.client.modules.ModuleState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.text.object.AtlasTextObjectContents;
import net.minecraft.util.Atlases;
import net.minecraft.util.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Tier Tagger: a player's PvP tier next to the name tag and in the Tab list. {@link TierService} asks the lists in the
 * background; this class turns the answers into text. Written last of all name changes (see KrovexTierNametagMixin), so
 * it also sits on names other modules or the server already coloured.
 */
public final class TierTagger {
    private TierTagger() {}

    public static final String ID = "tier-tagger";

    /** The line under the module's preview. */
    public static final String NOTE = "To look up tiers, your Minecraft id and those of the players around you are sent to the tier lists you switch on here. Nothing else is sent, and nothing while the module is off.";

    private static final TierList[] LISTS = TierList.values();
    private static final TierMode[] MODES = TierMode.values();
    private static final String[] MODE_OPTIONS = new String[MODES.length + 1], FIRST_OPTIONS = new String[LISTS.length];
    static {
        MODE_OPTIONS[0] = "Best tier";
        for (int i = 0; i < MODES.length; i++) MODE_OPTIONS[i + 1] = MODES[i].label;
        for (int i = 0; i < LISTS.length; i++) FIRST_OPTIONS[i] = LISTS[i].label;
    }
    private static final String[] SEVERAL = {"First with a tier", "Show all"}, SHOW = {"Icon", "Name", "Nothing"},
            LOOK = {"LT3 | Name", "[LT3] Name", "LT3 Name"}, SIDE = {"Before the name", "After the name"},
            COLOUR = {"By tier", "Theme", "White"};

    /** The module's settings, in order. */
    public static void controls(List<ModuleSpecs.Control> l) {
        for (TierList t : LISTS) l.add(new ModuleSpecs.Flag(t.label, t.key, t.def));
        l.add(new ModuleSpecs.Pick("Ask this list first", "first", FIRST_OPTIONS));
        l.add(new ModuleSpecs.Choice("On several lists", "several", SEVERAL));
        l.add(new ModuleSpecs.Pick("Gamemode", "mode", MODE_OPTIONS));
        l.add(new ModuleSpecs.Flag("No tier in that gamemode: show the best one", "orbest", false));
        l.add(new ModuleSpecs.Choice("Show the gamemode as", "modeas", SHOW));
        l.add(new ModuleSpecs.Choice("Look", "look", LOOK));
        l.add(new ModuleSpecs.Choice("Place", "side", SIDE));
        l.add(new ModuleSpecs.Choice("Colour", "colour", COLOUR));
        l.add(new ModuleSpecs.Flag("Show retired tiers (RLT3)", "retired", true));
        l.add(new ModuleSpecs.Flag("Show the region (EU, NA)", "region", false));
        l.add(new ModuleSpecs.Flag("Show the name of the list", "listname", false));
        l.add(new ModuleSpecs.Flag("Show in the Tab list", "tab", true));
        l.add(new ModuleSpecs.Flag("Show on your own name (F5)", "own", true));
        l.add(new ModuleSpecs.Flag("Step aside for other tier mods", "stepaside", true));
    }

    /** Once at start (after the keys of the modules). */
    public static void register() {
    }

    // ------------------------------------------------------------------------------------------------ who is around

    private static int ticks, builtVersion = -1;
    private static String builtFor = "";
    private static final Map<UUID, Text> TAGS = new HashMap<>();
    private static final Text NO_TAG = Text.empty();

    /** Every client tick, also in menus. */
    public static void tick(MinecraftClient client) {
        if (!Features.on(ID) || client.world == null || client.player == null) return;
        if (++ticks % 10 != 0) return;
        ModuleState s = state();
        String now = signature(s);
        if (builtVersion != TierService.version() || !builtFor.equals(now)) { builtVersion = TierService.version(); builtFor = now; TAGS.clear(); }

        boolean own = s.flag("own", true);
        List<AbstractClientPlayerEntity> players = new ArrayList<>(client.world.getPlayers());
        players.removeIf(p -> p instanceof PreviewActor || p == client.player && !own || !real(p.getUuid()));
        players.sort(Comparator.comparingDouble(p -> p.squaredDistanceTo(client.player)));
        List<UUID> near = new ArrayList<>(), tab = new ArrayList<>();
        for (var p : players) { if (near.size() >= 60) break; near.add(p.getUuid()); }
        if (s.flag("tab", true) && client.getNetworkHandler() != null) {
            Set<UUID> seen = new java.util.HashSet<>(near);
            for (var e : client.getNetworkHandler().getListedPlayerListEntries()) {
                if (tab.size() >= 100) break;
                UUID id = e.getProfile().id();
                if (id.equals(client.player.getUuid()) && !own) continue;
                if (real(id) && seen.add(id)) tab.add(id);
            }
        }
        TierService.want(near, tab, lists(s), KrovexConfigPaths.configDir().resolve("tier-cache.json"));
    }

    /** Only Microsoft accounts are on the lists; offline players and most server characters have another kind of id. */
    private static boolean real(UUID id) { return id != null && id.version() == 4; }

    private static ModuleState state() { return com.krovex.client.KrovexClientMod.moduleStateStore().stateFor(ID); }

    private static Set<TierList> lists(ModuleState s) {
        Set<TierList> on = EnumSet.noneOf(TierList.class);
        for (TierList t : LISTS) if (s.flag(t.key, t.def)) on.add(t);
        return on;
    }

    private static String signature(ModuleState s) {
        StringBuilder b = new StringBuilder();
        for (TierList t : LISTS) b.append(s.flag(t.key, t.def) ? '1' : '0');
        for (String k : new String[] {"first", "several", "mode", "orbest", "modeas", "look", "side", "colour", "region", "listname"})
            b.append((int) s.value(k, 0)).append(',');
        return b.append(s.flag("retired", true)).append(Features.accent()).toString();
    }

    // ------------------------------------------------------------------------------------------------ the names

    /** Another mod's tier in a name: LT3, HT1, RLT2 ... as a word of its own. */
    private static final Pattern TIER = Pattern.compile("(?<![A-Za-z0-9_])R?[HML]T ?[1-5](?![A-Za-z0-9_])");

    /** The name over a player's head, with the tag; {@code shown} itself when there is none. */
    public static Text nametag(Text shown, UUID id, String name, boolean self) {
        if (shown == null || !Features.on(ID) || self && !Features.flag(ID, "own", true)) return shown;
        return decorate(shown, id, name);
    }

    /** The name in the Tab list. */
    public static Text tab(Text shown, UUID id, String name) {
        if (shown == null || !Features.on(ID) || !Features.flag(ID, "tab", true)) return shown;
        var me = MinecraftClient.getInstance().player;
        if (me != null && me.getUuid().equals(id) && !Features.flag(ID, "own", true)) return shown;
        return decorate(shown, id, name);
    }

    private static Text decorate(Text shown, UUID id, String name) {
        if (!real(id)) return shown;
        Text tag = TAGS.get(id);
        if (tag == null) TAGS.put(id, tag = build(state(), id));
        if (tag == NO_TAG) return shown;
        if (Features.flag(ID, "stepaside", true)) {
            String text = shown.getString();
            if (TIER.matcher(name == null ? text : text.replace(name, " ")).find()) return shown;
        }
        return join(state(), tag, shown);
    }

    private static Text join(ModuleState s, Text tag, Text name) {
        boolean after = index(s, "side", SIDE) == 1;
        int look = index(s, "look", LOOK);
        MutableText out = Text.empty();
        Text t = look == 1 ? Text.empty().append(grey("[")).append(tag).append(grey("]")) : tag;
        Text gap = look == 0 ? grey(" | ") : Text.literal(" ");
        return after ? out.append(name).append(gap).append(t) : out.append(t).append(gap).append(name);
    }

    private static int index(ModuleState s, String key, String[] options) {
        return Math.clamp((int) Math.round(s.value(key, 0)), 0, options.length - 1);
    }

    private record Found(TierList list, TierMode mode, Tier tier, String region) {}

    private static Text build(ModuleState s, UUID id) {
        List<TierList> order = new ArrayList<>();
        TierList first = LISTS[index(s, "first", FIRST_OPTIONS)];
        Set<TierList> on = lists(s);
        if (on.contains(first)) order.add(first);
        for (TierList t : LISTS) if (t != first && on.contains(t)) order.add(t);

        int picked = index(s, "mode", MODE_OPTIONS);
        TierMode mode = picked == 0 ? null : MODES[picked - 1];
        List<Found> found = find(order, id, mode, s.flag("retired", true));
        if (found.isEmpty() && mode != null && s.flag("orbest", false)) found = find(order, id, null, s.flag("retired", true));
        if (found.isEmpty()) return NO_TAG;
        if (index(s, "several", SEVERAL) == 0) found = found.subList(0, 1);
        return text(s, found);
    }

    private static List<Found> find(List<TierList> order, UUID id, TierMode mode, boolean retired) {
        List<Found> out = new ArrayList<>();
        for (TierList l : order) {
            Profile p = TierService.get(l, id);
            if (p == null) continue;
            if (mode == null) {
                var best = p.best(retired);
                if (best != null) out.add(new Found(l, best.getKey(), best.getValue(), p.region()));
            } else {
                Tier t = p.tiers().get(mode);
                if (t != null && (retired || !t.retired())) out.add(new Found(l, mode, t, p.region()));
            }
        }
        return out;
    }

    private static Text text(ModuleState s, List<Found> found) {
        MutableText out = Text.empty();
        boolean first = true;
        for (Found f : found) {
            if (!first) out.append(" ");
            first = false;
            if (s.flag("listname", false)) out.append(grey(f.list().shortName + " "));
            int as = index(s, "modeas", SHOW);
            if (as == 0 && f.mode().icon != null)
                out.append(Text.object(new AtlasTextObjectContents(Atlases.ITEMS, Identifier.ofVanilla("item/" + f.mode().icon))).withColor(0xFFFFFF)).append(" ");
            else if (as != 2) out.append(grey(f.mode().label + " "));
            int colour = switch (index(s, "colour", COLOUR)) {
                case 1 -> Features.accentBright() & 0xFFFFFF;
                case 2 -> 0xFFFFFF;
                default -> colour(f.tier());
            };
            out.append(Text.literal(f.tier().label()).withColor(colour));
        }
        if (s.flag("region", false)) for (Found f : found) if (!f.region().isEmpty()) { out.append(grey(" " + f.region())); break; }
        return out;
    }

    private static MutableText grey(String t) { return Text.literal(t).withColor(0x9A9FB0); }

    /** Gold, silver, bronze, then quieter; the low half of a tier a little darker. */
    private static int colour(Tier t) {
        if (t.retired()) return 0x9CCFFF;
        boolean low = t.place() == 2;
        return switch (t.level()) {
            case 1 -> low ? 0xDDB24A : 0xFFCF4D;
            case 2 -> low ? 0xA5AEBB : 0xD2DEEE;
            case 3 -> low ? 0xC98550 : 0xF0A05E;
            case 4 -> low ? 0x8B80AE : 0xA99BD0;
            default -> low ? 0x7C7890 : 0x9793AB;
        };
    }

    // ------------------------------------------------------------------------------------------------ the preview

    /** The preview box in the module's settings (only in a world; Kx units; clipped): you, with a sample tag. */
    public static void preview(ModuleState s, float x, float y, float w, float h) {
        MinecraftClient mc = MinecraftClient.getInstance();
        com.krovex.client.visuals.GameView.fill(x, y, w, h, 1f);
        Kx.rect(x, y, w, h, 0, 0x66080612);
        if (mc.player == null) return;
        model(mc, x, y + h * .22f, w, h * 1.05f);

        Set<TierList> on = lists(s);
        Text name = Text.literal(mc.player.getGameProfile().name()), line;
        if (on.isEmpty()) line = Text.literal("Switch on a list");
        else {
            int picked = index(s, "mode", MODE_OPTIONS);
            TierMode mode = picked == 0 ? TierMode.SWORD : MODES[picked - 1];
            TierList first = LISTS[index(s, "first", FIRST_OPTIONS)];
            if (!on.contains(first)) first = on.iterator().next();
            List<Found> sample = new ArrayList<>(List.of(new Found(first, mode, TierData.tier("LT3", false, 0), "EU")));
            if (index(s, "several", SEVERAL) == 1) for (TierList t : on)
                if (t != first) { sample.add(new Found(t, mode, TierData.tier("HT4", false, 0), "EU")); break; }
            line = join(s, text(s, sample), name);
        }
        // drawn with the game's font and plate, like a real name tag
        var m = Kx.c.getMatrices();
        int tw = mc.textRenderer.getWidth(line);
        float scale = Math.min(Kx.px(20) / 9f, Kx.px(w - 24) / Math.max(1, tw + 4));
        m.pushMatrix();
        m.translate(Kx.px(x + w / 2), Kx.px(y + h * .13f));
        m.scale(scale, scale);
        Kx.c.fill(-tw / 2 - 2, -2, tw / 2 + 2, 9, 0x66000000);
        Kx.c.drawText(mc.textRenderer, line, -tw / 2, 0, 0xFFFFFFFF, false);
        m.popMatrix();
    }

    private static void model(MinecraftClient mc, float x, float y, float w, float h) {
        if (!(mc.getEntityRenderDispatcher().getRenderer(mc.player).getAndUpdateRenderState(mc.player, 1f) instanceof PlayerEntityRenderState ps)) return;
        ps.light = 15728880;
        ps.shadowPieces.clear();
        ps.outlineColor = 0;
        ps.displayName = null;
        ps.playerName = null;
        ps.bodyYaw = 180f;
        ps.relativeHeadYaw = 0f;
        ps.pitch = 0f;
        ps.isInSneakingPose = false;
        ps.handSwingProgress = 0f;
        ps.width /= ps.baseScale;
        ps.height /= ps.baseScale;
        ps.baseScale = 1f;
        Vector2f a = Kx.c.getMatrices().transformPosition(Kx.px(x), Kx.px(y), new Vector2f());
        Vector2f b = Kx.c.getMatrices().transformPosition(Kx.px(x + w), Kx.px(y + h), new Vector2f());
        Quaternionf turn = new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-8)).rotateY((float) Math.toRadians(-22));
        Kx.c.addEntity(ps, (b.y - a.y) / 2.2f, new Vector3f(0, ps.height / 2f, 0), turn, null,
                (int) Math.floor(a.x), (int) Math.floor(a.y), (int) Math.ceil(b.x), (int) Math.ceil(b.y));
    }
}
