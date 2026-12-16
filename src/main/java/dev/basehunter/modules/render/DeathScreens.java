package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.gui.Theme;
import dev.basehunter.mixin.DeathScreenAccessor;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import dev.basehunter.util.KillTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Replaces the vanilla death screen: GTA-style "WASTED", "YOU DIED", glitch, cinematic, arcade game over and minimal.
 * The camera pulls back from your body while it plays, and it shows who killed you, with what, and your stats.
 */
public class DeathScreens extends Module {
    public enum Style { Wasted, YouDied, Glitch, Cinematic, GameOver, Minimal, KO, MissionFailed, Flatline, Shattered, Blackout, Comic, Random }

    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Style> style = sg.add(new EnumSetting.Builder<Style>().name("style")
        .description("Wasted: GTA style. YouDied: dark and slow. Glitch: system failure. Cinematic: letterbox with a killer card. GameOver: arcade with a continue countdown. Minimal: clean. KO: fighting-game knockout. MissionFailed: military. Flatline: heart monitor. Shattered: your screen cracks. Blackout: your eyes close. Comic: BONK! Random: a different one each death.")
        .defaultValue(Style.Wasted).build());
    private final Setting<String> customTitle = sg.add(new StringSetting.Builder().name("custom-title")
        .description("Your own big text (empty = the style's own, like WASTED).").defaultValue("").maxLength(24).build());
    private final Setting<Boolean> deathCam = sg.add(new BoolSetting.Builder().name("death-cam")
        .description("The camera slowly pulls back and up from your body, like GTA.").defaultValue(true).build());
    private final Setting<Double> camDistance = sg.add(new DoubleSetting.Builder().name("death-cam-distance")
        .description("How far the death cam drifts back from your body (blocks).").defaultValue(8).range(4, 20).build());
    private final Setting<Double> camSeconds = sg.add(new DoubleSetting.Builder().name("death-cam-time")
        .description("How long the drift takes (seconds). Longer = slower and smoother.").defaultValue(9).range(3, 20).build());
    private final Setting<Boolean> greyWorld = sg.add(new BoolSetting.Builder().name("grey-world")
        .description("Washes the colour out of the world behind the text.").defaultValue(true).build());
    private final Setting<Boolean> sound = sg.add(new BoolSetting.Builder().name("sound")
        .description("A sound for each style (only you hear it).").defaultValue(true).build());
    private final Setting<Boolean> killer = sg.add(new BoolSetting.Builder().name("show-killer")
        .description("Who killed you, their health and what they hit you with.").defaultValue(true).build());
    private final Setting<Boolean> stats = sg.add(new BoolSetting.Builder().name("show-stats")
        .description("Where you died, how long you were alive and kills this life.").defaultValue(true).build());
    private final Setting<Boolean> hideHud = sg.add(new BoolSetting.Builder().name("hide-hud")
        .description("Hide the hotbar and crosshair while dead.").defaultValue(true).build());
    private final Setting<Boolean> respawnKey = sg.add(new BoolSetting.Builder().name("respawn-key")
        .description("Press R or Space to respawn.").defaultValue(true).build());

    public static DeathScreens INSTANCE;
    private final Random random = new Random();

    public DeathScreens() {
        super(Category.Render, "death-screen", "Custom death screens: GTA-style WASTED, YOU DIED, glitch, cinematic, arcade game over. With a death cam, who killed you and your stats.");
        INSTANCE = this;
    }

    // ---- state for the current death ----
    private DeathScreen screen;          // the death screen this state belongs to
    private long openedAt;
    private double openedNs, lastCamNs;
    private Style current = Style.Wasted;
    private Vec3 deathPos = Vec3.ZERO, camStart;
    private float camYaw, camPitch;
    private String dim = "", killerName, weapon, message = "";
    private float killerHealth = -1;
    private long aliveMs;
    private int livesKills, score;
    private boolean soundPlayed, keyWasDown;
    private int beat;
    private long seed;
    private final List<int[]> buttons = new ArrayList<>(); // x, y, w, h, id
    // life tracking
    private long lifeStart;
    private int killsAtStart;
    private Player lastPlayer;

