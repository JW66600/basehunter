package dev.basehunter.commands;

import dev.basehunter.BaseHunter;
import dev.basehunter.gui.ClickGui;
import dev.basehunter.module.Config;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.base.SearchPilot;
import dev.basehunter.settings.Setting;
import dev.basehunter.util.*;
import net.minecraft.client.Minecraft;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** Chat commands, e.g. ".t base-finder", ".set elytra-fly speed 3". */
public final class Commands {
    private Commands() {}

    private static void msg(String s, Object... a) { ChatUtils.info("Command", s, a); }
    private static void err(String s, Object... a) { ChatUtils.error("Command", s, a); }

    /** Returns false to stop the message being sent to the server. */
    public static boolean onChat(String message) {
        if (!message.startsWith(BaseHunter.prefix)) return true;
        Minecraft mc = Minecraft.getInstance();
        mc.gui.hud.getChat().addRecentChat(message);
        String[] a = message.substring(BaseHunter.prefix.length()).trim().split("\\s+");
        if (a.length == 0 || a[0].isEmpty()) { help(); return false; }
        try {
            run(a);
        } catch (Exception e) {
            err("Error: %s", e.getMessage());
            BaseHunter.LOG.error("Command failed", e);
        }
        return false;
    }

    private static Module module(String name) {
        Module m = Modules.get().get(name);
        if (m == null) err("No module named (highlight)%s", name);
        return m;
    }

