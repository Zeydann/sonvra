<#
.SYNOPSIS
    Local release build and publish script for Sonvra (no CI).
.DESCRIPTION
    build   - Verifies clean main branch, runs tests + lint, builds signed release APK,
              verifies signing certificate SHA-256 and APK metadata, writes release-out\.
    publish - Verifies clean tree and tested APK hash, pushes main + tag, creates GitHub
              release via gh, verifies uploaded asset hash, cleans local build outputs.
    Never reads or prints keystore secrets, and never modifies or deletes any keystore.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [ValidateSet('build', 'publish')]
    [string]$Command,

    [Parameter(Mandatory = $true)]
    [string]$Version
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$ExpectedCertSha256 = '0F:20:57:22:2A:58:BD:B2:16:A6:B2:7B:B9:D3:AC:EF:F9:BC:EE:F1:DB:B0:A0:35:D4:7C:FA:8B:2B:1F:9A:D0'
$ExpectedApplicationId = 'app.sonvra'
$ExpectedMinSdk = '26'
$ExpectedTargetSdk = '37'

$RequiredPermissions = @(
    'android.permission.INTERNET',
    'android.permission.ACCESS_NETWORK_STATE',
    'android.permission.POST_NOTIFICATIONS',
    'android.permission.READ_MEDIA_AUDIO',
    'android.permission.FOREGROUND_SERVICE',
    'android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK',
    'android.permission.FOREGROUND_SERVICE_DATA_SYNC',
    'android.permission.WAKE_LOCK'
)

$AllowedPermissions = @(
    'android.permission.INTERNET',
    'android.permission.ACCESS_NETWORK_STATE',
    'android.permission.POST_NOTIFICATIONS',
    'android.permission.READ_MEDIA_AUDIO',
    'android.permission.READ_EXTERNAL_STORAGE',
    'android.permission.FOREGROUND_SERVICE',
    'android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK',
    'android.permission.FOREGROUND_SERVICE_DATA_SYNC',
    'android.permission.WAKE_LOCK',
    'android.permission.RECEIVE_BOOT_COMPLETED',
    'app.sonvra.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
)

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$ReleaseOutDir = Join-Path $RepoRoot 'release-out'
$ApkName = "sonvra-v$Version.apk"
$OutApk = Join-Path $ReleaseOutDir $ApkName
$OutNotes = Join-Path $ReleaseOutDir 'notes.md'
$TestedHashFile = Join-Path $ReleaseOutDir 'tested-sha256.txt'
$BuiltReleaseDir = Join-Path $RepoRoot 'app\build\outputs\apk\release'
$BuiltApk = Join-Path $BuiltReleaseDir 'app-release.apk'

function Invoke-NativeCapture([string]$Exe, [string[]]$Arguments) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $Exe @Arguments 2>&1 | ForEach-Object { $_.ToString() }
        return [PSCustomObject]@{
            ExitCode = $LASTEXITCODE
            Lines    = @($output)
        }
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Fail([string]$Message) {
    Write-Error $Message
    exit 1
}

function Parse-Version([string]$Raw) {
    if ($Raw -notmatch '^(\d+)\.(\d+)\.(\d+)$') {
        Fail "Invalid version '$Raw'. Expected strict major.minor.patch (e.g. 0.1.0)."
    }
    $major = [int]$Matches[1]
    $minor = [int]$Matches[2]
    $patch = [int]$Matches[3]
    if ($minor -gt 99 -or $patch -gt 99) {
        Fail "Invalid version '$Raw'. Minor and patch must be in 0..99."
    }
    return [PSCustomObject]@{
        VersionName = $Raw
        VersionCode = ($major * 10000) + ($minor * 100) + $patch
    }
}

function Assert-CleanMain {
    Push-Location $RepoRoot
    try {
        $branch = (& git rev-parse --abbrev-ref HEAD).Trim()
        if ($LASTEXITCODE -ne 0) { Fail 'Failed to read current git branch.' }
        if ($branch -ne 'main') {
            Fail "Release must run on 'main' branch (current branch: '$branch')."
        }
        $dirty = & git status --porcelain
        if ($LASTEXITCODE -ne 0) { Fail 'Failed to check git status.' }
        if ($dirty) {
            Fail "Working tree is not clean. Commit or stash all changes before running release $Command."
        }
    } finally {
        Pop-Location
    }
}

