package com.hghubx.studio.desktop

import com.hghubx.studio.controller.StudioPlatform
import com.hghubx.studio.platform.PlatformFile
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Properties

class DesktopStudioPlatform : StudioPlatform {
    private val osNameLower: String = System.getProperty("os.name", "Desktop").lowercase()

    override val platformName: String = when {
        osNameLower.contains("win") -> "Windows"
        osNameLower.contains("mac") -> "macOS"
        osNameLower.contains("nix") || osNameLower.contains("nux") -> "Linux"
        else -> "Desktop"
    }

    override val isDesktop: Boolean = true

    private val jvmFilesRoot: File = resolveDataRoot().also { it.mkdirs() }
    override val filesRoot: PlatformFile = PlatformFile(jvmFilesRoot)

    private val prefsFile: File = File(jvmFilesRoot, "studio-settings.properties")

    private fun resolveDataRoot(): File {
        val workingDir = File(System.getProperty("user.dir", "."))
        val portableMode = System.getProperty("hghubx.portable")?.equals("true", ignoreCase = true) == true ||
            File(workingDir, "portable.flag").exists()
        if (portableMode) {
            return File(workingDir, "hghubx-data")
        }
        return when {
            osNameLower.contains("win") -> {
                val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                if (appData != null) File(appData, "HGhubXStudio")
                else File(System.getProperty("user.home"), ".hghubx-studio")
            }
            osNameLower.contains("mac") -> {
                File(System.getProperty("user.home"), "Library/Application Support/HGhubXStudio")
            }
            else -> {
                val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                if (xdg != null) File(xdg, "hghubx-studio")
                else File(System.getProperty("user.home"), ".local/share/hghubx-studio")
            }
        }
    }

    override fun loadPrefs(): Map<String, String> {
        if (!prefsFile.exists()) return emptyMap()
        val props = Properties()
        prefsFile.bufferedReader(StandardCharsets.UTF_8).use { reader ->
            props.load(reader)
        }
        val out = LinkedHashMap<String, String>()
        props.stringPropertyNames().forEach { key ->
            out[key] = props.getProperty(key)
        }
        return out
    }

    override fun savePrefs(values: Map<String, String>) {
        jvmFilesRoot.mkdirs()
        val props = Properties()
        values.forEach { (k, v) -> props.setProperty(k, v) }
        prefsFile.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
            props.store(writer, "HGhubX Studio Desktop Preferences")
        }
    }

    override fun copyToClipboard(label: String, text: String) {
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        clipboard.setContents(StringSelection(text), null)
    }

    override fun openOrShareFile(file: PlatformFile, chooserTitle: String): String {
        val target = file.jvmFile.absoluteFile
        when {
            osNameLower.contains("win") -> {
                if (target.isFile) {
                    ProcessBuilder("explorer.exe", "/select,${target.absolutePath}").start()
                } else {
                    ProcessBuilder("explorer.exe", target.absolutePath).start()
                }
            }
            osNameLower.contains("mac") -> {
                if (target.isFile) {
                    ProcessBuilder("open", "-R", target.absolutePath).start()
                } else {
                    ProcessBuilder("open", target.absolutePath).start()
                }
            }
            else -> {
                val dir = if (target.isDirectory) target else (target.parentFile ?: target)
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                    Desktop.getDesktop().open(dir)
                }
            }
        }
        return target.absolutePath
    }
}