    private static void run(String[] a) {
        Minecraft mc = Minecraft.getInstance();
        switch (a[0].toLowerCase()) {
            case "help", "?" -> help();
            case "modules", "mods" -> msg(Modules.get().getAll().stream().map(m -> (m.isActive() ? "§a" : "§7") + m.name).collect(Collectors.joining("§8, ")));
            case "gui" -> mc.execute(() -> mc.gui.setScreen(new ClickGui()));
            case "hud" -> mc.execute(() -> mc.gui.setScreen(new dev.basehunter.hud.HudEditorScreen(null)));
            case "map" -> mc.execute(() -> mc.gui.setScreen(new dev.basehunter.gui.BaseMapScreen()));
            case "marks", "marked" -> mc.execute(() -> mc.gui.setScreen(new dev.basehunter.gui.MarksScreen(null)));
            case "update" -> { dev.basehunter.util.UpdateChecker.checkAsync(); mc.execute(() -> mc.gui.setScreen(new dev.basehunter.gui.UpdateScreen(null))); }
            case "emote", "e" -> {
                var em = dev.basehunter.modules.fun.Emotes.get();
                if (a.length < 2) { msg("Emotes: (highlight)%s(default). Use .emote <name> or .emote stop, or hold B.", java.util.Arrays.stream(dev.basehunter.modules.fun.Emotes.Emote.values()).map(x -> x.name().toLowerCase()).collect(Collectors.joining(", "))); return; }
                if (a[1].equalsIgnoreCase("stop")) { em.stop(); return; }
                if (a[1].equalsIgnoreCase("combo")) {
                    java.util.List<dev.basehunter.modules.fun.Emotes.Emote> list = new java.util.ArrayList<>();
                    for (int i = 2; i < a.length; i++) {
                        for (String part : a[i].split(",")) {
                            if (part.isBlank()) continue;
                            dev.basehunter.modules.fun.Emotes.Emote found = null;
                            for (var x : dev.basehunter.modules.fun.Emotes.Emote.values())
                                if (x.name().equalsIgnoreCase(part) || x.title.replace(" ", "").equalsIgnoreCase(part)) found = x;
                            if (found == null) { err("Unknown emote " + part); return; }
                            list.add(found);
                        }
                    }
                    if (list.isEmpty()) { msg("Usage: (highlight).emote combo wave dab floss"); return; }
                    mc.execute(() -> em.playCombo(list));
                    return;
                }
                for (var x : dev.basehunter.modules.fun.Emotes.Emote.values())
                    if (x.name().equalsIgnoreCase(a[1]) || x.title.replace(" ", "").equalsIgnoreCase(a[1])) { mc.execute(() -> em.play(x)); return; }
                err("Unknown emote");
            }
            case "config", "profile" -> {
                if (a.length < 2 || a[1].equalsIgnoreCase("list")) { msg("Profiles: (highlight)%s", String.join(", ", Config.listProfiles())); return; }
                if (a.length < 3) { err("Usage: config save|load <name> | config list"); return; }
                String n = a[2].replaceAll("[^A-Za-z0-9._-]", "_");
                if (a[1].equalsIgnoreCase("save")) { if (Config.saveProfile(n)) msg("Saved profile (highlight)%s", n); else err("Couldn't save"); }
                else if (a[1].equalsIgnoreCase("load")) mc.execute(() -> { if (Config.loadProfile(n)) msg("Loaded profile (highlight)%s", n); else err("No profile named (highlight)%s", n); });
                else err("Usage: config save|load <name> | config list");
            }
            case "export" -> {
                String what = a.length > 1 ? a[1].toLowerCase() : "all";
                java.util.concurrent.CompletableFuture.runAsync(() -> {}).thenRunAsync(() -> {
                    try {
                        if (what.equals("png") || what.equals("all")) msg("Saved map image: §f%s", dev.basehunter.util.MapExport.png(4096));
                        if (what.equals("xaero") || what.equals("all")) msg("Added §f%d§7 finds to Xaero's waypoints (set \"BaseHunter\"). They show up after you leave and rejoin.", dev.basehunter.util.MapExport.xaero());
                    } catch (Exception ex) { msg("§cExport failed: %s", ex.getMessage()); }
                }, mc);
            }
            case "hidden", "suspects" -> hidden(a);
            case "clearmap" -> { dev.basehunter.util.ChunkHistory.clearCurrent(); msg("Cleared the Base Map history for this dimension."); }
            case "coords" -> {
                String c = String.format("%d %d %d", (int) Math.floor(mc.player.getX()), (int) Math.floor(mc.player.getY()), (int) Math.floor(mc.player.getZ()));
                mc.execute(() -> mc.keyboardHandler.setClipboard(c));
                msg("Copied (highlight)%s(default) to clipboard.", c);
            }
            case "killfx" -> mc.execute(() -> dev.basehunter.modules.render.KillEffect.INSTANCE.preview());
            case "panic" -> mc.execute(() -> dev.basehunter.modules.misc.Panic.run(a.length > 1 && a[1].equalsIgnoreCase("restore")));
            case "t", "toggle" -> {
                if (a.length < 2) { err("Usage: toggle <module>"); return; }
                Module m = module(a[1]);
                if (m == null) return;
                m.toggle();
                m.info(m.isActive() ? "§aenabled" : "§cdisabled");
            }
            case "bind" -> {
                if (a.length < 3) { err("Usage: bind <module> <key|none>"); return; }
                Module m = module(a[1]);
                if (m == null) return;
                m.keybind = Keys.parse(a[2]);
                Config.markDirty();
                msg("Bound (highlight)%s(default) to (highlight)%s", m.name, Keys.name(m.keybind));
            }
            case "unbind" -> {
                if (a.length < 2) { err("Usage: unbind <module|all>"); return; }
                if (a[1].equalsIgnoreCase("all")) {
                    for (Module m : Modules.get().getAll()) m.keybind = -1;
                    Config.markDirty();
                    msg("Cleared every keybind.");
                    return;
                }
                Module m = module(a[1]);
                if (m == null) return;
                m.keybind = -1;
                Config.markDirty();
                msg("Unbound (highlight)%s", m.name);
            }
            case "hold" -> {
                if (a.length < 2) { err("Usage: hold <module>"); return; }
                Module m = module(a[1]);
                if (m == null) return;
                m.holdMode = !m.holdMode;
                Config.markDirty();
                msg("%s key mode: (highlight)%s", m.name, m.holdMode ? "hold" : "toggle");
            }
            case "binds" -> {
                for (Module m : Modules.get().getAll()) if (m.keybind > 0) msg("%s: (highlight)%s", m.name, Keys.name(m.keybind));
            }
            case "guikey" -> {
                if (a.length < 2) { err("Usage: guikey <key>"); return; }
                int k = Keys.parse(a[1]);
                if (k <= 0) { err("Unknown key"); return; }
                BaseHunter.guiKey = k;
                var menu = Modules.get().get(dev.basehunter.modules.misc.MenuSettings.class);
                if (menu != null) menu.openKey.set(k);
                Config.markDirty();
                msg("GUI key set to (highlight)%s", Keys.name(k));
            }
            case "prefix" -> {
                if (a.length < 2) { err("Usage: prefix <prefix>"); return; }
                BaseHunter.prefix = a[1];
                Config.markDirty();
                msg("Prefix set to (highlight)%s", a[1]);
            }
            case "set" -> {
                if (a.length < 2) { err("Usage: set <module> [setting] [value]"); return; }
                Module m = module(a[1]);
                if (m == null) return;
                if (a.length == 2) {
                    for (Setting<?> s : m.settings.all()) msg("%s = (highlight)%s", s.name, s.valueString());
                    return;
                }
                Setting<?> s = m.settings.get(a[2]);
                if (s == null) { err("No setting (highlight)%s(default) in %s", a[2], m.name); return; }
                if (a.length == 3) { msg("%s = (highlight)%s(default) - %s", s.name, s.valueString(), s.description); return; }
                String value = String.join(" ", Arrays.copyOfRange(a, 3, a.length));
                if (s.parse(value)) { Config.markDirty(); msg("%s.%s = (highlight)%s", m.name, s.name, s.valueString()); }
                else err("Couldn't parse (highlight)%s", value);
            }
            case "reset" -> {
                if (a.length < 2) { err("Usage: reset <module>"); return; }
                Module m = module(a[1]);
                if (m == null) return;
                m.settings.all().forEach(Setting::reset);
                if (a.length > 2 && a[2].equalsIgnoreCase("all")) { m.keybind = -1; m.holdMode = false; }
                Config.markDirty();
                msg("Reset %s settings%s.", m.name, a.length > 2 && a[2].equalsIgnoreCase("all") ? " and keybind" : "");
            }
            case "friend", "f" -> {
                if (a.length < 2 || a[1].equals("list")) { msg("Friends: %s", String.join(", ", Friends.NAMES)); return; }
                if (a.length < 3) { err("Usage: friend add|remove <name>"); return; }
                if (a[1].startsWith("a")) msg(Friends.add(a[2]) ? "Added %s" : "%s is already a friend", a[2]);
                else msg(Friends.remove(a[2]) ? "Removed %s" : "%s wasn't a friend", a[2]);
            }
            case "wp", "waypoint" -> waypoint(a);
            case "bh", "basehunter" -> bh(a);
            default -> err("Unknown command. Try (highlight)%shelp", BaseHunter.prefix);
        }
    }

