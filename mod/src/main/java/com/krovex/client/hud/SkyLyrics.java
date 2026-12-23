package com.krovex.client.hud;

import com.krovex.client.KrovexClientMod;
import com.krovex.client.features.Features;
import com.krovex.client.gui.KrovexFontRegistry;
import com.krovex.client.gui.kx.Kx;
import com.krovex.client.music.CoverArt;
import com.krovex.client.music.LrcLyrics;
import com.krovex.client.music.MusicPreferences;
import com.krovex.client.sky.SkyPreset;
import com.krovex.client.sky.SkyRenderer;
import com.krovex.client.visuals.Puddles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The lyrics as big 3D letters hanging in the sky: far away, behind trees and hills, lighting up word by word as they are sung.
 * {@link SkyLyricsScene} decides where everything is, {@link SkyLetters} makes the letters, {@link SkyLyricsRenderer} draws them.
 * <p>
 * Normally drawn right after the world, with the world's depth. With a shader pack (Iris paints over the world at the end), or when
 * that does not work here, the same picture is drawn just before the HUD instead, over everything.
 */
public final class SkyLyrics {
    private SkyLyrics() {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("krovex-client");
    private static SkyLyricsScene scene;
    private static SkyLyricsRenderer renderer;
    private static ExecutorService letters;
    private static boolean noDepth, broken, letterTrouble;        // what does not work here (for this session)

    // ------------------------------------------------------------------ what the game calls

    /** The world (and the storm pass) is finished, the hand is not drawn yet. */
    public static void world(RenderTickCounter ticks) {
        inWorld = false;
        try {
            if (noDepth || broken || shaderPack()) return;
            if (!frame()) return;
            var target = MinecraftClient.getInstance().getFramebuffer();
            renderer.draw(scene, viewProjection(), paint(1), target.getColorAttachmentView(), target.getDepthAttachmentView());
            inWorld = true;
        } catch (RuntimeException | LinkageError e) {
            noDepth = true;
            LOG.warn("Sky lyrics cannot be drawn into the world here, they are drawn over it instead: {}", e.toString());
        }
    }

    private static boolean inWorld;

    /** Just before the HUD: only when {@link #world} could not draw. */
    static void overWorld() {
        if (inWorld || broken || !(noDepth || shaderPack())) return;
        try {
            if (!frame()) return;
            renderer.draw(scene, viewProjection(), paint(.95f), MinecraftClient.getInstance().getFramebuffer().getColorAttachmentView(), null);
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            LOG.warn("Sky lyrics are shown as plain text from now on: {}", e.toString());
        }
    }

    /** The last way out, when this graphics card cannot draw the letters at all: the line being sung as plain text. */
    static void text(DrawContext c) {
        if (!broken || !song()) return;
        int i = lyrics.indexAt((long) time);
        if (i < 0 || lyrics.text(i).isBlank()) return;
        var tr = MinecraftClient.getInstance().textRenderer;
        Text t = KrovexFontRegistry.sized(Text.literal(lyrics.text(i)), true, 16);
        c.drawCenteredTextWithShadow(tr, t, c.getScaledWindowWidth() / 2, c.getScaledWindowHeight() / 7, 0xFF000000 | colour());
    }

    // ------------------------------------------------------------------ an example, to see a look without music

    /** Words made up for this. */
    private static final String EXAMPLE = """
            [00:01.20]Paint the evening on the water
            [00:04.60]Every light a little closer
            [00:08.20]We can write it in the sky tonight, and leave it there for everyone to read
            [00:14.40]Letter by letter
            [00:16.80]Until the morning comes
            """;
    private static LrcLyrics example;
    private static long exampleFrom = -1;                          // -1 = off, 0 = starts when the menu is closed

    /** Shows made-up lyrics for a while, as soon as no menu is open. */
    public static void showExample() { exampleFrom = 0; }

    private static boolean example(MinecraftClient client) {
        if (exampleFrom < 0) return false;
        if (exampleFrom == 0) {
            if (client.currentScreen != null) return false;
            exampleFrom = System.currentTimeMillis();
        }
        if (System.currentTimeMillis() - exampleFrom > 21_500) { exampleFrom = -1; return false; }
        if (example == null) example = LrcLyrics.parse(EXAMPLE);
        return true;
    }

    // ------------------------------------------------------------------ the song

    private static LrcLyrics lyrics;
    private static double time;                                    // where the song is (ms), without the little jumps of the music app
    private static long timeAt, pausedAt;
    private static float alpha;

    /** Finds the song and moves its clock. False = nothing to show at all. */
    private static boolean song() {
        var client = MinecraftClient.getInstance();
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        long now = System.nanoTime();
        float dt = timeAt == 0 ? 0 : Math.min(.1f, (now - timeAt) / 1e9f);
        timeAt = now;
        LrcLyrics found = null;
        boolean playing = true;
        double at = 0;
        if (prefs != null && client.world != null && !client.options.hudHidden) {
            if (example(client)) {
                found = example;
                at = System.currentTimeMillis() - exampleFrom;
            } else if (prefs.enabled() && prefs.skyLyricsEnabled()) {
                var music = KrovexClientMod.spotifyNowPlayingClient();
                var track = music == null ? java.util.Optional.<com.krovex.client.music.SpotifyTrack>empty() : music.currentTrack();
                if (track.isPresent() && track.get().hasTrack()) {
                    found = KrovexClientMod.currentLyrics().filter(l -> !l.isEmpty()).orElse(null);
                    playing = track.get().isPlaying();
                    at = track.get().progressMs();
                }
            }
        }
        if (playing) pausedAt = 0; else if (pausedAt == 0) pausedAt = now;
        boolean show = found != null && (playing || now - pausedAt < 6_000_000_000L);       // a paused line does not hang there for ever
        alpha = Math.clamp(alpha + (show ? dt / .35f : -dt / .6f), 0f, 1f);
        if (found == null && alpha > 0 && lyrics != null && !client.options.hudHidden) { time += dt * 1000; return true; }     // fades out
        if (found == null) {
            if (lyrics != null && scene != null) scene.clear();
            lyrics = null;
            alpha = 0;
            return false;
        }
        if (found != lyrics) { lyrics = found; time = at; }
        if (playing) time += dt * 1000;
        double off = at - time;
        time = Math.abs(off) > 350 ? at : time + off * Math.min(1, dt * 1.5);
        return alpha > 0;
    }

    // ------------------------------------------------------------------ one frame

    private static float day = -1, covered, through = .3f;

    private static boolean frame() {
        if (!song()) return false;
        var client = MinecraftClient.getInstance();
        if (scene == null) {
            scene = new SkyLyricsScene();
            scene.maker = SkyLyrics::make;
            renderer = new SkyLyricsRenderer();
        }
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        Matrix4f view = Puddles.viewMatrix(), projection = Puddles.projectionMatrix();
        // looking straight up or down the way ahead has no direction: then it comes from the way to the right
        boolean pole = view.m02() * view.m02() + view.m22() * view.m22() < 1e-4f;
        float yaw = (float) (pole ? Math.atan2(view.m20(), view.m00()) : Math.atan2(-view.m02(), view.m22())), pitch = (float) Math.asin(Math.clamp(-view.m12(), -1f, 1f));
        // the shape of the view as it is drawn (also when something stretches it), but its size from the settings: zooming must zoom in on the text
        Vector4f row = new Vector4f();
        float wide = 1 / Math.max(1e-3f, length(projection.getRow(0, row))), tall = 1 / Math.max(1e-3f, length(projection.getRow(1, row)));
        float tanY = (float) Math.tan(Math.toRadians(Math.clamp(client.options.getFov().getValue(), 30, 120)) / 2), tanX = Math.clamp(tanY * wide / tall, .2f, 4f);
        var at = Puddles.cameraPos();
        float far = Math.clamp(client.options.getClampedViewDistance() * 16f * .75f, 60, 200);
        skyline(client, at.x, at.y, at.z, yaw, far);
        float light = daylight(client);
        day = day < 0 ? light : day + (light - day) * .03f;
        through += ((prefs.skyThrough() ? .30f + .55f * covered : 0) - through) * .05f;
        String font = KrovexFontRegistry.boldFile();
        var look = new SkyLyricsScene.Look(SkyLyricsScene.Style.of(prefs.skyStyle()), prefs.skyScale(), prefs.skyHeight(), prefs.skyGlow(), prefs.skyLetterSpacing() / 28 * .5f,
                prefs.skyFollowView(), font);
        scene.frame(lyrics, (long) time, System.nanoTime() / 1_000_000, look,
                new SkyLyricsScene.Eye(yaw, pitch, tanX, tanY, at.x, at.y, at.z, far, horizon, Kx.reduced()));
        renderer.prepare(scene);
        return true;
    }

    private static float length(Vector4f v) { return (float) Math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z); }

