<p align="center">
  <img src="./assets/banner.jpg" alt="ClearOS Banner" width="760" />
</p>

# ClearOS TV Launcher

A lightweight, ad-free custom home screen for Android TV and Google TV devices (Android 8.0+, tested on Xiaomi X Series 2024 running Google TV 14).

## Overview

ClearOS is a fork/customization based on [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv) with the package identifier `com.gathin.tvhome`. It replaces cluttered stock launcher interfaces with a minimal dock, full-screen app library, themeable wallpaper rotation, quick settings drawer, floating system status overlays, and optional media integrations.

## Screenshots and Previews

> **Note:** The images below are UI concept previews representing the launcher layout and design goals rather than raw frame captures from every firmware revision.

<p align="center">
  <img src="./assets/preview.jpg" alt="ClearOS Home UI Preview" width="840" />
</p>

| All Apps | Quick Settings | Movie Info |
|---|---|---|
| <img src="./assets/all-apps.jpg" alt="All Apps Preview" width="260" /> | <img src="./assets/quick-settings.jpg" alt="Quick Settings Preview" width="260" /> | <img src="./assets/movie-info.jpg" alt="Movie Info Preview" width="260" /> |

## Features

- **Home Screen & Dock**: Configurable 4-column dock (`dock_apps`) with glass styling, ambient glow, and clean top status header.
- **Full-Screen App Library**: Edge-to-edge 4-column grid of installed TV and sideloaded apps with full-bleed banners and focus highlights.
- **Quick Settings Drawer**: Right-side full-height glass panel with shortcuts for TV Settings, Picture, Sound, Wi-Fi, Launcher Settings, Bluetooth, Network Speed toggle, and Apps.
- **Launcher Settings**: Accessible by holding the Settings pill for 2 seconds or from Quick Settings. Includes wallpaper/theme options, RAM manager shortcut, Trakt connection, Next wallpaper, Network speed toggle, Calm mode, Sleep timer (`Off` / `15` / `30` / `60 min`), and Play/Pause media controls.
- **Mood-Based Wallpaper Rotation**: Shuffle rotation across four time-of-day groups (`morning`, `afternoon`, `evening`, `night`) calculated from local sunrise and sunset times when coordinates are configured.
- **Floating System Status Pill**: Compact top-right overlay (`SYSTEM_ALERT_WINDOW`) with Material vector icons for Wi-Fi, Ethernet, Bluetooth (including per-device state deduplication, 10s cooldown, and battery level alerts), USB storage, and audio output changes.
- **Live Network Speed Meter**: Optional bottom-right `↓ / ↑` overlay powered by `TrafficStats` (enabled by default; toggleable in Quick Settings).
- **Calm Mode & Sleep Timer**: Warm low-brightness tint overlay that suppresses status pills while active, paired with an automatic sleep timer via `HomeKeyService`.
- **Weather & Indian CPCB AQI**: Open-Meteo weather integration with Indian CPCB AQI calculation derived from `PM2.5` and `PM10`, cached for 15 minutes.
- **Watch Next & Trakt/TMDB Integration**: Reads local Android TV `watch_next_program` and YouTube `preview_program` rows, with optional Trakt OAuth device login and TMDB poster lookup. Includes family-safe certification filtering and a glass Movie Info dialog with Trailer (YouTube), Stremio, and Wikipedia shortcuts.
- **Screensaver (`ClockDream`)**: Minimal idle clock over rotating wallpapers with live weather display.
- **Remote Key Mapping**: Supports `HomeKeyService` remapping, `volume_pauses_filter` for smooth continuous volume hold-repeat on Xiaomi Google TV 14, and explicit `isStreamMute` mute/unmute toggling.

## Supported Android and Google TV Versions

- **Minimum SDK**: Android 8.0 Oreo (`minSdk 26`)
- **Target / Compile SDK**: Android 14 (`targetSdk 34`, `compileSdk 34`)
- **Tested Hardware**: Xiaomi X Series 2024 (`MiTV-MZTU0`, Google TV 14)

