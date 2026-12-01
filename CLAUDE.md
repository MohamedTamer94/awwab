# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

It is a map, not a replacement for the code: read the relevant source before changing anything.

## Purpose

Awwab (أوّاب) is a free, GPL-3.0 Android app with two halves:

- **Protection** blocks explicit content across the phone. It does this through a DNS-filter VPN, an accessibility "guard" that closes screens and blocks searches, Shorts, Reels and apps, a filtered built-in browser and an optional device-owner mode called Fortress.
- **Recovery** supports quitting porn in an Islamic, shame-free way. It includes a growing garden for clean days, an urge routine, a "slipped" flow that starts with mercy, check-ins, a journal with insights, lessons, sleep mode and a trusted partner.

Product rules that shape every change:

- **Arabic only, always right-to-left.** Users are addressed as male or female, using the gender they chose.
- **Sitr (privacy):** there are no accounts, servers, analytics or crash reporting, and backup and device transfer are disabled. User data never leaves the phone.
- **Leaving is always possible, never instant.** Any switch-off that weakens protection waits through a cooling-off period. Turning a protection on is immediate.
- **Mercy, not shame.** A slip pauses progress and never resets or "kills" it.

The README has the feature list for each milestone. `docs/` holds the design plans for Fortress, the music filter and the gender models.

## Commands

You need JDK 17+ and Android SDK 36. compileSdk is 37.2 because GeckoView needs it; targetSdk is 36. There are two ABI flavors, `arm64` and `arm32`, so task names include the flavor.

```bash
./gradlew :app:assembleArm64Debug
./gradlew :app:testArm64DebugUnitTest
./gradlew :app:testArm64DebugUnitTest --tests app.awwab.filter.DnsFilterTest   # single class (append .method for one test)
node --test tools/fortress-web/logic.test.mjs
tools/update-blocklists.sh            # refresh bundled HaGeZi lists in assets/blocklists/
npm --prefix website run dev          # the public website (Astro); see website/README.md
```

- Debug builds use the application ID `app.awwab.debug`, so the `dpm set-device-owner` command differs between debug and release builds. Debug builds also add DEV buttons in Settings.
- The music-filter tests skip themselves unless `AWWAB_MUSIC_TESTDATA` is set. Locally it points to `/mnt/data/build-tmp/awwab-music-proto/testdata/`.
- `/` and `/home` are nearly full. `~/.gradle` links to `/mnt/data`, and large scratch files belong under `/mnt/data/build-tmp/`.
- Most behaviour depends on the device: accessibility events, OEM wording and VPN behaviour. Unit tests cover only the pure logic, so say clearly when a change has not been tried on a phone.

## Architecture

There is one module, `:app`, with the package `app.awwab`. It uses Kotlin, Jetpack Compose and Material 3.

### Entry points (see `AndroidManifest.xml`)

| Component | Process | Role |
|---|---|---|
| `AwwabApp` | all | Manual DI container: lazily created repositories. `onCreate` does setup only in the main process, including the Fortress resume and ensure steps. |
| `MainActivity` → `ui/AwwabRoot` | main | The app UI. `RootViewModel` shows onboarding or `MainScaffold`, depending on `UserSettings.onboardingDone`. |
| `protection/AwwabVpnService` | main | The DNS VPN. Its 10-minute loop also saves cooling-off checkpoints and re-applies Fortress. |
| `protection/AwwabGuardService` | main | The AccessibilityService that enforces protection. |
| `protection/InterventionActivity`, `sleep/SleepGateActivity`, `sleep/BedNudgeActivity` | main | Full-screen block, pause and nudge pages that the guard opens. |
| `browser/BrowserActivity` | **`:browser`** | Awwab's GeckoView browser, launched from its own icon. It is isolated so a page crash cannot take down the VPN or the guard. |
| `AwwabAdminReceiver`, `BootReceiver`, `protection/fortress/SelfSetupService` | main | Device admin and device owner, restart after boot, and Fortress setup over Wireless debugging. |
| `quick/MomentTileService`, `MomentWidget`, the shortcut | main | Quick access to «لحظة», the urge routine, without opening the app. |
| `checkin/ReminderReceiver`, `practice/PracticeReceiver`, `protection/WebAppPinnedReceiver` | main | Alarm-driven reminders, and a callback after a web-app shortcut is pinned. |
| `update/UpdateJobService`, `update/UpdateInstallReceiver` | main | The daily update check (JobScheduler) and the PackageInstaller result. |

