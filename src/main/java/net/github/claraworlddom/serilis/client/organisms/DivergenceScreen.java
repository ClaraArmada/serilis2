package net.github.claraworlddom.serilis.client.organisms;

import com.mojang.blaze3d.platform.InputConstants;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.DivergencePayload;
import net.github.claraworlddom.serilis.common.organisms.Divergence;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The divergence view (V on the debug map, or {@code /serilis organisms tree view}): species as bands over time, see
 * {@link DivergenceView}. S switches the band widths between linear and square root; it asks the server again every
 * 10 seconds while open. Esc goes back to where it was opened from.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public class DivergenceScreen extends Screen {
    private static boolean sqrt;
    private final @Nullable Screen back;
    private Divergence data;
    private DivergenceView view;
    private long askedAt = System.nanoTime();
    private int laidW = -1, laidH = -1;

    public DivergenceScreen(Divergence data, @Nullable Screen back) {
        super(Component.literal("Species divergence"));
        this.data = data;
        this.back = back;
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(DivergencePayload.TYPE, (payload, context) -> {
            Divergence d = Divergence.decode(payload.data());
            if (d == null) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.gui.screen() instanceof DivergenceScreen open) open.update(d);
            else mc.gui.setScreen(new DivergenceScreen(d, mc.gui.screen()));
        });
    }

    /** Asks the server for the view (it opens when the answer comes). */
    public static void request() {
        ClientPacketDistributor.sendToServer(new DivergencePayload.Request(true));
    }

    void update(Divergence d) {
        data = d;
        view = null;
    }

    private DivergenceView view() {
        if (view == null || laidW != width || laidH != height) {
            view = new DivergenceView(data, sqrt);
            view.layout(16, 30, Math.max(40, width - 160), Math.max(60, height - 24));
            laidW = width;
            laidH = height;
        }
        return view;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        if (System.nanoTime() - askedAt > 10_000_000_000L) {
            askedAt = System.nanoTime();
            request();
        }
        graphics.fill(0, 0, width, height, 0xFF101418);
        DivergenceView.Canvas canvas = new DivergenceView.Canvas() {
            public void fill(int x0, int y0, int x1, int y1, int argb) {
                graphics.fill(x0, y0, x1, y1, argb);
            }

            public void text(String s, int x, int y, int argb) {
                graphics.text(font, s, x, y, argb);
            }

            public int textWidth(String s) {
                return font.width(s);
            }
        };
        DivergenceView v = view();
        v.draw(canvas);
        long varieties = data.bands().stream().filter(Divergence.Band::variety).count();
        graphics.text(font, String.format(Locale.ROOT, "Species divergence: %d species, %d incipient varieties; width = numbers (%s, S), gap and colour = genome distance;",
                data.bands().size() - varieties, varieties, sqrt ? "square root" : "linear"), 6, 3, 0xFFFFFFFF);
        graphics.text(font, String.format(Locale.ROOT, "dashed: split confirmed (past the species line %.1f, where hybrids are sterile); faint: not yet a species; Esc: back",
                data.threshold()), 6, 13, 0xFFA0A0A0);
        Divergence.Band hit = v.hit(mouseX, mouseY);
        if (hit != null) {
            List<String> lines = v.describe(hit, mouseX);
            int w = 0;
            for (String s : lines) w = Math.max(w, font.width(s));
            int x = Math.min(mouseX + 10, width - w - 8), y = Math.min(mouseY + 10, height - lines.size() * 10 - 8);
            graphics.fill(x - 3, y - 3, x + w + 3, y + lines.size() * 10 + 1, 0xE0000000);
            for (int k = 0; k < lines.size(); k++) graphics.text(font, lines.get(k), x, y + k * 10, k == 0 ? 0xFFFFFFFF : 0xFFC8C8C8);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_S) {
            sqrt = !sqrt;
            view = null;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(back);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
