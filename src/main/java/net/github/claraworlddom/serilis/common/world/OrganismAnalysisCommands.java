package net.github.claraworlddom.serilis.common.world;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.github.claraworlddom.serilis.Serilis;
import net.github.claraworlddom.serilis.common.SerilisConfig;
import net.github.claraworlddom.serilis.common.organisms.Census;
import net.github.claraworlddom.serilis.common.organisms.Genome;
import net.github.claraworlddom.serilis.common.organisms.Population;
import net.github.claraworlddom.serilis.common.organisms.RegionModel;
import net.github.claraworlddom.serilis.common.organisms.SeriesRing;
import net.github.claraworlddom.serilis.common.organisms.SpeciesBook;
import net.github.claraworlddom.serilis.common.organisms.world.OrganismWorld;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Analysis commands for organisms (operators only), beside {@link SerilisCommands}' {@code /serilis organisms}:
 * <ul>
 *     <li>{@code species [id]}: the species by population, or one species in detail;</li>
 *     <li>{@code tree [id]}: the phylogeny as text, the whole forest of living lineages or one species' ancestors and
 *     descendants, with populations, extinct marks and incipient varieties; {@code tree view} opens the divergence
 *     view (species as bands over time) for the player;</li>
 *     <li>{@code history [species]}: population history as sparklines, per kind (with deaths by cause) or per species;</li>
 *     <li>{@code where <species>}: where a species lives, nearest first, with clickable teleports;</li>
 *     <li>{@code diversity}: species richness and Shannon index, overall and per region;</li>
 *     <li>{@code export}: CSV files (species, phylogeny, history) in the world folder.</li>
 * </ul>
 */
@EventBusSubscriber(modid = Serilis.MODID)
public final class OrganismAnalysisCommands {
    private static final int TREE_LINES = 60;

    private OrganismAnalysisCommands() {
    }

