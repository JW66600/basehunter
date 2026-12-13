package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class AutoSprint extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> allDirections = sgGeneral.add(new BoolSetting.Builder().name("all-directions").description("Sprint sideways and backwards too (easy for anticheats to spot).").defaultValue(false).build());
    private final Setting<Boolean> keepSprint = sgGeneral.add(new BoolSetting.Builder().name("ignore-hunger").description("Try to sprint even when hunger is too low.").defaultValue(false).build());
    private final Setting<Boolean> notWhileUsing = sgGeneral.add(new BoolSetting.Builder().name("pause-while-using").description("Don't sprint while eating / blocking.").defaultValue(true).build());

    public AutoSprint() {
        super(Category.Movement, "auto-sprint", "Always sprint when moving.");
        showInArrayList = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if (p.isShiftKeyDown() || (notWhileUsing.get() && p.isUsingItem())) return;
        if (!keepSprint.get() && p.getFoodData().getFoodLevel() <= 6) return;
        boolean moving = allDirections.get()
            ? mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown()
            : mc.options.keyUp.isDown();
        if (moving && !p.horizontalCollision) p.setSprinting(true);
    }
}
