# Fortress mode («وضع الحصن») — plan

Status: **decisions taken with the user on 2026-11-17 (§7). Step 1, the emulator tests, done 2026-11-18 (§8). Awwab code not changed yet.**

Fortress is an optional level above «صارم». The user makes Awwab the Android **device owner** (DO)
from a PC (or a second phone) over adb. As device owner, Awwab can block things no normal app can:
safe mode, factory reset from Settings, uninstalling Awwab, and switching the VPN off. Fortress follows
the rule every other protection follows: **leaving is always possible, never instant.** The only way
out is Awwab's own cooling-off. That exit lifts every restriction, then gives up device ownership.

What the code does today, and why it matters here:

- `AwwabAdminReceiver` is a device admin with **no policies** (`res/xml/device_admin.xml`). A device
  owner needs no `<uses-policies>` entries for user restrictions, so the file can stay empty and its
  comment ("never locks, wipes or watches") stays true.
- The cooling-off (`CoolingOffClock`) counts **uptime + boot count**, not the wall clock. So it does
  *not* depend on the date/time settings. That changes the date/time decision in §1.
- The VPN routes **only DNS** (and the known encrypted-DNS IPs). `ProtectionChecks.lockdownBreaksInternet`
  exists because "block connections without VPN" cuts the whole internet. So Fortress **cannot use
  always-on lockdown** until the full-traffic VPN exists (post-1.0 on the roadmap). See §1 and Q1.
- `DisableScreen` ends with `AwwabVpnService.stop()` + `removeActiveAdmin()`. On a device owner
  `removeActiveAdmin` is the wrong call (expect a refusal), so the exit must go through a new
  Fortress exit step (§3.4) **before** that code runs.
- Debug builds are `app.awwab.debug`. The adb command differs per build:
  - release: `dpm set-device-owner app.awwab/.protection.AwwabAdminReceiver`
  - debug: `dpm set-device-owner app.awwab.debug/app.awwab.protection.AwwabAdminReceiver`

---

## 1. Restrictions

### Apply (all reversible by Awwab, all re-applied at every boot and app start)

| Policy | Min API | Why |
|---|---|---|
| `DISALLOW_SAFE_BOOT` | 23 | Safe mode starts with no third-party apps, so no VPN and no guard. This is the biggest hole today. |
| `DISALLOW_FACTORY_RESET` | 22 | Blocks the reset in Settings, the easy one-tap escape. (It can't block recovery mode; see §4.) |
| `setUninstallBlocked(self, true)` | 21 | Awwab can't be uninstalled from the launcher, Settings, Play or adb. **Updates still work.** |
| `setAlwaysOnVpnPackage(self, lockdown = false)` | 24 | The OS keeps Awwab's VPN running and restarts it. The VPN switch in Settings is greyed out. |
| `DISALLOW_CONFIG_VPN` | 21 | No switching the VPN off, no picking another VPN app, no clearing always-on. |
| `setGlobalPrivateDnsModeOpportunistic` + `DISALLOW_CONFIG_PRIVATE_DNS` | 29 | "Private DNS = hostname" bypasses the filter. Today this is only a warning card; Fortress closes it. On API 26–28 the warning card stays. |
| `DISALLOW_ADD_USER` | 21 | A new user or guest has no VPN and no guard. That makes it a whole unfiltered phone. |
| `DISALLOW_ADD_MANAGED_PROFILE` | 26 | Work profiles (Island, Shelter, Samsung Secure Folder) are unfiltered spaces. |
| `DISALLOW_ADD_CLONE_PROFILE` | 34 | App Twin / Dual Apps run as a separate profile, outside the VPN. Decided: block it. WhatsApp now supports two numbers in one app, and setup removes the twin anyway (Q3). |
| `DISALLOW_ADD_PRIVATE_PROFILE` | 35 | Android 15 Private Space is an unfiltered hidden profile. |

Policies we set as device owner disappear when we clear device owner. Even so, the exit undoes each
one explicitly (§3.4), so a half-finished exit never relies on the OS cleaning up.

### Deliberately left out

| Policy | Why not |
|---|---|
| Always-on **lockdown** | With a DNS-only VPN, lockdown blocks all traffic, and apps in `VpnBypass` lose the network entirely. Revisit when the full-traffic VPN ships (Q1). |
| `DISALLOW_DEBUGGING_FEATURES` | Decided: leave USB/wireless debugging alone (Q4), because developers need it. As device owner, adb can't uninstall Awwab or remove it as owner. What adb *could* still do is closed separately: the boot-count hole (step 4 in §5) and a re-check of Private DNS whenever it changes. The spike lists every remaining adb route (§5 step 1). If one of them defeats the core protection, we revisit this. |
| `DISALLOW_CONFIG_DATE_TIME` | The cooling-off clock ignores wall-clock time, so this isn't needed. It would annoy travellers (manual time zones). The only things it protects are soft nudges (the sleep gate's bedtime window in `MainScaffold`/`RhythmScreen`). Q5. |
| `DISALLOW_INSTALL_UNKNOWN_SOURCES` | Awwab itself is installed and updated outside Play (GitHub, IzzyOnDroid). Blocking this would block our own updates and fixes. |
| `DISALLOW_UNINSTALL_APPS`, `DISALLOW_APPS_CONTROL` | These cover every app. `setUninstallBlocked` for Awwab alone is enough. |
| `setSystemUpdatePolicy` / blocking OTA | **Never.** Security updates come first. |
| Password, keyguard, camera, USB-file, account (`DISALLOW_MODIFY_ACCOUNTS`) restrictions | Nothing to do with the goal, and they could lock people out of their own phone. |
| `setFactoryResetProtectionPolicy`, `wipeData`, `lockNow`, `reboot` | Awwab never wipes, locks or controls the phone. |
| Network logging, security logging, `getWifiMacAddress`, anything that observes | **Sitr.** Device owner can watch; Awwab never will. The plan states this openly in the guide. |
| `DISALLOW_NETWORK_RESET` | Only if testing shows "Reset Wi-Fi, mobile & Bluetooth" clears our always-on VPN or private DNS *despite* the restrictions above. Otherwise users keep that troubleshooting tool. |
| `setPermittedAccessibilityServices` | Would break screen readers. |
| Calls, SMS, emergency, banking | Nothing in the list touches them. Banking apps keep using `VpnBypass` as today. |

