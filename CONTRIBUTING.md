# Contributing

Contributions, bug reports, and documentation improvements are welcome.

## Prerequisites

- **JDK 17** (or compatible with the Gradle wrapper in `launcher/`)
- **Android SDK** with Platform 34 (`compileSdk 34`, `minSdk 26`, `targetSdk 34`)
- **ADB** for deploying and testing on an Android TV / Google TV device or emulator
- Git

## Getting Started

1. Fork and clone the repository:
   ```bash
   git clone https://github.com/sd6725239-lgtm/clearos-tv-launcher.git
   cd clearos-tv-launcher
   ```
2. Build the debug APK:
   ```bash
   cd launcher
   ./gradlew assembleDebug
   ```
3. Run unit tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```

## Configuration for Local Testing

- Do **not** commit real API keys, tokens, personal coordinates, or `local.properties`.
- For Trakt and TMDB testing, replace the placeholders locally in `launcher/app/src/main/java/com/gathin/tvhome/TraktHelper.java`:
  - `YOUR_TRAKT_CLIENT_ID`
  - `YOUR_TMDB_API_KEY`
- Optional sunrise/sunset and weather coordinates can be set locally in `launcher/app/src/main/res/values/config.xml` (`latitude` and `longitude`).

## Pull Request Guidelines

- Keep changes focused on a single fix or feature.
- Preserve existing package identity (`com.gathin.tvhome`) and compatibility with `minSdk 26` / `targetSdk 34`.
- Follow the formatting rules in `.editorconfig`.
- Verify that `./gradlew assembleDebug` succeeds before opening a PR.
- Include device model and Android / Google TV version in your test notes.
- Never include build outputs, `.gradle/` caches, `local.properties`, personal screenshots containing private network details, or credentials in commits.

## Reporting Bugs

Use the [Bug Report](.github/ISSUE_TEMPLATE/bug_report.yml) template and redact any personal identifiers (IP addresses, SSIDs, serial numbers, API keys) from logs.
