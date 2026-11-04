# Engine and planet-scale checks

The subsequent cube-residency, streaming and height-format work is documented in
[cube-height-checks.md](cube-height-checks.md). The measurements below describe the earlier implementation.

This pass began on 2026-10-27 and continued on 2026-10-28. Artifacts are under
`build/reports/engine-2026-10-27/`. The working tree already contained terrain work; no existing worlds were upgraded
or converted during development. Client runs used an isolated fixture world under that report directory.

## Implemented behavior

- World Size now has one numeric circumference input and default/Earth shortcuts. New selections are complete 2:1
  equirectangular planets. Both map halves align to chunk edges, so accepted circumferences are multiples of 32 from
  4,096 through 40,000,000 blocks. Existing projection/aspect save fields remain readable. Large sizes retain the
  experimental warning; accepting a number does not certify a planet of that size.
- New Terran worlds save generator revision 1. Missing revisions decode as 0, preserving the previous mountain
  widths. Explicit circumference changes select the current generator. This revision boundary covers this scaling
  change, not all historical generators. Server terrain-parameter payloads carry the revision; the optional network
  registration version is now 2, so multiplayer should use matching builds.
- Continental/province geometry still follows planet extent. Mountain ridge wavelengths grow with the square root
  of the circumference ratio, massifs with its 0.6 power, both clamped to their previous minimum. At Earth circumference
  the 340/1,100-block input wavelengths become about 11.9/78.2 km. These are procedural wavelengths, not measured
  summit spacing or a geological calibration. Height remains −1024..2031, rock thickness settings remain unchanged,
  and seven-block surface detail remains local. Default-circumference mountain relief is unchanged.
- The client section ring visits only entering slabs during movement. Server vertical simulation defaults to 16
  sections above/below nearby non-spectator players. It filters entity/random/block-entity work and retries scheduled
  block/fluid callbacks after 20 ticks outside the window. Players and their vehicles are exempt, no-player fixtures
  retain their behavior, and forced tickets conservatively preserve existing ticking. Setting the distance to 0
  restores whole-column simulation. These filters do not unload server cubes.
- Generator initialization is shared across parallel first requests. Spawn search has a bounded coarse-to-local
  probe count, rather than sweeping Earth-sized oceans every 256 blocks. A failed search reports that it is using
  Minecraft's fallback; this is not a guarantee of a suitable spawn for every seed.
- The inert-chunk random-tick cache now performs its initial scan. Subtracting its `Long.MIN_VALUE` sentinel previously
  overflowed, leaving the default "anything may tick" answer in place indefinitely. The server fixture checks the
  initial inert answer and subsequent refresh after adding a randomly ticking block.
- Noise reuses shared lattice-corner hash terms, reducing the hash mixing work from 32 to 22 mixes per 3D sample.
  The public hash function, gradient selection and floating-point operation order remain unchanged.
- LoD bounds queued jobs, completed arrays, remembered arrays/count, tile metadata (32,768 entries) and actual reserved
  vertex heaps. Defaults are 128 jobs, 64 MiB completed meshes, 128 MiB remembered arrays and 256 MiB vertex heaps.
  One upload retry and active builders are additional CPU working memory; palette, mask, index and instance buffers
  and renderer-managed transfers are separate GPU resources. F3 reports both live vertex bytes and reserved heaps.
  The 16 MiB TLSF arenas release empty heaps and enforce the reserved-byte budget before allocating another heap.
- Coarse coverage is requested before refinements. Coverage may replace a queued refinement. Coarse invalidation
  follows the chunks actually sampled, including border dependencies. Builders check cancellation between rows;
  shutdown rejects late publications, clears retained state and stops the pool. Worker-count changes keep one queue.
  Chunk observations use access-order byte/count eviction instead of sorting the entire cache.
- The mask distinguishes individual vertical sections. Translucent water uses a clean handover while opaque terrain
  retains dithering. Individual sample coordinates wrap even when circumference is not a multiple of a large tile.
  The client reload fixture also exposed and fixed entity-load checks at a planet seam: login previously waited
  forever for unwrapped entity-storage keys that could never become loaded.
- Terran loading text now has 32 rotating messages, up from 14.

## Experimental cube disk backend

`experimentalCubicDiskStorage` defaults to false. When enabled for a Terran dimension, section NBT (block states,
biomes and section light) is compressed into append-only 3D region records. A region spans 16 cubes on each axis.
Vanilla region files retain column metadata and immutable references to these records. The bridge resolves references
before Minecraft data fixing and reconstructs full columns for vanilla loading and networking.

Each record stores coordinates, length and CRC32C. A changed cube gets a new record; its old record remains usable by
the previous saved manifest. Records are forced before their new manifest is returned for saving. A 32 MiB / 8,192-cube
cache reuses unchanged compressed records, and at most 16 region handles remain open per store. Failed, truncated or
corrupt reads throw errors rather than silently replacing terrain with air. The NBT read allocation quota is 1 MiB
per cube, in addition to the compressed-record size limit.

