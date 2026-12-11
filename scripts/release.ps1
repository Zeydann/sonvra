<#
.SYNOPSIS
    Local release helper for Sonvra (no CI).
.DESCRIPTION
    suggest  - Lists commits since the last tag and recommends the next version.
    notes    - Generates formatted Markdown release notes in release-out\notes.md.
    selftest - Verifies notes filtering, priority capping, and Markdown formatting.
    build    - Verifies clean main branch, runs tests + lint, builds signed release APK,
               verifies signing certificate SHA-256 and APK metadata, records build commit,
               and writes release-out\sonvra-vX.Y.Z.apk + release-out\notes.md.
    publish  - Verifies clean tree, build-commit guard, cert SHA-256, and tested APK hash,
               pushes main + tag, creates GitHub release via gh, verifies uploaded asset hash,
               and cleans local build outputs. Never reads or modifies any keystore.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [ValidateSet('suggest', 'notes', 'selftest', 'build', 'publish')]
    [string]$Command,

    [Parameter(Mandatory = $false)]
    [string]$Version = '',

    [Parameter(Mandatory = $false)]
    [string]$ApkSha256 = '',

    [Parameter(Mandatory = $false)]
    [string]$PreviousTag = '',

    [Parameter(Mandatory = $false)]
    [string]$OutFile = '',

    [Parameter(Mandatory = $false)]
    [switch]$SkipChecks,

    [Parameter(Mandatory = $false)]
    [switch]$SkipDeviceTest
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$RepoOwner = 'Zeydann'
$RepoName = 'sonvra'
$RepoSlug = "$RepoOwner/$RepoName"
$BannerUrl = "https://raw.githubusercontent.com/$RepoSlug/main/assets/branding/release-banner.png"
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
    'android.permission.MODIFY_AUDIO_SETTINGS',
    'android.permission.RECEIVE_BOOT_COMPLETED',
    'app.sonvra.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
)

