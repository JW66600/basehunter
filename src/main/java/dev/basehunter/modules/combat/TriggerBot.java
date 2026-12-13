package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.modules.render.EntityFilter;
import dev.basehunter.settings.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;

import java.util.Random;

public class TriggerBot extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> players = sgGeneral.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> mobs = sgGeneral.add(new BoolSetting.Builder().name("hostiles").defaultValue(true).build());
    private final Setting<Boolean> passives = sgGeneral.add(new BoolSetting.Builder().name("passives").defaultValue(false).build());
    private final Setting<Double> charge = sgGeneral.add(new DoubleSetting.Builder().name("charge").description("Attack charge needed (1 = full).").defaultValue(0.95).min(0.1).max(1).sliderRange(0.1, 1).build());
    private final Setting<Integer> minDelay = sgGeneral.add(new IntSetting.Builder().name("min-reaction-ticks").defaultValue(1).range(0, 10).build());
    private final Setting<Integer> maxDelay = sgGeneral.add(new IntSetting.Builder().name("max-reaction-ticks").defaultValue(3).range(0, 20).build());

    private final Random random = new Random();
    private Entity last;
    private int wait;

    public TriggerBot() {
        super(Category.Combat, "trigger-bot", "Attacks whatever you're aiming at, with human-ish reaction time.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.gui.screen() != null || mc.player.isUsingItem()) return;
        if (!(mc.hitResult instanceof EntityHitResult ehr) || !(ehr.getEntity() instanceof LivingEntity le) || !le.isAlive()) { last = null; return; }
        Entity e = ehr.getEntity();
        boolean ok = switch (EntityFilter.kind(e)) {
            case PLAYER -> players.get();
            case HOSTILE -> mobs.get();
            case PASSIVE -> passives.get();
            default -> false;
        };
        if (!ok) return;
        if (e != last) {
            last = e;
            int lo = Math.min(minDelay.get(), maxDelay.get()), hi = Math.max(minDelay.get(), maxDelay.get());
            wait = lo + (hi > lo ? random.nextInt(hi - lo + 1) : 0);
        }
        if (wait > 0) { wait--; return; }
        if (mc.player.getAttackStrengthScale(0.5f) < charge.get()) return;
        mc.gameMode.attack(mc.player, e);
        mc.player.swing(InteractionHand.MAIN_HAND);
    }
}
