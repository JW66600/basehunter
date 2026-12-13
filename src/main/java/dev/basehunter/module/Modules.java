package dev.basehunter.module;

import java.util.*;

public final class Modules {
    private static final Modules INSTANCE = new Modules();
    private final Map<Class<? extends Module>, Module> byClass = new LinkedHashMap<>();
    private final List<Module> all = new ArrayList<>();

    public static Modules get() { return INSTANCE; }

    public void add(Module m) {
        byClass.put(m.getClass(), m);
        all.add(m);
    }

    @SuppressWarnings("unchecked")
    public <T extends Module> T get(Class<T> cls) { return (T) byClass.get(cls); }

    public Module get(String name) {
        for (Module m : all) if (m.name.equalsIgnoreCase(name) || m.title.equalsIgnoreCase(name)) return m;
        return null;
    }

    public List<Module> getAll() { return all; }

    public List<Module> getGroup(Category c) {
        List<Module> l = new ArrayList<>();
        for (Module m : all) if (m.category == c) l.add(m);
        return l;
    }

    public List<Module> getActive() {
        List<Module> l = new ArrayList<>();
        for (Module m : all) if (m.isActive()) l.add(m);
        return l;
    }
}
