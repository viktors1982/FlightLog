# FlightLog — Privacy Policy

**Last updated:** December 2026

FlightLog is a 100% local-first Android aviation telemetry and flight passport application.

## 1. Zero Cloud Telemetry & Zero Accounts
- FlightLog does **not** require an account, login, email, or cloud sync.
- FlightLog contains **zero ads**, **zero third-party analytics SDKs**, and **zero tracking beacons**.
- All flight tracks, coordinates, barometer logs, turbulence readings, sightings, and flight passport statistics remain strictly on your device in a private SQLite database (`flightlog.db`).

## 2. Permissions & Offline Operation
- **Location (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` / `ACCESS_BACKGROUND_LOCATION`):** Used exclusively to receive passive GNSS satellite signals (GPS, Galileo, GLONASS, BeiDou, QZSS) while recording your flight—including in Airplane Mode. Location data never leaves your device unless you explicitly export or share a file.
- **Foreground Service (`FOREGROUND_SERVICE_LOCATION`):** Required by Android 14–16 to maintain reliable continuous in-flight recording with the screen off.
- **Sensors (Barometer & Accelerometer):** Used locally to measure pressurized cabin altitude, detect rapid descent ear-pressure changes, estimate turbulence G-loads, and score landing smoothness.
- **Internet (`INTERNET`, strictly opt-in):** Disabled by default. FlightLog's embedded Natural Earth planet globe, 177 countries, 253 cities, and 5,463 airports operate 100% offline. Network access is only used if you explicitly turn on optional pre-flight map tile caching (OSM / CartoDark / OpenTopoMap).

## 3. Data Export & Deletion
- You can export your entire flight logbook at any time via **Settings → Backup JSON**, or export individual flights as GPX, 3D KML, GeoJSON, FAI IGC, CSV, Markdown, or OLED Story Card PNG.
- Deleting a flight or uninstalling FlightLog permanently removes its local data from your device.
