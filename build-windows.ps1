param(
    [ValidateSet("run", "portable", "msi", "exe", "jar", "test", "android")]
    [string]$Target = "portable"
)

$ErrorActionPreference = "Stop"

$gradleCmd = if (Test-Path ".\gradlew.bat") { ".\gradlew.bat" } else { "gradle" }

Write-Host "==> Using Gradle: $gradleCmd | Target: $Target" -ForegroundColor Cyan

switch ($Target) {
    "test" {
        & $gradleCmd :shared:desktopTest
    }
    "run" {
        & $gradleCmd :desktopApp:run
    }
    "portable" {
        & $gradleCmd :shared:desktopTest :desktopApp:createDistributable
        $appDir = "desktopApp\build\compose\binaries\main\app\HGhubX Studio"
        Write-Host "`n[OK] Windows 免安裝版已產出：$appDir\HGhubX Studio.exe" -ForegroundColor Green
    }
    "msi" {
        & $gradleCmd :shared:desktopTest :desktopApp:packageMsi
        Write-Host "`n[OK] Windows MSI 安裝檔位於：desktopApp\build\compose\binaries\main\msi\" -ForegroundColor Green
    }
    "exe" {
        & $gradleCmd :shared:desktopTest :desktopApp:packageExe
        Write-Host "`n[OK] Windows EXE 安裝檔位於：desktopApp\build\compose\binaries\main\exe\" -ForegroundColor Green
    }
    "jar" {
        & $gradleCmd :shared:desktopTest :desktopApp:packageUberJarForCurrentOS
        Write-Host "`n[OK] Fat JAR 位於：desktopApp\build\compose\jars\" -ForegroundColor Green
    }
    "android" {
        & $gradleCmd :shared:desktopTest :androidApp:testDebugUnitTest :androidApp:assembleDebug
        Write-Host "`n[OK] Android APK 位於：androidApp\build\outputs\apk\debug\" -ForegroundColor Green
    }
}
