param([switch]$DebugBuild)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
if (!$env:JAVA_HOME -and (Test-Path 'C:\Program Files\Android\Android Studio\jbr')) {
    $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
}
$task = if ($DebugBuild) { ':app:assembleDebug' } else { ':app:assembleRelease' }
Push-Location $root
try {
    & .\gradlew.bat $task
    if ($LASTEXITCODE) { throw "Gradle failed with code $LASTEXITCODE" }
    if (!$DebugBuild -and (Test-Path app/build/outputs/apk/release/app-release.apk)) {
        New-Item -ItemType Directory -Force build | Out-Null
        Copy-Item app/build/outputs/apk/release/app-release.apk build/QuestRelay.apk
    }
} finally {
    Pop-Location
}
