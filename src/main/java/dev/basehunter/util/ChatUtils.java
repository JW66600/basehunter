package dev.basehunter.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class ChatUtils {
    private ChatUtils() {}

    private static String format(String message, Object... args) {
        String s = args.length == 0 ? message : String.format(message, args);
        return s.replace("(highlight)", "§f").replace("(default)", "§7");
    }

    public static void send(String prefix, String color, String message, Object... args) {
        String text = "\u00a7f\u00a7lBH\u00a78 \u2502 \u00a77" + prefix + "\u00a78 \u00bb " + color + format(message, args).replace("§7", color);
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.gui != null && mc.gui.hud != null) mc.gui.hud.getChat().addClientSystemMessage(Component.literal(text));
        });
    }

    public static void info(String prefix, String message, Object... args) { send(prefix, "§7", message, args); }
    public static void warning(String prefix, String message, Object... args) { send(prefix, "§e", message, args); }
    public static void error(String prefix, String message, Object... args) { send(prefix, "§c", message, args); }
    public static void info(String message, Object... args) { info("Base Hunter", message, args); }

    public static void toast(String title, String text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> net.minecraft.client.gui.components.toasts.SystemToast.add(mc.gui.toastManager(),
            net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
            Component.literal(title), Component.literal(text)));
    }
}
