# FlightLog v1.0 — 100% Offline In-Flight Cockpit, 3D Planet Globe & Aviation Science Suite

**36 Integrated Aviation, Planet-Map, Cabin-Sensor & Scientific Features: 100% Offline Natural Earth 3D Planet Globe & 2D World Map (177 Nations, 253 Cities, 5,463 Commercial Airports) • Real-Time Solar Day/Night Terminator • Glass-Cockpit Primary Flight Display (Artificial Horizon, Altitude/FL, Ground Speed, Mach, VSI, Track) • Distance Flown, Remaining, Progress %, XTE, ETE/ETA & Pilot 3:1 Top-of-Descent (TOD) • Faraday Cabin Dead-Reckoning Fallback • Dual Altitude (GNSS True FL vs. Hardware Cabin Barometer Effective Altitude, Fuselage ΔP PSI & Ear-Equalization Barotrauma Alert) • 8-Phase Automatic Flight Classifier • Turbulence G-Meter Seismograph & 0–100 Butter Landing Scorer • FAA CARI-7 / ICRP Cosmic Ionizing Radiation Dose Model • ICAO Direct CO₂ + RFI 1.9× Contrail Climate Ledger • Aerospace Medicine Jet Lag Circadian Shift Planner & Cabin SpO₂/Hydration/DVT Health Advisor • Window-Seat Sun/Glare/Sunrise-Sunset Side Advisor (with High-Altitude Horizon Dip) • "What's Below Me?" Offline Flyover Cities & ETOPS Nearest Diversion Airports • Window-Seat GNSS Satellite Skyplot & 4×4 HDOP/VDOP/PDOP • Physics-Driven Demo Flight Simulator (5 Curated Presets + Custom Routes) • Personal Flight Passport (Earth Circumferences, % to Moon, Continents, Lifetime Route Arcs) • 3D Altitude-Extruded Google Earth KML, GPX 1.1, FAI IGC, GeoJSON, CSV, Markdown & 1080×1350 OLED Story Card PNG • Jetpack Glance Widget, Quick Settings Tile & LogHub Auto-Update Integration**

