package com.krovex.client.features.world;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.http.HttpResponse;

/** Invites a mutual friend to the world this player hosts right now. */
public final class WorldInvite {
    private WorldInvite() {}

    /** POST /invite. Blocks, so call it off the game thread. Returns "" when sent, else a plain reason. */
    public static String send(String base, String token, String toUuid, String worldName) {
        JsonObject o = new JsonObject();
        o.addProperty("to", WorldLine.bare(toUuid));
        o.addProperty("name", worldName == null ? "" : worldName);
        HttpResponse<String> r;
        try {
            r = WorldLine.post(base, "/invite", token, o.toString());
        } catch (IOException e) {
            return WorldLine.NO_CONNECTION;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return WorldLine.NO_CONNECTION;
        }
        String why = r.headers().firstValue("x-krovex-error").orElse("");
        if (r.statusCode() == 200) return "";
        if (why.equals("slow down")) return "You sent a lot of messages. Wait a minute and try again.";
        if (why.equals("friend has offline account")) return "This friend plays without a Microsoft account and can't join.";
        if (why.equals("not friends")) return "You can only invite friends who also added you.";
        if (why.equals("no world open")) return "Your world is not open for friends right now.";
        return WorldLine.words(new WorldLine.Refused(r.statusCode(), why));
    }
}
