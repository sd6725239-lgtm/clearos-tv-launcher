# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability in ClearOS TV Launcher, please report it privately rather than opening a public issue.

1. Open the repository **Security** tab on GitHub.
2. Select **Report a vulnerability** (GitHub Private Vulnerability Reporting).

If private reporting is not enabled on the repository, open a minimal issue requesting a private channel without posting exploit details.

## What to Include

- The affected component (for example, `launcher/`, `themes/`, or a specific class).
- Steps to reproduce the issue.
- Android / Google TV version and device model tested.
- Potential impact and any suggested remediation.

## What Not to Include in Public Issues

- Personal IP addresses, Wi-Fi names (SSIDs), or local network topologies.
- Device serial numbers, Bluetooth MAC addresses, or ADB keys.
- API keys, OAuth tokens, or account credentials.
- Unpatched exploit proofs of concept.

## Scope

Security issues in scope include:

- Unintended data exposure or unsafe exported components in `com.gathin.tvhome`.
- Mishandling of overlay or accessibility permissions (`HomeKeyService`).
- Unsafe intent handling or path traversal in theme/config loading (`ThemeProvider`).
- Hardcoded credentials or accidental leakage of sensitive files in commits.

ADB debugging provides elevated shell access on the TV by design. Always disable USB debugging and Wireless debugging when setup and testing are complete.
