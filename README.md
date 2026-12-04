# Sonvra

![Sonvra](assets/branding/sonvra-wordmark.svg)

Android music player. Local library, pluggable sources, lossless where the
source actually provides it. No ads, no trackers, no analytics.

Material 3 only, single activity, Kotlin and Compose.

## Status

Milestone 3 of 9: Media3 playback with background service and queue, plus the
local device library (MediaStore scan, Room cache, songs, albums, artists,
liked, downloads, and search).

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
