package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.MoveUtils;
import net.minecraft.world.phys.Vec3;

/** A big forward boost each time you jump. */
public class LongJump extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Double> boost = sg.add(new DoubleSetting.Builder().name("boost").description("Horizontal speed given on take-off.").defaultValue(1.0).range(0.3, 5).sliderRange(0.3, 3).build());
    private final Setting<Double> height = sg.add(new DoubleSetting.Builder().name("height").description("Upward speed (vanilla jump is 0.42).").defaultValue(0.45).range(0.3, 2).build());
    private final Setting<Boolean> autoDisable = sg.add(new BoolSetting.Builder().name("disable-after-landing").defaultValue(false).build());

    private boolean jumped;

    public LongJump() {
        super(Category.Movement, "long-jump", "Jump much further.");
    }

    @Override
    public void onActivate() { jumped = false; }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if (p.onGround()) {
            if (jumped && autoDisable.get()) { toggle(); return; }
            jumped = false;
            if (mc.options.keyJump.isDown() && MoveUtils.moving()) {
                Vec3 dir = MoveUtils.inputDir();
                if (dir.lengthSqr() < 1e-4) return;
                dir = dir.normalize().scale(boost.get());
                p.setDeltaMovement(dir.x, height.get(), dir.z);
                jumped = true;
            }
        }
    }
}
