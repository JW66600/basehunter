package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public class AutoTool extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> antiBreak = sgGeneral.add(new BoolSetting.Builder().name("anti-break").description("Won't pick tools with under 10 durability.").defaultValue(true).build());

    public AutoTool() {
        super(Category.Player, "auto-tool", "Switches to the best hotbar tool for the block you're mining.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!mc.options.keyAttack.isDown() || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.BLOCK) return;
        BlockState state = mc.level.getBlockState(((BlockHitResult) mc.hitResult).getBlockPos());
        if (state.isAir()) return;
        var inv = mc.player.getInventory();
        int best = inv.getSelectedSlot();
        float bestSpeed = usable(inv.getItem(best)) ? inv.getItem(best).getDestroySpeed(state) : 1f;
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getItem(i);
            if (!usable(s)) continue;
            float sp = s.getDestroySpeed(state);
            if (sp > bestSpeed + 0.01f) { bestSpeed = sp; best = i; }
        }
        if (best != inv.getSelectedSlot()) inv.setSelectedSlot(best);
    }

    private boolean usable(ItemStack s) {
        return !antiBreak.get() || !s.isDamageableItem() || s.getMaxDamage() - s.getDamageValue() >= 10;
    }
}
