package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.mixin.MinecraftAccessor;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Items;

public class FastPlace extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder().name("delay").description("Ticks between uses (vanilla = 4).").defaultValue(0).range(0, 4).build());
    private final Setting<Boolean> blocksOnly = sgGeneral.add(new BoolSetting.Builder().name("blocks-only").description("Only speed up block placing.").defaultValue(false).build());
    private final Setting<Boolean> crystals = sgGeneral.add(new BoolSetting.Builder().name("include-crystals").description("Also speed up end crystals when blocks-only is on.").defaultValue(true).visible(blocksOnly::get).build());

    public FastPlace() {
        super(Category.Player, "fast-place", "Less delay between placing blocks / using items.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        var held = mc.player.getMainHandItem();
        if (blocksOnly.get() && !(held.getItem() instanceof BlockItem) && !(crystals.get() && held.is(Items.END_CRYSTAL))) return;
        ((MinecraftAccessor) mc).basehunter$setRightClickDelay(delay.get());
    }
}
