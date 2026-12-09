<p align="center">
  <img src="assets/branding/play-store-icon-512.png" alt="Sonvra" width="128" height="128">
</p>

# Sonvra

Sonvra is an Android music player written in Kotlin and Jetpack Compose with Material 3. It plays local audio, Subsonic and OpenSubsonic servers, and public YouTube Music tracks through isolated source modules. It has no ads, analytics, or tracking SDKs.

## Features

- Local library scanning, playlists, favorites, search, and playback controls.
- Subsonic and OpenSubsonic sources with token + salt auth, TOFU certificate pinning, and per-source opt-in cleartext HTTP.
- Public YouTube Music search, streaming (including HLS live stations), public playlist import, and opt-in offline downloads.
- Per-connection audio quality settings (Wi-Fi, mobile data, downloads). Lossy sources are never labelled lossless.
- Synced and plain lyrics from LRCLIB, KuGou, and YouTube Music, cached on device.
- Offline downloads stored in app-private storage and verified with Media3 before completion.
- Optional in-app update notice against GitHub Releases (opens the release page in your browser; no auto-install).

## Install

1. Download `sonvra-vX.Y.Z.apk` from the [Releases](https://github.com/Zeydann/sonvra/releases) page.
2. Verify the APK SHA-256 against the hash in the release notes (on Windows: `Get-FileHash -Algorithm SHA256 sonvra-vX.Y.Z.apk`; on Linux/macOS: `sha256sum sonvra-vX.Y.Z.apk`).
3. Allow installs from your browser or file manager in Android settings, then open the APK.

Official release APK signing certificate SHA-256:

```text
0F:20:57:22:2A:58:BD:B2:16:A6:B2:7B:B9:D3:AC:EF:F9:BC:EE:F1:DB:B0:A0:35:D4:7C:FA:8B:2B:1F:9A:D0
```

## Build from source

Requirements: JDK 21 and Android SDK platform 37.2.

```bash
./gradlew testDebugUnitTest lintDebug
./gradlew assembleDebug
./gradlew installDebug
```

Optional build configuration in `local.properties` (ignored by git; see `local.properties.example`):

- `sonvra.google.clientId`: Google OAuth client id to enable official read-only YouTube account playlist import (see `docs/google-oauth-setup.md`). Without it, sign-in stays disabled and public link import still works.

Signed release builds read keystore properties from outside the repository; see `docs/release.md`.

## Unofficial YouTube Music source

YouTube Music support lives in two isolated modules (`:source-ytmusic` using NewPipe Extractor for public search/streams/artwork, and `:innertube` for public Home shelves, Up Next radio, and track lyrics). Sonvra is not affiliated with Google or YouTube, hosts no media, and unofficial endpoints may break without notice. Turn off **YouTube Music (unofficial)** in Settings to disable every YouTube Music runtime path, and keep **Allow YouTube Music downloads** off unless you opt in.

## Optional sign-in

Two read-only sign-in options exist in Settings. Official Google OAuth (`youtube.readonly`) lists your playlists for one-way import when a client id is compiled in, though Google documents that custom URI schemes may be refused on Android. Unofficial YouTube Music web sign-in opens Google's own login page in a restricted WebView, stores only session cookies encrypted in Android Keystore (`noBackupFilesDir`), never sees your password, and never writes to your account. Signing out wipes the encrypted session and authenticated Home cache immediately.

## Privacy

- No ads, telemetry, crash reporters, or Firebase SDKs.
- Lyrics lookup sends only title, artist, album, and duration to LRCLIB and KuGou; turn off **Fetch lyrics online** in Settings to stop all lyric requests.
- Update checks send at most one HTTPS GET every 24 hours to `api.github.com` with no token and a generic `Sonvra/<version>` User-Agent (GitHub sees your IP address and that User-Agent). Turn off **Check for updates** in Settings to stop all update requests.
- `android:allowBackup="false"`, secrets stay in `noBackupFilesDir`, and downloads stay in app-private storage. See `SECURITY.md` for details.

## License and credits

Licensed under GPL-3.0-or-later. See `LICENSE` and `NOTICE` for third-party licenses and study references.
