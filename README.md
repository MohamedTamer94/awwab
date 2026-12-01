# أوّاب · Awwab

> كلما رجعت، وجدته غفورًا

تطبيق أندرويد مجاني ومفتوح المصدر يحمي من المحتوى الإباحي ويساعد على التعافي بطريقة إسلامية، بلا يأس ولا فضيحة. كل البيانات تبقى على الهاتف فقط.

A free, open-source Android app that blocks explicit content and helps Muslims recover from porn addiction with Islamic, shame-free support. Arabic only. No accounts, no servers, no tracking.

## Status

**Milestone 1: Foundations** (this code)

- Kotlin + Jetpack Compose, always right-to-left, Arabic only
- Theme: sand and green by day, night blue and gold in dark mode; IBM Plex Sans Arabic + Amiri Quran
- Masculine/feminine string pairs (`NAME_m` / `NAME_f`), checked by a unit test
- Local settings with DataStore; cloud backup and device transfer disabled (sitr)
- Onboarding: welcome, gender, sitr, letter to self, cooling-off wait, protection (placeholder), done
- Three tabs: Home (shield status, garden placeholder, urge button), Journey (placeholder), Settings
- Cooling-off wait can only be made longer after onboarding

**Milestone 2: Blocking core**

- Local DNS-filter VPN: ~95,000 bundled domains (adult + encrypted-DNS/VPN/proxy), subdomains included; upstream CleanBrowsing Family, then Cloudflare for Families
- Forced SafeSearch (Google, all country domains), YouTube Restricted, Bing, DuckDuckGo
- Known DoH/DoT servers routed into the tunnel and refused; pings to them still answered
- Accessibility guard: closes Awwab's app info, uninstall dialog, its own accessibility and device-admin pages, other VPN apps' consent, VPN settings once always-on; shows a block page for blocked sites in 11 browsers
- Device admin with no policies (only adds a guarded step before uninstall)
- Cooling-off lock measured with uptime + boot count, so changing the clock can't skip it
- Setup and disable screens; boot restart

**Milestone 3: Recovery core**

- Jannah garden: a tree that grows with total clean days (a slip pauses it, never kills it) and fruits at 40; palms from «سبحان الله العظيم وبحمده»; flowers from urges left for Allah
- Tasbeeh screen: each tap plants a palm
- «أحتاج مساعدة الآن»: dua, 5 guided breaths, leave the room, cold wudu, movement, the user's letter, then "has it passed?"
- «زلّت قدمي»: mercy first (Az-Zumar 53, days kept), then ghusl, wudu, two rak'ahs of tawbah (dhikr instead for women who can't pray), istighfar, a good deed now
- Block page: «نعم، تركتها لله» records a resisted urge
- Journey tab: current day, clean days, best run, urges left for Allah, palms
- Debug builds: Settings has "DEV: +5 clean days" and "DEV: reset journey"

**Milestone 4: Know yourself**

- Quick access to «لحظة» without opening the app: Quick Settings tile, long-press shortcut, discreet home-screen widget
- New urge routine: rate 0–10 + seek refuge (Al-A'raf 201); name it; change state by place + wudu; 3-minute urge surfing with dhikr; play it forward + «حُفّت الجنة بالمكاره»; one rotating anchor (Yusuf 23, An-Nazi'at 40–41, Al-Alaq 14, «ومن يستعفف يعفّه الله») + dua for chastity; re-rate, second wave if still strong
- Daily check-in: morning intention, night mood + "did you keep it?", reminders at chosen times (discreet on the lock screen)
- Chain map after a slip («خطوات الشيطان»): trigger, place, feeling, lead time → one lesson for the first step
- Sleep mode: risky apps open behind a pause page (33 tasbeeh → 10 minutes) inside the sleep window; cannot be weakened while active
- Risky-app awareness: time and opens per app, counted by the guard on the phone only
- Insights on the Journey tab from the local journal (peak hours, place, feeling, trigger, routine effect, night use, intention effect), shown only with enough data
- Private journal file (`files/journal.txt`), never backed up

**Milestone 5: Social-app leak**

- Keyword blocking (Arabic, Franco-Arab, English) in any app's search field while typing, and in browser address bars on submit; whole-word matching, leetspeak and diacritics handled; searches for help («ترك», "addiction", "nofap"…) are never blocked; nothing typed is stored
- YouTube Shorts blocking (official app and ReVanced, verified on device) and Instagram Reels blocking (both verified on device)
- Fully blocked apps (e.g. TikTok) open onto a block page that leads home
- Turning any of these on is instant; turning one off waits 24 h (uptime-based) and can be cancelled
- Keyword lists live in `app/src/main/assets/keywords/`

Known limits: Chrome's address bar doesn't report typing, so Chrome searches are caught when submitted; a Short in YouTube's floating mini-player isn't detected.

Known gap: only DNS goes through the VPN, so Android's "Block connections without VPN" must stay **off** (it would cut the internet). Carrying all traffic, NetGuard-style, is planned.

Refresh blocklists with `tools/update-blocklists.sh` (HaGeZi, GPL-3.0).

