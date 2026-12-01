# Awwab website

The public site: home, download, setup guide, parents, FAQ, privacy, contribute, articles, and the
Fortress WebUSB page under `/fortress/`. Astro, static output, Arabic at `/`. No analytics, cookies,
or third-party requests: fonts are self-hosted from `@fontsource`.

```bash
cd website
npm install
npm run dev       # http://localhost:4321
npm run build     # → dist/
```

`node_modules` is a symlink to `/mnt/data/build-tmp/awwab-site-nm` on the maintainer's machine because
`/home` is full. Set `npm_config_cache=/mnt/data/build-tmp/npm-cache` when installing there.

## Before going public

All in `src/site.ts`:

- `SITE_URL`: the real domain (placeholder `https://awwab.app`). Canonicals, sitemap, OG and JSON-LD follow it.
  For GitHub Pages with a custom domain, also add `public/CNAME`.
- `REPO`: `owner/name`. Until it is set, download buttons show «الإصدار الأول قريبًا».
- `TELEGRAM`: the channel URL, shown in the footer and contribute page when set.

Then enable Pages (source: GitHub Actions). `.github/workflows/website.yml` deploys on site changes and
on every published release.

## How it works

- **Downloads** are read from the GitHub API at build time (`src/lib/release.ts`), so visitors never call
  GitHub. Asset names follow `update/UpdateLogic.kt`: `awwab-<version>-<flavor>.apk` plus `SHA256SUMS`.
- **Fortress page**: `scripts/copy-fortress.mjs` copies `tools/fortress-web/` into `public/fortress/` on
  every dev/build run. Edit it there, not here.
- **Screenshots** in `src/assets/screens/` come from the `awwab36` emulator with seeded data (90 clean
  days, demo status bar). Astro makes the responsive WebP sizes; `home` and `journey` have night twins
  that show to visitors in dark mode.
- **Share image** `public/og/awwab.png` is rendered from `scripts/og.html` with headless Chrome (command
  in the file).
- **SEO**: per-page title/description, canonical, OG/Twitter, JSON-LD (MobileApplication, FAQPage,
  Article, BreadcrumbList), sitemap with i18n, robots.txt.

## Adding English later

1. Add `'en'` to `publishedLangs` in `src/i18n/ui.ts` and fill `ui.en`. hreflang links appear by themselves.
2. Create pages under `src/pages/en/` with the same names, passing `lang="en"` to the layout.
3. Articles: add Markdown with `lang: en` and an `src/pages/en/articles/[slug].astro`.

## Content rules

The articles and pages quote one ayah (Az-Zumar 53) and the Fortress/setup steps, all taken from the app.
They still need the content reviewer before launch, like every ayah and hadith in the app.
Do not add testimonials, user counts or claims the app does not back.
