# Sonvra

![Sonvra](assets/branding/sonvra-wordmark.svg)

Android music player. Local library, pluggable sources, lossless where the
source actually provides it. No ads, no trackers, no analytics.

Material 3 only, single activity, Kotlin and Compose.

## Status

Milestone 4 of 9: Room is the single source of truth for favorites, listening
history and playlists, with full playlist editing (create, rename, delete with
undo, reorder, unavailable tracks) and saved sorting and filtering across the
library.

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
