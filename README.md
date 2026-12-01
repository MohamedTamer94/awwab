<div align="center">

# أوّاب · Awwab

**كلما رجعت، وجدته غفورًا**

حماية مجانية للهاتف من المحتوى الإباحي، ورفيق للتعافي بلا خزي.
<br>
Free, open-source Android protection against explicit content, with an Islamic, shame-free recovery companion.

[**Website · الموقع**](https://mohamedtamer94.github.io/awwab/) ·
[**Download · تحميل**](https://github.com/MohamedTamer94/awwab/releases/latest) ·
[**Setup guide · دليل التفعيل**](https://mohamedtamer94.github.io/awwab/setup/) ·
[**Video · فيديو التثبيت**](https://youtu.be/bjlo8b3dVMc) ·
[**Telegram · قناة تيليغرام**](https://t.me/awwab_app) ·
[**Support group · مجموعة الدعم**](https://t.me/awwab_discussion)

<img src="website/src/assets/screens/home.webp" width="150" alt="Home: the garden and the Protected badge"> <img src="website/src/assets/screens/guard.webp" width="150" alt="The block page"> <img src="website/src/assets/screens/setup_steps.webp" width="150" alt="Turning protection on"> <img src="website/src/assets/screens/urge1.webp" width="150" alt="The urge routine"> <img src="website/src/assets/screens/journey.webp" width="150" alt="The journey tab">

</div>

<div dir="rtl" align="right">

## ما هو أوّاب؟

تطبيق أندرويد (٨ فما فوق) بالعربية فقط، مجاني بلا إعلانات ولا اشتراكات، ومفتوح المصدر بترخيص GPL-3.0. له نصفان:

- **الحماية:** فلتر شبكة محلي، وحارس يغلق الصفحات والبحث والمقاطع القصيرة والتطبيقات المحجوبة، ومتصفح مفلتر، ووضع «الحصن» الاختياري.
- **التعافي:** حديقة تنمو بالأيام النظيفة، و«لحظة» لوقت الرغبة، ومسار «زلّت قدمي» يبدأ بالرحمة، وتسجيل يومي ويوميات ودروس ووضع نوم وشريك موثوق.

لا حسابات ولا خوادم ولا تحليلات، وبياناتك لا تغادر هاتفك. **النسخة الحالية ٠٫٩ تجريبية.**

</div>

## Install

Awwab is not on Google Play: the store's policies restrict the accessibility, VPN and device-owner features that make the protection hard to bypass. Install it directly instead.

1. Download the APK from the [latest release](https://github.com/MohamedTamer94/awwab/releases/latest): `arm64` for almost every phone, `arm32` only for phones running 32-bit Android.
2. Check it against `SHA256SUMS` from the same release. Releases are signed with one key, certificate SHA-256 `7D:73:D7:28:0E:E2:0A:51:73:D6:3B:C6:80:0A:98:D9:57:EF:A7:59:74:21:39:D0:76:42:AE:EF:B8:61:D9:67`.
3. Follow the [setup guide](https://mohamedtamer94.github.io/awwab/setup/) (Arabic, with screenshots). Android asks to allow installs from your browser. Google Play Protect may block the install ("This app was blocked to protect your device", with no install-anyway button): pause *Scan apps with Play Protect* in the Play Store, install, and turn it back on after setup. On Android 13+ you may also have to allow "restricted settings" for the accessibility guard.

Android 8 or newer. No iPhone version.

## What it does

**Protection**

- **Network filter:** a local DNS-filter VPN with about 95,000 bundled domains (adult content plus encrypted-DNS, VPN and proxy servers), subdomains included. Forced SafeSearch on Google, Bing, DuckDuckGo and YouTube Restricted. Upstream DNS is CleanBrowsing Family, then Cloudflare for Families. Known DoH/DoT servers are refused.
- **Guard:** an accessibility service that closes protected screens (Awwab's own settings, the uninstall dialog, other VPN apps), blocks sites in other browsers, blocks keywords typed into any search field (Arabic, Franco-Arab, English), closes YouTube Shorts and Instagram Reels, and blocks whole apps. It stores nothing you type.
- **Browser:** Awwab's own GeckoView browser with uBlock Origin built in, an on-device image filter that blurs or blocks explicit images and optionally people, and an experimental music filter. Private tabs are deliberately not offered.
- **Fortress (optional):** makes Awwab the device owner, which blocks safe mode, factory reset and VPN changes. Set up from a computer over WebUSB or on the phone over Wireless debugging.
- **Leaving is always possible, never instant.** Turning a protection on is immediate. Turning one off waits through a cooling-off period you chose (24–72 h, measured with uptime so changing the clock does nothing) and can be cancelled.

**Recovery**

- A garden that grows with clean days. A slip pauses it and never resets or kills it.
- «لحظة»: an urge routine reachable from a Quick Settings tile, a widget or a shortcut: breathing, change of place, urge surfing, "play it forward", and one rotating anchor.
- «زلّت قدمي»: starts with mercy, then ghusl, wudu, two rak'ahs of tawbah, istighfar and a good deed.
- Daily check-ins, a private journal with insights (peak hours, triggers), lessons, sleep mode and a trusted partner.

## Privacy

There are no accounts, servers, analytics or crash reporting. Backup and device transfer are disabled. The complete list of network use:

| What | When |
|---|---|
| DNS queries to CleanBrowsing / Cloudflare | Through the filter VPN |
| uBlock Origin filter-list updates | In Awwab's browser |
| DPDFNet music-filter model (Hugging Face, pinned and SHA-256 checked) | Only if you switch the music filter on |
| Pages you open | In Awwab's browser |
| GitHub API, then the APK and `SHA256SUMS` | The opt-in updater, about once a day; off until you say yes |

The partner feature only starts a call, SMS or WhatsApp link that you tap. Anything that adds to this list is a product decision for the maintainer.

## Build

JDK 17+ and Android SDK 36 (`compileSdk` is 37.2 because GeckoView needs it). There are two flavors, `arm64` and `arm32`.

```bash
./gradlew :app:assembleArm64Debug      # debug APK, app id app.awwab.debug
./gradlew :app:testArm64DebugUnitTest  # JVM tests (the decision logic has no Android types)
node --test tools/fortress-web/logic.test.mjs
```

- Release builds read `keystore.properties` (gitignored); without it they stay unsigned. R8 is on, so test a release APK on a phone, not just the debug one. Lint needs JDK 21.
- `tools/update-blocklists.sh` refreshes the bundled HaGeZi lists. `npm --prefix website run dev` runs the website (Astro). The music-filter tests need `AWWAB_MUSIC_TESTDATA`.
- Most behaviour depends on the device (accessibility events, OEM wording, VPN). Unit tests cover only the pure logic.

[`CLAUDE.md`](CLAUDE.md) is a map of the architecture, and [`docs/`](docs) holds the design plans for [Fortress](docs/fortress-mode-plan.md), the [music filter](docs/music-filter.md), [updates](docs/updates-plan.md), the [urge routine](docs/urge-routine.md) and the [gender models](docs/gender-v3-plan.md).

## Known limits

- Only DNS goes through the VPN, so Android's "Block connections without VPN" must stay **off** (it would cut the internet).
- Chrome's address bar does not report typing, so Chrome searches are caught when submitted. A Short in YouTube's floating mini-player is not detected.
- The music filter and people-blurring in video are experimental. Tested on two phones so far (Honor 400 and Galaxy A13), so other brands may show guard bugs.

## Contributing

Wanted: testing on more phones and brands, Arabic proofreading, bug reports. Awwab sends no crash reports, so please open an [issue](https://github.com/MohamedTamer94/awwab/issues) or write in the [Telegram support group](https://t.me/awwab_discussion) with your phone model and Android version, plus `adb logcat` output if you can, and no personal data.

- **Text:** every string is in `app/src/main/res/values/strings.xml`, in Arabic. If a sentence differs for men and women, add both `NAME_m` and `NAME_f` and read them with `genderedStringResource(...)`. `StringPairsTest` enforces this.
- **Religious content:** do not invent, paraphrase or attribute ayat or hadith. Every ayah and hadith must be checked by the content reviewer before a public release.
- **New protection switches** follow the `InAppRepository` pattern: on is instant, off waits 24 h of uptime, the wait can be cancelled.
- New models or vendored code must be recorded with their licences in `MODELS.md` or the section below.

## License

Code: [GPL-3.0](LICENSE). The same list, with the full licence texts, is inside the app under
Settings → «تراخيص المكوّنات» (`app/src/main/assets/licenses/`), because the APK is often shared without this README.

<details>
<summary>Third-party components and their licences</summary>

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

</details>
