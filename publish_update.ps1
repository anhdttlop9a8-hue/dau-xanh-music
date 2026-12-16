param(
    [Parameter(Mandatory = $true)]
    [string]$Version,
    [string]$Notes = "Cap nhat moi cho Dau xanh."
)

$ErrorActionPreference = "Stop"
$RepoDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$BuildFile = Join-Path $RepoDir "app\build.gradle.kts"
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:ANDROID_HOME = "D:\AndroidDev\Sdk"
$env:GRADLE_USER_HOME = "D:\AndroidDev\gradle-home"
$env:TEMP = "D:\AndroidDev\tmp"
$env:TMP = "D:\AndroidDev\tmp"
New-Item -ItemType Directory -Force -Path "D:\AndroidDev\tmp" | Out-Null

$content = Get-Content $BuildFile -Raw
if ($content -match 'versionCode = (\d+)') {
    $newCode = [int]$Matches[1] + 1
    $content = $content -replace 'versionCode = \d+', "versionCode = $newCode"
}
$content = $content -replace 'versionName = "[^"]+"', "versionName = `"$Version`""
Set-Content -Path $BuildFile -Value $content -NoNewline

Push-Location $RepoDir
try {
    .\gradlew.bat :app:assembleUniversalFossRelease --no-daemon --no-configuration-cache --console=plain --max-workers=2
    if ($LASTEXITCODE -ne 0) { throw "Universal Gradle build failed" }

    $univ = Get-ChildItem "app\build\outputs\apk\universalFoss\release\*.apk" | Select-Object -First 1
    $outDir = Join-Path $RepoDir "dist"
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    $univOut = Join-Path $outDir "dauxanh-$Version-universal.apk"
    Copy-Item $univ.FullName $univOut -Force

    gh release create "v$Version" $univOut --repo "anhdttlop9a8-hue/dau-xanh-music" --title "Dau xanh $Version" --notes $Notes
    if ($LASTEXITCODE -ne 0) { throw "gh release create failed" }
    Write-Host "Published v$Version to https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/tag/v$Version"
} finally {
    Pop-Location
}
