# FlightLog — Aviation Research, Scientific Foundations & 36-Feature Architecture

This document records the scientific literature review, open-source ecosystem analysis, passenger pain-point research, and engineering architecture completed prior to implementing **FlightLog v1.0.0**, a 100% offline-capable local-first Android in-flight cockpit, 3D planet globe, and personal flight passport application.

---

## 1. Market, Open-Source & User Pain-Point Research

Analysis of leading aviation & in-flight apps (**Flighty**, **FlyOver / FlyingOver**, **Flymap**, **App in the Air**, **OpenFlights**, **PlaneMode (`acbrandao/planemode`)**, **AeroMap**, **ForeFlight**, **MyFlightradar24**) and passenger discussions across aviation forums reveals five recurring problems:

| # | Recurring Pain Point | Root Cause in Commercial Apps | FlightLog Solution |
|---|---|---|---|
| 1 | *"Flightradar24 / FlightAware go completely dark in Airplane Mode"* | Dependent on ADS-B ground-receiver cloud streams | **100% Passive Multi-Constellation GNSS** (GPS, Galileo, GLONASS, BeiDou, QZSS) + **Bundled Natural Earth 110m Planet Globe & 5,463 OurAirports Airports** embedded right inside APK assets. |
| 2 | *"My map turns blank at 38,000 ft because I forgot to download tiles"* | Relying exclusively on online raster tiles | **Always-Available Embedded Offline Vector Planet Map (2D World + 3D Orthographic Globe)** with 177 countries, coastlines, 253 cities, graticules, and real-time **Solar Day/Night Terminator** — plus opt-in Wi-Fi corridor tile prefetcher. |
| 3 | *"I'm sitting in an aisle/middle seat and GPS signal drops mid-flight"* | Aircraft aluminum/composite fuselage acts as a partial Faraday cage | **Faraday Cabin Dead-Reckoning Fallback (`FlightProgressEngine`)** projecting cruise progress smoothly along the Great Circle arc whenever GNSS drops >18s, plus **Window-Seat GNSS Skyplot & HDOP/L5 Advisor**. |
| 4 | *"Phone GPS altitude vs barometer altitude disagree wildly in a plane!"* | Commercial cabins are artificially pressurized to 6,000–8,000 ft while cruising at FL350–FL410 | **Dual-Altitude Architecture (`CabinBarometerEngine`)**: displays **Aircraft Geometric Altitude / Flight Level (`FL380`)** from GNSS alongside **True Cabin Effective Altitude (`~6,800 ft`)**, `hPa/inHg`, fuselage differential $\Delta P$ (`PSI`), and **Ear-Equalization Descent Warning**. |
| 5 | *"Cannot test the app until I'm actually sitting on an airplane"* | Live-only tracking with no built-in flight simulator | **Physics-Driven Demo Flight Simulator (`FlightSimulatorEngine`)** supporting 5 curated presets (incl. Baltic `RIX → LHR`, Transatlantic `RIX → JFK`, Polar `LHR → HND`, Pacific Antimeridian `LAX → SYD`) or any custom airport pair at `1×–120×` speed. |

---

## 2. Scientific Papers, Aviation Standards & Mathematical Models Applied

1. **Smartphone Cabin Barometry & Flight Phase Physics**:
   - *arXiv:2402.17035*, *"Measurement of cabin pressure during a flight with a smartphone"* & *Physics Education (IOP)*, *"Leveraging smartphone barometric sensors for authentic physics learning: an in-flight experiment"*.
   - Implemented ISA hypsometric pressure-to-altitude conversion ($h = 44330.77 [1 - (P/P_0)^{0.1902632}]$), real-time cabin pressurization descent rate (`hPa/min` / `fpm`), fuselage skin differential pressure $\Delta P = (P_{\text{cabin}} - P_{\text{ISA}}) \times 0.0145038\text{ psi}$, water boiling point in pressurized cabin (Clausius-Clapeyron ~92°C at 750 hPa), and **Barotrauma / Ear-Equalization Warning** when cabin descent rate exceeds `2.2 hPa/min`.
