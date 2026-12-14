package dev.basehunter;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.basehunter.commands.Commands;
import dev.basehunter.event.EventBus;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.gui.ClickGui;
import dev.basehunter.hud.HudRenderer;
import dev.basehunter.module.Config;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.ModuleList;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.Set;

public class BaseHunter implements ClientModInitializer {
    public static final String MOD_ID = "basehunter";
    public static final Logger LOG = LogUtils.getLogger();
    public static final EventBus EVENT_BUS = new EventBus();
    public static Minecraft mc;

    public static int guiKey = GLFW.GLFW_KEY_X;
    public static String prefix = ".";

    private static final Set<Integer> heldKeys = new HashSet<>();
    private static int saveTimer;

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitializeClient() {
        mc = Minecraft.getInstance();
        LOG.info("Initializing Base Hunter");
        dev.basehunter.util.FreezeWatchdog.start(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir());

        ModuleList.registerAll();
        Config.load();
        dev.basehunter.util.Updater.resumePending();
        dev.basehunter.modules.misc.MenuSettings.syncKey();
        dev.basehunter.hud.ServerStats.init();
        dev.basehunter.util.KillTracker.init();

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.player != null && client.level != null) EVENT_BUS.post(TickEvent.Pre.INSTANCE);
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player != null && client.level != null) EVENT_BUS.post(TickEvent.Post.INSTANCE);
            dev.basehunter.util.FreezeWatchdog.tick();
            handleKeys(client);
            devShot(client);
            dev.basehunter.modules.misc.AutoReconnect.update(client);
            if (dev.basehunter.util.InvUtils.freezeTicks > 0) dev.basehunter.util.InvUtils.freezeTicks--;
            if (++saveTimer >= 200) {
                saveTimer = 0;
                Config.saveIfDirty();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            EVENT_BUS.post(GameLeftEvent.INSTANCE);
            dev.basehunter.util.MapExport.onLeave();
            // Inactive modules still get to clear their per-server state.
            for (Module m : Modules.get().getAll()) if (!m.isActive()) EVENT_BUS.postTo(m, GameLeftEvent.INSTANCE);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> Config.save());
        ClientSendMessageEvents.ALLOW_CHAT.register(Commands::onChat);
        HudElementRegistry.addLast(id("hud"), HudRenderer::render);
        hideWithNoRender(net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.MISC_OVERLAYS, () -> dev.basehunter.modules.render.NoRender.INSTANCE.overlays);
        hideWithNoRender(net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.BOSS_BAR, () -> dev.basehunter.modules.render.NoRender.INSTANCE.bossBar);
        hideWithNoRender(net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.SCOREBOARD, () -> dev.basehunter.modules.render.NoRender.INSTANCE.scoreboard);
        hideWithNoRender(net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.MOB_EFFECTS, () -> dev.basehunter.modules.render.NoRender.INSTANCE.effects);
        net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback.EVENT.register(data ->
            data instanceof dev.basehunter.util.maps.MapTooltipData m ? new dev.basehunter.util.maps.ClientMapTooltip(m.id())
                : data instanceof dev.basehunter.modules.render.ShulkerPreview.Data s ? new dev.basehunter.modules.render.ShulkerPreview.Client(s) : null);
        net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register((stack, context, flag, lines) ->
            dev.basehunter.modules.render.MapPreview.addInfo(stack, lines));
    }

    private static void hideWithNoRender(Identifier element, java.util.function.Supplier<dev.basehunter.settings.Setting<Boolean>> setting) {
        HudElementRegistry.replaceElement(element, original -> (graphics, delta) -> {
            if (dev.basehunter.modules.render.NoRender.INSTANCE != null && dev.basehunter.modules.render.NoRender.hide(setting.get())) return;
            original.extractRenderState(graphics, delta);
        });
    }

    private static final boolean DEV_SHOT = System.getenv("BASEHUNTER_DEVSHOT") != null;
    private static int devTicks;

    /** Dev only (env var BASEHUNTER_DEVSHOT): opens the menu on the title screen and screenshots it. */
    private static void devShot(Minecraft client) {
        if (!DEV_SHOT || devTicks < 0) return;
        if (!(client.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen) && !(client.gui.screen() instanceof ClickGui)) return;
        devTicks++;
        if (devTicks == 20) {
            // Dev only: apply every mixin now so a bad target fails here instead of in-game.
            try {
                org.spongepowered.asm.mixin.MixinEnvironment.getCurrentEnvironment().audit();
                LOG.info("mixin audit ok");
            } catch (Throwable t) {
                LOG.error("mixin audit failed", t);
            }
        }
        if (devTicks == 60) {
            Module ka = Modules.get().get("auto-crystal");
            Module at = Modules.get().get("auto-totem");
            if (!at.isActive()) at.toggle();
            ClickGui.expandForPreview(ka);
            client.gui.setScreen(new ClickGui());
        }
        if (devTicks == 100) {
            net.minecraft.client.Screenshot.grab(client, false);
            LOG.info("devshot saved");
            devTicks = -1;
        }
    }

    private static void handleKeys(Minecraft client) {
        if (client.getWindow() == null) return;
        boolean inGame = client.gui.screen() == null;
        Set<Integer> wanted = new HashSet<>();
        wanted.add(guiKey);
        for (Module m : Modules.get().getAll()) if (m.keybind > 0) wanted.add(m.keybind);

        for (int key : wanted) {
            boolean down = dev.basehunter.util.Keys.isDown(key);
            boolean wasDown = heldKeys.contains(key);
            if (down && !wasDown && inGame) onKeyPressed(client, key);
            if (!down && wasDown) onKeyReleased(key);
            if (down) heldKeys.add(key); else heldKeys.remove(key);
        }
    }

    private static void onKeyPressed(Minecraft client, int key) {
        if (key == guiKey) {
            client.gui.setScreen(new ClickGui());
            return;
        }
        for (Module m : Modules.get().getAll()) {
            if (m.keybind != key) continue;
            if (m.holdMode) { if (!m.isActive()) m.toggle(); continue; }
            m.toggle();
            if (m.chatFeedback) m.info(m.isActive() ? "\u00a7aenabled" : "\u00a7cdisabled");
        }
    }

    private static void onKeyReleased(int key) {
        for (Module m : Modules.get().getAll()) if (m.keybind == key && m.holdMode && m.isActive()) m.toggle();
    }
}
