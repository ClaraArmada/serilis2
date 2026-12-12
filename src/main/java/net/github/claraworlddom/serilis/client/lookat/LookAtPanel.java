package net.github.claraworlddom.serilis.client.lookat;

import com.mojang.blaze3d.platform.InputConstants;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.client.SerilisClientConfig;
import net.github.claraworlddom.serilis.client.organisms.OrganismInspector;
import net.github.claraworlddom.serilis.common.blocks.HotBlock;
import net.github.claraworlddom.serilis.common.fluids.MoltenContents;
import net.github.claraworlddom.serilis.common.fluids.MoltenRockBucketItem;
import net.github.claraworlddom.serilis.common.fluids.MoltenRockFluid;
import net.github.claraworlddom.serilis.common.network.LookAtPayload;
import net.github.claraworlddom.serilis.common.world.LookAtText;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The look-at panel (4 December 2026; like the WAILA and Jade mods): a compact panel at the top centre of the screen
 * naming what the crosshair targets and what matters about it. Blocks and fluids come from one ray (fluids are seen
 * from outside them; from inside, the ray looks through), organisms from their parts' bounding spheres in the client's
 * snapshot, entities from their boxes; the nearest wins. The client fills in what it knows (name, mod, block state,
 * melt, health); the server adds the rest ({@link LookAtPayload}: water chemistry and temperature, species and
 * condition, rock), asked for only while the panel is on, when the target changes (at most five times a second) and
 * twice a second while it stays. The look-at key (K) cycles off, on and debug detail (air, wind, weather, light,
 * period, generator revision, coordinates); the pick key (G) puts what is looked at into the hotbar (creative: the
 * block's item, a bucket of the fluid, the entity's spawn egg; in survival the vanilla pick, from the inventory).
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class LookAtPanel {
    public static final KeyMapping TOGGLE = new KeyMapping("key.serilis.look_at", InputConstants.KEY_K, KeyMapping.Category.MISC);
    public static final KeyMapping PICK = new KeyMapping("key.serilis.look_at_pick", InputConstants.KEY_G, KeyMapping.Category.INVENTORY);
    /** Ticks between questions about the same target, and the fewest between questions as the target changes. */
    static final int REFRESH_TICKS = 10, MIN_TICKS = 4;
    private static final int LABEL = 0xFFA0A0A0, VALUE = 0xFFE8E8E8, TITLE = 0xFFFFFFFF, MOD = 0xFF6A8CFF, PANEL = 0xC0101418, EDGE = 0xFF3A4A6A;
    private static final int MAX_WIDTH = 330;

    /** What the crosshair targets. {@code key} tells targets apart for asking the server again. */
    record Target(LookAtPayload.Target kind, BlockPos pos, int id, @Nullable Entity entity, double distance) {
        String key() {
            return kind + "|" + pos.asLong() + "|" + id;
        }
    }

    private static @Nullable Target target;
    private static int ticksSinceAsked = Integer.MAX_VALUE / 2, seq;
    private static final String[] ASKED = new String[16];
    private static List<String> serverLines = List.of();
    private static String serverKey = "";

    private LookAtPanel() {
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE);
        event.register(PICK);
    }

    @SubscribeEvent
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(Identifier.fromNamespaceAndPath(Serilis.MODID, "look_at"), LookAtPanel::render);
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(LookAtPayload.TYPE, (payload, context) -> receive(payload));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        target = null;
        serverLines = List.of();
        serverKey = "";
    }

    static void receive(LookAtPayload payload) {
        String key = ASKED[payload.seq() & 15];
        if (key == null) return;
        serverLines = payload.lines();
        serverKey = key;
    }

    // ---------------------------------------------------------------- each tick: keys, the target, asking the server

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (TOGGLE.consumeClick()) {
            SerilisClientConfig.LookAt next = SerilisClientConfig.LookAt.values()[(SerilisClientConfig.lookAt().ordinal() + 1) % 3];
            if (SerilisClientConfig.SPEC.isLoaded()) {
                SerilisClientConfig.LOOK_AT.set(next);
                SerilisClientConfig.LOOK_AT.save();
            }
            if (mc.player != null) mc.player.sendOverlayMessage(Component.translatable("message.serilis.look_at." + next.name().toLowerCase(Locale.ROOT)));
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            target = null;
            return;
        }
        SerilisClientConfig.LookAt mode = SerilisClientConfig.lookAt();
        boolean picking = false;
        while (PICK.consumeClick()) picking = true;
        if (mode == SerilisClientConfig.LookAt.OFF && !picking) {
            target = null;
            return;
        }
        target = find(mc, player);
        if (picking && mc.gui.screen() == null) pick(mc, player, target);
        if (mode == SerilisClientConfig.LookAt.OFF) return;
        // ask the server: a new target soon, the same one twice a second; nothing when there is nothing to say
        ticksSinceAsked++;
        boolean debug = mode == SerilisClientConfig.LookAt.DEBUG;
        Target t = target;
        if (t == null && !debug) return;
        String key = t == null ? "none" : t.key();
        boolean changed = !key.equals(ASKED[seq & 15]);
        if (changed ? ticksSinceAsked < MIN_TICKS : ticksSinceAsked < REFRESH_TICKS) return;
        var connection = mc.getConnection();
        if (connection == null || !connection.hasChannel(LookAtPayload.Request.TYPE)) return;
        seq++;
        ASKED[seq & 15] = key;
        ticksSinceAsked = 0;
        BlockPos pos = t == null ? player.blockPosition() : t.pos();
        ClientPacketDistributor.sendToServer(new LookAtPayload.Request(seq, t == null ? LookAtPayload.Target.NONE : t.kind(), pos, t == null ? 0 : t.id(), debug));
    }

    /** The nearest of the block or fluid, the organism and the entity under the crosshair (null: nothing in range). */
    static @Nullable Target find(Minecraft mc, LocalPlayer player) {
        double range = SerilisClientConfig.lookAtRange() > 0 ? SerilisClientConfig.lookAtRange() : player.blockInteractionRange();
        Vec3 eye = player.getEyePosition(1), look = player.getViewVector(1);
        ClientLevel level = mc.level;
        Target best = null;
        double solidDistance = range;
        HitResult solid = player.pick(range, 1, false);
        if (solid instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK) {
            solidDistance = b.getLocation().distanceTo(eye);
            best = new Target(LookAtPayload.Target.BLOCK, b.getBlockPos(), 0, null, solidDistance);
        }
        // fluids are seen from outside them only: from inside, the ray looks through (at what's in the water)
        if (level.getFluidState(BlockPos.containing(eye)).isEmpty()) {
            HitResult wet = player.pick(range, 1, true);
            if (wet instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && !level.getFluidState(b.getBlockPos()).isEmpty()) {
                double d = b.getLocation().distanceTo(eye);
                if (best == null || d < best.distance() - 1e-3) best = new Target(LookAtPayload.Target.FLUID, b.getBlockPos(), 0, null, d);
            }
        }
        double[] distance = new double[1];
        int organism = OrganismInspector.pick(eye, look, range, distance);
        // organisms in water: seen through the water's surface (the water is what you'd see first, but not what you look at)
        if (organism != Integer.MIN_VALUE && distance[0] < solidDistance) {
            Vec3 at = OrganismInspector.position(organism);
            best = new Target(LookAtPayload.Target.ORGANISM, BlockPos.containing(at != null ? at : eye.add(look.scale(distance[0]))), organism, null, distance[0]);
        }
        Vec3 end = eye.add(look.scale(range));
        AABB box = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box, e -> !e.isSpectator() && e.isPickable(), range * range);
        if (hit != null) {
            double d = hit.getLocation().distanceTo(eye);
            if (best == null || d < best.distance()) best = new Target(LookAtPayload.Target.ENTITY, hit.getEntity().blockPosition(), hit.getEntity().getId(), hit.getEntity(), d);
        }
        return best;
    }

    // ---------------------------------------------------------------- picking into the hotbar

    /** What picking a target gives in creative: the block's item, a bucket of the fluid, the entity's pick (a spawn egg). */
    static ItemStack pickStack(Minecraft mc, LocalPlayer player, Target t) {
        ClientLevel level = mc.level;
        return switch (t.kind()) {
            case BLOCK -> level.getBlockState(t.pos()).getCloneItemStack(t.pos(), level, false, player);
            case FLUID -> bucket(level.getFluidState(t.pos()));
            case ENTITY -> {
                ItemStack stack = t.entity() == null ? null : t.entity().getPickResult();
                yield stack == null ? ItemStack.EMPTY : stack;
            }
            default -> ItemStack.EMPTY; // organisms have no item
        };
    }

    static ItemStack bucket(FluidState fluid) {
        Item bucket = fluid.isEmpty() ? Items.AIR : fluid.getType().getBucket();
        if (bucket == Items.AIR) return ItemStack.EMPTY;
        if (fluid.getType() instanceof MoltenRockFluid) return MoltenRockBucketItem.of(bucket, MoltenContents.of(fluid));
        return new ItemStack(bucket);
    }

    private static void pick(Minecraft mc, LocalPlayer player, @Nullable Target t) {
        if (t == null || mc.gameMode == null) return;
        if (!player.hasInfiniteMaterials()) {
            // survival: vanilla's pick (the server finds it in the inventory; within reach)
            if (t.kind() == LookAtPayload.Target.BLOCK) mc.gameMode.handlePickItemFromBlock(t.pos(), false);
            else if (t.kind() == LookAtPayload.Target.ENTITY && t.entity() != null) mc.gameMode.handlePickItemFromEntity(t.entity(), false);
            else player.sendOverlayMessage(Component.translatable("message.serilis.look_at.pick_creative"));
            return;
        }
        ItemStack stack = pickStack(mc, player, t);
        if (stack.isEmpty()) {
            player.sendOverlayMessage(Component.translatable("message.serilis.look_at.pick_none"));
            return;
        }
        Inventory inventory = player.getInventory();
        int existing = inventory.findSlotMatchingItem(stack);
        if (existing >= 0 && Inventory.isHotbarSlot(existing)) {
            inventory.setSelectedSlot(existing);
            return;
        }
        // as vanilla's creative pick: the best hotbar slot, its old item moved to a free slot (each change told to the server)
        int slot = inventory.getSuitableHotbarSlot();
        inventory.setSelectedSlot(slot);
        ItemStack old = inventory.getItem(slot);
        if (!old.isEmpty()) {
            int free = inventory.getFreeSlot();
            if (free >= 0 && free != slot) {
                inventory.setItem(free, old);
                mc.gameMode.handleCreativeModeItemAdd(old, menuSlot(free));
            }
        }
        inventory.setItem(slot, stack);
        mc.gameMode.handleCreativeModeItemAdd(stack, menuSlot(slot));
    }

    /** The player's inventory menu slot of an inventory index (the hotbar sits at 36..44). */
    static int menuSlot(int index) {
        return Inventory.isHotbarSlot(index) ? 36 + index : index;
    }

    // ---------------------------------------------------------------- the client's own lines

    /** The panel's title, icon and the lines the client knows itself (then the server's). */
    record Header(String title, String mod, ItemStack icon, List<String> lines) {
    }

    static Header header(Minecraft mc, Target t, boolean debug) {
        ClientLevel level = mc.level;
        List<String> lines = new ArrayList<>();
        String title, namespace;
        ItemStack icon = ItemStack.EMPTY;
        switch (t.kind()) {
            case BLOCK -> {
                BlockState state = level.getBlockState(t.pos());
                title = state.getBlock().getName().getString();
                namespace = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
                icon = new ItemStack(state.getBlock().asItem());
                String props = LookAtText.properties(properties(state));
                if (!props.isEmpty()) lines.add(LookAtText.line("State", props));
                if (state.getBlock() instanceof HotBlock hot) lines.add(LookAtText.line("Temperature", String.format(Locale.ROOT, "%.0f °C", hot.temperature())));
                FluidState fluid = state.getFluidState();
                if (!fluid.isEmpty()) lines.add(LookAtText.line("In", fluid.createLegacyBlock().getBlock().getName().getString()));
                float hardness = state.getDestroySpeed(level, t.pos());
                lines.add(LookAtText.line("Hardness", hardness < 0 ? "unbreakable" : String.format(Locale.ROOT, "%.2f%s", hardness,
                        state.requiresCorrectToolForDrops() ? ", needs the right tool" : "")));
            }
            case FLUID -> {
                FluidState fluid = level.getFluidState(t.pos());
                title = fluid.createLegacyBlock().getBlock().getName().getString();
                namespace = BuiltInRegistries.FLUID.getKey(fluid.getType()).getNamespace();
                icon = bucket(fluid);
                melt(fluid, lines);
                if (!fluid.isSource()) lines.add(LookAtText.line("Flowing", "level " + fluid.getAmount() + " of 8"));
            }
            case ORGANISM -> {
                title = "Organism #" + t.id();
                namespace = Serilis.MODID;
                float[] shape = OrganismInspector.shape(t.id());
                if (shape != null) lines.add(LookAtText.line("Body", (shape[1] <= 1 ? "one part" : (int) shape[1] + " parts") + ", about " + LookAtText.size(shape[0]) + " across"));
            }
            case ENTITY -> {
                Entity e = Objects.requireNonNull(t.entity());
                title = e.getDisplayName().getString();
                namespace = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace();
                ItemStack egg = e.getPickResult();
                if (egg != null) icon = egg;
                if (e instanceof LivingEntity living) lines.add(LookAtText.line("Health", String.format(Locale.ROOT, "%.1f / %.1f", living.getHealth(), living.getMaxHealth())));
            }
            default -> {
                title = "";
                namespace = "";
            }
        }
        if (debug) {
            LocalPlayer p = mc.player;
            lines.add(LookAtText.line("Target", String.format(Locale.ROOT, "%d, %d, %d (%.1f away)", t.pos().getX(), t.pos().getY(), t.pos().getZ(), t.distance())));
            if (p != null) lines.add(position(p));
        }
        return new Header(title, modName(namespace), icon, lines);
    }

    /** Molten rock's composition and temperature, or lava's (vanilla lava is basaltic, about 1150 °C). */
    static void melt(FluidState fluid, List<String> lines) {
        if (fluid.getType() instanceof MoltenRockFluid) {
            MoltenContents c = MoltenContents.of(fluid);
            lines.add(LookAtText.line("Melt", String.format(Locale.ROOT, "%s, %d °C (heat %d of %d)", c.composition().getSerializedName().replace('_', ' '),
                    c.temperature(), c.heat() + 1, net.github.claraworlddom.serilis.common.world.geology.MagmaComposition.HEAT_STEPS)));
        } else if (fluid.is(FluidTags.LAVA)) {
            lines.add(LookAtText.line("Melt", "lava, about 1150 °C"));
        }
    }

    static String position(LocalPlayer p) {
        return LookAtText.line("You", String.format(Locale.ROOT, "%.1f, %.1f, %.1f facing %s", p.getX(), p.getY(), p.getZ(),
                LookAtText.compass(p.getYRot() + 180)));
    }

    static Map<String, String> properties(BlockState state) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Property<?> property : state.getProperties()) out.put(property.getName(), valueName(state, property));
        return out;
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    static String modName(String namespace) {
        if (namespace.isEmpty()) return "";
        return ModList.get().getModContainerById(namespace).map(c -> c.getModInfo().getDisplayName()).orElse(namespace);
    }

    // ---------------------------------------------------------------- drawing

    private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        SerilisClientConfig.LookAt mode = SerilisClientConfig.lookAt();
        if (mode == SerilisClientConfig.LookAt.OFF || mc.player == null || mc.level == null) return;
        boolean debug = mode == SerilisClientConfig.LookAt.DEBUG;
        Target t = target;
        String title, mod;
        ItemStack icon;
        List<String> lines;
        if (t != null) {
            Header h = header(mc, t, debug);
            title = h.title();
            mod = h.mod();
            icon = h.icon();
            lines = new ArrayList<>(h.lines());
        } else if (debug) {
            title = "Nothing in range";
            mod = "";
            icon = ItemStack.EMPTY;
            lines = new ArrayList<>(List.of(position(mc.player)));
        } else return;
        String key = t == null ? "none" : t.key();
        if (key.equals(serverKey)) lines.addAll(serverLines);
        else if (t != null && t.kind() != LookAtPayload.Target.BLOCK && t.kind() != LookAtPayload.Target.ENTITY) lines.add("…");
        Font font = mc.font;
        int iconW = icon.isEmpty() ? 0 : 20;
        int w = Math.max(font.width(title), font.width(mod)) + iconW;
        for (String line : lines) w = Math.max(w, font.width(line));
        w = Math.min(w, MAX_WIDTH);
        int head = Math.max(10 + (mod.isEmpty() ? 0 : 10), iconW > 0 ? 18 : 0), h = head + lines.size() * 10;
        int x = (g.guiWidth() - w) / 2, y = 4;
        g.fill(x - 4, y - 3, x + w + 4, y + h + 2, PANEL);
        g.outline(x - 4, y - 3, w + 8, h + 5, EDGE);
        if (iconW > 0) g.item(icon, x, y);
        g.text(font, font.plainSubstrByWidth(title, w - iconW), x + iconW, y, TITLE);
        if (!mod.isEmpty()) g.text(font, mod, x + iconW, y + 10, MOD);
        int ly = y + head;
        for (String line : lines) {
            int colon = line.indexOf(": ");
            if (colon > 0 && colon < 24) {
                String label = line.substring(0, colon + 1);
                g.text(font, label, x, ly, LABEL);
                int lx = x + font.width(label) + 3;
                g.text(font, font.plainSubstrByWidth(line.substring(colon + 2), x + w - lx), lx, ly, VALUE);
            } else g.text(font, font.plainSubstrByWidth(line, w), x, ly, VALUE);
            ly += 10;
        }
    }
}
