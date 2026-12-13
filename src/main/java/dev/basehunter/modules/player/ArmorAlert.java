package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.ChatUtils;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;

import java.util.EnumMap;
import java.util.Map;

/** Warns you when a piece of armor (or elytra) is about to break. */
public class ArmorAlert extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> percent = sgGeneral.add(new IntSetting.Builder().name("warn-at-percent").defaultValue(20).range(1, 80).build());
    private final Setting<Boolean> sound = sgGeneral.add(new BoolSetting.Builder().name("sound").defaultValue(true).build());
    private final Setting<Boolean> toast = sgGeneral.add(new BoolSetting.Builder().name("toast").defaultValue(true).build());

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private final Map<EquipmentSlot, Boolean> warned = new EnumMap<>(EquipmentSlot.class);

    public ArmorAlert() {
        super(Category.Player, "armor-alert", "Warns when your armor or elytra is about to break.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        for (EquipmentSlot s : SLOTS) {
            var it = mc.player.getItemBySlot(s);
            if (it.isEmpty() || !it.isDamageableItem()) { warned.put(s, false); continue; }
            int pct = 100 - it.getDamageValue() * 100 / it.getMaxDamage();
            boolean low = pct <= percent.get();
            if (low && !warned.getOrDefault(s, false)) {
                String name = it.getHoverName().getString();
                warning("(highlight)%s(default) is at (highlight)%d%%(default)!", name, pct);
                if (toast.get()) ChatUtils.toast("Armor low", name + " " + pct + "%");
                if (sound.get()) mc.player.playSound(SoundEvents.ITEM_BREAK.value(), 0.6f, 1.4f);
            }
            warned.put(s, low);
        }
    }
}
