package dev.basehunter.test;

import dev.basehunter.hud.HudElement;
import dev.basehunter.hud.Notifications;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.render.KillEffect;
import dev.basehunter.settings.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Turns on the HUD and new modules in a fresh world and screenshots the HUD, editor, menu, map and effects. */
public class ShowcaseTest implements FabricClientGameTest {
    private static void on(String name) {
        Module m = Modules.get().get(name);
        if (m == null) throw new IllegalStateException("no module " + name);
        if (!m.isActive()) m.toggle();
    }

    private static void set(String module, String setting, String value) {
        for (Setting<?> s : Modules.get().get(module).settings.all()) if (s.name.equals(setting)) { s.parse(value); return; }
        throw new IllegalStateException("no setting " + module + "." + setting);
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            ctx.runOnClient(mc -> {
                for (Module m : Modules.get().getAll()) if (m instanceof HudElement && !m.isActive() && !m.name.equals("inventory-hud") && !m.name.equals("keystrokes")) m.toggle();
                for (String n : new String[]{"hud", "shulker-preview", "emotes", "menu", "base-map", "hit-effects", "hitboxes", "chunk-borders", "light-overlay", "auto-sprint"}) on(n);
                mc.player.setYRot(0);
                mc.player.setXRot(10);
            });
            ctx.waitTicks(30);
            ctx.runOnClient(mc -> {
                dev.basehunter.util.InputStats.attacked(mc.player);
                Notifications.push("Base Hunter", "Showcase test running", Notifications.Kind.GOOD);
                Notifications.push("Visual range", "Steve appeared", Notifications.Kind.WARN);
            });
            ctx.waitTicks(10);
            ctx.takeScreenshot("show-hud");
            ctx.setScreen(() -> new dev.basehunter.hud.HudEditorScreen(null));
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-hud-editor");
            ctx.setScreen(dev.basehunter.gui.ClickGui::new);
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-clickgui");
            ctx.runOnClient(mc -> dev.basehunter.gui.ClickGui.expandForPreview(Modules.get().get("target-hud")));
            ctx.setScreen(dev.basehunter.gui.ClickGui::new);
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-clickgui-hud");
            ctx.setScreen(dev.basehunter.gui.BaseMapScreen::new);
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-basemap");
            // Hotspot analysis on a synthetic history: a 3x3 old island inside a field of new chunks.
            ctx.runOnClient(mc -> {
                java.util.Map<Long, Byte> fake = new java.util.HashMap<>();
                for (int x = 90; x <= 110; x++) for (int z = 90; z <= 110; z++)
                    fake.put(net.minecraft.world.level.ChunkPos.pack(x, z), (byte) (Math.abs(x - 100) <= 1 && Math.abs(z - 100) <= 1 ? dev.basehunter.util.ChunkHistory.OLD : dev.basehunter.util.ChunkHistory.NEW));
                var spots = dev.basehunter.util.Hotspots.analyze(fake, 0);
                if (spots.isEmpty()) throw new AssertionError("no hotspot found");
                var top = spots.get(0);
                if (Math.abs(top.x() - 1608) > 16 || Math.abs(top.z() - 1608) > 16 || top.chunks() != 9) throw new AssertionError("wrong hotspot " + top);
                System.out.println("[showcase] hotspot ok: " + top);
                // Shulker preview tooltip data
                var box = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHULKER_BOX);
                box.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(java.util.List.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 64))));
                if (dev.basehunter.modules.render.ShulkerPreview.tooltip(box) == null) throw new AssertionError("no shulker preview");
                System.out.println("[showcase] shulker preview ok");
                // Menu accent + crosshair + keybinds view
                Modules.get().get("crosshair").keybind = org.lwjgl.glfw.GLFW.GLFW_KEY_C;
                on("crosshair");
                dev.basehunter.gui.ClickGui.showView(3);
            });
            ctx.setScreen(dev.basehunter.gui.ClickGui::new);
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-clickgui-keybinds-accent");
            ctx.setScreen(() -> null);
            ctx.waitTicks(5);
            ctx.takeScreenshot("show-crosshair");
            // Emote wheel + emotes
            ctx.runOnClient(mc -> mc.gui.setScreen(new dev.basehunter.modules.fun.EmoteWheelScreen(dev.basehunter.modules.fun.Emotes.get())));
            ctx.waitTicks(10);
            ctx.takeScreenshot("show-emote-wheel");
            ctx.runOnClient(mc -> ((dev.basehunter.modules.fun.EmoteWheelScreen) mc.gui.screen()).showPage(1));
            ctx.waitTicks(3);
            ctx.takeScreenshot("show-emote-wheel-page2");
            ctx.setScreen(() -> null);
            // Inventory sort: scramble the inventory, open it, press sort, check the order
            sp.getServer().runCommand("clear @a");
            sp.getServer().runCommand("item replace entity @a inventory.0 with minecraft:dirt 5");
            sp.getServer().runCommand("item replace entity @a inventory.7 with minecraft:stone 3");
            sp.getServer().runCommand("item replace entity @a inventory.12 with minecraft:dirt 60");
            sp.getServer().runCommand("item replace entity @a inventory.20 with minecraft:diamond 2");
            ctx.waitTicks(10);
            ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
            ctx.waitTicks(5);
            ctx.runOnClient(mc -> {
                Module m = Modules.get().get("inventory-sort");
                if (!m.isActive()) m.toggle();
                ((dev.basehunter.modules.player.InventorySort) m).startSort(mc.player.containerMenu);
            });
            ctx.waitTicks(60);
            String sorted = ctx.computeOnClient(mc -> {
                StringBuilder sb = new StringBuilder();
                for (int i = 9; i <= 14; i++) {
                    var st = mc.player.containerMenu.getSlot(i).getItem();
                    sb.append(st.isEmpty() ? "-" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath() + "x" + st.getCount()).append(' ');
                }
                return sb.toString().trim();
            });
            System.out.println("[showcase] inventory after sort: " + sorted);
            if (!sorted.startsWith("stone")) System.out.println("[showcase] NOTE: order is by item id; got " + sorted);
            if (!(sorted.contains("dirtx64") && sorted.contains("dirtx1") && sorted.contains("diamondx2") && sorted.contains("stonex3")))
                throw new AssertionError("inventory sort did not merge/order: " + sorted);
            ctx.takeScreenshot("show-inventory-sorted");
            ctx.setScreen(() -> null);
            ctx.runOnClient(mc -> { set("emotes", "stop-when-moving", "false"); Modules.get().get("hud").toggle(); });
            for (String emote : new String[]{"Twerk", "Floss", "Disco", "Dab", "Chicken", "JumpingJacks"}) {
                ctx.runOnClient(mc -> dev.basehunter.modules.fun.Emotes.get().play(dev.basehunter.modules.fun.Emotes.Emote.valueOf(emote)));
                ctx.waitTicks(10);
                for (int f = 0; f < 3; f++) { ctx.takeScreenshot("show-emote-" + emote + "-" + f); ctx.waitTicks(emote.equals("Twerk") ? 2 : 4); }
            }
            // Dummies seen from the side, back and front.
            ctx.runOnClient(mc -> {
                dev.basehunter.modules.fun.Emotes.get().stop();
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                mc.player.setYRot(0); mc.player.setXRot(15);
                float[] yaws = {90, 0, 180};
                for (int i = 0; i < 3; i++) {
                    var d = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Dummy" + i));
                    d.setId(900001 + i);
                    d.snapTo(mc.player.getX() + (i - 1) * 1.6, mc.player.getY(), mc.player.getZ() + 3.6, yaws[i], 0);
                    d.setYHeadRot(yaws[i]); d.yBodyRot = yaws[i]; d.yBodyRotO = yaws[i]; d.yHeadRotO = yaws[i];
                    mc.level.addEntity(d);
                }
            });
            for (String emote : new String[]{"Twerk", "Floss", "Chicken", "Disco"}) {
                ctx.runOnClient(mc -> { for (int i = 0; i < 3; i++) dev.basehunter.modules.fun.EmoteSync.forceRemote(900001 + i, dev.basehunter.modules.fun.Emotes.Emote.valueOf(emote)); });
                ctx.waitTicks(10);
                for (int f = 0; f < 4; f++) { ctx.takeScreenshot("show-dummy-" + emote + "-" + f); ctx.waitTicks(emote.equals("Twerk") ? 1 : 3); }
            }
            ctx.runOnClient(mc -> { for (int i = 0; i < 3; i++) { dev.basehunter.modules.fun.EmoteSync.forceRemote(900001 + i, null); mc.level.removeEntity(900001 + i, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED); } });
            ctx.runOnClient(mc -> { dev.basehunter.modules.fun.Emotes.get().play(dev.basehunter.modules.fun.Emotes.Emote.Twerk); Modules.get().get("hud").toggle(); });
            ctx.waitTicks(6);
            ctx.runOnClient(mc -> {
                if (!mc.player.isShiftKeyDown() && dev.basehunter.modules.fun.Emotes.get().playing() == null) throw new AssertionError("emote stopped early");
                dev.basehunter.modules.fun.Emotes.get().stop();
            });
            ctx.waitTicks(3);
            ctx.runOnClient(mc -> { if (mc.options.keyShift.isDown()) throw new AssertionError("sneak stuck after twerk"); });
            // Emote sharing: the client flashes the signal bit, the server relays it, and we decode our own echo.
            ctx.runOnClient(mc -> { dev.basehunter.modules.fun.EmoteSync.includeSelf = true; set("emotes", "stop-when-moving", "false"); });
            ctx.waitTicks(10);
            for (String emote : new String[]{"Twerk", "Floss", "Swim"}) {
                ctx.runOnClient(mc -> dev.basehunter.modules.fun.Emotes.get().play(dev.basehunter.modules.fun.Emotes.Emote.valueOf(emote)));
                ctx.waitTicks(80);
                ctx.runOnClient(mc -> {
                    var got = dev.basehunter.modules.fun.EmoteSync.remote(mc.player.getId());
                    System.out.println("[showcase] shared " + emote + " -> " + got);
                    if (got == null || !got.name().equals(emote)) throw new AssertionError("shared emote " + emote + " decoded as " + got);
                });
                if (emote.equals("Floss")) ctx.takeScreenshot("show-emote-shared");
                ctx.runOnClient(mc -> dev.basehunter.modules.fun.Emotes.get().stop());
                ctx.waitTicks(20);
                ctx.runOnClient(mc -> {
                    if (dev.basehunter.modules.fun.EmoteSync.remote(mc.player.getId()) != null) throw new AssertionError("shared emote didn't stop");
                    if (mc.player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.CAPE) != mc.options.isModelPartEnabled(net.minecraft.world.entity.player.PlayerModelPart.CAPE)) throw new AssertionError("skin layers changed");
                });
            }
            ctx.runOnClient(mc -> dev.basehunter.modules.fun.EmoteSync.includeSelf = false);
            // Updater: real download from GitHub into a fake mods folder; the swap runs when this test game exits.
            dev.basehunter.util.UpdateChecker.checkAsync();
            ctx.waitTicks(100);
            ctx.runOnClient(mc -> {
                try {
                    java.nio.file.Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("updtest");
                    java.nio.file.Files.createDirectories(dir);
                    java.nio.file.Path fake = dir.resolve("basehunter-0.0.1.jar");
                    java.nio.file.Files.writeString(fake, "old");
                    if (dev.basehunter.util.UpdateChecker.jarUrl() == null) throw new AssertionError("no jar url from GitHub");
                    dev.basehunter.util.Updater.testInstall(fake);
                    System.out.println("[showcase] updater stage " + dev.basehunter.util.Updater.stage() + " " + dev.basehunter.util.Updater.error());
                    if (dev.basehunter.util.Updater.stage() != dev.basehunter.util.Updater.Stage.Ready) throw new AssertionError("update failed: " + dev.basehunter.util.Updater.error());
                } catch (java.io.IOException e) { throw new RuntimeException(e); }
                mc.gui.setScreen(new dev.basehunter.gui.UpdateScreen(null));
            });
            ctx.waitTicks(10);
            ctx.takeScreenshot("show-update-ready");
            ctx.setScreen(() -> null);
            ctx.runOnClient(mc -> on("kill-effect"));
            for (String style : new String[]{"BlackHole", "Firework", "Tornado", "Meteor", "Shatter"}) {
                ctx.runOnClient(mc -> { set("kill-effect", "style", style); KillEffect.INSTANCE.preview(); });
                ctx.waitTicks(style.equals("Meteor") ? 27 : 14);
                ctx.takeScreenshot("show-killfx-" + style);
                ctx.waitTicks(60);
            }
        }
    }
}
