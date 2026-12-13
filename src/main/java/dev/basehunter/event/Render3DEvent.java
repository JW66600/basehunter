package dev.basehunter.event;

import dev.basehunter.renderer.Renderer3D;

public final class Render3DEvent {
    public static final Render3DEvent INSTANCE = new Render3DEvent();
    public Renderer3D renderer;
    public Renderer3D depthRenderer;
    public float tickDelta;
}
