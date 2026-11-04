# Terrain systems: first implementation pass

25 October 2026. This follows the mod/technique research proposal, in order: share erosion signals and profile;
route bounded regional tributaries; add host-checked karst graphs; introduce formation provenance and small terrain
recipes. The user's subsequent coastal photographs and diagrams add a rocky-coast prototype to this pass.

The later [water-boundary follow-up](water-boundary-checks.md) fixes exposed water edges discovered after this pass;
the reports below preserve their original snapshots and measurements.

World height (−1024 through 2031), vertical scale and the accepted temporary rock-thickness settings are unchanged.
Existing generated chunks are not rewritten. Newly generated terrain changes, so existing/new chunk joins in old
saves are not qualified by these checks.

## Implemented behavior

| Area | Implementation | Boundary |
|---|---|---|
| Shared erosion | `ErosionFilter.Sample` returns displacement, signed stripe position and an approximate gradient in one traversal. `TectonicTerrain` caches 16,384 four-block samples. Snow and sediment reuse the position mask with curvature. | Analytical stripes are not water routes. Distant coverage is not area averaged. |
| Tributaries | `RegionalDrainage` priority-floods 81 jittered samples to fixed trunk points/levels, accumulates rain and traces curved, connected branches. 256 cached catchments; 1024-block maximum trunk windows. | Limited to neighbourhoods of existing coarse reaches. No independent basin hierarchy, arbitrary tile reconciliation or calibrated stream-power simulation. |
| Karst | `KarstNetwork` tests up to 12 inlet/outlet pairs from 16 carbonate exposures per 512-block district. Accepted paths descend from an inlet shaft to an outlet-mouth candidate; small side joints share nodes. Rare widened sections require sustained recharge and thick hosts. 128 cached graphs. | Qualitative recharge and development, not measured occurrence or groundwater flow. Existing noise fissures/large candidates are still separate and need integration. |
| Column contracts | Selected graph openings bypass caps. Top-solid/non-air queries scan through openings; section shortcuts remain conservative. Coastal openings contain sea water below the static sea surface. | Actual play, player clearance and distant joins remain unqualified. |
| Formation provenance | One packed long per strata interval records a stable seeded ID, origin and relative event order. Alteration preserves it; intrusive/mineralizing bodies replace it. Equal-rock formations can remain distinct while uniform-rock queries still work. | IDs are procedural labels and orders are relative generation events, not geological ages or a complete deformation history. |
| Probe | Formation cross-section appended to the geology probe's mode list; block info reports generated formation ID, origin and relative order. | Build checked; client interaction and save/reload behavior need play validation. |
| Terrain recipes | Province geology selects mixed, clastic-basin, bedded-upland and worn-shield hill wavelength/amplitude recipes, blended across provinces. Active mountain belts retain their relief. | This first pass does not supply complete cuesta, tower-karst, dune or real-place landscape systems. |
| Rocky coasts | A bounded 32-block context lattice estimates shore distance/normal and retains actual rock/provenance. Physical-width cliff toes/benches, near-water notches and formation-grain sea caves complement existing shores. | No wave/tide/transport simulation, explicit arches, stack/stump sequence, or distant void geometry. Soft-cliff landsliding is not modeled. |

## Inspiration and attribution

These are independent implementations of the proposed adaptations, not imported mod code or assets.

