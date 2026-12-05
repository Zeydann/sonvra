# Sonvra

![Sonvra](assets/branding/sonvra-wordmark.svg)

Android music player. Local library, pluggable sources, lossless where the
source actually provides it. No ads, no trackers, no analytics.

Material 3 only, single activity, Kotlin and Compose.

## Status

Milestone 6b of 9: pluggable sources. Subsonic and OpenSubsonic servers can be
added, tested, prioritised, browsed and searched alongside the local library.
An optional, isolated YouTube Music module can search public tracks and resolve
their audio. Each source reports what it can actually deliver, and playback
never upgrades a lossy stream to a lossless label.

## Sources

Sources are isolated Gradle modules behind one contract. A track is always
resolved through the source that issued its id; Sonvra never silently swaps in
a different recording from another source.

- Search fans out across enabled sources in priority order. Every group is
  labelled with the source it came from, and a failing source shows its own
  error instead of disappearing.
- The Subsonic module uses the official API with token + per-request salt
  authentication. The password is never placed in a URL.
- Quality is chosen per connection (Wi-Fi or mobile data) in Settings. A
  source that cannot provide lossless is asked for the closest lossy level and
  its stream is never relabelled as lossless.
- Self-signed certificates use trust-on-first-use: the SHA-256 fingerprint is
  shown before it is trusted, and a changed fingerprint blocks the source until
  it is confirmed again.
- Cleartext HTTP is off by default. It can be enabled per source, applies only
  to that source's own host, and is rejected everywhere else.
- YouTube Music is a separate, optional module using NewPipe Extractor against
  public content only. It has no account, cookie or premium path, is off by
  default, and can be switched off at any time in Settings. It is not an
  official YouTube or Google client and may stop working without notice.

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

## Privacy and security

Sonvra has no ads, trackers, analytics or Firebase SDKs. It hosts no media and
is not affiliated with Google, YouTube or Spotify. See `SECURITY.md` for the
full security policy and how to report a problem.

## License

GPL-3.0. See `LICENSE` and `NOTICE`.
