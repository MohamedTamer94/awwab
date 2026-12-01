# Updates: keeping Gecko patched and getting updates to users

Status: 2026-11-21. Part B1 (the opt-in updater) was approved and is implemented in `app/src/main/java/app/awwab/update/`,
JVM-tested, **not yet tried on a phone**; it stays hidden until `awwab.updateRepo` in `gradle.properties` names the
public repo. Parts A and B2 are still proposals and need the repo first.
Decisions marked **(decide)** are the maintainer's. Part B adds network use, which CLAUDE.md says is a product decision.

## Why this matters

Awwab ships a full browser engine. Mozilla releases a new Gecko every four weeks, and out-of-band "chemspill"
releases when a security hole is being exploited. A browser that is two months old has known, public
vulnerabilities. Every Gecko release therefore needs an Awwab release, and the phone has to actually install it.

## Part A: Automating the Gecko bump (maintainer side)

Goal: a new GeckoView becomes a ready-to-test PR with built APKs within a day, and a release within about
3 days for security fixes. The maintainer's only manual work is a short smoke test on the two phones and
pressing "publish".

### A1. Detect new versions: Dependabot

`.github/dependabot.yml` with Mozilla's Maven registry added, because GeckoView isn't on Maven Central:

```yaml
version: 2
registries:
  mozilla:
    type: maven-repository
    url: https://maven.mozilla.org/maven2
updates:
  - package-ecosystem: gradle
    directory: /
    registries: [mozilla]
    schedule: { interval: daily }
    groups:
      gecko: { patterns: ["org.mozilla.geckoview:*"] }   # arm64 + arm32 bumped together in one PR
    allow:
      - dependency-name: "org.mozilla.geckoview:*"
  - package-ecosystem: gradle
    directory: /
    schedule: { interval: monthly }                       # everything else: no rush, batched
    groups:
      libs: { patterns: ["*"], exclude-patterns: ["org.mozilla.geckoview:*"] }
  - package-ecosystem: github-actions
    directory: /
    schedule: { interval: monthly }
```

Dependabot reads `gradle/libs.versions.toml`, so the `geckoview` version line is what it bumps. It is native to
GitHub and needs no third-party app. Check after the first run that it does not offer the beta/nightly artifacts:
those are separate artifact names (`geckoview-beta-*`, `geckoview-nightly-*`), so it shouldn't.

### A2. Other scheduled refreshes, as PRs

One workflow, `.github/workflows/refresh.yml`, on a weekly cron:

- Runs `tools/update-blocklists.sh` and opens a PR if `assets/blocklists/` changed (`peter-evans/create-pull-request`).
- Checks gorhill/uBlock's latest release against the vendored `1.76.4`. It **only opens an issue**, because
  vendoring and trimming uBlock is a hand job.

### A3. CI on every PR

`.github/workflows/ci.yml`:

1. `./gradlew :app:testArm64DebugUnitTest` and `node --test tools/fortress-web/logic.test.mjs`.
2. `./gradlew :app:assembleArm64Release :app:assembleArm32Release`. This builds release with R8, so a
   GeckoView API break or a missing keep rule fails here, not on a phone. The APKs are unsigned in CI (see A5).
3. Uploads both APKs plus a debug-signed copy as workflow artifacts, so the maintainer can install them on the
   Honor 400 and the Galaxy A13 straight from the PR.

### A4. Smoke test for a Gecko bump (about 10 minutes, both phones)

Write it as `docs/releasing.md` so it's the same every time:

- Browser opens, loads a page, and the blocked-site page still appears for a blocked domain.
- uBlock is active (an ad-heavy page), and the `awwab` extension bridge works: image blur and hold-to-reveal.
- A YouTube video plays, the music filter can be switched on, background audio continues.
- Passwords fill, a download asks first.
- Update over the previous release keeps logins and settings.

### A5. Release and signing

Tagging `v1.0.3` runs `.github/workflows/release.yml`, which builds both flavors and creates a **draft**
GitHub release with the unsigned APKs and Arabic notes taken from `docs/changelog/1.0.3.md`.

Signing is where to be careful. Awwab can be device owner and hold an always-on VPN and an accessibility
service. Whoever holds the signing key can push any code to every phone with those powers.

- **Option 1 (recommended): sign locally.** `tools/release.sh v1.0.3` downloads the draft's unsigned APKs,
  checks that they match a local build (or at least their checksums from the CI log), signs them with `apksigner`
  using the key kept offline on `/mnt/data` plus a backup, uploads the signed APKs and `SHA256SUMS`, and
  publishes the release. It costs one command per release and the key never leaves the machine.
- **Option 2: sign in CI** with the keystore in GitHub encrypted secrets, using a protected `release`
  environment that needs manual approval. Fully automatic, but a compromised GitHub account or workflow then
  means a compromised key. **(decide)**

### A6. Version codes for frequent releases

Monthly releases plus hotfixes need room: `versionCode = (major*10000 + minor*100 + patch) * 10 + abi`,
with abi 2 for arm64 and 1 for arm32, computed in `build.gradle.kts` from `versionName`. A Gecko-only release
bumps the patch number.

## Part B: How users get updates

