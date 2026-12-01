---
name: Awwab
description: Arabic, right-to-left phone protection and quiet recovery; one visual world shared by the Android app and its website.
colors:
  green-700: "#2f6b4f"
  green-800: "#24553e"
  green-100: "#dcebe1"
  gold-600: "#b8893b"
  gold-700: "#8a6526"
  gold-100: "#f3e6cc"
  sand-50: "#f7f3ea"
  sand-100: "#efe8d8"
  sand-200: "#e3d9c3"
  sand-line: "#d8ccb2"
  ink-900: "#1e2a24"
  ink-600: "#56615b"
  on-green: "#fbf8f1"
  night-900: "#0f1a24"
  night-800: "#172532"
  night-700: "#213242"
  night-line: "#2f4256"
  mint-300: "#8fcdae"
  mint-200: "#a7dcc1"
  on-mint: "#0f2a1e"
  gold-300: "#d9b26a"
  moon-100: "#e9e4d8"
  moon-400: "#a9b2b8"
  phone-bezel: "#1b2420"
typography:
  display:
    fontFamily: "'IBM Plex Sans Arabic', 'Noto Sans Arabic', Tahoma, sans-serif"
    fontSize: "clamp(2.1rem, 1.3rem + 3.6vw, 3.9rem)"
    fontWeight: 700
    lineHeight: 1.28
    letterSpacing: "0"
  headline:
    fontFamily: "'IBM Plex Sans Arabic', 'Noto Sans Arabic', Tahoma, sans-serif"
    fontSize: "clamp(1.65rem, 1.2rem + 1.8vw, 2.5rem)"
    fontWeight: 700
    lineHeight: 1.35
    letterSpacing: "0"
  title:
    fontFamily: "'IBM Plex Sans Arabic', 'Noto Sans Arabic', Tahoma, sans-serif"
    fontSize: "1.3rem"
    fontWeight: 600
    lineHeight: 1.35
  lead:
    fontFamily: "'IBM Plex Sans Arabic', 'Noto Sans Arabic', Tahoma, sans-serif"
    fontSize: "1.25rem"
    fontWeight: 400
    lineHeight: 1.8
  body:
    fontFamily: "'IBM Plex Sans Arabic', 'Noto Sans Arabic', Tahoma, sans-serif"
    fontSize: "1.125rem"
    fontWeight: 400
    lineHeight: 1.85
  label:
    fontFamily: "'IBM Plex Sans Arabic', 'Noto Sans Arabic', Tahoma, sans-serif"
    fontSize: "0.95rem"
    fontWeight: 500
    lineHeight: 1.6
  ayah:
    fontFamily: "'Amiri Quran', 'Amiri', serif"
    fontSize: "1.55em"
    fontWeight: 400
    lineHeight: 2.1
rounded:
  field: "28px"
  button: "18px"
  field-s: "16px"
  nav: "10px"
  code: "6px"
  pill: "999px"
  phone: "34px"
spacing:
  gutter: "clamp(16px, 4vw, 40px)"
  wrap: "1160px"
  section: "clamp(64px, 9vw, 120px)"
  card: "clamp(24px, 3vw, 36px)"
  row: "20px"
  button-gap: "12px"
components:
  button-primary:
    backgroundColor: "{colors.green-700}"
    textColor: "{colors.on-green}"
    rounded: "{rounded.button}"
    padding: "0.55em 1.6em"
    height: "56px"
  button-primary-hover:
    backgroundColor: "{colors.green-800}"
    textColor: "{colors.on-green}"
  button-primary-night:
    backgroundColor: "{colors.mint-300}"
    textColor: "{colors.on-mint}"
    rounded: "{rounded.button}"
  button-quiet:
    backgroundColor: "transparent"
    textColor: "{colors.ink-900}"
    rounded: "{rounded.button}"
    padding: "0.55em 1.6em"
    height: "56px"
  button-quiet-hover:
    backgroundColor: "{colors.sand-100}"
  field-card:
    backgroundColor: "{colors.sand-100}"
    rounded: "{rounded.field}"
    padding: "{spacing.card}"
  tint-band:
    backgroundColor: "{colors.green-100}"
    rounded: "{rounded.field}"
    padding: "clamp(24px, 4vw, 48px)"
  ring-label:
    backgroundColor: "{colors.sand-50}"
    textColor: "{colors.ink-900}"
    rounded: "{rounded.pill}"
    padding: "0.2em 0.85em"
  ring-label-active:
    backgroundColor: "{colors.green-700}"
    textColor: "{colors.on-green}"
  nav-link:
    textColor: "{colors.ink-600}"
    rounded: "{rounded.nav}"
    padding: "6px 12px"
  nav-link-current:
    backgroundColor: "{colors.sand-100}"
    textColor: "{colors.ink-900}"
  step-marker:
    backgroundColor: "{colors.green-700}"
    textColor: "{colors.on-green}"
    rounded: "50%"
    size: "44px"
  phone-frame:
    backgroundColor: "{colors.phone-bezel}"
    rounded: "{rounded.phone}"
    padding: "7px"