    private static final SuggestionProvider<CommandSourceStack> SPECIES = (c, b) -> {
        List<String> ids = new ArrayList<>();
        for (SpeciesBook.Species s : book(c).living()) if (ids.size() < 40) ids.add(Integer.toString(s.id()));
        return SharedSuggestionProvider.suggest(ids, b);
    };

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> organisms = Commands.literal("organisms")
                .then(Commands.literal("species").executes(OrganismAnalysisCommands::speciesList)
                        .then(Commands.argument("id", IntegerArgumentType.integer(1)).suggests(SPECIES)
                                .executes(c -> speciesDetail(c, IntegerArgumentType.getInteger(c, "id")))))
                .then(Commands.literal("tree").executes(c -> tree(c, 0))
                        .then(Commands.literal("view").executes(OrganismAnalysisCommands::view))
                        .then(Commands.argument("id", IntegerArgumentType.integer(1)).suggests(SPECIES)
                                .executes(c -> tree(c, IntegerArgumentType.getInteger(c, "id")))))
                .then(Commands.literal("history").executes(c -> history(c, 0))
                        .then(Commands.argument("species", IntegerArgumentType.integer(1)).suggests(SPECIES)
                                .executes(c -> history(c, IntegerArgumentType.getInteger(c, "species")))))
                .then(Commands.literal("where").then(Commands.argument("species", IntegerArgumentType.integer(1)).suggests(SPECIES)
                        .executes(c -> where(c, IntegerArgumentType.getInteger(c, "species")))))
                .then(Commands.literal("diversity").executes(OrganismAnalysisCommands::diversity))
                .then(Commands.literal("export").executes(OrganismAnalysisCommands::export));
        // merged into /serilis (the same permission on every node, whichever registers first)
        event.getDispatcher().register(Commands.literal("serilis").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).then(organisms));
    }

    private static SpeciesBook book(CommandContext<CommandSourceStack> c) {
        return OrganismWorld.of(c.getSource().getLevel()).population().census().book();
    }

    private static void say(CommandContext<CommandSourceStack> c, Component line) {
        c.getSource().sendSuccess(() -> line, false);
    }

    private static void say(CommandContext<CommandSourceStack> c, String line) {
        say(c, Component.literal(line));
    }

    /** "#12 Velora muris" as a link to its details. */
    private static MutableComponent link(SpeciesBook.Species s) {
        return Component.literal("#" + s.id() + " " + s.name()).withStyle(st -> st.withColor(s.alive() ? ChatFormatting.AQUA : ChatFormatting.GRAY)
                .withClickEvent(new ClickEvent.RunCommand("/serilis organisms species " + s.id()))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("Details of species #" + s.id()))));
    }

    private static String counts(SpeciesBook.Species s) {
        if (!s.alive()) return "extinct at t" + s.extinct();
        return s.abstractCount() >= 0.5 ? String.format(Locale.ROOT, "%d + %.0f abstract", s.living(), s.abstractCount()) : s.living() + " living";
    }

    private static boolean noCensus(CommandContext<CommandSourceStack> c, SpeciesBook book) {
        if (book.lastCensus() > 0 || !book.all().isEmpty()) return false;
        c.getSource().sendFailure(Component.literal("No census yet (one every " + Census.INTERVAL + " ticks)."));
        return true;
    }

    // ---------------------------------------------------------------- species

    private static int speciesList(CommandContext<CommandSourceStack> c) {
        SpeciesBook book = book(c);
        if (noCensus(c, book)) return 0;
        List<SpeciesBook.Species> living = book.living();
        double[] d = book.diversity();
        int extinct = book.all().size() - living.size();
        say(c, String.format(Locale.ROOT, "%d living species, %d incipient varieties not counted (%d extinct kept in the tree); Shannon H %.2f, evenness %.2f; census t%d took %.2f ms, %d genome records. By population:",
                living.size(), book.varieties().size(), extinct, d[1], d[2], book.lastCensus(), book.lastCostMs(), book.records()));
        for (int k = 0; k < Math.min(20, living.size()); k++) {
            SpeciesBook.Species s = living.get(k);
            say(c, Component.literal("  ").append(link(s)).append(Component.literal(String.format(Locale.ROOT, "  %s, %s, depth %d, since t%d%s",
                    counts(s), s.kind(), s.depth(), s.firstSeen(), s.parent() == 0 ? "" : ", from #" + s.parent())).withStyle(ChatFormatting.GRAY)));
        }
        if (living.size() > 20) say(c, "  ... and " + (living.size() - 20) + " more");
        varieties(c, book, book.varieties(), 10);
        return living.size();
    }

    /** The incipient varieties (not counted as species yet), with their progress towards the criteria. */
    private static void varieties(CommandContext<CommandSourceStack> c, SpeciesBook book, List<SpeciesBook.Variety> list, int max) {
        int[] st = book.speciationStats();
        SpeciesBook.Criteria cr = book.criteria();
        say(c, Component.literal(String.format(Locale.ROOT, "Incipient varieties: %d now (a species once %.1f from its parent species, the line where hybrids are sterile, "
                        + "for %d censuses, %.0f generations and %d members); so far %d confirmed, %d absorbed again, %d died out uncounted%s",
                list.size(), book.threshold(), cr.censuses(), cr.generations(), cr.members(), st[0], st[1], st[2],
                st[3] > 0 ? ", " + st[3] + " old species merged into their parents" : "")).withStyle(ChatFormatting.GRAY));
        for (int k = 0; k < Math.min(max, list.size()); k++) say(c, Component.literal("  ").append(variety(book, list.get(k))));
        if (list.size() > max) say(c, "  ... and " + (list.size() - max) + " more");
    }

    private static MutableComponent variety(SpeciesBook book, SpeciesBook.Variety v) {
        SpeciesBook.Species s = book.get(v.species());
        SpeciesBook.Criteria cr = book.criteria();
        MutableComponent line = Component.literal("var. " + v.id() + " in ").withStyle(ChatFormatting.DARK_AQUA);
        if (s != null) line.append(link(s));
        return line.append(Component.literal(String.format(Locale.ROOT, ": %d living%s, %.2f from its species, %.1f/%.0f generations, %d/%d censuses, peak %d/%d%s",
                v.living(), v.abstractCount() >= 0.5 ? String.format(Locale.ROOT, " + %.0f abstract", v.abstractCount()) : "", v.distance(), v.generations(),
                cr.generations(), v.censuses(), cr.censuses(), v.peak(), cr.members(), book.ready(v, book.threshold()) ? " (a species at the next census)" : ""))
                .withStyle(ChatFormatting.GRAY));
    }

    private static int view(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = c.getSource().getPlayerOrException();
        net.github.claraworlddom.serilis.common.network.DivergencePayload.send(player);
        say(c, "Opening the divergence view (needs the mod on the client).");
        return 1;
    }

    private static int speciesDetail(CommandContext<CommandSourceStack> c, int id) {
        SpeciesBook book = book(c);
        SpeciesBook.Species s = book.get(id);
        if (s == null) {
            c.getSource().sendFailure(Component.literal("No species #" + id + " in the book (never seen, or pruned)."));
            return 0;
        }
        SpeciesBook.Species parent = book.get(s.parent());
        MutableComponent head = Component.literal("Species ").append(link(s)).append(Component.literal(" (" + s.kind() + ", " + counts(s) + ")"));
        say(c, head);
        MutableComponent from = Component.literal("  Parent: ");
        from.append(parent != null ? link(parent) : Component.literal(s.parent() == 0 ? "none (a founding lineage)" : "#" + s.parent() + " (pruned)"));
        List<SpeciesBook.Species> children = book.children(id);
        from.append(Component.literal(String.format(Locale.ROOT, "; split depth %d; genus of #%d; %d daughter species", s.depth(), s.genus(), children.size())));
        if (s.parent() != 0) from.append(Component.literal(String.format(Locale.ROOT, "; %.2f from its parent%s", s.divergence(),
                s.confirmedAt() >= 0 ? " (began t" + s.firstSeen() + ", a species from t" + s.confirmedAt() + ")" : "")));
        say(c, from);
        List<SpeciesBook.Variety> vs = book.varietiesOf(id);
        if (!vs.isEmpty()) {
            say(c, "  Incipient varieties within it (counted in it):");
            for (int k = 0; k < Math.min(6, vs.size()); k++) say(c, Component.literal("    ").append(variety(book, vs.get(k))));
        }
        say(c, String.format(Locale.ROOT, "  First seen t%d, last seen t%d%s; peak %d; births %d, deaths %d so far; %d genomes; mean size %.2f",
                s.firstSeen(), s.lastSeen(), s.alive() ? "" : ", extinct t" + s.extinct(), s.peak(), s.totalBirths(), s.totalDeaths(), s.genomes(), s.meanSize()));
        Genome g = s.representative();
        int maxParts = SerilisConfig.organismRules().limits().maxParts();
        say(c, String.format(Locale.ROOT, "  Body plan: %s, %s; %s; %s; network %d nodes, %d links; gametes: %s", g.profile().describe(),
                g.body().connectionCount() == 0 ? "one part" : g.body().phenotype(maxParts).parts() + " parts from " + g.body().nodeCount() + " body nodes",
                g.openings().describe(), g.organs().describe(), g.nodes(), g.links(),
                g.makesEggs() ? g.makesSperm() ? "hermaphrodite" : "eggs" : g.makesSperm() ? "sperm" : "asexual only"));
        float[] mt = s.meanTraits();
        if (mt != null) {
            StringBuilder t = new StringBuilder("  Mean traits:");
            for (Genome.Trait tr : new Genome.Trait[]{Genome.Trait.MAX_SIZE, Genome.Trait.METABOLISM, Genome.Trait.FEEDING, Genome.Trait.CILIA_POWER,
                    Genome.Trait.MUTATION_RATE, Genome.Trait.BUOYANCY, Genome.Trait.MAKES_EGGS, Genome.Trait.MAKES_SPERM, Genome.Trait.DIET_PREY,
                    Genome.Trait.HOLDFAST, Genome.Trait.FILTER, Genome.Trait.THERMAL_OPTIMUM}) {
                t.append(String.format(Locale.ROOT, " %s %.2f", tr.name().toLowerCase(Locale.ROOT), mt[tr.ordinal()]));
            }
            say(c, t.toString());
        }
        if (s.topRegions().length > 0) {
            MutableComponent where = Component.literal("  Lives in:");
            for (int k = 0; k < s.topRegions().length; k++) {
                int rx = (int) (s.topRegions()[k] >> 32), rz = (int) s.topRegions()[k];
                where.append(Component.literal(" ")).append(teleport(rx * RegionModel.SIZE + RegionModel.SIZE / 2, rz * RegionModel.SIZE + RegionModel.SIZE / 2,
                        String.format(Locale.ROOT, "region %d,%d (%.0f)", rx, rz, s.topCounts()[k])));
            }
            say(c, where);
        }
        SeriesRing h = s.history();
        if (h.size() > 0) {
            float[] total = h.column(SpeciesBook.LIVING), abs = h.column(SpeciesBook.ABSTRACT);
            for (int k = 0; k < total.length; k++) total[k] += abs[k];
            say(c, "  Living (last " + Math.min(60, total.length) + " censuses): " + SeriesRing.sparkline(total, 60));
        }
        return s.alive() ? 1 : 0;
    }

    private static MutableComponent teleport(int x, int z, String label) {
        return Component.literal("[" + label + "]").withStyle(st -> st.withColor(ChatFormatting.GREEN)
                .withClickEvent(new ClickEvent.SuggestCommand("/tp @s " + x + " ~ " + z))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to fill in a teleport to " + x + ", " + z))));
    }

    // ---------------------------------------------------------------- the tree

    /** The book the tree is being walked for (commands run on the server thread). */
    private static SpeciesBook treeBook;

    private static int tree(CommandContext<CommandSourceStack> c, int id) {
        SpeciesBook book = book(c);
        if (noCensus(c, book)) return 0;
        treeBook = book;
        Map<Integer, List<SpeciesBook.Species>> children = new HashMap<>();
        List<SpeciesBook.Species> roots = new ArrayList<>();
        for (SpeciesBook.Species s : book.all()) {
            if (s.parent() != 0 && book.get(s.parent()) != null) children.computeIfAbsent(s.parent(), k -> new ArrayList<>()).add(s);
            else roots.add(s);
        }
        List<Component> lines = new ArrayList<>();
        if (id == 0) {
            say(c, "Phylogeny (" + book.all().size() + " species in the book; † extinct; living + abstract; ┄ incipient varieties, not counted; "
                    + "/serilis organisms tree view draws it):");
            roots.sort((a, b) -> Double.compare(subtotal(b, children), subtotal(a, children)));
            for (SpeciesBook.Species r : roots) {
                if (!r.alive() && subtotal(r, children) == 0 && roots.size() > 8) continue; // extinct lineages: shown with an id
                walk(r, "", true, children, lines, 0);
            }
        } else {
            SpeciesBook.Species s = book.get(id);
            if (s == null) {
                c.getSource().sendFailure(Component.literal("No species #" + id + " in the book."));
                return 0;
            }
            // ancestors, oldest first
            List<SpeciesBook.Species> chain = new ArrayList<>();
            for (SpeciesBook.Species a = book.get(s.parent()); a != null && chain.size() < 40; a = book.get(a.parent())) chain.addFirst(a);
            say(c, "Ancestors of #" + id + " (oldest first), then its descendants:");
            for (int k = 0; k < chain.size(); k++) lines.add(Component.literal("  ".repeat(Math.min(k, 10)) + "↳ ").append(node(chain.get(k))));
            walk(s, "  ".repeat(Math.min(chain.size(), 10)), true, children, lines, 0);
        }
        for (int k = 0; k < Math.min(TREE_LINES, lines.size()); k++) say(c, lines.get(k));
        if (lines.size() > TREE_LINES) say(c, "  ... " + (lines.size() - TREE_LINES) + " more lines (narrow it with /serilis organisms tree <id>)");
        return lines.size();
    }

    private static double subtotal(SpeciesBook.Species s, Map<Integer, List<SpeciesBook.Species>> children) {
        double t = s.alive() ? s.total() : 0;
        for (SpeciesBook.Species k : children.getOrDefault(s.id(), List.of())) t += subtotal(k, children);
        return t;
    }

    private static MutableComponent node(SpeciesBook.Species s) {
        return link(s).append(Component.literal(s.alive() ? String.format(Locale.ROOT, "  %s", counts(s)) : "  † t" + s.extinct())
                .withStyle(s.alive() ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY));
    }

    private static void walk(SpeciesBook.Species s, String indent, boolean last, Map<Integer, List<SpeciesBook.Species>> children, List<Component> out, int depth) {
        if (out.size() > TREE_LINES + 1) return;
        out.add(Component.literal(indent + (depth == 0 ? "" : last ? "└─" : "├─")).append(node(s)));
        List<SpeciesBook.Species> kids = new ArrayList<>(children.getOrDefault(s.id(), List.of()));
        kids.sort((a, b) -> Double.compare(subtotal(b, children), subtotal(a, children)));
        String next = indent + (depth == 0 ? "" : last ? "   " : "│  ");
        // its incipient varieties (not species yet), faint, under it
        List<SpeciesBook.Variety> vs = treeBook == null ? List.of() : treeBook.varietiesOf(s.id());
        for (int k = 0; k < Math.min(3, vs.size()); k++) {
            SpeciesBook.Variety v = vs.get(k);
            out.add(Component.literal(String.format(Locale.ROOT, "%s┄ var. %d (incipient): %d living, %.2f off, %.1f gen", next + (kids.isEmpty() ? "  " : "│ "), v.id(),
                    v.living() + Math.round(v.abstractCount()), v.distance(), v.generations())).withStyle(ChatFormatting.DARK_GRAY));
        }
        if (vs.size() > 3) out.add(Component.literal(next + (kids.isEmpty() ? "  " : "│ ") + "┄ ... " + (vs.size() - 3) + " more varieties").withStyle(ChatFormatting.DARK_GRAY));
        for (int k = 0; k < kids.size(); k++) walk(kids.get(k), next, k == kids.size() - 1, children, out, depth + 1);
    }

    // ---------------------------------------------------------------- history

    private static int history(CommandContext<CommandSourceStack> c, int id) {
        SpeciesBook book = book(c);
        if (noCensus(c, book)) return 0;
        if (id != 0) {
            SpeciesBook.Species s = book.get(id);
            if (s == null) {
                c.getSource().sendFailure(Component.literal("No species #" + id + " in the book."));
                return 0;
            }
            SeriesRing h = s.history();
            say(c, Component.literal("History of ").append(link(s)).append(Component.literal(String.format(Locale.ROOT,
                    " over %d censuses (every %d ticks, newest right):", h.size(), Census.INTERVAL))));
            series(c, h, new String[]{"living", "abstract", "births", "deaths"});
            return h.size();
        }
        say(c, String.format(Locale.ROOT, "Population history by kind over the last %d censuses (every %d ticks, newest right; living = detailed + abstract):",
                book.kindHistory(0).size(), Census.INTERVAL));
        for (int k = 0; k < Census.KINDS.length; k++) {
            SeriesRing h = book.kindHistory(k);
            if (h.size() == 0) continue;
            float[] living = h.column(SpeciesBook.LIVING), abs = h.column(SpeciesBook.ABSTRACT), births = h.column(SpeciesBook.BIRTHS), deaths = h.column(SpeciesBook.DEATHS);
            float b = 0, d = 0;
            for (int j = 0; j < living.length; j++) {
                living[j] += abs[j];
                b += births[j];
                d += deaths[j];
            }
            if (b == 0 && d == 0 && living[living.length - 1] == 0) continue;
            say(c, String.format(Locale.ROOT, "  %-17s %s  now %.0f, births %.0f, deaths %.0f", Census.KINDS[k], SeriesRing.sparkline(living, 48),
                    living[living.length - 1], b, d));
        }
        SeriesRing causes = book.causeHistory();
        long[] totals = book.causeTotals();
        say(c, "Deaths by cause (per census; total since start):");
        for (int k = 0; k < SpeciesBook.CAUSES.length; k++) {
            say(c, String.format(Locale.ROOT, "  %-10s %s  %d", SpeciesBook.CAUSES[k], SeriesRing.sparkline(causes.column(k), 48), totals[k]));
        }
        if (!book.extinctions().isEmpty()) {
            StringBuilder ext = new StringBuilder("Recent extinctions:");
            List<long[]> list = book.extinctions();
            for (int k = Math.max(0, list.size() - 8); k < list.size(); k++) ext.append(" #").append(list.get(k)[1]).append(" (t").append(list.get(k)[0]).append(')');
            say(c, ext.toString());
        }
        return book.kindHistory(0).size();
    }

    private static void series(CommandContext<CommandSourceStack> c, SeriesRing h, String[] names) {
        for (int col = 0; col < Math.min(names.length, h.columns()); col++) {
            float[] v = h.column(col);
            float last = v.length == 0 ? 0 : v[v.length - 1], max = 0;
            for (float f : v) max = Math.max(max, f);
            say(c, String.format(Locale.ROOT, "  %-9s %s  now %.0f, max %.0f", names[col], SeriesRing.sparkline(v, 48), last, max));
        }
    }

    // ---------------------------------------------------------------- where, diversity

    private static int where(CommandContext<CommandSourceStack> c, int id) {
        ServerLevel level = c.getSource().getLevel();
        OrganismWorld world = OrganismWorld.of(level);
        Population p = world.population();
        SpeciesBook book = p.census().book();
        SpeciesBook.Species s = book.get(id);
        if (s == null) {
            c.getSource().sendFailure(Component.literal("No species #" + id + " in the book."));
            return 0;
        }
        var at = c.getSource().getPosition();
        // individuals, gathered into 16-block cells
        Map<Long, double[]> cells = new HashMap<>(); // {count, x sum, y sum, z sum}
        for (int i = 0; i < p.count(); i++) {
            if (p.dead(i) || book.speciesOf(p.genome(i)) != id) continue;
            long key = (long) Math.floorDiv((int) Math.floor(p.x(i)), 16) << 32 | Math.floorDiv((int) Math.floor(p.z(i)), 16) & 0xFFFFFFFFL;
            double[] v = cells.computeIfAbsent(key, k -> new double[4]);
            v[0]++;
            v[1] += p.x(i);
            v[2] += p.y(i);
            v[3] += p.z(i);
        }
        List<double[]> found = new ArrayList<>(); // {distance, x, y, z, count, abstract?}
        for (double[] v : cells.values()) {
            double x = v[1] / v[0], y = v[2] / v[0], z = v[3] / v[0];
            found.add(new double[]{Math.hypot(x - at.x, z - at.z), x, y, z, v[0], 0});
        }
        for (var e : book.regionSpecies().entrySet()) {
            Double n = e.getValue().get(id);
            if (n == null || n < 0.5) continue;
            int rx = (int) (e.getKey() >> 32), rz = (int) (long) e.getKey();
            RegionModel.Region r = world.regionModel().region(rx, rz);
            if (r == null || r.detailed()) continue;
            double x = rx * RegionModel.SIZE + RegionModel.SIZE / 2.0, z = rz * RegionModel.SIZE + RegionModel.SIZE / 2.0;
            found.add(new double[]{Math.hypot(x - at.x, z - at.z), x, Double.NaN, z, n, 1});
        }
        found.sort((a, b) -> Double.compare(a[0], b[0]));
        say(c, Component.literal("Where ").append(link(s)).append(Component.literal(" lives (" + counts(s) + "), nearest first:")));
        if (found.isEmpty()) say(c, "  nowhere now");
        for (int k = 0; k < Math.min(8, found.size()); k++) {
            double[] f = found.get(k);
            int x = (int) Math.floor(f[1]), z = (int) Math.floor(f[3]);
            String y = Double.isNaN(f[2]) ? "~" : Integer.toString((int) Math.floor(f[2]) + 1);
            MutableComponent tp = Component.literal("[" + x + " " + y + " " + z + "]").withStyle(st -> st.withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent.SuggestCommand("/tp @s " + x + " " + y + " " + z))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to fill in a teleport"))));
            say(c, Component.literal("  ").append(tp).append(Component.literal(String.format(Locale.ROOT, " %.0f blocks: %.0f %s", f[0], f[4],
                    f[5] > 0 ? "abstract (its region becomes detailed when you arrive)" : "individuals")).withStyle(ChatFormatting.GRAY)));
        }
        return found.size();
    }

    /** The diversity line for {@code stats}: richness, Shannon index and evenness, overall and the busiest regions'. */
    public static String diversityLine(SpeciesBook book) {
        double[] d = book.diversity();
        StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, " Diversity: %d species, Shannon H %.2f (evenness %.2f)", (int) d[0], d[1], d[2]));
        List<Map.Entry<Long, Map<Integer, Double>>> regions = new ArrayList<>(book.regionSpecies().entrySet());
        regions.sort((a, b) -> Double.compare(sum(b.getValue()), sum(a.getValue())));
        if (!regions.isEmpty()) sb.append("; busiest regions:");
        for (int k = 0; k < Math.min(3, regions.size()); k++) {
            var e = regions.get(k);
            double[] r = SpeciesBook.diversity(e.getValue().values());
            sb.append(String.format(Locale.ROOT, " (%d, %d) %.0f living, %d species, H %.2f;", (int) (e.getKey() >> 32), (int) (long) e.getKey(), sum(e.getValue()),
                    (int) r[0], r[1]));
        }
        return sb.toString();
    }

    private static double sum(Map<Integer, Double> m) {
        double t = 0;
        for (double v : m.values()) t += v;
        return t;
    }

    private static int diversity(CommandContext<CommandSourceStack> c) {
        SpeciesBook book = book(c);
        if (noCensus(c, book)) return 0;
        double[] d = book.diversity();
        say(c, String.format(Locale.ROOT, "Species richness %d, Shannon index H %.3f (natural log), evenness %.2f. Per region (64 blocks, busiest first; detailed + abstract):",
                (int) d[0], d[1], d[2]));
        List<SpeciesBook.Variety> vs = book.varieties();
        if (!vs.isEmpty()) {
            double in = 0;
            for (SpeciesBook.Variety v : vs) in += v.total();
            say(c, Component.literal(String.format(Locale.ROOT, "  (not counted: %d incipient varieties, %.0f living, inside their species; /serilis organisms species lists them)",
                    vs.size(), in)).withStyle(ChatFormatting.GRAY));
        }
        List<Map.Entry<Long, Map<Integer, Double>>> regions = new ArrayList<>(book.regionSpecies().entrySet());
        regions.sort((a, b) -> Double.compare(sum(b.getValue()), sum(a.getValue())));
        for (int k = 0; k < Math.min(12, regions.size()); k++) {
            var e = regions.get(k);
            double[] r = SpeciesBook.diversity(e.getValue().values());
            int rx = (int) (e.getKey() >> 32), rz = (int) (long) e.getKey();
            say(c, Component.literal("  ").append(teleport(rx * RegionModel.SIZE + 32, rz * RegionModel.SIZE + 32, "region " + rx + "," + rz))
                    .append(Component.literal(String.format(Locale.ROOT, " %.0f living, %d species, H %.2f, evenness %.2f", sum(e.getValue()), (int) r[0], r[1], r[2]))));
        }
        return (int) d[0];
    }

    // ---------------------------------------------------------------- export

    private static int export(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        SpeciesBook book = OrganismWorld.of(level).population().census().book();
        String dim = level.dimension().identifier().toString().replace(':', '_').replace('/', '_');
        Path dir = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("serilis").resolve("organisms")
                .resolve(dim + "-t" + level.getGameTime());
        try {
            int rows = export(book, dir);
            say(c, Component.literal("Exported " + rows + " rows to ").append(Component.literal(dir.toAbsolutePath().normalize().toString())
                    .withStyle(st -> st.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent.CopyToClipboard(dir.toAbsolutePath().normalize().toString()))
                            .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy the path"))))));
            return rows;
        } catch (IOException e) {
            c.getSource().sendFailure(Component.literal("Export failed: " + e.getMessage()));
            return 0;
        }
    }

    /**
     * Writes species.csv (one row per species in the book, with mean traits), phylogeny.csv (parent, child edges),
     * history.csv (per species per census), kinds.csv (per kind per census) and deaths.csv (by cause per census) into
     * {@code dir}. Returns the rows written.
     */
    public static int export(SpeciesBook book, Path dir) throws IOException {
        Files.createDirectories(dir);
        int rows = 0;
        Genome.Trait[] traits = Genome.Trait.values();
        try (Writer w = Files.newBufferedWriter(dir.resolve("species.csv"), StandardCharsets.UTF_8)) {
            StringBuilder head = new StringBuilder("id,name,parent,depth,genus,kind,profile,first_seen,last_seen,extinct,living,abstract,peak,births,deaths,genomes,mean_size");
            for (Genome.Trait t : traits) head.append(',').append(t.name().toLowerCase(Locale.ROOT));
            w.write(head.append('\n').toString());
            for (SpeciesBook.Species s : book.all()) {
                StringBuilder r = new StringBuilder(String.format(Locale.ROOT, "%d,%s,%d,%d,%d,%s,\"%s\",%d,%d,%d,%d,%.2f,%d,%d,%d,%d,%.4f", s.id(), s.name(), s.parent(),
                        s.depth(), s.genus(), s.kind(), s.profile().describe(), s.firstSeen(), s.lastSeen(), s.extinct(), s.living(), s.abstractCount(), s.peak(),
                        s.totalBirths(), s.totalDeaths(), s.genomes(), s.meanSize()));
                float[] mt = s.meanTraits();
                for (int k = 0; k < traits.length; k++) r.append(',').append(mt == null || k >= mt.length ? "" : String.format(Locale.ROOT, "%.5g", mt[k]));
                w.write(r.append('\n').toString());
                rows++;
            }
        }
        try (Writer w = Files.newBufferedWriter(dir.resolve("phylogeny.csv"), StandardCharsets.UTF_8)) {
            w.write("parent,child,child_first_seen,child_extinct\n");
            for (SpeciesBook.Species s : book.all()) {
                if (s.parent() == 0) continue;
                w.write(s.parent() + "," + s.id() + "," + s.firstSeen() + "," + s.extinct() + "\n");
                rows++;
            }
        }
        try (Writer w = Files.newBufferedWriter(dir.resolve("history.csv"), StandardCharsets.UTF_8)) {
            w.write("species,time,living,abstract,births,deaths\n");
            for (SpeciesBook.Species s : book.all()) {
                SeriesRing h = s.history();
                for (int k = 0; k < h.size(); k++) {
                    w.write(String.format(Locale.ROOT, "%d,%d,%.0f,%.2f,%.0f,%.0f%n", s.id(), h.time(k), h.value(k, 0), h.value(k, 1), h.value(k, 2), h.value(k, 3)));
                    rows++;
                }
            }
        }
        try (Writer w = Files.newBufferedWriter(dir.resolve("kinds.csv"), StandardCharsets.UTF_8)) {
            w.write("kind,time,living,abstract,births,deaths\n");
            for (int k = 0; k < Census.KINDS.length; k++) {
                SeriesRing h = book.kindHistory(k);
                for (int j = 0; j < h.size(); j++) {
                    w.write(String.format(Locale.ROOT, "%s,%d,%.0f,%.2f,%.0f,%.0f%n", Census.KINDS[k], h.time(j), h.value(j, 0), h.value(j, 1), h.value(j, 2), h.value(j, 3)));
                    rows++;
                }
            }
        }
        try (Writer w = Files.newBufferedWriter(dir.resolve("deaths.csv"), StandardCharsets.UTF_8)) {
            w.write("time," + String.join(",", SpeciesBook.CAUSES) + "\n");
            SeriesRing h = book.causeHistory();
            for (int j = 0; j < h.size(); j++) {
                StringBuilder r = new StringBuilder(Long.toString(h.time(j)));
                for (int k = 0; k < h.columns(); k++) r.append(',').append((int) h.value(j, k));
                w.write(r.append('\n').toString());
                rows++;
            }
        }
        return rows;
    }
}
