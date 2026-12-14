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
import net.minecraft.util.Mth;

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
        Salute("Salute", null), Facepalm("Facepalm", null), Shrug("Shrug", null), Swim("Air Swim", null);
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
    private final Setting<Integer> twerkSpeed = sg.add(new IntSetting.Builder().name("twerk-speed")
        .description("Crouches per second while twerking.").defaultValue(5).range(1, 10).build());

    private Emote playing;
    private int ticks;
    private CameraType oldCamera;
    private double startX, startZ;

    public Emotes() {
        super(Category.Misc, "emotes", "Hold B for an emote wheel: twerk, wave, dab, floss and more. Other Base Hunter players see your emotes; twerk shows for everyone.");
        enabledByDefault = true;
    }

    public static Emotes get() { return Modules.get().get(Emotes.class); }
    public Emote playing() { return playing; }

    public void play(Emote e) {
        if (mc.player == null) return;
        if (playing != null) stop();
        playing = e;
        ticks = 0;
        startX = mc.player.getX();
        startZ = mc.player.getZ();
        EmoteSync.send(e);
        if (thirdPerson.get() && oldCamera == null) {
            oldCamera = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        }
    }

    public void stop() {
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
        if ((stopOnMove.get() && moved) || (duration.get() > 0 && ticks > duration.get() * 20) || mc.player.isDeadOrDying()) { stop(); return; }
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
        if (playing == null) return;
        float t = s.ageInTicks;
        float sw = Mth.sin(t * 0.6f), fast = Mth.sin(t * 1.2f);
        switch (playing) {
            case Twerk -> {
                m.body.xRot = 0.6f + Math.abs(fast) * 0.25f;
                m.body.zRot = sw * 0.12f;
                m.rightArm.xRot = -0.4f; m.leftArm.xRot = -0.4f;
                m.rightArm.zRot = 0.25f; m.leftArm.zRot = -0.25f;
                m.rightLeg.zRot = 0.08f + sw * 0.05f; m.leftLeg.zRot = -0.08f + sw * 0.05f;
                m.head.xRot = -0.3f;
            }
            case Wave -> {
                m.rightArm.xRot = (float) Math.PI;
                m.rightArm.zRot = -0.3f + Mth.sin(t * 0.8f) * 0.5f;
                m.head.zRot = Mth.sin(t * 0.4f) * 0.08f;
            }
            case Dab -> {
                m.head.xRot = 0.6f; m.head.yRot = -0.5f;
                m.leftArm.xRot = -1.6f; m.leftArm.yRot = 0.9f; m.leftArm.zRot = -0.4f;
                m.rightArm.xRot = -2.2f; m.rightArm.zRot = 1.9f;
            }
            case Floss -> {
                float f = Mth.sin(t * 0.7f);
                m.rightArm.zRot = 0.5f + f * 0.6f; m.leftArm.zRot = -0.5f + f * 0.6f;
                boolean front = Mth.sin(t * 0.35f) > 0;
                m.rightArm.xRot = front ? -0.3f : 0.3f; m.leftArm.xRot = front ? 0.3f : -0.3f;
                m.body.zRot = -f * 0.15f;
                m.rightLeg.zRot = -f * 0.08f; m.leftLeg.zRot = -f * 0.08f;
            }
            case Disco -> {
                boolean up = Mth.sin(t * 0.3f) > 0;
                m.rightArm.xRot = up ? -2.8f : -0.5f; m.rightArm.zRot = up ? -0.5f : 0.6f;
                m.leftArm.zRot = -0.15f; m.leftArm.xRot = 0.1f;
                m.body.zRot = up ? -0.08f : 0.08f;
                m.head.yRot = up ? 0.3f : -0.3f;
                m.rightLeg.xRot = sw * 0.3f; m.leftLeg.xRot = -sw * 0.3f;
            }
            case Cheer -> {
                float p = Math.abs(fast);
                m.rightArm.xRot = (float) Math.PI - p * 0.4f; m.leftArm.xRot = (float) Math.PI - p * 0.4f;
                m.rightArm.zRot = -0.35f; m.leftArm.zRot = 0.35f;
                m.head.xRot = -0.35f;
            }
            case Clap -> {
                float c = Math.abs(Mth.sin(t * 0.9f));
                m.rightArm.xRot = -1.3f; m.leftArm.xRot = -1.3f;
                m.rightArm.yRot = -0.15f - c * 0.45f; m.leftArm.yRot = 0.15f + c * 0.45f;
            }
            case HeadBang -> {
                m.head.xRot = 0.2f + fast * 0.5f;
                m.body.xRot = 0.1f + fast * 0.12f;
                m.rightArm.xRot = -2.6f + fast * 0.2f; m.rightArm.zRot = -0.3f;
                m.leftArm.xRot = -0.9f; m.leftArm.yRot = 0.4f;
            }
            case Chicken -> {
                m.rightArm.zRot = 0.8f + Math.abs(fast) * 0.6f; m.leftArm.zRot = -0.8f - Math.abs(fast) * 0.6f;
                m.rightArm.xRot = -0.2f; m.leftArm.xRot = -0.2f;
                m.head.z = -1f + sw * 1.5f;
                m.rightLeg.xRot = sw * 0.4f; m.leftLeg.xRot = -sw * 0.4f;
            }
            case JumpingJacks -> {
                float j = (fast + 1) / 2;
                m.rightArm.zRot = j * 2.8f; m.leftArm.zRot = -j * 2.8f;
                m.rightLeg.zRot = j * 0.35f; m.leftLeg.zRot = -j * 0.35f;
            }
            case TPose -> {
                m.rightArm.zRot = (float) Math.PI / 2; m.leftArm.zRot = (float) -Math.PI / 2;
                m.rightArm.xRot = 0; m.leftArm.xRot = 0;
                m.rightLeg.xRot = 0; m.leftLeg.xRot = 0; m.head.xRot = 0; m.head.yRot = 0;
            }
            case Zombie -> {
                m.rightArm.xRot = -1.55f + sw * 0.05f; m.leftArm.xRot = -1.55f - sw * 0.05f;
                m.head.zRot = 0.2f; m.head.xRot = 0.15f;
            }
            case Salute -> {
                m.rightArm.xRot = -2.2f; m.rightArm.yRot = -0.55f; m.rightArm.zRot = 0.55f;
                m.leftArm.xRot = 0; m.leftArm.zRot = 0;
                m.head.xRot = 0; m.head.yRot = 0;
            }
            case Facepalm -> {
                m.rightArm.xRot = -2.3f; m.rightArm.yRot = -0.5f; m.rightArm.zRot = 0.2f;
                m.head.xRot = 0.45f + Mth.sin(t * 0.25f) * 0.08f;
                m.head.yRot = Mth.sin(t * 0.5f) * 0.12f;
            }
            case Shrug -> {
                float u = Math.max(0, Mth.sin(t * 0.25f));
                m.rightArm.xRot = -0.6f; m.leftArm.xRot = -0.6f;
                m.rightArm.zRot = 0.7f; m.leftArm.zRot = -0.7f;
                m.rightArm.y = 2 - u * 1.5f; m.leftArm.y = 2 - u * 1.5f;
                m.head.zRot = 0.15f;
            }
            case Swim -> {
                m.rightArm.xRot = -2.8f + Mth.sin(t * 0.4f) * 1.4f;
                m.leftArm.xRot = -2.8f - Mth.sin(t * 0.4f) * 1.4f;
                m.rightLeg.xRot = fast * 0.5f; m.leftLeg.xRot = -fast * 0.5f;
                m.body.xRot = 0.2f;
            }
        }
    }
}
