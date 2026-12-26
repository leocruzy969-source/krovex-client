package com.krovex.client.features;

import com.krovex.client.KrovexClientMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.UUID;

/**
 * Who leads your party: a small line "crown Party leader" above their name tag and a crown in front of their name in the Tab
 * list, for everybody in the party (the leader too, on their own tag in F5). Flag "partyMark" of the capes module state,
 * default on.
 * <p>
 * The line is a label of its own on top of the name, so whatever stands in the name (Krovex Badge, friend star, tier, team
 * colours, other mods' tags) and under it (a server's below-name score) stays as it is. The crown is a letter of our own
 * little font: Minecraft's own font only has one in its big fallback, and resource packs change that.
 */
public final class PartyMark {
    private PartyMark() {}

    public static final int CROWN = 0xFFC83D, WORDS = 0xFFE29A;

    /** The font with the crown; "low" sits one pixel deeper, for lines in the Krovex fonts. */
    private static final StyleSpriteSource FONT = new StyleSpriteSource.Font(Identifier.of("krovex-client", "crown")),
            LOW = new StyleSpriteSource.Font(Identifier.of("krovex-client", "crown_low"));
    private static final Text ICON = Text.literal("\u265a").styled(s -> s.withFont(FONT).withColor(CROWN).withBold(false).withItalic(false));
    private static final Text LINE = Text.empty().append(ICON).append(Text.literal(" Party leader").withColor(WORDS));

    /** The size of the line next to a name, and the name tag's own anchor (half a block over the label position). */
    private static final float SCALE = .8f;
    private static final Vec3d ANCHOR = new Vec3d(0, -.5, 0);

    public static boolean flag() { return Features.flag("capes", "partyMark", true); }

    public static void set(boolean on) {
        var store = KrovexClientMod.moduleStateStore();
        if (store == null) return;
        store.stateFor("capes").setFlag("partyMark", on);
        store.save();
    }

    private static boolean leads(UUID id) { return id != null && Party.inParty() && flag() && Party.isLeader(id); }

    /** The name in the Tab list, with the crown in front when this player leads your party. */
    public static Text tab(Text shown, UUID id) {
        return shown == null || !leads(id) ? shown : Text.empty().append(ICON).append(Text.literal(" ")).append(shown);
    }

    /** A crown in a line that is drawn in a Krovex font. */
    public static Style low(Style style) { return FONT.equals(style.getFont()) ? style.withFont(LOW) : style; }

    /**
     * The name tag of a player was just drawn: with the same place, light and "not through walls" (sneaking), the leader gets the
     * line on top of it. {@code y} = where the name starts in the tag's own pixels, so the two stay together from every side.
     */
    public static void above(PlayerEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, Vec3d place, int y,
                             boolean throughWalls, int light, double distance, CameraRenderState camera) {
        if (place == null || !Party.inParty() || !flag()) return;
        var world = MinecraftClient.getInstance().world;
        if (world == null || !(world.getEntityById(state.id) instanceof PlayerEntity player) || !leads(player.getUuid())) return;
        matrices.push();
        try {
            matrices.translate(place.x, place.y + .5, place.z);
            matrices.scale(SCALE, SCALE, SCALE);
            queue.submitLabel(matrices, ANCHOR, lineY(y), LINE, throughWalls, light, distance, camera);
        } finally {
            matrices.pop();
        }
    }

    /** The plate of a tag reaches from 1 pixel over its letters to 9 under their top: the line's plate ends just over the name's. */
    static int lineY(int y) { return (int) Math.floor((y - 1.5f) / SCALE) - 9; }
}
