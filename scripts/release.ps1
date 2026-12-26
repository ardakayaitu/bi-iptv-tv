param(
    [string]$Version = "",
    [string]$Notes = "",
    [switch]$SkipGit,
    [switch]$SkipRelease
)

$ErrorActionPreference = "Stop"

$RepoRoot = Split-Path -Parent $PSScriptRoot
$GradleFile = Join-Path $RepoRoot "app\build.gradle.kts"
if (-not (Test-Path $GradleFile)) { throw "app/build.gradle.kts bulunamadi: $GradleFile" }

$gradleRaw = Get-Content -LiteralPath $GradleFile -Raw -Encoding UTF8
$curCode = if ($gradleRaw -match 'versionCode\s*=\s*(\d+)') { [int]$Matches[1] } else { 1 }
$curVer = if ($gradleRaw -match 'versionName\s*=\s*"([^"]+)"') { $Matches[1] } else { "1.0.0" }

function Get-NextPatch([string]$ver) {
    if ($ver -match '^(\d+)\.(\d+)\.(\d+)') {
        return "$($Matches[1]).$($Matches[2]).$([int]$Matches[3] + 1)"
    }
    return "1.0.1"
}

if ([string]::IsNullOrWhiteSpace($Version)) {
    $suggested = Get-NextPatch $curVer
    $inputVer = Read-Host "Yeni surum (mevcut: $curVer, varsayilan: $suggested)"
    $Version = if ([string]::IsNullOrWhiteSpace($inputVer)) { $suggested } else { $inputVer.Trim() }
}

if ($Version -notmatch '^\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?$') {
    throw "Gecersiz semver: '$Version'"
}

if ([string]::IsNullOrWhiteSpace($Notes) -and -not $SkipRelease) {
    $Notes = "Bi'IPTV v$Version"
}

$newCode = $curCode + 1
Write-Host ">>> Surum guncelleniyor: $curVer ($curCode) -> $Version ($newCode)" -ForegroundColor Cyan

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$updated = [regex]::Replace($gradleRaw, '(versionCode\s*=\s*)\d+', "`${1}$newCode", 1)
$updated = [regex]::Replace($updated, '(versionName\s*=\s*")[^"]+(")', "`${1}$Version`${2}", 1)
[System.IO.File]::WriteAllText($GradleFile, $updated, $utf8NoBom)

$jdk = Get-ChildItem "C:\Program Files\Eclipse Adoptium" -Directory -Filter "jdk-17*" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jdk) { throw "JDK 17 bulunamadi." }
$env:JAVA_HOME = $jdk.FullName
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:PATH"

Push-Location $RepoRoot
try {
    Write-Host ">>> APK derleniyor (assembleDebug)..." -ForegroundColor Cyan
    .\gradlew.bat assembleDebug --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle build basarisiz oldu." }
} finally {
    Pop-Location
}

$srcApk = Join-Path $RepoRoot "app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $srcApk)) { throw "APK bulunamadi: $srcApk" }
$destApk = Join-Path $RepoRoot "app\build\outputs\apk\debug\BiIPTV_v$Version.apk"
Copy-Item -LiteralPath $srcApk -Destination $destApk -Force
$sizeMb = [Math]::Round((Get-Item $destApk).Length / 1MB, 2)
Write-Host ">>> APK hazir: $destApk ($sizeMb MB)" -ForegroundColor Green

if (-not $SkipGit) {
    Push-Location $RepoRoot
    try {
        git add -A
        git diff --cached --quiet
        if ($LASTEXITCODE -ne 0) {
            git commit -m "release: v$Version"
            if ($LASTEXITCODE -ne 0) { throw "git commit basarisiz." }
        }
        $tag = "v$Version"
        $existing = git tag -l $tag
        if ([string]::IsNullOrWhiteSpace($existing)) {
            git tag $tag
        }
        git push origin main
        git push origin $tag
    } finally {
        Pop-Location
    }
}

if (-not $SkipRelease) {
    Write-Host ">>> GitHub Release yayinlaniyor (v$Version)..." -ForegroundColor Cyan
    gh release create "v$Version" "$destApk" --repo "ardakayaitu/bi-iptv-tv" --title "Bi'IPTV v$Version" --notes "$Notes"
    if ($LASTEXITCODE -ne 0) { throw "gh release create basarisiz." }
    Write-Host "=== RELEASE TAMAMLANDI: v$Version ===" -ForegroundColor Green
}
