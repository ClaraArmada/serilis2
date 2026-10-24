package net.github.claraworlddom.serilis.mixin.lod;

import net.github.claraworlddom.serilis.client.lod.LodOptions;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds a Distant Terrain section to Video Settings. */
@Mixin(VideoSettingsScreen.class)
public abstract class VideoSettingsScreenLodMixin {
    @Inject(method = "addOptions", at = @At("TAIL"))
    private void serilis$addDistantTerrain(CallbackInfo ci) {
        OptionsList list = ((OptionsSubScreenAccessor) (Object) this).serilis$list();
        if (list == null) return;
        list.addHeader(Component.translatable("options.serilis.lod.header"));
        list.addSmall(LodOptions.create());
    }
}
