package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A one-line "Label value" readout. */
public abstract class TextElement extends HudElement {
    protected final Setting<Boolean> showLabel = settings.getDefaultGroup().add(new BoolSetting.Builder().name("show-label").defaultValue(true).build());

    protected TextElement(String name, String description, double x, double y, boolean on) { super(name, description, x, y, on); }

    protected abstract String label();
    protected abstract String value();
    protected int valueColor() { return 0xFFF4F4F5; }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        String l = showLabel.get() ? label() + " " : "", v = value();
        if (v == null) return false;
        int width = tw(l) + tw(v) + 8;
        size(width, lh() + 5);
        panel(g, 0, 0, w, h);
        text(g, l, 4, 3, 0xFFA1A1A6);
        text(g, v, 4 + tw(l), 3, valueColor());
        return true;
    }
}
