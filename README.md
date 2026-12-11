# HGhubX Studio v2.0.1 — 全四端多平台版 (Android + Windows + macOS + iOS)

採用 **Kotlin Multiplatform (KMP) + Compose Multiplatform** 統一架構，四個平台共享同一份核心引擎、狀態控制器、多語系與 Material 3 UI。

## 專案模組架構

```text
HGhubXStudio/
├── shared/        # Kotlin Multiplatform + Compose Multiplatform 共用核心與 UI
│   ├── commonMain/        # 巡檢、自動修復、AI/本機製源、Ed25519 加簽驗簽、KMP JSON、I18n、StudioController、StudioScreen
│   ├── jvmAndAndroidMain/ # Android / Windows / macOS 共用 JVM 實作（OkHttp + BouncyCastle + java.util.zip）
│   ├── iosMain/           # iOS 原生實作（NSURLSession + CoreCrypto SHA256/SHA512 + RFC 8032 Ed25519 + zlib GZIP/ZIP + UIKit 選檔/分享）
│   └── commonTest/        # 跨 JVM 與 iOS 模擬器共用單元測試（含 RFC 8032 測試向量驗證）
├── androidApp/    # 原生 Android 應用（API 26–35，SharedPreferences + FileProvider 系統分享）
├── desktopApp/    # 原生 Windows / macOS / Linux 桌面應用（Compose for Desktop，.exe / .msi / .dmg / .jar）
└── iosApp/        # 原生 iOS SwiftUI 殼工程（XcodeGen + HGhubXShared.xcframework，支援 Files App 存取與系統分享）
```

### 四端平台適配對照
| 平台 | 執行引擎與打包 | 設定儲存 / 檔案匯出 |
| --- | --- | --- |
| **Android** | Android API 26–35（`.apk`） | `SharedPreferences` + `FileProvider` 系統分享 |
| **Windows** | Compose Desktop + Bundled JRE（免安裝 `.zip` / `.msi` / `.jar`） | `%APPDATA%\HGhubXStudio`（支援 `portable.flag` 可攜模式）+ `explorer.exe /select` |
| **macOS** | Compose Desktop + Bundled JRE（`.dmg` / `.jar`，相容 macOS 27 / Apple Silicon） | `~/Library/Application Support/HGhubXStudio` + `open -R` Finder 定位 |
| **iOS** | Kotlin/Native + Compose Multiplatform（`HGhubXShared.xcframework` / `.ipa` / Simulator `.app`） | `NSUserDefaults` + `Documents`（支援「檔案」App）+ `UIActivityViewController` 分享 |

---

## 建置與測試指令

### 1. 共用核心單元測試（JVM 與 iOS 模擬器）
```bash
gradle :shared:desktopTest
gradle :shared:iosSimulatorArm64Test   # 需 macOS + Xcode
```

### 2. Windows / macOS 桌面版
```bash
gradle :desktopApp:run
gradle :desktopApp:createDistributable # Windows 免安裝版 (.exe + JRE)
gradle :desktopApp:packageMsi          # Windows MSI
gradle :desktopApp:packageDmg          # macOS DMG
```
Windows 亦可使用內附的 [`build-windows.ps1`](./build-windows.ps1)。

### 3. Android 版
```bash
gradle :androidApp:testDebugUnitTest :androidApp:assembleDebug
```

### 4. iOS 版（macOS + Xcode + XcodeGen）
```bash
gradle :shared:assembleHGhubXSharedReleaseXCFramework
cd iosApp && xcodegen generate
open HGhubXStudio.xcodeproj
```

### 5. GitHub Actions 自動雲端四端編譯
每次推送至 `main` 後，[`.github/workflows/build.yml`](./.github/workflows/build.yml) 會自動產出四份 Artifacts：
- `HGhubX-Studio-v2.0.1-Windows`（免安裝 `.zip` + `.msi` + `.jar`）
- `HGhubX-Studio-v2.0.1-macOS`（`.dmg` + `.jar`）
- `HGhubX-Studio-v2.0.1-Android-APK`（`.apk`）
- `HGhubX-Studio-v2.0.1-iOS`（未簽章 `.ipa` + iOS Simulator `.app.zip` + `HGhubXShared.xcframework.zip`）