2. **Accelerometer Flight Phase, Turbulence & Touchdown Scoring**:
   - *flyDetect* & MDPI/NIH smartphone MEMS flight instrumentation studies (*Flight Quality & Landing Flare Assessment*, *Crowdsourced Turbulence Detection via Smartphone Accelerometers*).
   - Implemented orientation-independent gravity baseline filtering for vertical load factor ($n_z$), EDR-inspired RMS vertical gust classification (**Smooth `<0.05g`**, **Light `0.05–0.14g`**, **Moderate `0.14–0.28g`**, **Severe `≥0.28g`**), takeoff longitudinal acceleration peak, and 0–100 **Butter Landing Scorer** combining peak touchdown $n_z$ and sink rate (`fpm`).
3. **Aviation Cosmic Ionizing Radiation (FAA CARI-7 & ICRP Publications 103 / 132)**:
   - Galactic Cosmic Ray (GCR) atmospheric particle cascade dose scales exponentially with altitude (atmospheric depth shielding up to Pfotzer maximum) and increases ~2.5–3× from magnetic equator to polar geomagnetic latitudes (>62° geomagnetic latitude knee via centered dipole North Magnetic Pole `80.8°N, 72.8°W`).
   - Computes live effective dose rate ($\mu\text{Sv/h}$), cumulative flight dose ($\mu\text{Sv}$), lifetime dose ($\text{mSv}$), dental X-ray (`5 µSv`) & banana (`0.1 µSv`) equivalents, and % of **ICRP 1 mSv/yr public** / **20 mSv/yr aircrew** limits.
4. **ICAO Carbon Emissions Calculator (ICEC) & Radiative Forcing Index (RFI)**:
   - Implements Great Circle Distance + ICAO stage-length operational detour uplift (`+50 km` <550 km, `+100 km` 550–5,500 km, `+125 km` >5,500 km), LTO cycle fuel burn, aircraft-specific fuel burn per km (`AircraftCatalog`), 82% load factor, passenger-to-belly-cargo weight allocation, Jet-A1 stoichiometric `3.16 kg CO₂/kg fuel`, and cabin class area multipliers (`1.0× / 1.5× / 2.6× / 4.0×`).
   - Transparently displays **ICAO Direct $\text{CO}_2$** alongside **RFI `1.9×` Non-$\text{CO}_2$ Contrail/$\text{NO}_x$ Climate Impact ($\text{CO}_2\text{e}$)**.
5. **Aerospace Medicine: Circadian Rhythm, Jet Lag PRC & Cabin Hypoxia**:
   - Human endogenous circadian period $\tau \approx 24.2\text{h}$ creates directional recovery asymmetry: **Westward phase delay (~1.5 zones/day)** adapts ~50% faster than **Eastward phase advance (~1.0 zone/day)**.
   - Generates timed Light Seek, Light Avoid, Melatonin, Caffeine Cutoff, and Short-Trip (<48h) protocols, plus resting arterial $\text{SpO}_2$ estimates across cabin altitudes (comparing 6,000 ft Boeing 787/A350 vs 8,000 ft narrowbodies), `250 ml/h` dry-cabin hydration targets, and 90-minute DVT stretch timers.
6. **Astronomical Solar Geometry & High-Altitude Horizon Dip**:
   - Offline NOAA solar declination & Equation of Time compute Earth's **Day/Night Solar Terminator** curve and subsolar point in real time on both the 2D World Map and 3D Planet Globe.
   - Incorporates high-altitude geometric horizon dip $\theta_{\text{dip}} = \arccos(R / (R + h))$ (~3.45° at FL380, extending daylight by ~15 min at sunrise and sunset!) and drives the **Window-Seat Sun, Glare & Golden Hour Side Advisor**.
7. **Aviation Geodesy & Pilot Navigation Rules**:
   - Spherical Great Circle SLERP interpolation (antimeridian ±180° safe), Cross-Track Error (XTE), Along-Track Distance (ATD), Pilot **3:1 Top-of-Descent (TOD)** rule, ISA Speed of Sound & Mach number, Offline WMM-2025 Magnetic Declination, ICAO RVSM **Semicircular Cruising Level Rule** (Odd East / Even West), 4×4 $(H^T H)^{-1}$ **HDOP/VDOP/PDOP** GNSS sky-geometry solver, and **ETOPS Nearest Diversion Airport & Glide Range Radar**.

