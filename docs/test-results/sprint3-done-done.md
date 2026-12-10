# Sprint 3 Done Done on production

Checked on 2026-12-09 at https://leoway.lpuehringer.dev, backend revision 2e7f576, with mock data allowed
(teachers' rule: tested in operation). Backup taken before the first change:
`leoway-2026-12-09T082944Z.sql.gz.age`.

| Issue | Result |
| --- | --- |
| #117 own MOTIS journeys | Pass |
| #118 public data credits | Pass |
| #119 way home on MOTIS | Pass |
| #120 email alerts | **Blocked**: no SMTP account |
| #121 lateness page | Pass |
| #126, #127 address search and walking times | Pass |
| #136 delay appeal | Pass, one layout bug (fix open) |
| #137, #148 statistics and line filter | Pass |
| #138 risk and buffer | Pass, one wording issue |
| #141 route map | Pass |
| #63 delay warning | Pass, Discord message to be confirmed |
| 360 px, keyboard, Lighthouse | One keyboard failure (fix open) |

## #117, #118, #119: MOTIS journeys, credits, way home (pass)

- `LEOWAY_TRIPS_SOURCE=motis` set and the backend restarted; it is healthy. Leave-by and the way home answer
  200, with no 503 in the web logs. The way home was `TOO_EARLY` that day (last lesson 17:15), so no connection
  list was shown.
- Outage test: with `motis` stopped, a leave-by request that was not cached before still answered 200 from
  Linz AG. MOTIS was started again and is healthy.
- The backend does not log MOTIS use or the fallback. "Uses MOTIS" is therefore shown by the configuration, the
  multi-leg MOTIS answers and the outage test, not by a log line.
- The privacy page credits Mobilitätsverbünde Österreich OG, Linz AG and OpenStreetMap contributors (#118).

## #120: email alerts (blocked)

`LEOWAY_SMTP_*` and `LEOWAY_MAIL_FROM` are empty on the server. The compose file now passes them through with
empty defaults, but nothing can be sent without an SMTP account from the team. No credentials were invented.
Waiting for: an SMTP account. Then: set the keys, restart the backend, add an address on the Route page and send
the test mail.

## #121, #136: lateness and delay appeal (pass)

- `/lateness` shows the 2026-11-19 entry (15 min late) matched with line 19 at the school stop, 7 min late
  (prediction).
- An appeal was drafted. In a browser without a session the link shows only the delay (line, stop, times,
  source) and no student data. After it was withdrawn the page says "Link not valid". After drafting twice the
  first link is invalid and the second works.
- Verify page Lighthouse accessibility: 100 (mobile and desktop, valid and invalid link).
- **Bug found:** at 360 px the values ran 6 px past the card edge. Fix: PR #150, waiting for approval.
- Observation: the Verify page shows the logged-in navigation (Home, Route, Statistics) to teachers who are not
  signed in.
- Left for the demo: one active appeal. Its link was never shown anywhere; use "Draft again" for a fresh link.
- The production Lateness page still showed "Draft appeal", not "Confirm and draft email" from PR #143, at the
  time of the check.

## #126, #127, #141: route page (pass)

- Searching the school street finds the address. Picking it lists nearby stops with walking times. Picking the
  school stop suggests the walk to school from the map. The form was cancelled, not saved.
- `docker compose logs backend web` and the `saved_route` rows contain no address (the street search is a POST
  body; the `?q=` lookups were stop ids only).
- The saved route map shows the real path (bus 33, change marker, tram 4), not the dashed line. With MOTIS
  stopped, an uncached route falls back to the stop overview with the dashed line and its note.
- Observation: for the school address, the nearest listed stop was 10 minutes away, not the stop in the same
  street. The MOTIS radius or data may miss it.
- Observation: route cards briefly show the raw stop id instead of the stop name until the stop lookup answers.

## #137, #148: statistics and line filter (pass)

- The Line filter is live. From 2026-11-12 to 2026-12-09: all lines 861 connections; line 19 270; line 19 at
  Limesstraße 140; the same with dates 12-01 to 12-05 93; Meixnerkreuzung only 660.
- CSV for line 19, Limesstraße, 12-01 to 12-05: 93 overall rows and 323 weekday rows. All 93 overall rows match
  the page in order: stop, line, time, recorded and measured runs, late share, average and 90th percentile.
- Wording: "Based on 1 recorded runs" should be singular.

## #138: risk and buffer (pass, wording issue)

- Real history was only 3 of 10 mornings, so 8 mock Thursday rows were added (trip ids `done-done-mock-risk-*`).
  The card then showed high risk, "Leave 4 min earlier (14 min buffer instead of 10)" and the number of recorded
  mornings.
- "Use buffer" saved 14 min and the card switched to "Your 14 min buffer already covers it". Undone afterwards:
  buffer back to 10 and the mock rows deleted.
- **Wording issue:** the leave-by time did not move, because the same connection still arrives in time. "Leave
  4 min earlier" promises something that does not happen then. Not fixed here.

## #63: delay warning (pass; Discord message to be confirmed)

- The check only covers first lessons within 3 hours, so the first lesson was moved to 12:00 for the test. One
  mock delay row (trip id `done-done-mock-warning-1`, +20 min) produced a `delay_warning` row, and Home showed
  the delay with the alternative connection.
- Not yet confirmed: the message in the Discord channel. The project lead looks at the channel.
- Mock rows use the source `linz-ag`, because the statistics, risk and live-delay code only read that source. They
  were marked by trip id. All were deleted and the first lesson restored.
- Observation: during the warning, Home still labelled leave-by "Timetable only" and "No live data yet".

## 360 px, keyboard and Lighthouse (Route keyboard fail, fix open)

- 360 px, Home, Route, Lateness and Statistics: pass. No horizontal scrolling and nothing cut off.
- Keyboard: Home, Lateness and Statistics pass. Every control is reachable and the focus is visible.
- **Route fail:** "Edit route" and "+ New route" open the editor far above the button and focus stays on the
  button; Cancel drops focus to the page body. Fix: PR #151, waiting for approval.
- Minor: Escape does nothing in the inline route editor (Cancel works).
- Lighthouse accessibility, signed in: Home 100, Route 100, Lateness 100, Statistics 100.

## Recheck on 2026-12-10: new design, logged out (#153)

Production at revision `6e3b2a2` (#153, #154, #155, #161 deployed), all containers healthy, Linz AG feed `OK`.
Not signed in, so only the logged-out pages were checked.

- Home shows the public departures board ("Live at the school stops", Limesstraße with live delays) and the
  Connect WebUntis button. Statistics shows a logged-out preview with an example ranking.
- 360 px: Home, Statistics, Privacy, Connect, Route and Settings have no horizontal scrolling (page width 360).
- Keyboard: on each of these pages Tab reaches every link and button, and the focus is visible on all of them.
- Lighthouse accessibility (Lighthouse 12, mobile and desktop): Home, Statistics, Privacy, Connect and Route 100.
- Still open: the signed-in pages in the new design (#153), the statistics rework (#154), Settings with account
  deletion (#155) and the route map rework (#161).

## Changes on the server

- `deploy/docker-compose.yml` replaced with the version from main (the server copy from 19 November did not pass
  the MOTIS and SMTP keys to the backend). Backup copy: `docker-compose.yml.bak-20261209`.
- `deploy/.env`: added `LEOWAY_TRIPS_SOURCE`. Backup copy: `.env.bak-20261209`.
- Only `backend` was restarted; `motis` was stopped and started for the outage tests.

## Mock data

No rows with a mock trip id remain. Left in place: one active appeal and three revoked ones (expected history).
