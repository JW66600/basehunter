package dev.basehunter.modules.misc;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;

import java.util.Locale;

/**
 * Per-server profiles: on servers in the list, modules in the chosen categories are switched off when you join
 * and blocked from being turned on. Keeps you from walking onto a normal survival server with combat stuff enabled.
 */
public class ServerGuard extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<java.util.List<String>> servers = sgGeneral.add(new StringListSetting.Builder().name("servers")
        .description("Server addresses this applies to (part of the address is enough).")
        .defaultValue("donutsmp.net", "hypixel.net", "minemen.club", "pvp.land", "mineplex.com", "cubecraft.net").build());
    private final Setting<Boolean> combat = sgGeneral.add(new BoolSetting.Builder().name("block-combat").defaultValue(true).build());
    private final Setting<Boolean> movement = sgGeneral.add(new BoolSetting.Builder().name("block-movement").defaultValue(true).build());
    private final Setting<Boolean> player = sgGeneral.add(new BoolSetting.Builder().name("block-player").defaultValue(true).build());
    private final Setting<Boolean> render = sgGeneral.add(new BoolSetting.Builder().name("block-render").defaultValue(false).build());
    private final Setting<Boolean> base = sgGeneral.add(new BoolSetting.Builder().name("block-base-hunting").defaultValue(true).build());
    private final Setting<java.util.List<String>> allowed = sgGeneral.add(new StringListSetting.Builder().name("always-allowed")
        .description("Modules that stay allowed anyway.").defaultValue("hud", "waypoints", "zoom", "fullbright", "no-weather", "auto-reconnect", "panic").build());

    private String lastServer = "";
    private boolean onGuarded;

    public ServerGuard() {
        super(Category.Misc, "server-guard", "Auto-disables chosen module categories on servers where clients aren't allowed.");
    }

    private boolean blocked(Module m) {
        if (m == this || allowed.get().contains(m.name)) return false;
        return switch (m.category) {
            case Combat -> combat.get();
            case Movement -> movement.get();
            case Player -> player.get();
            case Render -> render.get();
            case BaseHunting -> base.get();
            default -> false;
        };
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        var sd = mc.getCurrentServer();
        String ip = sd == null ? "" : sd.ip.toLowerCase(Locale.ROOT);
        if (!ip.equals(lastServer)) {
            lastServer = ip;
            onGuarded = !ip.isEmpty() && servers.get().stream().anyMatch(s -> !s.isBlank() && ip.contains(s.toLowerCase(Locale.ROOT).trim()));
            if (onGuarded) info("Guarded server (highlight)%s(default): blocked modules are off.", ip);
        }
        if (!onGuarded) return;
        for (Module m : Modules.get().getAll()) {
            if (m.isActive() && blocked(m)) {
                m.toggle();
                warning("(highlight)%s(default) is blocked on this server.", m.title);
            }
        }
    }

    @Override
    public String getInfoString() { return onGuarded ? "guarded" : null; }
}
