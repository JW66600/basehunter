package dev.basehunter.modules.fun;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import net.minecraft.client.CameraType;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * Hold the emote key to open a wheel, point at an emote and let go. Twerk uses real crouching,
 * so everyone on the server sees it. The other emotes move your model, which only you (and anyone
 * else running Base Hunter) can see, because vanilla servers don't send arm poses.
 */
public class Emotes extends Module {
    public enum Emote {
        Twerk("Twerk", "everyone sees it"), Wave("Wave", null), Dab("Dab", null), Floss("Floss", null),
        Disco("Disco", null), Cheer("Cheer", null), Clap("Clap", null), HeadBang("Head Bang", null),
        Chicken("Chicken", null), JumpingJacks("Jumping Jacks", null), TPose("T-Pose", null), Zombie("Zombie", null),
        Salute("Salute", null), Facepalm("Facepalm", null), Shrug("Shrug", null), Swim("Air Swim", null),
        // page 2
        Bow("Bow", null), Flex("Flex", null), Robot("Robot", null), Point("Point", null),
        Laugh("Laugh", null), FistPump("Fist Pump", null), Kick("Kick Dance", null), Rain("Make It Rain", null);
        public static final int PAGE = 16;
        public final String title, note;
        Emote(String t, String n) { title = t; note = n; }
    }

    private final SettingGroup sg = settings.getDefaultGroup();
    public final KeybindSetting wheelKey = sg.add(new KeybindSetting.Builder().name("wheel-key")
        .description("Hold to open the emote wheel, point at an emote and let go.").defaultValue(org.lwjgl.glfw.GLFW.GLFW_KEY_B).build());
    private final Setting<Boolean> thirdPerson = sg.add(new BoolSetting.Builder().name("third-person")
        .description("Switch to the front camera while emoting so you can watch.").defaultValue(true).build());
    private final Setting<Boolean> stopOnMove = sg.add(new BoolSetting.Builder().name("stop-when-moving")
        .description("Walking or jumping ends the emote.").defaultValue(true).build());
    private final Setting<Integer> duration = sg.add(new IntSetting.Builder().name("duration")
        .description("Seconds an emote lasts. 0 = until you stop it.").defaultValue(0).range(0, 60).build());
    private final Setting<Boolean> share = sg.add(new BoolSetting.Builder().name("share-emotes")
        .description("Let other Base Hunter players see your emotes (works on any server, normal players see nothing).").defaultValue(true).build());
    private final Setting<Boolean> showOthers = sg.add(new BoolSetting.Builder().name("show-others")
        .description("Animate other Base Hunter players when they emote.").defaultValue(true).build());
    private final Setting<Boolean> sounds = sg.add(new BoolSetting.Builder().name("sounds")
        .description("Emote sounds and dance beats. Only you hear them.").defaultValue(true).build());
    private final Setting<Integer> comboSeconds = sg.add(new IntSetting.Builder().name("combo-seconds")
        .description("How long each emote in a combo plays.").defaultValue(4).range(1, 30).build());
    private final Setting<Integer> twerkSpeed = sg.add(new IntSetting.Builder().name("twerk-speed")
        .description("Crouches per second while twerking.").defaultValue(5).range(1, 10).build());

    private Emote playing;
    private final java.util.ArrayDeque<Emote> combo = new java.util.ArrayDeque<>();
    private int ticks;
    private CameraType oldCamera;
    private double startX, startZ;

    public Emotes() {
        super(Category.Misc, "emotes", "Hold B for an emote wheel: twerk, wave, dab, floss and more. Other Base Hunter players see your emotes; twerk shows for everyone.");
        enabledByDefault = true;
    }

    public static Emotes get() { return Modules.get().get(Emotes.class); }
    public Emote playing() { return playing; }

    /** Plays emotes one after another, each for combo-seconds. */
    public void playCombo(java.util.List<Emote> list) {
        if (list.isEmpty() || mc.player == null) return;
        combo.clear();
        combo.addAll(list);
        play(combo.poll());
        comboRunning = true;
    }

    private boolean comboRunning;
    public java.util.List<Emote> comboLeft() { return new java.util.ArrayList<>(combo); }

    public void play(Emote e) {
        if (mc.player == null) return;
        if (playing != null) stopAnim();
        comboRunning = false;
        startEmote(e);
    }

    private void startEmote(Emote e) {
        playing = e;
        ticks = 0;
        startX = mc.player.getX();
        startZ = mc.player.getZ();
        EmoteSync.send(e);
        if (sounds.get()) EmoteSounds.start(e);
        if (thirdPerson.get() && oldCamera == null) {
            oldCamera = mc.options.getCameraType();
            // twerk is watched from behind, everything else from the front
            mc.options.setCameraType(e == Emote.Twerk ? CameraType.THIRD_PERSON_BACK : CameraType.THIRD_PERSON_FRONT);
        }
    }

    public void stop() {
        combo.clear();
        comboRunning = false;
        stopAnim();
    }

    private void stopAnim() {
        if (playing == Emote.Twerk) releaseSneak();
        playing = null;
        EmoteSync.sendStop();
        if (oldCamera != null) { mc.options.setCameraType(oldCamera); oldCamera = null; }
    }

    private void releaseSneak() {
        mc.options.keyShift.setDown(false);
        net.minecraft.client.KeyMapping.setAll(); // back to whatever you're physically holding
    }

    @Override public void onDeactivate() { if (playing != null) stop(); EmoteSync.reset(); if (mc.player != null) mc.options.broadcastOptions(); }

    @EventHandler
    private void onLeave(GameLeftEvent e) { playing = null; oldCamera = null; EmoteSync.reset(); }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (mc.player == null) return;
        EmoteSync.tick(mc, share.get(), showOthers.get());
        if (mc.gui.screen() == null && wheelKey.pressed()) {
            mc.gui.setScreen(new EmoteWheelScreen(this, true));
            return;
        }
        if (playing == null) return;
        ticks++;
        boolean moved = Math.abs(mc.player.getX() - startX) + Math.abs(mc.player.getZ() - startZ) > 0.6 || mc.options.keyJump.isDown();
        if ((stopOnMove.get() && moved) || mc.player.isDeadOrDying()) { stop(); return; }
        if (comboRunning && ticks > comboSeconds.get() * 20) {
            Emote next = combo.poll();
            if (next == null) { stop(); return; }
            boolean wasTwerk = playing == Emote.Twerk;
            if (wasTwerk) releaseSneak();
            CameraType cam = oldCamera;
            startEmote(next);
            oldCamera = cam;
            if (thirdPerson.get()) mc.options.setCameraType(next == Emote.Twerk ? CameraType.THIRD_PERSON_BACK : CameraType.THIRD_PERSON_FRONT);
            comboRunning = true;
            return;
        }
        if (!comboRunning && duration.get() > 0 && ticks > duration.get() * 20) { stop(); return; }
        if (sounds.get()) EmoteSounds.tick(playing, ticks);
        if (playing == Emote.Twerk) {
            int period = Math.max(2, Math.round(20f / twerkSpeed.get()));
            mc.options.keyShift.setDown(ticks % period < period / 2);
        }
    }

    // ---- model animation (called from the PlayerModel mixin) ----

    public static void animate(PlayerModel m, AvatarRenderState s) {
        Emotes em = get();
        if (em == null || !em.isActive() || em.mc.player == null) return;
        Emote playing = s.id == em.mc.player.getId() && !EmoteSync.includeSelf ? em.playing : EmoteSync.remote(s.id);
        EmoteAnimator.apply(m, s, playing);
    }
}
