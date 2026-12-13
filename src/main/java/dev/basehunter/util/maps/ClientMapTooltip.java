package dev.basehunter.util.maps;

import dev.basehunter.modules.render.MapPreview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

public class ClientMapTooltip implements ClientTooltipComponent {
    private static final int PAD = 2;
    private final MapId id;

    public ClientMapTooltip(MapId id) { this.id = id; }

    private static int size() { return MapPreview.INSTANCE.previewSize(); }

    @Override public int getHeight(Font font) { return size() + PAD * 2; }
    @Override public int getWidth(Font font) { return size(); }
    @Override public boolean showTooltipWithItemInHand() { return true; }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        MapPreview m = MapPreview.INSTANCE;
        int size = size();
        int top = y + PAD;
        int alpha = Math.round(m.opacity.get() * 2.55f);

        if (m.frame.get()) g.fill(x - 1, top - 1, x + size + 1, top + size + 1, (alpha << 24) | 0x202020);

        Identifier tex = null;
        MapItemSavedData live = mc.level == null ? null : MapItem.getSavedData(id, mc.level);
        if (live != null) {
            tex = mc.getMapTextureManager().prepareMapTexture(id, live);
            MapCache.remember(id, live);
        } else {
            MapCache.Entry cached = MapCache.get(id);
            if (cached != null) tex = MapCache.texture(id, cached);
        }

        if (tex == null) {
            g.fill(x, top, x + size, top + size, (alpha << 24) | 0x141414);
            g.centeredText(font, "Map not loaded", x + size / 2, top + size / 2 - 9, 0xFFFF5555);
            g.centeredText(font, "(server hasn't sent it)", x + size / 2, top + size / 2 + 3, 0xFFAAAAAA);
            return;
        }
        g.blit(RenderPipelines.GUI_TEXTURED, tex, x, top, 0f, 0f, size, size, size, size, (alpha << 24) | 0xFFFFFF);
    }
}
