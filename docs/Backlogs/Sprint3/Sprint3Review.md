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

## Demo (about 10 minutes)

Laurenz presents for the team (one presenter keeps the demo short). Production site, Laurenz's account (it has routes
and a timetable).

| # | Show | Issues | Built by |
| --- | --- | --- | --- |
| 1 | Logged out: Home with the live departures board in the new design | #153 | Laurenz |
| 2 | Privacy page: data sources credited (MVO, Linz AG, OpenStreetMap) | #118 | David |
| 3 | Log in. Home: leave-by time from our own MOTIS, risk level and buffer suggestion | #117, #138 | David, Ayan |
| 4 | Route: search a street, stops first, walking time suggested; route map with the real trip path | #126, #127, #141, #161 | Laurenz, David |
| 5 | My lateness: entry next to the recorded delay; draft the appeal email, open the verification link in a private window | #121, #136 | Laurenz, David, Ayan |
| 6 | Statistics: own connection preselected, sort, line filter, CSV | #137, #148, #154 | David |
| 7 | Settings: alert channels; open "Delete account…" and **cancel** | #155 | David |
| 8 | Android app on the phone: alarm set to the leave-by time | #64 | Behrang, Laurenz |
| 9 | Discord: delay warning message (mock delay) and GitHub notifications | #63, #26 | Ayan |

Way home after the last lesson (#119, Ayan) only shows around the last lesson; mention it, don't demo it.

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
