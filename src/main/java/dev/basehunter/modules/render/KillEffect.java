package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import java.util.*;
import com.mojang.authlib.GameProfile;

/**
 * Client-side kill effect: when you kill a player, a copy of you claws up out of the ground at their body,
 * grabs them and drags them down into hell. A cinematic camera orbits the scene with letterbox bars and a
 * title card. Only you see it; nothing is sent to the server.
 */
public class KillEffect extends Module {
    public enum Trigger { MyKills, AnyPlayer }
    public enum CameraMode { Auto, Cinematic, FreeCam }
    public enum Style { DragToHell, Lightning, Firework, BloodBurst, SoulAscend, Shatter, BlackHole, Tornado, Confetti, Meteor, Ascension, Random }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgCinema = settings.createGroup("Cinematic");
    private final SettingGroup sgTiming = settings.createGroup("Timing");
    private final SettingGroup sgFx = settings.createGroup("Effects");

    private final Setting<Style> style = sgGeneral.add(new EnumSetting.Builder<Style>().name("style")
        .description("DragToHell: the full cinematic. The others are quick particle effects at the body. Random picks one each kill.").defaultValue(Style.DragToHell).build());
    private final Setting<Trigger> trigger = sgGeneral.add(new EnumSetting.Builder<Trigger>().name("trigger").description("MyKills: players you hit or crystalled in the last few seconds. AnyPlayer: every player death near you.").defaultValue(Trigger.MyKills).build());
    public enum KillSound { None, Orb, Bell, Thunder, Anvil, Pling, Wither, Dragon, Totem, Goat }
    private final Setting<KillSound> killSound = sgGeneral.add(new EnumSetting.Builder<KillSound>().name("kill-sound")
        .description("Extra sound when you get a kill (only you hear it).").defaultValue(KillSound.Orb).build());
    private final Setting<Integer> creditSeconds = sgGeneral.add(new IntSetting.Builder().name("kill-credit-seconds").description("How long after your last hit a death still counts as yours.").defaultValue(8).range(1, 30).build());
    private final Setting<Boolean> hideBody = sgGeneral.add(new BoolSetting.Builder().name("hide-real-body").description("Hide their normal death animation so only the drag shows.").defaultValue(true).build());
    private final Setting<Boolean> chat = sgGeneral.add(new BoolSetting.Builder().name("chat-message").defaultValue(false).build());

    private final Setting<CameraMode> cameraMode = sgCinema.add(new EnumSetting.Builder<CameraMode>().name("camera-mode")
        .description("Cinematic: the camera swings around the kill. FreeCam: your camera never moves, the scene just plays. Auto: cinematic unless enemies are near.").defaultValue(CameraMode.Auto).build());
    private final Setting<Integer> enemyRange = sgCinema.add(new IntSetting.Builder().name("auto-enemy-range").description("Auto mode keeps your camera if an enemy is this close.").defaultValue(16).range(4, 64).visible(() -> cameraMode.get() == CameraMode.Auto).build());
    private final Setting<Boolean> letterbox = sgCinema.add(new BoolSetting.Builder().name("letterbox").description("Black movie bars at the top and bottom.").defaultValue(true).build());
    private final Setting<Boolean> titleCard = sgCinema.add(new BoolSetting.Builder().name("title-card").description("Their name and 'DRAGGED TO HELL' on screen.").defaultValue(true).build());
    private final Setting<Boolean> hideHud = sgCinema.add(new BoolSetting.Builder().name("hide-hud").description("Hides your hand, crosshair and hotbar during the cinematic shot.").defaultValue(true).build());
    private final Setting<Boolean> shake = sgCinema.add(new BoolSetting.Builder().name("screen-shake").defaultValue(true).build());

    private final Setting<Integer> emergeTicks = sgTiming.add(new IntSetting.Builder().name("rise-ticks").description("How long you take to climb out of the ground (20 = 1s).").defaultValue(22).range(6, 60).build());
    private final Setting<Integer> grabTicks = sgTiming.add(new IntSetting.Builder().name("grab-ticks").description("How long you hold them before pulling them under.").defaultValue(16).range(4, 60).build());
    private final Setting<Integer> dragTicks = sgTiming.add(new IntSetting.Builder().name("drag-ticks").description("How long the drag down takes.").defaultValue(28).range(8, 100).build());

    private final Setting<Boolean> lightning = sgFx.add(new BoolSetting.Builder().name("lightning").description("A bolt strikes as the ground closes.").defaultValue(true).build());
    private final Setting<Integer> particles = sgFx.add(new IntSetting.Builder().name("particle-amount").description("Per-tick budget. Lower it if your FPS drops.").defaultValue(12).range(2, 40).build());
    private final Setting<Integer> volume = sgFx.add(new IntSetting.Builder().name("volume").defaultValue(70).range(0, 100).build());
    private final Setting<Boolean> copyGear = sgFx.add(new BoolSetting.Builder().name("copy-gear").description("Copies wear the real armor and weapons.").defaultValue(true).build());

    private final Map<Integer, Long> lastHit = new HashMap<>();
    private final Set<Integer> done = new HashSet<>();
    private final List<Fx> active = new ArrayList<>();
    private final Random random = new Random();
    private static int nextId = -4_200_000;
    public static KillEffect INSTANCE;

    public KillEffect() {
        super(Category.Render, "kill-effect", "Effects when you kill someone: the drag-to-hell cinematic or 10 other styles (lightning, firework, black hole, meteor...). Only you see it.");
        INSTANCE = this;
    }

    @Override
    public void onDeactivate() {
        for (Fx f : active) f.remove();
        active.clear();
        for (QuickFx q : quick) q.kill();
        quick.clear();
    }

    @EventHandler
    private void onLeave(GameLeftEvent e) { active.clear(); quick.clear(); lastHit.clear(); done.clear(); }