### What exists without any new code

- **The website and GitHub Releases**: manual. Most users will install once and never come back. That is the
  problem to solve, not a solution.
- **Obtainium** (points at GitHub Releases), **IzzyOnDroid** and later **F-Droid**: automatic for people who
  use them. Worth listing on the website for advanced users, but not how a typical user lives.

### B1. Recommended: an in-app updater, fetching from GitHub

**What it does.** About once a day, and only if switched on, Awwab fetches
`https://api.github.com/repos/<owner>/awwab/releases/latest` and compares the tag with its own version. It picks
the asset for its flavor (`-arm64` / `-arm32`), downloads it, checks it against the release's `SHA256SUMS`,
and hands it to `PackageInstaller`.

**Why GitHub and not the website.** For sitr. On a shared Wi-Fi or with a watchful ISP, the TLS server name
of every request is visible. `api.github.com` says nothing about the person. A request to Awwab's own domain
would say "this phone has a porn-recovery app". The website can still host the APKs for manual downloads.

**Why it's safe.** Android only installs an update signed with the same key as the installed app, so a
tampered or wrong APK is refused by the system. The SHA-256 check is a second guard and catches broken downloads.

**Installing.**
- Normal install: needs `REQUEST_INSTALL_PACKAGES`, and the user allows "install unknown apps" for Awwab once.
  Each update then shows the system's "update this app?" confirmation. On Android 12+, with
  `UPDATE_PACKAGES_WITHOUT_USER_ACTION` and `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`, an app updating
  itself can skip that prompt. This needs trying on the two phones, because OEM installers differ (Honor's
  especially).
- Fortress (device owner): a device owner can install silently with `PackageInstaller`, so Fortress phones
  update with no prompt at all. Fortress doesn't set `DISALLOW_INSTALL_UNKNOWN_SOURCES`, so nothing blocks it.
- The guard watches the package installer for uninstall wording (`GuardRules.INSTALLER_PACKAGES`). Test that it
  never closes Awwab's own update confirmation on either phone.

**Behaviour.**
- Wi-Fi only by default (the APK is large), with a "mobile data too" choice.
- A quiet notification, "تحديث جديد لأوّاب جاهز", and a short Arabic changelog. No nagging.
- Switching the updater off is instant. It is not a protection (like the browser switches in CLAUDE.md), and a
  cooling-off wait would only stop people fixing a broken updater.
- F-Droid forbids self-updaters, so the switch is hidden in an F-Droid build (a `BuildConfig` flag, set by a
  distribution property). IzzyOnDroid allows it.

**Decided (2026-11-21): opt-in.** The onboarding supports screen shows a switch, on by default, with what it sends
written on the row. People upgrading from a build without the question stay off until they switch it on in Settings.
The CLAUDE.md network list has the entry.

### What was built

- `UpdateLogic` (pure, `UpdateLogicTest`): version parsing and comparison, picking `awwab-<version>-<flavor>.apk`,
  parsing `SHA256SUMS`, the once-a-day rule, and the "same package, newer, same key" acceptance rule.
- `Updater`: JobScheduler job (daily, Wi-Fi only unless mobile data is allowed, persisted across reboots), GitHub API
  call with a generic User-Agent, download with SHA-256, package/version/signing-key check of the downloaded APK,
  PackageInstaller session with `USER_ACTION_NOT_REQUIRED` on Android 12+. If the system still wants the person, a
  notification opens the confirmation (or it opens directly after "check now").
- Settings → «التحديثات التلقائية»: switches, "check now", last result, and a shortcut to "install unknown apps".
- Build: `BuildConfig.UPDATE_REPO` from `awwab.updateRepo`, `BuildConfig.UPDATER_ENABLED` from `-Pawwab.updater`.

### To check on the phones

- First update on the Honor 400 and the Galaxy A13 (Android 12+ vs older prompt behaviour; Honor's installer).
- That the guard never closes the update confirmation or the "install unknown apps" page.
- A Fortress phone updates silently.
- Dismissing the confirmation retries at the next daily check; a corrupted download is refused.

### What the release pipeline must produce

Release tag `vX.Y.Z` (not a pre-release), assets `awwab-X.Y.Z-arm64.apk`, `awwab-X.Y.Z-arm32.apk` and a `SHA256SUMS`
in `sha256sum` format, with the versionCode always higher than the last release (A6).

### B2. A safety net that needs no network: "your browser is old"

Bake the build date into `BuildConfig`. If the installed build is more than about 60 days old, Awwab's browser
shows a gentle banner: «متصفح أوّاب يحتاج تحديثًا لحمايتك», linking to the updater or, when that's off, to
the download page. This works for people who turned the updater off or are offline, and it uses no network at
all. It is worth doing whatever is decided for B1.

## Order

1. Repo public, then CI (A3), then Dependabot and the refresh workflow (A1, A2), then `docs/releasing.md` (A4).
2. Release workflow and `tools/release.sh` (A5), version codes (A6).
3. B2 (no decision needed).
4. B1 once decided: updater core and JVM-tested version/asset/checksum logic, onboarding question,
   installer flow, Fortress silent path, then test on both phones.
