# Changelog

All notable changes to ClearOS TV Launcher are documented in this file.

## [v7.7.1.3] - 2026-12-23
### Fixed
- Replaced `ADJUST_TOGGLE_MUTE` with an explicit `isStreamMute(STREAM_MUSIC)` check calling `ADJUST_UNMUTE` or `ADJUST_MUTE` for reliable mute/unmute toggling on Xiaomi Google TV 14.
- Mapped Xiaomi PatchWall button (`192`) to mute/unmute while keeping `KEYCODE_ALL_APPS` assigned to the App Library.

## [v7.7.1.2] - 2026-12-23
### Fixed
- Enabled `volume_pauses_filter` support for smooth continuous volume hold-repeat on Xiaomi Google TV 14.
- Updated `VolumeKeys` fallback to use explicit `STREAM_MUSIC` adjustment, `220ms` repeat delay, `65ms` repeat interval, and held-key tracking.

## [v7.7.1.1] - 2026-12-23
### Changed
- Restored the Network speed toggle row inside Quick Settings (below Bluetooth).
- Kept the Network speed overlay enabled by default.

## [v7.7.1.0] - 2026-12-23
### Changed
- Reorganized Quick Settings to show essential controls with Launcher settings placed directly below Wi-Fi.
- Moved Next wallpaper, Calm mode, Sleep timer, and Play/Pause media controls into Launcher settings.
### Added
- Added seven theme presets under `themes/`.

## [v7.1.0] - 2026-12-23
### Changed
- Wired the RAM manager shortcut directly to Xiaomi's `com.xiaomi.mitv.tvmanager/.boost.ProcessManagerActivity` with fallback to the built-in cleaner.

## [v7.0.x] - 2026-12-23
### Added
- Added YouTube `preview_program` fallback querying in `WatchNextHelper`.
- Added live weather display to the `ClockDream` screensaver.
### Changed
- Shortened Trakt poster cache TTL to 10 minutes and increased row limit to 16 items.
- Balanced poster card dimensions (`72x102dp`) to prevent clipping above the dock.

## [v6.9.x] - 2026-12-22
### Added
- Added `afternoon` wallpaper mood slot (`morning`, `afternoon`, `evening`, `night`).
- Added optional bottom-right `NetworkSpeedOverlay` pill.
### Changed
- Switched air-quality calculation to Indian CPCB AQI derived from `PM2.5` and `PM10`, refreshed every 15 minutes.
- Made the All Apps modal full-screen edge-to-edge.
- Added Bluetooth ACL state deduplication and a 10-second per-device cooldown in `SystemStatusBanner`.
- Updated the Movie Info dialog to dark glass styling with Trailer, Stremio, and Wikipedia buttons.
