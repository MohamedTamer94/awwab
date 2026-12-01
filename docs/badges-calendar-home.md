# Badges, calendar, lessons page, Home and Journey redesign

Status: implemented 2026-11-20, unit-tested; tested on a phone 2026-11-21 (Honor 400, Galaxy A13 32-bit).

- **Badges** (`badges/Badges.kt`, `ui/badges/BadgeUi.kt`): a list of badges, each earned when a value reaches a target.
  Values only grow (best streak, totals, counts) and earned badges are stored in the `badges` DataStore, so a slip never removes one.
  Ladders have no last rung: streak goes 1 → 1000 days, and new rungs are added by appending to `Badges.all`.
  New badges show a small celebration (medal pop, confetti, haptic), at most three at a time, only on the main tabs.
- **Garden never stops at 40**: the main tree keeps spreading, a grove grows from day 60, a stream from day 90, and more trees at 180, 365 and 730 days (`GardenStage`).
- **Calendar** (`data/CalendarMath.kt`): clean and slip days plus fasts, Duha, forty-day steps, check-ins and urges held.
- **Lessons** have their own page (`ui/journey/LessonsPage.kt`), reached from a card in the Journey tab.
- **Chain map and usage** (`journal/JournalStats.kt`): hour histogram, trigger/place/feeling bars, 7-day usage chart, per-app bars.
- **Home** scrolls: the garden has fixed proportions (it was squeezed when cards stacked), the urge button stays pinned.

## Later changes (2026-11-20)
- **Palms removed** from the garden; tasbeeh is a plain counter (stored under the old `palms` key).
- **Garden** follows the real clock (`DayCycle`), has a paper-cut style (default) and a classic one (debug switch), lanterns for fasts, light rays for Duha, stepping stones for lessons, butterflies, petals, and rain on a slip day. A slip pauses growth and brings rain; it never shrinks or resets the garden (decision).
- **Garden page** (tap the garden on Home): wide scene, tap to hide/show the card.
- **Home** shows today's items on a timeline rail, each card with its own shape; the suggestions card offers one unused feature at a time (snoozed 7 days).
- **Calendar** colours whole days as a streak ribbon; gold on streak-badge days.
- **Debug panel** on Home (debug builds only) jumps to any stage, style or hour.
