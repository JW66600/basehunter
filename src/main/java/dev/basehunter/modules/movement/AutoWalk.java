package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class AutoWalk extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> sprint = sgGeneral.add(new BoolSetting.Builder().name("sprint").defaultValue(true).build());
    private final Setting<Boolean> jumpObstacles = sgGeneral.add(new BoolSetting.Builder().name("jump-over-blocks").defaultValue(true).build());
    private final Setting<Boolean> stopInScreens = sgGeneral.add(new BoolSetting.Builder().name("stop-in-menus").defaultValue(false).build());

    public AutoWalk() {
        super(Category.Movement, "auto-walk", "Holds W for you. Great for long trips while hunting.");
    }

    @Override
    public void onDeactivate() {
        mc.options.keyUp.setDown(false);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        boolean go = !(stopInScreens.get() && mc.gui.screen() != null);
        mc.options.keyUp.setDown(go);
        if (!go) return;
        if (sprint.get()) mc.player.setSprinting(true);
        if (jumpObstacles.get() && mc.player.horizontalCollision && mc.player.onGround()) mc.player.jumpFromGround();
    }
}
