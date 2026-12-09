# Local Release Signing and Publishing

Sonvra releases are built and signed locally on the maintainer's machine. No
keystore or password is ever stored in this repository.

## 1. Create a release keystore (one-time)

Run `keytool` from your JDK outside the repository directory:

```powershell
keytool -genkeypair `
  -keystore "$env:USERPROFILE\sonvra-release.jks" `
  -storetype PKCS12 `
  -alias sonvra `
  -keyalg RSA `
  -keysize 4096 `
  -validity 10000
```

Back up the keystore and its passwords in at least two separate offline places
(for example, an encrypted password manager and an offline drive). Losing the
release keystore or passwords means no future update can be installed over
existing user installs.

## 2. Configure Gradle properties (outside the repo)

Add these four properties to `%USERPROFILE%\.gradle\gradle.properties` (or pass
them as environment variables):

```properties
SONVRA_KEYSTORE_PATH=C:/path/to/sonvra-release.jks
SONVRA_KEYSTORE_PASSWORD=your_store_password
SONVRA_KEY_ALIAS=sonvra
SONVRA_KEY_PASSWORD=your_key_password
```

Never place these values in the repository's `gradle.properties` or commit any
keystore file. If any property is missing, release builds fail with a clear
error instead of falling back to the debug key.

## 3. Suggest the next version and verify the notes generator

Check commits since the last tag and get a SemVer recommendation (`minor + 1` if
any `feat` or breaking change exists, otherwise `patch + 1`):

```powershell
.\scripts\release.ps1 suggest
.\scripts\release.ps1 selftest
```

## 4. Build and verify the release APK

Update `sonvra.versionName` in `gradle.properties` (single source of truth;
`versionCode` is derived as `major * 10000 + minor * 100 + patch`), commit on
`main`, then run:

```powershell
.\scripts\release.ps1 build -Version 0.2.0
```

This requires a clean working tree on `main`, runs unit tests and lint, builds
the R8-minified signed APK, verifies the signing certificate SHA-256 against the
expected release fingerprint, checks APK metadata and permissions, records the
build commit in `release-out\build-commit.txt`, and writes
`release-out\sonvra-v0.2.0.apk` and `release-out\notes.md`.

To regenerate notes independently without rebuilding:

```powershell
.\scripts\release.ps1 notes -Version 0.2.0
```

Review `release-out\notes.md` before publishing and polish any awkward wording by
hand without changing the meaning.

## 5. Install and smoke-test on a device

Install `release-out\sonvra-v0.2.0.apk` on a test device (`adb install -r` over
an existing release to verify in-place upgrade, or clean install if none is
present), run the release smoke checks, and record the verified APK SHA-256 in
`release-out\tested-sha256.txt`.

## 6. Publish to GitHub Releases

Only after the device test passes:

```powershell
.\scripts\release.ps1 publish -Version 0.2.0
```

This verifies the clean tree, signing certificate SHA-256, tested APK hash, and
build-commit guard (refusing if any file outside `README.md`, `docs/`, or
`scripts/` changed since the build commit), pushes `main` and the `v0.2.0` tag,
creates the GitHub Release with `gh`, downloads the uploaded APK to confirm its
SHA-256 matches the local file, and cleans up `release-out` and
`app\build\outputs\apk\release` only after the hashes match. It never touches
your keystore.