    private static Matrix4f viewProjection() { return Puddles.projectionMatrix().mul(Puddles.viewMatrix()); }

    private static SkyLyricsRenderer.Paint paint(float strength) {
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        return new SkyLyricsRenderer.Paint(colour(), day, prefs.skyGlow(), prefs.skyOutline(), alpha * strength, through);
    }

    /** Theme colour, the player's own, or the strongest colour of the song's cover. */
    private static int colour() {
        MusicPreferences prefs = KrovexClientMod.musicPreferences();
        int c = switch (prefs.skyColour()) {
            case "CUSTOM" -> prefs.skyCustomColour();
            case "COVER" -> { int cover = CoverArt.accent(); yield cover == 0 ? Features.accent() : cover; }
            default -> Features.accent();
        };
        return SkyLyricsRenderer.glowing(c);
    }

    private static void make(SkyLyricsScene.Line line, SkyLyricsScene.Look look) {
        if (letters == null) letters = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "krovex-sky-letters");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 1);
            return t;
        });
        List<String> words = line.pieces.stream().map(SkyLyricsTiming.Piece::text).toList();
        letters.execute(() -> {
            try {
                line.sheet = SkyLetters.make(words, look.font(), look.tracking(), line.index);
            } catch (Throwable e) {
                line.failed = true;
                if (!letterTrouble) LOG.warn("A line of the sky lyrics could not be made into letters: {}", e.toString());
                letterTrouble = true;
            }
        });
    }

    // ------------------------------------------------------------------ the world around

    private static final int COLUMNS = 13;
    private static final float[] RISE = new float[COLUMNS];        // how high the land reaches in some directions ahead (radians)
    private static int column;
    private static float horizon;

    /** Looks how high hills and trees stand in front of the text; one direction a frame, only blocks the game has already loaded. */
    private static void skyline(MinecraftClient client, double x, double y, double z, float yaw, float far) {
        column = (column + 1) % COLUMNS;
        float a = yaw + (column / (COLUMNS - 1f) - .5f) * 1.3f, most = 0;
        double dx = Math.sin(a), dz = -Math.cos(a);
        for (float d = 6; d < far; d += Math.max(3, d * .09f)) {
            int top = client.world.getTopY(Heightmap.Type.MOTION_BLOCKING, MathHelper.floor(x + dx * d), MathHelper.floor(z + dz * d));
            most = Math.max(most, (float) Math.atan2(top - y, d));
        }
        RISE[column] += (most - RISE[column]) * .5f;
        float[] sorted = RISE.clone();
        java.util.Arrays.sort(sorted);
        horizon += (Math.min(.40f, sorted[COLUMNS * 7 / 10]) - horizon) * .03f;
        int hidden = 0;
        for (float r : RISE) if (r > horizon + .14f) hidden++;
        boolean roof = client.world.getTopY(Heightmap.Type.MOTION_BLOCKING, MathHelper.floor(x), MathHelper.floor(z)) > y + 1;
        covered += (Math.max(roof ? .9f : 0, Math.min(1, hidden / (COLUMNS * .6f))) - covered) * .04f;
    }

    /** 0 = the sky is dark, 1 = it is bright (then the letters need dark edges instead of light). */
    private static float daylight(MinecraftClient client) {
        float storm = 1 - .6f * Puddles.storm();
        SkyPreset preset = SkyRenderer.activeCustom();
        if (preset != null) return day(SkyRenderer.previewColors(preset.kind())) * storm;
        if (!client.world.getDimension().hasSkyLight() || client.world.getDimension().hasCeiling()) return 0;
        long t = client.world.getTimeOfDay() % 24000L;
        return (float) Math.clamp(Math.cos((t - 6000L) / 24000.0 * 2 * Math.PI) * 2.2 + .6, 0, 1) * storm;
    }

    /** From the colours at the top, in the middle and at the horizon. */
    static float day(int... colours) {
        float sum = 0;
        for (int c : colours) sum += (.299f * (c >> 16 & 255) + .587f * (c >> 8 & 255) + .114f * (c & 255)) / 255;
        float t = Math.clamp((sum / colours.length - .26f) / .26f, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    private static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");
    private static Object iris;
    private static Method irisInUse;

    /** True while an Iris shader pack draws the world. */
    private static boolean shaderPack() {
        if (!IRIS) return false;
        try {
            if (irisInUse == null) {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                iris = api.getMethod("getInstance").invoke(null);
                irisInUse = api.getMethod("isShaderPackInUse");
            }
            return Boolean.TRUE.equals(irisInUse.invoke(iris));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return false;
        }
    }
}
