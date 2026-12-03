# Issue 117: own MOTIS journeys and stop search

Branch: `feat/117-own-motis`. Local checks on 2026-12-03.

## What changed

- `MotisTrips` implements the existing connection-source contract using `/api/v6/plan` arrive-by and its later
  page. Planned times, lines, ride ids and transfers are mapped without changing the frontend response format.
- `MotisDelays` matches each ride with fresh recorder rows by line, global station, platform when supplied,
  planned minute and local calendar date. Different EFA and GTFS trip ids are expected. Ambiguous, stale or
  missing matches stay timetable only. Known cancellations and missed transfers are excluded.
- MOTIS timetable caching has no global 15-second Linz AG request gap. Recorder delays are re-read when cached
  timetables are used. A recently expired timetable can survive a short MOTIS outage (five-minute grace).
- Stop search uses `/api/v1/geocode?type=STOP`; exact MOTIS ids use `/api/v6/stop`. Old numeric saved ids use
  EFA's explicit global id and an exact station match in MOTIS. The saved route is never rewritten; no migration.
- `ConnectionSources` chooses `motis` or `linz-ag` for both Home and background warnings, with Linz AG as the
  backup. A valid empty MOTIS response does not trigger fallback. When both sources fail without cached data,
  the existing unavailable response is retained rather than inventing a journey.
- Local and production settings are passed to the backend. The default stays `linz-ag` until #118's credits
  are deployed and MOTIS is reachable. No source was enabled or deployed on production during this work.
- Two existing frontend explanations (map note and privacy text) now describe the selectable source. No layout,
  forms, navigation or Angular behavior changed. Public data credits remain the separate issue #118.

## Local checks

- Full `mvn verify`: **222 tests, zero failures, errors or skips**, including MOTIS endpoint tests with a temporary
  PostgreSQL database and fake MOTIS/Linz AG servers. Packaged into `backend/target/motis-verify`.
- Focused compatibility check also covers an existing route with two numeric stop ids: same A02 leave-by time,
  a real request to fake MOTIS, and both saved ids unchanged in the database.
- Tests cover A02 (07:17 leave-by), train/regional bus mapping, transfers, walking-only/cancelled trips,
  malformed responses, distinct cold routes without the request gap, cached timetables during an outage,
  independent departure/arrival delays, live updates on cached plans, platform/time/date matching, stale and
  ambiguous observations, old numeric recorder ids, source selection, Linz AG fallback and stops-only responses.
- Frontend: **70 tests pass**, production build passes. Existing CSS-budget and Leaflet CommonJS warnings remain.
- `node --check scripts/start.mjs`, deployment Compose configuration check and `git diff --check` pass.
- Generated OpenAPI committed: source descriptions updated, endpoint paths and response shapes unchanged.

## Still required for acceptance

The team's MOTIS server is not reachable from this computer. The JSON fixtures are curated from the official
v2.11.4 schema, **not recorded server answers** (see `backend/src/test/resources/motis/README.md`).

Before production acceptance, obtain recorded geocode, exact-stop and plan answers from that server, verify
the same real route as before the source change, and check a cold route/lesson pair and a MOTIS outage. Enable
the source together with #118's public data credits. This report does not claim production acceptance.
