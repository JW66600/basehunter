package dev.basehunter.modules.misc;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** Reconnects after a kick / disconnect. Updated every client tick from BaseHunter (works outside a world). */
public class AutoReconnect extends Module {
    public static AutoReconnect INSTANCE;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder().name("delay-seconds").defaultValue(5).range(1, 120).build());
    private final Setting<Integer> maxTries = sgGeneral.add(new IntSetting.Builder().name("max-attempts").description("0 = keep trying forever.").defaultValue(0).range(0, 100).build());

    private ServerData lastServer;
    private int ticks = -1, tries;

    public AutoReconnect() {
        super(Category.Misc, "auto-reconnect", "Rejoins the server automatically after you get kicked or lose connection.");
        INSTANCE = this;
    }

    public static void update(Minecraft mc) {
        if (INSTANCE == null) return;
        if (mc.getCurrentServer() != null && mc.level != null) { INSTANCE.lastServer = mc.getCurrentServer(); INSTANCE.tries = 0; }
        if (!INSTANCE.isActive()) return;
        INSTANCE.tick(mc);
    }

    private void tick(Minecraft mc) {
        if (!(mc.gui.screen() instanceof DisconnectedScreen) || lastServer == null) { ticks = -1; return; }
        if (maxTries.get() > 0 && tries >= maxTries.get()) return;
        if (ticks < 0) ticks = delay.get() * 20;
        if (ticks-- > 0) return;
        tries++;
        ServerData data = lastServer;
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(data.ip), data, false, null);
        ticks = -1;
    }
}
