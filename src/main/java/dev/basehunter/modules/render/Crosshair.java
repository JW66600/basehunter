package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Custom crosshair: styles, size, gap, colour, outline, and a gap that opens while you move or recharge. */
public class Crosshair extends Module {
    public enum Style { Cross, Dot, Circle, CrossDot, T, Square }
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Style> style = sg.add(new EnumSetting.Builder<Style>().name("style").defaultValue(Style.CrossDot).build());
    private final Setting<Integer> size = sg.add(new IntSetting.Builder().name("size").defaultValue(4).range(1, 20).build());
    private final Setting<Integer> gap = sg.add(new IntSetting.Builder().name("gap").defaultValue(2).range(0, 12).build());
    private final Setting<Integer> thickness = sg.add(new IntSetting.Builder().name("thickness").defaultValue(1).range(1, 4).build());
    private final Setting<SettingColor> color = sg.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 230)).build());
    private final Setting<Boolean> outline = sg.add(new BoolSetting.Builder().name("outline").description("Dark outline so it shows on bright blocks.").defaultValue(true).build());
    private final Setting<Boolean> dynamic = sg.add(new BoolSetting.Builder().name("dynamic-gap").description("The gap opens while you move and while your attack recharges.").defaultValue(true).build());
    private final Setting<Boolean> targetColor = sg.add(new BoolSetting.Builder().name("target-color").description("Turns red when you're aiming at a living entity.").defaultValue(true).build());
    private final Setting<Boolean> cooldown = sg.add(new BoolSetting.Builder().name("cooldown-bar").description("A thin bar under the crosshair while your attack recharges.").defaultValue(true).build());

    private float shownGap;

    public Crosshair() { super(Category.Render, "crosshair", "Custom crosshair with styles, dynamic gap and a target colour."); showInArrayList = false; }

    public static boolean replacesVanilla() {
        Crosshair c = Modules.get().get(Crosshair.class);
        return c != null && c.isActive();
    }

    public static void renderHud(GuiGraphicsExtractor g) {
        Crosshair c = Modules.get().get(Crosshair.class);
        if (c != null && c.isActive()) c.draw(g);
    }

    private void draw(GuiGraphicsExtractor g) {
        if (!mc.options.getCameraType().isFirstPerson()) return;
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
        float target = gap.get();
        float charge = mc.player.getAttackStrengthScale(0);
        if (dynamic.get()) {
            double sp = Math.hypot(mc.player.getX() - mc.player.xOld, mc.player.getZ() - mc.player.zOld);
            target += (float) Math.min(4, sp * 12) + (1 - charge) * 4;
        }
        shownGap += (target - shownGap) * 0.3f;
        int gp = Math.round(shownGap), sz = size.get(), t = thickness.get();
        int col = color.get().getPacked();
        if (targetColor.get() && mc.crosshairPickEntity instanceof net.minecraft.world.entity.LivingEntity) col = 0xFFFFFFFF;
        if (outline.get()) shape(g, cx, cy, gp, sz, t, 0xB0000000, 1);
        shape(g, cx, cy, gp, sz, t, col, 0);
        if (cooldown.get() && charge < 1f) {
            int w = 16, fill = Math.round(w * charge);
            g.fill(cx - w / 2, cy + gp + sz + 4, cx + w / 2, cy + gp + sz + 6, 0x80000000);
            g.fill(cx - w / 2, cy + gp + sz + 4, cx - w / 2 + fill, cy + gp + sz + 6, col);
        }
    }

    /** o = outline grow. */
    private void shape(GuiGraphicsExtractor g, int cx, int cy, int gp, int sz, int t, int col, int o) {
        int h = t / 2;
        switch (style.get()) {
            case Dot -> g.fill(cx - h - 1 - o, cy - h - 1 - o, cx - h + t + 1 + o, cy - h + t + 1 + o, col);
            case Circle -> {
                int r = gp + sz;
                for (int i = 0; i < 48; i++) {
                    double a = Math.PI * 2 * i / 48;
                    int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
                    g.fill(x - o, y - o, x + t + o, y + t + o, col);
                }
                g.fill(cx - o, cy - o, cx + 1 + o, cy + 1 + o, col);
            }
            case Square -> dev.basehunter.gui.Theme.rborder(g, cx - gp - sz - o, cy - gp - sz - o, cx + gp + sz + 1 + o, cy + gp + sz + 1 + o, 0, col);
            default -> {
                // arms: left, right, (top unless T), bottom
                g.fill(cx - gp - sz - o, cy - h - o, cx - gp + o, cy - h + t + o, col);
                g.fill(cx + gp + 1 - o, cy - h - o, cx + gp + sz + 1 + o, cy - h + t + o, col);
                if (style.get() != Style.T) g.fill(cx - h - o, cy - gp - sz - o, cx - h + t + o, cy - gp + o, col);
                g.fill(cx - h - o, cy + gp + 1 - o, cx - h + t + o, cy + gp + sz + 1 + o, col);
                if (style.get() == Style.CrossDot) g.fill(cx - o, cy - o, cx + 1 + o, cy + 1 + o, col);
            }
        }
    }
}
