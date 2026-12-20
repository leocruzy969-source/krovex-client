package com.krovex.client.gui.kx.screens;

import com.krovex.client.gui.kx.Kx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.PopupScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.AlwaysSelectedEntryListWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.EntryListWidget;
import net.minecraft.client.gui.widget.LoadingWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.input.MouseInput;
import net.minecraft.client.realms.dto.PendingInvite;
import net.minecraft.client.realms.dto.RealmsServer;
import net.minecraft.client.realms.dto.RealmsServerPlayerList;
import net.minecraft.client.realms.gui.screen.BuyRealmsScreen;
import net.minecraft.client.realms.gui.screen.RealmsClientIncompatibleScreen;
import net.minecraft.client.realms.gui.screen.RealmsConfirmScreen;
import net.minecraft.client.realms.gui.screen.RealmsConnectingScreen;
import net.minecraft.client.realms.gui.screen.RealmsGenericErrorScreen;
import net.minecraft.client.realms.gui.screen.RealmsLongRunningMcoTaskScreen;
import net.minecraft.client.realms.gui.screen.RealmsMainScreen;
import net.minecraft.client.realms.gui.screen.RealmsParentalConsentScreen;
import net.minecraft.client.realms.gui.screen.RealmsPendingInvitesScreen;
import net.minecraft.client.realms.gui.screen.RealmsScreen;
import net.minecraft.client.realms.util.RealmsUtil;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Minecraft Realms in the look of Create New World and Multiplayer, painted over vanilla's screens ({@link KxPaintOver}).
 * Vanilla still loads the list, checks versions and opens every next screen: each button here presses its own button, so
 * nothing (least of all Add Realm, Renew or Buy) happens without the player's click on it. Handled: the list, pending
 * invites, and as one plain card the errors, questions, "please wait" screens and the Buy screen.
 */
final class KxRealmsSkin {
    private KxRealmsSkin() {}

    private static final int SUB = 0xFFD6CCF7;

    static void add() {
        KxPaintOver.add(RealmsMainScreen.class, KxRealmsSkin::main);
        KxPaintOver.add(RealmsPendingInvitesScreen.class, KxRealmsSkin::invites);
        for (Class<? extends Screen> c : List.of(RealmsGenericErrorScreen.class, RealmsClientIncompatibleScreen.class, RealmsParentalConsentScreen.class,
                RealmsConfirmScreen.class, RealmsLongRunningMcoTaskScreen.class, RealmsConnectingScreen.class, BuyRealmsScreen.class))
            KxPaintOver.add(c, KxRealmsSkin::card);
        KxPaintOver.add(PopupScreen.class, KxRealmsSkin::card, s -> KxHost.parentOf(s) instanceof RealmsScreen);   // only Realms' own popups
    }

    private static String tr(String key, Object... args) { return Text.translatable(key, args).getString(); }

    // ------------------------------------------------------------------ the list of Realms

    private static Object lastClicked;
    private static long lastClickAt;

