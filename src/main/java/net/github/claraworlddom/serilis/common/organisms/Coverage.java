package net.github.claraworlddom.serilis.common.organisms;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where organisms are, for the debug map's overlay (pure; the network payload carries {@link #encode}): a grid of
 * square cells over a stretch of the world, each with how many organisms live in it (individuals in the detailed
 * simulation, plus the regional model's abstract counts shared out over the cells each region covers), its dominant
 * species and dominant kind, and how many species live there; a legend of the dominant species; and the observation
 * stations.
 */
public final class Coverage {
    /** Most cells across or down a grid. */
    public static final int MAX_CELLS = 128;
    /** Most species named in the legend. */
    public static final int LEGEND = 10;

    public record Cell(int index, float count, int species, int kind, int richness) {
    }

    public record LegendEntry(int species, String name, int kind, float count) {
    }

    public record Station(int x, int y, int z, int radius, boolean active) {
    }

    private final int x0, z0, cell, width, height;
    private final List<Cell> cells;
    private final List<LegendEntry> legend;
    private final List<Station> stations;
    private int[] lookup;

    public Coverage(int x0, int z0, int cell, int width, int height, List<Cell> cells, List<LegendEntry> legend, List<Station> stations) {
        this.x0 = x0;
        this.z0 = z0;
        this.cell = cell;
        this.width = width;
        this.height = height;
        this.cells = cells;
        this.legend = legend;
        this.stations = stations;
    }

    public int x0() { return x0; }

    public int z0() { return z0; }

    public int cell() { return cell; }

    public int width() { return width; }

    public int height() { return height; }

    public List<Cell> cells() { return cells; }

    public List<LegendEntry> legend() { return legend; }

    public List<Station> stations() { return stations; }

    /** A grid clamped to {@link #MAX_CELLS} a side and a cell of at least one block. */
    public static int[] clampGrid(int cell, int width, int height) {
        return new int[]{Math.max(1, cell), Math.clamp(width, 0, MAX_CELLS), Math.clamp(height, 0, MAX_CELLS)};
    }

    /**
     * Builds a grid at (x0, z0) of {@code width} × {@code height} cells of {@code cell} blocks from the living
     * ({@code m}), their species ({@code book}) and the regional model's counts ({@code regions}, may be null). A grid of
     * no cells gives only the stations.
     */
    public static Coverage build(SpeciesBook.Members m, SpeciesBook book, RegionModel regions, int x0, int z0, int cell, int width, int height,
                                 List<Station> stations) {
        int[] g = clampGrid(cell, width, height);
        cell = g[0];
        width = g[1];
        height = g[2];
        int n = width * height;
        List<Cell> cells = new ArrayList<>();
        Map<Integer, Float> legendCounts = new HashMap<>();
        if (n > 0) {
            // per cell: count by species and by kind
            List<Map<Integer, Float>> bySpecies = new ArrayList<>(n);
            for (int k = 0; k < n; k++) bySpecies.add(null);
            float[][] byKind = new float[n][];
            for (int i = 0; i < m.count(); i++) {
                if (!m.alive(i)) continue;
                int cx = (int) Math.floor((m.x(i) - x0) / cell), cz = (int) Math.floor((m.z(i) - z0) / cell);
                if (cx < 0 || cz < 0 || cx >= width || cz >= height) continue;
                Genome genome = m.genome(i);
                add(bySpecies, byKind, cz * width + cx, book.speciesOf(genome), SpeciesBook.kind(genome.profile()), 1);
            }
            if (regions != null) {
                for (RegionModel.Region r : regions.regions()) {
                    if (r.counts().isEmpty()) continue;
                    double rx0 = r.rx() * (double) RegionModel.SIZE, rz0 = r.rz() * (double) RegionModel.SIZE;
                    int c0 = (int) Math.floor((rx0 - x0) / cell), c1 = (int) Math.floor((rx0 + RegionModel.SIZE - 1e-6 - x0) / cell);
                    int d0 = (int) Math.floor((rz0 - z0) / cell), d1 = (int) Math.floor((rz0 + RegionModel.SIZE - 1e-6 - z0) / cell);
                    if (c1 < 0 || d1 < 0 || c0 >= width || d0 >= height) continue;
                    for (var e : r.counts().entrySet()) {
                        if (e.getValue() <= 0) continue;
                        int species = book.regionalSpecies(e.getKey());
                        SpeciesBook.Species s = book.get(species);
                        RegionModel.Species rs = regions.species(e.getKey());
                        int kind = s != null ? SpeciesBook.kind(s.profile()) : rs != null && rs.representative() != null ? SpeciesBook.kind(rs.representative().profile()) : 0;
                        for (int cz = Math.max(0, d0); cz <= Math.min(height - 1, d1); cz++) {
                            for (int cx = Math.max(0, c0); cx <= Math.min(width - 1, c1); cx++) {
                                // the share of the region this cell covers
                                double ox = Math.min(rx0 + RegionModel.SIZE, x0 + (cx + 1.0) * cell) - Math.max(rx0, x0 + (double) cx * cell);
                                double oz = Math.min(rz0 + RegionModel.SIZE, z0 + (cz + 1.0) * cell) - Math.max(rz0, z0 + (double) cz * cell);
                                if (ox <= 0 || oz <= 0) continue;
                                float share = (float) (e.getValue() * ox * oz / (RegionModel.SIZE * (double) RegionModel.SIZE));
                                add(bySpecies, byKind, cz * width + cx, species, kind, share);
                            }
                        }
                    }
                }
            }
            for (int k = 0; k < n; k++) {
                Map<Integer, Float> sp = bySpecies.get(k);
                if (sp == null) continue;
                float total = 0, best = -1;
                int dominant = 0;
                for (var e : sp.entrySet()) {
                    total += e.getValue();
                    if (e.getValue() > best || e.getValue() == best && e.getKey() < dominant) {
                        best = e.getValue();
                        dominant = e.getKey();
                    }
                }
                int kind = 0;
                for (int j = 1; j < byKind[k].length; j++) if (byKind[k][j] > byKind[k][kind]) kind = j;
                cells.add(new Cell(k, total, dominant, kind, Math.min(255, sp.size())));
                legendCounts.merge(dominant, total, Float::sum);
            }
        }
        List<Map.Entry<Integer, Float>> top = new ArrayList<>(legendCounts.entrySet());
        top.sort((a, b) -> b.getValue().equals(a.getValue()) ? Integer.compare(a.getKey(), b.getKey()) : Float.compare(b.getValue(), a.getValue()));
        List<LegendEntry> legend = new ArrayList<>();
        for (int k = 0; k < Math.min(LEGEND, top.size()); k++) {
            int id = top.get(k).getKey();
            SpeciesBook.Species s = book.get(id);
            legend.add(new LegendEntry(id, s == null ? "unclassified" : s.name(), s == null ? 0 : SpeciesBook.kind(s.profile()), top.get(k).getValue()));
        }
        return new Coverage(x0, z0, cell, width, height, cells, legend, stations == null ? List.of() : stations);
    }

    private static void add(List<Map<Integer, Float>> bySpecies, float[][] byKind, int k, int species, int kind, float count) {
        Map<Integer, Float> sp = bySpecies.get(k);
        if (sp == null) {
            bySpecies.set(k, sp = new HashMap<>(4));
            byKind[k] = new float[Census.KINDS.length];
        }
        sp.merge(species, count, Float::sum);
        byKind[k][kind] += count;
    }

    /** The cell at a block position, or null. */
    public Cell at(double x, double z) {
        int cx = (int) Math.floor((x - x0) / cell), cz = (int) Math.floor((z - z0) / cell);
        if (cx < 0 || cz < 0 || cx >= width || cz >= height) return null;
        if (lookup == null) {
            lookup = new int[width * height];
            java.util.Arrays.fill(lookup, -1);
            for (int j = 0; j < cells.size(); j++) if (cells.get(j).index < lookup.length) lookup[cells.get(j).index] = j;
        }
        int j = lookup[cz * width + cx];
        return j < 0 ? null : cells.get(j);
    }

    public float maxCount() {
        float max = 0;
        for (Cell c : cells) max = Math.max(max, c.count);
        return max;
    }

    // ---------------------------------------------------------------- encoding

    public byte[] encode() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(64 + cells.size() * 12);
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(x0);
            out.writeInt(z0);
            out.writeInt(cell);
            out.writeShort(width);
            out.writeShort(height);
            out.writeInt(cells.size());
            for (Cell c : cells) {
                out.writeShort(c.index);
                out.writeFloat(c.count);
                out.writeInt(c.species);
                out.writeByte(c.kind);
                out.writeByte(c.richness);
            }
            out.writeByte(legend.size());
            for (LegendEntry e : legend) {
                out.writeInt(e.species);
                out.writeUTF(e.name);
                out.writeByte(e.kind);
                out.writeFloat(e.count);
            }
            out.writeShort(stations.size());
            for (Station s : stations) {
                out.writeInt(s.x);
                out.writeInt(s.y);
                out.writeInt(s.z);
                out.writeShort(s.radius);
                out.writeBoolean(s.active);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Reads {@link #encode}; null if malformed. */
    public static Coverage decode(byte[] data) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            int x0 = in.readInt(), z0 = in.readInt(), cell = in.readInt(), width = in.readShort(), height = in.readShort();
            int n = in.readInt();
            if (n < 0 || n > MAX_CELLS * MAX_CELLS || width < 0 || height < 0 || width > MAX_CELLS || height > MAX_CELLS) return null;
            List<Cell> cells = new ArrayList<>(n);
            for (int k = 0; k < n; k++) {
                int index = in.readShort() & 0xFFFF;
                float count = in.readFloat();
                int species = in.readInt();
                int kind = in.readByte();
                int richness = in.readByte() & 255;
                cells.add(new Cell(index, count, species, Math.clamp(kind, 0, Census.KINDS.length - 1), richness));
            }
            int l = in.readByte() & 255;
            List<LegendEntry> legend = new ArrayList<>(l);
            for (int k = 0; k < l; k++) legend.add(new LegendEntry(in.readInt(), in.readUTF(), Math.clamp(in.readByte(), 0, Census.KINDS.length - 1), in.readFloat()));
            int s = in.readShort() & 0xFFFF;
            List<Station> stations = new ArrayList<>(s);
            for (int k = 0; k < s; k++) stations.add(new Station(in.readInt(), in.readInt(), in.readInt(), in.readShort(), in.readBoolean()));
            return new Coverage(x0, z0, Math.max(1, cell), width, height, cells, legend, stations);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