    private static void waypoint(String[] a) {
        Minecraft mc = Minecraft.getInstance();
        String sub = a.length > 1 ? a[1].toLowerCase() : "list";
        String dim = Dims.name(mc.level);
        switch (sub) {
            case "add" -> {
                if (mc.player == null) return;
                String name = a.length > 2 ? String.join(" ", Arrays.copyOfRange(a, 2, a.length)) : "Waypoint " + (Waypoints.ALL.size() + 1);
                Waypoints.add(name, dim, (int) mc.player.getX(), (int) mc.player.getY(), (int) mc.player.getZ());
                msg("Added waypoint (highlight)%s", name);
            }
            case "del", "remove" -> {
                if (a.length < 3) { err("Usage: wp del <name>"); return; }
                String name = String.join(" ", Arrays.copyOfRange(a, 2, a.length));
                boolean r = Waypoints.ALL.removeIf(w -> w.name().equalsIgnoreCase(name));
                Config.markDirty();
                msg(r ? "Removed %s" : "No waypoint %s", name);
            }
            case "clear" -> {
                String server = FindStore.worldName();
                Waypoints.ALL.removeIf(w -> w.server().equals(server));
                Config.markDirty();
                msg("Cleared waypoints for this server.");
            }
            default -> {
                for (Waypoints.Waypoint w : Waypoints.current(dim)) msg("(highlight)%s(default): %d, %d, %d", w.name(), w.x(), w.y(), w.z());
            }
        }
    }

