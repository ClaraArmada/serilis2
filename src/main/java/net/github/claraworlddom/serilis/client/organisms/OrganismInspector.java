package net.github.claraworlddom.serilis.client.organisms;

import com.mojang.blaze3d.platform.InputConstants;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.network.OrganismInspectPayload;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.Locale;

/**
 * The organism inspector (debug; key I by default, in the Debug category; the server answers only players allowed to
 * use cheats): look at an organism and a panel beside the crosshair shows what it is and how it is doing: its gametes
 * and sex (icons), energy, stomach, fat and age bars, size, buoyancy, species, the gene network's outputs, and for a
 * jointed body its muscles and the developed size of each part. The organism under the crosshair is picked from the
 * client's own snapshot; its details are asked for twice a second.
 */
@EventBusSubscriber(modid = Serilis.MODID, value = Dist.CLIENT)
public final class OrganismInspector {
    public static final KeyMapping TOGGLE = new KeyMapping("key.serilis.organism_inspector", InputConstants.KEY_I, KeyMapping.Category.DEBUG);
    static final double RANGE = 24;
    private static boolean on;
    private static int target = Integer.MIN_VALUE, ticks;
    private static OrganismInspectPayload latest;
    private static long receivedAt;

    private OrganismInspector() {
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE);
    }

    @SubscribeEvent
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(Identifier.fromNamespaceAndPath(Serilis.MODID, "organism_inspector"), OrganismInspector::render);
    }

    /** The species of the organism being inspected now (0: none), for the species highlight. */
    static int inspectedSpecies() {
        boolean fresh = on && latest != null && latest.found() && latest.id() == target && System.nanoTime() - receivedAt < 2_000_000_000L;
        return fresh ? (int) latest.value(OrganismInspectPayload.SPECIES) : 0;
    }

    public static void receive(OrganismInspectPayload payload) {
        latest = payload;
        receivedAt = System.nanoTime();
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (TOGGLE.consumeClick()) {
            on = !on;
            if (mc.player != null) mc.player.sendOverlayMessage(Component.translatable(on ? "message.serilis.organism_inspector.on" : "message.serilis.organism_inspector.off"));
        }
        if (!on || mc.player == null) return;
        int picked = pick(mc.player.getEyePosition(), mc.player.getViewVector(1f));
        ticks++;
        if (picked == Integer.MIN_VALUE) {
            target = picked;
            return;
        }
        if (picked != target || ticks >= 10) {
            target = picked;
            ticks = 0;
            ClientPacketDistributor.sendToServer(new OrganismInspectPayload.Request(picked));
        }
    }

    /** The nearest organism (snapshot id) the ray from the eye meets, testing each part's bounding sphere. */
    static int pick(Vec3 eye, Vec3 look) {
        return pick(eye, look, RANGE, null);
    }

    /**
     * The nearest organism (snapshot id; {@link Integer#MIN_VALUE} for none) the ray from the eye meets within
     * {@code range}, testing each part's bounding sphere; its distance along the ray goes to {@code distance[0]}.
     */
    public static int pick(Vec3 eye, Vec3 look, double range, double @org.jspecify.annotations.Nullable [] distance) {
        ClientOrganisms.Snapshot s = ClientOrganisms.latest();
        int best = Integer.MIN_VALUE;
        double bestT = range;
        for (int i = 0; i < s.count(); i++) {
            double x = s.xyz()[i * 3], y = s.xyz()[i * 3 + 1], z = s.xyz()[i * 3 + 2];
            int parts = s.partCount()[i];
            for (int k = 0; k < Math.max(1, parts); k++) {
                double cx = x, cy = y, cz = z, r;
                if (parts == 0) {
                    r = s.size()[i] * 0.6;
                } else {
                    int o = (s.partStart()[i] + k) * ClientOrganisms.PART_FLOATS;
                    float[] p = s.parts();
                    cx += p[o];
                    cy += p[o + 1];
                    cz += p[o + 2];
                    r = 0.5 * Math.sqrt(p[o + 3] * p[o + 3] + p[o + 4] * p[o + 4] + p[o + 5] * p[o + 5]);
                }
                r = Math.max(r, 0.08); // tiny ones are still clickable
                double dx = cx - eye.x, dy = cy - eye.y, dz = cz - eye.z;
                double t = dx * look.x + dy * look.y + dz * look.z;
                if (t < 0 || t > bestT) continue;
                double miss = dx * dx + dy * dy + dz * dz - t * t;
                if (miss <= r * r) {
                    bestT = t;
                    best = s.ids()[i];
                }
            }
        }
        if (distance != null) distance[0] = bestT;
        return best;
    }

    /** Where an organism of the client's latest snapshot is (null if it isn't in it). */
    public static @org.jspecify.annotations.Nullable Vec3 position(int id) {
        ClientOrganisms.Snapshot s = ClientOrganisms.latest();
        int i = s.index().getOrDefault(id, -1);
        return i < 0 ? null : new Vec3(s.xyz()[i * 3], s.xyz()[i * 3 + 1], s.xyz()[i * 3 + 2]);
    }

    /** An organism's size (blocks across, as the snapshot carries it) and part count; null if it isn't in the snapshot. */
    public static float @org.jspecify.annotations.Nullable [] shape(int id) {
        ClientOrganisms.Snapshot s = ClientOrganisms.latest();
        int i = s.index().getOrDefault(id, -1);
        return i < 0 ? null : new float[]{s.size()[i], s.partCount()[i]};
    }

    private static void bar(GuiGraphicsExtractor g, Font font, int x, int y, int w, String label, float value, float max, int colour) {
        g.text(font, label, x, y, 0xFFC8C8C8);
        int bx = x + 46, bw = w - 46;
        g.fill(bx, y + 1, bx + bw, y + 7, 0xFF303030);
        float f = max <= 0 ? 0 : Math.clamp(value / max, 0f, 1.5f);
        g.fill(bx, y + 1, bx + Math.round(bw * Math.min(f, 1)), y + 7, colour);
        if (f > 1) g.fill(bx + bw - 2, y, bx + bw, y + 8, 0xFFFF5050); // over capacity (a stretched stomach)
    }

    private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (!on) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int x = g.guiWidth() / 2 + 14, y = g.guiHeight() / 2 - 40, w = 170;
        boolean fresh = latest != null && latest.id() == target && System.nanoTime() - receivedAt < 2_000_000_000L;
        if (target == Integer.MIN_VALUE || !fresh) {
            if (target != Integer.MIN_VALUE) g.text(font, "…", x, y, 0xFFA0A0A0);
            return;
        }
        OrganismInspectPayload d = latest;
        if (!d.allowed()) {
            g.fill(x - 3, y - 3, x + w, y + 11, 0xA0000000);
            g.text(font, "Organism inspector: needs cheats", x, y, 0xFFFF8080);
            return;
        }
        if (!d.found()) return;
        int parts = (int) d.value(OrganismInspectPayload.PARTS), morphs = (int) d.value(OrganismInspectPayload.MORPHS);
        String[] textLines = d.text().split("\n");
        int lines = 18 + textLines.length + (parts > 1 ? 3 : 0);
        g.fill(x - 4, y - 4, x + w + 2, y + lines * 10 + 2, 0xB0101418);
        // title: id, species, sex icons
        int gametes = (int) d.value(OrganismInspectPayload.GAMETES);
        String gameteIcon = switch (gametes) {
            case 1 -> "♀";
            case 2 -> "♂";
            case 3 -> "⚥";
            default -> "○";
        };
        boolean dead = d.value(OrganismInspectPayload.DEAD) > 0;
        g.text(font, String.format(Locale.ROOT, "#%d  species %d%s", d.id(), (int) d.value(OrganismInspectPayload.SPECIES), dead ? "  (dead)" : ""), x, y, 0xFFFFFFFF);
        g.text(font, gameteIcon, x + w - 10, y, gametes == 0 ? 0xFF909090 : 0xFFFFC0E0);
        y += 11;
        // sex, and each morph switch's category as a letter (A, B, ...; "?" before the switches are drawn)
        StringBuilder morphText = new StringBuilder();
        int organs = (int) d.value(net.github.claraworlddom.serilis.common.organisms.Inspection.tail(parts, 0)[3]);
        int[] sections = net.github.claraworlddom.serilis.common.organisms.Inspection.tail(parts, organs);
        int tail = sections[4];
        for (int m = 0; m < morphs; m++) {
            int category = (int) d.value(tail + 2 * m);
            morphText.append(category < 0 ? "?" : String.valueOf((char) ('A' + category)));
        }
        boolean drawn = d.value(OrganismInspectPayload.DRAWN) > 0;
        // (an asexual organism carries a sex switch too, but it only matters through its network: shown as "-")
        String sexText = gametes == 0 ? "-" : String.format(Locale.ROOT, "%s (%.0f%% female)",
                drawn ? d.value(OrganismInspectPayload.FEMALE) > 0 ? "female" : "male" : "?", 100 * d.value(OrganismInspectPayload.FEMALE_CHANCE));
        g.text(font, String.format(Locale.ROOT, "%s  sex %s  morphs %s",
                        gametes == 0 ? "asexual" : gametes == 3 ? "hermaphrodite" : gametes == 1 ? "eggs" : "sperm", sexText,
                        morphs == 0 ? "none" : morphText),
                x, y, 0xFFD0D0D0);
        y += 11;
        bar(g, font, x, y, w, "energy", d.value(OrganismInspectPayload.ENERGY), d.value(OrganismInspectPayload.CAPACITY), 0xFF60D060);
        y += 10;
        bar(g, font, x, y, w, "stomach", d.value(OrganismInspectPayload.GUT), d.value(OrganismInspectPayload.GUT_CAP), 0xFFB08050);
        y += 10;
        bar(g, font, x, y, w, "fat", d.value(OrganismInspectPayload.FAT), d.value(OrganismInspectPayload.FAT_CAP), 0xFFE8D070);
        y += 10;
        bar(g, font, x, y, w, "damage", d.value(OrganismInspectPayload.DAMAGE), 1, 0xFFD07040);
        y += 10;
        bar(g, font, x, y, w, "network", d.value(OrganismInspectPayload.NETWORK_DAMAGE), 1, 0xFF9070D0);
        y += 10;
        bar(g, font, x, y, w, "cancer", d.value(OrganismInspectPayload.BURDEN), 1, 0xFFB05080);
        y += 11;
        int gutType = (int) d.value(OrganismInspectPayload.GUT_TYPE), phase = (int) d.value(OrganismInspectPayload.PHASE);
        float everted = d.value(OrganismInspectPayload.EVERSION);
        g.text(font, String.format(Locale.ROOT, "%s%s%s  supp %.0f%% imm %.0f%%",
                gutType == 2 ? "through-gut" : gutType == 1 ? "blind gut" : "no mouth",
                gutType == 1 ? phase == 1 ? " (digesting)" : phase == 2 ? " (expelling)" : " (feeding)" : "",
                everted > 0 ? String.format(Locale.ROOT, ", stomach out %.0f%%", 100 * everted) : "",
                100 * d.value(OrganismInspectPayload.SUPPRESSION), 100 * d.value(OrganismInspectPayload.IMMUNITY)), x, y, 0xFFC8C8C8);
        y += 11;
        // organs, and age (shown only: nothing reads it as a clock)
        int chambers = (int) d.value(OrganismInspectPayload.CHAMBERS), hearts = (int) d.value(OrganismInspectPayload.HEARTS);
        g.text(font, String.format(Locale.ROOT, "%s%s%s  repair %.0f%%  age %dm",
                chambers == 0 ? "no stomach at the mouth" : chambers == 1 ? "stomach" : "stomach x" + chambers,
                d.value(OrganismInspectPayload.INTESTINE) > 0 ? ", intestine" : "",
                hearts == 0 ? "" : String.format(Locale.ROOT, ", heart%s %.0f%%", hearts > 1 ? " x" + hearts : "", 100 * d.value(OrganismInspectPayload.HEART_RATE)),
                100 * d.value(OrganismInspectPayload.REPAIR), (int) (d.value(OrganismInspectPayload.AGE) / 1200)), x, y, 0xFFC8C8C8);
        y += 11;
        // per part: tissue damage (orange) and nutrients reaching it (blue); per organ: damage (letters s, i, h)
        g.text(font, "damage", x, y, 0xFFC8C8C8);
        for (int k = 0; k < parts && k < 24; k++) {
            float dm = d.value(sections[1] + k);
            int px = x + 46 + k * 5;
            g.fill(px, y, px + 4, y + 8, 0xFF303030);
            g.fill(px, y + 8 - Math.round(8 * dm), px + 4, y + 8, 0xFFD07040);
        }
        for (int k = 0; k < organs && k < 8; k++) {
            float dm = d.value(sections[3] + 2 + 2 * k);
            int ox = x + w - 8 * (organs - k) - 2;
            g.fill(ox, y, ox + 6, y + 8, 0xFF303030);
            g.fill(ox, y + 8 - Math.round(8 * dm), ox + 6, y + 8, 0xFFE0A060);
        }
        y += 10;
        g.text(font, "supply", x, y, 0xFFC8C8C8);
        for (int k = 0; k < parts && k < 24; k++) {
            float su = d.value(sections[2] + k);
            int px = x + 46 + k * 5;
            g.fill(px, y, px + 4, y + 8, 0xFF303030);
            g.fill(px, y + 8 - Math.round(8 * su), px + 4, y + 8, su < 0.99f ? 0xFF5090E0 : 0xFF4A6A90);
        }
        y += 11;
        float rise = d.value(OrganismInspectPayload.BUOYANCY);
        g.text(font, String.format(Locale.ROOT, "size %.2f  %s %.3f/t  crowd %.0f%%", d.value(OrganismInspectPayload.SIZE), rise >= 0 ? "▲" : "▼",
                Math.abs(rise), 100 * d.value(OrganismInspectPayload.CROWD) * 2), x, y, 0xFFC8C8C8);
        y += 11;
        // the network's outputs, as little columns
        String[] names = {"cil", "trn", "spl", "fd", "gr", "spn", "sex", "eng", "evt", "rep", "att"};
        int cw = (w - 4) / names.length;
        for (int k = 0; k < Genome.OUTPUTS; k++) {
            float a = d.value(OrganismInspectPayload.OUTPUTS + k);
            int cx = x + k * cw;
            g.fill(cx, y, cx + cw - 3, y + 12, 0xFF303030);
            g.fill(cx, y + 12 - Math.round(12 * Math.clamp(a, 0f, 1f)), cx + cw - 3, y + 12, a > 0.5f ? 0xFF70B0FF : 0xFF4A6A90);
            g.text(font, names[k], cx, y + 14, 0xFF909090);
        }
        y += 25;
        // digestion: efficiency on each food (mats, plants, floating, detritus, prey), and prey touching it
        String[] foods = {"mat", "pla", "flo", "det", "pry", "sus"};
        int fw = (w - 4) / foods.length;
        for (int k = 0; k < foods.length; k++) {
            float e = d.value(OrganismInspectPayload.EFFICIENCY + k);
            int fx = x + k * fw;
            g.fill(fx, y, fx + fw - 3, y + 6, 0xFF303030);
            g.fill(fx, y, fx + Math.round((fw - 3) * e / 0.95f), y + 6, k == 4 ? 0xFFE06060 : 0xFF70C070);
            g.text(font, foods[k], fx, y + 8, 0xFF909090);
        }
        if (d.value(OrganismInspectPayload.PREY) > 0) g.text(font, "prey in reach", x + w - 64, y - 11, 0xFFFF8080);
        y += 20;
        if (parts > 1) {
            // muscles (activation) and parts (developed size)
            int base = OrganismInspectPayload.FIXED_FIELDS;
            g.text(font, "muscles", x, y, 0xFFC8C8C8);
            for (int j = 1; j < parts && j < 24; j++) {
                float a = d.value(base + j - 1);
                int mx = x + 46 + (j - 1) * 5;
                g.fill(mx, y, mx + 4, y + 8, 0xFF303030);
                g.fill(mx, y + 8 - Math.round(8 * a), mx + 4, y + 8, 0xFFE07070);
            }
            y += 10;
            g.text(font, "parts", x, y, 0xFFC8C8C8);
            for (int k = 0; k < parts && k < 24; k++) {
                float sc = d.value(base + parts - 1 + k);
                int px = x + 46 + k * 5;
                g.fill(px, y, px + 4, y + 8, 0xFF303030);
                g.fill(px, y + 8 - Math.round(8 * sc), px + 4, y + 8, 0xFFC0A0E0);
            }
            y += 10;
            // condition: how weakened each part is by resorbing (red), none shown when fine
            g.text(font, "condition", x, y, 0xFFC8C8C8);
            for (int k = 0; k < parts && k < 24; k++) {
                float c = d.value(base + parts - 1 + parts + k);
                int px = x + 46 + k * 5;
                g.fill(px, y, px + 4, y + 8, 0xFF303030);
                g.fill(px, y + 8 - Math.round(8 * c), px + 4, y + 8, 0xFFFF6060);
            }
            y += 10;
        }
        for (String text : textLines) {
            g.text(font, text, x, y, 0xFF909090);
            y += 10;
        }
    }
}
