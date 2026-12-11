package com.hghubx.studio.controller

import com.hghubx.studio.platform.PlatformFile

/**
 * Platform abstraction implemented by Android, Desktop (Windows/macOS/Linux), and iOS.
 * Keeps all core studio logic, preferences, and Compose UI 100% shared in KMP commonMain.
 */
interface StudioPlatform {
    val platformName: String
    val isDesktop: Boolean
    val filesRoot: PlatformFile

    fun loadPrefs(): Map<String, String>
    fun savePrefs(values: Map<String, String>)
    fun copyToClipboard(label: String, text: String)

    /**
     * On Android: launches the system share chooser via FileProvider.
     * On iOS: presents UIActivityViewController.
     * On Windows/macOS/Linux: reveals the file in Explorer/Finder or opens its parent directory.
     */
    fun openOrShareFile(file: PlatformFile, chooserTitle: String): String?
}
