package dev.basehunter.modules.base;

import dev.basehunter.event.Render3DEvent;
import dev.basehunter.gui.Theme;
import dev.basehunter.modules.render.Freecam;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Marking finds from free cam: look at a find and click.
 * <ul>
 *   <li>Left click: good base.</li>
 *   <li>Middle click: it's a base, but destroyed.</li>
 *   <li>Right click: not a base (the find is removed and never reported again).</li>
 *   <li>Clicking the same button again on a marked find removes the mark.</li>
 *   <li>Left/middle click with no find in sight marks the block you're looking at as your own find.</li>
 * </ul>
 */
public final class BaseMarking {
    /** What the crosshair is on: a find, or a mark that has no find (e.g. one you said isn't a base). */
    public record Target(FindStore.Find find, BaseMarks.Mark mark, double x, double y, double z, double dist) {
        String dim() { return find != null ? find.dimension() : mark.dimension(); }
        int bx() { return find != null ? find.x() : mark.x(); }
        int by() { return find != null ? find.y() : mark.y(); }
        int bz() { return find != null ? find.z() : mark.z(); }
    }

    private static final Minecraft mc = Minecraft.getInstance();
    private static long flashUntil;
    private static int flashColor;
    private static String lastAction = "";

    private BaseMarking() {}

    public static boolean active() {
        return Freecam.on() && Freecam.INSTANCE.markBases() && mc.level != null && mc.player != null && mc.gui.screen() == null;
    }

    private static Vec3 camPos() {
        return Freecam.INSTANCE.pos;
    }

    private static Vec3 look() {
        double yaw = Math.toRadians(Freecam.INSTANCE.yaw), pitch = Math.toRadians(Freecam.INSTANCE.pitch);
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    /** The find or mark nearest the crosshair: within ~20 blocks of the aim line, or 2.5 degrees for far ones. */
    public static Target aimed() {
        if (!active()) return null;
        FindStore.ensureLoaded();
        String dim = Dims.name(mc.level);
        Vec3 cam = camPos(), dir = look();
        double maxDist = Freecam.INSTANCE.markRange();
        Target best = null;
        double bestRatio = 1;
        for (FindStore.Find f : FindStore.FINDS) {
            if (!f.dimension().equals(dim)) continue;
            double r = ratio(cam, dir, f.x() + 0.5, f.y() + 0.5, f.z() + 0.5, maxDist);
            if (r < bestRatio) { bestRatio = r; best = new Target(f, null, f.x() + 0.5, f.y() + 0.5, f.z() + 0.5, cam.distanceTo(new Vec3(f.x() + 0.5, f.y() + 0.5, f.z() + 0.5))); }
        }
        for (BaseMarks.Mark m : BaseMarks.MARKS) {
            if (!m.dimension().equals(dim) || findAt(m) != null) continue;
            double r = ratio(cam, dir, m.x() + 0.5, m.y() + 0.5, m.z() + 0.5, maxDist);
            if (r < bestRatio) { bestRatio = r; best = new Target(null, m, m.x() + 0.5, m.y() + 0.5, m.z() + 0.5, cam.distanceTo(new Vec3(m.x() + 0.5, m.y() + 0.5, m.z() + 0.5))); }
        }
        return best;
    }

    /** angle off the aim line / allowed angle; below 1 means it's under the crosshair. */
    private static double ratio(Vec3 cam, Vec3 dir, double x, double y, double z, double maxDist) {
        double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d > maxDist || d < 0.5) return d < 0.5 ? 0 : 99;
        double cos = (dx * dir.x + dy * dir.y + dz * dir.z) / d;
        if (cos <= 0) return 99;
        double ang = Math.acos(Math.min(1, cos));
        double allowed = Math.max(Math.atan2(20, d), Math.toRadians(2.5));
        return ang / allowed;
    }

    private static FindStore.Find findAt(BaseMarks.Mark m) {
        for (FindStore.Find f : FindStore.FINDS)
            if (f.dimension().equals(m.dimension()) && f.distanceTo(m.x(), m.z()) <= 16) return f;
        return null;
    }

    /** Mouse button pressed while in free cam. @return true if it was used (the game doesn't see the click). */
    public static boolean click(int button) {
        if (!active() || button < 0 || button > 2) return false;
        BaseMarks.Status s = button == 0 ? BaseMarks.Status.GOOD : button == 2 ? BaseMarks.Status.DESTROYED : BaseMarks.Status.NOT_BASE;
        Target t = aimed();
        if (t == null) {
            if (s == BaseMarks.Status.NOT_BASE) { say("§7Aim at a find to mark it as not a base.", 0xFFAAAAAA, false); return true; }
            markBlock(s);
            return true;
        }
        apply(t, s);
        return true;
    }

