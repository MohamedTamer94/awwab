# «لحظة», the urge routine

Status: implemented 2026-11-21, unit-tested; tested on a phone 2026-11-21 (Honor 400, Galaxy A13 32-bit).

## Flow

STOP (refuge + rating) → NAME (trigger, feelings, place) → MOVE (get up, wudu) → SURF (3 min of
breathing) → TAPE (play it forward) → ANCHOR (one rotating text + dua) → RERATE.

- **Strong urges (8 and up) move first.** The order becomes STOP → MOVE → SURF → NAME → … because
  reading chips at 9/10 delays the step that actually helps (getting up).
- **Pass rule** (`UrgeLogic.passed`): the end rating is 3 or lower, or it fell by 4 or more, or it
  is 4 or lower and fell at all. Otherwise SECOND, worded "still strong" at 6 and up, "still here" below.
- **SECOND** offers extra steps. Choosing one opens AWAY, a timed pause (5–15 min, measured on
  the wall clock so it survives the screen turning off), then RERATE. "Ride the wave again" goes
  SURF → RERATE without the reading.
- **Night** is the person's sleep window, whether or not sleep mode is on. At night MOVE says to leave
  the room, not to "go where people are", and SECOND offers phone away, bedtime adhkar, prayer and Quran
  instead of going out or calling. DONE offers sleep mode.
- **What helped** is stored as `UrgeEntry.helper` (a new journal column; older lines decode with
  none). Options are ranked by how often each ended in a passed urge, and one that worked twice is named.
- **Trigger prefill:** the guard's block page opens «لحظة» with `IMAGE`, the bed nudge with `PHONE_IN_BED`.
- **Follow-up:** DONE has a "remind me in half an hour" switch, on by day and off at night. The alarm is
  inexact, the notification text is hidden on the lock screen, and it is skipped if «لحظة» was opened again since.
- The screen stays on through the routine, except during AWAY and DONE. Closing mid-routine asks once.

## Content to review

New wording that touches religious practice (no new ayat or hadith text): «اقرأ أذكار النوم وآية الكرسي»
and «ونم على طهارة». The content reviewer should check both before release.