**Later, not v1:** device owner can `setPackagesSuspended` other browsers and risky apps. That is
stronger than the accessibility guard's screen-closing. It is worth doing after v1, once the basics
are solid.

### What happens to the existing pieces under Fortress

- **Device-admin step**: done automatically (a device owner is an active admin).
- **VPN lock step** (`vpnLocked`): done by `setAlwaysOnVpnPackage`.
- **Guard**: still needed for in-app blocking (Shorts, Reels, browsers, risky apps). Device owner
  **can't force accessibility on**, so the guard can still be switched off. The guard's settings rules
  stay. But the core protection (VPN, uninstall, safe mode) no longer depends on it.

---

## 2. Provisioning

### 2.1 Hard prerequisites (checked by Awwab and by the PC side)

`dpm set-device-owner` from adb fails unless:

1. **No accounts on the device**, of any type. That means Google, and also Honor/Huawei ID, Mi
   account, Samsung account, and **WhatsApp/Telegram/Signal/Microsoft** (they register accounts too).
   For non-test-only admins, the OS refuses if *any* account exists.
2. **No other users or profiles**: secondary users, guest, work profile, Samsung Secure Folder,
   Xiaomi Second Space, **Dual Apps / App Twin / Dual Messenger** (often a hidden user 95/128/999),
   and Android 15 Private Space.
3. No existing device owner, and Awwab installed with the matching build (release vs debug).
4. USB debugging on, with the PC authorised.

### 2.2 Handling accounts safely (the riskiest part for normal users)

The guide runs as a checklist **inside Awwab, before the PC step**:

1. **"Do you know your Google password?"** Awwab asks the user to prove it *before* removing anything:
   sign in on the PC at accounts.google.com, and have the 2-step phone or backup codes at hand. Many
   users don't know their password. For them, removing the account means losing the Play Store, so
   **the guide stops here** and suggests recovering the account first.
2. Back up first: a WhatsApp chat backup (Drive or local) and photos. Removing an account from the
   phone doesn't delete cloud data, but the user should feel safe.
3. Awwab lists **account types only** ("Google ×1, WhatsApp ×1, Honor ×1"), never names or emails.
   Each comes with a button to the right Settings → Accounts page.
4. Removing Honor ID / Mi account / Samsung account asks for that account's password, and may turn off
   Find My Device. The guide says this up front.