---

## 3. Complete 36-Feature Integration Matrix

| # | Feature | Core Implementation Classes | Unit Tested |
|---|---|---|---|
| 1 | Live Aviation Cockpit & High-Speed Jet GNSS Engine (`location` FGS) | `FlightTrackerService`, `FlightPointFilter` | Yes |
| 2 | Glass-Cockpit Primary Flight Display (Artificial Horizon, Alt/FL, GS/Mach, VSI, Track) | `PrimaryFlightDisplayCanvas`, `CockpitScreen` | Yes |
| 3 | Distance Flown, Remaining, Progress %, XTE, ETE, ETA & Midpoint Countdown | `FlightProgressEngine`, `AviationGeoMath` | Yes |
| 4 | Faraday Cabin Dead-Reckoning Fallback for GNSS Signal Dropouts | `FlightProgressEngine`, `FlightTrackerService` | Yes |
| 5 | Dual Altitude System: GPS True Altitude (FL) vs. Cabin Barometer Effective Altitude & Fuselage ΔP PSI | `CabinBarometerEngine`, `FlightTrackerService` | Yes |
| 6 | Automatic 8-Phase Flight State Machine (Parked → Taxi → Takeoff → Climb → Cruise → Descent → Approach → Landed) | `FlightPhaseClassifier` | Yes |
| 7 | In-Flight Turbulence Vertical Load Factor ($n_z$) Meter, EDR Severity & Seismograph | `TurbulenceAndLandingEngine`, `TurbulenceSeismographCanvas` | Yes |
| 8 | Takeoff Acceleration & Touchdown "Butter Landing Scorer" (0–100) | `TurbulenceAndLandingEngine` | Yes |
| 9 | Window-Seat GNSS Satellite Skyplot Radar, Dual-Band L5 Counter & 4×4 HDOP/VDOP/PDOP | `GnssAviationAnalyzer`, `GnssSkyplotCanvas` | Yes |
| 10 | 100% Offline Planet-Level Vector World Map (Embedded Natural Earth 110m — 177 Countries) | `WorldFlightMapCanvas`, `WorldGeoAssetParser`, `world_countries.json` | Yes |
| 11 | Interactive 3D Orthographic "Planet Globe" View Mode (Spin & Pinch-Zoom Earth Offline) | `AviationGeoMath.projectOrthographic`, `WorldFlightMapCanvas` | Yes |
| 12 | Real-Time Astronomical Solar Day/Night Terminator Overlay (2D Map & 3D Globe) | `SolarTerminatorEngine`, `WorldFlightMapCanvas` | Yes |
| 13 | Opt-In Pre-Flight Route Corridor Map Tile Prefetcher & Disk Cache (CartoDark/OSM/Topo) | `MapTileCacheManager`, `PlanetMapScreen` | Yes |
| 14 | Embedded Offline Global Commercial Airport Database (5,463 OurAirports Airports) | `OfflineWorldRepository`, `world_airports.tsv`, `AirportSearchDialog` | Yes |
| 15 | "What's Below Me Right Now?" Offline Country Point-in-Polygon & Nearby Cities (Clock + Window Side) | `FlyoverAndDiversionEngine`, `world_cities.tsv` | Yes |
| 16 | Window-Seat Sun, Glare & High-Altitude Horizon-Dip Sunrise/Sunset Side Advisor | `SolarTerminatorEngine`, `CockpitScreen` | Yes |
| 17 | Emergency Nearest Diversion Airport & ETOPS Glide-Range Radar | `FlyoverAndDiversionEngine`, `CockpitScreen`, `PlanetMapScreen` | Yes |
| 18 | ISA Standard Atmosphere (OAT °C, Ambient hPa, Speed of Sound, Mach, Head/Tailwind, Boiling Point) | `AviationAtmosphereEngine` | Yes |
| 19 | Pilot 3:1 Top-of-Descent (TOD) Distance, Minutes Countdown & Required Glide FPM | `FlightProgressEngine`, `CockpitScreen` | Yes |
| 20 | Offline WMM-2025 Magnetic Declination, True/Mag Heading & RVSM Semicircular Rule | `MagneticDeclinationEngine`, `AviationAtmosphereEngine` | Yes |
| 21 | 4 Aviation Coordinate Grid Formats (Aviation DM, DMS, Decimal Degrees, ARINC `57N024E`) | `AviationGeoMath.formatCoordinate`, `SettingsScreen` | Yes |
| 22 | Physics-Driven Demo Flight Simulator (5 Curated Presets + Custom Routes, `1×–120×` Speed) | `FlightSimulatorEngine`, `FlightTrackerService`, `SimulatorPresetsDialog` | Yes |
| 23 | Interactive Flight Track Replay (`5×–60×`) & Synchronized Altitude/Cabin/Speed Profile Charts | `FlightDetailScreen`, `FlightProfileChartCanvas` | Yes |
| 24 | 26-Aircraft Performance, Cruise Mach, Cabin Altitude & Fuel Burn Reference Library | `AircraftCatalog` | Yes |
| 25 | FAA CARI-7 / ICRP 103 & 132 Cosmic Ionizing Radiation Dose Model (Altitude + Geomagnetic Lat) | `CosmicRadiationEngine` | Yes |
| 26 | Aviation Medicine Jet Lag Circadian Phase-Shift & Light/Melatonin Recovery Planner | `JetLagPlannerEngine`, `PassportScreen` | Yes |
| 27 | In-Flight Cabin Health Suite: Barotrauma Ear-Equalization Alert, Cabin SpO₂, Hydration & DVT Timer | `CabinHealthEngine`, `CabinBarometerEngine`, `CockpitScreen` | Yes |
| 28 | ICAO Direct CO₂ + Transparent RFI (`1.9×`) Contrail Climate Footprint & Fuel Burn Calculator | `AviationCarbonEngine` | Yes |
| 29 | Multi-Zone Flight Clock (Origin Local / Destination Local / UTC Zulu / ETA) | `FlightFormatUtils`, `CockpitScreen` | Yes |
| 30 | Personal Aviation Passport (Earth Circumferences, % to Moon, Continents, Records, Lifetime Route Arcs) | `FlightPassportEngine`, `PassportScreen` | Yes |
| 31 | Pre-Flight Boarding Pass Planner + Manual Past Flight Logger with Instant Intelligence Briefing | `FlightPlanDialog`, `FlightLogRepository` | Yes |
| 32 | Geotagged In-Flight Sightings & Window Logbook (8 Categories stamped with FL & City) | `FlightNoteEntity`, `AddSightingDialog` | Yes |
| 33 | Universal Aviation Export & Import: **3D Altitude-Extruded KML**, **GPX 1.1**, **FAI IGC**, **GeoJSON**, **CSV**, **Markdown**, **Full JSON Backup** | `FlightExporter`, `FlightImporter` | Yes |
| 34 | Shareable 1080×1350 OLED Pure Black Flight Dossier & World Route Story Card PNG | `FlightCardRenderer` | Yes |
| 35 | Android Ecosystem Surfaces: Jetpack Glance Home Widget, Quick Settings Tile, Crash-Safe WAL SQLite & Boot Recovery | `FlightLogGlanceWidget`, `FlightLogTileService`, `BootCompletedReceiver`, `FlightLogDatabase` | Yes |
| 36 | Bilingual English + Latvian (`lv`) Localization, Aviation/Metric/Imperial Units, 4 Themes, Onboarding & LogHub Direct Auto-Update | `AppLocaleManager`, `FlightFormatUtils`, `FlightLogTheme`, `SettingsScreen`, `OnboardingScreen` | Yes |

---

## 4. Open Public-Domain Datasets Embedded Offline

- **Natural Earth 110m Admin-0 Countries** (Public Domain, CC0) — 177 nations, 10,564 vertices (`world_countries.json`, 145 KB).
- **Natural Earth 110m Populated Places** (Public Domain, CC0) — 253 major world cities & capitals (`world_cities.tsv`, 11 KB).
- **OurAirports Global Commercial Airports** (Public Domain) — 5,463 scheduled commercial & regional airports (`world_airports.tsv`, 401 KB).
