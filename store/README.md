# Torann — Google Play store assets

## Contents

| Path | What |
|---|---|
| `metadata/android/en-US/` | Listing in **fastlane supply** layout: `title.txt` (29/30), `short_description.txt` (79/80), `full_description.txt` (2830/4000), `changelogs/<versionCode>.txt` (release notes per versionCode), `images/` |
| `metadata/android/{fr-FR,it-IT,de-DE,es-ES}/` | Translated listings (title, short and full description) |
| `translations/ga-IE/` | Irish listing. Kept outside the fastlane tree because Irish isn't confirmed as a Play listing language: check *Manage translations* in Play Console and move it to `metadata/android/ga-IE/` if Irish is offered |
| `graphics/icon-512.png` | 512×512 32-bit PNG app icon (full-bleed; Play applies the rounded mask) |
| `graphics/feature-graphic.png` | 1024×500 feature graphic (brand, tablet Live screen and a share card) |
| `graphics/phone/*.png` | 7 captioned 1080×1920 (9:16) phone screenshots |
| `graphics/tablet/*.png` | 6 captioned 2560×1440 (16:9) tablet screenshots, copied to both the 7" and 10" slots (`sevenInchScreenshots`, `tenInchScreenshots`) |
| `privacy-policy.md` | Privacy policy draft (Play requires one because the app uses the microphone and location) |
| `raw-screenshots/` | Uncaptioned captures from the demo build (`tablet/` = 2560×1600 Pixel Tablet emulator, landscape) |
| `tools/make_store_assets.py` | Regenerates all graphics from `raw-screenshots/` |
| `tools/fonts/Inter.ttf` | Inter typeface, SIL Open Font License (`OFL.txt`) |

## Regenerate graphics

```
python3 store/tools/make_store_assets.py      # needs Pillow + rsvg-convert
```
Edit captions in `SCREENS` (phone) and `TABLET_SCREENS` (tablet) inside the script.

## Retake screenshots

Screenshots come from the **demo** build type (`./gradlew :app:assembleDemo`, app id `app.torann.demo`). It seeds 30 days of synthetic readings and notes around public places in central Dublin and replaces the microphone with a synthetic signal, so no real user data or locations appear in the store. Capture phone shots on a 1080×1920 emulator and tablet shots on a 2560×1600 landscape tablet emulator, with the system-UI demo mode on (clean status bar). Share-card images come from the app's own render (`cache/exports/` via `adb exec-out run-as app.torann.demo cat …`).

## Website

The marketing site and privacy policy live in `docs/` and are served by GitHub Pages at https://eamonnmag.github.io/torann-android/
(Settings → Pages → Deploy from a branch → `main` / `/docs`). Regenerate images with
`python3 store/tools/make_site_assets.py`. The site makes no third-party requests (self-hosted Inter, no analytics).

## Upload

**Manual:** Play Console → *Grow → Store presence → Main store listing*. Paste the texts and upload the icon, feature graphic and phone screenshots in order.

**fastlane:** `fastlane supply --metadata_path store/metadata/android --skip_upload_apk --skip_upload_aab` (needs a Play service-account JSON key).

## Play Console settings (suggested)

- **App category:** Tools. **Tags:** decibel meter, sound meter, noise meter
- **Contact details:** an email address is required
- **Privacy policy URL:** https://eamonnmag.github.io/torann-android/privacy.html (served by GitHub Pages from `docs/`) and fill in the contact email first
- **Data safety:** audio, location and notes are processed and stored only on the device, and nothing is sent to the developer. Export happens only when the user starts it through the share menu. Map tiles are loaded from OpenFreeMap, which sees the device's IP address and the map area requested, and the opt-in “Show place name” on share images sends approximate coordinates to the platform geocoder (Google on most devices); check how Google's current Data safety guidance classifies that before answering.
- **Content rating:** complete the questionnaire (no user-generated content is shared, no ads)

## Listing keywords

The title and short description cover the main search terms people use for this kind of app: *decibel*, *noise meter*, *dBA*, *noise log*. The full description repeats related terms in natural sentences: *sound level meter*, *noise level*, *noise map*, *construction*, *traffic*, *neighbour*, *calibration*, *CSV export*. This follows Play's policy against keyword stuffing and unverifiable superlatives. These terms are an informed guess, not keyword-volume data. Once the app is live, check the *Store listing acquisition* reports in Play Console and adjust.

## Still to do before publishing

- Release signing (upload key) and a release AAB: `./gradlew :app:bundleRelease`
- Host the privacy policy and add the contact email
- Have a native speaker review the app and listing translations (French, Italian, German, Spanish, Irish)
- Optional: localized screenshots; recapture the phone screenshots (they predate the new logo colours on the Live screen)