5. **Rejected trick:** freezing account apps with `pm disable-user` instead of removing accounts.
   AccountManager can *delete* accounts whose authenticator disappears, so it is unpredictable and
   could lose data silently.
6. After provisioning succeeds, Awwab shows "re-add your accounts" with the same list and a check that
   turns green per type.

The whole window (accounts removed → device owner → accounts re-added) should take ~10 minutes.
Accounts are removed **only after** the PC is connected and authorised, so the window is short.

### 2.3 Other users and profiles

Awwab detects them (`UserManager.getUserProfiles()`, plus the PC side's `pm list users`) and explains
each one in Arabic. **Removing Secure Folder, Second Space or App Twin deletes the data inside them.**
The guide says this in bold, and the user can stop there (Q3).

### 2.4 OEM quirks

| OEM | Quirk | Guide step |
|---|---|---|
| **Honor / Huawei** (MagicOS, EMUI) | Needs "Allow ADB debugging in charge-only mode". App Twin and PrivateSpace are separate users. USB mode must allow file transfer on some builds. Huawei HarmonyOS NEXT can't run APKs at all (out of scope). | Toggle steps with screenshots. Remove App Twin and PrivateSpace. **Verify on a spare Honor first; we don't know yet whether MagicOS blocks `dpm`.** |
| **Xiaomi / Redmi / POCO** (MIUI, HyperOS) | `dpm` needs **"USB debugging (Security settings)"**. That toggle needs a Mi account and a SIM to turn on, but provisioning needs no accounts. Expected order: turn the toggle on while signed in → sign out of Mi account → provision → sign back in. **To verify** that the toggle survives sign-out. Second Space and Dual Apps (user 999) must go. | A separate path in the guide. |
| **Samsung** (One UI) | **Auto Blocker** (One UI 6+) blocks USB commands, so it must be turned off for the setup and back on afterwards. Secure Folder (user 150) and Dual Messenger (user 95) are profiles. Removing the Samsung account asks for its password. | Steps plus a warning about Secure Folder data. |
| Pixel / AOSP / Motorola / Nokia | Standard. | Base guide. |
| Oppo / Realme / Vivo | "Disable permission monitoring" or similar can be needed for adb. | Collect as users report it. Not tested in v1. |

### 2.5 Android versions (minSdk 26, target 36)

- 26–28: no `DISALLOW_CONFIG_PRIVATE_DNS`. Clone and private profiles don't exist. Fortress still
  offers safe mode, factory reset, uninstall and VPN protection.
- 29+: private DNS control.
- 34+: clone-profile restriction. 35+: private-space restriction.
- `clearDeviceOwnerApp` has been deprecated since API 26 but still works for the owner itself. **The
  first spike verifies it on API 36**, because the whole exit depends on it. **Rule (Q6): Fortress is
  offered only on Android versions where the spike proved the exit works.** We never ship a wall the
  user can't leave through the app.
- Each restriction is applied inside `if (SDK_INT >= x)` and recorded in a per-API table
  (`FortressPolicy`) that is unit-tested.

### 2.6 The PC side — recommendation: a web page using WebUSB, with a plain adb guide as fallback

| Option | Pros | Cons |
|---|---|---|
| Plain adb guide | Nothing to host; transparent | Download platform-tools, terminal, Windows drivers. Most users will fail. |
| Helper script (.bat/.sh with platform-tools) | One click | SmartScreen and antivirus warnings, drivers, three OSes to maintain, still a download. |
| **WebUSB page** (Chrome/Edge, built on `@yume-chan/adb` / Tango, MIT) | Nothing to install. Arabic UI. It can **check accounts and users, run the command, and explain errors in Arabic**. It also works from **a second Android phone with Chrome and an OTG cable**, which matters because many users have no PC. Adds 0 bytes to the APK. | Needs Chromium. On Windows, some OEMs need a WinUSB driver, or a running `adb server` grabs the device (the page tells the user to close it). Needs hosting (GitHub Pages). |

The page does everything locally: no analytics, no server, and the code lives in the repo
(`tools/fortress-web/`). It shows only account *types*. The written adb guide (same steps, copyable
commands) sits on the same page as the fallback.

**Not now, but possible later:** Awwab provisioning *itself* on Android 11+ through Wireless debugging
(the trick LADB and Shizuku use: pair with its own adbd over localhost). No PC, no second phone. Cost:
an adb client with TLS pairing in the APK (a few MB with Conscrypt). Decided (Q2): ship the web page
first, see where real users get stuck, then decide on this.

### 2.7 QR / NFC provisioning — recommendation: don't offer it in v1

It needs a factory reset, a downloadable APK URL with a checksum (114 MB during setup), and extra
activities (`GET_PROVISIONING_MODE`, `ADMIN_POLICY_COMPLIANCE`). The upside: it avoids removing
accounts, and suits a brand-new phone. Existing users would never wipe their phone for this. Keep it as
a possible later "setting up a new phone" path.

---

## 3. In-app flow

### 3.1 Where it lives

Settings → Protection: «أساسي / موصى به / صارم» gets a fourth card above «صارم»: **«الحصن»**. Its
subtitle: "حماية لا يمكن تجاوزها من إعدادات الهاتف، تُفعَّل مرة واحدة من حاسوب". The card is
different from the others:

- It is **not a click-to-apply level**. Tapping opens an explainer: what it blocks, what it never
  touches (calls, banking, updates, your data), what it can't stop (§4), and how to leave
  (cooling-off).
- It requires **«صارم» already applied** and the core three on (`ProtectionChecks.isProtected`).
  Fortress hardens an existing setup; it doesn't replace it.
- Choosing Fortress doesn't change the in-app protection settings. `ProtectionLevels` gains a
  `fortress` flag shown alongside the level, not a fifth `Level` row.

### 3.2 Before provisioning (the «تجهيز» checklist, live like `ProtectionSetupContent`)

1. Strict level and core protection on.
2. Awwab is the release build the PC page expects (shows the exact command for this build).
3. Password readiness (§2.2 step 1). The user taps "أعرف كلمة المرور" for each account type.
4. Backup reminder (tick).
5. Extra users and profiles: none (live check).
6. OEM toggles (Xiaomi Security settings, Samsung Auto Blocker, Honor charge-only adb).
7. USB debugging on (live check: `Settings.Global.ADB_ENABLED`).
8. "Connect to the PC/phone now": a link and a short code to open the web page.
9. Accounts: none (live check that re-reads while the user removes them).

Awwab stays open on a "waiting for the PC…" screen. It watches `isDeviceOwnerApp()` and listens for
`ACTION_DEVICE_OWNER_CHANGED` (API 26) and `DeviceAdminReceiver.onEnabled`.

### 3.3 After provisioning

When device owner is detected, `Fortress.apply()` runs and verifies each policy by reading it back
(`getUserRestrictions`, `getAlwaysOnVpnPackage`, `isUninstallBlocked`). The screen then shows:

- a green list of what is now active;
- "re-add your accounts" (§2.2 step 6);
- "you can turn USB debugging off now" (a suggestion, not enforced; some banking apps refuse to run
  with it on);
- a note that Android now says "this device is managed by your organization" in Quick Settings and
  Settings, and possibly on the lock screen. **We don't set an organization name**, so nothing on the
  lock screen says "Awwab" (sitr).

`Fortress.ensure()` re-applies everything (idempotent) on boot (`BootReceiver`), on
`MY_PACKAGE_REPLACED`, in the VPN's 10-minute checkpoint loop, and on app resume. If device owner
disappears without our exit (an OEM update, a bug), Awwab shows a calm notification:
"الحصن توقف — الحماية العادية ما زالت تعمل" with a link to set it up again.

**Source of truth:** `DevicePolicyManager.isDeviceOwnerApp()`, not DataStore. If DataStore is
corrupted or empty (`ProtectionRepository` falls back to `emptyPreferences()`), we **stay** in
Fortress. The only path out is a completed cooling-off request.

### 3.4 Leaving: always through the cooling-off

Two exits, both on the existing `DisableContent` screen (the letter, the voice note, the partner alert
if on, cancel at any moment):

- **"Leave Fortress, keep protection"**: back to «صارم».
- **"Turn protection off"** (existing): leaves Fortress first, as part of it.

Both use `settings.coolingOffHours` and the same `DisableRequest`. A new field `target`
(`FORTRESS_ONLY` | `ALL`) is stored with the request, so the countdown can't be restarted shorter.

**Exit as a persisted, resumable state machine** (`FortressExit`, state in DataStore and mirrored in a
plain file in `noBackupFilesDir`):

```
ON ──confirmDisable ok──▶ EXITING ─▶ (1) setAlwaysOnVpnPackage(null)
                                      (2) clearUserRestriction × each (incl. CONFIG_VPN, PRIVATE_DNS)
                                      (3) setUninstallBlocked(self, false)
                                      (4) clearDeviceOwnerApp(pkg), then removeActiveAdmin   ◀── last
                                      (5) [ALL only] stop VPN, mark inactive (existing code path)
                               ──▶ OFF
```

- Each step is idempotent and checked by reading it back. **If anything throws**, the state stays
  `EXITING` and the screen shows "إكمال الخروج". Retrying is offered immediately, plus on every app
  start and boot. A request that has reached `EXITING` never needs a new wait.
- **The order is chosen so a failure half-way is harmless.** Restrictions are lifted *before* device
  owner is dropped. The worst stuck state is "device owner with no restrictions", which behaves like
  normal protection. The reverse order could leave restrictions with no app able to lift them.
- `removeActiveAdmin` runs only *after* device owner is cleared: the emulator tests showed that clearing
  device owner leaves plain admin status behind (§8).
- The exit code lives in a small activity with **no GeckoView or ML dependencies** (its own process,
  like `:browser`). A crash elsewhere in the app then can't block leaving.
- If `clearDeviceOwnerApp` itself keeps failing on some device, the escape is an app update with a fix.
  Updates are never blocked (§1). The final fallback is a recovery-mode reset (§4).

---

## 4. Risks and recovery

### Lock-out and bricking scenarios

| Scenario | Effect | Mitigation |
|---|---|---|
| Awwab crashes at start | Can't reach the exit | Exit lives in a minimal separate process (§3.4). Updates still install. Crash-loop tests in CI. |
| VPN breaks DNS (bad blocklist, upstream down) | No internet, and the VPN can't be switched off | A health watchdog in the VPN: after N upstream failures, switch to the fallback resolvers and notify. Updates can still be installed from a file (USB/Bluetooth/SD). **No instant "off" button.** That would break the core rule. |
| Captive portal Wi-Fi | Login page may not resolve | Allowlist captive-portal probe domains. Test at a café. |
| Lost release signing key | Fortress users can't receive updates | They can still leave via cooling-off, then reinstall. **Key custody is part of the release gate.** |
| Renaming `AwwabAdminReceiver` or the package | Device owner breaks or is orphaned | A unit test pins the component name. Code comment: never rename. |
| OEM update drops device owner or resets a policy | Protection quietly weaker | `ensure()` at boot and after updates, plus the "الحصن توقف" notification. |
| OS update in general | Device owner survives OTAs on AOSP | We never block updates. Test one OTA on the spare phone if possible. |
| Phone sold or repaired | Repair shops reset via recovery anyway | The guide says: leave Fortress first. |
| User forgets Google password after removing the account | Loses Play until recovery | §2.2 step 1 blocks the flow until the password is proven. |
| Data in Secure Folder / App Twin | Deleted by removing the profile | Bold warning and a stop point (§2.3). |

### Play Protect, warnings and distribution

- Sideloaded apps with VPN + accessibility + device admin can draw Play Protect warnings at install.
  Device owner adds a "managed device" notice but no extra install warning. Play Protect can't remove
  a device-owner app; it can only warn. That is a reason for honesty in the guide.
- Android developer verification (sideloading from verified developers, rolling out from 2026) affects
  installs and updates in general, not Fortress specifically. It is already tracked for release.
- Some regions' "enhanced fraud protection" blocks sideloaded apps that request accessibility. It
  isn't known to apply in Egypt; we watch for it.
- Google sign-in on a device-owner phone: re-adding accounts should work (other device-owner apps like
  OwnDroid and Dhizuku do this). **To verify in the spike.**

### What device owner still can't prevent (said plainly in the in-app explainer)

- **Factory reset from recovery mode** (hardware buttons). It wipes everything, and Google FRP then asks
  for the previous account. This is the hard floor, and it is also the emergency exit if everything
  else fails.
- Flashing the phone with an unlocked bootloader (possible on Xiaomi, not on recent Honor or Samsung
  US).
- Switching off the accessibility guard. In-app filtering (Shorts, Reels, browsers) can still be turned
  off; the core VPN and uninstall protection can't.
- Apps that bring their own DNS or encryption past our DNS-only filter, until the full-traffic VPN
  exists.
- Other devices, other SIMs, content already saved on the phone, messages people send.
- And the real point: **Fortress is a fence, not a cure.** The explainer leads with the recovery
  tools, not the walls.

---

## 5. Implementation plan

Each step is its own commit. Steps 1–2 come before any UI.

1. **Spike on emulators (API 26, 29, 34, 35, 36, Google Play images)**, as a throwaway debug screen.
   Answer: does `clearDeviceOwnerApp` work on API 36; are restrictions and uninstall-block cleared
   automatically on clearing; does network reset clear always-on VPN under `DISALLOW_CONFIG_VPN`; does
   adding a Google account after provisioning work; what exactly appears on the lock screen; how do
   clone and private profiles behave. Then the **adb routes**, with debugging left on: try
   `appops set <pkg> ACTIVATE_VPN ignore`, `settings put global private_dns_mode hostname`,
   `settings put global boot_count`, `pm create-user`, `pm disable-user` / `pm suspend` on Awwab, and
   `am force-stop`. Each one must be harmless or self-healing. Write the findings into this doc.
2. **`protection/Fortress.kt`**:
   - `FortressPolicy`: the per-API restriction table; pure, unit-tested.
   - `Fortress.apply()`, `ensure()`, `verify()`, `status()`.
   - A `DpmGateway` interface over `DevicePolicyManager`, so the logic is testable with a fake.
3. **`protection/FortressExit.kt`**: the state machine from §3.4 with persisted state. Unit tests for
   every "throws at step k, then resumes" case.
4. **`ProtectionRepository`** / **`CoolingOffClock`**: add `target` to `DisableRequest`. Keep the
   existing keys, so current requests migrate as `ALL`. **Also close the boot-count hole, which exists
   today without Fortress too.** `advance()` counts the whole uptime whenever `bootCount` changes. So
   `adb shell settings put global boot_count 999` adds the entire uptime since boot (often days) and
   skips the wait. The fix is to treat a boot as real only when uptime went backwards:
   `gained = if (elapsedMs >= r.elapsedMs) elapsedMs - r.elapsedMs else elapsedMs`. A genuine reboot
   with long uptime since is then undercounted, which only makes the wait longer, the safe direction.
   Add a unit test for it. `InAppRepository` uses the same clock, so the fix covers it too.
5. **`ui/protection/DisableScreen.kt`**: route confirm through `FortressExit` when device owner. Add
   the "leave Fortress only" entry. Add the `EXITING` resume UI. Move the exit into the minimal-process
   activity.
6. **`protection/ProtectionChecks.kt`**: add `deviceOwner`, `accounts` (types/counts),
   `extraUsers`, `adbEnabled`. Read accounts with `AccountManager.getAccounts()`; no new permission is
   needed for the visibility we use. Mark admin and VPN-lock done under device owner.
7. **`AwwabAdminReceiver.kt`**: `onEnabled` / `onDisabled`, plus `ACTION_DEVICE_OWNER_CHANGED`. Manifest:
   add the action. Keep `device_admin.xml` empty.
8. **`BootReceiver.kt`**, **`AwwabVpnService.kt`** (checkpoint loop): call `Fortress.ensure()`. Add the
   DNS health watchdog.
9. **UI**: `ui/protection/FortressScreen.kt` (explainer → checklist → waiting → done) and the level card
   in `protection/InAppScreen.kt` / settings. Arabic strings with the `_m`/`_f` gender pairs. OEM
   branches keyed on `Build.MANUFACTURER`.
10. **`app/src/debug/AndroidManifest.xml`**: `android:testOnly="true"` for debug builds only, so
    `adb shell dpm remove-active-admin` works as a testing escape hatch. Release builds must never be
    test-only.
11. **`tools/fortress-web/`**: a static Arabic RTL page using `@yume-chan/adb` (pinned versions). It
    checks accounts and users, runs `dpm`, maps errors to Arabic, and includes the plain-adb fallback.
    Deployed to GitHub Pages.
12. Docs and release notes. The guard keeps its rules.

### Testing safely

- **Emulators first, for everything.** A fresh AVD has no accounts, so `dpm` works straight away. To
  test the account flow, use a Google Play image signed in with a throwaway test account.
- Then **the user's Samsung** (approved by the user). Xiaomi, Oppo and others ship with
  their steps marked «تجريبي» until users confirm them.
- **The Honor is the user's daily phone.** Device owner on it needs all accounts removed, so it is
  tested last, only with the user's OK, at a time they choose. Debug build only (test-only, so adb can
  remove it), following `awwab-phone-testing-etiquette`.