- [Runevision's analytical erosion](https://blog.runevision.com/2026/03/fast-and-gorgeous-erosion-filter.html): reusable
  shape signals beside displacement. Retain connected river graphs separately from visual erosion stripes.
- [TerraForged](https://github.com/TerraForged/terraforged.github.io/blob/master/index.html) and
  [Cordonnier et al.'s drainage/erosion work](https://onlinelibrary.wiley.com/doi/full/10.1111/cgf.12820): coordination
  of drainage, shape and decoration. The local rooted flood here is not their global erosion simulation.
- [Geologically coherent cave networks](https://aparis69.github.io/public_html/projects/paris2021_Karsts.html):
  constrain conduit structure by geological hosts and endpoints. The current short candidate paths are much simpler
  than anisotropic network synthesis.
- [TerraFirmaCraft geology](https://terrafirmacraft.github.io/Documentation/1.21.x/worldgen/world-preset/) and
  [host-dependent veins](https://terrafirmacraft.github.io/Documentation/1.21.x/worldgen/features/veins/): explicit
  geological rules. Formation identity/provenance is our adaptation; realistic deposit grades remain future work.
- [Tectonic](https://modrinth.com/datapack/tectonic), [Terralith](https://www.stardustlabs.net/terralith) and
  [Terra samplers](https://terra.polydev.org/config/documentation/objects/NoiseSampler.html): landform variety and
  composable profiles. The present recipes are a small foundation, not a general scripting engine or density rewrite.

## Coastal references supplied by the user

Local reference copies are `references/coasts/01-user-coast.png` through `10-user-coast.png`, in attachment order.
They are reference images, not game assets. Their original photographers, exact locations and reuse licences are
not established; do not redistribute them as mod assets or infer rock type solely from colour.

| Images | Useful target | Current implementation versus missing work |
|---|---|---|
| 01 | Fractured pale rock foreshore, pools and exposed bedding/joints | Bare benches and sea openings are a first approximation. Actual joint surfaces, rock pools and marble-specific weathering remain. The photograph alone does not establish its rock type. |
| 02, 06, 07 | Headlands, pocket beaches, coves and varied cliff-foot debris | Existing coast relief plus new cliff/bench profiles and sea caves. Fetch-controlled beach supply, rias and coherent headland/bay development remain. |
| 03, 04, 05 | Normandy-style chalk cliffs, cliff-top plateaus, coves, arches and a detached needle | Chalk stays chalk. Notches/benches/caves exist; flint horizons and derived shingle, dry valleys/valleuses, arches and isolated stacks remain implementation work. |
| 08, 10 | Wave undercutting, retreating walls and shore platforms | Static cliff/bench/notch geometry. No time-stepped retreat, dynamic collapse or tidal exposure. |
| 09 | Cave → arch → stack → stump teaching sequence | Sea-cave prototype only. Through-headland arch geometry, collapse/isolation and stumps remain explicit extensions. |

The chalk distinction is supported by [BRGM's account of differing Channel cliff rocks and resistance](https://www.brgm.fr/fr/actualite/video/littoral-surveiller-erosion-gerer-trait-cote).
[CNES's Étretat study](https://cnes.fr/geoimage/etretat-un-site-remarquable-niche-creux-falaises-de-cote-dalbatre)
also relates the plateau, dry valley, chalk formations and differential erosion. The
[Geological Society's coastal erosion overview](https://www.geolsoc.org.uk/ks3/gsl/education/resources/rockcycle/page3584.html)
links shore platforms, shingle and sediment transport. These support process choices, not claims of reproducing
Cornwall, Brittany or Normandy quantitatively. The Channel's outline alone does not explain all their coast forms.

## Validation and budgets

The local report is `build/reports/terrain-systems-2026-10-25/index.html`, with metrics, images, source hashes,
commands and per-run process-tree memory logs. `tools/RunTerrain.ps1` runs jobs sequentially with two active Java
processors, 2 GiB preview heaps, 1 GiB Gradle/child JVM defaults and a 3840 MiB process-tree stop threshold at 500 ms.
It stops children if monitoring fails. The guard measures this run's process tree, not total desktop RAM.

The full build and all 66 unit tests pass, including formation-preserving alteration/splicing, same-rock uniform
classification, finite intrusion provenance, downhill rooted tributaries, erosion-signal bounds and continuous
coastal profile weights/support. All six server GameTests pass. The measured maximum across this pass is
1522.4 MiB (1.49 GiB) process-tree private memory; final scout previews stayed below 400 MiB. These are sampled
process peaks with a guard, not a formal hard allocation bound.

The fixed 16-footprint patch near (−15502, 5361), seed 42, measured roughly 14.0 ms cold median before this pass,
9.9 ms after the shared cache alone, and 13.0 ms after adding the systems. Routing startup was about 1.44 versus
2.14 seconds before/after. These small sequential measurements include new work; they are not controlled benchmarks
or game frame times. The microsecond second pass reuses complete footprint objects and is only a cache lookup.

The bounded final scout found three actual karst systems in 87 stratified districts: 887 sampled trunk centres
contained no solid blocks, and six-neighbour flood checks reached each selected outlet through generated non-solid
voxels. One of 154 side-fissure centres was solid; narrow joints are not guaranteed traversable routes. This does
not prove player clearance, cave water behavior, global connectivity or a real-world occurrence distribution.
Eight sampled tributary catchments contained 92 branches; 36/92 sampled heads were wet after final terrain and
water containment. Branch existence is not a guarantee of perennial flow. A pinned andesite coast near (1216, −7145)
contains an actual notch. These are bounded positive examples, not global coverage claims.

The fixed snow patch at (−15502, 5361), seed 42, has 17.04% fine/coarse material disagreement, versus the earlier
19.26% at this location. Fine sampling retains snow at 1789/1917 steep concave samples and 238/964 steep convex
samples, compared with 1917/1917 and 206/964 before. Better agreement alone does not establish better snow morphology:
some concave cover was lost and some convex cover gained. Retain reference/in-game tuning. A separate maximum-slope
scout moved to another patch and measured 23.27%; it is not a matched before/after comparison.

The bounded coastal scout found an andesite notch but no qualifying chalk notch. The Normandy chalk/coastal-arch
references are therefore targets, not positively validated generated counterparts in this report.

## Pending validation

- More seeds, catchments, mouth junctions and coastal sections; warm chalk coasts versus cold volcanic/hard coasts.
- Cave headroom/crawling, entrances, host contacts and exposed water behavior in play. Wider trunks and sparse controls
  need their own fixed acceptance scenes.
- Fine/distant snow and material joins, cancellation, concurrent travel cost and probe interaction in the client.
- Reload/visit-order consistency, world wrapping and larger widths with the added systems.
- Shape comparisons against the supplied photos. The schematic scout colours are not an in-game visual comparison.

## Remaining implementation

Independent off-network basins; cross-tile drainage reconciliation; richer geological event/deposit models; caves
following complete formation/fault histories; integration of noise fissures and conduit graphs; groundwater/sumps;
full landform families; coastal arches, detached stacks/stumps and collapse; flint/shingle and coastal sediment
transport; waves/tides; area-averaged distant snow and a distant representation for cliff voids. These are missing
systems, not pending-validation labels.
