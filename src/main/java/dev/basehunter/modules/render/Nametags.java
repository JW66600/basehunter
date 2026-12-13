package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.*;
import dev.basehunter.util.Friends;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Big readable nametags through walls: name, health, distance, ping-free gear list and totem pops. Drawn on the HUD layer. */
public class Nametags extends Module {
    public static Nametags INSTANCE;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgInfo = settings.createGroup("Info");

    private final Setting<Boolean> players = sgGeneral.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> mobs = sgGeneral.add(new BoolSetting.Builder().name("mobs").defaultValue(false).build());
    private final Setting<Boolean> items = sgGeneral.add(new BoolSetting.Builder().name("items").description("Dropped item stacks (great for finding loot).").defaultValue(false).build());
    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder().name("range").defaultValue(256).range(16, 1024).build());
    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder().name("scale").description("Size at close range; tags shrink a bit with distance.").defaultValue(1).min(0.5).sliderMax(2).build());
    private final Setting<Boolean> background = sgGeneral.add(new BoolSetting.Builder().name("background").defaultValue(true).build());

    private final Setting<Boolean> health = sgInfo.add(new BoolSetting.Builder().name("health").defaultValue(true).build());
    private final Setting<Boolean> distance = sgInfo.add(new BoolSetting.Builder().name("distance").defaultValue(true).build());
    private final Setting<Boolean> gear = sgInfo.add(new BoolSetting.Builder().name("held-item").description("Shows the item in their hand.").defaultValue(true).build());
    private final Setting<Boolean> armorDurability = sgInfo.add(new BoolSetting.Builder().name("armor-durability").description("Lowest armor durability %, useful in crystal PvP.").defaultValue(true).build());
    private final Setting<Boolean> friendTag = sgInfo.add(new BoolSetting.Builder().name("friend-marker").defaultValue(true).build());

    public Nametags() {
        super(Category.Render, "nametags", "Shows names, health, distance and gear above players, visible through walls.");
        INSTANCE = this;
    }

    private record Tag(double x, double y, double dist, List<String> lines, int color) {}

    public static void renderAll(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (INSTANCE != null && INSTANCE.isActive()) INSTANCE.render(g, delta);
    }

    private void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (mc.level == null || mc.player == null) return;
        Font font = mc.font;
        float pt = delta.getGameTimeDeltaPartialTick(true);
        double r2 = range.get() * (double) range.get();
        List<Tag> tags = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            if (EntityFilter.isSelf(e) || e.distanceToSqr(mc.player) > r2) continue;
            boolean isPlayer = e instanceof Player;
            boolean isItem = e instanceof ItemEntity;
            if (isPlayer ? !players.get() : isItem ? !items.get() : !(mobs.get() && e instanceof LivingEntity)) continue;

            double x = Mth.lerp(pt, e.xOld, e.getX()), y = Mth.lerp(pt, e.yOld, e.getY()) + e.getBbHeight() + 0.5, z = Mth.lerp(pt, e.zOld, e.getZ());
            double[] sp = RenderUtils.toScreen(new Vec3(x, y, z), g.guiWidth(), g.guiHeight());
            if (sp == null) continue;
            double dist = Math.sqrt(e.distanceToSqr(mc.player));

            List<String> lines = new ArrayList<>();
            StringBuilder top = new StringBuilder();
            int color = 0xFFFFFFFF;
            if (isItem) {
                ItemStack st = ((ItemEntity) e).getItem();
                top.append(st.getHoverName().getString()).append(st.getCount() > 1 ? " §7x" + st.getCount() : "");
            } else {
                if (isPlayer && friendTag.get() && Friends.isFriend((Player) e)) { top.append("§b★ "); color = 0xFF80E0FF; }
                top.append("§f").append(e.getName().getString());
                if (health.get() && e instanceof LivingEntity le) {
                    float hp = le.getHealth() + le.getAbsorptionAmount();
                    String c = hp > 15 ? "§a" : hp > 8 ? "§e" : "§c";
                    top.append(" ").append(c).append(String.format("%.1f", hp));
                }
            }
            if (distance.get()) top.append(" §8").append((int) dist).append("m");
            lines.add(top.toString());
            if (e instanceof Player p) {
                StringBuilder sub = new StringBuilder();
                if (gear.get() && !p.getMainHandItem().isEmpty()) sub.append("§7").append(p.getMainHandItem().getHoverName().getString());
                if (armorDurability.get()) {
                    int low = 101;
                    for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                        ItemStack a = p.getItemBySlot(s);
                        if (a.isEmpty() || !a.isDamageableItem()) continue;
                        low = Math.min(low, 100 - a.getDamageValue() * 100 / a.getMaxDamage());
                    }
                    if (low <= 100) sub.append(sub.isEmpty() ? "" : "  ").append(low < 25 ? "§c" : "§7").append("armor ").append(low).append("%");
                    else sub.append(sub.isEmpty() ? "" : "  ").append("§cno armor");
                }
                if (!sub.isEmpty()) lines.add(sub.toString());
            }
            tags.add(new Tag(sp[0], sp[1], dist, lines, color));
        }
        // Far tags first so close ones draw on top
        tags.sort(Comparator.comparingDouble(Tag::dist).reversed());
        for (Tag t : tags) {
            float s = (float) (scale.get() * Mth.clamp(1.4 - t.dist() / 120.0, 0.6, 1.4));
            int w = 0;
            for (String l : t.lines()) w = Math.max(w, font.width(l));
            int h = t.lines().size() * (font.lineHeight + 1);
            g.pose().pushMatrix();
            g.pose().translate((float) t.x(), (float) t.y());
            g.pose().scale(s, s);
            int x0 = -w / 2 - 3, y0 = -h - 2;
            if (background.get()) {
                g.fill(x0, y0, -x0, 1, 0x88000000);
                g.fill(x0, y0, -x0, y0 + 1, 0x30FFFFFF);
            }
            int ly = y0 + 2;
            for (String l : t.lines()) {
                g.text(font, l, -font.width(l) / 2, ly, t.color(), false);
                ly += font.lineHeight + 1;
            }
            g.pose().popMatrix();
        }
    }
}