- Unit tests: `FortressPolicy`, `FortressExit` (failure at each step), `DisableRequest` migration.
  Instrumented test on emulators: provision with `dpm` → apply → verify → cooling-off with a 0-hour debug
  setting → exit → verify everything is cleared and Awwab can be uninstalled.

---

## 6. Size

The APK grows by only a few KB (Kotlin and strings). The PC side is a web page. The one size-costly
option is self-provisioning over wireless debugging (Q2), so it is deferred.

---

## 7. Decisions (with the user, 2026-11-17)

1. **Lockdown:** no. The VPN is always-on without lockdown until the full-traffic VPN exists.
2. **PC side:** the WebUSB page (also works from a second phone over OTG) plus the plain adb guide.
   Self-setup over Wireless debugging is decided after real users try the page.
3. **Dual apps:** blocked (`DISALLOW_ADD_CLONE_PROFILE`). WhatsApp now supports two numbers in one
   app, and setup removes the twin anyway.
4. **USB debugging:** left alone, because developers need it. The adb routes that matter are closed
   one by one instead (boot-count fix, Private DNS re-check, spike checklist).
5. **Date/time:** not locked.
6. **If the exit doesn't work on an Android version:** Fortress isn't offered on that version.
7. **Test phones:** emulators, then the user's Samsung (approved for testing, accounts removed temporarily), and the Honor last,
   only with the user's OK. Other brands ship marked «تجريبي».

