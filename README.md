# HGhubX Studio v2.0.1 — 多平台版 (Android + Windows / Desktop 共用核心)

由原始 Android 版重構為 **Android + Windows（Compose for Desktop）共用核心與 UI** 的多平台專案，完整保留所有核心能力並針對桌面寬螢幕最佳化排版。

## 專案模組架構

```text
HGhubXStudio/
├── core/          # 純 JVM 共用核心（0 Android 相依）：巡檢、自動修復、AI/本機製源、Ed25519 加簽驗簽、I18n、StudioController
├── shared-ui/     # 共用 Compose Material 3 介面（自動適配手機直向與 Windows 寬螢幕左右分欄）
├── androidApp/    # 原生 Android 應用（API 26–35，SharedPreferences + FileProvider 系統分享）
└── desktopApp/    # 原生 Windows / macOS / Linux 桌面應用（Compose for Desktop，原生選檔視窗 + Explorer 定位輸出）
```

### 共用與平台差異對照
| 層級 | 共用程度 | 實作方式 |
| --- | --- | --- |
| `core/` 業務引擎 & `StudioController` | **100% 共用** | 純 JVM Kotlin（OkHttp + BouncyCastle + Coroutines） |
| `shared-ui/` Compose Material 3 畫面 | **100% 共用** | `StudioScreen.kt` 依視窗寬度自動切換手機單欄 / 桌面雙欄 |
| 設定儲存 / 剪貼簿 / 檔案匯出 | **平台薄層** | `AndroidStudioPlatform`（SharedPreferences + FileProvider）vs `DesktopStudioPlatform`（`%APPDATA%\HGhubXStudio` + `explorer.exe /select`） |

> **Windows 可攜模式（Portable Mode）**：在執行檔同目錄建立空檔案 `portable.flag`（或啟動參數加上 `-Dhghubx.portable=true`），所有設定、金鑰與輸出目錄都會保存在程式旁的 `hghubx-data/`。

---

## 建置與執行指令

環境需求：**JDK 17+**、**Gradle 8.9**（或直接用 **Android Studio / IntelliJ IDEA** 開啟本目錄）。

### 1. 執行共用核心單元測試（不需要 Android SDK）
```bash
gradle :core:test
```

### 2. Windows 桌面版開發執行與打包
在 Windows PowerShell 可直接使用內附腳本 [`build-windows.ps1`](./build-windows.ps1)：

```powershell
# 直接啟動桌面版視窗
.\build-windows.ps1 -Target run

# 打包免安裝綠色版（內含精簡 JRE 與 HGhubX Studio.exe，無須安裝 Java）
.\build-windows.ps1 -Target portable

# 打包 Windows MSI / EXE 安裝檔（需安裝 WiX Toolset）
.\build-windows.ps1 -Target msi

# 打包單一可執行 JAR（需目標電腦有 Java 17+）
.\build-windows.ps1 -Target jar
```

或直接呼叫 Gradle：
```powershell
gradle :desktopApp:run
gradle :desktopApp:createDistributable
gradle :desktopApp:packageMsi
gradle :desktopApp:packageUberJarForCurrentOS
```

### 3. Android 版建置
```powershell
gradle :androidApp:testDebugUnitTest :androidApp:assembleDebug
```

### 4. GitHub Actions 自動雲端編譯（免本機 Windows 環境）
專案已內附 [`.github/workflows/build.yml`](./.github/workflows/build.yml)，推送至 GitHub 後會自動：
- 執行 `:core:test`
- 在 `windows-latest` 自動編譯出 **Windows 免安裝 `.zip`、`.msi` 安裝檔、Fat `.jar`**
- 在 `ubuntu-latest` 自動編譯出 **Android Debug `.apk`**
