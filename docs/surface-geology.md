# Boulders, ore-bearing rocks, nodules and stromatolites (generator revision 7)

29 November 2026. Generator revision 7 (the deep preset revision 8; new worlds now use 13/14, which add [life](life.md), [Earth-scale fixes](terrain-systems.md) and varied coasts, rock forms and wind-shaped ground): revision 5/6 (volcanism,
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

From generator revisions 15 and 16, Early Ediacaran carbonate platforms include patches of **thrombolites**.
These closely spaced, clotted domes stay submerged and reach at most two blocks above the floor. They share
living reef habitat and chemistry with stromatolites. Hypersaline lagoons and crater lakes keep laminated heads.
Older generator revisions keep their previous placement.

- **Living** (`biogenic/stromatolite`), only where grazers can't live:
  - warm (above 21 °C at sea level), arid (climate humidity below 0.36), hypersaline coastal lagoons 1–5 blocks deep,
    in patches along such coasts (Shark Bay);
  - saline crater lakes (flooded calderas in country with humidity below 0.5; Alchichica, and the Ries crater's lake
    reefs).
  - Heads on a jittered grid: columns and clubs 2–4 blocks tall and domes up to 5 across, growing up to the water
    surface, some standing a block out of it.
- **By period** (revision 13+, `TectonicTerrain.REV_STROMATOLITE_RANGE`; 4 December 2026). Before it, the Early
  Ediacaran put heads on almost every warm shallow sea floor (about 30% of the shallow columns of the play-tested
  coast), the Tonian had only the Cenozoic's lagoons, and heads grew on floors under a single block of water: the swash
  of sand flats flush with the sea and one-block pits in them, so mat-topped heads stood on dry sand. Now
  (`SurfaceGeology.periodReefs`, `Period.stromatoliteReefs`), following the fossil record (stromatolite diversity
  peaked about 1.25 Ga and fell through the Neoproterozoic as grazers, burrowers and algae spread and carbonate
  chemistry changed; Awramik 1971, Walter and Heys 1985, Grotzinger 1990, Riding 2006):
  - hypersaline lagoons and saline crater lakes keep their reefs in every period (the lagoon's warmth is judged before
    the period's cooling, so a cooler period keeps the same arid coasts); in the Cenozoic only the more restricted half
    of those lagoons hold reefs (Hamelin Pool, not all of Shark Bay);
  - **Tonian** (widespread): warm (over 12 °C) carbonate platforms (a limestone or dolomite floor) mostly covered (80%
    of head sites taken), with patches on other shallow floors;
  - **Early Ediacaran** (patchy): patch reefs only on warm (over 15 °C) carbonate platforms, in patches of a few
    hundred blocks inside platform-scale (kilometres) areas, 60% of head sites, 5 blocks apart; thrombolites were
    rising (not modelled yet);
  - **Cenozoic** (relict): beyond the lagoons, only rare subtidal reefs on hot (over 24 °C) carbonate platforms (the
    Exuma Cays, Bahamas);
  - living heads only where the floor has at least 2 blocks of water over it, and a head stands a block out of the
    water (an intertidal head, wetted by every tide) only where the floor is 3 or more down. Minecraft has no tides,
    so a floor under one block of water is the swash at a flat's edge.

  Measured (`StromatoliteRangeTest`, test planet, 2,500 columns 2-5 blocks deep): living head columns are 6.0% of them
  in the Tonian, 2.5% in the Early Ediacaran and 0.12% in the Cenozoic. On the play-tested Earth-sized coast (seed
  -3229385190920398495 terrain, around -372007, 538447) 29.6% of the shallow columns had heads at revision 12 and
  1.9% at revision 14, none on dry ground or more than a block out of the water
  (`build/reports/strat-2026-12-04/user_area_before_after.png`: revision 12 Ediacaran, then revision 14 Ediacaran,
  Tonian, Cenozoic). `/serilis find stromatolites` reports "carbonate platform reef", "patch reef on a carbonate
  platform" or "subtidal reef (relict)" for these.
- **Sub-fossil** heads on the dry shore terraces up to 5 blocks above a saline crater lake, left as the lake fell.
  Since 4 December 2026 these are `biogenic/fossil_stromatolite_head` (`FossilStromatoliteBlock`): the living forms'
  shapes and joins (same block-state properties, models built from `StromatoliteForm`), lithified: pale, faintly
  laminated sides (the living side's laminae, recrystallised paler and lightly etched, with a few solution pits) and a
  weathered top with the laminae showing as concentric rings; no mat, no oxygen, no growth. The chunk generator writes
  the head wherever fossil-stromatolite material stands above the column's ground (any revision: the material is
  unchanged, so maps and checksums are too). Inside the rock (the ancient reef horizons below) the fossil reef stays
  the full block `biogenic/fossil_stromatolite`, as a cut face through a reef bed; its texture is now the same
  lithified laminae. `tools/strom_render.py` draws either (`STROM_BLOCK=fossil_stromatolite_head`):
  `build/reports/strat-2026-12-04/forms_living_vs_fossil.png`.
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