---

## 8. Step 1 findings: emulator tests (2026-11-18)

Tested on Google emulator images for **Android 16 (API 36, with Play), 14 (API 34) and 8.0 (API 26)**.
The test app is a 0.9 MB standalone app (`app.fortress.spike`) with an admin receiver, a DNS-only VPN
like Awwab's, and a receiver that runs commands sent over adb. It lives outside the repo, in
`/mnt/data/video-downloads/_output_/awwab_output/android-emulators/` (with `run-spike.sh`). Awwab's
own debug build was also made device owner on Android 16, with today's code and its empty
`device_admin.xml`.

**Works on all three versions**
- `dpm set-device-owner` from adb, with the existing receiver and no policies.
- Every restriction in §1 applies (each one from its minimum API). The read-back matches.
- `setAlwaysOnVpnPackage(self, lockdown = false)` as device owner **grants VPN consent by itself**
  (`VpnService.prepare() == null`) and Android starts the VPN at once, with no dialog.
- **Leaving works:** the ordered exit (always-on off → clear each restriction → unblock uninstall →
  `clearDeviceOwnerApp`) succeeds on 36, 34 and 26. Afterwards the app can be uninstalled.
- Rule from §2.5 met: Fortress can be offered on every version we support.

**What Android cleans up by itself when device owner is cleared (tested on 36)**
- Restrictions and the uninstall block: cleared automatically.
- **Not cleared: the always-on VPN setting** (`always_on_vpn_app` stays). The exit clears it
  explicitly (step 1).
