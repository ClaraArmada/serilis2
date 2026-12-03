# The sky

On planets with Serilis terrain the sun, moon and stars are real (config `skyRealistic`, on by default; vanilla's sky
elsewhere). Pure model: `common/sky/Sky` and `StarCatalog`, unit-tested (`SkyTest`). Drawing: `client/sky/`
(`ClientSky`, `CelestialRenderer`, shaders `serilis:core/sky_*`), hooked into vanilla's sky pass by `SkyRendererMixin`.

## Time and place
- The game's day (24000 ticks) is a mean solar day. The server's clock is longitude 0's: noon there falls at tick 6000,
  as in vanilla. Every other place has its own local time: a quarter of the way round the planet it is six hours
  later or earlier.
- Latitude and longitude come from the world's shape (the map's projection and circumference); on an unbounded flat
  map longitude repeats with the climate bands.
- Day 0 is the northern spring equinox; the year has `skyYearDays` days (Earth's 365.2422 by default: a year of game
  days lasts about five real days) and the axis is tilted `skyAxialTilt` degrees (23.44). Seasons, the length of the
  day by latitude, polar day and night and the equation of time follow.

## The sun and the moon
- **The sun**: the planet's orbit, eccentricity 0.0167 with Earth's perihelion, solved with Kepler's equation.
- **The moon**: a mean orbit (sidereal and anomalistic months, 5.145° inclination, nodes regressing every 18.6 years,
  perigee advancing every 8.85) with the largest perturbations (equation of centre, evection, variation), seen from
  the observer's place on the surface (parallax, about a degree). Where its orbit starts, its nodes and perigee come
  from the world's sky seed, so each world's eclipses fall on their own dates.
- **Phases** follow from where the moon stands against the sun: the shader lights a sphere from the sun's real
  direction, so the terminator is where it should be, and the moon's face keeps its celestial north up (it turns with
  latitude and through the night). Earthshine lights its dark side faintly.
- **Each world's moon is its own**, drawn from the sky seed: highlands and darker maria (mostly on the side facing the
  planet, as on ours), craters at three sizes with dark floors and bright rims, one young crater's rays.
- **Scale**: distances and diameters scale with the planet (its radius in blocks, a block a metre). On an Earth-sized
  planet they are the real ones; on a smaller planet everything shrinks together, so the sun and moon look as large
  as from Earth (about half a degree). `skyBodyScale` draws both larger (eclipses follow what is drawn).
- **Eclipses**:
  - **Solar**: the moon's disc over the sun's, from where you stand. They are rare: a few times a year somewhere on
    the planet, far less often at any one place. The sky darkens with the share of the sun covered, towards twilight
    at totality.
  - **Lunar**: when the moon passes through the planet's shadow. The umbra and penumbra are worked out at its distance
    (with the usual 2% for the atmosphere); in the umbra the moon turns a dim copper red, and the whole night side
    sees it.
- **Deep time** (`skyEpochYears` years ago): the moon was nearer (its orbit recedes about 3.8 cm a year; its month
  follows by Kepler's third law, so 560 million years ago it looked about 6% larger, with a shorter month), and the
  equinoxes precess every 25,772 years (Polaris is not always the pole star).

## Stars and the galaxy
- **Stars**: the brightest real ones, about 140, typed in from standard values (positions good to a fraction of a
  degree; an approximation, not an astrometric catalogue) so the familiar patterns are there (Orion, the Plough,
  Cassiopeia, the Southern Cross, Scorpius, the Summer Triangle, the Pleiades...). Then about 6,000 fainter ones down
  to magnitude 6.5, generated from the sky seed: counts rising with magnitude as on Earth's sky, crowding towards the
  galactic plane (the fainter, the more), colours from the spread of real stars'. Each star's colour comes from its
  B-V index (its temperature, then a black body), softened as the eye sees them. They are drawn as points one to
  four pixels across, brightness by magnitude; faint ones fade first at dusk and in moonlight; near the horizon they
  dim, redden and twinkle.
- **The Milky Way**: a glow along the galactic plane, brightest and widest towards the centre in Sagittarius, mottled
  by star clouds, cut by the Great Rift's dust and the Coalsack. It needs a truly dark sky: it fades before the stars
  at dusk, and in moonlight.
- **Beyond it**: the Magellanic Clouds, Andromeda; and the brightest nebulae (Orion, Carina, the Lagoon, the
  Pleiades' haze), faint and nearly colourless as the eye sees them.
- **Deep time**: stars move, and over a few hundred thousand years the constellations dissolve. Beyond 200,000 years
  the real stars are replaced by generated bright ones and the (short-lived) nebulae are left out; the galaxy stays.

## Light and gameplay
- On the client, vanilla's sky colour, light, star visibility and sunrise and sunset glow follow the real sun where the
  camera is: the client's day clock is read as the time at which vanilla's sun would stand as high as the real one
  (vanilla's sun-angle curve inverted exactly), so the sky is dark under polar night and bright at the midnight sun,
  and an eclipse darkens it. The sunrise and sunset glow is turned to the sun's real direction. (`skyLocalTime`, on.)
- The server keeps the shared clock: mob spawning, sleeping, crops and anything else that reads the time of day follow
  longitude 0's time. Local time for gameplay is on the roadmap.

## Cost and checks
- Per frame: the sky worked out once (a few hundred floating-point operations), one uniform upload, four draws (the
  galaxy dome, about 6,000 star points in one instanced draw, the sun, the moon). The stars are uploaded once per
  world.
- `SkyTest`: the sun's altitude by latitude, season and longitude (polar day and night, rising in the east), vanilla's
  clock inverted exactly, the synodic month, real angular sizes on any planet, the moon in deep time, eclipse rates
  over twenty years, the star counts and their crowding towards the galactic plane.
- `tools/sky-smoke.gradle` (`./gradlew -I tools/sky-smoke.gradle runClient`): a client run that finds scenes with the
  model itself (noon, a night with the galactic centre up, the moon, a sunset, a solar and a lunar eclipse) and
  screenshots each into `build/reports/sky-<date>/screenshots`. `-Dserilis.skyDebug` draws the sky's pieces in flat
  colours.
- The F3 screen shows the camera's latitude and longitude, local solar time, the sun's and moon's altitudes, the moon's
  phase and any eclipse.

## Not done / next
- Atmospheric scattering of our own (the sky's colour is vanilla's, driven by the real sun's height), and the
  sky colour of an eclipse's totality (the corona, the horizon glow).
- Other planets of the system, planets' and stars' proper motions between epochs, meteors, aurorae.
- Local time for gameplay on the server (mob spawning, sleeping) and per-player sky light.
- Weather that hides the sky (clouds) is vanilla's; rain dims the bodies and stars.
