# Boulders, ore-bearing rocks, nodules and stromatolites (generator revision 7)

29 November 2026. Generator revision 7 (the deep preset revision 8; new worlds now use 11/12, which add [life](life.md) and [Earth-scale fixes](terrain-systems.md)): revision 5/6 (volcanism,
aquifers, hydrothermal features) plus what is below. Revisions 0–6 are unchanged; revisions 1 and 2 checksum
identically to the original commit (seed 19), and everything new is gated on `TectonicTerrain.hasSurfaceGeology()`.
Code: `tectonic/SurfaceGeology` (bodies and surface caps), the ancient platform in `Geology`.

## Large boulders
- **Glacial erratics**: on formerly glaciated ground (`glacialDebris > 0.5`), one or two rounded stones up to ~8 blocks
  across, of crystalline rock foreign to the ground (granite, gneiss, quartzite, diorite, gabbro), half sunk in.
- **Tors**: on granite at the surface and gentle ground, more often in drier climates: clusters of 3–8 rounded
  corestones that touch but stay separate, about half of them with one or two stones stacked on top, resting on a
  narrow contact; one in five stacked stones is larger than the one it sits on (a balancing rock). Matobo, the Devils
  Marbles, Dartmoor.
- Built of the rock's stone blocks, placed before soils.

## Ore-bearing rocks and their signs
| Rock | Where | Shape | Mining |
|---|---|---|---|
| Kimberlite | stable continental interiors (cratons), ~0.4 per 1,100-block cell | a carrot-shaped pipe 18–50 blocks across at the surface, leaning, wandering and pinching as it narrows to a root ~520 blocks down; capped by 3 blocks of soil | cobblestone; 2% chance of a diamond (not with silk touch) |
| Pegmatite | granite, gneiss, schist | vertical dikes 25–85 blocks long, 1–5 wide, 70 deep, cropping out as a line | cobblestone; 4% chance of an emerald |
| Skarn | carbonate beds touching granite, diorite or porphyry copper | the carbonate within 2–7 blocks of the contact, in patches | raw iron |
| Massive sulfide | volcanic sequences (basalt to rhyolite, amphibolite) | lenses 36–100 blocks long, 5–14 thick, along a layer contact 18–150 blocks down | raw copper |

- **Gossan** (rusty boxwork iron oxide) caps the ground over sulfide lenses within ~60 blocks of a dry surface and over
  porphyry copper outcrops, in patches.
- **Float rocks**: loose kimberlite rocks scattered over pipes, loose pegmatite rocks along dikes.

## Polymetallic nodules
On the abyssal floor (over 120 blocks of water), away from volcanoes and ridges, in fields hundreds to thousands of
blocks wide: one nodule to each two-by-two patch of floor where the field is dense, so they lie almost evenly spaced.
Rock-model blocks (the loose-rock shapes) with a manganese-oxide texture, generated waterlogged.

## Stromatolites
- **Living** (`biogenic/stromatolite`), only where grazers can't live:
  - warm (above 21 °C at sea level), arid (climate humidity below 0.36), hypersaline coastal lagoons 1–5 blocks deep,
    in patches along such coasts (Shark Bay);
  - saline crater lakes (flooded calderas in country with humidity below 0.5; Alchichica, and the Ries crater's lake
    reefs).
  - Heads on a jittered grid: columns and clubs 2–4 blocks tall and domes up to 5 across, growing up to the water
    surface, some standing a block out of it.
- **Sub-fossil** (`biogenic/fossil_stromatolite`) heads on the dry shore terraces up to 5 blocks above a saline crater
  lake, left as the lake fell.
- **Ancient** (fossil) ones only inside old carbonate platforms: a dolomite unit of formation order
  `Geology.ANCIENT_ORDER` at the top of the old chemical package (banded iron and chert) and on some shields. Each bed
  holds one to three reef horizons that follow it through its folds, each a field of heads on a 9–12 block lattice. Each
  head's form comes from where it stands, changing in broad patches across the platform:
  - domes up to ~13 blocks across;
  - columns that widen upwards to a convex cap;
  - steep cones (Conophyton);
  - trunks that fork into two columns.

  Heads are fossil-stromatolite blocks in the dolomite, showing where the bed crops out or is cut.

## Finding and checking
- `/serilis find` and `Scenes find` know `erratic`, `tor`, `kimberlite_pipe`, `pegmatite`, `massive_sulfide`, `gossan`,
  `nodule_field`, `stromatolites` (lagoons and crater lakes) and `ancient_stromatolites`. Ground-dependent ones
  (nodules, stromatolites, ancient reefs) are found by sampling outwards, within 8,000 blocks (nodules 16,000).
- `tools/b3d.sh seed revision x z size yBottom yTop out.png [all|special] [yaw pitch]` (`Blocks3D`) draws the exact
  blocks of a small box in 3D; `special` shows only deposits, melt, mush and ore rocks under a translucent ground skin.
- `SurfaceGeologyTest`: only revisions 7/8 have this; every feature is findable on the test planet and whole chunks
  match single columns there; tors are granite stones above the ground; fossil stromatolites lie only in ancient
  dolomite; living ones grow no higher than a block above the water. The `rock_drops` GameTest covers the new rocks
  (gem drops allowed beside the cobblestone).
- Cost (`perfTest`, same run): chunk footprint median 21.7 ms against revision 1's 15.2 (revision 5 was about the same
  ratio); sparse surface profiles 1.9× revision 1 (revision 5: about 1.55×), mostly from tor and erratic sites.

## Not done
- Not seen in game: nodule and stromatolite textures and models, the look of tors and erratics in play.
- Erratics are rare near the origin of the test seeds (glaciated ground is far north and south).
- Placer gold, greisen tin and lateral alteration halos are not modelled; gossans don't yet colour the soil around them.
