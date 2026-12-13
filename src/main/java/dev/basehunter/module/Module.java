package dev.basehunter.module;

import dev.basehunter.BaseHunter;
import dev.basehunter.settings.Settings;
import dev.basehunter.util.ChatUtils;
import net.minecraft.client.Minecraft;

public abstract class Module {
    protected final Minecraft mc = Minecraft.getInstance();

    public final Category category;
    public final String name, title, description;
    public final Settings settings = new Settings();

    /** GLFW key code, -1 = unbound. */
    public int keybind = -1;
    /** Hold mode: on only while the key is held down. */
    public boolean holdMode;
    public boolean showInArrayList = true;
    public boolean chatFeedback = true;
    /** Turned on automatically the first time a config doesn't mention this module. */
    public boolean enabledByDefault;
    private boolean active;

    protected Module(Category category, String name, String description) {
        this.category = category;
        this.name = name;
        this.title = dev.basehunter.settings.Setting.titleOf(name);
        this.description = description;
    }

    public boolean isActive() { return active; }

    public void toggle() {
        active = !active;
        if (active) {
            BaseHunter.EVENT_BUS.subscribe(this);
            try { onActivate(); } catch (Exception e) { BaseHunter.LOG.error("onActivate failed for " + name, e); }
        } else {
            try { onDeactivate(); } catch (Exception e) { BaseHunter.LOG.error("onDeactivate failed for " + name, e); }
            BaseHunter.EVENT_BUS.unsubscribe(this);
        }
        Config.markDirty();
        if (!Config.isLoading() && !(this instanceof dev.basehunter.hud.HudElement)) {
            var n = Modules.get().get(dev.basehunter.hud.elements.NotificationsHud.class);
            if (n != null && n.isActive() && n.toggles.get())
                dev.basehunter.hud.Notifications.push(title, active ? "Enabled" : "Disabled", active ? dev.basehunter.hud.Notifications.Kind.GOOD : dev.basehunter.hud.Notifications.Kind.INFO);
        }
    }

    public void setActive(boolean a) { if (a != active) toggle(); }

    private long chatWindowStart;
    private int chatWindowCount, chatSuppressed;

    /** Like info(), but at most 4 lines per 3 seconds; the rest are summarised so busy areas can't flood chat. */
    public void infoThrottled(String message, Object... args) {
        long now = System.currentTimeMillis();
        if (now - chatWindowStart > 3000) {
            if (chatSuppressed > 0) info("(highlight)+%d(default) more (saved to the log files).", chatSuppressed);
            chatWindowStart = now;
            chatWindowCount = 0;
            chatSuppressed = 0;
        }
        if (chatWindowCount++ < 4) info(message, args);
        else chatSuppressed++;
    }

    public void onActivate() {}
    public void onDeactivate() {}

    /** Shown next to the module name in the HUD list. */
    public String getInfoString() { return null; }

    public void info(String message, Object... args) { ChatUtils.info(title, message, args); }
    public void warning(String message, Object... args) { ChatUtils.warning(title, message, args); }
    public void error(String message, Object... args) { ChatUtils.error(title, message, args); }
}
