# Cube residency and height checks — 2026-10-28

This pass addresses height/depth constraints in dependency order: decoded section residency and deferred generation,
disk reads/saves, vertical streaming and bounded light integration, coordinate formats, then a deeper finite preset.
The normal Terran preset retains Y −1024..2031. Native unbounded cubic chunks remain unfinished.

## Implemented behavior

### Deferred cube residency and generation

`experimentalCubeLoading` installs `CubeSection` for mixed generated sections and loaded mixed palettes. Each read
restores or generates real blocks synchronously; an absent decoded palette never acts as air on the server.
`residentCubeSections` limits the evictable decoded section set per generator (default 4096). The LRU freezes cold
palettes into compressed snapshots. Uniform sections already use small single-value palettes and stay inline.

The limit is a section count, not a total-RAM guarantee. Compressed snapshots, column/section headers, biome/light
data, generation caches and queued saves are additional memory. External code obtaining a mutable block palette
pins its cube; returning a stale palette after eviction would lose edits. Active acquire/release leases likewise
prevent eviction until released. Save copies retain immutable snapshots, independent of subsequent live edits.

Conservative per-cube palette summaries let lighting/source and random-tick queries rule out unsuitable blocks
without generating a whole section. They include intersecting geological intervals, caps and possible cave air/water.
They may overestimate content; they cannot omit a possible generated material.
Reloaded procedural cubes recover the same conservative palette from their saved generator contract, so vanilla
relighting can reject non-emissive cubes without decoding/generating every underground section.

### Deferred disk reads and saves

The experimental cube backend now reads three manifest versions:

- Version 1: the original immutable compressed section-record references; these take the full decode path.
- Version 2: biome/light metadata remains in column manifests; mixed block palettes can be read independently.
- Version 3: uniform and light-only sections are self-contained inline records. Untouched generated mixed sections
  may use procedural records instead of forcing generation during saving. Edited mixed sections use immutable
  checksummed `.scc` records. Unchanged persisted block palettes reuse their existing records without decoding;
  changed light metadata remains authoritative in the manifest.

Procedural records are tied to the terrain seed, generator revision, projection, dimensions and relief/erosion
settings. A mismatch fails explicitly. Existing generator revisions are therefore save-format contracts: future
algorithm changes require a new supported revision or explicit materialization/migration. This backend is opt-in
and requires the mod to read its manifests. Disabling it materializes subsequently saved columns to vanilla format;
complete offline export, obsolete-record compaction and crash/recovery qualification remain pending.

Deferred reads are admitted only for the exact current Minecraft data version. Older versions resolve their real
blocks before the vanilla data fixer runs. The store still checks coordinates, record lengths and checksums, and
forces changed record data before publishing references. Inline records avoid unnecessary region-file forces for
empty/uniform vertical bands.

### Per-player vertical block streaming

`experimentalCubeStreaming` additionally requires cube loading and a negotiated `cube_section` client payload.
The standard chunk batch sender first delivers a column header, preserving authoritative heightmaps and full
bounded-column light metadata. Cube messages independently carry signed int X/Y/Z, block/biome palettes and stored
light layers. Cube block data is capped at 256 KiB per message; stored sky/block light arrays are 2048 bytes each.

The server schedules nearby sections first, with at most one queued candidate per tracked column and bounded work
per tick (16 messages, a 256 KiB target plus the last message, and 128 queue examinations). Vertical receipt masks
are retained only inside the configured radius, including a movement margin. Defaults cover 34 sections above/below;
the client test deliberately uses radius 8 with render distance 6. Players outside build height receive the nearest
valid edge of the dimension. Horizontal world wrapping uses canonical server coordinates and nearest client copies.

Clients evict departed block palettes, remove their block entities and request rendering updates. Incomplete surface
scan intervals cannot be cached as empty LoD terrain. Receipt masks published to LoD workers are immutable. Column
drops, dimension changes and logout clear subscriptions. Disabling streaming schedules ordinary complete chunk
replacements; clients without the negotiated channel retain the original packet path.

Block entities are sent after their cube blocks. Normal block deltas, entity tracking, scheduled-tick metadata,
horizontal tickets and auxiliary lighting still use vanilla column systems. This is not a new native cubic protocol
for every world subsystem.

### Lighting and coordinate formats

Streaming retains the existing bounded skylight relationship above/below unloaded decoded palettes. An arriving
cube updates section status and stored light data; a missing light layer does not invent a sky source. The original
light engine and full-column metadata remain in use. Independent unbounded sky obstruction summaries, sparse
propagation boundaries and replacement packed light nodes remain future work.

Section NBT Y is now written as a signed int and accepts legacy numeric byte values. Cube payload coordinates are
separate signed ints. LoD vertices use a fourth int for signed quarter-block Y, with integer camera-relative vertical
subtraction before float conversion. Remembered terrain uses full int heights and explicit missing/deep sentinels.
The CPU renderer and GPU vertex declaration/shader agree on the 16-byte vertex layout (previously 12 bytes). Existing
byte budgets apply to the larger vertices; the same budget can retain fewer quads.

**Minecraft's packed block positions still have 12-bit Y.** Vanilla section-position keys, several other packets,
column arrays, lighting and world-height codecs still have finite limits. A generator constructor guard rejects
unsupported/alignment-breaking ranges instead of permitting silent coordinate aliasing. No unbounded-height claim
is made by the wider save/LoD formats.

