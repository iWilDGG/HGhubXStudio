package com.hghubx.studio

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.hghubx.studio.controller.StudioPlatform
import com.hghubx.studio.platform.PlatformFile

class AndroidStudioPlatform(
    private val application: Application,
) : StudioPlatform {
    private val prefs = application.getSharedPreferences("hghubx_studio_prefs", Context.MODE_PRIVATE)

    override val platformName: String = "Android"
    override val isDesktop: Boolean = false
    override val filesRoot: PlatformFile = PlatformFile(application.filesDir)

    override fun loadPrefs(): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        prefs.all.forEach { (k, v) ->
            if (v != null) result[k] = v.toString()
        }
        return result
    }

    override fun savePrefs(values: Map<String, String>) {
        val editor = prefs.edit()
        values.forEach { (k, v) ->
            if (k == "auto_heal") {
                editor.putBoolean(k, v.toBooleanStrictOrNull() ?: true)
            } else {
                editor.putString(k, v)
            }
        }
        editor.apply()
    }

    override fun copyToClipboard(label: String, text: String) {
        val cm = application.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    override fun openOrShareFile(file: PlatformFile, chooserTitle: String): String? {
        val jvmFile = file.jvmFile
        val uri = FileProvider.getUriForFile(application, "${application.packageName}.fileprovider", jvmFile)
        val mime = if (jvmFile.name.endsWith(".zip", ignoreCase = true)) "application/zip" else "application/json"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        application.startActivity(chooser)
        return null
    }
}
