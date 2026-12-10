# Sprint Backlog — Sprint 3

**Sprint Duration:** 2 weeks (2026-11-26 – 2026-12-10)
**Team Size:** 4 developers (Laurenz, Ayan, David, Behrang)
**Product Owner:** Behrang (@BehrangEl11)
**Board:** [Sprint3](https://github.com/users/LPuehringerStudent/projects/16)

**Sprint Goal:** LeoWay plans with our own MOTIS, finds addresses and estimates walking times, shows the way home after
school, alerts by email as well as Discord, and shows each student their lateness record next to the recorded delays.

This finishes Block B of the specification (F04 second channel, F05; F06 stays in the backlog) and prepares Block C
(delay appeals, F07): the lateness record is what an appeal will point to, and the form teachers are asked what an
appeal must contain. Every task has an issue with tasks and acceptance criteria on GitHub. Sizes: S = up to a day,
M = several days. "Who" is the proposal for the planning meeting; assignees are set there.

---

## Epic 1: Trips on our own data (MOTIS, review feedback)

| Task | Who | Definition of Done | Size | Issue |
|------|-----|--------------------|------|-------|
| Leave-by and stop search on MOTIS | Laurenz | Leave-by and stop search use MOTIS, Linz AG as fallback; A02 passes; no 503 for a new route on production | M | [#117](https://github.com/LPuehringerStudent/LeoWay/issues/117) |
| Credit open data sources | David | MVO, Linz AG and OpenStreetMap credited in the app without login at 360 px; L05 matches | S | [#118](https://github.com/LPuehringerStudent/LeoWay/issues/118) |
| Address search, stops first (review feedback) | open | Street search lists stops first, then addresses; picking an address saves a stop only, no address in database or logs (L02) on production | M | [#126](https://github.com/LPuehringerStudent/LeoWay/issues/126) |
| Estimated walking times (review feedback) | open | Route editor suggests walk to school and, with an address, walk to the stop; student can change them; checked on production | M | [#127](https://github.com/LPuehringerStudent/LeoWay/issues/127) |

## Epic 2: Alerts (Block B: F04, F05)

| Task | Who | Definition of Done | Size | Issue |
|------|-----|--------------------|------|-------|
| Way home after the last lesson | Ayan | A05 standard and non-standard pass; card on Home at 360 px, keyboard, Lighthouse ≥ 90 | M | [#119](https://github.com/LPuehringerStudent/LeoWay/issues/119) |
| ~~Email alerts~~ (code merged; moved to Sprint 4, no SMTP account yet) | Laurenz | Test email arrives in a real inbox; delay warnings reach every chosen channel within 60 s (A04); address encrypted, never logged | M | [#120](https://github.com/LPuehringerStudent/LeoWay/issues/120) |
| Android app with exact alarm (stretch, from Sprint 2) | Behrang, Laurenz | Alarm rings on a real phone and moves when the leave-by time changes (A04) | M | [#64](https://github.com/LPuehringerStudent/LeoWay/issues/64) |

## Epic 3: Towards delay appeals (Block C)

| Task | Who | Definition of Done | Size | Issue |
|------|-----|--------------------|------|-------|
| My lateness, matched with delay records | David (page), Ayan (matching) | Lateness entries of the last 30 days with the recorded delay of that morning's connection on production; another student's entry → 404 | M | [#121](https://github.com/LPuehringerStudent/LeoWay/issues/121) |
| Ask form teachers what an appeal must show | Behrang | Answers from at least one form teacher in #10: email content, verification link, teacher email source, portal yes/no | S | [#10](https://github.com/LPuehringerStudent/LeoWay/issues/10) |

## Epic 4: Operations

| Task | Who | Definition of Done | Size | Issue |
|------|-----|--------------------|------|-------|
| ~~Cancel the VAO Start contract~~ (dropped: LeoWay no longer uses VAO) | Laurenz | Written notice sent; VAO removed from spec and README after it takes effect | S | [#94](https://github.com/LPuehringerStudent/LeoWay/issues/94) |
| Discord notifications for GitHub (from Sprint 2) | open | New issues and pull requests posted to the team Discord | S | [#26](https://github.com/LPuehringerStudent/LeoWay/issues/26) |

## Epic 5: Added during the sprint

Sprint 3 takes new work directly (team decision): issues opened during the sprint go onto this sprint.

| Task | Who | Definition of Done | Size | Issue |
|------|-----|--------------------|------|-------|
| Delay appeal: email draft with verification link (F07) | Ayan | Draft opens from a lateness entry; link shows only the delay; withdrawn link invalid | M | [#136](https://github.com/LPuehringerStudent/LeoWay/issues/136) |
| Connection statistics from recorded delays (F12) | David | Ranked connections from real data on production; CSV matches page; no student named | M | [#137](https://github.com/LPuehringerStudent/LeoWay/issues/137) |
| Risk level and buffer suggestion on Home (F11, baseline) | Ayan | Risk and buffer shown with "based on N recorded mornings"; accepting moves leave-by time | M | [#138](https://github.com/LPuehringerStudent/LeoWay/issues/138) |
| Route map shows the actual trip | Laurenz, David | Saved route map draws the tram/bus path; falls back to stop overview without MOTIS | S | [#141](https://github.com/LPuehringerStudent/LeoWay/issues/141) |
| Statistics line filter | David | Line filter combined with date and stop; same line in page and CSV | S | [#148](https://github.com/LPuehringerStudent/LeoWay/issues/148) |
| New frontend design (departure-board look) | Laurenz | All pages in the new design; public departures board logged out; 360 px, keyboard, Lighthouse ≥ 90 | M | [#153](https://github.com/LPuehringerStudent/LeoWay/issues/153) |
| Statistics page rework | David | Own connection preselected, plain-language headline, sortable table, weekday chart; 360 px, keyboard, Lighthouse ≥ 90 | M | [#154](https://github.com/LPuehringerStudent/LeoWay/issues/154) |
| Settings page: account, alert channels, delete account (L02, L03) | David | Account deletable from the UI on production; privacy text points to Settings; 360 px, keyboard, Lighthouse ≥ 90 | M | [#155](https://github.com/LPuehringerStudent/LeoWay/issues/155) |
| Route map UI rework | David | Route map easier to read and use; 360 px, keyboard | S | [#161](https://github.com/LPuehringerStudent/LeoWay/issues/161) |

Checks left from Sprint 2, done when the case comes up (no new issues):

- Delay warning (#63) seen on production: a route with buffer 0 on a school morning, the first real late bus, or a
  mock delay (allowed since the Sprint 2 review). **Done 2026-12-09** with a mock delay; the Discord message arrived in the channel (09:44).
- Restore test on CT 104 (#55, A13), as run locally on 2026-11-23. **Not done**, moved to Sprint 4.

---

## Order of work

```text
#117 MOTIS ──┬─> #118 credits (ship together)
             ├─> #119 way home (works on Linz AG too, switches with #117)
             ├─> #127 walk to school (HTL Leonding is a known place)
             └─> #126 address search ──> #127 walk to the home stop
#121 my lateness ──> F07 appeals in Sprint 4 (needs #10 answers)
#120 email alerts      #64 Android alarm      #26, #94 (independent)
```

#10 starts in week 1: the answers decide the appeal format for Sprint 4.

---

## Summary

Status at the end of Sprint 3 (2026-12-10). "Done Done" = the whole Definition of Done is met and the item was tested
in operation on production ([report](../../test-results/sprint3-done-done.md); mock data allowed).

| Epic | Tasks | Done Done | Done, not yet tested in operation | Moved to Sprint 4 / dropped | Focus Area |
|------|-------|-----------|----------------------------|-----------------------------|------------|
| Trips on our own data | 4 | 4 (#117, #118, #126, #127) | – | – | #93 follow-ups, L05, review feedback |
| Alerts | 3 | 2 (#119, #64) | – | 1 (#120) | F04, F05, A04, A05 |
| Towards delay appeals | 2 | 2 (#121, #10) | – | – | F07 preparation, F12 data |
| Operations | 2 | 1 (#26) | – | 1 dropped (#94) | VAO, team notifications |
| Added during the sprint | 9 | 9 (#136, #137, #138, #141, #148, #153, #154, #155, #161) | – | – | F07, F11, F12, new design, settings |
| **TOTAL** | **20 tasks** | **18** | **–** | **1 moved, 1 dropped** | |

- #10 was answered by our form teacher: any proof that the bus was late is usually enough (printout or screenshot).
  The other questions (verification link, teacher address, portal) were not needed for #136.
- #120 is merged and deployed (PRs #132, #133, #134, #139). It cannot be checked on production until the team has
  an SMTP account.
- #94 was dropped: trips and stop search run on our own MOTIS (#117), so LeoWay does not need VAO.

31 pull requests were merged from 2026-11-26 to 2026-12-10. Each was approved by a team member other than the author
and passed CI; none used an admin bypass. Besides the issues above they include the Done Done fixes #150 (verify page at
360 px), #151 (keyboard focus on the Route page) and #165 (route map stylesheet cache), and the test report #152.

| Who | Tasks |
|-----|-------|
| Laurenz | #120 (code), #121, #126, #127, #153, Done Done check and fixes (#150, #151, #152) |
| Ayan | #10, #26, #119, #136, #138 |
| David | #117, #118, #137, #141, #148, #154, #155, #161 |
| Behrang | #64 (with Laurenz: test fix and phone test); #120 (SMTP account) moved to Sprint 4; Sprint 2 review feedback (#123) |

---

## Definition of Done (Sprint 3)

- [x] **Code merged** to `main` through a pull request approved by a team member other than the author, with green CI
  (backend, frontend, authors); no admin bypass
- [ ] **Time tracked:** hours logged in the teachers' time-tracking Excel (copy in `docs/time-tracking/Sprint3/`)
- [x] **Accepted** by the product owner, then moved to **Done Done** on the board: 18 of 20 (#120 moved to Sprint 4,
  #94 dropped)
- [x] **Tests:** new logic has tests; time calculations include daylight-saving cases (CI on `main` at `6e3b2a2`:
  350 backend, 114 frontend tests)
- [x] **API docs:** `docs/api/openapi.yaml` regenerated for new endpoints (checked in CI)
- [x] **Database:** changes only through new Flyway migrations (V10–V14)
- [x] **Privacy and security:** ownership checks on every private endpoint (S02); no keys, addresses or school data
  in logs (S01; no address in the production logs or in `saved_route`, checked 2026-12-09); the public appeal link
  shows only the delay
- [x] **Frontend:** 360 px without horizontal scrolling, keyboard only, Lighthouse accessibility ≥ 90: all pages
  pass, logged out and signed in (2026-12-10; Home, Route, Lateness, Statistics and the verify page after #150 and
  #151). Signed in, axe-core (the Lighthouse accessibility engine) found no violations at 360 and 1350 px
- [x] **Tested in operation:** everything merged runs on https://leoway.lpuehringer.dev (`b6f3999`, all containers
  healthy on 2026-12-10); the Android app (#64) was tested on a real phone against production
- [ ] **Critical user flows verified end-to-end:**
  - [x] Save route → leave-by time from MOTIS on Home; with MOTIS stopped, Linz AG answers (2026-12-09)
  - [ ] Last lesson ends → way home on Home: the endpoint answers on MOTIS, but the check ran before the last lesson,
    so no connection list was seen; early end is covered by tests (A05)
  - [ ] Delay warning → Discord and email: warning on Home with a mock delay and the Discord message (2026-12-09);
    email blocked (no SMTP account, #120)
  - [x] Leave-by time on Home → phone alarm set, moved and cancelled on logout (#64, Android 14, 2026-12-10)
  - [x] Lateness entry in WebUntis → appears on My lateness with the recorded delay (entry of 2026-11-19)

---

## Key Deliverables

1. **Own trip planning:** leave-by and stop search on MOTIS with the free MVO timetables, data sources credited.
2. **Way home:** connections home after the last lesson (F05).
3. **Email alerts:** a second alert channel next to Discord (F04).
4. **My lateness:** the student's lateness record next to the recorded delays, the base for appeals (F07).
5. **Address search and walking times (review feedback):** addresses found with stops listed first, walking times
   suggested instead of typed in.

Added during the sprint:

6. **Delay appeals (F07):** an email draft for the form teacher with a verification link that shows only the delay.
7. **Statistics and risk (F11, F12):** late connections from recorded delays with filters and CSV, and a risk level
   with a buffer suggestion on Home.
8. **New design and Settings:** all pages in the departure-board look, public departures when logged out, and an
   account that students can delete themselves.

---

## Carried over to Sprint 4

| Item | Why | Status |
|------|-----|--------|
| [#120](https://github.com/LPuehringerStudent/LeoWay/issues/120) Email alerts | Merged and deployed; no SMTP account on the server yet, so no test mail. | In Progress |
| [#55](https://github.com/LPuehringerStudent/LeoWay/issues/55) Restore test on CT 104 | Passed locally (2026-11-23); not yet run on production. | Done (check open) |
| [#63](https://github.com/LPuehringerStudent/LeoWay/issues/63) Delay warning | Passed on production with a mock delay; Discord message arrived (2026-12-09). | Done |

Found during the Done Done check, no issues yet:

- Risk card (#138) says "Leave 4 min earlier" even when the leave-by time does not move.
- Statistics say "Based on 1 recorded runs" (singular missing).
- The verify page shows the logged-in navigation to teachers who are not signed in.
- Route cards briefly show the stop id before the stop name loads.
- For the school address, the nearest listed stop was 10 minutes away, not the stop in the same street.
- Empty Linz AG stop answers during an outage are cached for a day, so routes with old stop ids lose their map pins
  until the backend restarts (seen 2026-12-10).

## Decisions in Sprint 3

- New work goes straight onto the running sprint (Epic 5).
- Trip planning and stop search run on our own MOTIS, with Linz AG as fallback (#117); production uses
  `LEOWAY_TRIPS_SOURCE=motis`. VAO is dropped (#94). The specification still describes VAO in L05 and in the
  interfaces table.
- Appeals: any proof that the bus was late is enough for our form teacher (#10). LeoWay drafts the email and adds a
  verification link that shows only the delay; drafting again or withdrawing makes the old link invalid (#136).
- Address search never stores the address: picking an address only suggests stops, and only the stop is saved
  (#126, L02).
- The whole frontend moves to the departure-board design, with public departures for visitors who are not logged
  in (#153).
- Students delete their account from Settings, using the existing `DELETE /api/me` (#155, L03).

## Sprint review feedback (2026-12-10)

_Added after the review._

## Retrospective

### What went well?

### What could be improved?

### What should we do differently in Sprint 4?
