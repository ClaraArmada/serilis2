package net.github.claraworlddom.serilis.client.probe;

import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.MaterialColours;
import net.github.claraworlddom.serilis.common.network.GeoProbePayload;
import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shows a geology probe reading ({@link GeoProbePayload}): the image scaled to fit, the player's position marked, and
 * beside it a legend of the most common materials (for material images) and the reading's notes.
 */
public class GeoProbeScreen extends Screen {
    private static final Identifier TEXTURE_ID = Identifier.fromNamespaceAndPath(Serilis.MODID, "dynamic/geo_probe");
    private static final int SKY = 0xFF9CC4E8, MARGIN = 10, SIDEBAR = 150, LEGEND_ROWS = 12;

    private final GeoProbePayload reading;
    private @Nullable DynamicTexture texture;
    /** {colour, material, count} of the most common materials, most common first. */
    private final List<int[]> legend = new ArrayList<>();

    public GeoProbeScreen(GeoProbePayload reading) {
        super(Component.literal(reading.title()));
        this.reading = reading;
    }

    @EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
    public static final class Handler {
        private Handler() {
        }

        @SubscribeEvent
        public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
            event.register(GeoProbePayload.TYPE, (payload, context) ->
                    Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.setScreen(new GeoProbeScreen(payload))));
        }
    }

    @Override
    protected void init() {
        if (texture != null) return;
        legend.clear();
        int w = reading.width(), h = reading.height();
        texture = new DynamicTexture(() -> "Serilis geology probe", w, h, false);
        Map<Integer, Integer> counts = new HashMap<>();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = reading.pixels()[y * w + x];
                int argb;
                if (reading.materials()) {
                    argb = v < 0 ? SKY : MaterialColours.material(v);
                    if (v >= 0) counts.merge(v, 1, Integer::sum);
                } else {
                    argb = v;
                }
                texture.getPixels().setPixel(x, y, argb);
            }
        }
        // the player: a small white cross with a dark outline
        int mx = reading.markerX(), my = reading.markerY();
        if (mx >= 0 && my >= 0) {
            for (int d = -2; d <= 2; d++) {
                marker(mx + d, my, 0xFFFFFFFF);
                marker(mx, my + d, 0xFFFFFFFF);
            }
        }
        texture.upload();
        minecraft.getTextureManager().register(TEXTURE_ID, texture);
        counts.entrySet().stream().sorted((a, b) -> Integer.compare(b.getValue(), a.getValue())).limit(LEGEND_ROWS)
                .forEach(e -> legend.add(new int[]{MaterialColours.material(e.getKey()), e.getKey(), e.getValue()}));
    }

    private void marker(int x, int y, int argb) {
        if (x >= 0 && y >= 0 && x < reading.width() && y < reading.height()) texture.getPixels().setPixel(x, y, argb);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
        graphics.centeredText(this.font, reading.subtitle(), this.width / 2, 19, 0xFFA0A0A0);
        if (texture == null) return;
        int areaW = this.width - 3 * MARGIN - SIDEBAR, areaH = this.height - 40 - MARGIN;
        double fit = Math.min(areaW / (double) reading.width(), areaH / (double) reading.height());
        // whole-pixel scaling where it fits, so blocks stay crisp
        if (fit >= 1) fit = Math.floor(fit);
        int w = Math.max(1, (int) (reading.width() * fit)), h = Math.max(1, (int) (reading.height() * fit));
        int x = MARGIN + (areaW - w) / 2, y = 32 + (areaH - h) / 2;
        graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE_ID, x, y, 0, 0, w, h, reading.width(), reading.height(), reading.width(), reading.height());

        int sx = this.width - MARGIN - SIDEBAR, sy = 32;
        graphics.fill(sx - 4, sy - 4, sx + SIDEBAR + 2, this.height - MARGIN, 0xA0000000);
        for (String note : reading.notes()) {
            for (FormattedCharSequence line : this.font.split(Component.literal(note), SIDEBAR - 2)) {
                graphics.text(this.font, line, sx, sy, 0xFFD0D0D0);
                sy += 10;
            }
        }
        if (!legend.isEmpty()) {
            sy += 6;
            int total = reading.width() * reading.height();
            for (int[] entry : legend) {
                if (sy + 10 > this.height - MARGIN) break;
                graphics.fill(sx, sy, sx + 8, sy + 8, entry[0]);
                graphics.outline(sx, sy, 8, 8, 0xFF000000);
                String name = SLChunkGenerator.materialBlock(entry[1]).getBlock().getName().getString();
                String label = this.font.plainSubstrByWidth(name, SIDEBAR - 44) + String.format(" %d%%", Math.round(100.0 * entry[2] / total));
                graphics.text(this.font, label, sx + 12, sy, 0xFFFFFFFF);
                sy += 10;
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        if (texture != null) {
            minecraft.getTextureManager().release(TEXTURE_ID);
            texture = null;
        }
        super.removed();
    }
}