**Browser music filter** (experimental, optional add-on, in the browser's menu; see [docs/music-filter.md](docs/music-filter.md))

- Removes music from videos and audio in Awwab's browser and keeps the voices (sung vocals may stay), on the phone
- DPDFNet (Ceva, Apache-2.0) on ONNX Runtime, filtering the page's streamed audio seconds ahead of the playhead; the video waits briefly at the start or after a seek instead of playing the original
- Off by default; the model (~10 MB) is downloaded once when it's first switched on, and a speed check picks the variant for the phone
- Works on Media Source players (YouTube, most video sites): WebM/Opus and MP4/AAC. Plain media files stay silent while it's on

**Updates** (opt-in): about once a day Awwab asks GitHub for the latest release, checks the APK's SHA-256 and
signing key, and installs it (silently in Fortress). Asked once in onboarding; switch in Settings. Builds for stores
that forbid self-updaters pass `-Pawwab.updater=false`. See [docs/updates-plan.md](docs/updates-plan.md).

## Build

Requirements: JDK 17+, Android SDK 36.

There are two builds per CPU type: `arm64` (almost every phone) and `arm32` (phones running 32-bit Android).

```bash
./gradlew :app:assembleArm64Debug
```

```bash
./gradlew :app:testArm64DebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/arm64/debug/app-arm64-debug.apk` (use `assembleArm32Debug` for the 32-bit build). Debug builds install alongside release builds (`app.awwab.debug`) and have a "reset onboarding" button in Settings.

## Contributing text

All text is in `app/src/main/res/values/strings.xml`. If a sentence reads differently for men and women, add both `NAME_m` and `NAME_f` and read it with `genderedStringResource(...)`. Every ayah and hadith must be checked by the content reviewer before a public release.

## License

Code: [GPL-3.0](LICENSE). The same list, with the full licence texts, is inside the app under
Settings → «تراخيص المكوّنات» (`app/src/main/assets/licenses/`), because the APK is often shared without this README.

Browser:

- [GeckoView](https://mozilla.github.io/geckoview/) © Mozilla Foundation and contributors, MPL-2.0
- [uBlock Origin](https://github.com/gorhill/uBlock) 1.76.4 © Raymond Hill and contributors, GPL-3.0 (vendored in `assets/extensions/ublock/`)
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) © Microsoft, MIT
- DPDFNet models (downloaded on first use) © Ceva, Inc., Apache-2.0, [Ceva-IP/DPDFNet](https://huggingface.co/Ceva-IP/DPDFNet)
- Parts adapted from [Music Filter](https://github.com/HighWatersDev/music-filter) © 2026 Rinat Kirimov, Apache-2.0 (the DPDFNet streaming engine, the WebM demuxer, the Media Source tap and the frame placement after seeks)

Image filter (details in [`assets/models/MODELS.md`](app/src/main/assets/models/MODELS.md)):

- [LiteRT](https://github.com/google-ai-edge/LiteRT) © Google, Apache-2.0
- [nsfw_model](https://github.com/GantMan/nsfw_model) © Gant Laborde, MIT
- EfficientDet-Lite0 © The TensorFlow Authors, Apache-2.0
- MediaPipe BlazeFace © Google, Apache-2.0
- `gender_age.tflite`: Awwab's own model, GPL-3.0. Trained on [FairFace](https://github.com/joojs/fairface) (CC BY 4.0) and [Open Images](https://storage.googleapis.com/openimages/web/index.html) (annotations CC BY 4.0, images CC BY 2.0); the images are not distributed

Protection and Fortress:

- [HaGeZi DNS blocklists](https://github.com/hagezi/dns-blocklists) © Gerd Hagezi, GPL-3.0
- [libadb-android](https://github.com/MuntashirAkon/libadb-android) © Muntashir Akon, GPL-3.0-or-later OR Apache-2.0, with parts © Cameron Gutman and Sam Palmer under BSD-3-Clause (vendored in `io.github.muntashirakon.adb`)
- [spake2-java](https://github.com/MuntashirAkon/spake2-java) © Muntashir Akon, LGPL-3.0 (includes BoringSSL code)
- Fortress web setup (`tools/fortress-web`, not in the app): [Tango / ya-webadb](https://github.com/yume-chan/ya-webadb) © Simon Chan, MIT, see its `THIRD_PARTY_LICENSES.txt`

Quran, recitation and fonts:

- Quran text from [Tanzil](https://tanzil.net) (Simple), CC BY 3.0, used unchanged
- Recitation: Muhammad Siddiq Al-Minshawi, murattal, from everyayah.com (see [`assets/quran/SOURCE.md`](app/src/main/assets/quran/SOURCE.md))
- [IBM Plex Sans Arabic](https://github.com/IBM/plex) © IBM Corp., SIL Open Font License 1.1
- [Amiri Quran](https://github.com/aliftype/amiri) © The Amiri Project Authors, SIL Open Font License 1.1

App libraries: AndroidX, Jetpack Compose and Material 3 (© The Android Open Source Project), Kotlin and kotlinx.coroutines (© JetBrains), all Apache-2.0.

The YouTube, Instagram, Facebook and X icons used for the web-app shortcuts are trademarks of their owners, used only to identify those sites.
