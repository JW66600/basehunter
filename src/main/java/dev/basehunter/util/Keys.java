package dev.basehunter.util;

import com.mojang.blaze3d.platform.InputConstants;

public final class Keys {
    private Keys() {}

    /** Mouse buttons are stored as MOUSE + button so they fit in the same int as keyboard keys. */
    public static final int MOUSE = 1000;

    public static boolean isDown(int key) {
        var w = net.minecraft.client.Minecraft.getInstance().getWindow();
        if (key >= MOUSE) return org.lwjgl.glfw.GLFW.glfwGetMouseButton(w.handle(), key - MOUSE) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        return InputConstants.isKeyDown(w, key);
    }

    public static String name(int key) {
        if (key <= 0) return "None";
        if (key >= MOUSE) return switch (key - MOUSE) { case 1 -> "Right Mouse"; case 2 -> "Middle Mouse"; case 3 -> "Mouse 4"; case 4 -> "Mouse 5"; default -> "Mouse " + (key - MOUSE + 1); };
        try {
            return InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
        } catch (Exception e) {
            return "Key " + key;
        }
    }

    /** Parses names like "g", "rshift", "f6", "key.keyboard.g". Returns -1 for none/unknown. */
    public static int parse(String s) {
        s = s.trim().toLowerCase();
        if (s.equals("none") || s.isEmpty()) return -1;
        if (s.equals("mmb") || s.equals("middle")) return MOUSE + 2;
        if (s.equals("rmb") || s.equals("right") || s.equals("rightclick")) return MOUSE + 1;
        if (s.matches("mouse[0-9]+")) return MOUSE + Integer.parseInt(s.substring(5)) - 1;
        s = switch (s) {
            case "rshift" -> "right.shift";
            case "lshift" -> "left.shift";
            case "rctrl" -> "right.control";
            case "lctrl" -> "left.control";
            case "ralt" -> "right.alt";
            case "lalt" -> "left.alt";
            default -> s;
        };
        String full = s.startsWith("key.") ? s : "key.keyboard." + s;
        try {
            InputConstants.Key k = InputConstants.getKey(full);
            return k == InputConstants.UNKNOWN ? -1 : k.getValue();
        } catch (Exception e) {
            return -1;
        }
    }
}