[English](#english) · [Latviešu](#latviešu) · [Direct APK Download (Releases)](https://github.com/viktors1982/FlightLog/releases/latest) · [Research & 36-Feature Architecture](docs/RESEARCH_AND_DESIGN.md) · [Privacy Policy](PRIVACY.md)

> Native Android application built with **Kotlin 2.0**, **Jetpack Compose (Material 3 + OLED Pure Black `#000000`)**, **Jetpack Glance**, **Room SQLite (WAL mode + schema export)**, **DataStore**, and **WorkManager**. Part of the **Log Suite** (**VoltLog**, **WiCellLog**, **VektorLog**, **FlightLog**, **LogHub**). Zero ads, zero cloud lock-in, English default UI with full **Latvian (`lv`)** localization, targeting **Android 16 (`compileSdk / targetSdk 36`)** down to **Android 8.0 (API 26)**.

---

## English

### Core Capabilities

1. **100% Offline Planet-Level Map & Interactive 3D Earth Globe**
   - Works completely offline in **Airplane Mode** using embedded public-domain **Natural Earth 110m** world continents/177 country borders, **253 major world cities**, and **5,463 OurAirports commercial airports** (`RIX`, `LHR`, `JFK`, `FRA`, `HND`, `DXB`, `SYD`, etc.).
   - One-tap switch between **3D Orthographic Planet Globe** (spin Earth from space altitude) and **2D Flat World Map** (pan & pinch-zoom from full planet to regional corridor), complete with live **Solar Day/Night Terminator**, Great Circle arcs, and opt-in pre-flight Wi-Fi corridor tile caching.
2. **Glass-Cockpit Primary Flight Display (PFD) & Live Route Progress**
   - Live Altitude & Flight Level (`FL380`), Ground Speed (`kt / km/h / mph`), estimated **Mach Number**, Vertical Speed (`fpm`), True & Magnetic Track (offline WMM-2025 declination), Artificial Horizon pitch/roll, **Distance Flown**, **Distance Remaining**, **Progress %**, **Cross-Track Error (XTE)**, **ETE / ETA**, **Midpoint Countdown**, and **Pilot 3:1 Top-of-Descent (TOD)** advisor.
   - **Faraday Cabin Dead-Reckoning Fallback:** automatically projects cruise position smoothly along the Great Circle route whenever passive GNSS drops inside aisle/middle seats.
3. **Dual Altitude System, Cabin Barometer & Turbulence G-Meter**
   - Simultaneously displays **Aircraft True Altitude (GNSS)** and **Pressurized Cabin Effective Altitude** via hardware `Sensor.TYPE_PRESSURE` (6,000–8,000 ft), fuselage differential pressure ($\Delta P$ PSI), cabin water boiling point (~92°C), and **Ear-Equalization Alert** when cabin descent pressure rises rapidly (`>2.2 hPa/min`).
   - Accelerometer vertical load factor ($n_z$) **Turbulence Seismograph** (Smooth / Light / Moderate / Severe), takeoff acceleration G, and **0–100 Butter Landing Scorer**.
4. **Aviation Science, Medicine & Spatial Discovery**
   - **Cosmic Ionizing Radiation (FAA CARI-7 / ICRP 103 & 132):** live $\mu\text{Sv/h}$, cumulative flight dose, geomagnetic latitude factor, dental X-ray & banana equivalents, and % of annual ICRP limits.
   - **ICAO Carbon + RFI `1.9×` Ledger:** transparent direct Jet-A1 CO₂ alongside non-CO₂ contrail/NOx climate impact by aircraft & cabin class.
   - **Jet Lag Circadian Planner:** eastward vs. westward asymmetry recovery days + Light Seek / Light Avoid / Melatonin / Caffeine guidance.
   - **Window-Seat Sun Advisor & "What's Below Me?":** overflown country, nearby cities with clock/window side, high-altitude horizon-dip sunrise/sunset, and **ETOPS Nearest Diversion Airports** with glide-range feasibility.
5. **Demo Flight Simulator, Personal Passport & Universal Exports**
   - Test everything on the ground with 5 curated physics-driven simulations (`RIX→LHR`, `RIX→JFK`, `LHR→HND Polar`, `FRA→DXB`, `LAX→SYD Pacific`) or any custom airport pair (`1×–120×`).
   - Personal **Flight Passport** (Earth circumferences, % distance to Moon, unique airports/countries/continents, records, lifetime route arcs), interactive flight replay, **1080×1350 OLED Story Card PNG**, and **3D Google Earth KML / GPX 1.1 / FAI IGC / GeoJSON / CSV / Markdown / JSON Backup** export & import.

### Building & Testing

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease bundleRelease --no-daemon
```

---

## Latviešu

**FlightLog** ir 100% lokāla, lidmašīnas režīmam paredzēta Android aviācijas kabīnes, 3D planētas globusa un personīgās lidojumu pases lietotne (Kotlin + Jetpack Compose Material 3 + OLED Pure Black + Room SQLite + Jetpack Glance) ar pilnu **latviešu** un **angļu** valodu, 36 integrētām aviācijas funkcionalitātēm un tiešu **LogHub** atjauninājumu atbalstu.

### Galvenās iespējas

1. **100% bezsaistes Planētas Globuss un Pasaules Karte:** Iebūvētas 177 valstis (Natural Earth 110m), 253 pilsētas un 5 463 pasaules komerciālās lidostas (t.sk. `RIX`, `TLL`, `VNO`, `LHR`, `JFK`, `HND`, `SYD`). Darbojas pilnīgā bezsaistē lidmašīnas režīmā ar **3D planētas globusu**, **2D karti**, reāllaika **dienas/nakts terminatoru**, lielā loka trajektoriju un izvēles Wi-Fi koridora karšu kešošanu.
2. **Aviācijas Kabīne (PFD), Nolidotais un Atlikušais Attālums:** Redzi reāllaika augstumu (`ft / m / FL380`), zemes ātrumu (`kt / km/h`), Maha skaitli, vertikālo ātrumu, mākslīgo horizontu, **nolidoto un atlikušo attālumu**, progresa `%`, **ETE / ETA**, **3:1 nolaišanās sākuma (TOD)** atskaiti un **Faradeja salona Dead-Reckoning** rezervi, ja signāls salonā pazūd.
3. **Salona barometrs, Turbulence un Nosēšanās vērtētājs:** Vienlaikus rāda lidmašīnas augstumu un reālo salona spiediena augstumu (`6 000–8 000 ft`), korpusa spiediena starpību (`PSI`), **ausu spiediena izlīdzināšanas brīdinājumu**, **turbulences G-metru** un **0–100 maigās nosēšanās ("Butter") vērtētāju**.
4. **Aviācijas zinātne, veselība un "Kas ir zem mums?":** **FAA CARI / ICRP kosmiskās radiācijas** doza ($\mu\text{Sv}$), **ICAO CO₂ + RFI 1.9×** oglekļa pēda, **Jet Lag diennakts ritma plānotājs**, salona $\text{SpO}_2$ / hidratācija / DVT atgādinātājs, **saules loga padomdevējs**, pārlidotās valstis un tuvākās pilsētas, kā arī **ETOPS tuvāko rezerves lidostu radars**.
5. **Demo simulators, Personīgā Lidojumu Pase un Eksports:** Izmēģini lidojumus uz zemes (`RIX→LHR`, `RIX→JFK`, `LHR→HND`, `LAX→SYD`), krāj lidojumus Personīgajā Pasē (Zemes apgriezieni, `%` līdz Mēnesim, kontinenti, rekordi), skaties maršrutu atskaņošanu un eksportē **3D Google Earth KML**, **GPX 1.1**, **FAI IGC**, **GeoJSON**, **CSV**, **Markdown** un **1080×1350 OLED kartīti**.
