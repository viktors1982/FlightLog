#!/usr/bin/env python3
"""
Downloads public-domain Natural Earth 110m countries/cities and OurAirports commercial airports
and packs them into compact offline assets inside app/src/main/assets/ so FlightLog works
100% offline in Airplane Mode at planet-level altitude and below.
"""
import csv
import io
import json
import os
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "app", "src", "main", "assets")
os.makedirs(OUT_DIR, exist_ok=True)


def generate_countries():
    url = "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_110m_admin_0_countries.geojson"
    with urllib.request.urlopen(url, timeout=30) as resp:
        gj = json.loads(resp.read().decode("utf-8"))

    countries_out = []
    total_pts = 0
    for feat in gj["features"]:
        props = feat.get("properties", {})
        geom = feat.get("geometry", {})
        gtype = geom.get("type")
        coords = geom.get("coordinates", [])
        name = props.get("NAME") or props.get("ADMIN") or "Unknown"
        iso2 = props.get("ISO_A2") or props.get("ISO_A2_EH") or "--"
        if iso2 == "-99":
            iso2 = props.get("ISO_A2_EH") or props.get("WB_A2") or "--"
        continent = props.get("CONTINENT") or "Other"

        rings = []
        if gtype == "Polygon":
            if coords:
                rings.append(coords[0])
        elif gtype == "MultiPolygon":
            for poly in coords:
                if poly:
                    rings.append(poly[0])

        packed_rings = []
        min_lat, max_lat = 90.0, -90.0
        min_lon, max_lon = 180.0, -180.0
        for ring in rings:
            pts = []
            last = None
            for pt in ring:
                lon = round(float(pt[0]), 2)
                lat = round(float(pt[1]), 2)
                if last is None or abs(lon - last[0]) >= 0.05 or abs(lat - last[1]) >= 0.05:
                    pts.append(lon)
                    pts.append(lat)
                    last = (lon, lat)
                    if lat < min_lat:
                        min_lat = lat
                    if lat > max_lat:
                        max_lat = lat
                    if lon < min_lon:
                        min_lon = lon
                    if lon > max_lon:
                        max_lon = lon
            if len(pts) >= 6:
                packed_rings.append(pts)
                total_pts += len(pts) // 2

        if packed_rings:
            countries_out.append({
                "n": name,
                "c": iso2,
                "r": continent,
                "b": [round(min_lat, 2), round(max_lat, 2), round(min_lon, 2), round(max_lon, 2)],
                "p": packed_rings,
            })

    out_path = os.path.join(OUT_DIR, "world_countries.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(countries_out, f, separators=(",", ":"), ensure_ascii=False)
    print(f"world_countries.json: {len(countries_out)} countries, {total_pts} vertices, {os.path.getsize(out_path)} bytes")


def generate_cities():
    url = "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_110m_populated_places_simple.geojson"
    with urllib.request.urlopen(url, timeout=30) as resp:
        cgj = json.loads(resp.read().decode("utf-8"))

    cities = []
    for feat in cgj["features"]:
        props = feat.get("properties", {})
        coords = feat.get("geometry", {}).get("coordinates", [])
        if len(coords) < 2:
            continue
        name = (props.get("name") or props.get("nameascii") or "").replace("\t", " ").strip()
        country = (props.get("sov0name") or props.get("adm0name") or "").replace("\t", " ").strip()
        iso2 = (props.get("iso_a2") or "--").replace("\t", " ").strip()
        pop = int(props.get("pop_max") or 0)
        lon = round(float(coords[0]), 3)
        lat = round(float(coords[1]), 3)
        if name:
            cities.append((name, country, iso2, lat, lon, pop))

    existing = {c[0].lower() for c in cities}
    extras = [
        ("Riga", "Latvia", "LV", 56.949, 24.105, 632614),
        ("Tallinn", "Estonia", "EE", 59.437, 24.754, 437619),
        ("Vilnius", "Lithuania", "LT", 54.687, 25.279, 588412),
        ("Frankfurt", "Germany", "DE", 50.111, 8.682, 764104),
        ("Munich", "Germany", "DE", 48.135, 11.582, 1488202),
        ("Zurich", "Switzerland", "CH", 47.377, 8.542, 421878),
        ("Barcelona", "Spain", "ES", 41.387, 2.169, 1620343),
        ("Milan", "Italy", "IT", 45.464, 9.190, 1396059),
        ("Reykjavik", "Iceland", "IS", 64.147, -21.943, 135688),
        ("Dubai", "United Arab Emirates", "AE", 25.205, 55.271, 3331420),
        ("Doha", "Qatar", "QA", 25.285, 51.531, 1186023),
        ("Gothenburg", "Sweden", "SE", 57.709, 11.975, 583056),
        ("Bergen", "Norway", "NO", 60.391, 5.322, 285911),
        ("Nuuk", "Greenland", "GL", 64.181, -51.722, 19604),
        ("Anchorage", "United States", "US", 61.218, -149.900, 291247),
    ]
    for ec in extras:
        if ec[0].lower() not in existing:
            cities.append(ec)

    cities.sort(key=lambda x: -x[5])
    out_path = os.path.join(OUT_DIR, "world_cities.tsv")
    with open(out_path, "w", encoding="utf-8") as f:
        for c in cities:
            f.write(f"{c[0]}\t{c[1]}\t{c[2]}\t{c[3]}\t{c[4]}\t{c[5]}\n")
    print(f"world_cities.tsv: {len(cities)} cities, {os.path.getsize(out_path)} bytes")


def generate_airports():
    url = "https://davidmegginson.github.io/ourairports-data/airports.csv"
    with urllib.request.urlopen(url, timeout=30) as resp:
        raw_csv = resp.read().decode("utf-8", errors="replace")

    reader = csv.DictReader(io.StringIO(raw_csv))
    airports = []
    seen_iata = set()
    for row in reader:
        atype = row.get("type", "")
        iata = (row.get("iata_code") or "").strip().upper()
        icao = (row.get("ident") or "").strip().upper()
        sched = (row.get("scheduled_service") or "").strip().lower()
        if len(iata) != 3 or not iata.isalpha():
            continue
        if atype not in ("large_airport", "medium_airport") and sched != "yes":
            continue
        if iata in seen_iata:
            continue
        try:
            lat = round(float(row["latitude_deg"]), 4)
            lon = round(float(row["longitude_deg"]), 4)
        except Exception:
            continue
        try:
            elev = int(float(row["elevation_ft"])) if row.get("elevation_ft") else 0
        except Exception:
            elev = 0
        name = (row.get("name") or "").replace("\t", " ").replace("\n", " ").strip()
        city = (row.get("municipality") or "").replace("\t", " ").replace("\n", " ").strip()
        country = (row.get("iso_country") or "--").strip().upper()
        continent = (row.get("continent") or "--").strip().upper()
        tier = 1 if atype == "large_airport" else (2 if atype == "medium_airport" else 3)
        seen_iata.add(iata)
        airports.append((tier, iata, icao, name, city, country, continent, lat, lon, elev))

    airports.sort(key=lambda x: (x[0], x[1]))
    out_path = os.path.join(OUT_DIR, "world_airports.tsv")
    with open(out_path, "w", encoding="utf-8") as f:
        for a in airports:
            f.write(f"{a[1]}\t{a[2]}\t{a[3]}\t{a[4]}\t{a[5]}\t{a[6]}\t{a[7]}\t{a[8]}\t{a[9]}\t{a[0]}\n")
    print(f"world_airports.tsv: {len(airports)} airports, {os.path.getsize(out_path)} bytes")


if __name__ == "__main__":
    generate_countries()
    generate_cities()
    generate_airports()