function Resolve-AndroidSdk {
    $candidates = @()
    if ($env:ANDROID_HOME) { $candidates += $env:ANDROID_HOME }
    if ($env:ANDROID_SDK_ROOT) { $candidates += $env:ANDROID_SDK_ROOT }
    $localProps = Join-Path $RepoRoot 'local.properties'
    if (Test-Path $localProps) {
        $sdkLine = Get-Content $localProps | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
        if ($sdkLine) {
            $rawDir = ($sdkLine -split '=', 2)[1].Trim()
            $unescaped = $rawDir -replace '\\\\', '\' -replace '\\:', ':'
            $candidates += $unescaped
        }
    }
    if ($env:LOCALAPPDATA) { $candidates += (Join-Path $env:LOCALAPPDATA 'Android\Sdk') }

    foreach ($dir in $candidates) {
        if ($dir -and (Test-Path (Join-Path $dir 'build-tools'))) {
            return $dir
        }
    }
    Fail 'Android SDK not found. Set ANDROID_HOME or configure sdk.dir in local.properties.'
}

function Find-BuildTool([string]$SdkDir, [string]$ToolName) {
    $buildToolsRoot = Join-Path $SdkDir 'build-tools'
    $versions = Get-ChildItem -Directory $buildToolsRoot | Sort-Object Name -Descending
    foreach ($ver in $versions) {
        $path = Join-Path $ver.FullName $ToolName
        if (Test-Path $path) { return $path }
    }
    Fail "Required Android build tool '$ToolName' not found under $buildToolsRoot."
}

function Format-ColonHex([string]$Hex) {
    $clean = ($Hex -replace '[^0-9A-Fa-f]', '').ToUpperInvariant()
    if ($clean.Length -ne 64) {
        Fail "Unexpected SHA-256 length ($($clean.Length)) while parsing certificate digest."
    }
    return ($clean -replace '(.{2})(?=.)', '$1:')
}

function Get-Sha256Lower([string]$FilePath) {
    return (Get-FileHash -Algorithm SHA256 -Path $FilePath).Hash.ToLowerInvariant()
}

function Print-ManualUploadSteps([string]$Reason) {
    Write-Host ''
    Write-Host "STOPPED: $Reason" -ForegroundColor Yellow
    Write-Host 'Manual upload steps (no tool was installed or logged in):'
    Write-Host "  1. Verify SHA-256 locally:"
    Write-Host "     Get-FileHash -Algorithm SHA256 `"$OutApk`""
    Write-Host "  2. Push main and create/push tag v${Version}:"
    Write-Host "     git push origin main"
    Write-Host "     git tag -s v$Version -m `"Sonvra v$Version`""
    Write-Host "     git push origin v$Version"
    Write-Host "  3. Open https://github.com/Zeydann/sonvra/releases/new"
    Write-Host "     - Tag: v$Version"
    Write-Host "     - Title: Sonvra v$Version"
    Write-Host "     - Notes: paste the contents of release-out\notes.md"
    Write-Host "     - Asset: upload release-out\$ApkName"
    Write-Host "  4. After publishing, download the uploaded asset and compare its SHA-256 with step 1 before deleting release-out\ and app\build\outputs\apk\release\."
}

$parsedVersion = Parse-Version $Version

