package com.hghubx.studio.controller

import java.io.File

/**
 * Platform abstraction implemented separately by Android and Desktop (Windows/macOS/Linux).
 * Keeps all core studio logic, preferences, and Compose UI 100% shared.
 */
interface StudioPlatform {
    val platformName: String
    val isDesktop: Boolean
    val filesRoot: File

    fun loadPrefs(): Map<String, String>
    fun savePrefs(values: Map<String, String>)
    fun copyToClipboard(label: String, text: String)

    /**
     * On Android: launches the system share chooser via FileProvider.
     * On Windows/Desktop: reveals the file in Explorer/Finder or opens its parent directory.
     * Returns an optional status/log note (e.g., file path revealed on desktop).
     */
    fun openOrShareFile(file: File, chooserTitle: String): String?
}
