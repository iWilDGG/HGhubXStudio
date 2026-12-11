package com.hghubx.studio.ios

import com.hghubx.studio.controller.StudioPlatform
import com.hghubx.studio.platform.PlatformFile
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

class IosStudioPlatform : StudioPlatform {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val prefKeys = listOf("lang", "theme", "input", "proxy", "auto_heal", "site_url", "ai_provider", "ai_key")
    private val keyPrefix = "hghubx_studio_"

    override val platformName: String = "iOS"
    override val isDesktop: Boolean = false

    override val filesRoot: PlatformFile = resolveDocumentsDir().also { it.mkdirs() }

    private fun resolveDocumentsDir(): PlatformFile {
        val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        val docPath = (dirs.firstOrNull() as? String) ?: ""
        return PlatformFile(docPath)
    }

    override fun loadPrefs(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (k in prefKeys) {
            val v = defaults.stringForKey("$keyPrefix$k")
            if (v != null) out[k] = v
        }
        return out
    }

    override fun savePrefs(values: Map<String, String>) {
        values.forEach { (k, v) ->
            defaults.setObject(v, forKey = "$keyPrefix$k")
        }
    }

    override fun copyToClipboard(label: String, text: String) {
        dispatch_async(dispatch_get_main_queue()) {
            UIPasteboard.generalPasteboard.string = text
        }
    }

    override fun openOrShareFile(file: PlatformFile, chooserTitle: String): String {
        val url = NSURL.fileURLWithPath(file.absolutePath)
        dispatch_async(dispatch_get_main_queue()) {
            val rootVc = topViewController() ?: return@dispatch_async
            val vc = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
            vc.popoverPresentationController?.sourceView = rootVc.view
            rootVc.presentViewController(vc, animated = true, completion = null)
        }
        return file.name
    }
}

internal fun topViewController(): UIViewController? {
    val app = UIApplication.sharedApplication
    var vc = app.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) {
        vc = vc.presentedViewController
    }
    return vc
}
