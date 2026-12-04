# Sonvra

![Sonvra](assets/branding/sonvra-wordmark.svg)

Android music player. Local library, pluggable sources, lossless where the
source actually provides it. No ads, no trackers, no analytics.

Material 3 only, single activity, Kotlin and Compose.

## Status

Milestone 5 of 9: Now Playing shows synchronized lyrics from LRCLIB with
line highlighting, auto-scroll, and tap-to-seek, backed by a local cache.

## Lyrics

Lyrics come from [LRCLIB](https://lrclib.net), an open, community-maintained
lyrics database. Sonvra sends only the song title, artist, album, and duration
to look up a match; no account, device identifier, or listening history is sent.
Lyrics are cached on the device so they still appear offline. Turn off
"Fetch lyrics online" in Settings to disable all lyric network requests; cached
lyrics remain available.

## Build

Requirements: JDK 21, Android SDK with platform 37.2.

```
./gradlew assembleDebug
./gradlew installDebug
```

Unit tests and lint:

```
./gradlew testDebugUnitTest
./gradlew lintDebug
```

## License

GPL-3.0. See `LICENSE` and `NOTICE`.
