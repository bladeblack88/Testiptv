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


## Radio
The supplied UnisGPT v489 APK contains separate radio components:
- `RadioController`, `MainActivityRadioKt`, `MainActivityRadioUiKt`
- `RadioRecordClient` with endpoints `https://app-api.radiorecord.ru/api/stations/` and `https://app-api.radiorecord.ru/api/station/history/?id=`
- Yandex Music radio endpoints including `https://api.music.yandex.net/rotor/stations/list` and `https://radio.api.music.yandex.ru/radio/v1/stations`

UniTV currently integrates the Radio Record station catalogue and playback in a separate RADIO tab, including search and local favourites. The station parser accepts common stream and artwork fields because the API response schema may evolve.

Yandex Music radio is account-dependent. Its catalogue endpoints are identified in the APK, but playback of personalized Yandex radio requires an authorized account/session; UniTV does not extract or reuse private tokens from UnisGPT. Yandex integration is therefore not enabled yet.

The app recreates the source app's broad TV/radio workflow and dark automotive layout; it does not copy proprietary UnisGPT source code or bundled artwork pixel-for-pixel.
