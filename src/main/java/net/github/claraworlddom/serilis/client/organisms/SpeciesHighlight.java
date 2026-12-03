package net.github.claraworlddom.serilis.client.organisms;

import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.SpeciesMembersPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/**
 * Highlights every organism of the inspected species nearby (debug; key H by default, in the Debug category): with the
 * inspector on and an organism under the crosshair, H marks its species: members are drawn bright yellow and
 * opaque, everything else grey and faint. H again turns it off. The member list is asked for once a second.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class SpeciesHighlight {
    public static final KeyMapping TOGGLE = new KeyMapping("key.serilis.organism_species_highlight", InputConstants.KEY_H, KeyMapping.Category.DEBUG);
    private static int species;
    private static IntOpenHashSet members = new IntOpenHashSet();
    private static int ticks;
    private static final int LIT = OrganismPalette.rgba(1f, 0.86f, 0.15f, 1f);

    private SpeciesHighlight() {
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE);
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(SpeciesMembersPayload.TYPE, (payload, context) -> receive(payload));
    }

    static void receive(SpeciesMembersPayload payload) {
        if (payload.species() != species) return;
        IntOpenHashSet set = new IntOpenHashSet(payload.ids().size());
        for (int id : payload.ids()) set.add(id);
        members = set;
    }

    public static boolean active() {
        return species > 0;
    }

    public static int species() {
        return species;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (TOGGLE.consumeClick()) {
            if (mc.player == null) continue;
            if (species > 0) {
                species = 0;
                members = new IntOpenHashSet();
                mc.player.sendOverlayMessage(Component.literal("Species highlight off"));
            } else {
                int s = OrganismInspector.inspectedSpecies();
                if (s <= 0) {
                    mc.player.sendOverlayMessage(Component.literal("Species highlight: look at an organism with the inspector (I) on"));
                } else {
                    species = s;
                    ticks = 20;
                    mc.player.sendOverlayMessage(Component.literal("Highlighting species #" + s));
                }
            }
        }
        if (species > 0 && ++ticks >= 20) {
            ticks = 0;
            ClientPacketDistributor.sendToServer(new SpeciesMembersPayload.Request(species));
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        species = 0;
        members = new IntOpenHashSet();
    }

    /** An organism's colour under the highlight: bright for members, faint grey for the rest; unchanged when off. */
    static int tint(int id, int colour) {
        if (species <= 0) return colour;
        if (members.contains(id)) return LIT;
        // little-endian r, g, b, a bytes: grey of the same brightness, a third of the opacity
        int r = colour & 255, g = colour >>> 8 & 255, b = colour >>> 16 & 255, a = colour >>> 24 & 255;
        int grey = (r + g + b) / 3;
        return grey | grey << 8 | grey << 16 | Math.max(20, a / 3) << 24;
    }
}
