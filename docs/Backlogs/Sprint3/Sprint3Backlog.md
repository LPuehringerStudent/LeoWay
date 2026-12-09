# Sprint Backlog — Sprint 3

**Sprint Duration:** 3 weeks (2026-11-26 – 2026-12-17)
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
| Email alerts | Laurenz | Test email arrives in a real inbox; delay warnings reach every chosen channel within 60 s (A04); address encrypted, never logged | M | [#120](https://github.com/LPuehringerStudent/LeoWay/issues/120) |
| Android app with exact alarm (stretch, from Sprint 2) | Behrang | Alarm rings on a real phone and moves when the leave-by time changes (A04) | M | [#64](https://github.com/LPuehringerStudent/LeoWay/issues/64) |

## Epic 3: Towards delay appeals (Block C)

| Task | Who | Definition of Done | Size | Issue |
|------|-----|--------------------|------|-------|
| My lateness, matched with delay records | David (page), Ayan (matching) | Lateness entries of the last 30 days with the recorded delay of that morning's connection on production; another student's entry → 404 | M | [#121](https://github.com/LPuehringerStudent/LeoWay/issues/121) |
| Ask form teachers what an appeal must show | Behrang | Answers from at least one form teacher in #10: email content, verification link, teacher email source, portal yes/no | S | [#10](https://github.com/LPuehringerStudent/LeoWay/issues/10) |

## Epic 4: Operations

| Task | Who | Definition of Done | Size | Issue |
|------|-----|--------------------|------|-------|
| Cancel the VAO Start contract | Laurenz | Written notice sent; VAO removed from spec and README after it takes effect | S | [#94](https://github.com/LPuehringerStudent/LeoWay/issues/94) |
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

Checks left from Sprint 2, done when the case comes up (no new issues):

- Delay warning (#63) seen on production: a route with buffer 0 on a school morning, the first real late bus, or a
  mock delay (allowed since the Sprint 2 review)
- Restore test on CT 104 (#55, A13), as run locally on 2026-11-23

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

| Epic | Tasks | Focus Area |
|------|-------|------------|
| Trips on our own data | 4 | #93 follow-ups, L05, review feedback |
| Alerts | 3 | F04, F05, A04, A05 |
| Towards delay appeals | 2 | F07 preparation, F12 data |
| Operations | 2 | VAO, team notifications |
| Added during the sprint | 8 | F07, F11, F12, new design, settings |
| **TOTAL** | **19 tasks** | |

| Who | Tasks |
|-----|-------|
| Laurenz | #117, #120, #94, #141, #153 |
| Ayan | #119, #121 (matching), #136, #138 |
| David | #118, #121 (page), #137, #141, #148, #154, #155 |
| Behrang | #64, #10 |
| open | #26, #126, #127 |

Not in this sprint (product backlog): F06 alert rules (PB-41), ÖBB train delays (#93 follow-up 4, base for F11),
A14 release checks (PB-48, planned for the sprint before release).

---

## Definition of Done (Sprint 3)

Same as Sprint 2:

- [ ] **Code merged** to `main` through a pull request approved by a team member other than the author, with green CI
  (backend, frontend, authors); no admin bypass
- [ ] **Time tracked:** hours logged in the teachers' time-tracking Excel
- [ ] **Accepted** by the product owner, then moved to **Done Done** on the board
- [ ] **Tests:** new logic has tests; time calculations include daylight-saving cases
- [ ] **API docs:** `docs/api/openapi.yaml` regenerated for new endpoints
- [ ] **Database:** changes only through new Flyway migrations
- [ ] **Privacy and security:** ownership checks on every private endpoint (S02); no keys, addresses or school data in logs (S01)
- [ ] **Frontend:** 360 px without horizontal scrolling, keyboard only, Lighthouse accessibility ≥ 90
- [ ] **Tested in operation:** deployed and checked on production; mock data is allowed when the real case does not
  happen on its own (for example a late bus)
- [ ] **Critical user flows verified end-to-end:**
  - Save route → leave-by time from MOTIS on Home, same as before the switch
  - Last lesson ends → way home on Home; lessons end early → next connection after the new end
  - Delay warning → Discord and email, one message each
  - Lateness entry in WebUntis → appears on My lateness with the recorded delay

---

## Key Deliverables

1. **Own trip planning:** leave-by and stop search on MOTIS with the free MVO timetables, data sources credited.
2. **Way home:** connections home after the last lesson (F05).
3. **Email alerts:** a second alert channel next to Discord (F04).
4. **My lateness:** the student's lateness record next to the recorded delays, the base for appeals (F07).
5. **Address search and walking times (review feedback):** addresses found with stops listed first, walking times
   suggested instead of typed in.
