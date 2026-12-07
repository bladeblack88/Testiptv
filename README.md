# UniTV

Free-source Android IPTV and internet radio player for the Changan UNI-S head unit. The app is restricted to Russian-language TV and radio sources.

## Principles
- Use public, keyless catalogues and publicly reachable streams only.
- No paid IPTV subscriptions, Xtream credentials, account tokens, UnisGPT private APIs, Radio Record app API, or Yandex Music authorization.
- Public listing does not automatically mean every broadcaster stream is licensed for every territory. Users are responsible for observing broadcaster terms and local law.

## TV sources
- Only TV playlist: `https://iptv-org.github.io/iptv/countries/ru.m3u`
- The international playlist is not used.

The iptv-org project describes its collection as publicly available IPTV channels. Its playlist/database code is released under the Unlicense. The copyright and availability conditions of each underlying broadcaster stream remain separate.

## Radio source
- Radio Browser public API filtered by `language=Russian`: `https://de1.api.radio-browser.info/json/stations/search?language=Russian`
- App-side language validation also excludes stations not marked Russian.
- Fallback API mirrors: `https://de2.api.radio-browser.info`, `https://nl1.api.radio-browser.info`

Radio Browser documents its API as free and open source and permits use in free and non-free software. It does not require an API key. Individual station streams are hosted by station operators and can change or become unavailable.

## EPG
UniTV reads an XMLTV URL from the M3U header when the playlist provides `x-tvg-url`, `url-tvg`, or `tvg-url`. The iptv-org EPG repository provides tools and source definitions for generating guides; it does not promise one universal hosted XMLTV feed. EPG is therefore shown only when the selected playlist includes a working guide URL.

## Features
- Landscape-first Android UI for automotive screens
- Media3 ExoPlayer
- M3U/M3U8 parsing with `tvg-id`, `tvg-logo`, and `group-title`
- Channel categories, search, favourites and channel logos
- XMLTV current-programme parsing when an EPG URL is present
- Russian-language Radio Browser station directory, search, logos, playback and favourites

## Build
Open this project in Android Studio with Android SDK Platform 35 installed, then run the `app` configuration or use **Build > Build APK(s)**.

GitHub Actions workflow: `.github/workflows/android.yml`.

No APK has been verified as built yet. Test on the target Changan head unit before relying on it in a vehicle.

## Project structure
- `app/src/main/java/ru/unitv/app/MainActivity.kt` — TV/radio UI, public playlist loading, M3U/XMLTV parsing and playback
- `app/src/main/java/ru/unitv/app/RadioController.kt` — Radio Browser directory integration
- `app/src/main/AndroidManifest.xml` — minimal network permissions and landscape launcher
