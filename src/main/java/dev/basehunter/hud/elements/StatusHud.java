package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/** Small badges for things you want to notice: sneaking, sprinting, flying, low health, fire, falling, low food. */
public class StatusHud extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> lowHealth = sg.add(new IntSetting.Builder().name("low-health").description("Warn at or below this many hearts (x2 = hp).").defaultValue(8).range(1, 20).build());
    private final Setting<Integer> fallWarn = sg.add(new IntSetting.Builder().name("fall-warning").description("Warn once you've fallen this many blocks.").defaultValue(4).range(2, 30).build());
    private final Setting<Boolean> movement = sg.add(new BoolSetting.Builder().name("movement-states").description("Sneaking, sprinting, flying, swimming, gliding.").defaultValue(true).build());

    public StatusHud() { super("status-indicators", "Badges for low health, falling, fire, hunger and movement states.", 0.5, 0.70, true); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        var p = mc.player;
        List<String> tags = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        boolean blink = System.currentTimeMillis() / 400 % 2 == 0;
        if (p.getHealth() + p.getAbsorptionAmount() <= lowHealth.get()) { tags.add("LOW HEALTH"); cols.add(blink ? 0xFFFFFFFF : 0xFF505050); }
        if (p.fallDistance >= fallWarn.get() && !p.isFallFlying()) { tags.add("FALLING " + (int) p.fallDistance); cols.add(0xFFE6E6E6); }
        if (p.isOnFire() && !p.fireImmune()) { tags.add("ON FIRE"); cols.add(0xFFB4B4B4); }
        if (p.getFoodData().getFoodLevel() <= 6) { tags.add("HUNGRY"); cols.add(0xFFA0A0A0); }
        if (p.getAirSupply() < p.getMaxAirSupply() && p.isUnderWater()) { tags.add("AIR " + Math.max(0, p.getAirSupply() / 20)); cols.add(0xFFC8C8C8); }
        if (movement.get()) {
            if (p.isShiftKeyDown()) { tags.add("SNEAK"); cols.add(0xFFA1A1A6); }
            if (p.isSprinting()) { tags.add("SPRINT"); cols.add(0xFFF4F4F5); }
            if (p.getAbilities().flying) { tags.add("FLYING"); cols.add(0xFFF4F4F5); }
            if (p.isFallFlying()) { tags.add("ELYTRA"); cols.add(0xFFF4F4F5); }
            if (p.isSwimming()) { tags.add("SWIM"); cols.add(0xFFC8C8C8); }
        }
        if (tags.isEmpty() && editing()) { tags.add("STATUS"); cols.add(0xFFA1A1A6); }
        if (tags.isEmpty()) return false;
        int x = 0;
        for (String t : tags) x += tw(t) + 10;
        size(x - 2, lh() + 4);
        x = 0;
        for (int i = 0; i < tags.size(); i++) {
            int tw = tw(tags.get(i)) + 8;
            dev.basehunter.gui.Theme.pill(g, x, 0, x + tw, h, 0xB009090B);
            dev.basehunter.gui.Theme.rborder(g, x, 0, x + tw, h, h / 2, dev.basehunter.gui.Theme.alpha(cols.get(i), 0.5f));
            text(g, tags.get(i), x + 4, 2, cols.get(i));
            x += tw + 2;
        }
        return true;
    }
}