Other Android TV and Google TV devices running API 26–34 should work, though vendor-specific remote keycodes and firmware shortcuts (such as Xiaomi's `com.xiaomi.mitv.tvmanager`) vary by model.

## Requirements

- For installing the APK:
  - Android TV / Google TV device (API 26+)
  - ADB over USB or Wireless debugging enabled temporarily for setup
- For building from source:
  - JDK 17
  - Android SDK with Platform 34

## Installation Instructions

1. Download or build the APK (`releases/xiaomi-x2024-v7.7.1.3.apk` or `launcher/app/build/outputs/apk/debug/app-debug.apk`).
2. Connect over ADB and install:
   ```bash
   adb connect <TV_IP>:<PORT>
   adb push xiaomi-x2024-v7.7.1.3.apk /data/local/tmp/tvhome.apk
   adb shell pm install -r /data/local/tmp/tvhome.apk
   ```
3. Grant required permissions and enable `HomeKeyService`:
   ```bash
   adb shell appops set com.gathin.tvhome SYSTEM_ALERT_WINDOW allow
   adb shell pm grant com.gathin.tvhome android.permission.BLUETOOTH_CONNECT
   adb shell pm grant com.gathin.tvhome android.permission.ACCESS_FINE_LOCATION
   adb shell settings put secure enabled_accessibility_services com.gathin.tvhome/.HomeKeyService
   adb shell settings put secure accessibility_enabled 1
   adb shell am start -n com.gathin.tvhome/.MainActivity
   ```
4. Turn off Wireless debugging and USB debugging once setup is complete.

> **Important:** Installing an update or running `am force-stop com.gathin.tvhome` on Android TV clears `enabled_accessibility_services`. Re-run the `settings put secure` commands above afterward.

## Build Instructions

```bash
git clone https://github.com/sd6725239-lgtm/clearos-tv-launcher.git
cd clearos-tv-launcher/launcher
./gradlew assembleDebug
```

The compiled debug APK is written to:

```text
launcher/app/build/outputs/apk/debug/app-debug.apk
```

To run unit tests:

```bash
./gradlew testDebugUnitTest
```

## Configuration Instructions

### API Keys (Trakt & TMDB)

The repository source contains placeholders rather than live credentials. Before building a release with Trakt/TMDB posters enabled, replace these values locally in `launcher/app/src/main/java/com/gathin/tvhome/TraktHelper.java`:

- `YOUR_TRAKT_CLIENT_ID` — your Trakt application Client ID
- `YOUR_TMDB_API_KEY` — your TMDB v3 API key

Alternatively, users can enter a Trakt Client ID at runtime inside **Launcher settings → Connect Trakt**.

### Location Coordinates (Weather & Sunrise/Sunset)

Set your coordinates in `launcher/app/src/main/res/values/config.xml`:

```xml
<string name="latitude" translatable="false">YOUR_LATITUDE</string>
<string name="longitude" translatable="false">YOUR_LONGITUDE</string>
```

When left blank, wallpaper moods default to fixed `07:00` / `18:30` sunrise/sunset times and weather defaults to `0.0, 0.0`.

### Remote Key Mapping

Default mapping in `config.xml` / `config.json`:

| Button | Keycode | Action |
|---|---|---|
| Hold Home | `hold:KEYCODE_HOME` | Open Quick Settings |
| All Apps | `KEYCODE_ALL_APPS` | Open App Library |
| PatchWall (Xiaomi) | `192` (`KEYCODE_BUTTON_5`) | Toggle Mute / Unmute |
| YouTube (Xiaomi) | `KEYCODE_BUTTON_3` | Launch YouTube |

## Permissions Explanation

| Permission | Purpose |
|---|---|
| `INTERNET` | Fetching Open-Meteo weather/AQI, Trakt watchlist, and TMDB metadata/posters |
| `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` | Detecting Wi-Fi and Ethernet state changes for the status pill |
| `ACCESS_FINE_LOCATION` | Optional; used to display the connected Wi-Fi SSID on Android 10+ |
| `BLUETOOTH` (≤ API 30) / `BLUETOOTH_CONNECT` (API 31+) | Optional; reading Bluetooth device names and battery percentages |
| `SYSTEM_ALERT_WINDOW` | Rendering the status pill, network speed meter, and Calm Mode overlay |
| `READ_EPG_DATA` | Reading local Android TV Watch Next and YouTube preview rows |
| `KILL_BACKGROUND_PROCESSES` | Supporting the fallback background app cleaner |
| `WRITE_SECURE_SETTINGS` | Allowing `ThemeProvider` writes from ADB shell |
| `BIND_ACCESSIBILITY_SERVICE` | Routing remote shortcut keys, Sleep timer, and `volume_pauses_filter` |

## Privacy and Security

- Do not commit personal API keys, Wi-Fi names, IP addresses, or coordinates to forks.
- Weather requests go directly from the device to Open-Meteo; Trakt and TMDB requests occur only when configured.
- Disable USB debugging and Wireless debugging after installation.
- See [SECURITY.md](./SECURITY.md) for vulnerability reporting instructions.

## Theme System

Runtime themes are JSON files placed at `/sdcard/Android/data/com.gathin.tvhome/files/config.json` (written via `ThemeProvider` so the launcher UID owns the file).

Included presets under [`themes/`](./themes/):

- `clearos-calm-yoga` — muted teal-obsidian glass
- `clearos-amoled-night` — pure black background, reduced glow
- `clearos-warm-diwali` — warm amber-obsidian palette
- `clearos-frost-light` — brighter frosted glass appearance
- `clearos-midnight-blue` — deep navy night palette
- `clearos-forest-zen` — dark forest green tone
- `clearos-sunset-ember` — warm ember dark palette
- `clearos-christmas` — seasonal pine-green palette

Apply a preset without rebuilding:

```bash
adb push themes/clearos-calm-yoga/config.json /data/local/tmp/config.json
adb shell "content write --uri content://com.gathin.tvhome.theme/config.json < /data/local/tmp/config.json && rm -f /data/local/tmp/config.json"
adb shell am force-stop com.gathin.tvhome
adb shell settings put secure enabled_accessibility_services com.gathin.tvhome/.HomeKeyService
adb shell settings put secure accessibility_enabled 1
adb shell am start -n com.gathin.tvhome/.MainActivity
```

Wallpapers placed in `/sdcard/Android/data/com.gathin.tvhome/files/wallpapers/` remain untouched when swapping `config.json`.

## Troubleshooting

- **Quick Settings or PatchWall button stops working after an update/force-stop**: Re-enable `com.gathin.tvhome/.HomeKeyService` using the `settings put secure` commands in the installation section.
- **Volume button only steps by 1 when held**: Set `"consume_volume_keys": false` and `"volume_pauses_filter": true` in `config.json`.
- **Theme changes do not appear**: Ensure `config.json` is written through `content://com.gathin.tvhome.theme/config.json` rather than copied directly into `Android/data/` as the `shell` user.
- **Bluetooth banner shows generic name**: Grant `android.permission.BLUETOOTH_CONNECT`.
- **Wi-Fi banner omits SSID**: Grant `android.permission.ACCESS_FINE_LOCATION`.

## Known Limitations

- Prebuilt APK files in `releases/` are debug-signed builds intended for sideloading.
- On some firmware builds, `AccessibilityService` key filtering can conflict with Bluetooth remotes entering deep sleep; disable `HomeKeyService` temporarily if diagnosing remote hardware disconnects.
- Direct RAM manager launch targets Xiaomi's `com.xiaomi.mitv.tvmanager/.boost.ProcessManagerActivity` and falls back to the built-in cleaner on non-Xiaomi devices.
- Trakt and TMDB require user-supplied credentials when building from source.
- Preview images in `assets/` are concept mockups and may differ visually from specific firmware configurations.

## Licence and Attribution

- Licensed under the [MIT License](./LICENSE).
- Built upon [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv).
- Uses [Open-Meteo](https://open-meteo.com/) for weather and air-quality data.
- Contributor guidelines: [CONTRIBUTING.md](./CONTRIBUTING.md) · [CODE_OF_CONDUCT.md](./CODE_OF_CONDUCT.md)
