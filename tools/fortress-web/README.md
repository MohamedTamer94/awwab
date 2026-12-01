# Fortress setup page

A static Arabic page that makes Awwab the device owner over WebUSB, from Chrome/Edge on a PC or on a
second Android phone with an OTG cable. It checks the phone first (Awwab installed, no other owner, no
extra users or profiles, no accounts, showing account *kinds* only) and explains every known `dpm`
error in Arabic. Everything runs in the browser: no server, analytics or outside scripts.

- `index.html`, `app.js`: the page. `logic.js`: the rules, tested with `node --test tools/fortress-web/logic.test.mjs`.
- `adb.bundle.js`: Tango ADB (MIT), rebuilt with `bundle-src/build.sh` from pinned versions.
- `?demo` fakes a phone so the flow can be tried without a cable.

Plan and decisions: `docs/fortress-mode-plan.md`. To host it, publish this folder as-is (e.g. GitHub Pages).
