package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

public class Fullbright extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> nether = sgGeneral.add(new BoolSetting.Builder().name("in-nether").defaultValue(true).build());
    private final Setting<Boolean> end = sgGeneral.add(new BoolSetting.Builder().name("in-end").defaultValue(true).build());
    private final Setting<Boolean> removeDarkness = sgGeneral.add(new BoolSetting.Builder().name("remove-darkness-blindness").description("Clears the Darkness and Blindness effects (client-side).").defaultValue(true).build());

    public Fullbright() {
        super(Category.Render, "fullbright", "See in the dark (client-side night vision).");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (removeDarkness.get()) {
            mc.player.removeEffect(MobEffects.DARKNESS);
            mc.player.removeEffect(MobEffects.BLINDNESS);
        }
        boolean allowed = !(dev.basehunter.util.Dims.isNether(mc.level) && !nether.get()) && !(dev.basehunter.util.Dims.isEnd(mc.level) && !end.get());
        if (!allowed) { mc.player.removeEffect(MobEffects.NIGHT_VISION); return; }
        MobEffectInstance cur = mc.player.getEffect(MobEffects.NIGHT_VISION);
        if (cur == null || cur.getDuration() < 400) mc.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1200, 0, false, false));
    }

    @Override
    public void onDeactivate() {
        if (mc.player != null) mc.player.removeEffect(MobEffects.NIGHT_VISION);
    }
}
