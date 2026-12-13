package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;

/** What you're looking at: block name, id, position, hardness, best tool, light, or the entity's health. */
public class BlockInfo extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> showId = sg.add(new BoolSetting.Builder().name("registry-id").defaultValue(true).build());
    private final Setting<Boolean> showPos = sg.add(new BoolSetting.Builder().name("position").defaultValue(true).build());
    private final Setting<Boolean> showHardness = sg.add(new BoolSetting.Builder().name("hardness-and-tool").defaultValue(true).build());
    private final Setting<Boolean> showLight = sg.add(new BoolSetting.Builder().name("light-level").defaultValue(true).build());
    private final Setting<Boolean> showProps = sg.add(new BoolSetting.Builder().name("block-states").description("Facing, age, waterlogged and other properties.").defaultValue(false).build());
    private final Setting<Boolean> entities = sg.add(new BoolSetting.Builder().name("entities").defaultValue(true).build());

    public BlockInfo() { super("block-info", "Info about the block or entity under your crosshair.", 0.5, 0.09, false); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        HitResult hit = mc.hitResult;
        ItemStack icon = ItemStack.EMPTY;
        String title;
        List<String> lines = new ArrayList<>();
        if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = bh.getBlockPos();
            BlockState st = mc.level.getBlockState(pos);
            icon = new ItemStack(st.getBlock().asItem());
            title = st.getBlock().getName().getString();
            if (showId.get()) lines.add("§8" + BuiltInRegistries.BLOCK.getKey(st.getBlock()));
            if (showPos.get()) lines.add("§7" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + " §8(" + bh.getDirection().getName() + ")");
            if (showHardness.get()) {
                float hard = st.getDestroySpeed(mc.level, pos);
                lines.add("§7Hardness §f" + (hard < 0 ? "unbreakable" : String.format("%.1f", hard)) + (st.requiresCorrectToolForDrops() ? " §7needs §f" + tool(st) : ""));
            }
            if (showLight.get()) lines.add("§7Light §f" + mc.level.getMaxLocalRawBrightness(pos.relative(bh.getDirection())));
            if (showProps.get()) for (var p : st.getProperties()) lines.add("§7" + p.getName() + " §f" + st.getValue(p));
        } else if (entities.get() && hit instanceof EntityHitResult eh) {
            var e = eh.getEntity();
            title = e.getName().getString();
            if (showId.get()) lines.add("§8" + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()));
            if (e instanceof LivingEntity le) lines.add("§7Health §f" + String.format("%.1f / %.1f", le.getHealth(), le.getMaxHealth()));
            lines.add("§7Distance §f" + String.format("%.1f", mc.player.distanceTo(e)));
        } else if (editing()) {
            title = "Block info";
            lines.add("§7Look at a block");
        } else return false;

        int maxW = tw(title);
        for (String l : lines) maxW = Math.max(maxW, tw(l));
        boolean hasIcon = !icon.isEmpty();
        int left = hasIcon ? 24 : 5;
        size(left + maxW + 6, Math.max(22, 4 + (lines.size() + 1) * lh()));
        panel(g, 0, 0, w, h);
        if (hasIcon) g.item(icon, 4, (h - 16) / 2);
        text(g, title, left, 3, 0xFFF4F4F5);
        for (int i = 0; i < lines.size(); i++) text(g, lines.get(i), left, 3 + (i + 1) * lh(), -1);
        return true;
    }

    private static String tool(BlockState st) {
        if (st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)) return "pickaxe";
        if (st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE)) return "axe";
        if (st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL)) return "shovel";
        if (st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_HOE)) return "hoe";
        return "tool";
    }
}
