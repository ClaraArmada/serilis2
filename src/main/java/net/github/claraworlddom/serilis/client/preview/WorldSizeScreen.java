package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.common.world.SLChunkGenerator;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldScales;
import net.github.claraworlddom.serilis.common.world.tectonic.WorldShape;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Persists map dimensions through the same generator codec used for saved worlds. */
final class WorldSizeScreen extends Screen {
    private final CreateWorldScreen parent;
    private final SLChunkGenerator generator;
    private EditBox widthBox;
    private Button apply;
    private WorldShape selected;
    private Component message = CommonComponents.EMPTY;

    WorldSizeScreen(CreateWorldScreen parent, SLChunkGenerator generator) {
        super(Component.translatable("serilis.world_size.title"));
        this.parent = parent; this.generator = generator;
    }

    @Override protected void init() {
        int x = width / 2 - 110, y = 34;
        String oldWidth = widthBox == null ? Integer.toString(generator.shape().width()) : widthBox.getValue();
        widthBox = new EditBox(font, x, y + 14, 220, 20, Component.translatable("serilis.world_size.width"));
        widthBox.setMaxLength(8); widthBox.setValue(oldWidth); addRenderableWidget(widthBox);
        addRenderableWidget(Button.builder(Component.translatable("serilis.world_size.default"), b -> {
            widthBox.setValue("32768");
        }).bounds(x, y + 44, 106, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("serilis.world_size.earth"), b -> {
            widthBox.setValue(Integer.toString(WorldScales.EARTH_WIDTH));
        }).bounds(x + 114, y + 44, 106, 20).build());
        apply = addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> {
            validateInput();
            if (selected == null) return;
            SLChunkGenerator changed = generator.withShape(selected);
            parent.getUiState().updateDimensions((registries, dimensions) -> dimensions.replaceOverworldGenerator(registries, changed));
            minecraft.gui.setScreen(new TerrainPreviewScreen(parent, parent.getUiState().getSettings()));
        }).bounds(x + 114, height - 28, 106, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(x, height - 28, 106, 20).build());
        widthBox.setResponder(s -> validateInput());
        validateInput();
    }

    private void validateInput() {
        selected = null;
        try {
            int span = Integer.parseInt(widthBox.getValue());
            selected = WorldShape.planet(span);
            message = WorldScales.experimental(selected) ? Component.translatable("serilis.world_size.experimental")
                    : Component.translatable("serilis.world_size.scales");
        } catch (IllegalArgumentException e) { message = Component.translatable("serilis.world_size.invalid"); }
        if (apply != null) apply.active = selected != null;
    }

    @Override public void onClose() { minecraft.gui.setScreen(new TerrainPreviewScreen(parent, parent.getUiState().getSettings())); }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.centeredText(font, title, width / 2, 20, 0xFFFFFFFF);
        int x = width / 2 - 110;
        graphics.text(font, Component.translatable("serilis.world_size.width"), x, 34, 0xFFFFFFFF);
        int y = 112;
        for (var line : font.split(message, Math.min(360, width - 24))) {
            graphics.centeredText(font, line, width / 2, y, selected == null ? 0xFFFF9999 : 0xFFFFFFAA); y += 10;
        }
    }
}