Vanilla columns can coexist with cubic manifests. Disabling the option writes subsequently saved columns back to
vanilla format; untouched cubic manifests still need the mod and their cube files. This is not an immediate uninstall
or full export operation. Obsolete records accumulate until compaction/export is implemented. It is an experimental
disk bridge, with no claim that it makes ordinary saves faster.

**Native cubic chunks remain unfinished:** server generation/loading/tickets, column-level metadata/entities and
chunk networking still operate on whole columns. Independent cube subscriptions, lifecycle/eviction, per-cube network
updates, full migration/compaction and lighting across unloaded/unbounded vertical space remain implementation work.
The existing finite dimension height was deliberately preserved.

## Evidence

- `build/engine-validation-final.log`: full build, **88 unit tests with zero failures/errors**, and **eight required
  server GameTests passed**. Unit fixtures cover slab differences/teleports, cube versions/reopen/corruption/truncation,
  bounded handles, queue/cache limits, section masks, wrapped sampling, cancellation, spawn probe bounds, mountain
  scales and bit-preserving noise. Server fixtures cover real NBT section contents and legacy/current generator codecs.
- `engine-performance.json`: seven alternating CPU trials, 100 moves per trial. The previous full-volume traversal
  visited 283,075 cells per move versus 4,355 entering cells. Median elapsed time was 27.567 versus 3.344 ms per
  100 moves. This measures traversal in an offline harness, not Minecraft frame time or GPU work.
- `noise-baseline.json` / `noise-current.json`: nine alternating trials of 204,800 noise samples. After profiling
  identified gradient/hash evaluation as a hotspot, the frozen original path took 15.7679 ms median and the current
  path 13.6167 ms (about 13.6% less elapsed time). All 4,096 parity points matched bit-for-bit, as did the frozen
  10,000-point compatibility checksum. This microbenchmark does not establish an equivalent overall FPS improvement.
- `mountain-scales/index.html`: paired legacy/current neutral base-relief crops at 32,768, 131,072, 1,048,576 and
  40,000,000 circumference. Coordinates, crop and vertical scale match within each pair. They show input-scale changes
  before erosion, hydrology and materials; they are not screenshots of generated blocks.
- `earth/metrics.json`: actual shared `sampleColumn` hydrology/height previews at Earth circumference, with 2,048
  overview samples and two 96×96 local crops. Routing retained 32,768 cells, startup took 14.930 s in this run, and
  the sampled east/west seam had zero height/water mismatch. No complete Earth-sized world was generated.
- `water-regression/metrics.json`: the default-size seed-42 check repeated 109,512 exact neighbouring columns, with
  zero dry exposed water faces and the same 1,313 total water/air faces and five river-grade flags as before. Ordinary
  river steps are counted separately; this check does not certify every water body or larger circumference.
- Client logs, screenshots and the JFR recording are retained with the isolated fixture. The first successful client
  creation saved cube records. A reload attempt stalled at the seam; `reload-threads.txt` identified the entity-load
  wait and the following run reopened successfully after the canonical-key fix. The final run acknowledged arrival
  in all four scenes, including across the seam, then saved and exited normally. Its queue drained to zero with
  517/517 tiles built; reserved vertex heaps stayed at 32–48 MiB under the fixture's 64 MiB cap. Remembered arrays
  reached 2.2 MiB across 580 chunks under a 32 MiB / 1,000-chunk cap. Earlier pools reserved 160 MiB even with little
  live geometry. This is a bounded resource/lifecycle check, not a matched-scene FPS benchmark. See `client-smoke.txt`.

## Remaining validation and implementation

First-load and fast-travel generation still produce server stalls. JFR's broad sample identified noise/gradient
evaluation as the largest CPU consumer and cache lookups as the next significant one; the noise optimization addresses
part of that work. This is not a claim that cold generation, render distance 32 or sustained FPS are now qualified.

Client screenshots still expose some LoD joins/holes while terrain is being refined. The four-frame mask refresh,
conservative pruning and exact/coarse transitions need further visual work. Water handover needs more coast/lake and
underwater scenes. Geomorphing, unseen procedural vegetation, remembered terrain on disk, server LoD streaming,
GPU-driven culling and Vulkan/shader-pack compatibility remain unfinished.

Vertical simulation needs dedicated multiplayer/vehicle/machine/forced-ticket tests. Scheduled callbacks resume
through a 20-tick retry with their original priority/sub-order; the scheduler fixture checks deferral and exact-once resume.
The smoke harness is spectator-based; it cannot qualify survival machinery or all simulation filters.

Mountain breadth is a first scale correction. Explicit branching mountain spines, structural ridge families, coherent
headwater catchments and quantitative comparisons with real ranges remain in the terrain realism roadmap. Huge-world
drainage, numeric precision and broad play/save compatibility still require progressive qualification.
