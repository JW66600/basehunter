package dev.basehunter.util;

import net.minecraft.world.level.Level;

public final class Dims {
    private Dims() {}

    public static boolean isNether(Level level) {
        return level.dimension() == Level.NETHER;
    }

    public static boolean isEnd(Level level) {
        return level.dimension() == Level.END;
    }

    public static boolean isOverworld(Level level) {
        return level.dimension() == Level.OVERWORLD;
    }

    public static String name(Level level) {
        if (level == null) return "unknown";
        if (isNether(level)) return "nether";
        if (isEnd(level)) return "end";
        if (isOverworld(level)) return "overworld";
        return level.dimension().identifier().getPath();
    }
}