    /** Applies a verdict to a target. Public for tests. */
    public static void apply(Target t, BaseMarks.Status s) {
        String dim = t.dim();
        int x = t.bx(), y = t.by(), z = t.bz();
        BaseMarks.Mark existing = t.mark != null ? t.mark : BaseMarks.near(dim, x, z, 16);

        if (existing != null && existing.status() == s) { // same button again: undo
            BaseMarks.remove(existing);
            if (t.find == null && s == BaseMarks.Status.NOT_BASE) restoreFind(existing);
            session[s.ordinal()] = Math.max(0, session[s.ordinal()] - 1);
            say("§7Removed mark at §f" + x + " " + z, 0xFFCCCCCC, false);
            return;
        }

        if (t.find != null) {
            BaseMarks.set(t.find, s);
            if (s == BaseMarks.Status.NOT_BASE) {
                FindStore.remove(t.find);
                Waypoints.remove(dim, x, z);
                if (BaseFinder.INSTANCE != null) BaseFinder.INSTANCE.forget(t.find);
            }
        } else {
            BaseMarks.set(dim, x, y, z, s, existing.type(), existing.blocks());
            if (existing.status() == BaseMarks.Status.NOT_BASE) restoreFind(existing);
        }
        session[s.ordinal()]++;
        String text = switch (s) {
            case GOOD -> "§a✔ Good base §fat " + x + " " + z;
            case DESTROYED -> "§6✖ Destroyed base §fat " + x + " " + z;
            case NOT_BASE -> "§c✘ Not a base §f" + x + " " + z + " §7(removed, won't be reported again)";
        };
        say(text, s.argb, true);
    }

    /** Changes the verdict of an existing mark (from the review screen). Keeps finds/waypoints in step. */
    public static void changeStatus(BaseMarks.Mark m, BaseMarks.Status s) {
        if (m.status() == s) return;
        FindStore.Find f = null;
        for (FindStore.Find c : FindStore.FINDS)
            if (c.dimension().equals(m.dimension()) && c.distanceTo(m.x(), m.z()) <= 16) { f = c; break; }
        BaseMarks.set(m.dimension(), m.x(), m.y(), m.z(), s, m.type(), m.blocks());
        if (s == BaseMarks.Status.NOT_BASE && f != null) {
            FindStore.remove(f);
            Waypoints.remove(f.dimension(), f.x(), f.z());
            if (BaseFinder.INSTANCE != null) BaseFinder.INSTANCE.forget(f);
        } else if (m.status() == BaseMarks.Status.NOT_BASE && f == null) restoreFind(m);
        session[s.ordinal()]++;
    }

    /** Deletes a mark. The spot can be found and reported again. */
    public static void deleteMark(BaseMarks.Mark m) {
        BaseMarks.remove(m);
    }

    // ---- per free cam session counts, for the summary when you leave free cam ----

    private static final int[] session = new int[3];

    public static void sessionStart() { java.util.Arrays.fill(session, 0); }

    /** Chat summary of what you marked this free cam session. */
    public static void sessionEnd() {
        int total = session[0] + session[1] + session[2];
        if (total == 0) return;
        ChatUtils.info("Base Marker", "Marked §f" + total + "§7 this time: §a" + session[0] + " good §6" + session[1] + " destroyed §c" + session[2]
            + " not a base§7. Review them with §f" + dev.basehunter.BaseHunter.prefix + "marks§7 or §fM§7 on the base map.");
        sessionStart();
    }

    private static void restoreFind(BaseMarks.Mark m) {
        String type = m.type().isEmpty() ? "base" : m.type();
        FindStore.add(new FindStore.Find(type, m.dimension(), m.x(), m.y(), m.z(), 0, "restored by you", System.currentTimeMillis()));
    }