    private static void bh(String[] a) {
        Minecraft mc = Minecraft.getInstance();
        String sub = a.length > 1 ? a[1].toLowerCase() : "";
        switch (sub) {
            case "list" -> {
                int n = a.length > 2 ? Integer.parseInt(a[2]) : 10;
                if (FindStore.FINDS.isEmpty()) { msg("No finds yet."); return; }
                List<FindStore.Find> sorted = FindStore.FINDS.stream().sorted(Comparator.comparingInt(FindStore.Find::score).reversed()).limit(n).toList();
                for (FindStore.Find f : sorted) msg("(highlight)%d, %d(default) [%s] score %d - %s", f.x(), f.z(), f.dimension(), f.score(), f.details());
            }
            case "nearest" -> {
                if (mc.player == null) return;
                FindStore.nearest(mc.player.getX(), mc.player.getZ()).ifPresentOrElse(
                    f -> msg("Nearest: (highlight)%d, %d(default) [%s] score %d, %dm - %s", f.x(), f.z(), f.dimension(), f.score(),
                        (int) f.distanceTo(mc.player.getX(), mc.player.getZ()), f.details()),
                    () -> msg("No finds yet."));
            }
            case "clear" -> { int n = FindStore.FINDS.size(); FindStore.clear(); msg("Cleared %d finds (finds.csv on disk is kept).", n); }
            case "resume" -> {
                SearchPilot p = Modules.get().get(SearchPilot.class);
                if (!p.isActive()) p.toggle();
                p.resume();
                msg("Search pilot resumed.");
            }
            case "goto" -> {
                if (a.length < 4) { err("Usage: bh goto <x> <z>"); return; }
                int x = Integer.parseInt(a[2]), z = Integer.parseInt(a[3]);
                Modules.get().get(SearchPilot.class).goTo(x, z);
                msg("Search pilot heading to (highlight)%d, %d", x, z);
            }
            case "convert" -> {
                boolean nether = mc.level != null && Dims.isNether(mc.level);
                int x = a.length > 3 ? Integer.parseInt(a[2]) : (int) mc.player.getX();
                int z = a.length > 3 ? Integer.parseInt(a[3]) : (int) mc.player.getZ();
                if (nether) msg("Nether %d, %d = overworld (highlight)%d, %d", x, z, x * 8, z * 8);
                else msg("Overworld %d, %d = nether (highlight)%d, %d", x, z, x / 8, z / 8);
            }
            case "folder" -> msg("Logs are in: %s", FindStore.folder().toAbsolutePath());
            case "stats" -> msg("Finds %d | chunks scanned %d | new %d / old %d / old-gen %d | players %d | signs %d",
                FindStore.FINDS.size(), FindStore.chunksScanned, FindStore.newChunks, FindStore.oldChunks, FindStore.oldGenChunks,
                FindStore.playersSeen, FindStore.signsLogged);
            default -> msg("bh: list [n], nearest, clear, resume, goto <x> <z>, convert [x z], folder, stats");
        }
    }

