# Issues 126 and 127: address search and estimated walking times

Branch: `feat/126-address-search`, built on `feat/117-own-motis` (#128). Local checks on 2026-12-07.
Teachers' feedback from the Sprint 2 review.

## What changed

- `POST /api/places/search` returns stops first (the configured stop finder, at most 10), then addresses from our
  MOTIS server (`/api/v1/geocode?type=ADDRESS`, at most 5). If MOTIS can't be reached, only stops are returned; 503
  only if both fail.
- `POST /api/places/nearby-stops` returns the stops within 20 minutes on foot of a picked address, nearest first and
  one per station, with the walk in minutes (MOTIS `/api/v6/one-to-all`, rides = 0).
- `GET /api/stops/walk-to-school?stopId=` estimates the walk from a stop to HTL Leonding (Limesstraße 12-14,
  `leoway.school.*`) with MOTIS `/api/v1/one-to-many` (mode WALK), rounded up to whole minutes.
- Route editor: the home stop field also finds streets. Picking an address lists the nearby stops with their walk;
  picking one fills in the home stop and the walk to the stop. Choosing a school stop fills in the walk to school.
  Both fields show "Suggested …" until the student changes them; the values are saved as before.
- Privacy page: a paragraph on the street search.

## L02 / S01

- Address text and coordinates only travel in POST bodies, so they never appear in a URL that nginx writes to its
  access log. The backend does not cache, store or log them (error messages contain no query text).
- Only the chosen stop id is saved; the saved route API is unchanged. The address disappears from the editor as soon
  as a stop is chosen.

## Local checks

- Backend: `PlaceResourceTest` (stops before addresses, MOTIS down → stops only, both down → 503, validation, nearby
  stops sorted and one per station, walk to school 13 min for Limesstraße, student role required), together with the
  full `mvn verify`.
- MOTIS answers recorded on our server on 2026-12-07 (public school address only):
  `geocode-address-limesstrasse-12.json`, `one-to-all-school-walk.json`, `one-to-many-limesstrasse-school.json`.
- Frontend: stop picker lists stops before addresses, address → nearby stops → stop by keyboard only, walk emitted,
  address text gone afterwards; route editor fills both walks and keeps them editable; `StopsApi` sends address and
  point in the body only. 79 tests green.

## Still to check on production (Done Done)

- With a real route: search a street in Linz, stops come first; pick the address, pick a nearby stop, save.
- `docker compose logs web backend | grep -i <street>` finds nothing; the database has only the stop id.
