package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.mixin.MultiPlayerGameModeAccessor;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.DoubleSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;

/** Mines faster by speeding up and finishing the break early. */
public class SpeedMine extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Double> multiplier = sg.add(new DoubleSetting.Builder().name("multiplier")
        .description("Break progress speed-up.").defaultValue(1.3).range(1, 3).build());
    private final Setting<Double> finishAt = sg.add(new DoubleSetting.Builder().name("finish-at")
        .description("Break the block once it's this far along (1 = vanilla). The server checks this, so don't go too low.").defaultValue(0.8).range(0.5, 1).build());

    private float last;

    public SpeedMine() {
        super(Category.Player, "speed-mine", "Mine blocks faster.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.gameMode == null || !mc.gameMode.isDestroying()) { last = 0; return; }
        MultiPlayerGameModeAccessor a = (MultiPlayerGameModeAccessor) mc.gameMode;
        float p = a.basehunter$getDestroyProgress();
        if (p > last) p += (float) ((p - last) * (multiplier.get() - 1));
        if (p >= finishAt.get()) p = 1f;
        a.basehunter$setDestroyProgress(p);
        last = p;
    }
}