    private static void help() {
        String p = BaseHunter.prefix;
        msg("Commands (prefix (highlight)%s(default)):", p);
        msg("(highlight)t <module>(default) toggle | (highlight)bind <module> <key|mouse4|mmb>(default) | (highlight)unbind <module|all>(default) | (highlight)hold <module>(default) | (highlight)binds(default) | (highlight)guikey <key>");
        msg("(highlight)panic(default) all modules off | (highlight)panic restore(default) turn them back on | (highlight)killfx(default) preview the kill effect | (highlight)coords(default) copy your coords");
        msg("(highlight)set <module> [setting] [value](default) | (highlight)reset <module> [all](default) | (highlight)modules(default) | (highlight)gui(default) | (highlight)hud(default) HUD editor");
        msg("(highlight)export [png|xaero](default) save the Base Map as an image / Xaero waypoints");
        msg("(highlight)hidden [ender|obsidian|storage|utility|underground] [low|medium|high|veryhigh](default) list hidden-base suspects");
        msg("(highlight)map(default) Base Map | (highlight)marks(default) your marked bases | (highlight)clearmap(default) wipe its history | (highlight)config save|load|list <name>(default) profiles");
        msg("(highlight)emote <name|stop>(default) emotes (or hold B) | (highlight)update(default) install the newest version");
        msg("(highlight)friend add|remove|list <name>(default) | (highlight)wp add|del|list|clear [name]");
        msg("(highlight)bh list|nearest|clear|resume|goto|convert|folder|stats(default) | (highlight)prefix <p>");
        msg("Lists: (highlight)set base-finder high-value-blocks +diamond_block(default) adds, (highlight)-name(default) removes.");
    }

    private static void hidden(String[] a) {
        var hb = dev.basehunter.modules.base.HiddenBases.INSTANCE;
        if (hb == null || !hb.isActive()) { msg("Hidden Bases is off. Turn it on with (highlight).t hidden-bases(default)."); return; }
        dev.basehunter.modules.base.HiddenScan.Group group = null;
        var tier = dev.basehunter.modules.base.HiddenBases.Tier.Low;
        for (int i = 1; i < a.length; i++) {
            String s = a[i].toLowerCase();
            switch (s) {
                case "ender", "enderchest", "ec" -> group = dev.basehunter.modules.base.HiddenScan.Group.ENDER;
                case "obsidian", "obby" -> group = dev.basehunter.modules.base.HiddenScan.Group.OBSIDIAN;
                case "storage", "chests" -> group = dev.basehunter.modules.base.HiddenScan.Group.STORAGE;
                case "utility" -> group = dev.basehunter.modules.base.HiddenScan.Group.UTILITY;
                case "underground", "rooms", "tunnels" -> group = dev.basehunter.modules.base.HiddenScan.Group.UNDERGROUND;
                case "low" -> tier = dev.basehunter.modules.base.HiddenBases.Tier.Low;
                case "medium" -> tier = dev.basehunter.modules.base.HiddenBases.Tier.Medium;
                case "high" -> tier = dev.basehunter.modules.base.HiddenBases.Tier.High;
                case "veryhigh", "very" -> tier = dev.basehunter.modules.base.HiddenBases.Tier.VeryHigh;
                default -> { msg("Unknown filter (highlight)%s(default).", s); return; }
            }
        }
        final var g = group;
        final var t = tier;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        double px = mc.player.getX(), pz = mc.player.getZ();
        var list = hb.locations().stream()
            .filter(l -> l.tier().ordinal() >= t.ordinal())
            .filter(l -> g == null || l.main() == g || l.items().stream().anyMatch(e -> e.kind.group == g))
            .sorted(java.util.Comparator.comparingInt((dev.basehunter.modules.base.HiddenBases.Location l) -> -l.tier().ordinal())
                .thenComparingDouble(l -> Math.hypot(l.x() - px, l.z() - pz)))
            .limit(10).toList();
        msg("%d suspect location(s) from %d loaded chunks scanned (unloaded terrain can't be scanned).", list.size(), hb.chunksScanned());
        for (var l : list) {
            msg("(highlight)%s(default) %s at %d %d %d (%dm) score %d", l.tier().label(), l.type(), l.x(), l.y(), l.z(),
                (int) Math.hypot(l.x() - px, l.z() - pz), Math.round(l.score()));
            msg("  §7%s", String.join("; ", l.evidence()));
        }
    }
}
