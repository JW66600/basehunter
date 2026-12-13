package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Client-side feedback when you hit something: particle bursts, a hit sound, a crosshair hit marker and
 * floating damage numbers. Only you see any of it.
 */
public class HitEffects extends Module {
    public static HitEffects INSTANCE;
    public enum Particles { None, Crit, Magic, Blood, Sparks, Hearts, Souls }
    public enum Sound { None, Ding, Crit, Click, Chime, Bass }

    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Particles> particles = sg.add(new EnumSetting.Builder<Particles>().name("particles").defaultValue(Particles.Crit).build());
    private final Setting<Integer> amount = sg.add(new IntSetting.Builder().name("particle-amount").defaultValue(12).range(1, 60).visible(() -> particles.get() != Particles.None).build());
    private final Setting<Sound> sound = sg.add(new EnumSetting.Builder<Sound>().name("sound").defaultValue(Sound.Ding).build());
    private final Setting<Integer> volume = sg.add(new IntSetting.Builder().name("volume").defaultValue(60).range(0, 100).visible(() -> sound.get() != Sound.None).build());
    private final Setting<Boolean> marker = sg.add(new BoolSetting.Builder().name("hit-marker").description("A cross flashes around your crosshair.").defaultValue(true).build());
    private final Setting<Boolean> numbers = sg.add(new BoolSetting.Builder().name("damage-numbers").description("Floating numbers show how much damage each hit did.").defaultValue(true).build());
    private final Setting<SettingColor> numberColor = sg.add(new ColorSetting.Builder().name("number-color").defaultValue(new SettingColor(255, 90, 90, 255)).visible(numbers::get).build());

    private record Pending(LivingEntity e, float health, long time) {}
    private static final class Num { Vec3 pos; final String text; final long born; Num(Vec3 p, String t) { pos = p; text = t; born = System.currentTimeMillis(); } }

    private final List<Pending> pending = new ArrayList<>();
    private final List<Num> nums = new ArrayList<>();
    private final Random rnd = new Random();
    private long markerAt;

    public HitEffects() {
        super(Category.Combat, "hit-effects", "Particles, sounds, a hit marker and damage numbers when you hit something (client-side only).");
        INSTANCE = this;
    }

    public static void onAttack(Entity target) {
        if (INSTANCE == null || !INSTANCE.isActive() || target == null) return;
        INSTANCE.hit(target);
    }

    private void hit(Entity t) {
        markerAt = System.currentTimeMillis();
        Vec3 c = t.getBoundingBox().getCenter();
        ParticleOptions p = switch (particles.get()) {
            case Crit -> ParticleTypes.CRIT;
            case Magic -> ParticleTypes.ENCHANTED_HIT;
            case Blood -> ParticleTypes.DAMAGE_INDICATOR;
            case Sparks -> ParticleTypes.ELECTRIC_SPARK;
            case Hearts -> ParticleTypes.HEART;
            case Souls -> ParticleTypes.SOUL_FIRE_FLAME;
            default -> null;
        };
        if (p != null) for (int i = 0; i < amount.get(); i++) {
            mc.level.addParticle(p, c.x + (rnd.nextDouble() - 0.5) * t.getBbWidth(), c.y + (rnd.nextDouble() - 0.5) * t.getBbHeight(), c.z + (rnd.nextDouble() - 0.5) * t.getBbWidth(),
                (rnd.nextDouble() - 0.5) * 0.4, rnd.nextDouble() * 0.3, (rnd.nextDouble() - 0.5) * 0.4);
        }
        SoundEvent s = switch (sound.get()) {
            case Ding -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            case Crit -> SoundEvents.PLAYER_ATTACK_CRIT;
            case Click -> SoundEvents.UI_BUTTON_CLICK.value();
            case Chime -> SoundEvents.AMETHYST_BLOCK_CHIME;
            case Bass -> SoundEvents.NOTE_BLOCK_BASS.value();
            default -> null;
        };
        if (s != null) mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), s, SoundSource.PLAYERS, volume.get() / 100f, 0.9f + rnd.nextFloat() * 0.2f, false);
        if (numbers.get() && t instanceof LivingEntity le) pending.add(new Pending(le, le.getHealth() + le.getAbsorptionAmount(), System.currentTimeMillis()));
    }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        long now = System.currentTimeMillis();
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            float hp = p.e.getHealth() + p.e.getAbsorptionAmount();
            if (hp < p.health - 0.01f || !p.e.isAlive()) {
                float dmg = p.health - (p.e.isAlive() ? hp : 0);
                Vec3 pos = new Vec3(p.e.getX() + (rnd.nextDouble() - 0.5) * 0.6, p.e.getY() + p.e.getBbHeight() + 0.3, p.e.getZ() + (rnd.nextDouble() - 0.5) * 0.6);
                nums.add(new Num(pos, String.format(dmg >= 10 ? "%.0f" : "%.1f", dmg)));
                it.remove();
            } else if (now - p.time > 1000) it.remove();
        }
        nums.removeIf(n -> now - n.born > 1200);
        for (Num n : nums) n.pos = n.pos.add(0, 0.03, 0);
    }

    /** Drawn by the HUD renderer. */
    public static void renderHud(GuiGraphicsExtractor g) {
        if (INSTANCE == null || !INSTANCE.isActive()) return;
        INSTANCE.drawHud(g);
    }

    private void drawHud(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        if (marker.get() && now - markerAt < 250) {
            float a = 1 - (now - markerAt) / 250f;
            int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2, col = ((int) (a * 255) << 24) | 0xFFFFFF;
            for (int i = 3; i <= 6; i++) {
                g.fill(cx - i, cy - i, cx - i + 1, cy - i + 1, col);
                g.fill(cx + i, cy - i, cx + i + 1, cy - i + 1, col);
                g.fill(cx - i, cy + i, cx - i + 1, cy + i + 1, col);
                g.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, col);
            }
        }
        if (!numbers.get()) return;
        int base = numberColor.get().getPacked();
        for (Num n : nums) {
            double[] s = RenderUtils.toScreen(n.pos, g.guiWidth(), g.guiHeight());
            if (s == null) continue;
            float age = (now - n.born) / 1200f;
            int col = dev.basehunter.gui.Theme.alpha(base, 1 - age * age);
            float sc = 1.2f - age * 0.4f;
            g.pose().pushMatrix();
            g.pose().translate((float) s[0], (float) s[1]);
            g.pose().scale(sc, sc);
            g.text(mc.font, n.text, -mc.font.width(n.text) / 2, 0, col, true);
            g.pose().popMatrix();
        }
    }
}
