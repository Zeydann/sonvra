# Google sign-in setup (YouTube account import)

Sonvra can import your own YouTube playlists into local Sonvra playlists. The
feature is optional: a source build has no client id, so sign-in is disabled and
Settings explains why. Public playlist import by pasted link needs none of this.

This document is for people building Sonvra from source. It contains no
credentials. The client id is a public identifier, but it is still kept out of
version control so each builder uses their own Google project.

## What the app asks Google for

- One scope only: `https://www.googleapis.com/auth/youtube.readonly`.
- It lists the signed-in channel's playlists and playlist items, and reads
  video snippets for those items (title, channel, duration, category, status).
- It never requests email, profile, Drive or write access. No password is ever
  requested, stored, or seen by the app.
- Requests go to `https://www.googleapis.com/youtube/v3` and
  `https://oauth2.googleapis.com` over HTTPS with the shared OkHttp client.

## 1. Create a Google Cloud project

1. Open <https://console.cloud.google.com/> and create a project (or reuse one).
2. **APIs & Services → Library → YouTube Data API v3 → Enable.**

Listing playlists costs 1 quota unit per call; reading video details costs 1 per
call for up to 50 ids. The default quota is **10,000 units per day** per
project, which is plenty for personal use. A quota wall is shown as its own
state in Settings; it is not treated as a broken connection.

## 2. Configure the OAuth consent screen

1. **APIs & Services → OAuth consent screen.**
2. User type **External**, then fill in the app name and support email.
3. Add the scope `.../auth/youtube.readonly`.
4. While the app is in **Testing**, add the Google account you will sign in with
   as a **test user** (up to 100). Refresh tokens issued in Testing mode expire
   after **7 days**, so you re-consent about once a week.
5. For a public release, submit the app for verification. `youtube.readonly` is
   a sensitive scope, so Google requires a review; without it, only test users
   can sign in.

## 3. Create the OAuth client

Create an OAuth client id of type **Desktop app**.

The app uses the installed-app PKCE flow: authorization code with
`code_challenge`/`S256`, no client secret. Google documents that custom URI
schemes are not supported on Android for installed-app clients, and the redirect
is the Android-style custom scheme derived from the client id:

```
com.googleusercontent.apps.<CLIENT_ID_WITHOUT_SUFFIX>:/oauth2redirect
```

Because of that, consent may be refused. That is a known limitation of using
this flow without Google Play services: sign-in fails with a friendly error and
the public-link importer still works. The redirect and authorization hop sit
behind a small interface (`YouTubeAccountRepository`), so switching to a
loopback or backend redirect later does not touch the rest of the app.

Do **not** create a client secret and do **not** paste one into the app. An
installed app cannot keep a secret; PKCE is the proof for this flow.

### Package name and SHA-1 (only if you use an Android-type client)

If you later switch to a Google Sign-In / Android OAuth client, Google asks for
the application id and the signing certificate fingerprint. Sonvra's
application id is:

```
app.sonvra
```

Debug keystore fingerprint:

```
keytool -list -v -keystore ~/.android/debug.keystore \
  -alias androiddebugkey -storepass android -keypass android
```

Release keystore fingerprint (use your own keystore and alias):

```
keytool -list -v -keystore /path/to/release.jks -alias <alias>
```

Add both SHA-1 values to the same OAuth client so debug and release builds can
sign in. The fingerprints are not secret, but the release keystore is.

## 4. Put the client id in the build

Resolution order (first non-blank wins):

1. Gradle property `-Psonvra.google.clientId=...`
2. `sonvra.google.clientId=...` in `local.properties`
3. Environment variable `SONVRA_GOOGLE_CLIENT_ID`

`local.properties` is ignored by git. See `local.properties.example`. The id
must end in `.apps.googleusercontent.com`.

When no id is present the app still builds and runs. Settings shows the
"YouTube account is not set up in this build" state and offers public playlist
import instead.

## 5. Build and test

```
./gradlew assembleDebug
```

Device-only checks are listed in `sonvra-notes/device-checks.md` (outside this
repository): a real consent round trip cannot be verified on the JVM.

## What stays on the device

- The refresh token is stored by the existing Keystore-backed `SecretStore`
  (AES-256/GCM key inside AndroidKeyStore, ciphertext in `noBackupFilesDir`, the
  account key bound as associated data). Access tokens live in memory only.
- The channel title and avatar reference are cached as a small JSON blob in the
  same encrypted store, so Settings can show the account before the first
  network call.
- Disconnecting revokes the grant at Google when reachable, then wipes the
  refresh token and cached channel. Codes, state and tokens are never logged.
