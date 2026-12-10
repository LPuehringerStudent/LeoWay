# Sprint 3 Review — plan

**Date:** 2026-12-10 · **Board:** [Sprint3](https://github.com/users/LPuehringerStudent/projects/16) ·
**Backlog:** [Sprint3Backlog.md](Sprint3Backlog.md) · **Test report:** [sprint3-done-done.md](../../test-results/sprint3-done-done.md)

## Result in one line

18 of 20 tasks Done Done (tested in operation on https://leoway.lpuehringer.dev), #120 email alerts moved to Sprint 4
(no SMTP account), #94 VAO dropped (own MOTIS instead). 31 pull requests, each approved by another team member, no
admin bypass.

## What we did with the Sprint 2 feedback

| Feedback | Answer |
| --- | --- |
| Estimate the walking times | Route editor suggests walking times to the home stop and from the school stop (#127) |
| Search addresses, stops first | Street search lists stops first, then addresses; only the stop is saved, never the address (#126, L02) |
| Done Done = tested in operation | Every item checked on production, with mock data where needed (late bus for #63, risk history for #138); see the test report |

## Demo (about 12 minutes)

Each person shows what they built. Use the production site; Laurenz's account has routes and a timetable.

| # | Who | Show | Issues |
| --- | --- | --- | --- |
| 1 | Laurenz | Logged out: Home with the live departures board in the new design; Connect WebUntis | #153 |
| 2 | David | Privacy page: data sources credited (MVO, Linz AG, OpenStreetMap) | #118 |
| 3 | Laurenz | Log in. Home: leave-by time calculated on our own MOTIS | #117 |
| 4 | Ayan | Home: risk level and buffer suggestion; way home card (only shown around the last lesson, otherwise explain) | #138, #119 |
| 5 | Laurenz | Route: search a street, stops first, pick one, walking time suggested | #126, #127 |
| 6 | David | Route map: real trip path on the dark map, trip steps beside it | #141, #161 |
| 7 | Laurenz, Ayan | My lateness: entry next to the recorded delay; draft the appeal email, open the verification link in a private window (shows only the delay) | #121, #136 |
| 8 | David | Statistics: own connection preselected, sort, line filter, CSV | #137, #148, #154 |
| 9 | David | Settings: alert channels; open "Delete account…" and **cancel** | #155 |
| 10 | Behrang | Android app on the phone: leave-by alarm set from Home, alarm notification | #64 |
| 11 | Ayan | Discord: delay warning message (#63) and GitHub notifications in the team channel | #63, #26 |

## Before the review (checklist)

- [ ] Production healthy: `curl https://leoway.lpuehringer.dev/api/health/feeds` shows `linz-ag` `OK`
- [ ] Route page shows stop names and map pins (if it shows "Stop 6050…", ask Laurenz to restart the backend; see
      known issues)
- [ ] Logged in on the demo laptop; a private window ready for the verification link
- [ ] One active appeal exists for step 7 (otherwise "Draft again" creates a fresh link)
- [ ] Phone: LeoWay app installed and logged in, notifications allowed (the test build is logged out after the test)
- [ ] Discord channel open with the 2026-12-09 delay warning
- [ ] No deploy during the demo: nothing merged to `main` in the last 10 minutes before the review

## Not done / known issues

- #120 email alerts: code merged and deployed, but no SMTP account yet, so no test mail. **Question for the
  teachers:** can the school provide an SMTP account or sender address?
- Restore test on CT 104 (#55, A13) still to run on production.
- Empty Linz AG stop answers during an outage are cached for a day (seen today; restart fixed it). To fix in Sprint 4.
- Smaller findings from the Done Done check: risk card wording "Leave 4 min earlier", "1 recorded runs", logged-in
  navigation on the verify page, stop id shown briefly on route cards, nearest stop for the school address.
- Android app: reboot, lock-screen view and other Android versions not tested yet; no CI build for the Android module.

## After the review

- Add the teachers' feedback and the retrospective to [Sprint3Backlog.md](Sprint3Backlog.md)
- Time tracking copy to `docs/time-tracking/Sprint3/`
- Sprint 4 planning: board, milestone, carry-overs (#120, #55, stop cache)