    /** No find in sight: mark the block under the crosshair as your own find. */
    private static void markBlock(BaseMarks.Status s) {
        Vec3 cam = camPos();
        Vec3 end = cam.add(look().scale(Freecam.INSTANCE.markRange()));
        BlockHitResult hit = mc.level.clip(new ClipContext(cam, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.BLOCK) { say("§7Nothing there to mark. Aim at a find or a block.", 0xFFAAAAAA, false); return; }
        var p = hit.getBlockPos();
        String dim = Dims.name(mc.level);
        String type = s == BaseMarks.Status.GOOD ? "base (you)" : "destroyed base (you)";
        FindStore.Find f = new FindStore.Find(type, dim, p.getX(), p.getY(), p.getZ(), 0, "marked by you", System.currentTimeMillis());
        FindStore.add(f);
        BaseMarks.set(f, s);
        session[s.ordinal()]++;
        Waypoints.add((s == BaseMarks.Status.GOOD ? "Base " : "Destroyed ") + p.getX() + "," + p.getZ(), dim, p.getX(), p.getY(), p.getZ());
        say((s == BaseMarks.Status.GOOD ? "§a✔ Marked your own base" : "§6✖ Marked a destroyed base") + " §fat " + p.getX() + " " + p.getY() + " " + p.getZ(), s.argb, true);
    }

    private static void say(String text, int color, boolean ok) {
        lastAction = text;
        flashColor = color;
        flashUntil = System.currentTimeMillis() + 1800;
        ChatUtils.info("Base Marker", text);
        if (mc.player != null) mc.player.playSound(ok ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.UI_BUTTON_CLICK.value(), 0.6f, ok ? 1.4f : 1f);
    }

    public static String lastAction() { return lastAction; }

    // ---- Drawing ----

    public static void render(Render3DEvent event) {
        Target t = aimed();
        if (t == null) return;
        double pulse = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 160.0);
        int a = (int) (140 + 115 * pulse);
        BaseMarks.Status st = t.find != null ? BaseMarks.statusOf(t.find) : t.mark.status();
        int rgb = st == null ? 0xFFFFFF : st.argb & 0xFFFFFF;
        Color line = new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a);
        Color side = new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, 40);
        double s = Math.max(1.5, t.dist / 40); // stays visible from far away
        event.renderer.box(t.x - s, t.y - s, t.z - s, t.x + s, t.y + s * 3, t.z + s, side, line, ShapeMode.Both, 0);
        int bottom = mc.level.getMinY(), top = bottom + mc.level.dimensionType().height();
        event.renderer.line(t.x, bottom, t.z, t.x, top, t.z, line);
    }

    public static void hud(GuiGraphicsExtractor g) {
        if (!active()) return;
        int W = g.guiWidth(), H = g.guiHeight();
        Target t = aimed();
        String head, keys;
        if (t != null) {
            BaseMarks.Status st = t.find != null ? BaseMarks.statusOf(t.find) : t.mark.status();
            String what = t.find != null ? cap(t.find.type()) + (t.find.score() > 0 ? " §7score §f" + t.find.score() : "") : "§7Marked spot";
            head = "§f" + what + " §7at §f" + t.bx() + " " + t.bz() + " §7(" + (int) t.dist + "m)" + (st != null ? "  " + colour(st) + "[" + st.label + "]" : "");
            keys = "§aLMB §fgood   §6MMB §fdestroyed   §cRMB §fnot a base" + (st != null ? "   §7(same button = unmark)" : "");
        } else {
            head = "§7Aim at a find to mark it";
            keys = "§7LMB / MMB on a block marks your own base";
        }
        int w = Math.max(mc.font.width(head), mc.font.width(keys)) + 14;
        int x = W / 2 - w / 2, y = H - 92;
        Theme.rrect(g, x, y, x + w, y + 26, 4, 0xB0101012);
        g.centeredText(mc.font, head, W / 2, y + 4, 0xFFFFFFFF);
        g.centeredText(mc.font, keys, W / 2, y + 15, 0xFFFFFFFF);

        long left = flashUntil - System.currentTimeMillis();
        if (left > 0) {
            int alpha = (int) Math.min(255, left / 1800.0 * 400);
            int tw = mc.font.width(lastAction) + 12;
            int fy = y - 18;
            Theme.rrect(g, W / 2 - tw / 2, fy, W / 2 + tw / 2, fy + 13, 3, (Math.min(alpha, 200) << 24) | 0x101012);
            g.centeredText(mc.font, lastAction, W / 2, fy + 3, (alpha << 24) | 0xFFFFFF);
        }
        // little crosshair ring so you can see what you're aiming with
        int cx = W / 2, cy = H / 2;
        int ring = t != null ? (0xFF000000 | ((t.find != null && BaseMarks.statusOf(t.find) != null) ? BaseMarks.statusOf(t.find).argb : 0xFFFFFF)) : 0x80FFFFFF;
        g.fill(cx - 7, cy - 7, cx + 7, cy - 6, ring);
        g.fill(cx - 7, cy + 6, cx + 7, cy + 7, ring);
        g.fill(cx - 7, cy - 6, cx - 6, cy + 6, ring);
        g.fill(cx + 6, cy - 6, cx + 7, cy + 6, ring);
    }

    private static String colour(BaseMarks.Status s) {
        return switch (s) { case GOOD -> "§a"; case DESTROYED -> "§6"; case NOT_BASE -> "§c"; };
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
