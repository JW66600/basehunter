package dev.basehunter.hud;

import java.util.ArrayList;
import java.util.List;

/** Queue of on-screen notifications, drawn by the Notifications HUD element. */
public final class Notifications {
    public enum Kind { INFO, GOOD, WARN, BAD }

    public static final class Note {
        public final String title, text;
        public final Kind kind;
        public final long born;
        public final long life;
        public float slide;
        Note(String title, String text, Kind kind, long life) { this.title = title; this.text = text; this.kind = kind; this.born = System.currentTimeMillis(); this.life = life; }
        public float age() { return (System.currentTimeMillis() - born) / (float) life; }
    }

    private static final List<Note> notes = new ArrayList<>();

    private Notifications() {}

    public static boolean enabled() {
        var m = dev.basehunter.module.Modules.get().get(dev.basehunter.hud.elements.NotificationsHud.class);
        return m != null && m.isActive();
    }

    public static void push(String title, String text, Kind kind) {
        if (!enabled()) return;
        long life = dev.basehunter.module.Modules.get().get(dev.basehunter.hud.elements.NotificationsHud.class).durationMs();
        synchronized (notes) {
            // Merge repeats of the same message instead of stacking them.
            notes.removeIf(n -> n.title.equals(title) && n.text.equals(text));
            notes.add(new Note(title, text, kind, life));
            while (notes.size() > 8) notes.remove(0);
        }
    }

    public static void push(String title, String text) { push(title, text, Kind.INFO); }

    public static List<Note> snapshot() {
        synchronized (notes) {
            notes.removeIf(n -> n.age() >= 1f);
            return new ArrayList<>(notes);
        }
    }
}