    public static boolean on() { return INSTANCE != null && INSTANCE.isActive(); }
    public static boolean hideHud() { return on() && INSTANCE.hideHud.get() && INSTANCE.screen != null && INSTANCE.mc.gui.screen() == INSTANCE.screen; }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (mc.player == null) return;
        if (mc.player != lastPlayer) { lastPlayer = mc.player; lifeStart = 0; }
        boolean dead = mc.gui.screen() instanceof DeathScreen;
        if (!dead) {
            screen = null;
            if (mc.player.isAlive() && lifeStart == 0) { lifeStart = System.currentTimeMillis(); killsAtStart = KillTracker.kills; }
            return;
        }
        // keys
        if (respawnKey.get() && screen != null && t() > 1.0f) {
            long w = mc.getWindow().handle();
            boolean down = GLFW.glfwGetKey(w, GLFW.GLFW_KEY_R) == 1 || GLFW.glfwGetKey(w, GLFW.GLFW_KEY_SPACE) == 1;
            if (down && !keyWasDown) respawn();
            keyWasDown = down;
        }
        if (screen != null && sound.get() && current == Style.Flatline && t() < titleAt() - 0.2f && ++beat % 13 == 0)
            play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.9f, 0.45f);
        if (screen != null && sound.get() && current == Style.Blackout && t() < titleAt()) {
            beat++;
            int gapTicks = 12 + (int) (t() * 9); // heart slowing down
            if (beat >= gapTicks) { beat = 0; play(SoundEvents.WARDEN_HEARTBEAT, 0.9f - t() * 0.1f, 0.8f); }
        }
        // glitch crackle
        if (screen != null && current == Style.Glitch && sound.get() && t() < 1.4f && random.nextInt(3) == 0)
            play(SoundEvents.NOTE_BLOCK_BIT.value(), 0.5f + random.nextFloat() * 1.5f, 0.35f);
    }

    /** Called when a death screen draws; sets things up the first time. */
    private void begin(DeathScreen s) {
        if (screen == s) return;
        screen = s;
        openedAt = System.currentTimeMillis();
        openedNs = lastCamNs = System.nanoTime() / 1e9;
        camClip = 1;
        soundPlayed = false;
        beat = 0;
        seed = random.nextLong();
        keyWasDown = true; // don't respawn from a key you were already holding
        current = style.get();
        if (current == Style.Random) current = Style.values()[random.nextInt(Style.values().length - 1)];
        deathPos = mc.player.position();
        camStart = mc.gameRenderer.mainCamera().position();
        camYaw = mc.player.getYRot();
        camPitch = mc.player.getXRot();
        dim = Dims.name(mc.level);
        aliveMs = lifeStart == 0 ? 0 : System.currentTimeMillis() - lifeStart;
        livesKills = Math.max(0, KillTracker.kills - killsAtStart);
        lifeStart = 0;
        score = mc.player.getScore();
        message = ((DeathScreenAccessor) s).basehunter$cause() == null ? "" : ((DeathScreenAccessor) s).basehunter$cause().getString();
        findKiller();
    }

    private void findKiller() {
        killerName = null; weapon = null; killerHealth = -1;
        String me = mc.player.getName().getString();
        Player best = null;
        for (Player p : mc.level.players()) {
            String n = p.getName().getString();
            if (p == mc.player || n.equals(me)) continue;
            if (message.contains(n) && (best == null || n.length() > best.getName().getString().length())) best = p;
        }
        if (best != null) {
            killerName = best.getName().getString();
            killerHealth = best.getHealth() + best.getAbsorptionAmount();
            if (!best.getMainHandItem().isEmpty()) weapon = best.getMainHandItem().getHoverName().getString();
            return;
        }
        if (mc.getConnection() != null)
            for (var info : mc.getConnection().getOnlinePlayers()) {
                String n = info.getProfile().name();
                if (!n.equals(me) && message.contains(n)) { killerName = n; return; }
            }
        // mobs: "was slain by Zombie"
        int i = message.indexOf(" by ");
        if (i > 0) {
            String rest = message.substring(i + 4);
            int u = rest.indexOf(" using ");
            killerName = u > 0 ? rest.substring(0, u) : rest;
            if (u > 0) weapon = rest.substring(u + 7).replace("[", "").replace("]", "");
        }
    }

    private float t() { return (System.currentTimeMillis() - openedAt) / 1000f; }

    private void play(SoundEvent s, float pitch, float vol) {
        mc.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, vol));
    }

    private void playSting() {
        if (soundPlayed || !sound.get()) return;
        soundPlayed = true;
        switch (current) {
            case Wasted -> { play(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 0.5f, 1f); play(SoundEvents.BELL_BLOCK, 0.5f, 0.7f); play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.5f, 0.9f); }
            case YouDied -> { play(SoundEvents.BELL_RESONATE, 0.6f, 0.8f); play(SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), 0.5f, 0.6f); }
            case Glitch -> play(SoundEvents.BEACON_DEACTIVATE, 1.4f, 0.8f);
            case Cinematic -> { play(SoundEvents.WARDEN_HEARTBEAT, 0.8f, 1f); play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 0.7f); }
            case GameOver -> { play(SoundEvents.NOTE_BLOCK_BIT.value(), 1.0f, 0.6f); play(SoundEvents.NOTE_BLOCK_BIT.value(), 0.75f, 0.6f); }
            case KO -> { play(SoundEvents.GENERIC_EXPLODE.value(), 1.3f, 0.6f); play(SoundEvents.PLAYER_ATTACK_CRIT, 0.6f, 1f); play(SoundEvents.ANVIL_LAND, 0.7f, 0.5f); }
            case MissionFailed -> { play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.5f, 1f); play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 0.8f); play(SoundEvents.BEACON_DEACTIVATE, 0.6f, 0.7f); }
            case Flatline -> play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.9f, 0.7f);
            case Shattered -> { play(SoundEvents.GLASS_BREAK, 0.8f, 1f); play(SoundEvents.GLASS_BREAK, 0.6f, 0.8f); }
            case Blackout -> play(SoundEvents.WARDEN_HEARTBEAT, 0.6f, 1f);
            case Comic -> { play(SoundEvents.ANVIL_LAND, 1.8f, 0.6f); play(SoundEvents.NOTE_BLOCK_BELL.value(), 0.6f, 0.6f); play(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1f, 1f); }
            default -> play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.5f);
        }
    }

    /** When the big title appears, per style (seconds). */
    private float titleAt() {
        return switch (current) { case Wasted -> 1.1f; case YouDied -> 0.7f; case Glitch -> 0.15f; case Cinematic -> 0.6f; case GameOver -> 0.4f; case KO -> 0.25f; case MissionFailed -> 0.5f; case Flatline -> 1.9f; case Shattered -> 0.05f; case Blackout -> 2.6f; case Comic -> 0.2f; default -> 0.3f; };
    }

    /** When the info and buttons fade in (seconds). */
    private float infoAt() { return titleAt() + (current == Style.YouDied ? 1.6f : 0.9f); }

    private String title() {
        if (!customTitle.get().isBlank()) return customTitle.get();
        return switch (current) {
            case Wasted -> "WASTED";
            case YouDied -> "YOU DIED";
            case Glitch -> "FATAL ERROR";
            case Cinematic -> "ELIMINATED";
            case GameOver -> "GAME OVER";
            case KO -> "K.O.";
            case MissionFailed -> "MISSION FAILED";
            case Flatline -> "FLATLINE";
            case Shattered -> "SHATTERED";
            case Blackout -> "you blacked out";
            case Comic -> "BONK!";
            default -> "You died";
        };
    }

    // ---- drawing ----

    public static boolean background(DeathScreen s, GuiGraphicsExtractor g, int w, int h) {
        if (!on()) return false;
        INSTANCE.begin(s);
        INSTANCE.drawBackground(g, w, h);
        return true;
    }

    public static boolean render(DeathScreen s, GuiGraphicsExtractor g, int w, int h, int mx, int my) {
        if (!on()) return false;
        INSTANCE.begin(s);
        INSTANCE.draw(g, w, h, mx, my);
        return true;
    }

    private void drawBackground(GuiGraphicsExtractor g, int w, int h) {
        float t = t();
        float a = Mth.clamp(t / 1.0f, 0, 1);
        if (greyWorld.get()) {
            // a grey wash plus a slight darken reads as "colour drained out"
            g.fill(0, 0, w, h, Theme.alpha(0xFF6E6E6E, 0.42f * a));
            g.fill(0, 0, w, h, Theme.alpha(0xFF000000, 0.18f * a));
        }
        switch (current) {
            case YouDied -> g.fill(0, 0, w, h, Theme.alpha(0xFF000000, 0.35f * a));
            case GameOver -> g.fill(0, 0, w, h, Theme.alpha(0xFF000000, 0.65f * a));
            case Minimal -> g.fill(0, 0, w, h, Theme.alpha(0xFF000000, 0.45f * a));
            case Glitch -> g.fill(0, 0, w, h, Theme.alpha(0xFF001018, 0.45f * a));
            case MissionFailed -> g.fill(0, 0, w, h, Theme.alpha(0xFF0A0F08, 0.45f * a));
            case Flatline -> g.fill(0, 0, w, h, Theme.alpha(0xFF000805, 0.55f * a));
            case KO -> g.fill(0, 0, w, h, Theme.alpha(0xFF200000, 0.3f * a));
            default -> {}
        }
        // vignette
        int vh = h / 3;
        g.fillGradient(0, 0, w, vh, Theme.alpha(0xFF000000, 0.55f * a), 0);
        g.fillGradient(0, h - vh, w, h, 0, Theme.alpha(0xFF000000, 0.55f * a));
    }

    private void draw(GuiGraphicsExtractor g, int w, int h, int mx, int my) {
        Font font = mc.font;
        float t = t();
        float tt = t - titleAt();
        if (tt >= 0) playSting();
        int cy = (int) (h * 0.38f);
        switch (current) {
            case Wasted -> drawWasted(g, font, w, h, cy, tt);
            case YouDied -> drawYouDied(g, font, w, cy, tt);
            case Glitch -> drawGlitch(g, font, w, h, cy, t, tt);
            case Cinematic -> drawCinematic(g, font, w, h, t, tt);
            case GameOver -> drawGameOver(g, font, w, cy, t, tt);
            case KO -> drawKO(g, font, w, h, cy, tt);
            case MissionFailed -> drawMissionFailed(g, font, w, h, cy, tt);
            case Flatline -> drawFlatline(g, font, w, h, cy, t, tt);
            case Shattered -> drawShattered(g, font, w, h, cy, tt);
            case Blackout -> drawBlackout(g, font, w, h, cy, t, tt);
            case Comic -> drawComic(g, font, w, h, cy, tt);
            default -> drawMinimal(g, font, w, cy, tt);
        }
        float ia = Mth.clamp((t - infoAt()) / 0.5f, 0, 1);
        if (ia > 0) drawInfo(g, font, w, h, mx, my, ia);
    }

    /** Big text centred on (cx, cy). */
    private void big(GuiGraphicsExtractor g, Font font, String s, float cx, float cy, float scale, int color, int spacing, boolean outline) {
        int tw = width(font, s, spacing);
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(scale, scale);
        float x0 = -tw / 2f, y0 = -4f;
        if (outline) {
            int oc = (color & 0xFF000000) | 0x000000;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++)
                if (dx != 0 || dy != 0) spaced(g, font, s, x0 + dx * 0.6f, y0 + dy * 0.6f, oc, spacing);
        }
        spaced(g, font, s, x0, y0, color, spacing);
        g.pose().popMatrix();
    }

    private int width(Font font, String s, int spacing) { return font.width(s) + Math.max(0, s.length() - 1) * spacing; }

    private void spaced(GuiGraphicsExtractor g, Font font, String s, float x, float y, int color, int spacing) {
        if (spacing == 0) {
            g.pose().pushMatrix(); g.pose().translate(x, y); g.text(font, s, 0, 0, color, false); g.pose().popMatrix();
            return;
        }
        float cx = x;
        for (int i = 0; i < s.length(); i++) {
            String c = String.valueOf(s.charAt(i));
            g.pose().pushMatrix(); g.pose().translate(cx, y); g.text(font, c, 0, 0, color, false); g.pose().popMatrix();
            cx += font.width(c) + spacing;
        }
    }

    private static float backOut(float x) { x = Mth.clamp(x, 0, 1); float c = 1.7f, c3 = c + 1, y = x - 1; return 1 + c3 * y * y * y + c * y * y; }
    private static float ease(float x) { x = Mth.clamp(x, 0, 1); return 1 - (1 - x) * (1 - x) * (1 - x); }

    private void drawWasted(GuiGraphicsExtractor g, Font font, int w, int h, int cy, float tt) {
        if (tt < 0) return;
        float band = ease(tt / 0.25f);
        int bh = Math.round(26 * band);
        g.fillGradient(0, cy - bh, w, cy, 0, Theme.alpha(0xFF000000, 0.75f));
        g.fillGradient(0, cy, w, cy + bh, Theme.alpha(0xFF000000, 0.75f), 0);
        g.fill(0, cy - bh / 2, w, cy + bh / 2, Theme.alpha(0xFF000000, 0.45f * band));
        // pops in big and settles
        float s = 4.2f + 0.7f * (1 - ease(tt / 0.35f));
        float a = ease(tt / 0.2f);
        big(g, font, title(), w / 2f, cy, s, Theme.alpha(0xFFC81E1E, a), 1, true);
    }

    private void drawYouDied(GuiGraphicsExtractor g, Font font, int w, int cy, float tt) {
        if (tt < 0) return;
        float band = ease(tt / 1.2f);
        int bh = 34;
        g.fillGradient(0, cy - bh, w, cy, 0, Theme.alpha(0xFF000000, 0.8f * band));
        g.fillGradient(0, cy, w, cy + bh, Theme.alpha(0xFF000000, 0.8f * band), 0);
        float a = ease(tt / 1.8f);
        float s = 3.4f + 0.35f * Math.min(1f, tt / 6f); // slow creep
        big(g, font, title(), w / 2f, cy, s, Theme.alpha(0xFFA51515, a), 3, false);
    }

    private void drawGlitch(GuiGraphicsExtractor g, Font font, int w, int h, int cy, float t, float tt) {
        // scanlines
        for (int y = 0; y < h; y += 3) g.fill(0, y, w, y + 1, 0x16000000);
        boolean burst = t < 1.2f || (System.currentTimeMillis() / 90) % 23 == 0;
        if (burst) {
            for (int i = 0; i < 7; i++) {
                int y = random.nextInt(h), bh = 2 + random.nextInt(10), off = random.nextInt(40) - 20;
                g.fill(Math.max(0, off), y, Math.min(w, w + off), y + bh, random.nextBoolean() ? 0x2200FFFF : 0x22FF0040);
            }
        }
        if (tt < 0) return;
        float jx = burst ? (random.nextFloat() - 0.5f) * 6 : 0, jy = burst ? (random.nextFloat() - 0.5f) * 3 : 0;
        float split = burst ? 2.5f : 0.9f;
        String s = title();
        big(g, font, s, w / 2f + jx - split, cy + jy, 3.6f, 0xB0FF2050, 1, false);
        big(g, font, s, w / 2f + jx + split, cy + jy, 3.6f, 0xB000E5FF, 1, false);
        big(g, font, s, w / 2f + jx, cy + jy, 3.6f, 0xFFFFFFFF, 1, false);
        String sub = "> process 'player' terminated" + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
        g.text(font, sub, (w - font.width(sub)) / 2, cy + 22, 0xFF7CFFB0, false);
    }

    private void drawCinematic(GuiGraphicsExtractor g, Font font, int w, int h, float t, float tt) {
        int bar = Math.round(h * 0.12f * ease(t / 0.6f));
        g.fill(0, 0, w, bar, 0xFF000000);
        g.fill(0, h - bar, w, h, 0xFF000000);
        if (tt < 0) return;
        float a = ease(tt / 0.4f);
        int x = 28 + Math.round((1 - a) * -20), y = bar + 22;
        g.fill(x, y, x + 3, y + 40, Theme.alpha(0xFFE02424, a));
        g.pose().pushMatrix(); g.pose().translate(x + 10, y); g.pose().scale(2.6f, 2.6f);
        g.text(font, title(), 0, 0, Theme.alpha(0xFFFFFFFF, a), false);
        g.pose().popMatrix();
        String who = killerName == null ? message : "by " + killerName;
        g.text(font, who, x + 10, y + 28, Theme.alpha(0xFFBBBBBB, a), false);
        if (weapon != null) g.text(font, "with " + weapon, x + 10, y + 39, Theme.alpha(0xFF888888, a), false);
    }

    private void drawGameOver(GuiGraphicsExtractor g, Font font, int w, int cy, float t, float tt) {
        if (tt < 0) return;
        boolean blink = tt < 1.2f && ((int) (tt * 6) % 2 == 1);
        if (!blink) big(g, font, title(), w / 2f, cy, 4f, 0xFFFFFFFF, 2, false);
        int left = 9 - (int) Math.max(0, tt - 0.8f);
        String c = left >= 0 ? "CONTINUE? " + left : ((System.currentTimeMillis() / 400) % 2 == 0 ? "INSERT COIN" : "");
        if (tt > 0.8f) big(g, font, c, w / 2f, cy + 30, 1.6f, left >= 0 ? 0xFFFFD84A : 0xFFFF5050, 1, false);
        String sc = String.format("SCORE %06d", score);
        g.text(font, sc, (w - font.width(sc)) / 2, 12, 0xFFFFFFFF, false);
    }

    private void drawMinimal(GuiGraphicsExtractor g, Font font, int w, int cy, float tt) {
        if (tt < 0) return;
        float a = ease(tt / 0.6f);
        big(g, font, title(), w / 2f, cy + (1 - a) * 6, 2.4f, Theme.alpha(0xFFFFFFFF, a), 0, false);
    }

    // ---- the newer styles ----

    /** 1px-ish line made of small fills. */
    private static void line(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int color, int th) {
        float dx = x1 - x0, dy = y1 - y0;
        int n = (int) Math.max(Math.abs(dx), Math.abs(dy));
        if (n == 0) return;
        // draw runs instead of single pixels where the line is mostly flat or mostly steep
        if (Math.abs(dx) >= Math.abs(dy)) {
            int runStart = 0; int lastY = Math.round(y0);
            for (int i = 1; i <= n; i++) {
                int y = Math.round(y0 + dy * i / n);
                if (y != lastY || i == n) {
                    int xa = Math.round(x0 + dx * runStart / n), xb = Math.round(x0 + dx * i / n);
                    g.fill(Math.min(xa, xb), lastY, Math.max(xa, xb) + 1, lastY + th, color);
                    runStart = i; lastY = y;
                }
            }
        } else {
            int runStart = 0; int lastX = Math.round(x0);
            for (int i = 1; i <= n; i++) {
                int x = Math.round(x0 + dx * i / n);
                if (x != lastX || i == n) {
                    int ya = Math.round(y0 + dy * runStart / n), yb = Math.round(y0 + dy * i / n);
                    g.fill(lastX, Math.min(ya, yb), lastX + th, Math.max(ya, yb) + 1, color);
                    runStart = i; lastX = x;
                }
            }
        }
    }

    /** Fighting-game knockout: white impact flash, screen shake, speed lines, the K.O. slams in. */
    private void drawKO(GuiGraphicsExtractor g, Font font, int w, int h, int cy, float tt) {
        if (tt < 0) return;
        float flash = 1 - ease(tt / 0.25f);
        if (flash > 0) g.fill(0, 0, w, h, Theme.alpha(0xFFFFFFFF, 0.85f * flash));
        float shake = Math.max(0, 1 - tt / 0.6f);
        float sx = (random.nextFloat() - 0.5f) * 14 * shake, sy = (random.nextFloat() - 0.5f) * 10 * shake;
        // speed lines from the edges toward the centre
        Random r = new Random(seed);
        float la = Math.max(0.15f, 1 - tt / 1.2f);
        for (int i = 0; i < 40; i++) {
            double ang = r.nextDouble() * Math.PI * 2;
            float r0 = Math.max(w, h) * 0.75f, r1 = r0 * (0.45f + r.nextFloat() * 0.25f);
            float cx = w / 2f + sx, ccy = cy + sy;
            line(g, cx + (float) Math.cos(ang) * r0, ccy + (float) Math.sin(ang) * r0, cx + (float) Math.cos(ang) * r1, ccy + (float) Math.sin(ang) * r1,
                Theme.alpha(0xFFFFFFFF, 0.35f * la), 1);
        }
        float s = 5.4f + 3.5f * (1 - backOut(tt / 0.18f));
        // red stroke behind, yellow face, sharp black edge
        big(g, font, title(), w / 2f + sx + 2, cy + sy + 2, s, 0xFF7A0000, 2, false);
        big(g, font, title(), w / 2f + sx, cy + sy, s, 0xFFFFD21F, 2, true);
        if (tt > 0.5f) {
            float a = ease((tt - 0.5f) / 0.4f);
            String sub = killerName == null ? "KNOCKED OUT" : killerName.toUpperCase() + " WINS";
            big(g, font, sub, w / 2f, cy + 32, 1.5f, Theme.alpha(0xFFFFFFFF, a), 1, true);
        }
    }

    /** Military debrief: a slim panel slides in, stencil-style title, a radio line types itself out. */
    private void drawMissionFailed(GuiGraphicsExtractor g, Font font, int w, int h, int cy, float tt) {
        if (tt < 0) return;
        float a = ease(tt / 0.5f);
        int tw = Math.round(width(font, title(), 2) * 2.6f) + 48;
        int pw = Math.round(Math.max(tw, font.width("\"We'll get 'em next time.\"") + 48) * a), x0 = (w - pw) / 2;
        g.fill(x0, cy - 24, x0 + pw, cy + 24, Theme.alpha(0xFF101410, 0.82f));
        g.fill(x0, cy - 24, x0 + pw, cy - 23, Theme.alpha(0xFFB8C29A, 0.8f * a));
        g.fill(x0, cy + 23, x0 + pw, cy + 24, Theme.alpha(0xFFB8C29A, 0.8f * a));
        // corner ticks
        int tk = 6;
        g.fill(x0, cy - 24, x0 + 1, cy - 24 + tk, Theme.alpha(0xFFB8C29A, a)); g.fill(x0 + pw - 1, cy - 24, x0 + pw, cy - 24 + tk, Theme.alpha(0xFFB8C29A, a));
        g.fill(x0, cy + 24 - tk, x0 + 1, cy + 24, Theme.alpha(0xFFB8C29A, a)); g.fill(x0 + pw - 1, cy + 24 - tk, x0 + pw, cy + 24, Theme.alpha(0xFFB8C29A, a));
        if (tt > 0.25f) {
            float ta = ease((tt - 0.25f) / 0.3f);
            big(g, font, title(), w / 2f, cy - 5, 2.6f, Theme.alpha(0xFFE04A3A, ta), 2, false);
        }
        String radio = "\"We'll get 'em next time.\"";
        int n = (int) Mth.clamp((tt - 0.8f) * 30, 0, radio.length());
        if (n > 0) {
            String part = radio.substring(0, n) + (n < radio.length() || (System.currentTimeMillis() / 400) % 2 == 0 ? "_" : " ");
            g.text(font, part, (w - font.width(radio)) / 2, cy + 13, 0xFFB8C29A, false);
        }
        String hdr = "// DEBRIEF  " + dim.toUpperCase();
        if (tt > 0.4f) g.text(font, hdr, x0 + 4, cy - 34, Theme.alpha(0xFF8A9470, a), false);
    }

    /** Heart monitor: the trace beeps along, then goes flat with one long tone. */
    private void drawFlatline(GuiGraphicsExtractor g, Font font, int w, int h, int cy, float t, float tt) {
        int base = cy - 2;
        // grid
        for (int x = 0; x < w; x += 16) g.fill(x, base - 60, x + 1, base + 40, 0x1400FF80);
        for (int y = base - 60; y <= base + 40; y += 16) g.fill(0, y, w, y + 1, 0x1400FF80);
        float flatAt = titleAt();
        float speed = w * 0.9f / flatAt;              // px per second, reaches the flat point at titleAt
        float head = t * speed;
        float flatX = w * 0.62f;
        float prevY = base;
        for (int x = 0; x < Math.min(w, (int) head); x += 2) {
            float y = base;
            if (x < flatX) {
                float ph = (x % 90) / 90f;           // one beat every 90px
                if (ph > 0.40f && ph < 0.44f) y = base - 4 * (ph - 0.40f) / 0.04f;
                else if (ph >= 0.44f && ph < 0.48f) y = base - 4 + 40 * (ph - 0.44f) / 0.04f - 36;
                else if (ph >= 0.48f && ph < 0.52f) y = base - 40 + 52 * (ph - 0.48f) / 0.04f;
                else if (ph >= 0.52f && ph < 0.56f) y = base + 12 - 12 * (ph - 0.52f) / 0.04f;
                else if (ph >= 0.66f && ph < 0.76f) y = base - 6 * (float) Math.sin((ph - 0.66f) / 0.10f * Math.PI);
            }
            float age = (head - x) / speed;          // older trace fades like phosphor
            float fa = x >= flatX ? 1 : Mth.clamp(1 - age / 2.2f, 0.25f, 1);
            line(g, x - 2, prevY, x, y, Theme.alpha(0xFF39FF88, fa), 2);
            prevY = y;
        }
        // glowing head dot
        if (head < w) g.fill((int) head - 2, (int) prevY - 2, (int) head + 2, (int) prevY + 2, 0xFFCFFFE0);
        if (tt >= 0) {
            float a = ease(tt / 0.4f);
            float pulse = 0.75f + 0.25f * (float) Math.sin(tt * 4);
            big(g, font, title(), w / 2f, cy + 26, 2.6f, Theme.alpha(0xFF39FF88, a * pulse), 3, false);
        }
        String bpm = tt >= 0 ? "BPM  --" : "BPM  " + (int) Math.max(30, 110 - t * 40);
        g.text(font, bpm, w - 70, base - 56, 0xFF39FF88, false);
    }

    /** Your screen cracks from the point of impact. */
    private void drawShattered(GuiGraphicsExtractor g, Font font, int w, int h, int cy, float tt) {
        if (tt < 0) return;
        Random r = new Random(seed);
        float ix = w * (0.35f + r.nextFloat() * 0.3f), iy = h * (0.3f + r.nextFloat() * 0.25f);
        float grow = ease(tt / 0.18f);
        float maxR = (float) Math.hypot(w, h);
        // radial cracks: jagged, branching
        int rays = 16;
        float[] ang = new float[rays];
        for (int i = 0; i < rays; i++) ang[i] = (float) (i * Math.PI * 2 / rays + (r.nextFloat() - 0.5f) * 0.35f);
        for (int i = 0; i < rays; i++) {
            float a = ang[i], x = ix, y = iy, len = maxR * (0.35f + r.nextFloat() * 0.5f) * grow;
            float done = 0;
            while (done < len) {
                float seg = 12 + r.nextFloat() * 26;
                a += (r.nextFloat() - 0.5f) * 0.45f;
                float nx = x + (float) Math.cos(a) * seg, ny = y + (float) Math.sin(a) * seg;
                line(g, x, y, nx, ny, 0xCCFFFFFF, done < 40 ? 2 : 1);
                line(g, x + 1, y + 1, nx + 1, ny + 1, 0x55000000, 1); // shadow side of the crack
                if (r.nextFloat() < 0.18f) { // little branch
                    float ba = a + (r.nextBoolean() ? 0.7f : -0.7f), bl = 10 + r.nextFloat() * 30;
                    line(g, nx, ny, nx + (float) Math.cos(ba) * bl, ny + (float) Math.sin(ba) * bl, 0x99FFFFFF, 1);
                }
                x = nx; y = ny; done += seg;
            }
        }
        // concentric rings joining the rays near the impact
        for (int ring = 1; ring <= 3; ring++) {
            float rr = ring * 26 * grow * (0.8f + r.nextFloat() * 0.4f);
            for (int i = 0; i < rays; i++) {
                if (r.nextFloat() < 0.3f) continue;
                float a0 = ang[i], a1 = ang[(i + 1) % rays] + (i == rays - 1 ? (float) Math.PI * 2 : 0);
                float j0 = rr * (0.85f + r.nextFloat() * 0.3f), j1 = rr * (0.85f + r.nextFloat() * 0.3f);
                line(g, ix + (float) Math.cos(a0) * j0, iy + (float) Math.sin(a0) * j0, ix + (float) Math.cos(a1) * j1, iy + (float) Math.sin(a1) * j1, 0xAAFFFFFF, 1);
            }
        }
        // impact point
        g.fill((int) ix - 3, (int) iy - 3, (int) ix + 3, (int) iy + 3, 0xEEFFFFFF);
        if (tt > 0.35f) {
            float a = ease((tt - 0.35f) / 0.4f);
            big(g, font, title(), w / 2f, cy, 3.4f, Theme.alpha(0xFFFFFFFF, a), 4, true);
        }
    }

    /** Your eyes close: lids drift shut, open a crack, then close for good. */
    private void drawBlackout(GuiGraphicsExtractor g, Font font, int w, int h, int cy, float t, float tt) {
        // how closed the eyes are over time (0 open, 1 shut), eased between keys
        float[] kt = {0f, 0.7f, 1.1f, 1.7f, 2.1f, 2.6f};
        float[] kv = {0f, 0.62f, 0.35f, 0.85f, 0.7f, 1f};
        float c = 1;
        for (int i = 0; i < kt.length - 1; i++)
            if (t < kt[i + 1]) { float f = (t - kt[i]) / (kt[i + 1] - kt[i]); f = f * f * (3 - 2 * f); c = kv[i] + (kv[i + 1] - kv[i]) * f; break; }
        int lid = Math.round(h / 2f * c);
        int soft = 40;
        g.fill(0, 0, w, lid, 0xFF000000);
        g.fill(0, h - lid, w, h, 0xFF000000);
        g.fillGradient(0, lid, w, lid + soft, 0xFF000000, 0);
        g.fillGradient(0, h - lid - soft, w, h - lid, 0, 0xFF000000);
        // dark red tint as you fade
        g.fill(0, 0, w, h, Theme.alpha(0xFF300000, 0.35f * Math.min(1, t / 2f)));
        if (tt >= 0) {
            float a = ease(tt / 1.2f);
            big(g, font, title(), w / 2f, cy, 2.2f, Theme.alpha(0xFFB0B0B0, a), 2, false);
            if (tt > 0.8f) {
                String sub = "you lost " + (score > 0 ? score + " XP and " : "") + "everything you were carrying";
                g.text(font, sub, (w - font.width(sub)) / 2, cy + 16, Theme.alpha(0xFF707070, ease((tt - 0.8f) / 0.8f)), false);
            }
        }
    }

    /** Comic panel: halftone dots, a jagged burst, and a tilted BONK! */
    private void drawComic(GuiGraphicsExtractor g, Font font, int w, int h, int cy, float tt) {
        if (tt < 0) return;
        float a = ease(tt / 0.15f);
        // halftone dots, bigger toward the edges
        for (int y = 4; y < h; y += 9) for (int x = 4 + ((y / 9) % 2) * 4; x < w; x += 9) {
            float d = (float) Math.hypot((x - w / 2f) / w, (y - cy) / (float) h);
            int r = Math.round(d * 5);
            if (r > 0) g.fill(x - r / 2, y - r / 2, x - r / 2 + r, y - r / 2 + r, Theme.alpha(0xFFE8452C, 0.35f * a));
        }
        // burst: alternating long and short spikes
        float pop = backOut(tt / 0.25f);
        int spikes = 22;
        float cx = w / 2f;
        Random r = new Random(seed);
        for (int i = 0; i < spikes * 2; i++) {
            double an = i * Math.PI / spikes;
            float len = (i % 2 == 0 ? 95 : 62) * pop * (0.9f + r.nextFloat() * 0.2f);
            for (int k = -3; k <= 3; k++)
                line(g, cx, cy, cx + (float) Math.cos(an + k * 0.012) * len * 1.25f, cy + (float) Math.sin(an + k * 0.012) * len * 0.8f, 0xFFFFE14A, 1);
        }
        for (int i = 0; i < spikes * 2; i++) {
            double a0 = i * Math.PI / spikes, a1 = (i + 1) * Math.PI / spikes;
            float l0 = (i % 2 == 0 ? 95 : 62) * pop, l1 = ((i + 1) % 2 == 0 ? 95 : 62) * pop;
            line(g, cx + (float) Math.cos(a0) * l0 * 1.25f, cy + (float) Math.sin(a0) * l0 * 0.8f, cx + (float) Math.cos(a1) * l1 * 1.25f, cy + (float) Math.sin(a1) * l1 * 0.8f, 0xFF000000, 2);
        }
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate((float) Math.toRadians(-8 + 3 * (1 - pop)));
        float s = 4.6f * pop;
        // thick black outline, red drop, white-yellow face
        String t = title();
        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++)
            if (dx != 0 || dy != 0) big(g, font, t, dx * 0.9f, dy * 0.9f, s, 0xFF000000, 1, false);
        big(g, font, t, 3, 3, s, 0xFFC62828, 1, false);
        big(g, font, t, 0, 0, s, 0xFFFFF6C8, 1, false);
        g.pose().popMatrix();
        if (tt > 0.45f && killerName != null) {
            String cap = "CAPTION: " + killerName + " strikes again!";
            int cw = font.width(cap) + 12, x0 = 16, y0 = 16;
            g.fill(x0, y0, x0 + cw, y0 + 16, 0xFFFFF3B0);
            Theme.border(g, x0, y0, x0 + cw, y0 + 16, 0xFF000000);
            g.text(font, cap, x0 + 6, y0 + 4, 0xFF000000, false);
        }
    }

    private void drawInfo(GuiGraphicsExtractor g, Font font, int w, int h, int mx, int my, float a) {
        int y = (int) (h * 0.38f) + switch (current) { case Cinematic -> 0; case GameOver, MissionFailed, KO -> 52; case Comic -> 84; case Flatline -> 44; case Blackout -> 30; default -> 34; };
        if (current == Style.Cinematic) y = (int) (h * 0.55f);
        List<String> lines = new ArrayList<>();
        boolean killerLine = killer.get() && killerName != null && current != Style.Cinematic;
        if (!killerLine && (current != Style.Cinematic || killerName == null) && !message.isEmpty()) lines.add(message);
        if (killerLine) {
            String k = "§7killed by §f" + killerName;
            if (killerHealth >= 0) k += String.format(" §c%.1f❤", killerHealth / 2f);
            if (weapon != null) k += " §7with §f" + weapon;
            lines.add(k);
        } else if (killer.get() && current == Style.Cinematic && killerHealth >= 0) {
            lines.add(String.format("§7they had §c%.1f❤ §7left", killerHealth / 2f));
        }
        if (stats.get()) {
            long s = aliveMs / 1000;
            String alive = s >= 3600 ? String.format("%dh %02dm", s / 3600, (s / 60) % 60) : String.format("%d:%02d", s / 60, s % 60);
            lines.add(String.format("§7%s §f%d %d %d  §7alive §f%s  §7kills §f%d", dim, Mth.floor(deathPos.x), Mth.floor(deathPos.y), Mth.floor(deathPos.z), alive, livesKills));
        }
        if (!lines.isEmpty()) {
            // soft backing so the text reads over cracks, bursts and bright worlds
            int lw = 0;
            for (String l : lines) lw = Math.max(lw, font.width(l));
            Theme.rrect(g, (w - lw) / 2 - 8, y - 5, (w + lw) / 2 + 8, y + lines.size() * 11 + 3, 4, Theme.alpha(0xFF000000, 0.45f * a));
        }
        for (String l : lines) {
            g.text(font, l, (w - font.width(l)) / 2, y, Theme.alpha(0xFFE8E8E8, a), true);
            y += 11;
        }
        // buttons
        buttons.clear();
        boolean hard = ((DeathScreenAccessor) screen).basehunter$hardcore();
        int bw = 110, bh = 20, gap = 8, by = Math.max(y + 12, (int) (h * 0.66f));
        if (current == Style.Cinematic) by = h - Math.round(h * 0.12f) - bh - 10;
        int bx = w / 2 - bw - gap / 2;
        boolean ready = t() > Math.max(1.0f, infoAt());
        button(g, font, bx, by, bw, bh, hard ? "Spectate" : "Respawn" + (respawnKey.get() ? " §7[R]" : ""), 0, mx, my, a, ready);
        button(g, font, bx + bw + gap, by, bw, bh, "Title Screen", 1, mx, my, a, ready);
    }

    private void button(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String label, int id, int mx, int my, float a, boolean ready) {
        boolean hover = ready && mx >= x && mx < x + w && my >= y && my < y + h;
        int bg = current == Style.Comic ? 0xFF1A1206 : current == Style.Flatline ? 0xFF001208 : current == Style.Wasted || current == Style.YouDied || current == Style.Blackout ? 0xFF000000 : current == Style.Glitch ? 0xFF001A1A : 0xFF101012;
        Theme.rrect(g, x, y, x + w, y + h, 4, Theme.alpha(bg, (hover ? 0.85f : 0.6f) * a));
        Theme.rborder(g, x, y, x + w, y + h, 4, Theme.alpha(hover ? 0xFFFFFFFF : 0xFF707070, (ready ? 0.7f : 0.25f) * a));
        int c = Theme.alpha(ready ? 0xFFFFFFFF : 0xFF808080, a);
        g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, c, false);
        buttons.add(new int[]{x, y, w, h, id});
    }

    public static boolean click(DeathScreen s, double mx, double my) {
        if (!on()) return false;
        if (INSTANCE.screen != s || INSTANCE.t() < Math.max(1.0f, INSTANCE.infoAt())) return true;
        for (int[] b : INSTANCE.buttons)
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                INSTANCE.mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
                if (b[4] == 0) INSTANCE.respawn();
                else ((DeathScreenAccessor) s).basehunter$exitToTitle();
                return true;
            }
        return true;
    }

    /** Test hook and R key. */
    public void respawn() {
        if (mc.player == null) return;
        mc.player.respawn();
        mc.gui.setScreen(null);
    }

    /** Test hook: which style is showing. */
    public Style currentStyle() { return current; }

    // ---- death cam ----

    /** Camera pose while dead, or null. {x, y, z, yaw, pitch}. */
    public static double[] cameraPose(float pt) {
        if (!on() || !INSTANCE.deathCam.get() || INSTANCE.screen == null || INSTANCE.mc.gui.screen() != INSTANCE.screen) return null;
        return INSTANCE.cam();
    }

    public static boolean cameraActive() {
        return on() && INSTANCE.deathCam.get() && INSTANCE.screen != null && INSTANCE.mc.gui.screen() == INSTANCE.screen;
    }

    private double camClip = 1; // smoothed wall-clip factor, so a wall never makes the camera jump


    private double[] cam() { return poseAt((System.nanoTime() / 1e9) - openedNs); }

    /** Test hook: the body the camera circles. */
    public Vec3 deathBody() { return deathPos.add(0, 0.35, 0); }

    /** The camera at t seconds after death (also a test hook). */
    public double[] poseAt(double t) {
        Vec3 body = deathPos.add(0, 0.35, 0);
        // GTA style: cut straight to a shot behind and above the body, then one slow, steady drift up and back.
        // Ease-out over a long time so it never speeds up or jerks: fastest at the start, settling gently.
        double k = 1 - Math.pow(1 - Mth.clamp(t / camSeconds.get(), 0, 1), 2.2);
        double dist = Mth.lerp(k, 3.2, camDistance.get());
        double ang = Math.toRadians(camYaw + 14 * k);       // a slight turn, barely noticeable
        double elev = Math.toRadians(Mth.lerp(k, 28, 52));  // looking down more as it rises
        Vec3 off = new Vec3(Math.sin(ang) * Math.cos(elev), Math.sin(elev), -Math.cos(ang) * Math.cos(elev)).scale(dist);
        Vec3 want = body.add(off);
        // walls: pull in at once, ease back out slowly, so the camera never pops
        Vec3 eye = body.add(0, 0.4, 0);
        var hit = mc.level.clip(new ClipContext(eye, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        double full = want.distanceTo(eye);
        double target = hit.getType() == HitResult.Type.MISS || full < 0.01 ? 1 : Math.max(0.05, (hit.getLocation().distanceTo(eye) - 0.3) / full);
        double now = System.nanoTime() / 1e9, dt = Mth.clamp(now - lastCamNs, 0, 0.1);
        lastCamNs = now;
        camClip = target < camClip ? target : camClip + (target - camClip) * (1 - Math.exp(-dt * 2.5));
        Vec3 pos = eye.add(want.subtract(eye).scale(camClip));
        Vec3 d = body.subtract(pos);
        double h = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, h));
        return new double[]{pos.x, pos.y, pos.z, yaw, pitch};
    }
}
