# MOTIS sample responses (LeoWay production, MOTIS v2.11.4, MVO GTFS 2026)

Fetched 2026-12-03 from inside the compose network (http://motis:8080), data import 20261203.

| File | Request |
|---|---|
| geocode-hauptbahnhof.json | GET /api/v1/geocode?text=Linz%20Hauptbahnhof&language=de |
| geocode-limesstrasse.json | GET /api/v1/geocode?text=Limesstra%C3%9Fe&language=de |
| stop-hauptbahnhof.json | GET /api/v6/stop?stopId=ooe-2026_Pat:44:41164 |
| stop-limesstrasse.json | GET /api/v6/stop?stopId=linzag-2026_at:44:41084:0:0 |
| plan-hbf-limesstrasse-arrive-0755.json | GET /api/v6/plan?fromPlace=ooe-2026_Pat:44:41164&toPlace=linzag-2026_at:44:41084:0:0&time=2026-12-04T06:55:00Z&arriveBy=true&language=de |

Stop ids: Linz/Donau Hauptbahnhof = `ooe-2026_Pat:44:41164` (parent station, "P" prefix from the MVO GTFS),
Leonding Limesstraße = `linzag-2026_at:44:41084:0:0`. The dataset prefix (`ooe-2026_`, `linzag-2026_`, `rail-2026_`)
changes with the year; strip it to get the Austrian stop id Linz AG accepts.

## Reference journey

Friday 2026-12-04, arrive Leonding Limesstraße by 07:55 Vienna (06:55Z), from Linz/Donau Hauptbahnhof.
Expected latest connection: **Tram 3 dep. Hauptbahnhof 07:39 → Leonding Meixnerkreuzung 07:48, walk 6 min →
Limesstraße 07:54** (no transfer). Alternative: Tram 3 07:39 → Meixnerkreuzung, Bus 19 07:50 → Limesstraße 07:51.
Earlier options in the response: Tram 3 07:24 (arr. 07:36/07:39), Tram 4 07:31 (arr. 07:46).

Data: MVO open GTFS (Linz AG, OÖVV, rail) and OpenStreetMap; credit both in the app (#118).
