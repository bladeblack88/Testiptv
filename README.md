# UniTV

Android IPTV player for the Changan UNI-S head unit.

## Features
- Android/Kotlin native app, landscape-first interface
- Media3 ExoPlayer playback (HLS and supported Media3 formats)
- M3U/M3U8 parsing with `tvg-id`, `tvg-logo`, and `group-title`
- Channel categories, search, favourites and channel logos
- Best-effort discovery of playlist and XMLTV EPG URLs from the UnisGPT catalogue
- Public IPTV-org Russia list as a fallback source

## IPTV sources
- Catalogue URL: `https://unisgpt.ru/tv/playlists.json`
- Fallback M3U: `https://iptv-org.github.io/iptv/countries/ru.m3u`

The catalogue schema has not been independently documented. The app uses tolerant discovery of playlist URL fields and reports when it cannot understand the response. Only use streams you are authorized to access.

## Build
Open this project in Android Studio with Android SDK Platform 35 installed, then run the `app` configuration or use **Build > Build APK(s)**.

No APK is committed yet. Build and test on the target Changan head unit before relying on it in a vehicle.

## Project structure
- `app/src/main/java/ru/unitv/app/MainActivity.kt` — app UI, catalogue/M3U/XMLTV parsing and playback
- `app/src/main/AndroidManifest.xml` — minimal network permissions and landscape launcher