if ($Command -eq 'build') {
    Assert-CleanMain

    # Confirm gradle.properties version matches requested -Version.
    $gradlePropsPath = Join-Path $RepoRoot 'gradle.properties'
    $propLine = Get-Content $gradlePropsPath | Where-Object { $_ -match '^\s*sonvra\.versionName\s*=' } | Select-Object -First 1
    $configuredVersion = if ($propLine) { ($propLine -split '=', 2)[1].Trim() } else { '' }
    if ($configuredVersion -ne $Version) {
        Fail "gradle.properties has sonvra.versionName='$configuredVersion', expected '$Version'."
    }

    $sdkDir = Resolve-AndroidSdk
    $apksigner = Find-BuildTool $sdkDir 'apksigner.bat'
    $aapt2 = Find-BuildTool $sdkDir 'aapt2.exe'

    Push-Location $RepoRoot
    try {
        Write-Host '==> Running unit tests and lint...'
        & .\gradlew.bat testDebugUnitTest lintDebug
        if ($LASTEXITCODE -ne 0) { Fail 'Unit tests or lint failed.' }

        Write-Host '==> Building signed release APK (R8)...'
        & .\gradlew.bat assembleRelease
        if ($LASTEXITCODE -ne 0) {
            Fail 'assembleRelease failed. Ensure SONVRA_KEYSTORE_PATH, SONVRA_KEYSTORE_PASSWORD, SONVRA_KEY_ALIAS, and SONVRA_KEY_PASSWORD are set in %USERPROFILE%\.gradle\gradle.properties (see docs/release.md).'
        }
    } finally {
        Pop-Location
    }

    if (-not (Test-Path $BuiltApk)) {
        Fail "Expected release APK not found at $BuiltApk."
    }

    Write-Host '==> Verifying APK signature and signing certificate...'
    $sigResult = Invoke-NativeCapture $apksigner @('verify', '--print-certs', $BuiltApk)
    $sigOutput = $sigResult.Lines
    if ($sigResult.ExitCode -ne 0) {
        $sigOutput | ForEach-Object { Write-Host $_ }
        Fail 'apksigner verification failed.'
    }

    $dnLine = ($sigOutput | Where-Object { $_ -match 'certificate DN:' } | Select-Object -First 1)
    $shaLine = ($sigOutput | Where-Object { $_ -match 'certificate SHA-256 digest:' } | Select-Object -First 1)
    if (-not $shaLine) {
        Fail 'Could not read certificate SHA-256 digest from apksigner output.'
    }
    if ($dnLine -and ($dnLine -match 'CN=Android Debug')) {
        Fail "APK is signed with the Android Debug certificate ($dnLine)."
    }

    $rawHex = ($shaLine -split 'digest:', 2)[1].Trim()
    $actualCertSha256 = Format-ColonHex $rawHex
    Write-Host "Signing certificate SHA-256 (read from APK): $actualCertSha256"
    if ($actualCertSha256 -ne $ExpectedCertSha256) {
        Fail "Signing certificate SHA-256 mismatch!`n  Expected: $ExpectedCertSha256`n  Actual:   $actualCertSha256"
    }

    Write-Host '==> Checking APK metadata and permissions...'
    $badgingResult = Invoke-NativeCapture $aapt2 @('dump', 'badging', $BuiltApk)
    $badging = $badgingResult.Lines
    if ($badgingResult.ExitCode -ne 0) { Fail 'aapt2 dump badging failed.' }

    $pkgLine = ($badging | Where-Object { $_ -match '^package:' } | Select-Object -First 1)
    if (-not $pkgLine) { Fail 'Could not read package line from aapt2 dump.' }

    $actualAppId = if ($pkgLine -match "name='([^']+)'") { $Matches[1] } else { '' }
    $actualVersionCode = if ($pkgLine -match "versionCode='([^']+)'") { $Matches[1] } else { '' }
    $actualVersionName = if ($pkgLine -match "versionName='([^']+)'") { $Matches[1] } else { '' }
    $minSdkLine = ($badging | Where-Object { $_ -match "^(?:minSdkVersion|sdkVersion):'([^']+)'" } | Select-Object -First 1)
    $actualMinSdk = if ($minSdkLine -and $minSdkLine -match "^(?:minSdkVersion|sdkVersion):'([^']+)'") { $Matches[1] } else { '' }
    $targetSdkLine = ($badging | Where-Object { $_ -match "^targetSdkVersion:'([^']+)'" } | Select-Object -First 1)
    $actualTargetSdk = if ($targetSdkLine -and $targetSdkLine -match "^targetSdkVersion:'([^']+)'") { $Matches[1] } else { '' }

    $actualPermissions = @(
        $badging |
            Where-Object { $_ -match "^uses-permission: name='([^']+)'" } |
            ForEach-Object { if ($_ -match "^uses-permission: name='([^']+)'") { $Matches[1] } } |
            Sort-Object -Unique
    )

    Write-Host "  applicationId: $actualAppId"
    Write-Host "  versionName:   $actualVersionName"
    Write-Host "  versionCode:   $actualVersionCode"
    Write-Host "  minSdk:        $actualMinSdk"
    Write-Host "  targetSdk:     $actualTargetSdk"
    Write-Host '  permissions:'
    foreach ($perm in $actualPermissions) {
        Write-Host "    - $perm"
    }

    if ($actualAppId -ne $ExpectedApplicationId) {
        Fail "applicationId mismatch: expected '$ExpectedApplicationId', got '$actualAppId'."
    }
    if ($actualVersionName -ne $parsedVersion.VersionName) {
        Fail "versionName mismatch: expected '$($parsedVersion.VersionName)', got '$actualVersionName'."
    }
    if ($actualVersionCode -ne [string]$parsedVersion.VersionCode) {
        Fail "versionCode mismatch: expected '$($parsedVersion.VersionCode)', got '$actualVersionCode'."
    }
    if ($actualMinSdk -ne $ExpectedMinSdk) {
        Fail "minSdk mismatch: expected '$ExpectedMinSdk', got '$actualMinSdk'."
    }
    if ($actualTargetSdk -ne $ExpectedTargetSdk) {
        Fail "targetSdk mismatch: expected '$ExpectedTargetSdk', got '$actualTargetSdk'."
    }

    foreach ($req in $RequiredPermissions) {
        if ($actualPermissions -notcontains $req) {
            Fail "Missing expected permission: $req"
        }
    }
    foreach ($perm in $actualPermissions) {
        if ($AllowedPermissions -notcontains $perm) {
            Fail "Unexpected permission in release APK: $perm"
        }
    }

    if (-not (Test-Path $ReleaseOutDir)) {
        New-Item -ItemType Directory -Path $ReleaseOutDir | Out-Null
    }
    Copy-Item -Path $BuiltApk -Destination $OutApk -Force

    $apkSizeBytes = (Get-Item $OutApk).Length
    $apkSizeMb = [Math]::Round($apkSizeBytes / 1MB, 2)
    $apkSha256 = Get-Sha256Lower $OutApk

    Push-Location $RepoRoot
    try {
        $subjects = @(& git log -10 --no-merges --pretty=%s)
        if ($LASTEXITCODE -ne 0) { Fail 'Failed to read git log for release notes.' }
    } finally {
        Pop-Location
    }

    $notesLines = @(
        "Sonvra v$Version",
        "$ApkName  SHA-256: $apkSha256",
        'Changes'
    ) + $subjects
    [System.IO.File]::WriteAllLines($OutNotes, $notesLines, [System.Text.UTF8Encoding]::new($false))

    Write-Host ''
    Write-Host '=== Release build verified ==='
    Write-Host "APK:                         $OutApk"
    Write-Host "Size:                        $apkSizeBytes bytes ($apkSizeMb MB)"
    Write-Host "APK SHA-256:                 $apkSha256"
    Write-Host "Signing certificate SHA-256: $actualCertSha256"
    Write-Host "Notes:                       $OutNotes"
    exit 0
}

