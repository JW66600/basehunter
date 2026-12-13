package dev.basehunter.modules.movement;

import dev.basehunter.mixin.KeyMappingAccessor;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;
import dev.basehunter.util.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.util.Mth;

/** Walk, jump and look around (arrow keys) while a menu is open. */
public class InventoryMove extends Module {
    public static InventoryMove INSTANCE;
    private final SettingGroup sg = settings.getDefaultGroup();
    public final Setting<Boolean> jump = sg.add(new BoolSetting.Builder().name("jump").defaultValue(true).build());
    public final Setting<Boolean> sneak = sg.add(new BoolSetting.Builder().name("sneak").defaultValue(false).build());
    public final Setting<Boolean> arrowLook = sg.add(new BoolSetting.Builder().name("arrow-keys-look").description("Turn with the arrow keys while in a menu.").defaultValue(true).build());

    public InventoryMove() {
        super(Category.Movement, "inventory-move", "Keep walking while inventories and other menus are open.");
        INSTANCE = this;
    }

    /** True when movement keys should be read even though a screen is open. */
    public static boolean active() {
        if (INSTANCE == null || !INSTANCE.isActive()) return false;
        Screen s = INSTANCE.mc.gui.screen();
        if (s == null || s instanceof ChatScreen || s instanceof AbstractSignEditScreen || s instanceof BookEditScreen) return false;
        return !(s.getFocused() instanceof EditBox);
    }

    public static boolean down(KeyMapping k) {
        InputConstants.Key key = ((KeyMappingAccessor) k).basehunter$getKey();
        if (key == null || key.getValue() < 0) return false;
        return key.getType() == InputConstants.Type.MOUSE ? Keys.isDown(Keys.MOUSE + key.getValue()) : Keys.isDown(key.getValue());
    }

    /** Called every frame-ish from the input tick. */
    public void look() {
        if (!arrowLook.get() || mc.player == null) return;
        float speed = 4f;
        if (Keys.isDown(InputConstants.KEY_LEFT)) mc.player.setYRot(mc.player.getYRot() - speed);
        if (Keys.isDown(InputConstants.KEY_RIGHT)) mc.player.setYRot(mc.player.getYRot() + speed);
        if (Keys.isDown(InputConstants.KEY_UP)) mc.player.setXRot(Mth.clamp(mc.player.getXRot() - speed, -90, 90));
        if (Keys.isDown(InputConstants.KEY_DOWN)) mc.player.setXRot(Mth.clamp(mc.player.getXRot() + speed, -90, 90));
    }
}
