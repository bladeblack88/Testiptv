# UniTV

Android companion player for the Changan UNI-S head unit. Russian-language UI and Russian TV/radio catalogue filters; public, free services only.

## Implemented
- Russian IPTV playlist from IPTV-org, M3U parsing, channel groups, search, logos, favourites and XMLTV EPG when a playlist supplies its EPG URL.
- Russian-language Radio Browser catalogue, station search, logos, favourites and playback.
- Media3 playback with Android MediaSession metadata, intended to expose play/pause and track title to system/car media controls.
- Restore the last selected TV channel or radio station when the catalogue is available.
- Russian speech recognition commands for switching TV/radio, filtering favourites, searching, pausing and resuming. Speech recognition depends on a compatible Android recognition service installed on the head unit.
- Fuel journal: local entries for date, litres, price per litre and odometer, stored on the device.
- Navigation shortcut: sends a destination to an installed geo/navigation app, with Yandex Maps web fallback.
- Current weather by city through Open-Meteo geocoding and forecast APIs; no API key or subscription.

## Free sources
- TV: `https://iptv-org.github.io/iptv/countries/ru.m3u`
- Radio: Radio Browser API with Russian-language filtering.
- Weather: Open-Meteo API.
- Navigation: opens the user's installed navigation app; route quality and available apps are external to UniTV.

## Important limits / next parity work
The supplied UnisGPT v489 APK contains more vehicle-specific features than can be reproduced by a normal Android application alone. Its code references climate controls, vehicle/CAN sensor dashboards, steering diagnostics, engine temperature, winter mode, DVR functions, driver diary/reminders, local music, podcasts, Yandex Music and a voice assistant. These are not all implemented yet.

- Climate, CAN/vehicle sensors, steering wheel vehicle commands and DVR require the matching Changan/OEM services, hardware interfaces and permissions. UniTV will not fake vehicle readings or send undocumented car-control commands.
- Yandex Music and personalized Yandex Radio can require an authorized user account. They are not enabled in the free-only build; no private token is copied from UnisGPT.
- Voice recognition relies on the system recognizer; it is not the same as the original cloud/real-time assistant.
- EPG appears only if a working XMLTV URL is provided by the selected playlist.
- Public IPTV listings do not guarantee that each broadcaster stream is licensed or continuously available in every country.

## Build
Open in Android Studio with Android SDK Platform 35 and JDK 17, or let GitHub Actions build the debug APK.

Workflow: `.github/workflows/android.yml`.

A successful build and on-device test are still required before installation in the vehicle.
