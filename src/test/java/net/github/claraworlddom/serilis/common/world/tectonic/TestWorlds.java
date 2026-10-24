package net.github.claraworlddom.serilis.common.world.tectonic;

/** Shared test worlds (building one routes its rivers, so each is built once per test run). */
final class TestWorlds {
    static final int SEA_LEVEL = 63;
    /** The default terran world: a 32768-block equirectangular planet, vertical scale 4, seed 777's terrain seed. */
    static final WorldShape PLANET = new WorldShape(WorldShape.Projection.EQUIRECTANGULAR, 32768, 2.0);
    static final long SEED = 6349830439679693665L;

    private static TerrainSections planet;

    private TestWorlds() {
    }

    static synchronized TerrainSections planet() {
        if (planet == null) planet = create(SEED);
        return planet;
    }

    static TerrainSections create(long seed) {
        TectonicTerrain terrain = new TectonicTerrain(seed, SEA_LEVEL, PLANET, 4.0, 1);
        return new TerrainSections(terrain, new ClimateModel(terrain, SEA_LEVEL), SEA_LEVEL);
    }
}
