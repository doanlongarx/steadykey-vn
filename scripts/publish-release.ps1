param(
    [Parameter(Mandatory = $true)]
    [string]$VersionName,
    [Parameter(Mandatory = $false)]
    [int]$VersionCode = 0,
    [Parameter(Mandatory = $false)]
    [string]$Notes = "Cap nhat SteadyKey VN phien ban $VersionName"
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $RepoRoot

$GradleFile = Join-Path $RepoRoot "app\build.gradle.kts"
$Content = Get-Content $GradleFile -Raw

if ($VersionCode -le 0) {
    if ($Content -match 'versionCode\s*=\s*(\d+)') {
        $VersionCode = [int]$Matches[1] + 1
    } else {
        throw "Could not find versionCode in $GradleFile"
    }
}

$Content = $Content -replace 'versionCode\s*=\s*\d+', "versionCode = $VersionCode"
$Content = $Content -replace 'versionName\s*=\s*"[^"]+"', "versionName = `"$VersionName`""
Set-Content -Path $GradleFile -Value $Content -NoNewline

Write-Host "=== Running unit tests and building APK for v$VersionName (code $VersionCode) ==="
& ".\gradlew.bat" testDebugUnitTest assembleDebug --no-daemon
if ($LASTEXITCODE -ne 0) {
    throw "Gradle build/test failed!"
}

$Tag = if ($VersionName.StartsWith("v")) { $VersionName } else { "v$VersionName" }
$SrcApk = Join-Path $RepoRoot "app\build\outputs\apk\debug\app-debug.apk"
$DistApk = Join-Path $RepoRoot "SteadyKeyVN-$Tag.apk"
Copy-Item -Path $SrcApk -Destination $DistApk -Force

try {
    Write-Host "=== Committing and pushing to GitHub ==="
    git add -A
    git commit -m "Release ${Tag}: $Notes"
    git push origin main

    Write-Host "=== Publishing GitHub Release $Tag ==="
    gh release create $Tag $DistApk --title "SteadyKey VN $Tag" --notes $Notes
} finally {
    if (Test-Path $DistApk) {
        Remove-Item $DistApk -Force
    }
}

Write-Host "Done! Published $Tag to GitHub Releases."