    /** Records hits so deaths shortly after count as your kills. Auto Crystal also reports its target here. */
    public static void credit(Entity e) {
        if (INSTANCE != null && e != null) INSTANCE.lastHit.put(e.getId(), System.currentTimeMillis());
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (event.packet instanceof ServerboundAttackPacket p && mc.level != null) {
            Entity e = mc.level.getEntity(p.entityId());
            if (e instanceof Player) lastHit.put(p.entityId(), System.currentTimeMillis());
        }
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundEntityEventPacket p) || p.getEventId() != 3) return;
        mc.execute(() -> {
            if (mc.level == null) return;
            if (p.getEntity(mc.level) instanceof Player victim) onDeath(victim);
        });
    }

    private boolean mine(Player p) {
        if (trigger.get() == Trigger.AnyPlayer) return true;
        Long t = lastHit.get(p.getId());
        return t != null && System.currentTimeMillis() - t <= creditSeconds.get() * 1000L;
    }

    private void onDeath(Player victim) {
        if (victim == mc.player || dev.basehunter.util.FakeEntities.is(victim) || done.contains(victim.getId()) || !mine(victim)) return;
        if (mc.player.distanceTo(victim) > 64) return;
        done.add(victim.getId());
        if (chat.get()) info("(highlight)%s(default) was dragged to hell.", victim.getName().getString());
        if (hideBody.get()) victim.setInvisible(true);
        play(victim.position(), victim);
        playKillSound();
    }

    private void playKillSound() {
        net.minecraft.sounds.SoundEvent s = switch (killSound.get()) {
            case None -> null;
            case Orb -> net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP;
            case Bell -> net.minecraft.sounds.SoundEvents.BELL_BLOCK;
            case Thunder -> net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_THUNDER;
            case Anvil -> net.minecraft.sounds.SoundEvents.ANVIL_LAND;
            case Pling -> net.minecraft.sounds.SoundEvents.NOTE_BLOCK_PLING.value();
            case Wither -> net.minecraft.sounds.SoundEvents.WITHER_SPAWN;
            case Dragon -> net.minecraft.sounds.SoundEvents.ENDER_DRAGON_GROWL;
            case Totem -> net.minecraft.sounds.SoundEvents.TOTEM_USE;
            case Goat -> net.minecraft.sounds.SoundEvents.GOAT_SCREAMING_AMBIENT;
        };
        if (s != null) mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(s, 1f, 0.8f));
    }

    /** Plays the effect on a stand-in 4 blocks in front of you. Used by the .killfx command. */
    public void preview() {
        if (mc.player == null) return;
        Vec3 look = mc.player.getLookAngle();
        play(mc.player.position().add(look.x * 4, 0, look.z * 4), mc.player);
    }

    private void play(Vec3 pos, Player victim) {
        Style st = style.get();
        if (st == Style.Random) {
            Style[] all = Style.values();
            st = all[random.nextInt(all.length - 1)];
        }
        if (st == Style.DragToHell) start(pos, victim);
        else quick.add(new QuickFx(st, pos, victim));
    }

    private final List<QuickFx> quick = new ArrayList<>();

    /** The shorter kill effects: particles, sounds and sometimes a copy of the victim. */
    private final class QuickFx {
        final Style st;
        final Vec3 c;
        final double h;
        RemotePlayer ghost;
        int age;
        final int len;

        QuickFx(Style st, Vec3 pos, Player victim) {
            this.st = st;
            this.c = pos;
            this.h = victim.getBbHeight();
            this.len = switch (st) { case Lightning -> 20; case Firework -> 40; case BloodBurst -> 25; case SoulAscend, Ascension -> 60; case Shatter -> 30; case BlackHole -> 55; case Tornado -> 70; case Confetti -> 35; case Meteor -> 45; default -> 30; };
            if (st == Style.SoulAscend || st == Style.Ascension || st == Style.Shatter) {
                ghost = copyOf(victim, victim.getName().getString());
                ghost.snapTo(pos.x, pos.y, pos.z, victim.getYRot(), 0);
                ghost.setYHeadRot(victim.getYRot());
                ghost.yBodyRot = victim.getYRot();
                if (st != Style.Shatter) ghost.setGlowingTag(true);
                mc.level.addEntity(ghost);
            }
        }

        void p(net.minecraft.core.particles.ParticleOptions o, double x, double y, double z, double vx, double vy, double vz) {
            mc.level.addParticle(o, true, true, x, y, z, vx, vy, vz);
        }

        double r(double s) { return (random.nextDouble() - 0.5) * 2 * s; }

        int b() { return particles.get(); }

        void kill() { if (ghost != null && mc.level != null) mc.level.removeEntity(ghost.getId(), Entity.RemovalReason.DISCARDED); ghost = null; }

        /** @return true when finished. */
        boolean tick() {
            if (mc.level == null) return true;
            age++;
            double mid = c.y + h / 2;
            switch (st) {
                case Lightning -> {
                    if (age == 1) {
                        var bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(mc.level, EntitySpawnReason.TRIGGERED);
                        if (bolt != null) { bolt.setVisualOnly(true); bolt.setId(nextId--); bolt.snapTo(c.x, c.y, c.z); mc.level.addEntity(bolt); }
                        mc.level.setSkyFlashTime(3);
                        sound(c, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8f, 1.1f);
                        sound(c, SoundEvents.LIGHTNING_BOLT_IMPACT, 1f, 1f);
                    }
                    if (age < 10) for (int i = 0; i < b(); i++) p(ParticleTypes.ELECTRIC_SPARK, c.x + r(0.6), c.y + random.nextDouble() * h, c.z + r(0.6), r(0.3), random.nextDouble() * 0.3, r(0.3));
                }
                case Firework -> {
                    if (age == 1 || age == 12 || age == 22) {
                        double y = mid + 1.5 + age / 10.0;
                        sound(c, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1f, 0.9f + random.nextFloat() * 0.2f);
                        int n = b() * 5;
                        for (int i = 0; i < n; i++) {
                            double th = random.nextDouble() * Math.PI * 2, ph = Math.acos(2 * random.nextDouble() - 1);
                            double vx = Math.sin(ph) * Math.cos(th), vy = Math.cos(ph), vz = Math.sin(ph) * Math.sin(th);
                            p(ParticleTypes.FIREWORK, c.x, y, c.z, vx * 0.35, vy * 0.35, vz * 0.35);
                        }
                    }
                    if (age == 6 || age == 18) sound(c, SoundEvents.FIREWORK_ROCKET_TWINKLE, 0.8f, 1f);
                    if (age < 10) p(ParticleTypes.FIREWORK, c.x + r(0.1), c.y + age * 0.25, c.z + r(0.1), 0, 0.05, 0);
                }
                case BloodBurst -> {
                    var blood = new net.minecraft.core.particles.DustParticleOptions(0x9E0B0B, 1.6f);
                    var block = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState());
                    if (age == 1) {
                        sound(c, SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, 1f, 0.6f);
                        sound(c, SoundEvents.SLIME_SQUISH, 1f, 0.5f);
                        for (int i = 0; i < b() * 6; i++) p(random.nextBoolean() ? blood : block, c.x + r(0.3), mid + r(0.5), c.z + r(0.3), r(0.5), random.nextDouble() * 0.5, r(0.5));
                    }
                    if (age < 20) for (int i = 0; i < b() / 3 + 1; i++) p(blood, c.x + r(1.2), c.y + 0.05, c.z + r(1.2), 0, 0, 0);
                }
                case SoulAscend -> {
                    if (ghost != null) {
                        double y = c.y + age * 0.07;
                        ghost.snapTo(c.x, y, c.z, ghost.getYRot() + 6, 0);
                        ghost.setYHeadRot(ghost.getYRot());
                        ghost.yBodyRot = ghost.getYRot();
                        for (int i = 0; i < b() / 2 + 1; i++) p(ParticleTypes.SOUL, c.x + r(0.4), y + random.nextDouble() * h, c.z + r(0.4), 0, 0.05, 0);
                    }
                    if (age == 1) sound(c, SoundEvents.SOUL_ESCAPE.value(), 1f, 0.8f);
                    if (age == 1) sound(c, SoundEvents.WITHER_SPAWN, 0.3f, 1.6f);
                    if (age == len - 1) { for (int i = 0; i < b() * 3; i++) p(ParticleTypes.SOUL_FIRE_FLAME, c.x + r(0.4), c.y + age * 0.07 + h / 2 + r(0.5), c.z + r(0.4), r(0.15), r(0.15), r(0.15)); kill(); }
                }
                case Ascension -> {
                    for (int i = 0; i < b() / 2 + 1; i++) p(ParticleTypes.END_ROD, c.x + r(0.3), c.y + random.nextDouble() * 12, c.z + r(0.3), 0, 0.15, 0);
                    if (age == 1) sound(c, SoundEvents.BEACON_ACTIVATE, 1f, 1.4f);
                    if (age == 20) sound(c, SoundEvents.AMETHYST_BLOCK_RESONATE, 1f, 1.2f);
                    if (ghost != null && age > 10) {
                        double y = c.y + (age - 10) * (age - 10) * 0.004;
                        ghost.snapTo(c.x, y, c.z, ghost.getYRot(), -60);
                    }
                    if (age == len - 1) kill();
                }
                case Shatter -> {
                    if (age == 1) sound(c, SoundEvents.GLASS_PLACE, 1f, 0.6f);
                    if (age < 12 && ghost != null) for (int i = 0; i < 3; i++) p(ParticleTypes.SNOWFLAKE, c.x + r(0.4), c.y + random.nextDouble() * h, c.z + r(0.4), 0, 0, 0);
                    if (age == 12) {
                        kill();
                        sound(c, SoundEvents.GLASS_BREAK, 1.2f, 0.8f);
                        sound(c, SoundEvents.AMETHYST_CLUSTER_BREAK, 1f, 0.7f);
                        var ice = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState());
                        var glass = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState());
                        for (int i = 0; i < b() * 8; i++) p(random.nextBoolean() ? ice : glass, c.x + r(0.35), c.y + random.nextDouble() * h, c.z + r(0.35), r(0.4), random.nextDouble() * 0.4, r(0.4));
                    }
                }
                case BlackHole -> {
                    double rad = 3.5 * (1 - age / (double) len) + 0.2;
                    var dark = new net.minecraft.core.particles.DustParticleOptions(0x14001E, 1.1f);
                    for (int i = 0; i < b(); i++) {
                        double a = random.nextDouble() * Math.PI * 2;
                        double x = c.x + Math.cos(a) * rad, z = c.z + Math.sin(a) * rad, y = mid + r(rad * 0.4);
                        p(random.nextInt(2) == 0 ? ParticleTypes.REVERSE_PORTAL : dark, x, y, z, (c.x - x) * 0.15 - Math.sin(a) * 0.1, (mid - y) * 0.15, (c.z - z) * 0.15 + Math.cos(a) * 0.1);
                    }
                    if (age == 1) sound(c, SoundEvents.PORTAL_TRIGGER, 0.6f, 1.6f);
                    if (age == len - 2) {
                        sound(c, SoundEvents.GENERIC_EXPLODE.value(), 0.8f, 0.6f);
                        for (int i = 0; i < b() * 4; i++) p(ParticleTypes.END_ROD, c.x, mid, c.z, r(0.6), r(0.6), r(0.6));
                        p(ParticleTypes.EXPLOSION_EMITTER, c.x, mid, c.z, 0, 0, 0);
                    }
                }
                case Tornado -> {
                    double spin = age * 0.5;
                    for (int i = 0; i < b(); i++) {
                        double y = random.nextDouble() * 5;
                        double rad = 0.3 + y * 0.35;
                        double a = spin + y * 1.7 + random.nextDouble() * 0.6;
                        p(i % 4 == 0 ? ParticleTypes.CLOUD : ParticleTypes.POOF, c.x + Math.cos(a) * rad, c.y + y, c.z + Math.sin(a) * rad, -Math.sin(a) * 0.15, 0.03, Math.cos(a) * 0.15);
                    }
                    if (age % 20 == 1) sound(c, SoundEvents.ELYTRA_FLYING, 0.5f, 0.6f);
                    if (age == len - 1) sound(c, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1f, 0.8f);
                }
                case Confetti -> {
                    int[] cols = {0xFF5C5C, 0xFFD166, 0x5BE08A, 0x6FC3FF, 0xC77DFF, 0xFFFFFF};
                    if (age == 1) { sound(c, SoundEvents.FIREWORK_ROCKET_TWINKLE, 1f, 1.4f); sound(c, SoundEvents.PLAYER_LEVELUP, 0.7f, 1.4f); }
                    if (age < 8) for (int i = 0; i < b() * 2; i++) {
                        var d = new net.minecraft.core.particles.DustParticleOptions(cols[random.nextInt(cols.length)], 1.2f);
                        p(d, c.x + r(0.3), mid + 0.5, c.z + r(0.3), r(0.6), 0.3 + random.nextDouble() * 0.6, r(0.6));
                    }
                    if (age % 6 == 0 && age < 30) sound(c, SoundEvents.NOTE_BLOCK_PLING.value(), 0.6f, 0.8f + age / 30f);
                }
                case Meteor -> {
                    int fall = 25;
                    if (age <= fall) {
                        double t = age / (double) fall;
                        double x = c.x + (1 - t) * 10, y = c.y + (1 - t) * 25, z = c.z + (1 - t) * 6;
                        for (int i = 0; i < b() / 2 + 2; i++) p(i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME, x + r(0.4), y + r(0.4), z + r(0.4), r(0.05), r(0.05), r(0.05));
                        if (age == 1) sound(c, SoundEvents.FIRECHARGE_USE, 1f, 0.5f);
                    }
                    if (age == fall) {
                        sound(c, SoundEvents.GENERIC_EXPLODE.value(), 1.2f, 0.7f);
                        p(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 0.5, c.z, 0, 0, 0);
                        mc.level.setSkyFlashTime(1);
                        var mag = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MAGMA_BLOCK.defaultBlockState());
                        for (int i = 0; i < b() * 5; i++) p(i % 2 == 0 ? mag : ParticleTypes.LAVA, c.x + r(0.5), c.y + 0.3, c.z + r(0.5), r(0.5), random.nextDouble() * 0.6, r(0.5));
                    }
                    if (age > fall) for (int i = 0; i < 2; i++) p(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x + r(1), c.y + 0.1, c.z + r(1), 0, 0.04, 0);
                }
                default -> {}
            }
            if (age >= len) { kill(); return true; }
            return false;
        }
    }

    private RemotePlayer copyOf(Player src, String name) {
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(src.getUUID());
        RemotePlayer c = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), name)) {
            @Override protected PlayerInfo getPlayerInfo() { return info; }
            @Override public boolean shouldShowName() { return false; }
        };
        c.setId(nextId--);
        c.setNoGravity(true);
        c.noPhysics = true;
        if (copyGear.get()) for (EquipmentSlot s : EquipmentSlot.values()) c.setItemSlot(s, src.getItemBySlot(s).copy());
        return c;
    }

    private boolean enemiesNear() {
        for (Player p : mc.level.players()) {
            if (p == mc.player || dev.basehunter.util.FakeEntities.is(p) || !p.isAlive() || p.isInvisible()) continue;
            if (dev.basehunter.util.Friends.isFriend(p)) continue;
            if (mc.player.distanceTo(p) <= enemyRange.get()) return true;
        }
        return false;
    }

    private void start(Vec3 ground, Player victimSrc) {
        ClientLevel level = mc.level;
        Vec3 toMe = mc.player.position().subtract(ground);
        Vec3 dir = new Vec3(toMe.x, 0, toMe.z);
        dir = dir.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : dir.normalize();
        // You come up a little to the side so the camera sees both of you.
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        Vec3 meSpot = ground.add(dir.scale(0.6)).add(side.scale(0.9));
        Vec3 f = ground.subtract(meSpot);
        float faceVictim = (float) Math.toDegrees(Math.atan2(f.z, f.x)) - 90f;

        RemotePlayer me = copyOf(mc.player, mc.player.getName().getString());
        me.snapTo(meSpot.x, ground.y - 2.2, meSpot.z, faceVictim, -30);
        me.setPose(net.minecraft.world.entity.Pose.CROUCHING);
        me.setYHeadRot(faceVictim);
        me.yBodyRot = faceVictim;

        RemotePlayer victim = copyOf(victimSrc, victimSrc.getName().getString());
        float faceMe = faceVictim + 180;
        victim.snapTo(ground.x, ground.y, ground.z, faceMe, 0);
        victim.setYHeadRot(faceMe);
        victim.yBodyRot = faceMe;

        level.addEntity(me);
        level.addEntity(victim);
        boolean cam = switch (cameraMode.get()) {
            case Cinematic -> true;
            case FreeCam -> false;
            case Auto -> !(victimSrc != mc.player && enemiesNear());
        } && !Freecam.on() && active.stream().noneMatch(x -> x.cinematic);
        active.add(new Fx(me, victim, ground, meSpot, victimSrc.getName().getString(), cam));
        sound(ground, SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.6f);
    }

    private void sound(Vec3 at, net.minecraft.sounds.SoundEvent s, float vol, float pitch) {
        if (volume.get() == 0) return;
        mc.level.playLocalSound(at.x, at.y, at.z, s, SoundSource.PLAYERS, vol * volume.get() / 100f, pitch, false);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null) { active.clear(); return; }
        lastHit.values().removeIf(t -> System.currentTimeMillis() - t > 60_000);
        if (done.size() > 200) done.clear();
        active.removeIf(Fx::tick);
        quick.removeIf(QuickFx::tick);
    }

    // ---------- cinematic hooks (called from the camera mixin and HUD) ----------

    private Fx cinematic() {
        if (!isActive()) return null;
        for (Fx f : active) if (f.cinematic) return f;
        return null;
    }

    /** @return {x, y, z, yaw, pitch} for the camera this frame, blended with the normal camera, or null. */
    public static double[] cameraPose(Vec3 realPos, float realYaw, float realPitch, float pt) {
        if (INSTANCE == null) return null;
        Fx f = INSTANCE.cinematic();
        return f == null ? null : f.pose(realPos, realYaw, realPitch, pt);
    }

    /** True while the cinematic camera is in use. */
    public static boolean cinematicActive() {
        return INSTANCE != null && INSTANCE.cinematic() != null;
    }

    /** True while a cinematic shot is playing and the HUD should be hidden. */
    public static boolean hideVanillaHud() {
        return INSTANCE != null && INSTANCE.hideHud.get() && INSTANCE.cinematic() != null;
    }

    /** Called from the player model: poses the copies' arms, legs and head frame by frame. */
    public static void applyPose(int id, float ageInTicks, net.minecraft.client.model.HumanoidModel<?> m) {
        if (INSTANCE == null) return;
        for (Fx f : INSTANCE.active) {
            if (f.me.getId() == id) { f.poseMe(m, ageInTicks - Mth.floor(ageInTicks)); return; }
            if (f.victim.getId() == id) { f.poseVictim(m, ageInTicks - Mth.floor(ageInTicks)); return; }
        }
    }

    public static void renderHud(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (INSTANCE == null || !INSTANCE.isActive()) return;
        Fx f = null;
        for (Fx x : INSTANCE.active) { f = x; break; }
        if (f != null) f.hud(g, delta.getGameTimeDeltaPartialTick(false));
    }

    private static double smooth(double t) { t = Mth.clamp(t, 0, 1); return t * t * (3 - 2 * t); }

    private static final int CRACK = 10, SLAM = 7, LINGER = 34;

    private final class Fx {
        final RemotePlayer me, victim;
        final Vec3 ground, meSpot, mid;
        final String victimName;
        final boolean cinematic;
        final double startAngle;
        final BlockParticleOption deepslate = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState());
        final BlockParticleOption blackstone = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLACKSTONE.defaultBlockState());
        final net.minecraft.core.particles.DustParticleOptions dustDark = new net.minecraft.core.particles.DustParticleOptions(0x1A1A1A, 0.9f);
        final net.minecraft.core.particles.DustParticleOptions dustGrey = new net.minecraft.core.particles.DustParticleOptions(0x8A8A8A, 0.8f);
        final net.minecraft.core.particles.DustParticleOptions dustWhite = new net.minecraft.core.particles.DustParticleOptions(0xF0F0F0, 0.8f);
        boolean removed;
        int age;
        double shakeAmp, vortex;

        Fx(RemotePlayer me, RemotePlayer victim, Vec3 ground, Vec3 meSpot, String victimName, boolean cinematic) {
            this.me = me; this.victim = victim; this.ground = ground; this.meSpot = meSpot;
            this.victimName = victimName; this.cinematic = cinematic;
            this.mid = ground.add(meSpot).scale(0.5);
            Vec3 cam = mc.player.getEyePosition().subtract(mid);
            // Film from the side so your own body isn't in the shot.
            this.startAngle = Math.atan2(cam.z, cam.x) + Math.toRadians(95);
        }

        int rise() { return emergeTicks.get(); }
        int grab() { return grabTicks.get(); }
        int drag() { return dragTicks.get(); }
        int tEmerge() { return CRACK; }
        int tLift() { return CRACK + rise(); }
        int tSlam() { return tLift() + grab(); }
        int tDrag() { return tSlam() + SLAM; }
        int tClose() { return tDrag() + drag(); }
        int total() { return tClose() + LINGER; }

        void remove() {
            if (removed || mc.level == null) return;
            removed = true;
            mc.level.removeEntity(me.getId(), Entity.RemovalReason.DISCARDED);
            mc.level.removeEntity(victim.getId(), Entity.RemovalReason.DISCARDED);
        }

        void p(net.minecraft.core.particles.ParticleOptions o, double x, double y, double z, double vx, double vy, double vz) {
            mc.level.addParticle(o, x, y, z, vx, vy, vz);
        }

        void debris(Vec3 c, int n, double spread, double up) {
            for (int i = 0; i < n; i++)
                p(random.nextBoolean() ? deepslate : blackstone, c.x + rnd(spread), ground.y + 0.1, c.z + rnd(spread), rnd(0.12), up * (0.4 + random.nextDouble()), rnd(0.12));
        }

        /** Expanding ring on the ground (dust shockwave / crack line). */
        void ring(Vec3 c, double r, int n, net.minecraft.core.particles.ParticleOptions o, double out, double up) {
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n + random.nextDouble() * 0.2;
                p(o, c.x + Math.cos(a) * r, ground.y + 0.08, c.z + Math.sin(a) * r, Math.cos(a) * out, up, Math.sin(a) * out);
            }
        }

        /** A black spiral pulling down into the ground. */
        void swirl(Vec3 c, int n, double radius, double topY) {
            for (int i = 0; i < n; i++) {
                double a = vortex + i * (Math.PI * 2 / n);
                double y = ground.y + random.nextDouble() * topY;
                double r = radius * (0.85 + (y - ground.y) / Math.max(0.1, topY) * 0.4);
                double x = c.x + Math.cos(a) * r, z = c.z + Math.sin(a) * r;
                // velocity points around and down, toward the centre
                p(i % 3 == 0 ? dustGrey : dustDark, x, y, z, -Math.sin(a) * 0.12 - Math.cos(a) * 0.03, -0.06, Math.cos(a) * 0.12 - Math.sin(a) * 0.03);
            }
            if (age % 4 == 0) p(ParticleTypes.SQUID_INK, c.x + rnd(radius), ground.y + 0.1, c.z + rnd(radius), 0, 0.01, 0);
        }

        void place(RemotePlayer pl, double x, double y, double z) {
            pl.setOldPosAndRot();
            pl.setPos(x, y, z);
        }

        void lookAtCamera(RemotePlayer pl) {
            Vec3 cam = mc.player.getEyePosition();
            if (cinematic) {
                double ang = startAngle + Math.toRadians(70);
                cam = new Vec3(mid.x + Math.cos(ang) * 4.5, ground.y + 1.4, mid.z + Math.sin(ang) * 4.5);
            }
            Vec3 d = cam.subtract(pl.getEyePosition());
            float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90f;
            float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
            pl.setYHeadRot(pl.getYHeadRot() + Mth.wrapDegrees(yaw - pl.getYHeadRot()) * 0.25f);
            pl.setXRot(pl.getXRot() + (pitch - pl.getXRot()) * 0.25f);
        }

        boolean tick() {
            age++;
            shakeAmp *= 0.86;
            vortex += 0.35;
            int b = particles.get();

            if (age <= tEmerge()) {
                // 1. The ground cracks. They look down and flinch.
                double t = age / (double) CRACK;
                place(me, meSpot.x, ground.y - 2.2, meSpot.z);
                place(victim, ground.x + rnd(0.02), ground.y, ground.z + rnd(0.02));
                victim.setXRot((float) (40 * t));
                ring(meSpot, 0.3 + t * 1.4, b / 2, dustDark, 0, 0.01);
                if (age % 3 == 0) debris(meSpot, b / 4, 0.4, 0.15);
                if (age == 1 && shake.get()) shakeAmp = 0.06;
                if (age == CRACK / 2) sound(meSpot, SoundEvents.WITHER_BREAK_BLOCK, 0.6f, 0.5f);
            } else if (age <= tLift()) {
                // 2. You claw out of the ground, crouched, then stand up.
                int e = age - tEmerge();
                double t = e / (double) rise();
                double ease = 1 - Math.pow(1 - t, 3);
                place(me, meSpot.x, ground.y - 2.2 * (1 - ease), meSpot.z);
                if (t > 0.75 && me.getPose() != net.minecraft.world.entity.Pose.STANDING) me.setPose(net.minecraft.world.entity.Pose.STANDING);
                me.setXRot((float) (-35 * (1 - t) + 10 * t));
                if (e % 4 == 1) me.swing(e % 8 == 1 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
                place(victim, ground.x + rnd(0.03), ground.y, ground.z + rnd(0.03));
                victim.setXRot(35);
                debris(meSpot, b / 3, 0.5, 0.35);
                if (e % 2 == 0) p(ParticleTypes.LARGE_SMOKE, meSpot.x + rnd(0.4), ground.y + 0.2, meSpot.z + rnd(0.4), 0, 0.05, 0);
                if (e % 6 == 0) p(ParticleTypes.SQUID_INK, meSpot.x + rnd(0.4), ground.y + 0.3 + ease * 1.2, meSpot.z + rnd(0.4), 0, 0.03, 0);
                if (e == 1) sound(meSpot, SoundEvents.WARDEN_EMERGE, 1.0f, 0.75f);
            } else if (age <= tSlam()) {
                // 3. You grab them and lift them off the ground, struggling.
                int g = age - tLift();
                double t = g / (double) grab();
                if (g == 1) {
                    me.swing(InteractionHand.MAIN_HAND);
                    victim.animateHurt(0);
                    victim.hurtTime = victim.hurtDuration = 10;
                    sound(ground, SoundEvents.ENDERMAN_SCREAM, 0.8f, 0.5f);
                    for (int i = 0; i < b / 2; i++) p(ParticleTypes.SQUID_INK, ground.x + rnd(0.3), ground.y + 1 + rnd(0.5), ground.z + rnd(0.3), rnd(0.12), rnd(0.08), rnd(0.12));
                    p(ParticleTypes.SWEEP_ATTACK, ground.x, ground.y + 1.1, ground.z, 0, 0, 0);
                    if (shake.get()) shakeAmp = 0.15;
                }
                if (g % 6 == 3) { me.swing(InteractionHand.OFF_HAND); victim.hurtTime = victim.hurtDuration = 10; }
                Vec3 pulled = ground.add(meSpot.subtract(ground).scale(0.35 * smooth(t)));
                double lift = 0.9 * smooth(t) + Math.sin(age * 1.7) * 0.05;
                place(me, meSpot.x, ground.y, meSpot.z);
                me.setXRot((float) (-10 * t));
                place(victim, pulled.x + rnd(0.06), ground.y + lift, pulled.z + rnd(0.06));
                victim.setXRot((float) (-30 + random.nextInt(60)));
                victim.setYHeadRot(victim.getYRot() + (float) rnd(45));
                if (g % 4 == 0) victim.swing(random.nextBoolean() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
                p(dustGrey, pulled.x + rnd(0.3), ground.y + lift + random.nextDouble() * 1.6, pulled.z + rnd(0.3), 0, -0.02, 0);
                ring(mid, 1.2, Math.max(2, b / 4), dustDark, 0, 0.01);
            } else if (age <= tDrag()) {
                // 4. Slam! Face-down into the ground.
                int sl = age - tSlam();
                double t = sl / (double) SLAM;
                Vec3 pulled = ground.add(meSpot.subtract(ground).scale(0.35));
                double y = ground.y + 0.9 * (1 - t * t);
                place(victim, pulled.x, y, pulled.z);
                if (sl == SLAM / 2) victim.setPose(net.minecraft.world.entity.Pose.SWIMMING);
                if (sl == SLAM) {
                    victim.hurtTime = victim.hurtDuration = 10;
                    sound(ground, SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.0f, 0.7f);
                    ring(pulled, 0.4, b, ParticleTypes.CLOUD, 0.25, 0.01);
                    ring(pulled, 0.2, b, ParticleTypes.POOF, 0.15, 0.04);
                    debris(pulled, b, 0.6, 0.45);
                    if (shake.get()) shakeAmp = 0.32;
                }
                me.setPose(net.minecraft.world.entity.Pose.CROUCHING);
                me.setXRot(40);
            } else if (age <= tClose()) {
                // 5. You drag them under. A black vortex swallows you both; you look at the camera before you go.
                int d = age - tDrag();
                double t = d / (double) drag();
                double sink = 2.6 * Math.pow(t, 1.7);
                Vec3 start = ground.add(meSpot.subtract(ground).scale(0.35));
                Vec3 v = start.lerp(meSpot, 0.45 * smooth(t * 1.5));
                place(me, meSpot.x, ground.y - sink, meSpot.z);
                place(victim, v.x + rnd(0.04), ground.y - sink * 1.1 + 0.05, v.z + rnd(0.04));
                victim.setYHeadRot(victim.getYRot() + (float) rnd(60));
                if (d % 5 == 0) { victim.hurtTime = victim.hurtDuration = 10; victim.swing(random.nextBoolean() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND); }
                if (d % 7 == 0) me.swing(InteractionHand.MAIN_HAND);
                if (t > 0.45) lookAtCamera(me);
                swirl(mid, Math.max(3, b / 3), 2.0, 1.6 * (1 - t) + 0.3);
                if (d % 5 == 0) p(ParticleTypes.SMOKE, mid.x + rnd(0.8), ground.y + 0.1, mid.z + rnd(0.8), 0, 0.02, 0);
                if (d == 1) sound(mid, SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.7f, 0.5f);
            } else if (age == tClose() + 1) {
                // 6. The ground slams shut: white lightning, shockwave, sparks.
                remove();
                if (shake.get()) shakeAmp = 0.5;
                if (lightning.get()) {
                    var bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(mc.level, EntitySpawnReason.TRIGGERED);
                    if (bolt != null) {
                        bolt.setVisualOnly(true);
                        bolt.setId(nextId--);
                        bolt.snapTo(mid.x, ground.y, mid.z);
                        mc.level.addEntity(bolt);
                    }
                    mc.level.setSkyFlashTime(2);
                }
                sound(mid, SoundEvents.WARDEN_SONIC_BOOM, 0.6f, 0.6f);
                ring(mid, 0.3, b * 3, ParticleTypes.CLOUD, 0.35, 0.01);
                ring(mid, 0.3, b * 2, dustWhite, 0.25, 0.05);
                for (int i = 0; i < b; i++) p(ParticleTypes.END_ROD, mid.x + rnd(0.5), ground.y + 0.2, mid.z + rnd(0.5), rnd(0.05), 0.08 + random.nextDouble() * 0.1, rnd(0.05));
                debris(mid, b, 0.8, 0.5);
            } else if (age <= total()) {
                // Ash drifts down where they vanished.
                int l = age - tClose();
                if (l % 2 == 0) for (int i = 0; i < Math.max(1, b / 4); i++)
                    p(random.nextBoolean() ? ParticleTypes.ASH : ParticleTypes.WHITE_ASH, mid.x + rnd(1.2), ground.y + 1.5 + random.nextDouble(), mid.z + rnd(1.2), 0, -0.02, 0);
                if (l % 4 == 0) p(ParticleTypes.SMOKE, mid.x + rnd(0.5), ground.y + 0.1, mid.z + rnd(0.5), 0, 0.03, 0);
            } else {
                remove();
                return true;
            }
            return false;
        }

        /** Side-on orbiting dolly shot that slowly pushes in, blended in and out of your normal view. */
        double[] pose(Vec3 realPos, float realYaw, float realPitch, float pt) {
            double time = age + pt;
            int end = total();
            double w = smooth(time / 14.0) * smooth((end - time) / 14.0);
            if (w <= 0.001) return null;
            double t = Mth.clamp(time / tClose(), 0, 1);
            double sinkFrac = Mth.clamp((time - tDrag()) / drag(), 0, 1);
            double angle = startAngle + Math.toRadians(-15 + 85 * smooth(t));
            double radius = 6.5 - 2.4 * smooth(t);
            double height = 2.4 - 1.3 * smooth(t) + (time > tClose() ? (time - tClose()) * 0.04 : 0);
            Vec3 focus = mid.add(0, 1.0 - 1.3 * Math.pow(sinkFrac, 1.5), 0);
            Vec3 cam = new Vec3(mid.x + Math.cos(angle) * radius, ground.y + height, mid.z + Math.sin(angle) * radius);
            if (shakeAmp > 0.005) cam = cam.add(rnd(shakeAmp), rnd(shakeAmp), rnd(shakeAmp));
            Vec3 look = focus.subtract(cam);
            double yaw = Math.toDegrees(Math.atan2(look.z, look.x)) - 90;
            double pitch = -Math.toDegrees(Math.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)));
            Vec3 pos = realPos.lerp(cam, w);
            double y = realYaw + Mth.wrapDegrees(yaw - realYaw) * w;
            double pi = realPitch + (pitch - realPitch) * w;
            return new double[]{pos.x, pos.y, pos.z, y, pi};
        }

        void hud(GuiGraphicsExtractor g, float pt) {
            int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
            double time = age + pt;
            int end = total();
            if (letterbox.get() && cinematic) {
                double w = smooth(time / 10.0) * smooth((end - time) / 10.0);
                int bar = (int) (sh * 0.15 * w);
                if (bar > 0) {
                    g.fill(0, 0, sw, bar, 0xFF000000);
                    g.fill(0, sh - bar, sw, sh, 0xFF000000);
                    g.fillGradient(0, bar, sw, bar + 20, 0x66000000, 0x00000000);
                    g.fillGradient(0, sh - bar - 20, sw, sh - bar, 0x00000000, 0x66000000);
                }
            }
            if (titleCard.get()) {
                double appear = tSlam();
                double a = smooth((time - appear) / 8.0) * smooth((end - time) / 12.0);
                if (a > 0.02) {
                    int alpha = (int) (a * 255) << 24;
                    String name = victimName.toUpperCase(Locale.ROOT);
                    int nw = mc.font.width(name);
                    // Letters drop in one by one, then settle.
                    float scale = (float) (2.6 + (1 - smooth((time - appear) / 10.0)) * 0.8);
                    float baseY = (float) (cinematic ? sh * 0.62 : sh * 0.30);
                    g.pose().pushMatrix();
                    g.pose().translate(sw / 2f, baseY);
                    g.pose().scale(scale, scale);
                    int x = -nw / 2;
                    for (int i = 0; i < name.length(); i++) {
                        String ch = String.valueOf(name.charAt(i));
                        double la = smooth((time - appear - i * 1.2) / 5.0) * a;
                        if (la <= 0.02) { x += mc.font.width(ch); continue; }
                        int lalpha = (int) (la * 255) << 24;
                        float drop = (float) ((1 - la) * -6);
                        g.text(mc.font, ch, x + 1, (int) (drop + 1), lalpha | 0x000000, false);
                        g.text(mc.font, ch, x, (int) drop, lalpha | 0xFFFFFF, false);
                        x += mc.font.width(ch);
                    }
                    g.pose().popMatrix();
                    String sub = "D R A G G E D   T O   H E L L";
                    int subw = mc.font.width(sub);
                    int subA = (int) (smooth((time - appear - 8) / 8.0) * a * 255) << 24;
                    int y2 = (int) (baseY + 28);
                    int lw = (int) (subw * 0.6 * smooth((time - appear - 4) / 10.0) * a);
                    g.fill(sw / 2 - lw, y2 - 5, sw / 2 + lw, y2 - 4, (int) (a * 200) << 24 | 0xFFFFFF);
                    if (subA != 0) g.text(mc.font, sub, sw / 2 - subw / 2, y2, subA | 0x9A9A9A, false);
                }
            }
        }


        // ---------- custom limb animation (radians; arm xRot -PI = straight up) ----------

        private static float lerp(double a, double b, double t) { return (float) (a + (b - a) * Mth.clamp(t, 0, 1)); }

        void poseMe(net.minecraft.client.model.HumanoidModel<?> m, float frac) {
            double time = age + frac;
            if (time <= tLift()) {
                // Clawing up out of the ground: both arms reaching overhead, raking in turn.
                double t = (time - tEmerge()) / rise();
                m.rightArm.xRot = (float) (-2.8 + Math.sin(time * 1.3) * 0.55);
                m.leftArm.xRot = (float) (-2.8 + Math.sin(time * 1.3 + Math.PI) * 0.55);
                m.rightArm.zRot = 0.25f;
                m.leftArm.zRot = -0.25f;
                m.body.xRot = lerp(0.45, 0.1, t);
                m.head.xRot = lerp(-0.6, 0.1, t);
            } else if (time <= tSlam()) {
                // Grip and lift: arms forward around their chest, rising as you hoist them.
                double t = (time - tLift()) / grab();
                double raise = smooth(t);
                m.rightArm.xRot = lerp(-1.5, -2.3, raise) + (float) Math.sin(time * 3) * 0.04f;
                m.leftArm.xRot = lerp(-1.5, -2.3, raise) + (float) Math.cos(time * 3) * 0.04f;
                m.rightArm.yRot = -0.35f;
                m.leftArm.yRot = 0.35f;
                m.rightArm.zRot = 0.1f;
                m.leftArm.zRot = -0.1f;
                m.body.xRot = lerp(0.05, -0.15, raise);
                m.rightLeg.xRot = -0.25f;
                m.leftLeg.xRot = 0.3f;
            } else if (time <= tDrag()) {
                // Slam: both arms whip down.
                double t = (time - tSlam()) / SLAM;
                double s = t * t;
                m.rightArm.xRot = lerp(-2.4, 0.4, s);
                m.leftArm.xRot = lerp(-2.4, 0.4, s);
                m.body.xRot = lerp(-0.15, 0.55, s);
                m.head.xRot = lerp(0, 0.6, s);
            } else {
                // Drag: hand over hand, pulling them down. Near the end, point at the camera.
                double t = (time - tDrag()) / drag();
                m.body.xRot = 0.35f;
                if (t < 0.45) {
                    m.rightArm.xRot = (float) (-0.9 + Math.sin(time * 0.9) * 0.6);
                    m.leftArm.xRot = (float) (-0.9 + Math.sin(time * 0.9 + Math.PI) * 0.6);
                } else {
                    double p = smooth((t - 0.45) / 0.2);
                    m.body.xRot = lerp(0.35, 0, p);
                    m.rightArm.xRot = lerp(-0.9, -1.55, p);
                    m.rightArm.yRot = lerp(0, -0.15, p);
                    m.leftArm.xRot = lerp(-0.9, 0.2, p);
                    m.leftArm.zRot = -0.15f;
                }
            }
            copySleeves(m);
        }

        void poseVictim(net.minecraft.client.model.HumanoidModel<?> m, float frac) {
            double time = age + frac;
            if (time <= tEmerge()) {
                // The ground splits under them: stagger, arms out for balance.
                double t = time / CRACK;
                m.rightArm.zRot = lerp(0, 0.7, t) + (float) Math.sin(time * 2) * 0.1f;
                m.leftArm.zRot = lerp(0, -0.7, t) - (float) Math.sin(time * 2) * 0.1f;
                m.rightArm.xRot = -0.3f;
                m.leftArm.xRot = -0.3f;
                m.head.xRot = lerp(0, 0.6, t);
                m.rightLeg.zRot = 0.08f;
                m.leftLeg.zRot = -0.08f;
            } else if (time <= tLift()) {
                // Something is coming up: arms up to protect themselves, shaking.
                double t = (time - tEmerge()) / rise();
                double shiver = Math.sin(time * 4) * 0.06;
                m.rightArm.xRot = lerp(-0.3, -1.9, t) + (float) shiver;
                m.leftArm.xRot = lerp(-0.3, -1.9, t) - (float) shiver;
                m.rightArm.yRot = lerp(0, 0.5, t);
                m.leftArm.yRot = lerp(0, -0.5, t);
                m.body.xRot = lerp(0, -0.25, t);
                m.head.xRot = 0.45f;
                m.rightLeg.xRot = 0.35f;
                m.leftLeg.xRot = -0.2f;
            } else if (time <= tSlam()) {
                // Hoisted up: flailing arms, kicking legs, head thrown back.
                m.rightArm.xRot = (float) (-1.4 + Math.sin(time * 2.3) * 1.2);
                m.leftArm.xRot = (float) (-1.4 + Math.sin(time * 2.3 + 2.1) * 1.2);
                m.rightArm.zRot = (float) (0.4 + Math.sin(time * 1.7) * 0.3);
                m.leftArm.zRot = (float) (-0.4 - Math.sin(time * 1.9) * 0.3);
                m.rightLeg.xRot = (float) (Math.sin(time * 2.7) * 0.9);
                m.leftLeg.xRot = (float) (-Math.sin(time * 2.7) * 0.9);
                m.head.xRot = (float) (-0.6 + Math.sin(time * 1.5) * 0.15);
                m.body.xRot = (float) (Math.sin(time * 2.0) * 0.12);
            } else {
                // Face-down and dragged under: clawing forward at the ground, legs kicking.
                m.rightArm.xRot = (float) (-2.9 + Math.sin(time * 1.6) * 0.5);
                m.leftArm.xRot = (float) (-2.9 + Math.sin(time * 1.6 + Math.PI) * 0.5);
                m.rightArm.zRot = 0.2f;
                m.leftArm.zRot = -0.2f;
                m.rightLeg.xRot = (float) (Math.sin(time * 2.2) * 0.5);
                m.leftLeg.xRot = (float) (-Math.sin(time * 2.2) * 0.5);
                m.head.xRot = -0.7f;
            }
            copySleeves(m);
        }

        /** Older-style models keep sleeves/pants as separate parts; keep them glued to the limbs. */
        void copySleeves(net.minecraft.client.model.HumanoidModel<?> m) {
            // In this version sleeves, pants and the hat layer are child parts of the limbs, so they follow automatically.
        }

        double rnd(double s) { return (random.nextDouble() * 2 - 1) * s; }
    }
}
