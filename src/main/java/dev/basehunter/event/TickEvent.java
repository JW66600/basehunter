package dev.basehunter.event;

public final class TickEvent {
    public static final class Pre { public static final Pre INSTANCE = new Pre(); }
    public static final class Post { public static final Post INSTANCE = new Post(); }
    private TickEvent() {}
}