$KeepTypes = @('feat', 'fix', 'perf', 'refactor', 'ui', 'design')
$PriorityTypes = @('feat', 'perf')
$DropTypes = @('docs', 'test', 'chore', 'build', 'ci', 'style')
$DocsScopes = @('docs', 'readme', 'changelog', 'notice', 'security', 'contributing', 'license')
$ScopeLabels = @{
    'ytmusic'   = 'YouTube Music'
    'innertube' = 'YouTube Music'
    'playback'  = 'Player'
    'player'    = 'Player'
    'nav'       = 'Navigation'
    'download'  = 'Downloads'
    'downloads' = 'Downloads'
    'playlist'  = 'Playlists'
    'playlists' = 'Playlists'
    'import'    = 'Import'
    'imports'   = 'Import'
    'settings'  = 'Settings'
    'library'   = 'Library'
    'home'      = 'Home'
    'update'    = 'Updates'
    'updates'   = 'Updates'
    'lyrics'    = 'Lyrics'
    'search'    = 'Search'
    'subsonic'  = 'Subsonic'
    'ui'        = 'UI'
}
$NoScopeLabels = @{
    'feat'     = 'New'
    'fix'      = 'Fix'
    'perf'     = 'Performance'
    'refactor' = 'Refactor'
    'ui'       = 'UI'
    'design'   = 'Design'
}

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$ReleaseOutDir = Join-Path $RepoRoot 'release-out'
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
        Fail "Invalid version '$Raw'. Expected strict major.minor.patch (e.g. 0.2.0)."
    }
    $major = [int]$Matches[1]
    $minor = [int]$Matches[2]
    $patch = [int]$Matches[3]
    if ($minor -gt 99 -or $patch -gt 99) {
        Fail "Invalid version '$Raw'. Minor and patch must be in 0..99."
    }
    return [PSCustomObject]@{
        Major       = $major
        Minor       = $minor
        Patch       = $patch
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

function Verify-ApkCertificate([string]$ApksignerPath, [string]$ApkPath) {
    $sigResult = Invoke-NativeCapture $ApksignerPath @('verify', '--print-certs', $ApkPath)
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
    if ($actualCertSha256 -ne $ExpectedCertSha256) {
        Fail "Signing certificate SHA-256 mismatch!`n  Expected: $ExpectedCertSha256`n  Actual:   $actualCertSha256"
    }
    return $actualCertSha256
}

function Get-LastReleaseTag([string]$ExcludeTag = '') {
    Push-Location $RepoRoot
    try {
        $tags = @(& git tag -l 'v*' --sort=-v:refname)
        if ($LASTEXITCODE -ne 0) { return '' }
        foreach ($tag in $tags) {
            $t = $tag.Trim()
            if (-not $t) { continue }
            if ($ExcludeTag -and $t -eq $ExcludeTag) { continue }
            if ($t -match '^v\d+\.\d+\.\d+$') { return $t }
        }
        return ''
    } finally {
        Pop-Location
    }
}

function Test-IsDocsOrMetadataPath([string]$Path) {
    $norm = ($Path -replace '\\', '/').Trim()
    if (-not $norm) { return $true }
    if ($norm -in @('README.md', 'NOTICE', 'SECURITY.md', 'CONTRIBUTING.md', 'LICENSE')) { return $true }
    if ($norm -like 'docs/*' -or $norm -like '.github/*' -or $norm -like 'assets/branding/*') { return $true }
    return $false
}

function Test-IsAllowedPostBuildPath([string]$Path) {
    $norm = ($Path -replace '\\', '/').Trim()
    if (-not $norm) { return $true }
    if ($norm -eq 'README.md') { return $true }
    if ($norm -like 'docs/*' -or $norm -like 'scripts/*') { return $true }
    return $false
}

function Format-SentenceStart([string]$Text) {
    $t = $Text.Trim().TrimEnd('.')
    if (-not $t) { return '' }
    if ($t.Length -eq 1) { return $t.ToUpperInvariant() }
    return $t.Substring(0, 1).ToUpperInvariant() + $t.Substring(1)
}

function Resolve-CommitLabel([string]$Type, [string]$Scope) {
    $s = $Scope.Trim().ToLowerInvariant()
    if ($s) {
        if ($ScopeLabels.ContainsKey($s)) { return $ScopeLabels[$s] }
        return $s.Substring(0, 1).ToUpperInvariant() + $s.Substring(1)
    }
    $t = $Type.Trim().ToLowerInvariant()
    if ($NoScopeLabels.ContainsKey($t)) { return $NoScopeLabels[$t] }
    return $t.Substring(0, 1).ToUpperInvariant() + $t.Substring(1)
}

function Format-ReleaseNotesMarkdown {
    [CmdletBinding()]
    param(
        [string]$ReleaseVersion,
        [string]$Hash,
        [string]$PrevTag,
        [object[]]$Commits
    )

    $candidates = @()
    $order = 0
    foreach ($c in $Commits) {
        $subject = [string]$c.Subject
        $files = @($c.Files)

        if ($files.Count -gt 0) {
            $nonDoc = @($files | Where-Object { -not (Test-IsDocsOrMetadataPath $_) })
            if ($nonDoc.Count -eq 0) { continue }
        }

        if ($subject -notmatch '^([a-zA-Z]+)(?:\(([^)]+)\))?(!)?:\s*(.+)$') { continue }
        $type = $Matches[1].ToLowerInvariant()
        $scope = if ($Matches[2]) { $Matches[2].Trim() } else { '' }
        $message = $Matches[4].Trim()

        if ($DropTypes -contains $type) { continue }
        if ($KeepTypes -notcontains $type) { continue }
        if ($scope -and ($DocsScopes -contains $scope.ToLowerInvariant() -or $scope.ToLowerInvariant() -eq 'release')) { continue }
        if ($message -match '(?i)\b(release[- ]notes?|release[- ]tooling|release[- ]script)\b') { continue }
        if ($files.Count -gt 0) {
            $nonTooling = @($files | Where-Object {
                $n = ($_ -replace '\\', '/').Trim()
                (-not (Test-IsDocsOrMetadataPath $n)) -and (-not ($n -like 'scripts/*'))
            })
            if ($nonTooling.Count -eq 0) { continue }
        }

        $label = Resolve-CommitLabel -Type $type -Scope $scope
        $formattedMsg = Format-SentenceStart $message
        if (-not $formattedMsg) { continue }

        $priority = if ($PriorityTypes -contains $type) { 0 } else { 1 }
        $candidates += [PSCustomObject]@{
            Order    = $order
            Priority = $priority
            Label    = $label
            Message  = $formattedMsg
            Bullet   = "- **$($label):** $formattedMsg"
        }
        $order++
    }

    $chosen = if ($candidates.Count -gt 10) {
        $candidates |
            Sort-Object Priority, Order |
            Select-Object -First 10 |
            Sort-Object Order
    } else {
        $candidates
    }

    $seenPrefixes = @{}
    foreach ($item in $chosen) {
        $words = @($item.Message -split '\s+' | Where-Object { $_ -ne '' })
        if ($words.Count -ge 2) {
            $prefixKey = ($item.Label.ToLowerInvariant() + '|' + $words[0].ToLowerInvariant() + ' ' + $words[1].ToLowerInvariant())
            if ($seenPrefixes.ContainsKey($prefixKey)) {
                Write-Warning "Possible near-duplicate release note bullets for '$($item.Label)' starting with '$($words[0]) $($words[1])':`n  1) $($seenPrefixes[$prefixKey])`n  2) $($item.Bullet)"
            } else {
                $seenPrefixes[$prefixKey] = $item.Bullet
            }
        }
    }

    $hashDisplay = if ($Hash) { $Hash } else { '<pending-build>' }
    $lines = @(
        "![Sonvra]($BannerUrl)",
        '',
        "## Sonvra v$ReleaseVersion",
        '',
        "**Download:** ``sonvra-v$ReleaseVersion.apk``",
        '',
        "**SHA-256:** ``$hashDisplay``",
        '',
        '### Changes'
    )
    foreach ($item in $chosen) {
        $lines += $item.Bullet
    }
    if ($PrevTag) {
        $lines += ''
        $lines += "**Full changelog:** https://github.com/$RepoSlug/compare/$PrevTag...v$ReleaseVersion"
    }
    return ($lines -join "`n") + "`n"
}

function Get-GitCommitsInRange([string]$RangeSpec) {
    Push-Location $RepoRoot
    try {
        $logArgs = @('log', '--no-merges', '--pretty=format:%H%x1f%s')
        if ($RangeSpec) { $logArgs += $RangeSpec }
        $res = Invoke-NativeCapture 'git' $logArgs
        if ($res.ExitCode -ne 0) { Fail "git log failed for range '$RangeSpec'." }

        $items = @()
        foreach ($line in $res.Lines) {
            if (-not $line -or $line.IndexOf([char]0x1f) -lt 0) { continue }
            $parts = $line -split ([char]0x1f), 2
            $sha = $parts[0].Trim()
            $subj = $parts[1].Trim()
            $filesRes = Invoke-NativeCapture 'git' @('show', '--pretty=', '--name-only', $sha)
            $files = @($filesRes.Lines | Where-Object { $_.Trim() -ne '' })
            $items += [PSCustomObject]@{
                Sha     = $sha
                Subject = $subj
                Files   = $files
            }
        }
        return $items
    } finally {
        Pop-Location
    }
}

function Print-ManualUploadSteps([string]$Reason, [string]$OutApkPath, [string]$ApkFileName) {
    Write-Host ''
    Write-Host "STOPPED: $Reason" -ForegroundColor Yellow
    Write-Host 'Manual upload steps (no tool was installed or logged in):'
    Write-Host '  1. Verify SHA-256 locally:'
    Write-Host "     Get-FileHash -Algorithm SHA256 `"$OutApkPath`""
    Write-Host "  2. Push main and create/push tag v${Version}:"
    Write-Host '     git push origin main'
    Write-Host "     git tag -s v$Version -m `"Sonvra v$Version`""
    Write-Host "     git push origin v$Version"
    Write-Host "  3. Open https://github.com/$RepoSlug/releases/new"
    Write-Host "     - Tag: v$Version"
    Write-Host "     - Title: Sonvra v$Version"
    Write-Host '     - Notes: paste the contents of release-out\notes.md'
    Write-Host "     - Asset: upload release-out\$ApkFileName"
    Write-Host '  4. After publishing, download the uploaded asset and compare its SHA-256 with step 1 before deleting release-out\ and app\build\outputs\apk\release\.'
}

if ($Command -eq 'selftest') {
    $sampleCommits = @(
        [PSCustomObject]@{ Subject = 'docs(readme): add banner'; Files = @('README.md') },
        [PSCustomObject]@{ Subject = 'fix(docs): fix typo in guide'; Files = @('app/src/main/kotlin/A.kt') },
        [PSCustomObject]@{ Subject = 'feat(player): branding only change'; Files = @('assets/branding/release-banner.png', 'NOTICE') },
        [PSCustomObject]@{ Subject = 'test(ytmusic): add unit tests'; Files = @('source-ytmusic/Test.kt') },
        [PSCustomObject]@{ Subject = 'chore(release): bump version'; Files = @('gradle.properties') },
        [PSCustomObject]@{ Subject = 'build(gradle): update wrapper'; Files = @('gradle/wrapper/gradle-wrapper.properties') },
        [PSCustomObject]@{ Subject = 'ci: skip'; Files = @('scripts/release.ps1') },
        [PSCustomObject]@{ Subject = 'style(ui): format'; Files = @('app/A.kt') },
        [PSCustomObject]@{ Subject = 'feat(update): parse markdown and legacy release notes cleanly'; Files = @('core/data/Parser.kt') },
        [PSCustomObject]@{ Subject = 'feat(release): add publish helper'; Files = @('scripts/release.ps1') },
        [PSCustomObject]@{ Subject = 'fix(tools): tweak helper'; Files = @('scripts/release.ps1') },
        [PSCustomObject]@{ Subject = 'feat(ytmusic): browse charts in Indonesia.'; Files = @('innertube/Browse.kt') },
        [PSCustomObject]@{ Subject = 'fix(playback): fix the seekbar jumping to the end.'; Files = @('app/NowPlaying.kt') },
        [PSCustomObject]@{ Subject = 'perf(downloads): speed up chunked Range transfers'; Files = @('core/data/Downloader.kt') },
        [PSCustomObject]@{ Subject = 'feat: add equalizer presets'; Files = @('app/Eq.kt') }
    )

    $actual = Format-ReleaseNotesMarkdown -ReleaseVersion '0.2.0' -Hash 'abc123' -PrevTag 'v0.1.0' -Commits $sampleCommits
    $expected = @(
        "![Sonvra]($BannerUrl)",
        '',
        '## Sonvra v0.2.0',
        '',
        '**Download:** `sonvra-v0.2.0.apk`',
        '',
        '**SHA-256:** `abc123`',
        '',
        '### Changes',
        '- **YouTube Music:** Browse charts in Indonesia',
        '- **Player:** Fix the seekbar jumping to the end',
        '- **Downloads:** Speed up chunked Range transfers',
        '- **New:** Add equalizer presets',
        '',
        "**Full changelog:** https://github.com/$RepoSlug/compare/v0.1.0...v0.2.0"
    ) -join "`n"
    $expected += "`n"

    if ($actual -ne $expected) {
        Write-Host '--- EXPECTED ---'
        Write-Host $expected
        Write-Host '--- ACTUAL ---'
        Write-Host $actual
        Fail 'selftest failed: basic filtering/formatting mismatch.'
    }

    # Test near-duplicate warning when two bullets share the same label and first two words.
    $dupCommits = @(
        [PSCustomObject]@{ Subject = 'feat(library): like songs from home'; Files = @('app/Home.kt') },
        [PSCustomObject]@{ Subject = 'feat(library): like songs from track menu'; Files = @('app/Menu.kt') }
    )
    $dupWarnings = $null
    $null = Format-ReleaseNotesMarkdown -ReleaseVersion '0.2.0' -Hash 'abc123' -PrevTag 'v0.1.0' -Commits $dupCommits -WarningVariable dupWarnings -WarningAction SilentlyContinue
    if (-not $dupWarnings -or $dupWarnings.Count -lt 1) {
        Fail 'selftest failed: expected near-duplicate warning when two bullets share label and first two words.'
    }

    # Test first release omits Full changelog and caps >10 prioritizing feat/perf while preserving newest-first order.
    $many = @()
    for ($i = 1; $i -le 12; $i++) {
        $t = if ($i -le 6) { 'fix' } else { 'feat' }
        $many += [PSCustomObject]@{ Subject = "${t}(nav): item${i} change"; Files = @("app/F$i.kt") }
    }
    $capped = Format-ReleaseNotesMarkdown -ReleaseVersion '0.1.0' -Hash 'deadbeef' -PrevTag '' -Commits $many
    if ($capped -match 'Full changelog:') { Fail 'selftest failed: first release must omit Full changelog.' }
    $bulletLines = @($capped -split "`n" | Where-Object { $_ -like '- **Navigation:** *' })
    if ($bulletLines.Count -ne 10) { Fail "selftest failed: expected 10 bullets, got $($bulletLines.Count)." }
    # All 6 feat commits (7..12) plus the newest 4 fix commits (1..4), ordered newest-first (1,2,3,4,7,8,9,10,11,12).
    $expectedOrder = @('1','2','3','4','7','8','9','10','11','12') | ForEach-Object { "- **Navigation:** Item$_ change" }
    for ($k = 0; $k -lt 10; $k++) {
        if ($bulletLines[$k] -ne $expectedOrder[$k]) {
            Fail "selftest failed at index ${k}: expected '$($expectedOrder[$k])', got '$($bulletLines[$k])'."
        }
    }

    Write-Host 'selftest PASSED (filtering, docs/tooling exclusion, duplicate warning, scope labels, priority cap, first-release format).'
    exit 0
}

if ($Command -eq 'suggest') {
    $lastTag = Get-LastReleaseTag
    if (-not $lastTag) {
        Write-Host 'No previous v* tag found.'
        Write-Host 'Recommended version: 0.1.0 (versionCode 100)'
        exit 0
    }
    $prevVer = Parse-Version ($lastTag.TrimStart('v'))
    $commits = Get-GitCommitsInRange "$lastTag..HEAD"
    Write-Host "Last tag: $lastTag ($($commits.Count) non-merge commits since $lastTag)"
    $hasFeatureOrBreaking = $false
    foreach ($c in $commits) {
        Write-Host "  $($c.Sha.Substring(0, 7)) $($c.Subject)"
        if ($c.Subject -match '^feat(\([^)]+\))?(!)?:' -or $c.Subject -match '^[a-zA-Z]+(\([^)]+\))?!:') {
            $hasFeatureOrBreaking = $true
        }
    }
    $nextMajor = $prevVer.Major
    $nextMinor = if ($hasFeatureOrBreaking) { $prevVer.Minor + 1 } else { $prevVer.Minor }
    $nextPatch = if ($hasFeatureOrBreaking) { 0 } else { $prevVer.Patch + 1 }
    $recommended = "$nextMajor.$nextMinor.$nextPatch"
    $nextCode = ($nextMajor * 10000) + ($nextMinor * 100) + $nextPatch
    $reason = if ($hasFeatureOrBreaking) { 'feat or breaking change present' } else { 'no feat or breaking change' }
    Write-Host "Recommended version: $recommended (versionCode $nextCode; $reason)"
    exit 0
}

if (-not $Version) {
    Fail "Command '$Command' requires -Version X.Y.Z."
}

$parsedVersion = Parse-Version $Version
$ApkName = "sonvra-v$Version.apk"
$OutApk = Join-Path $ReleaseOutDir $ApkName
$OutNotes = if ($OutFile) { $OutFile } else { Join-Path $ReleaseOutDir 'notes.md' }
$TestedHashFile = Join-Path $ReleaseOutDir 'tested-sha256.txt'
$BuildHashFile = Join-Path $ReleaseOutDir 'build-sha256.txt'
$BuildCommitFile = Join-Path $ReleaseOutDir 'build-commit.txt'

if ($Command -eq 'notes') {
    $prevTag = if ($PreviousTag) { $PreviousTag } else { Get-LastReleaseTag -ExcludeTag "v$Version" }
    $range = if ($prevTag) { "$prevTag..HEAD" } else { '' }
    $commits = Get-GitCommitsInRange $range
    $hashToUse = $ApkSha256
    if (-not $hashToUse -and (Test-Path $OutApk)) {
        $hashToUse = Get-Sha256Lower $OutApk
    }
    $markdown = Format-ReleaseNotesMarkdown -ReleaseVersion $Version -Hash $hashToUse -PrevTag $prevTag -Commits $commits
    $outDir = Split-Path -Parent $OutNotes
    if ($outDir -and -not (Test-Path $outDir)) {
        New-Item -ItemType Directory -Path $outDir | Out-Null
    }
    [System.IO.File]::WriteAllText($OutNotes, $markdown, [System.Text.UTF8Encoding]::new($false))
    Write-Host "Wrote release notes to $OutNotes (previous tag: $(if ($prevTag) { $prevTag } else { 'none' }))"
    exit 0
}

if ($Command -eq 'build') {
    Assert-CleanMain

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
        if ($SkipChecks) {
            Write-Host '==> Skipping unit tests and debug lint (-SkipChecks).'
        } else {
            Write-Host '==> Running unit tests and lint...'
            & .\gradlew.bat testDebugUnitTest lintDebug --max-workers=2
            if ($LASTEXITCODE -ne 0) { Fail 'Unit tests or lint failed.' }
        }

        Write-Host '==> Building signed release APK (R8)...'
        & .\gradlew.bat assembleRelease --max-workers=2
        if ($LASTEXITCODE -ne 0) {
            Fail 'assembleRelease failed. Ensure SONVRA_KEYSTORE_PATH, SONVRA_KEYSTORE_PASSWORD, SONVRA_KEY_ALIAS, and SONVRA_KEY_PASSWORD are set in %USERPROFILE%\.gradle\gradle.properties (see docs/release.md).'
        }
        $buildCommit = (& git rev-parse HEAD).Trim()
    } finally {
        Pop-Location
    }

    if (-not (Test-Path $BuiltApk)) {
        Fail "Expected release APK not found at $BuiltApk."
    }

    Write-Host '==> Verifying APK signature and signing certificate...'
    $actualCertSha256 = Verify-ApkCertificate -ApksignerPath $apksigner -ApkPath $BuiltApk
    Write-Host "Signing certificate SHA-256 (read from APK): $actualCertSha256"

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

    if ($actualAppId -ne $ExpectedApplicationId) { Fail "applicationId mismatch: expected '$ExpectedApplicationId', got '$actualAppId'." }
    if ($actualVersionName -ne $parsedVersion.VersionName) { Fail "versionName mismatch: expected '$($parsedVersion.VersionName)', got '$actualVersionName'." }
    if ($actualVersionCode -ne [string]$parsedVersion.VersionCode) { Fail "versionCode mismatch: expected '$($parsedVersion.VersionCode)', got '$actualVersionCode'." }
    if ($actualMinSdk -ne $ExpectedMinSdk) { Fail "minSdk mismatch: expected '$ExpectedMinSdk', got '$actualMinSdk'." }
    if ($actualTargetSdk -ne $ExpectedTargetSdk) { Fail "targetSdk mismatch: expected '$ExpectedTargetSdk', got '$actualTargetSdk'." }

    foreach ($req in $RequiredPermissions) {
        if ($actualPermissions -notcontains $req) { Fail "Missing expected permission: $req" }
    }
    foreach ($perm in $actualPermissions) {
        if ($AllowedPermissions -notcontains $perm) { Fail "Unexpected permission in release APK: $perm" }
    }

    if (-not (Test-Path $ReleaseOutDir)) {
        New-Item -ItemType Directory -Path $ReleaseOutDir | Out-Null
    }
    Copy-Item -Path $BuiltApk -Destination $OutApk -Force

    $apkSizeBytes = (Get-Item $OutApk).Length
    $apkSizeMb = [Math]::Round($apkSizeBytes / 1MB, 2)
    $apkSha256 = Get-Sha256Lower $OutApk

    [System.IO.File]::WriteAllText($BuildCommitFile, "$buildCommit`n", [System.Text.UTF8Encoding]::new($false))
    [System.IO.File]::WriteAllText($BuildHashFile, "$apkSha256`n", [System.Text.UTF8Encoding]::new($false))

    $prevTag = if ($PreviousTag) { $PreviousTag } else { Get-LastReleaseTag -ExcludeTag "v$Version" }
    $range = if ($prevTag) { "$prevTag..HEAD" } else { '' }
    $commits = Get-GitCommitsInRange $range
    $markdown = Format-ReleaseNotesMarkdown -ReleaseVersion $Version -Hash $apkSha256 -PrevTag $prevTag -Commits $commits
    [System.IO.File]::WriteAllText($OutNotes, $markdown, [System.Text.UTF8Encoding]::new($false))

    Write-Host ''
    Write-Host '=== Release build verified ==='
    Write-Host "Build commit:                $buildCommit"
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
    if ($SkipDeviceTest) {
        if (-not (Test-Path $BuildHashFile)) {
            Fail "Build APK hash file not found at $BuildHashFile. Rebuild with scripts/release.ps1 build."
        }
    } else {
        if (-not (Test-Path $TestedHashFile)) {
            Fail "Tested APK hash file not found at $TestedHashFile. Install and test the APK on device first."
        }
    }
    if (-not (Test-Path $BuildCommitFile)) {
        Fail "Build commit file not found at $BuildCommitFile. Rebuild with scripts/release.ps1 build."
    }

    $sdkDir = Resolve-AndroidSdk
    $apksigner = Find-BuildTool $sdkDir 'apksigner.bat'
    $actualCertSha256 = Verify-ApkCertificate -ApksignerPath $apksigner -ApkPath $OutApk
    Write-Host "Signing certificate SHA-256 verified: $actualCertSha256"

    $localSha256 = Get-Sha256Lower $OutApk
    if ($SkipDeviceTest) {
        $expectedHash = (Get-Content -Raw $BuildHashFile).Trim().ToLowerInvariant()
        if ($localSha256 -ne $expectedHash) {
            Fail "Refusing to publish: local APK SHA-256 ($localSha256) does not match build hash ($expectedHash)."
        }
        Write-Host "Build APK SHA-256 verified (-SkipDeviceTest): $localSha256"
    } else {
        $testedSha256 = (Get-Content -Raw $TestedHashFile).Trim().ToLowerInvariant()
        if ($localSha256 -ne $testedSha256) {
            Fail "Refusing to publish: local APK SHA-256 ($localSha256) does not match tested hash ($testedSha256)."
        }
    }

    $recordedCommit = (Get-Content -Raw $BuildCommitFile).Trim()
    Push-Location $RepoRoot
    try {
        $headSha = (& git rev-parse HEAD).Trim()
        if ($recordedCommit -ne $headSha) {
            $changedRes = Invoke-NativeCapture 'git' @('diff', '--name-only', "$recordedCommit..HEAD")
            if ($changedRes.ExitCode -ne 0) {
                Fail "Failed to inspect changes since build commit $recordedCommit."
            }
            $disallowed = @($changedRes.Lines | Where-Object { $_.Trim() -ne '' -and -not (Test-IsAllowedPostBuildPath $_) })
            if ($disallowed.Count -gt 0) {
                Fail ("Refusing to publish: files outside README.md, docs/, and scripts/ changed since build commit ${recordedCommit}: " + ($disallowed -join ', '))
            }
        }
    } finally {
        Pop-Location
    }

    $ghCmd = Get-Command gh -ErrorAction SilentlyContinue
    if (-not $ghCmd) {
        Print-ManualUploadSteps 'GitHub CLI (gh) is not installed.' $OutApk $ApkName
        exit 1
    }
    & gh --version | Out-Null
    if ($LASTEXITCODE -ne 0) {
        Print-ManualUploadSteps 'GitHub CLI (gh) failed to execute.' $OutApk $ApkName
        exit 1
    }
    $ghAuth = Invoke-NativeCapture 'gh' @('auth', 'status')
    if ($ghAuth.ExitCode -ne 0) {
        Print-ManualUploadSteps 'GitHub CLI (gh) is not authenticated.' $OutApk $ApkName
        exit 1
    }
    $visRes = Invoke-NativeCapture 'gh' @('repo', 'view', $RepoSlug, '--json', 'visibility')
    if ($visRes.ExitCode -ne 0) {
        Fail "Failed to check repository visibility for $RepoSlug."
    }
    $visJson = ($visRes.Lines -join "`n") | ConvertFrom-Json
    if ($visJson.visibility -ne 'PUBLIC') {
        Fail "Refusing to publish: repository $RepoSlug visibility is '$($visJson.visibility)', expected 'PUBLIC'."
    }
    Write-Host "Repository visibility verified: $($visJson.visibility)"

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

        Write-Host '==> Checking release banner URL (HTTP 200)...'
        $bannerResp = Invoke-WebRequest -Method Head -Uri $BannerUrl -UseBasicParsing
        Write-Host "Banner URL HTTP status: $($bannerResp.StatusCode)"
        if ($bannerResp.StatusCode -ne 200) {
            Fail "Banner URL returned HTTP $($bannerResp.StatusCode), expected 200."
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