- **Correction (found when testing Awwab itself, API 36):** the plain admin status *and the VPN consent*
  also disappear, a few seconds after ownership is cleared. (The first reading was taken too early.)
  So "leave Fortress, keep protection" can't keep them silently: after the exit, Awwab restarts the VPN
  if Android still allows it, then opens the normal protection-setup screen for the two taps.
- Right after the exit, `pm uninstall` can fail for a few seconds while DPM settles. Awwab should
  confirm `isDeviceOwnerApp() == false` and `isAdminActive() == false` before saying "done".

**adb, with debugging left on (decision Q4)**

| Attempt | Result |
|---|---|
| `pm uninstall` (with or without `--user 0`) | Blocked (`DELETE_FAILED_DEVICE_POLICY_MANAGER` / `OWNER_BLOCKED`) |
| `pm disable-user` | Blocked ("protected package") |
| `pm suspend` | No effect |
| `pm clear` | Blocked |
| `dpm remove-active-admin` | Blocked (not a test-only app) |
| `pm create-user` | Blocked by `DISALLOW_ADD_USER` (it worked before the restriction) |
| `pm set-user-restriction` | Blocked |
| `settings put global private_dns_mode hostname` | Ignored on 34 and 36 (stays `opportunistic`). Android 8 has no Private DNS. |
| `appops set … ACTIVATE_VPN ignore` | Accepted, but the VPN **stays up** (34, 36, 26) |
| `am force-stop` | 34/36: VPN stays or comes back at once. **26: VPN stays down** until something restarts it. |
| `settings put global boot_count 99` | **Accepted on all versions.** It confirms the cooling-off hole (§5 step 4). |

