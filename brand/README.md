# Material Island — identity

<p align="center"><img src="png/banner-dark.png" width="640" alt="Material Island banner"></p>

## The idea

**Gota en Cookie** (a drop inside a Cookie): the island hangs from the camera on a liquid neck,
cut out of a 9-sided Cookie from the Material 3 Expressive shape library. It is the app's
"Liquid drop" open style turned into a symbol: the camera dot, the drop and the island it opens
into. The silhouette is a single solid shape. The island and camera are a real hole, so whatever
sits behind the logo shows through them.

The animation tells the same story with M3 Expressive springs (open
[`animation-preview.html`](animation-preview.html), or see the website header and footer):

1. A circle grows with an overshoot and morphs into the Cookie, turning slightly (slow spatial, 0.8 / 200).
2. The camera dot opens inside it (fast spatial, 0.6 / 800).
3. A drop falls from the camera on a stretching liquid neck (default spatial, 0.8 / 380).
4. The drop lands and widens into the island with a small bounce (fast spatial).

## Colours

| Name | HEX | RGB | Use |
|---|---|---|---|
| **Ink** | `#111318` | 17 19 24 | Primary colour of the symbol and wordmark |
| **Blue 40** | `#0B57D0` | 11 87 208 | Symbol on light backgrounds, links |
| **Blue 80** | `#A8C7FA` | 168 199 250 | Symbol on dark backgrounds |
| **Blue 90** | `#D3E3FD` | 211 227 253 | App icon tile, soft surfaces |

These are tones from Material's blue palette, so the identity sits naturally inside Material You.

## Typography

**Google Sans Flex**, the typeface of Material 3 Expressive. It is licensed under SIL OFL 1.1,
which allows logo use.

| Use | Settings |
|---|---|
| Wordmark | 600 weight, `ROND` 100 (fully rounded terminals), `opsz` 144, tracking −2 %. Converted to outlines in the SVG files |
| Headlines and buttons (web) | 500–650 weight, `ROND` 60 |
| Running text (web, app) | 400 weight, `ROND` 0 |

The `ROND` axis echoes the rounded corners of the M3 shapes. That is why the wordmark uses it at
its maximum.

## Files

| File | When |
|---|---|
| `symbol.svg` / `-white` / `-blue` / `-blue-80` | Symbol alone: avatars, stickers, watermark |
| `symbol-small.svg` | **24 px and below** (favicon, Quick Settings tile). It has a larger camera, island and neck so the holes don't close up |
| `lockup-horizontal*.svg` | Default logo: headers, README, banners (`-color`, `-color-dark`, `-white`) |
| `lockup-stacked.svg` | Square-ish spaces |
| `wordmark.svg` | Name alone, when the symbol is already nearby |
| `app-icon.svg` / `-dark` / `-square` | Store and preview tiles (`-square` is full-bleed, for Google Play) |
| `png/` | Ready-made PNG exports and banners (1280×640, also used as GitHub's social preview) |
| `tools/` | `kit.py` regenerates every SVG and the Android drawables from the geometry |
| `concepts/` | The explored directions (round 1: Gota, Lente, Split Expressive; round 2: the drop inside the Cookie) |
| `archive/split/` | The previous logo ("Split"), kept for reference |

In the app, the adaptive icon is `app/src/main/res/drawable/ic_launcher_*`. It has an Ink
foreground on a Blue 90 background, plus a monochrome layer for themed icons. The Quick Settings
tile uses the small cut (`ic_tile.xml`).

## Usage rules

- **Clear space**: keep a margin around the logo at least the height of the island hole on every side.
- **Minimum size**: the symbol at 16 px (use `symbol-small`), and the horizontal logo at 24 px high.
- **Backgrounds**: Ink or Blue 40 on white or light surfaces. Blue 80 or white on Ink or dark photos.
- **Don't**:
  - stretch the logo or rotate it (the Cookie only turns while it animates);
  - fill the island hole, because the hole *is* the island;
  - add outlines, shadows or gradients;
  - swap the 9-sided Cookie for another shape;
  - set the name in another font.

> This logo has not been through a trademark search. Do one before any commercial use.