### Deeper finite preset

`[SL] Terran - Deeper (experimental)` uses its own `serilis:terran_deep` dimension type and preset:
Y −2032..2031, height/logical height 4064, generator revision 2. Normal Terran settings and existing dimension-type
references are unchanged. Circumference customization preserves the selected generator revision and vertical bounds.
The existing warning about untested large circumferences remains.

Revision 2 preserves revision 1 surface relief and adds deeper folded lower-basement contacts and mafic/granitoid
bodies. These are bounded generation rules for the current playable depth, not a whole-crust thermodynamic model.
Existing revisions retain their previous geological sequences. Cave eligibility remains tied to soluble hosts and
its existing depth processes; the extra space is not filled with arbitrary deep caverns.

## Verification and reproduction

Final acceptance: the ordinary build passed; **93 unit tests and 13 required server GameTests passed**. The fresh,
version-3 reload and older-save reload fixtures completed **18 checkpoints**, comparing **3888 block samples and
3888 skylight samples with zero mismatches**. Both reload fixtures retained the deep gold-block edit. Every recorded
evictable decoded set stayed at or below 64 sections. This is not a total-process RAM measurement.

The unit suite covers subscription ordering/retention, extreme player heights, LoD heights beyond the former signed
16-bit range, conservative source palettes and unchanged revision-1/revision-2 surface relief. Server GameTests cover
eviction/restoration, fluids, immutable snapshots, mutable-palette pinning, legacy section Y, wide section coordinates,
packet coordinates, old/new manifests, changed light metadata, persisted edits, procedural records and generator
mismatch rejection.

The isolated client fixture travels through six checkpoints: surface, Y −1500, Y 1800, Y −2025, east seam, crossed
seam. Each compares 216 client/server block and skylight samples in the current cube, using a deliberately small
64-section decoded limit. A gold block at (1280, −1502, 1264) is saved and checked after reopening the same world.
These are fixed bounded samples, not exhaustive terrain, multiplayer, collision or lighting validation.
The final older-save check snapshots client blocks/light on the client thread and waits for actual chunk residency;
the earlier live-cache comparison could race seam cache replacement. Wind is disabled in that fixed-position fixture.

Artifacts: `build/reports/cube-height-2026-10-28/`, including `fresh.txt`, `reload-v3.txt`, and `reload.txt` (older-save
reload) results and paired screenshots. The report assembler checks every final checkpoint before producing metrics.
Earlier exploratory `cube-smoke.txt` entries include a corrected shutdown race; the initial automatic-warning and
live-cache comparison attempts also failed and were corrected. Use the separate final logs for acceptance:
`build/cube-height-current-fresh.log`, `build/cube-height-palette-reload.log`, `build/cube-height-legacy-reload.log`,
and `build/cube-height-build.log`. The one-time warning check is retained separately in `fixture-warning-source.log.gz`.

Configuration lives in `config/serilis-synced.toml` (server-owned). On isolated experimental saves the tested options are:

```toml
experimentalCubeLoading = true
experimentalCubicDiskStorage = true
experimentalCubeStreaming = true
residentCubeSections = 4096
cubeStreamRadius = 34
```

The test overrides the last two values to 64 and 8. Keep the streaming radius at least as large as the desired vertical
view window plus a movement margin. All three experimental flags default to false; select the deeper preset separately.

PowerShell, using the cached Java 25 toolchain:

```powershell
$env:JAVA_HOME='C:\Users\user\.gradle\jdks\eclipse_adoptium-25-amd64-windows.2'
.\gradlew.bat test runGameTestServer --offline --max-workers=1 --no-parallel --no-daemon
.\gradlew.bat -I tools/cube-height-smoke.gradle runClient --offline --max-workers=1 --no-parallel --no-daemon
.\gradlew.bat -I tools/cube-height-smoke.gradle runClient -PcubeSmokeWorld=<name-from-fresh.txt> --offline --max-workers=1 --no-parallel --no-daemon
```

The client init script uses only the report-directory fixture saves/configs, a 3 GiB heap and explicit test flags.
`FixtureWorldWarnings` acknowledges only the experimental-world warning in named opt-in preview fixtures, including
the earlier engine smoke tooling. It does not acknowledge ordinary saves, backup/version migrations, datapack errors
or unrelated dialogs. Ordinary builds exclude `tools/client`.

## Still pending

- Native 3D tickets and cube status/readiness, replacing dense full-height section/header arrays and complete biome
  initialization where applicable. Current residency/streaming remains inside the bounded compatibility interface.
- Independent entity and scheduled-tick persistence, collision-safe client readiness, block-entity and multiplayer
  qualification, forced chunks, high-speed vehicles and shutdown/config-transition stress.
- Unbounded lighting and migration of packed block/section positions and remaining packet/physics assumptions.
- Full export/compaction, old-Minecraft data-fix qualification, power-loss/crash recovery, and future generator-revision
  migration/materialization before changing procedural terrain algorithms.
- Total process-memory and frame/server latency qualification. A decoded-cube limit is not a total-memory limit;
  forced-small-cache runs can thrash, and cold travel/save stalls remain a separate performance concern.
