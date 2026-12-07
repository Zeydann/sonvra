# Sonvra

![Sonvra](assets/branding/sonvra-wordmark.svg)

Android music player. Local library, pluggable sources, lossless where the
source actually provides it. No ads, no trackers, no analytics.

Material 3 only, single activity, Kotlin and Compose.

## Status

Milestone 6c of 9: pluggable sources and offline downloads. Subsonic and
OpenSubsonic servers can be added, tested, prioritised, browsed and searched
alongside the local library. Songs can be downloaded and played with no
connection. The built-in YouTube Music module can search public tracks and
resolve their audio. Each source reports what it can actually deliver, and
playback never upgrades a lossy stream to a lossless label.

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
- YouTube Music is a separate, isolated module using NewPipe Extractor against
  public content only. It has no account, cookie or premium path. It is enabled
  by default but can be switched off at any time in Settings; when off, it is
  absent from search, playback and warm-up.

### YouTube Music (unofficial)

Sonvra's YouTube Music source accesses only public content through an
unofficial extractor. It is not affiliated with Google or YouTube, hosts no
media, sends no account cookies or credentials, and may stop working without
notice. The first run shows a one-time notice linking here. The kill switch in
Settings ("YouTube Music (unofficial)") removes the source from search
fan-out and blocks playback immediately, including after a restart.

## Downloads

A downloaded song plays from app-private storage, so it works with no
connection and no server. Files live under the app's own directory, are
excluded from cloud backup and device transfer, and never appear in the shared
Music, Download or DCIM folders.

- One queue keyed by source and track id. It survives a restart: a run that was
  interrupted resumes from the last byte the server still has, and a link that
  expired is resolved again before the transfer continues.
- Wi-Fi only is on by default. Downloads pause instead of running on metered
  data until you allow it in Settings.
- Quality follows the download level in Settings and the same capability rules
  as streaming: Subsonic serves the original file when the server allows it,
  otherwise a transcode; YouTube Music serves audio only. A transcoded file is
  never labelled lossless, and the saved file records the codec, bitrate,
  sample rate and container it actually has.
- Every file is checked before it counts as downloaded: the byte count must
  match and Media3 must be able to open it. A file that fails is deleted and
  the row shows why.
- Free space is checked before a transfer starts. A download that cannot
  succeed, such as a missing track or a full disk, stops with a reason instead
  of retrying forever.
- YouTube Music downloads are off by default, need their own Settings toggle,
  and show a one-time warning before the first file. The source kill switch
  removes download capability along with search and playback.

Downloads need two foreground-service permissions, `FOREGROUND_SERVICE_DATA_SYNC`
for the transfer itself and `POST_NOTIFICATIONS` for the progress notification
with Pause and Cancel. No storage permission is requested: the files are private
to the app and removed when you uninstall it or clear its data.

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
