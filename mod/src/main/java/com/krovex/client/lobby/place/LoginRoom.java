package com.krovex.client.lobby.place;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One spot on a server, from arriving until the server moves you: is it only the room where one logs in? Knows no texts, only
 * whether a login was asked for and whether you sent one: a login command holds a password, so nothing but its first word is
 * looked at, and not even that is kept. Game thread only.
 */
final class LoginRoom {
    /** In ticks: moved on after a login, asked once more while you click around, moved on by itself, waiting for a login, clicks right after a login that mean nothing. */
    private static final int AFTER = 200, AGAIN = 300, SOON = 600, WAIT = 1200, HASTY = 60;
    /** Walked further than this from where you arrived: then it may have been a portal. */
    private static final double WALKED = 4;
    private static final Pattern PROMPT = Pattern.compile("(?<![\\p{L}\\p{N}./])/((login|register|reg|log|captcha|2fa|totp)(?![\\p{L}\\p{N}])|l\\s+([<\\[({]|pass))|captcha", Pattern.CASE_INSENSITIVE);
    private static final Set<String> LOGIN = Set.of("login", "log", "register", "reg", "captcha", "2fa", "totp", "auth");

    /** Counts the spots of a visit. */
    final int spot;
    private final double x, z;
    private int age, first, last, sent, clicked;
    private boolean asked, typed, acted, walked;

    LoginRoom(int spot, double x, double z) {
        this.spot = spot;
        this.x = x;
        this.z = z;
    }

    /** Does this message of the server ask for a login? {@code /l} only with a password behind it: else it is the way to the lobby. */
    static boolean prompt(String message) { return PROMPT.matcher(message).find(); }

    /** Looks at the first word only. {@code /l} alone is the way to the lobby on many servers. */
    static boolean login(String command) {
        int end = command.indexOf(' ');
        String word = (end < 0 ? command : command.substring(0, end)).toLowerCase(Locale.ROOT);
        word = word.substring(word.indexOf(':') + 1);
        return LOGIN.contains(word) || end > 0 && word.equals("l");
    }

    void tick(double px, double pz) {
        age++;
        if (Math.abs(px - x) > WALKED || Math.abs(pz - z) > WALKED) walked = true;
        if (typed && (age - sent > SOON || late())) {              // logged in and still here: a normal place from now on
            asked = typed = false;
            acted = true;
        }
    }

    /** The server asks for a login. Later on it is more likely somebody talking about it. */
    void ask() {
        if (typed && age - sent > AFTER || !asked && age > SOON) return;
        if (!asked) first = age;
        last = age;
        asked = true;
        typed = false;                                             // a wrong password
    }

    /** {@code word}: the short {@code /l}, which is a login only where one was asked for (elsewhere it is chat with those around you). */
    void command(boolean login, boolean word) {
        if (login && (!word || asked || typed)) {
            typed = true;
            sent = age;
        } else {
            asked = typed = false;
            act();
        }
    }

    /** You clicked, used or hit something. */
    void act() {
        acted = true;
        clicked = age;
    }

    private boolean late() { return acted && clicked - sent > HASTY; }

    /** Asked and not answered. Login rooms ask again and again; a hub that only mentions it does not, and there you click or walk on. */
    private boolean open(int since) { return asked && age - since <= WAIT && !(acted && (walked || age - last > AGAIN)); }

    /** Better not saved yet: you will probably be moved to the real spawn. */
    boolean waiting() { return typed ? age - sent <= AFTER : open(first); }

    /** A login was asked for or sent here lately. */
    boolean sure() { return typed ? age - sent <= AFTER || !walked : open(last); }

    /** The server moves you now: was this only a login room? */
    boolean left() { return sure() || !asked && !typed && !acted && !walked && age <= SOON; }
}