---

# Design System: Awwab

## Overview

**Creative North Star: "Day Sand, Night Watch"**

Awwab is one visual world worn by two surfaces: the Android app and its website. By day it is warm sand ground with a single committed green; at night it is deep blue with mint and gold, the way the app itself turns at night. The website tokens are copied from the app's `ui/theme/Color.kt`, so a screenshot of the app sits inside the page without a seam. Everything is Arabic, right to left, set in IBM Plex Sans Arabic; Amiri Quran appears only when an ayah is quoted.

The world is calm, generous and plain-spoken. Density is low: long Arabic line-height (1.85), wide section padding, hairline dividers instead of boxes. Depth comes from tone (sand-50 ground, sand-100 fields, green-100 tint bands) far more than from shadow. The gold star from the logo is the one ornament, and gold stays small: stars, list markers, counters, focus rings.

On the website the world carries three surface-specific devices that are not part of the app: concentric **protection rings** around a real phone screen (one ring per layer, gold outermost), a faint **8-fold lattice** texture under hero and page headers, and the **phone frame** that holds every real screenshot.

**Key Characteristics:**
- Sand and green by day, night blue with mint and gold by night; dark mode follows the system.
- One family (IBM Plex Sans Arabic, 400 to 700) for all text; Amiri Quran reserved for ayat.
- Generous 28px fields, 18px buttons, pills only for ring labels.
- Hairline `line` dividers and tonal fields carry structure; shadows are soft and rare.
- Real app screenshots as proof, always in the phone frame.
- RTL logical properties throughout (`inset-inline`, `padding-inline-start`); Arabic-Indic numerals for counters.

## Colors

A warm, low-chroma day palette with one committed green, mirrored by a night palette whose roles map one to one.

### Primary
- **Prayer-Mat Green** (green-700): the committed colour of the primary action, active ring labels, step markers, links and ring strokes. By day it is the only saturated field colour.
- **Deep Grove** (green-800): primary button hover and link hover.
- **Dew Tint** (green-100): quiet tinted bands (parents teaser, share box, setup "done" panel).

### Secondary
- **Star Gold** (gold-600): the logo star, ring stars, the outer ring, list markers, the meta-line separator dot and the focus outline. Marks only, never fields.
- **Deep Gold** (gold-700): gold as text (taglines, FAQ group headings, setup counters), where gold-600 would fail contrast on sand.
- **Gold Wash** (gold-100): text selection background.

### Neutral (day)
- **Sand Ground** (sand-50): page background; also the app's day background and the browser `theme-color`.
- **Sand Field** (sand-100): cards, footer, quiet hover fills, blockquotes, inline code.
- **Sand Deep** (sand-200): disabled buttons, scrollbar thumb.
- **Sand Hairline** (sand-line): every divider and card border.
- **Ink** (ink-900): body text and headings.
- **Ink Muted** (ink-600): lead paragraphs, descriptions, nav links, meta lines.
- **Paper White** (on-green): text on the green button.

### Night
- **Night Sky** (night-900): dark-mode background and the night band; browser `theme-color` in dark mode.
- **Night Field** (night-800) and **Night Deep** (night-700): night cards and disabled fills.
- **Night Hairline** (night-line): dividers in dark mode.
- **Mint** (mint-300): the night accent, replacing green-700 in every role; **Mint Light** (mint-200) is its hover; **Mint Ink** (on-mint) is text on a mint button.
- **Moon Gold** (gold-300): the night mark colour, also used as gold text at night and for the logo star.
- **Moonlight** (moon-100) and **Moon Muted** (moon-400): night text and muted text.

