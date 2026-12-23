<p align="center">
  <img src="./assets/banner.jpg" alt="ClearOS Banner" width="760" />
</p>

<h1 align="center">ClearOS</h1>

<p align="center">
  A lightweight, ad-free custom home screen built for <strong>every Google TV and Android TV</strong> (Android 8.0+, tested on <strong>Xiaomi X Series 2024 · Google TV 14</strong>).<br/>
  Built on top of <a href="https://github.com/Gathin23/cleanyourtv">Gathin23/cleanyourtv</a> and tuned for a calm, uncluttered Apple TV-style layout.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Google%20TV%20%7C%20Android%20TV-0ea5e9?style=flat-square" alt="Platform" />
  <img src="https://img.shields.io/badge/SDK-26%E2%80%9334-10b981?style=flat-square" alt="SDK" />
  <img src="https://img.shields.io/badge/Release-v7.7.1.3-6366f1?style=flat-square" alt="Release" />
  <img src="https://img.shields.io/badge/License-MIT-f59e0b?style=flat-square" alt="License" />
</p>

## Preview
<p align="center">
  <img src="./assets/preview.jpg" alt="ClearOS TV Interface Preview" width="840" />
</p>

## Screenshots
| All Apps | Quick Settings | Movie Info |
|---|---|---|
| <img src="./assets/all-apps.jpg" width="260" /> | <img src="./assets/quick-settings.jpg" width="260" /> | <img src="./assets/movie-info.jpg" width="260" /> |

## Build from source
```bash
cd launcher
./gradlew assembleDebug
```
Output APK: `launcher/app/build/outputs/apk/debug/app-debug.apk`.  
Before building, replace `YOUR_TRAKT_CLIENT_ID` and `YOUR_TMDB_API_KEY` in `TraktHelper.java`, and optionally set your `latitude`/`longitude` in `launcher/app/src/main/res/values/config.xml` for sunrise/sunset moods and weather.

## What it does
- **Clean 4-column dock + edge-to-edge All Apps** — No sponsored rows, no recommendations from the stock launcher.
- **Mood-based wallpaper rotation** — Shuffle rotation across four slots: `morning`, `afternoon`, `evening`, and `night`, driven by local sunrise and sunset times.
- **Compact Quick Settings drawer** — Full-height right-side glass panel with TV Settings, Picture, Sound, Wi-Fi, Launcher settings, Bluetooth, Network speed toggle, and Apps.
- **Launcher settings** — Hold Settings for 2 seconds (or tap it in Quick Settings) for Next wallpaper, Network speed, Calm mode, Sleep timer (`Off` / `15` / `30` / `60 min`), Play/Pause media, RAM manager, theme presets, and Trakt.
- **Floating system status pill** — Compact top-right overlay with vector icons for Wi-Fi, Ethernet, Bluetooth (with battery level and 10s flap cooldown), USB drives, and headphones.
- **Live network speed meter** — Bottom-right `↓ / ↑` pill powered by `TrafficStats`, enabled by default and toggleable from Quick Settings.
- **Watch Next & Trakt/TMDB posters** — Local Android TV Watch Next (including YouTube preview rows) and family-safe Trakt/TMDB poster cards with a glass Movie Info dialog (Trailer, Stremio, Wikipedia).
- **Live weather & Indian CPCB AQI** — Open-Meteo weather with Indian CPCB AQI calculated from `PM2.5` and `PM10`, refreshed every 15 minutes.
- **Screensaver (`ClockDream`)** — Idle clock over your rotating wallpapers with live weather.
- **Xiaomi remote fixes** — Smooth continuous Volume hold-repeat via `volume_pauses_filter`, and explicit mute/unmute toggle on PatchWall (`192`).

## Tech stack
- **Language:** Java (Android)
- **UI:** Android XML layouts, Material vector drawables, `RecyclerView`, `GradientDrawable` glass panels
- **SDK:** `minSdk 26` · `targetSdk 34` (Android 14 / Google TV 14)
- **Build system:** Gradle (debug APKs built offline with `assembleDebug`)
- **System APIs:**
  - `AccessibilityService` (`HomeKeyService`) for remote key routing and Sleep timer
  - `SYSTEM_ALERT_WINDOW` for the status pill, network speed meter, and Calm mode tint
  - `TrafficStats`, `AudioManager`, `ConnectivityManager`, `BluetoothDevice`, `TvContract` (`READ_EPG_DATA`)
- **Theme system:** JSON presets loaded from `/sdcard/Android/data/com.gathin.tvhome/files/config.json` via `ThemeProvider`

## Remote key mapping (default)
| Button | Keycode | Action |
|---|---|---|
| Hold Home | `hold:KEYCODE_HOME` | Open Quick Settings |
| All Apps | `KEYCODE_ALL_APPS` | Open App Library |
| PatchWall | `192` (`KEYCODE_BUTTON_5`) | Toggle Mute / Unmute |
| YouTube | `KEYCODE_BUTTON_3` | Open YouTube |

## Install via ADB
```bash
adb connect <TV_IP>:<PORT>
adb push xiaomi-x2024-v7.7.1.3.apk /data/local/tmp/tvhome.apk
adb shell pm install -r /data/local/tmp/tvhome.apk
adb shell appops set com.gathin.tvhome SYSTEM_ALERT_WINDOW allow
adb shell pm grant com.gathin.tvhome android.permission.BLUETOOTH_CONNECT
adb shell pm grant com.gathin.tvhome android.permission.ACCESS_FINE_LOCATION
adb shell settings put secure enabled_accessibility_services com.gathin.tvhome/.HomeKeyService
adb shell settings put secure accessibility_enabled 1
adb shell am start -n com.gathin.tvhome/.MainActivity
```

## Themes
Included presets live in [`themes/`](./themes/):
- `clearos-calm-yoga` — soft teal-obsidian glass
- `clearos-amoled-night` — pure black, minimal glow
- `clearos-warm-diwali` — warm amber-obsidian
- `clearos-frost-light` — brighter frosted glass
- `clearos-midnight-blue` — deep blue night tone
- `clearos-forest-zen` — dark forest green
- `clearos-sunset-ember` — warm ember tone
- `clearos-christmas` — pine-green seasonal preset (Dec 24–26)

Apply any preset without rebuilding the APK:
```bash
adb push themes/clearos-christmas/config.json /data/local/tmp/config.json
adb shell "content write --uri content://com.gathin.tvhome.theme/config.json < /data/local/tmp/config.json && rm -f /data/local/tmp/config.json"
adb shell am force-stop com.gathin.tvhome
adb shell settings put secure enabled_accessibility_services com.gathin.tvhome/.HomeKeyService
adb shell settings put secure accessibility_enabled 1
adb shell am start -n com.gathin.tvhome/.MainActivity
```

## Privacy
No personal API keys, local IP addresses, MAC addresses, or geographic coordinates are stored in this repository.