    private static void main(Screen s, float age) {
        KxHost.background(.45f);
        float[] p = KxHost.fitPanel(960, 744);
        float pad = 26, px = p[0], py = p[1], pw = p[2], ph = p[3], x = px + pad, w = pw - 2 * pad, y = py + pad;
        Kx.enter(age, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        KxHost.title("Minecraft Realms", "Worlds that stay online for you and your friends", x, y);
        List<ClickableWidget> ws = KxHost.widgets(s);

        // top right: invites and news
        ClickableWidget inv = KxHost.find(ws, "mco.invites.title"), news = KxHost.find(ws, "mco.news");
        int invites = count(inv);
        float nw = 92, iw = 120;
        if (topButton("realms-news", "News", count(news) > 0 ? "new" : "", x + w - nw, y + 4, nw, KxHost.active(news))) KxHost.press(news);
        if (topButton("realms-invites", "Invites", invites > 0 ? invites > 99 ? "99+" : String.valueOf(invites) : "", x + w - nw - 10 - iw, y + 4, iw, KxHost.active(inv))) KxHost.press(inv);
        y += 54 + 14;

        ClickableWidget play = KxHost.find(ws, "mco.selectServer.play");                // only there while a list is shown
        boolean loading = ws.stream().anyMatch(LoadingWidget.class::isInstance), list = play != null && !loading;
        float bottom = py + ph - pad, bh = 48, rowY = bottom - bh;
        ClickableWidget add = KxHost.find(ws, "mco.selectServer.purchase");
        float half = (w - 10) / 2;
        if (KxHost.btn("realms-add", add != null ? add.getMessage().getString() : "Add Realm", x, rowY, half, bh, false, KxHost.active(add))) KxHost.press(add);
        if (KxHost.btn("realms-back", "Back", x + half + 10, rowY, half, bh, false, true)) KxHost.press(KxHost.find(ws, "gui.back"));
        if (list) {
            rowY -= bh + 10;
            String[][] buttons = {{"mco.selectServer.play", "Play"}, {"mco.selectServer.configure", "Configure"},
                    {"mco.selectServer.expiredRenew", "Renew"}, {"mco.selectServer.leave", "Leave Realm"}};
            float bw = (w - 30) / 4;
            for (int i = 0; i < buttons.length; i++) {
                ClickableWidget b = KxHost.find(ws, buttons[i][0]);
                if (KxHost.btn("realms-" + i, buttons[i][1], x + i * (bw + 10), rowY, bw, bh, i == 0, KxHost.active(b))) KxHost.press(b);
            }
        }
        float lh = rowY - 14 - y;
        if (loading) state("Loading your Realms", "", true, x, y, w, lh);
        else if (!list) state("No Realms yet", tr("mco.selectServer.noRealms"), false, x, y, w, lh);
        else rows(s, play, x, y, w, lh, age);
        Kx.endEnter();
    }

    /** A small glass pill with an optional badge on its corner. */
    private static boolean topButton(String id, String label, String badge, float x, float y, float w, boolean enabled) {
        boolean hit = Kx.pill(id, label, x, y, w, 44, Kx.Pill.GLASS, 22, enabled);
        if (!badge.isEmpty()) {
            float bw = Kx.textW(badge, 10, 800) + 12;
            Kx.rect(x + w - bw + 4, y - 6, bw, 18, 9, Kx.switchOn());
            Kx.textBox(badge, x + w - bw + 10, y - 2, 10, 800, 0xFFFFFFFF);
        }
        return hit;
    }

    /** The number on Realms' invite / news button (its only number field); news counts "unread" as a huge one. */
    private static int count(ClickableWidget w) {
        if (w == null) return 0;
        for (var f : w.getClass().getDeclaredFields()) {
            if (f.getType() != int.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try { f.setAccessible(true); return f.getInt(w); } catch (ReflectiveOperationException | RuntimeException e) { return 0; }
        }
        return 0;
    }

    /** What the list area says when there is no list. */
    private static void state(String title, String line, boolean busy, float x, float y, float w, float h) {
        float max = Math.min(w, 520), ts = Kx.sz(14);
        List<String> lines = Kx.wrap(line, max, ts, 500);
        float ty = y + h / 2 - (22 + (busy ? 24 : 12 + lines.size() * ts * 1.5f)) / 2;
        Kx.textC(title, x + w / 2, ty, 18, 800, 0xFFFFFFFF, Kx.Font.BODY);
        ty += 34;
        if (busy) KxPaintOver.bar(x + w / 2 - 130, ty + 4, 260);
        for (String l : lines) { Kx.textC(l, x + w / 2, ty, ts, 500, SUB, Kx.Font.BODY); ty += ts * 1.5f; }
    }

    /** One row of vanilla's list. {@code server} null = a Realms notice; {@code plain} = a row of a snapshot version. */
    private record Row(Object entry, RealmsServer server, boolean plain, List<String> notice) {
        float height() { return server == null ? Math.max(76, 28 + notice.size() * 20) : 76; }
    }

    private static void rows(Screen s, ClickableWidget play, float x, float y, float w, float h, float age) {
        EntryListWidget<?> list = KxHost.field(s, EntryListWidget.class);
        if (list == null) return;
        List<Row> rows = new ArrayList<>();
        float content = -10;
        for (Object e : list.children()) {
            RealmsServer sv = KxHost.field(e, RealmsServer.class);
            Text note = sv == null ? KxHost.field(e, Text.class) : null;
            if (sv == null && note == null) continue;
            Row r = new Row(e, sv, sv != null && !playable(e), note == null ? List.of() : Kx.wrap(note.getString(), w - 300, 14, 600));
            rows.add(r);
            content += r.height() + 10;
        }
        if (rows.isEmpty()) { state("No Realms to show", "", false, x, y, w, h); return; }
        Object selected = list.getSelectedOrNull();
        keys(list, rows, selected, play, h);
        float off = Kx.beginScroll("realms-list", x, y, w, h, content), ry = y - off, rw = content > h ? w - 12 : w;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            float rh = r.height(), top = ry;
            ry += rh + 10;
            if (top + rh < y || top > y + h) continue;
            Kx.pushAlpha(Math.clamp((age - .06f * Math.min(i, 6)) / .5f, 0f, 1f));
            if (r.server == null) notice(r, i, x, top, rw, rh);
            else if (realm(s, r, "realm-" + i + "-" + r.server.id, r.entry == selected, x, top, rw, rh)) click(list, r, play);
            Kx.popAlpha();
        }
        Kx.endScroll();
    }

    /** A click on a Realm: choose it, twice = Play. One that is not set up yet opens its set-up, like in vanilla. */
    private static void click(EntryListWidget<?> list, Row r, ClickableWidget play) {
        if (r.plain || r.server.state == RealmsServer.State.UNINITIALIZED) {
            KxHost.later(() -> ((Element) r.entry).mouseClicked(new Click(0, 0, new MouseInput(0, 0)), false));
            return;
        }
        long now = System.currentTimeMillis();
        boolean twice = r.entry == lastClicked && now - lastClickAt < 350;
        lastClicked = r.entry;
        lastClickAt = now;
        select(list, r.entry);
        if (twice) KxHost.press(play);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void select(EntryListWidget list, Object entry) { list.setSelected((AlwaysSelectedEntryListWidget.Entry) entry); }

    /** Up / Down choose a Realm, Enter plays it (and nothing else: Enter never presses Renew or Add Realm). */
    private static void keys(EntryListWidget<?> list, List<Row> rows, Object selected, ClickableWidget play, float h) {
        int step = Kx.consumeKey(264) ? 1 : Kx.consumeKey(265) ? -1 : 0;
        if (step != 0) {
            int at = -1;
            for (int i = 0; i < rows.size(); i++) if (rows.get(i).entry == selected) at = i;
            for (int i = at < 0 && step < 0 ? rows.size() - 1 : at + step; i >= 0 && i < rows.size(); i += step) {
                Row r = rows.get(i);
                if (r.server == null || r.plain || r.server.state == RealmsServer.State.UNINITIALIZED) continue;
                select(list, r.entry);
                float top = 0;
                for (int k = 0; k < i; k++) top += rows.get(k).height() + 10;
                Kx.scrollTo("realms-list", top - (h - r.height()) / 2);
                break;
            }
        }
        if (Kx.consumeKey(257) || Kx.consumeKey(335)) KxHost.press(play);
    }

    private static final Map<Class<?>, Boolean> PLAYABLE = new HashMap<>();

    /** Vanilla's normal Realm row is the one that can hand out its server; the two snapshot-version rows cannot. */
    private static boolean playable(Object entry) {
        return PLAYABLE.computeIfAbsent(entry.getClass(), c -> {
            for (var m : c.getDeclaredMethods()) if (m.getReturnType() == RealmsServer.class && m.getParameterCount() == 0) return true;
            return false;
        });
    }

    private static boolean realm(Screen s, Row r, String id, boolean sel, float x, float y, float w, float h) {
        RealmsServer sv = r.server;
        boolean own = sv.ownerUUID != null && MinecraftClient.getInstance().uuidEquals(sv.ownerUUID), fresh = sv.state == RealmsServer.State.UNINITIALIZED;
        glassRow(id, sel, x, y, w, h);
        face(sv.ownerUUID, x + 14, y + 10, 56);
        float right = x + w - 14, cy = y + h / 2 - 11;
        if (!r.plain) {
            // state, as vanilla's coloured dot says it: expired, closed, runs out soon (only told to the owner), open
            String state = fresh ? "Not set up" : sv.expired ? "Expired" : sv.state == RealmsServer.State.CLOSED ? "Closed"
                    : own && sv.daysLeft < 7 ? sv.daysLeft <= 0 ? "Expires soon" : sv.daysLeft == 1 ? "1 day left" : sv.daysLeft + " days left" : "Open";
            int dot = fresh ? 0xFFC4B5FD : sv.expired ? 0xFFF2575B : sv.state == RealmsServer.State.CLOSED ? 0xFF9A93B5 : state.equals("Open") ? 0xFF5BE38A : 0xFFE6B85B;
            float cw = Kx.chipW(state, 11);
            right -= cw;
            Kx.chip(state, right, cy);
            right -= 16;
            Kx.rectRaw(right, cy + 6.5f, 8, 8, 4, dot);
            right -= 12;
            RealmsServerPlayerList online = KxHost.field(s, RealmsServerPlayerList.class);
            int n = online == null || fresh || sv.expired ? 0 : online.get(sv.id).size();
            if (n > 0) {
                String who = n + " online";
                right -= Kx.chipW(who, 11);
                Kx.chip(who, right, cy);
                right -= 12;
            }
        }
        String name = sv.getName() == null || sv.getName().isBlank() ? "Realm" : sv.getName(), about = sv.getDescription();
        String by = own ? "Your Realm" : sv.owner == null || sv.owner.isBlank() ? "Realm" : "By " + sv.owner;
        String more = sv.isMinigame() && sv.getMinigameName() != null ? tr("mco.selectServer.minigameName", sv.getMinigameName()) : about == null ? "" : about.trim();
        String sub = fresh ? tr("mco.selectServer.uninitialized") : own && sv.expired ? tr(sv.expiredTrial ? "mco.selectServer.expiredTrial" : "mco.selectServer.expiredList")
                : more.isEmpty() ? by : by + " \u00b7 " + more;
        float tx = x + 84, tw = right - tx - 4;
        Kx.text(Kx.fit(name, tw, 16, 800), tx, y + 18, 16, 800, 0xFFFFFFFF);
        Kx.text(Kx.fit(sub, tw, 13, 500), tx, y + 42, 13, 500, SUB);
        return Kx.area(id, x, y, w, h);
    }

    private static void glassRow(String id, boolean sel, float x, float y, float w, float h) {
        float hv = Kx.fade(id + "#h", Kx.hover(id, x, y, w, h), .15f);
        Kx.glass(x, y, w, h, 18);
        if (hv > 0) Kx.rect(x, y, w, h, 18, (Math.round(hv * 0x1A) << 24) | 0xFFFFFF);
        Kx.outline(x, y, w, h, 18, sel ? 2 : 1, sel ? 0xFFFFFFFF : 0x33FFFFFF);
    }

    /** The owner's face, as vanilla's list shows it, in the rounded picture slot of the server list. */
    private static void face(UUID owner, float x, float y, float size) {
        Kx.rect(x, y, size, size, 12, Kx.grad(145, Kx.L2, Kx.ACC3));
        if (owner != null) {
            var m = Kx.c.getMatrices();
            m.pushMatrix();
            m.translate(Kx.px(x + 8), Kx.px(y + 8));
            RealmsUtil.drawPlayerHead(Kx.c, 0, 0, Math.round(Kx.px(size - 16)), owner);
            m.popMatrix();
        }
        Kx.outline(x, y, size, size, 12, 1, 0x4DFFFFFF);
    }

    /** A message from Realms with its own button, and Dismiss when it may be dismissed. */
    private static void notice(Row r, int i, float x, float y, float w, float h) {
        glassRow("realms-note-" + i, false, x, y, w, h);
        float ty = y + (h - r.notice.size() * 20) / 2 + 2, right = x + w - 14;
        for (String l : r.notice) { Kx.text(l, x + 20, ty, 14, 600, 0xFFFFFFFF); ty += 20; }
        int k = 0;
        for (ButtonWidget b : KxHost.fieldsOf(r.entry, ButtonWidget.class)) {
            boolean dismiss = KxHost.keys(b.getMessage()).contains("mco.notification.dismiss");
            String label = dismiss ? "Dismiss" : Kx.fit(b.getMessage().getString(), 130, Kx.sz(14), 700);
            float bw = Kx.textW(label, Kx.sz(14), 700) + 32;
            right -= bw;
            if (KxHost.btn("realms-note-" + i + "-" + k++, label, right, y + (h - 40) / 2, bw, 40, false, KxHost.active(b))) KxHost.press(b);
            right -= 8;
        }
    }

    // ------------------------------------------------------------------ pending invites

    private static void invites(Screen s, float age) {
        KxHost.background(.45f);
        float[] p = KxHost.fitPanel(760, 620);
        float pad = 26, px = p[0], py = p[1], pw = p[2], ph = p[3], x = px + pad, w = pw - 2 * pad, y = py + pad;
        Kx.enter(age, .5f, 12, .97f, px + pw / 2, py + ph / 2);
        KxHost.panel(px, py, pw, ph);
        KxHost.title("Pending Invites", "Realms your friends asked you to join", x, y);
        y += 54 + 14;
        float by = py + ph - pad - 48, h = by - 14 - y;
        if (KxHost.btn("realms-inv-done", "Done", x, by, w, 48, false, true)) KxHost.press(s, "gui.done");
        EntryListWidget<?> list = KxHost.field(s, EntryListWidget.class);
        CompletableFuture<?> asked = KxHost.field(s, CompletableFuture.class);
        List<Object> rows = list == null ? List.of() : new ArrayList<>(list.children());
        if (rows.isEmpty()) {
            boolean busy = asked != null && !asked.isDone();
            state(busy ? "Looking for invites" : "No pending invites", busy ? "" : "When a friend invites you to a Realm, it shows up here.", busy, x, y, w, h);
        } else {
            float content = rows.size() * 86 - 10, off = Kx.beginScroll("realms-invites", x, y, w, h, content), rw = content > h ? w - 12 : w;
            for (int i = 0; i < rows.size(); i++) {
                PendingInvite inv = KxHost.field(rows.get(i), PendingInvite.class);
                float ry = y + i * 86 - off;
                if (inv == null || ry + 76 < y || ry > y + h) continue;
                glassRow("realms-inv-" + i, false, x, ry, rw, 76);
                face(inv.worldOwnerUuid(), x + 14, ry + 10, 56);
                List<ClickableWidget> bs = new ArrayList<>(KxHost.fieldsOf(rows.get(i), ButtonWidget.class));
                ClickableWidget yes = KxHost.find(bs, "mco.invites.button.accept"), no = KxHost.find(bs, "mco.invites.button.reject");
                float bx = x + rw - 14 - 96;
                if (KxHost.btn("realms-inv-no-" + i, "Reject", bx, ry + 16, 96, 44, false, KxHost.active(no))) KxHost.press(no);
                bx -= 104;
                if (KxHost.btn("realms-inv-yes-" + i, "Accept", bx, ry + 16, 96, 44, true, KxHost.active(yes))) KxHost.press(yes);
                float tx = x + 84, tw = bx - tx - 14;
                Kx.text(Kx.fit(inv.worldName(), tw, 16, 800), tx, ry + 18, 16, 800, 0xFFFFFFFF);
                Kx.text(Kx.fit("By " + inv.worldOwnerName() + " \u00b7 " + RealmsUtil.convertToAgePresentation(inv.date()).getString(), tw, 13, 500), tx, ry + 42, 13, 500, SUB);
            }
            Kx.endScroll();
        }
        Kx.endEnter();
    }

    // ------------------------------------------------------------------ errors, questions, "please wait", Buy a Realm

    /** One card for the small Realms screens: their own title, text and buttons (with vanilla's words), nothing more. */
    private static void card(Screen s, float age) {
        KxHost.background(.45f);
        boolean buy = s instanceof BuyRealmsScreen, busy = s instanceof RealmsLongRunningMcoTaskScreen;
        List<String> texts = new ArrayList<>();
        List<ClickableWidget> buttons = new ArrayList<>(), last = new ArrayList<>();
        if (buy) texts.add(tr("mco.selectServer.popup"));
        else for (Text t : KxHost.fieldsOf(s, Text.class)) say(texts, t);
        for (ClickableWidget b : KxHost.widgets(s)) {
            if (!b.visible) continue;
            if (b instanceof PressableWidget) {
                if (b.getMessage().getString().isBlank()) continue;
                List<String> k = KxHost.keys(b.getMessage());
                (k.contains("gui.back") || k.contains("gui.cancel") || k.contains("gui.no") || k.contains("mco.selectServer.close") ? last : buttons).add(b);
            } else if (!buy && !(b instanceof LoadingWidget)) say(texts, b.getMessage());
        }
        buttons.addAll(last);
        String title = buy ? tr("mco.selectServer.purchase") : s.getTitle().getString().trim();
        if (title.isEmpty()) title = s instanceof RealmsParentalConsentScreen || texts.isEmpty() ? "Minecraft Realms" : texts.get(0);
        texts.remove(title);

        float pad = 26, w = Math.min(560, Kx.W - 48), iw = w - 2 * pad, ts = Kx.sz(14);
        List<String> head = Kx.wrap(title, iw - 10, 20, 700), lines = new ArrayList<>();
        for (String t : texts) lines.addAll(Kx.wrap(t, iw - 10, ts, 500));
        // buttons side by side when every label fits, else under each other
        float bw = (iw - 10 * (buttons.size() - 1)) / Math.max(1, buttons.size());
        boolean stack = buttons.size() > 3;
        for (ClickableWidget b : buttons) stack |= Kx.textW(b.getMessage().getString(), ts, 700) > bw - 24;
        float buttonsH = buttons.isEmpty() ? 0 : stack ? buttons.size() * 58 - 10 : 48;
        float fixed = 2 * pad + head.size() * 28 + (busy ? 26 : 0) + (buttonsH > 0 ? 20 + buttonsH : 0);
        float textH = lines.size() * ts * 1.5f, boxH = Math.min(textH, Math.max(60, Kx.H - 120 - fixed - 12));   // long text scrolls
        float h = fixed + (textH > 0 ? boxH + 12 : 0), x = (Kx.W - w) / 2, y = Math.max(20, (Kx.H - h) / 2 - 20);
        Kx.enter(age, .5f, 12, .97f, x + w / 2, y + h / 2);
        KxHost.panel(x, y, w, h);
        float ix = x + pad, cy = y + pad;
        for (String l : head) { Kx.head(l, ix, cy, 20, 500, 0xFFFFFFFF); cy += 28; }
        if (textH > 0) {
            cy += 12;
            float off = textH > boxH ? Kx.beginScroll("realms-card", ix, cy, iw, boxH, textH) : 0;
            for (int i = 0; i < lines.size(); i++) Kx.text(lines.get(i), ix, cy + i * ts * 1.5f - off, ts, 500, SUB);
            if (textH > boxH) Kx.endScroll();
            cy += boxH;
        }
        if (busy) { KxPaintOver.bar(ix, cy + 20, iw); cy += 26; }
        cy += 20;
        for (int i = 0; i < buttons.size(); i++) {
            ClickableWidget b = buttons.get(i);
            String label = Kx.fit(b.getMessage().getString(), (stack ? iw : bw) - 16, ts, 700);
            if (KxHost.btn("realms-card-" + i, label, stack ? ix : ix + i * (bw + 10), stack ? cy + i * 58 : cy, stack ? iw : bw, 48, false, b.active)) KxHost.press(b);
        }
        Kx.endEnter();
    }

    private static void say(List<String> texts, Text t) {
        String v = t == null ? "" : t.getString().trim();
        if (!v.isEmpty() && !texts.contains(v)) texts.add(v);
    }
}