Other components reach a screen in the main app with `MainActivity.intent(ctx, ROUTE_…)`. The route is passed to the nav graph as `pendingRoute`.

### Navigation and UI state
- `ui/main/MainScaffold.kt` holds the single `NavHost` and the `Routes` constants. The bottom tabs are Home, Journey and Settings. Everything else is a full-screen route (urge, slipped, protection, disable, tasbeeh, check-in, journey day, in-app pages, sleep, practice). Onboarding (`ui/onboarding/OnboardingFlow.kt`) is a separate flow that runs before it.
- State handling is deliberately simple. Each repository exposes a `Flow<…State>` from DataStore, and composables collect it with `collectAsState` or `collectAsStateWithLifecycle` and write through `suspend` repository methods. Only `RootViewModel` and onboarding use ViewModels. There is no DI framework: dependencies come from `(application as AwwabApp)` or are passed down as parameters.
- `LocalGender` is provided at the root. `AwwabTheme` uses sand and green by day and night blue and gold in dark mode, with IBM Plex Sans Arabic and Amiri Quran fonts.

### Data and storage
| Store | What | Notes |
|---|---|---|
| DataStore `settings` (`SettingsRepository`/`UserSettings`) | onboarding, gender, letter to self, cooling-off hours, reminders, sleep mode, risky apps, partner | **multi-process**: the browser reads it |
| DataStore `inapp` (`InAppRepository`/`InAppState`) | keywords, Shorts, Reels, blocked apps, other browsers, image and people filter, reveal strictness | **multi-process**. Switch-offs wait 24 h and apply by themselves. |
| DataStore `protection` (`ProtectionRepository`) | protection on or off, pending disable request, Fortress exit | Cooling-off checkpoints happen here. |
| DataStore `progress`, `journey`, `practice` | clean days, palms, flowers, lessons, practice | main process only |
| `files/journal.txt` (`JournalRepository`) | events behind Insights (urges, slips, check-ins, chain map) | never backed up |
| SharedPreferences `browser_settings`, `guard`, `updates`, VPN bypass list, nudge | browser-local switches (ad blocker, music filter), guard bookkeeping | These are not protections, so they change instantly. |

The two multi-process stores must be opened only through `AwwabApp`'s `MultiProcessDataStoreFactory`. A second `preferencesDataStore` on the same file would corrupt it.

Cooling-off (`CoolingOffClock`, `DeviceClock`) measures **uptime + boot count**, never the wall clock. Pending waits are checkpointed regularly, so a reboot keeps the progress already made.

### How the protection pieces interact
- **The VPN** routes only the tunnel DNS IPs and a list of known DoH/DoT server IPs, which it refuses. Each DNS query passes through `filter/DnsFilter`: blocklist match (`DomainMatcher` over gzipped `assets/blocklists/`, subdomains included), forced SafeSearch rewrites, then upstream CleanBrowsing Family with Cloudflare for Families as fallback. The VPN does **not** carry other traffic, so "block connections without VPN" must stay off. Apps on the bypass list (banking and government apps) are excluded.
- **The guard** reads the protection, settings and inapp flows. For each window it gathers the visible texts into a `GuardRules.Screen`. `GuardRules` has no Android types, and each rule requires more than one signal because OEM wording varies. Based on the result it presses back, opens `InterventionActivity` in one of its modes, or routes to `MainActivity`. It also does keyword blocking (`filter/KeywordMatcher` with `assets/keywords/`), sleep-gate checks and usage counts. Nothing typed is stored.
- **Fortress** (`Fortress.kt`): as device owner, Awwab applies `FortressPolicy.RESTRICTIONS` (no safe boot, no factory reset, no VPN config and similar). Leaving goes through the normal cooling-off and then `FortressExit`. Setup happens from `tools/fortress-web` (WebUSB) or on the phone (`SelfSetupService`, the vendored adb client in `io.github.muntashirakon.adb`, SPAKE2 pairing). Never rename or move `AwwabAdminReceiver`: device-owner phones reference it by class name.
- **`ProtectionLevels`** maps Basic, Recommended and Strict onto the `InAppRepository` switches. If the settings match no level, the level shows as Custom.