So leaving debugging on is safe for the core protection. Two follow-ups:
1. The boot-count fix (§5 step 4) is required. It is a real hole today, without Fortress too.
2. On older Android (seen on 8.0; 9–10 not tested), a force-stop from adb leaves the VPN down. Settings'
   own "Force stop" is disabled for admin apps, so this needs a PC. Mitigation: `Fortress.ensure()`
   restarts the VPN from every Awwab wake-up (boot, alarms, the guard's events). Expect minutes of
   gap, not days.

**Other observations**
- On the lock screen and in Quick Settings, Android shows only **"This device belongs to your
  organization"**. Awwab's name doesn't appear (sitr holds).
- Right after a phone's *first* boot, `set-device-owner` can fail with "already some accounts" while
  `dumpsys account` shows 0. It works ~30 s later. The setup page should retry for a minute before
  showing the accounts help.
- Awwab's arm64-only debug build runs on the Android 16 x86_64 image (ARM translation). Android 8.0
  images have no ARM translation, so testing Awwab itself on 8.0 needs an emulator-only build with
  `x86_64` added to `abiFilters`. Don't use that build for release.

**Still to test** (needs Awwab's own code, or the Samsung): removing and re-adding a Google
account on a device-owner phone (Play image), whether network reset clears always-on under
`DISALLOW_CONFIG_VPN`, the safe-mode and factory-reset UIs actually greyed out, and the OEM steps
(Samsung).

### Testing Awwab's own build (2026-11-18, Android 16 emulator)

- Becoming owner applies Fortress by itself, with no app opened: `onEnabled` waits for ownership,
  because Android sends "admin enabled" a moment before ownership is recorded. A freshly installed app
  that was never opened is in Android's *stopped* state and gets no broadcasts, but a real user will
  have opened Awwab long before. The Fortress page and app start apply it too, as a fallback.
- The Fortress page in both states, the disable screen's «اخرج من الحصن», and the move to the setup
  screen afterwards all work. The finished wait was seeded in the app's DataStore on the emulator, so
  no change to the app was needed.
- Not built yet: the WebUSB setup page (`tools/fortress-web/`), the DNS health watchdog, and the
  debug-only test-only manifest. The last one is skipped on purpose: `android:testOnly` makes every
  debug install need `adb install -t`, which would break other sessions' install commands for the
  user's phone.

### Setup from the phone itself, and a real Samsung (2026-11-18)

- **Wireless-debugging self-setup** (Android 11+, no PC) is built: Awwab pairs with its own adbd (the
  user types the code into Awwab's notification, so Settings' code dialog stays open), checks accounts,
  extra spaces and any other owner, runs `dpm`, then deletes its adb key. It vendors LibADB Android
  (GPL-3.0-or-later OR Apache-2.0), with key export through the public `SSLSockets` API and HKDF and
  AES-GCM from the platform, plus native SPAKE2 (BoringSSL, LGPL-3.0, 29 KB per ABI) from JitPack,
  limited to that one group. A pure-Java SPAKE2 port was tried first: real adbd rejects its message.
- **Tested on a Samsung Galaxy A13 (SM-A137F, Android 14 / One UI 6.1, 32-bit Android), with the
  arm32 build:** pairing, setup, all 7 restrictions, always-on VPN and blocked uninstall all worked.
  Leaving through «اخرج من الحصن» cleared everything.
- **Guard fix:** after leaving, Android asks for VPN consent again. Samsung's consent dialog cuts the
  label short ("أوّا…"), so the Guard took it for another VPN app and closed it. It now also recognises
  Awwab by package name.
- **For the guide:**
  - Removing ~60 accounts by hand is tedious, and the user said so. WhatsApp (Business) re-adds its
    account by itself, so remove accounts last, right before setup.
  - Instagram's account can't be removed in Settings, or by clearing its data; only uninstalling
    Instagram removes it, and the count takes a few seconds to drop.
  - A failed `dpm` leaves the app as a plain admin.
- Not tested yet: Honor (MagicOS), Xiaomi, and the WebUSB page over a real cable (the Samsung's USB
  debugging was unreliable, which is why the wireless path was built).