if ($Command -eq 'publish') {
    Assert-CleanMain

    if (-not (Test-Path $OutApk)) { Fail "Release APK not found at $OutApk. Run build first." }
    if (-not (Test-Path $OutNotes)) { Fail "Release notes not found at $OutNotes. Run build first." }
    if (-not (Test-Path $TestedHashFile)) {
        Fail "Tested APK hash file not found at $TestedHashFile. Clean-install and test the APK on device first."
    }

    $localSha256 = Get-Sha256Lower $OutApk
    $testedSha256 = (Get-Content -Raw $TestedHashFile).Trim().ToLowerInvariant()
    if ($localSha256 -ne $testedSha256) {
        Fail "Refusing to publish: local APK SHA-256 ($localSha256) does not match tested hash ($testedSha256)."
    }

    $ghCmd = Get-Command gh -ErrorAction SilentlyContinue
    if (-not $ghCmd) {
        Print-ManualUploadSteps 'GitHub CLI (gh) is not installed.'
        exit 1
    }
    & gh --version | Out-Null
    if ($LASTEXITCODE -ne 0) {
        Print-ManualUploadSteps 'GitHub CLI (gh) failed to execute.'
        exit 1
    }
    $ghAuth = Invoke-NativeCapture 'gh' @('auth', 'status')
    if ($ghAuth.ExitCode -ne 0) {
        Print-ManualUploadSteps 'GitHub CLI (gh) is not authenticated.'
        exit 1
    }

    $tagName = "v$Version"
    $env:GIT_TERMINAL_PROMPT = '0'

    Push-Location $RepoRoot
    try {
        Write-Host '==> Pushing main...'
        & git push origin main
        if ($LASTEXITCODE -ne 0) { Fail 'git push origin main failed (or credentials were requested).' }

        $existingTags = @(& git tag -l $tagName)
        if ($existingTags -contains $tagName) {
            $tagTarget = (& git rev-list -n 1 $tagName).Trim()
            $headSha = (& git rev-parse HEAD).Trim()
            if ($tagTarget -ne $headSha) {
                Fail "Tag $tagName already exists and points to $tagTarget instead of HEAD ($headSha)."
            }
            Write-Host "==> Reusing existing tag $tagName at HEAD."
        } else {
            $signingKey = (& git config --get user.signingkey 2>$null)
            if ($signingKey -and $signingKey.Trim()) {
                Write-Host "==> Creating signed tag $tagName..."
                & git tag -s $tagName -m "Sonvra $tagName"
            } else {
                Write-Host "==> Creating annotated tag $tagName..."
                & git tag -a $tagName -m "Sonvra $tagName"
            }
            if ($LASTEXITCODE -ne 0) { Fail "Failed to create tag $tagName." }
        }

        Write-Host "==> Pushing tag $tagName..."
        & git push origin $tagName
        if ($LASTEXITCODE -ne 0) { Fail "git push origin $tagName failed." }

        Write-Host "==> Creating GitHub Release $tagName..."
        & gh release create $tagName $OutApk --title "Sonvra $tagName" --notes-file $OutNotes
        if ($LASTEXITCODE -ne 0) { Fail "gh release create failed for $tagName." }

        Write-Host '==> Downloading uploaded asset to verify SHA-256...'
        $verifyDir = Join-Path $env:TEMP ("sonvra-release-verify-" + [System.Guid]::NewGuid().ToString('N'))
        New-Item -ItemType Directory -Path $verifyDir | Out-Null
        try {
            & gh release download $tagName --pattern $ApkName --dir $verifyDir --clobber
            if ($LASTEXITCODE -ne 0) { Fail 'Failed to download uploaded release asset for verification.' }
            $downloadedApk = Join-Path $verifyDir $ApkName
            if (-not (Test-Path $downloadedApk)) { Fail "Downloaded asset missing at $downloadedApk." }
            $remoteSha256 = Get-Sha256Lower $downloadedApk
            Write-Host "Local APK SHA-256:  $localSha256"
            Write-Host "Remote APK SHA-256: $remoteSha256"
            if ($remoteSha256 -ne $localSha256) {
                Fail 'Uploaded asset SHA-256 does NOT match local APK! Keeping local files for inspection.'
            }
        } finally {
            if (Test-Path $verifyDir) {
                Remove-Item -Path $verifyDir -Recurse -Force
            }
        }
    } finally {
        Pop-Location
    }

    Write-Host '==> Remote asset hash verified. Removing local release artifacts (keystore untouched)...'
    if (Test-Path $ReleaseOutDir) { Remove-Item -Path $ReleaseOutDir -Recurse -Force }
    if (Test-Path $BuiltReleaseDir) { Remove-Item -Path $BuiltReleaseDir -Recurse -Force }
    Write-Host "Release $tagName published and verified."
    exit 0
}
