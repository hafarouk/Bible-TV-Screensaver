# Asset provenance and licensing — TV Bible Screensaver 2.0

## The window
`sky_*.jpg`, `sill_lit.png` and `sill_day.png` are made by `tools/make_skies.py` from the app's own original window scene (v1.71), with no outside photos. Each sky is the same view re-lit for the weather; the day sill has the lantern's flame put out.

## Bible texts
The Arabic Smith–Van Dyck (1865) and English King James Version (1769), both public domain. Machine-readable source: https://github.com/midvash/bible-data. `scripts/build_verse_library.py` pairs them by book, chapter and verse and marks the 72 "Read me when…" mood verses.

## Weather, places and holidays (live, free, no account)
Open-Meteo (forecast and city search), BigDataCloud (place names), ipwho.is (last-resort location), Nager.Date (public holidays).

## Icons and fonts
Weather icons: VELTHON's own, drawn in code (`WxIcon.java`). Fonts: Google Sans, Noto Naskh Arabic and Sofia Sans Extra Condensed (SIL Open Font License, in `fonts/`), the same as Velthon Launcher. Music: Paz y Espacio (`music/`), as in 1.71.

## Original branding and audio
`velthon_original.b64` is the original Velthon mark. `scripts/prepare_media.py` synthesizes the original ambient music.