### Named Rules
**The Role Swap Rule.** Components never name a palette colour directly; they use the role tokens (`--bg`, `--field`, `--field-2`, `--text`, `--muted`, `--line`, `--accent`, `--accent-hover`, `--on-accent`, `--mark`, `--mark-text`, `--tint`). Night is a redefinition of those roles, so every component works in both themes and inside the night band.

**The Gold Is a Mark Rule.** Gold appears as stars, markers, counters, separators and focus rings. It never fills a button, card or band.

**The Night Crossing Rule.** On the website, the section about recovery switches to night roles whatever the visitor's theme, as the app does at night. In dark mode the band goes one step deeper (#070d13) so the crossing stays visible.

## Typography

**Display Font:** IBM Plex Sans Arabic (with Noto Sans Arabic, Tahoma)
**Body Font:** IBM Plex Sans Arabic
**Quran Font:** Amiri Quran (with Amiri), ayat only

**Character:** One humanist Arabic sans in four weights does all the work, with hierarchy from size and weight rather than from a second display face. Amiri Quran sets the word of God apart and is never used for anything else.

### Hierarchy
- **Display** (700, clamp 2.1rem to 3.9rem, 1.28): the page H1, measure about 15 to 22ch. Inner-page heads use a smaller clamp (2rem to 3.2rem).
- **Headline** (700, clamp 1.65rem to 2.5rem, 1.35): section H2s; inside prose a smaller clamp (1.45rem to 1.9rem).
- **Title** (600, 1.3rem, 1.35): H3, card titles, FAQ questions (1.15rem).
- **Lead** (400, 1.25rem, 1.8, muted): the one paragraph under each H1 and H2, 46 to 62ch.
- **Body** (400, 1.125rem, 1.85): running text, prose capped at 68ch.
- **Label** (500 to 600, 0.9 to 1rem): nav links, meta lines, footer fine print, ring labels (600).
- **Ayah** (Amiri Quran 400, 1.55em, 2.1, accent colour) with a reference line in mark-text at 0.85rem.

### Named Rules
**The Ayah Only Rule.** Amiri Quran is for quoted ayat and nothing else: not headings, not decoration.

**The No Tracking Rule.** Letter-spacing stays 0 and nothing is uppercased; Arabic has no case and spacing breaks its joins.

## Layout

Content sits in a 1160px wrap with a fluid gutter (16px to 40px). Sections breathe with `clamp(64px, 9vw, 120px)` block padding; inner-page heads and bodies use smaller clamps (40 to 80px). Most sections are two-column grids with a large clamped gap (32px to 96px) that collapse to one column at 860px; the header switches to a disclosure menu at 920px; card pairs collapse at 720px.

Rows inside a section are separated by hairline borders with 12 to 20px block padding, not by gaps between boxes. Sticky companions (the phone in the layers section, the setup table of contents, the parents screenshots) sit at `top: 104px` under the 72px sticky header; `scroll-padding-top` is 96px.

Direction is RTL everywhere; spacing uses logical properties so start is the right side. Code, SHA sums and URLs are isolated LTR.

## Elevation & Depth

Depth is tonal first. Sand-50 ground, sand-100 fields and green-100 tints layer the page; borders are 1px hairlines. Shadows exist in a small, soft, ink-tinted vocabulary and always point down.

### Shadow Vocabulary
- **Button lift** (`0 6px 18px -8px rgb(36 85 62 / 0.55)`, hover `0 10px 24px -10px rgb(36 85 62 / 0.6)` with a 1px rise): the primary button only.
- **Device** (`0 30px 60px -28px rgb(30 42 36 / 0.45), 0 2px 6px rgb(30 42 36 / 0.12)`): the phone frame. In dark mode a black shadow plus a 1px #24364a ring.
- **Label float** (`0 4px 14px -8px rgb(30 42 36 / 0.35)`): ring labels.
- **Menu** (`0 18px 40px -20px rgb(0 0 0 / 0.35)`): the narrow-screen nav dropdown.

### Named Rules
**The Tone Before Shadow Rule.** Cards and bands are distinguished by field colour and a hairline, never by shadow. Shadows are reserved for things that physically float: the button, the phone, labels, menus.

## Shapes