### Browser (`:browser` process)
- GeckoView, with one dependency per flavor, and two bundled WebExtensions from `assets/extensions/`:
  - `ublock/` is vendored uBlock Origin. Do not edit it beyond trimming.
  - `awwab/` is Awwab's own extension. Bump `version` in its `manifest.json` whenever its scripts change.
- **Page ↔ app bridge:** `BrowserActivity.attachAddon` handles native messages from the `awwab` extension. Its message types are `filterConfig`, `classify`, `reveal`, `icon`, `iconNeeded`, `vtrack`, `vstop`, `vresume`, `musicConfig` and `log`. Music audio arrives through `onConnect` and goes to `MusicPort`. Any new page feature goes through this bridge.
- **Image filter:** `filter.js` sends images to `ImageFilter`, which runs LiteRT models from `assets/models/` (provenance in `MODELS.md`). `PersonVote` combines the person, face and gender/age results. The filter blurs images, and the user holds to reveal them, depending on how strict the reveal setting is. Video frames cannot be read from the page, so the app captures them from the screen. `org.mozilla.geckoview.AwwabShot` sits in Gecko's package to reach that API.
- **Music filter** (`browser/music/`, `music-tap.js`, `music.js`): taps MSE audio, demuxes and decodes it, runs DPDFNet on ONNX Runtime and plays the result back in sync. It is not a protection and switches on and off instantly. `docs/music-filter.md` describes the pipeline and its status: implemented, but not yet tried on a phone.

- **Everyday browser features** (all in the `:browser` process, all local):
  - Site permissions (`SitePermissions`, `browser/site_permissions.json`) cover location, camera and microphone, asked per site. Notifications, VR, local network and other requests are refused, and screen sharing is not offered.
  - `PasswordStore` keeps logins in an AES-GCM file under an Android Keystore key. `PasswordDelegate` feeds them to Gecko, and the setting can hand autofill to the system service instead.
  - `MediaService` is a foreground service of type `mediaPlayback`, driven by `MediaHub` from each tab's `MediaSession.Delegate`.
  - `BrowserSettings` holds the instant switches: text size, forced zoom, cookie behaviour, ask-before-download and password choices.
  - External-app launches ask first and are refused without a user gesture. Downloads ask first unless switched off.
  - Private tabs are deliberately not implemented. They would hide history from the person's own accountability, so that is a product decision.

### Network use (all of it)
- DNS upstream from the VPN.
- uBlock's own filter-list updates.
- The DPDFNet model download from Hugging Face, pinned to a commit and checked by SHA-256.
- Pages the user opens in the browser.
- The opt-in updater (`update/Updater`): about once a day, `api.github.com` for the latest release, then the APK and `SHA256SUMS` from GitHub's download host. Off until the person says yes (asked in onboarding); hidden when `awwab.updateRepo` is blank or the build sets `-Pawwab.updater=false` (F-Droid). Approved by the maintainer 2026-11-21.

The partner feature only fires user-initiated intents: call, SMS or `wa.me`. Anything that adds to this list is a product decision for the maintainer.

## Conventions

- **Text:** every string lives in `res/values/strings.xml`, in Arabic. When a sentence differs by gender, add both `NAME_m` and `NAME_f`, with no neutral twin, and read them with `genderedStringResource(...)`. `StringPairsTest` enforces this. Use the helpers in `ui/text/` for Arabic digits.
- **Religious content:** do not invent, paraphrase or attribute ayat or hadith. Every ayah and hadith must be checked by the content reviewer before a public release, and journey sources are tracked in `docs/journey-sources.md`.
- **Keep logic testable:** keep decision and parsing logic free of Android types (`GuardRules`, `filter/*`, `*Math`, `FortressPolicy`, `JournalCodec`, the music demuxers) and cover it with JVM tests. `unitTests.isReturnDefaultValues = true` is set.
- **New protection switches:** follow the `InAppRepository` pattern: on is instant, off waits 24 h of uptime, the wait can be cancelled, and the switch is included in `checkpoint` and `ProtectionLevels`.
- **Licences:** the app is GPL-3.0. Record new models or vendored code, with their licences, in `MODELS.md` or the README licence section.
- Comments explain *why* in plain English. Plans and decisions go in `docs/`, together with their status and date.
- `training/` holds the Python notebooks for `gender_age.tflite` and the TFLite conversion. It is outside the Gradle build.
