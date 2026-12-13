package dev.basehunter.util;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PlaceUtils {
    private PlaceUtils() {}

    public static boolean replaceable(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level.getBlockState(pos).canBeReplaced();
    }

    /** Places the held block at pos by clicking a solid neighbour. Returns true if a click was sent. */
    public static boolean place(BlockPos pos, InteractionHand hand, boolean swing) {
        Minecraft mc = Minecraft.getInstance();
        if (!replaceable(pos)) return false;
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (replaceable(n)) continue;
            Direction face = d.getOpposite();
            Vec3 hit = Vec3.atCenterOf(n).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            mc.gameMode.useItemOn(mc.player, hand, new BlockHitResult(hit, face, n, false));
            if (swing) mc.player.swing(hand);
            return true;
        }
        return false;
    }
}
