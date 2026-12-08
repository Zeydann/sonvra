# Sonvra

![Sonvra](assets/branding/sonvra-wordmark.svg)

Android music player. Local library, pluggable sources, lossless where the
source actually provides it. No ads, no trackers, no analytics.

Material 3 only, single activity, Kotlin and Compose.

## Status

Milestone 7 of 9: Google sign-in and playlist import. Subsonic and
OpenSubsonic servers can be added, tested, prioritised, browsed and searched
alongside the local library. Songs can be downloaded and played with no
connection. The built-in YouTube Music module can search public tracks and
resolve their audio. Playlists can be imported from a public YouTube link, or
from the user's own YouTube account after an optional read-only sign-in. Each
source reports what it can actually deliver, and playback never upgrades a lossy
stream to a lossless label.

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

Sonvra's YouTube Music integration is split into two isolated Gradle modules so
either can be removed cleanly without affecting local or Subsonic playback:

- **`:source-ytmusic`** uses NewPipe Extractor against public content only for
  search, audio stream resolution, artwork, and public playlist link import.
- **`:innertube`** talks to YouTube Music's web InnerTube endpoints over HTTPS
  through the shared OkHttp client (with the cleartext default-deny policy) for
  public discovery shelves on Home and, when you opt in to signing in, read-only
  authenticated features.

Sonvra is not affiliated with Google or YouTube, hosts no media, and unofficial
endpoints may stop working without notice. The first run shows a one-time notice
linking here. The kill switch in Settings ("YouTube Music (unofficial)") removes
the source from search, Home discovery, library listing, and playback
immediately, including after a restart.

#### Optional YouTube Music sign-in (read-only)

You can optionally sign in through Settings using Google's own sign-in page in a
hardened in-app WebView (after a one-time consent dialog).

- **What it reads:** personalized Home shelves (`FEmusic_home`), your YouTube
  Music playlists (`FEmusic_liked_playlists`) and Liked Songs (`VLLM` /
  `FEmusic_liked_videos`) under **Library → Playlists → YouTube Music**, track
  lists for one-way playlist import, and your account display name
  (`account/account_menu`). Access is strictly read-only: Sonvra never likes,
  adds, edits, or deletes anything on your account.
- **What is cached and where:**
  - Session cookies and the optional display name are encrypted with AES-256/GCM
    in Android Keystore under `noBackupFilesDir` (`SecretStore`) and are never
    written to Room, DataStore, backups, or logs. Rotated `Set-Cookie` values
    from YouTube responses are merged back into the encrypted store silently.
    All WebView cookies, cache, storage, and form data are wiped immediately
    after sign-in or cancellation.
  - Authenticated Home shelves are cached in Room (`home_cache`, flagged
    `authenticated = 1`) with a 30-minute TTL, strictly isolated from signed-out
    public shelves (`authenticated = 0`), and never read while signed out.
- **How to sign out:** open **Settings → YouTube account**, tap **Sign out** on
  the YouTube Music card, and confirm. Sonvra immediately wipes the encrypted
  cookie jar, cached display name, and authenticated Home cache. Playlists you
  already imported into Sonvra stay on the device.

## Playlist import

Two ways to bring a YouTube playlist into a local Sonvra playlist. Both show the
same review step before anything is saved, and both write through the ordinary
playlist repository, so imported playlists behave like ones you made yourself.

- **Paste a link.** No account and no sign-in. The link must be HTTPS on a known
  YouTube host with a playlist id, and it is read through the same public NewPipe
  extractor as the rest of the YouTube Music source, so the source kill switch
  still applies. No intent filter is registered for links: you paste the URL.
- **Your own account.** Optional, read-only, and off unless the build has a
  Google OAuth client id (see `docs/google-oauth-setup.md`). Settings shows the
  connected channel, and you pick which playlists to import. The app asks Google
  for `youtube.readonly` and nothing else, uses authorization code with PKCE S256
  and state/nonce checks, and keeps the refresh token in the Keystore-backed
  secret store. Access tokens are memory-only. There is no client secret, no
  embedded WebView, and no cookie or session scraping.

Each entry is matched against the YouTube Music source. A match keeps the exact
YouTube video id as the track id; an entry that is unavailable, private, or not
music is listed as not found with a reason instead of being dropped silently.
You can import into a new playlist or add to an existing one, entries keep their
order, and re-importing the same list does not duplicate tracks.

Imported playlists remember where they came from. "Update from YouTube" pulls the
current list one way; if you edited the local playlist since the last import, the
app asks whether to keep your version or replace it with the remote one.
Disconnecting the account revokes the grant when Google is reachable, wipes the
stored refresh token and cached channel, and cancels a running import.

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

Lyrics are fetched in priority order over HTTPS through three pluggable
providers, preferring synchronized timestamps over plain text:

1. **[LRCLIB](https://lrclib.net)** (`:lyrics-lrclib`) — open, community-maintained
   database with synced LRC and plain lyrics (with title-noise cleanup for
   YouTube videos).
2. **KuGou** (`:lyrics-kugou`) — public HTTPS synced-LRC fallback (`lyrics.kugou.com`)
   matched by cleaned title, artist, and duration.
3. **YouTube Music** (`:innertube`) — native track lyrics (`MPLYt_...`) matched
   by video id for YouTube Music tracks when the YouTube Music source is enabled.

LRCLIB and KuGou receive only song title, artist, album, and duration; no
account, device identifier, or listening history is sent. Lyrics are cached on
the device so they still appear offline. Turn off "Fetch lyrics online" in
Settings to disable all lyric network requests; cached lyrics remain available.

When providers publish line timestamps rather than per-word timings, the lyrics
screen highlights one line at a time and sweeps each wrapped visual line
sequentially left to right in lockstep with playback; no word-level timing is
invented.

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

The app builds and runs without a Google OAuth client id; sign-in is then
disabled and Settings says so. To enable account playlist import, see
`docs/google-oauth-setup.md` and put the id in `local.properties` (ignored by
git, template in `local.properties.example`).

## Privacy and security

Sonvra has no ads, trackers, analytics or Firebase SDKs. It hosts no media and
is not affiliated with Google, YouTube or Spotify. See `SECURITY.md` for the
full security policy and how to report a problem.

## License

GPL-3.0. See `LICENSE` and `NOTICE`.