Corners are generous and soft. Fields, cards and tint bands use 28px; buttons 18px; smaller boxed things (blockquotes, the stacked setup TOC) 16px; nav links and TOC links 10px; inline code and the focus outline 6px. Ring labels are full pills; setup step markers are circles. The phone frame is 34px outside with a 28px screen inside 7px of bezel.

The recurring geometry is the circle and the 8-point star: concentric rings, the gold star of the logo, and the 8-fold lattice built from the same star.

## Components

### Buttons
Confident and tactile, sized for thumbs.
- **Shape:** gently rounded (18px), at least 56px tall (44px in the header).
- **Primary:** accent fill with on-accent text, 600 weight, optional leading icon at 1.2em; soft green lift shadow.
- **Hover / Focus:** accent-hover fill, 1px rise and deeper shadow over 180ms on the shared ease-out; focus shows the 3px gold outline at 3px offset.
- **Quiet:** transparent with a 1.5px hairline border and ink text; hover fills with sand field.
- **Disabled:** sand-200 fill, muted text, no shadow or motion.

### Cards / Containers
- **Corner Style:** 28px.
- **Background:** sand field for the main card, transparent with hairline for the secondary; green-100 tint for invitation panels.
- **Shadow Strategy:** none (see Tone Before Shadow).
- **Border:** 1px hairline.
- **Internal Padding:** clamp(24px, 3vw, 36px); lists inside are hairline-separated rows.

### Navigation
- Sticky 72px header, ground colour at 92% with a 10px blur, hairline bottom border. Brand is the logo (38px) plus the name in 700.
- Links are muted 500 weight in 10px-rounded pads; hover and current page fill with sand field and turn ink.
- Below 920px the links fold into a 44px disclosure button that opens an 18px-rounded menu panel.
- Footer: sand field band, three columns (2fr 1fr 1fr), muted links, a fine-print row under a hairline.

### Lists and Disclosure
- Definition rows and FAQ items are hairline-separated, no boxes. FAQ uses a drawn accent chevron that rotates over 250ms.
- Meta lines separate items with a gold middle dot.
- Setup steps use a 44px accent circle with an Arabic-Indic numeral and a dotted hairline running down the start edge.

### Protection Rings (website signature)
Four concentric circles around a real phone screen, one per layer of protection, innermost first. Inner rings are accent strokes at 38% opacity (about 1.4px); the outer ring (Fortress) is gold. A small gold 8-point star sits on each ring with a pill label hanging outward from it. The active layer brightens to full opacity and a thicker stroke, its star scales 1.7x and its label fills with accent. On load the rings draw outward once (1400ms, 160ms stagger) and the stars and labels settle in after; with reduced motion they are simply drawn. A bare version without labels closes the home page.

### Phone Frame (website)
Every app screenshot sits in a dark bezel (#1b2420 by day, #05090d at night) with 34px outer and 28px inner corners and the device shadow. When a night capture exists, it is swapped in for dark-mode visitors, as the app switches.

### Lattice Texture (website)
A 96px tile of the 8-point star, square and diamond drawn as 1px strokes at 5 to 7% opacity: green by day, gold at night. It sits under the home hero, every inner-page head and the night band, never under body content.

## Do's and Don'ts

### Do:
- **Do** write every colour through the role tokens so day, dark mode and the night band all work from one definition.
- **Do** keep green-700 (mint-300 at night) as the one committed accent: primary action, links, active states.
- **Do** keep gold to marks: stars, markers, counters, separators, focus outline (3px at 3px offset).
- **Do** show real app screenshots in the phone frame as proof, with the night capture for dark mode.
- **Do** separate rows with 1px hairlines and keep cards at 28px with no shadow.
- **Do** use logical properties and Arabic-Indic counters; isolate code and hashes as LTR.
- **Do** respect `prefers-reduced-motion`: the ring draw is the only authored entrance, and it is skipped when motion is reduced.

### Don't:
- **Don't** set anything but quoted ayat in Amiri Quran.
- **Don't** fill buttons, cards or bands with gold.
- **Don't** add letter-spacing or uppercase styling to Arabic text.
- **Don't** put shadows on cards or sections; depth comes from field tone.
- **Don't** use mock or illustrated phone screens where a real capture exists.
- **Don't** add third-party font or asset requests; fonts are self-hosted via Fontsource.
