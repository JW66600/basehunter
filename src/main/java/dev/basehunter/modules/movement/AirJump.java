package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class AirJump extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> hold = sgGeneral.add(new BoolSetting.Builder().name("hold-to-fly").description("Keep jumping while the key is held (otherwise one jump per press).").defaultValue(false).build());

    private boolean wasDown;

    public AirJump() {
        super(Category.Movement, "air-jump", "Jump again in mid-air.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        boolean down = mc.options.keyJump.isDown();
        if (down && (hold.get() || !wasDown) && !mc.player.onGround() && mc.gui.screen() == null) mc.player.jumpFromGround();
        wasDown = down;
    }
}
