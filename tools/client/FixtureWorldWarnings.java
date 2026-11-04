package net.github.claraworlddom.serilis.client.preview;

import net.github.claraworlddom.serilis.Serilis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Only opt-in report fixtures may acknowledge their experimental-world warning. Ordinary saves, backup/version
 * migration questions, datapack failures and other confirmation screens are never handled here. */
@EventBusSubscriber(modid=Serilis.MODID,value=Dist.CLIENT)
public final class FixtureWorldWarnings {
    private static final java.util.Set<net.minecraft.client.gui.screens.Screen> ACKNOWLEDGED=
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        String cube=System.getProperty("serilis.cubeSmokeWorld","");
        String engine=System.getProperty("serilis.engineSmokeWorld","");
        boolean fixture=System.getProperty("serilis.cubeSmoke")!=null && (cube.isEmpty() || cube.startsWith("cube-height-"))
                || System.getProperty("serilis.engineSmoke")!=null && (engine.isEmpty() || engine.startsWith("engine-smoke-"));
        String terrain=System.getProperty("serilis.terrainBugWorld","");
        fixture |= System.getProperty("serilis.terrainBugSmoke")!=null && (terrain.isEmpty() || terrain.startsWith("terrain-bug-"));
        fixture |= System.getProperty("serilis.lodWaterSmoke")!=null && terrain.startsWith("terrain-bug-");
        if(!fixture)return;
        var screen=Minecraft.getInstance().gui.screen(); if(screen==null)return;
        if(ACKNOWLEDGED.contains(screen))return;
        String buttonKey;
        if(screen instanceof BackupConfirmScreen && screen.getTitle().getString().equals(Component.translatable("selectWorld.backupQuestion.experimental").getString()))
            buttonKey="selectWorld.backupJoinSkipButton";
        else if(screen instanceof ConfirmScreen && screen.getTitle().getString().equals(Component.translatable("selectWorld.warning.experimental.title").getString()))
            buttonKey="gui.yes";
        else return;
        String message=Component.translatable(buttonKey).getString();
        for(var child:screen.children())if(child instanceof Button button && button.active && button.visible && button.getMessage().getString().equals(message)) {
            ACKNOWLEDGED.add(screen); // loading is asynchronous; the same screen can survive several more ticks
            Serilis.LOGGER.info("Acknowledging experimental settings for an isolated preview fixture");
            button.onPress(new KeyEvent(257,0,0)); break;
        }
    }
}
