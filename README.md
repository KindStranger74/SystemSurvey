# System Survey

**Chart whole star systems with your Active Sensor Burst.** Sweep a system, learn what it really holds, earn
experience, and come away with System Survey Data to sell. Once a system is charted, your Neutrino Detector stops
lying to you and starts telling you what each reading is.

For Starsector 0.98a. Requires [PatchLib](https://github.com/Lukas22041/PatchLib).

---

## Sweep the system

Fire **Active Sensor Burst** (the ability on key 3) anywhere in a star system. Every planet, star, jump point,
station and derelict within range of the burst is scanned, and the survey bar at the top of the screen fills. Objects
you haven't found yet still count, but stay hidden: the scan only tells you something is out there.

![A sensor burst scans four new objects, one of them still unidentified, and the survey bar reaches 70%](docs/images/scan-progress.png)

## Find out what's out there

When the bar fills, the survey is complete. The bar turns green and shows what kind of system this is: Remnant
stronghold or outpost, Domain-era mothership, cryosleeper, derelict survey ship, survey probes, major or minor ruins,
a coronal hypershunt, or just empty space. You also earn experience for every object in the system.

![The survey completes: "Minor ruins", 7,500 experience and Class IV System Survey Data](docs/images/survey-complete.png)

## A log entry for every system

Each survey adds an entry to your Intel screen, filed under **System surveys**. It shows the system's profile, the
survey data you earned and why, and everything worth coming back for: derelict ships, caches, unexplored ruins and
planets you haven't surveyed yet.

![The survey intel entry for Beta Avris: Minor ruins, Class IV survey data for Beta Avris II-B, and the remaining finds](docs/images/survey-intel.png)

## Sell what you chart

Every system you chart outside the core worlds gives you one unit of **System Survey Data**, Class I to Class V.
It sells like vanilla's planetary survey data, from 1,000 credits for Class I to 30,000 for Class V.

The class is the best of three things in the system:
- **its best planet**, on vanilla's own Class I–V scale;
- **its themes**: a Remnant stronghold, mothership or cryosleeper makes it Class V;
- **its notable objects**: a hypershunt, Gate Hauler, inactive gate, survey ship or abandoned station raises it.

![Class IV System Survey Data in the cargo hold](docs/images/survey-data-cargo.png)

## A Neutrino Detector you can trust

In a system you have fully charted:

- **No more false readings.** Every reading on the Neutrino Detector is real.
- **Markers on known readings.** Each reading from an object you've already identified, or from a fleet on your
  sensors, gets its map icon just outside the ring: dots for planets and stars, spirals for jump points, and station
  and derelict icons for the rest.
- **An unmarked reading is something you haven't found yet.** Go and look.

![The Neutrino Detector ring in a charted system, with markers beside each known reading](docs/images/neutrino-markers.png)

Point at a marker to see what it is:

| A faction station | An abandoned mining station |
|---|---|
| ![Hover label: Mora Hammer, Station, Luddic Path - identified](docs/images/neutrino-hover-station.png) | ![Hover label: Automated Mining Station, Mining station, salvageable - identified](docs/images/neutrino-hover-abandoned.png) |

---

## Settings

All in `data/config/settings.json`:

| Setting | Default | What it does |
|---|---|---|
| `systemsurvey_scanRangeMult` | 1.5 | Scan radius, as a multiple of your fleet's sensor range during the burst |
| `systemsurvey_pointsRequired` | 10 | Scan points a full survey needs (planet 2, star 1, jump point 1, salvage or station 3, stable location 1, other objects 2). A system with fewer points needs all of them |
| `systemsurvey_xpPerPoint` | 250 | Experience per scan point in the whole system |
| `systemsurvey_showHud` | true | Show the survey bar on the campaign screen |
| `systemsurvey_grantSurveyData` | true | Give System Survey Data for each charted system |
| `systemsurvey_neutrinoMarkers` | true | Mark identified readings on the Neutrino Detector |
| `systemsurvey_neutrinoMarkerSize` | 16 | Marker size in screen pixels |

Other mods can add their own themes and objects to the survey data tables (`systemsurvey_dataClassByTag`,
`systemsurvey_dataClassByEntity`) by JSON merge.

## Compatibility

- Safe to add to an existing save. Systems you surveyed before don't give data retroactively.
- **Not safe to remove** from a save: the save holds survey intel and survey data commodities.
- The Neutrino Detector changes are PatchLib patches on the vanilla ability. A mod that replaces the ability outright
  replaces them too.

## For developers

- Build and deploy: `bash build.sh` (`--no-deploy` to build only).
- Design notes and how the survey data classes were worked out: [docs/DESIGN.md](docs/DESIGN.md).
- The screenshots above come from the mod's in-game smoke tests.
