![Sonvra](https://raw.githubusercontent.com/Zeydann/sonvra/v0.4.0/assets/branding/release-banner.png)

# Sonvra

Sonvra is an Android music player written in Kotlin and Jetpack Compose with Material 3 Expressive. It plays local audio, Subsonic and OpenSubsonic servers, public YouTube Music tracks, optional JioSaavn streams, and user-supplied Lossless HTTP addons through isolated source modules. It has no ads, analytics, or tracking SDKs.

## Features

- **Material 3 Expressive UI:** Material You dynamic color, pure black AMOLED theme, spring screen transitions, floating pill mini player with wavy seekbar, and native Compose skeleton loading.
- **Multi-source priority playback:** Local library scanning, Subsonic/OpenSubsonic (token + salt auth, TOFU certificate pinning, per-source opt-in cleartext HTTP), public YouTube Music (including HLS live stations), optional JioSaavn (320 kbps AAC, disabled by default), and **Lossless HTTP Addons** (open `/manifest.json`, `/search`, `/stream/{id}` protocol supporting up to 24-bit Hi-Res FLAC with strict track matching and no bundled server URLs).
- **Home discovery & radio:** Quick Picks, vibe/mood chips, Trending, regional Charts, New Releases, unheard Song Mixes, and randomized Up Next radio from Recently Played.
- **Audio controls & stats:** Built-in 5-band equalizer with presets, per-connection quality settings (Wi-Fi, mobile data, downloads; lossy sources are never labelled lossless), and live **Stats for nerds** (codec, bitrate, sample rate, bit depth, lossless indicator).
- **Synced lyrics:** Expressive synced and plain lyrics from LRCLIB, KuGou, and YouTube Music, cached offline, with an optional **Keep screen on in lyrics** toggle.
- **Offline downloads & playlists:** Playlists, favorites, public YouTube playlist import, and ranged offline downloads stored in app-private storage and verified with Media3 before completion.
- **Optional update check:** Checks GitHub Releases at most once a day and opens the release page in your browser (no auto-install).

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

## Unofficial sources and addons

YouTube Music support lives in two isolated modules (`:source-ytmusic` using NewPipe Extractor for public search/streams/artwork, and `:innertube` for public Home shelves, Up Next radio, and track lyrics). Sonvra is not affiliated with Google, YouTube, JioSaavn, or any addon provider, and it hosts no media. Sources and addons are installed and used at your own responsibility, and unofficial sources may break or violate those services' terms. Turn off **YouTube Music (unofficial)** in Settings to disable every YouTube Music runtime path, and keep **Allow YouTube Music downloads** off unless you opt in.

## Optional sign-in

Two read-only sign-in options exist in Settings. Official Google OAuth (`youtube.readonly`) lists your playlists for one-way import when a client id is compiled in, though Google documents that custom URI schemes may be refused on Android. Unofficial YouTube Music web sign-in opens Google's own login page in a restricted WebView, stores only session cookies encrypted in Android Keystore (`noBackupFilesDir`), never sees your password, and never writes to your account. Signing out wipes the encrypted session and authenticated Home cache immediately.

## Privacy

- No ads, telemetry, crash reporters, or Firebase SDKs.
- Lyrics lookup sends only title, artist, album, and duration to LRCLIB and KuGou; turn off **Fetch lyrics online** in Settings to stop all lyric requests.
- Update checks send at most one HTTPS GET every 24 hours to `api.github.com` with no token and a generic `Sonvra/<version>` User-Agent (GitHub sees your IP address and that User-Agent). Turn off **Check for updates** in Settings to stop all update requests.
- `android:allowBackup="false"`, secrets stay in `noBackupFilesDir`, and downloads stay in app-private storage. See `SECURITY.md` for details.

## Credits

- [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0-or-later) — public YouTube Music extraction.
- [AppAuth for Android](https://github.com/openid/AppAuth-Android) (Apache-2.0) — optional read-only Google OAuth PKCE flow.
- [LRCLIB](https://lrclib.net/) & KuGou — synced and plain lyrics lookup.
- [Metrolist](https://github.com/MetrolistGroup/Metrolist) (GPL-3.0) — study reference for lyrics UI/sync and InnerTube session lifecycle.
- [BitChord](https://github.com/kushagrasinghx/BitChord) (GPL-3.0) — study reference for Sources ordering UX, lyrics sync, and the open HTTP addon protocol.
- [LastWave](https://github.com/Clash-Projects/LastWave-Native) (GPL-3.0) — study reference for the open HTTP lossless addon protocol.

## License

Licensed under **GPL-3.0-or-later**. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for full license terms and third-party notices.
