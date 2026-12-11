# Security policy

## Reporting a vulnerability

Please do not open a public issue for a security problem. Use GitHub's private
vulnerability reporting for this repository:

<https://github.com/Zeydann/sonvra/security/advisories/new>

Include the affected version or commit, the steps to reproduce, and the impact.
You should get an acknowledgement within a few days. Please give a reasonable
window to ship a fix before publishing details.

## Supported versions

Only the latest milestone build on the default branch is supported. There are no
maintained release branches yet.

## How Sonvra handles security

- **No tracking.** No ads, analytics, telemetry, crash-reporting SDKs or
  Firebase components are included. The app makes network requests only for
  features the user turns on.
- **No hosted media.** Sonvra is a client. It does not host, proxy or distribute
  music. Sources connect directly to servers the user configures.
- **Credentials.** Source passwords are stored encrypted with an AES-256/GCM
  key held by Android Keystore. Ciphertext lives in `noBackupFilesDir`. The
  source id is bound as associated data, so a secret cannot be decrypted under a
  different source. Passwords are not written to URLs, logs or crash reports.
  Use the in-app redaction helper when adding logging around requests.
- **HTTPS by default.** Cleartext HTTP is denied by a single shared OkHttp
  policy. A user may opt in per source; even then only that source's own host is
  allowed, and redirects to other hosts are rejected. Lyrics and artwork stay
  HTTPS-only. Media3 playback uses a host-scoped variant of the same gate
  because Media3 does not carry the source tag.
- **Bad certificates.** A self-signed certificate is never trusted silently.
  Sonvra shows its SHA-256 fingerprint and requires confirmation, then stores
  the pin per source. A changed fingerprint blocks the source until the user
  confirms the new one.
- **Least privilege.** The app requests audio read access, notifications for
  playback and downloads, and foreground-service permissions. It does not
  request contacts, location, camera, microphone or broad storage access.
- **Backups.** `android:allowBackup="false"`, and secrets live outside any backup
  location, so a device backup cannot carry another user's credentials.
  Downloaded audio is stored in the app's private directory and is explicitly
  excluded from cloud backup and device transfer.
- **Downloads.** A download is fetched from the source that issued the track,
  over the same shared OkHttp client and HTTPS policy as streaming. Signed or
  tokenised media URLs are never logged, and the URL is resolved again rather
  than reassembled when it expires. A transfer writes to a `.part` file and is
  renamed only after its size is verified and Media3 can open it; a file that
  fails verification is deleted. File names are sanitised before they touch the
  filesystem.
- **Third-party services and addons.** Spotify import, when added, must use the
  official Web API. Any unofficial service integration is kept in its own Gradle
  module so it can be removed without touching the rest of the app. Sonvra is not
  affiliated with Google, YouTube, Spotify, JioSaavn, or any addon provider, and
  it hosts no media. Sources and addons are installed and used at the user's own
  responsibility; unofficial sources may break or violate those services' terms.
- **Optional YouTube Music source.** The `:source-ytmusic` module uses NewPipe
  Extractor from JitPack, pinned to a tested version. It reads public content
  only, sends no account cookies or credentials, is enabled by default on a
  fresh install, and has a Settings kill switch that blocks every runtime path
  (search, playback, warm-up). Downloading from it is a separate opt-in, off by
  default, behind a one-time warning, and obeys the same kill switch. It is not
  an official YouTube or Google client.
