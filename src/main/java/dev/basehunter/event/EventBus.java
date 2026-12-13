package dev.basehunter.event;

import dev.basehunter.BaseHunter;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Tiny annotation-based event bus. Methods tagged @EventHandler with one parameter receive that event type. */
public final class EventBus {
    private record Listener(Object target, Method method) {}

    private final Map<Class<?>, List<Listener>> listeners = new ConcurrentHashMap<>();
    private final Map<Class<?>, List<Method>> methodCache = new ConcurrentHashMap<>();
    private final Set<Method> failed = ConcurrentHashMap.newKeySet();

    public void subscribe(Object target) {
        for (Method m : methods(target.getClass())) {
            listeners.computeIfAbsent(m.getParameterTypes()[0], _ -> new CopyOnWriteArrayList<>()).add(new Listener(target, m));
        }
    }

    public void unsubscribe(Object target) {
        for (List<Listener> list : listeners.values()) list.removeIf(l -> l.target() == target);
    }

    public <T> T post(T event) {
        List<Listener> list = listeners.get(event.getClass());
        if (list == null || list.isEmpty()) return event;
        for (Listener l : list) {
            try {
                l.method().invoke(l.target(), event);
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                if (failed.add(l.method())) BaseHunter.LOG.error("Event handler {} threw", l.method(), cause);
            }
        }
        return event;
    }

    /** Delivers an event to one object's handlers, whether or not it is subscribed. */
    public void postTo(Object target, Object event) {
        for (Method m : methods(target.getClass())) {
            if (m.getParameterTypes()[0] != event.getClass()) continue;
            try {
                m.invoke(target, event);
            } catch (Throwable t) {
                if (failed.add(m)) BaseHunter.LOG.error("Event handler {} threw", m, t.getCause() != null ? t.getCause() : t);
            }
        }
    }

    private List<Method> methods(Class<?> cls) {
        return methodCache.computeIfAbsent(cls, c -> {
            List<Method> out = new ArrayList<>();
            for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
                for (Method m : k.getDeclaredMethods()) {
                    if (m.isAnnotationPresent(EventHandler.class) && m.getParameterCount() == 1) {
                        m.setAccessible(true);
                        out.add(m);
                    }
                }
            }
            return out;
        });
    }
}
