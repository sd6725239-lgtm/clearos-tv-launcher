# Changelog

## v7.7.1.3 — 2026-12-23
- Fixed mute/unmute toggle on Xiaomi Google TV 14 by checking `isStreamMute(STREAM_MUSIC)` and explicitly calling `ADJUST_UNMUTE` or `ADJUST_MUTE`.
- Mapped PatchWall (`192`) to mute/unmute while keeping All Apps (`KEYCODE_ALL_APPS`) on the App Library.

## v7.7.1.2 — 2026-12-23
- Enabled `volume_pauses_filter` for smooth continuous Volume hold-repeat on Xiaomi Google TV 14 (`CL/ER/OS/BUG/SOL/05`).
- Updated `VolumeKeys` fallback to explicit `STREAM_MUSIC`, `220ms` delay, `65ms` interval, and held-key tracking.

## v7.7.1.1 — 2026-12-23
- Restored the Network speed toggle in Quick Settings (right below Bluetooth).
- Kept Network speed meter ON by default.

## v7.7.1.0 — 2026-12-23
- Moved extra controls (Next wallpaper, Calm mode, Sleep timer, Play/Pause media) into Launcher settings.
- Kept Quick Settings focused on essential toggles with Launcher settings directly below Wi-Fi.
- Added 7 theme presets under `themes/`.

## v7.1.0 — 2026-12-23
- Wired the RAM manager button directly to Xiaomi's `com.xiaomi.mitv.tvmanager/.boost.ProcessManagerActivity`.

## v7.0.x — 2026-12-23
- Added YouTube `preview_program` support to `WatchNextHelper`.
- Increased Trakt poster cache refresh frequency (10 min) and item count (up to 16).
- Balanced poster card size (`72x102dp`) so the dock stays unclipped.
- Added live weather line to `ClockDream` screensaver.

## v6.9.x — 2026-12-22
- Switched AQI calculation to Indian CPCB scale (`PM2.5` & `PM10`) with 15-minute refresh.
- Added `afternoon` wallpaper mood slot (`morning`, `afternoon`, `evening`, `night`).
- Added live bottom-right `NetworkSpeedOverlay` pill.
- Made All Apps true edge-to-edge full-screen.
- Added Bluetooth ACL state deduplication and 10-second per-device cooldown in `SystemStatusBanner`.
- Upgraded Movie Info dialog to dark glass with Trailer, Stremio, and Wikipedia buttons.