- **Isolated InnerTube module and optional YouTube Music web session.** The
  `:innertube` module handles public discovery shelves and, when the user opts
  in after a one-time consent dialog, read-only authenticated Home shelves,
  YouTube Music playlists/Liked Songs listing, one-way playlist import, and
  account display-name lookup (`account/account_menu`).
  - **Transport & host allowlist:** requests go exclusively to
    `music.youtube.com` / `youtube.com` over HTTPS through the single shared
    OkHttp client carrying the cleartext default-deny interceptor. Public
    discovery requests never attach cookies or `Authorization` headers.
  - **Hardened login & credential storage:** `YouTubeLoginActivity` is
    non-exported, restricts WebView navigation to Google/YouTube HTTPS sign-in
    hosts, blocks external schemes and file/content access, has no JS bridge,
    never reads passwords, and clears all WebView cookies, cache, storage, and
    form data on completion or cancellation. Only the resulting session cookies
    (and optional display name) are stored in the Keystore-backed `SecretStore`
    under `noBackupFilesDir`, never in Room, DataStore, backups, or logs.
  - **Per-request auth & rotation:** `SAPISIDHASH` is derived per request from
    the stored session. Rotated `Set-Cookie` headers returned by YouTube are
    merged back into the encrypted store without logging. `Redaction` strips
    cookie headers, `Authorization`, and rotated Google cookie names
    (`__Secure-1PSID*`, `__Secure-3PSID*`, `SAPISID*`, `LOGIN_INFO`).
  - **Read-only & cache isolation:** only read-only `browse`, `next` (for Up
    Next radio suggestions and track lyrics tab discovery), and `account_menu`
    calls are made; no mutations exist. Authenticated Home shelves are stored
    in Room (`home_cache`, `authenticated = 1`) with a 30-minute TTL, are never
    read while signed out, and are deleted immediately on sign-out or session
    expiry (`NeedsReauth` → "Sign in again", with no retry loop).
  - **Lyrics providers:** `:lyrics-lrclib`, `:lyrics-kugou`, and YouTube Music
    lyrics in `:innertube` all use the shared HTTPS-only OkHttp client, send no
    device identifiers or tracking, and stop immediately when "Fetch lyrics
    online" is turned off.
  - **Signing out:** **Settings → YouTube account → Sign out** wipes the
    encrypted session, display name, and authenticated Room cache immediately.
- **Google account sign-in.** Optional and only present when the build was given
  a client id. The `:account-google` module talks to Google's official OAuth 2.0
  endpoints and YouTube Data API v3 over HTTPS, with the shared OkHttp client.
  - Scope is exactly `https://www.googleapis.com/auth/youtube.readonly`. No
    email, profile, Drive or write scope is requested. The app never sees or
    asks for the account password.
  - Authorization code with PKCE (`S256`) plus `state` and `nonce`. The redirect
    activity is exported only because the browser must reach it, and it
    compares scheme, host and path exactly before accepting a code; anything
    else is ignored. The request is launched in a Custom Tab, never an embedded
    WebView. There is no client secret, because an installed app cannot keep
    one.
  - The refresh token is stored by the same Keystore-backed secret store as
    source passwords (AES-256/GCM, `noBackupFilesDir`, account key as associated
    data). Access tokens are held in memory only. A single mutex-guarded refresh
    keeps parallel callers from racing. `invalid_grant` moves the UI to "Sign in
    again" instead of crashing or retrying forever.
  - Disconnecting revokes the grant at Google on a best-effort basis, then wipes
    the refresh token and cached channel and cancels a running import.
  - Authorization codes, tokens, state and nonces never reach logs, the database
    or backups. The redaction helper knows OAuth parameter names.
  - Google's own documentation notes that custom URI schemes are not supported
    on Android for installed clients. Consent may therefore be refused; the app
    degrades to a friendly error and public-link import still works. This is a
    documented limitation, not a silent fallback.
  - There is no Google Play services dependency and no backend server.
  - Setup and the current limits (Testing-mode tokens expire after 7 days,
    verification required for public use) are in `docs/google-oauth-setup.md`.
- **Playlist import.** A pasted public link is accepted only over HTTPS, on a
  known YouTube host, with a playlist id, and is read by the existing public
  extractor. Imported rows keep the remote playlist id and last-synced time; the
  write goes through the playlist repository. Account import uses the flows
  above. Neither path registers a link intent filter, so the app cannot be
  opened by an arbitrary URL.
- **In-app update notice.** Checks `https://api.github.com/repos/Zeydann/sonvra/releases/latest`
  at most once every 24 hours over HTTPS through the shared OkHttp client with
  no token, a generic `Sonvra/<version>` User-Agent, and `If-None-Match` ETag
  caching. No auto-install or `REQUEST_INSTALL_PACKAGES` permission is used;
  Download opens the browser only for URLs starting with
  `https://github.com/Zeydann/sonvra/releases/`. Turn off "Check for updates" in
  Settings to stop all update requests.

## Out of scope

- A server the user configures being malicious or misconfigured.
- Loss of data caused by clearing app storage or uninstalling the app.
- Vulnerabilities in third-party servers, routers or operating systems.
