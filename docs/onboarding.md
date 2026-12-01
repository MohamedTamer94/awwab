# Onboarding

Status: implemented 2026-11-20; JVM tests pass; tested on a phone 2026-11-21 (Honor 400, Galaxy A13 32-bit).

## Flow (11 screens)

Welcome → Gender → Sitr (privacy, with what the VPN and the guard see) → How it works → Protection level →
Cooling-off → Permissions → Where are you now → Letter to self → Supports (optional) → Done.

Order matters: the level and the cooling-off are chosen *before* the permissions screen, because that screen
switches protection on.

## Rules

- Every choice is saved when it is made, and so is the current step (`onboarding_step` in the `settings` store).
  The person leaves for system settings in the middle, and a killed process must not restart at the welcome screen.
  Only `onboardingDone` waits for the last screen.
- The protection level is applied on "next", not on each tap, so trying the cards never starts a 24 h wait.
  Going back and choosing a weaker level after applying one does start the normal 24 h wait.
- The cooling-off may be changed freely while onboarding (`setInitialCoolingOff`); afterwards only lengthened.
- "Where are you now": N clean days means today is day N (`OnboardingStart.startDay`); "day one" and "rather not say" start today.
- Permissions are split into essentials (VPN, guard, admin) and recommended (always-on lock, battery, notifications).
  Skipping is allowed; Home keeps suggesting protection until it is complete.
- Fortress is only mentioned here; it is set up from Settings → Protection.
- Supports (reminders, sleep mode, partner) are optional. Sleep mode picks the installed apps from `SUGGESTED_RISKY`.
- No new ayat or hadith were added.
