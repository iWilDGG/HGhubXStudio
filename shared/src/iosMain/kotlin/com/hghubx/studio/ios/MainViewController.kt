package com.hghubx.studio.ios

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.hghubx.studio.controller.StudioController
import com.hghubx.studio.platform.toByteArray
import com.hghubx.studio.ui.StudioScreen
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private var activePickerDelegate: DocumentPickerDelegate? = null

private class DocumentPickerDelegate(
    private val onBytesPicked: (ByteArray) -> Unit,
    private val onError: (String) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        activePickerDelegate = null
        if (url == null) return
        val accessed = url.startAccessingSecurityScopedResource()
        try {
            val data = NSData.dataWithContentsOfURL(url)
            if (data != null) {
                onBytesPicked(data.toByteArray())
            } else {
                onError("Cannot read picked file")
            }
        } finally {
            if (accessed) url.stopAccessingSecurityScopedResource()
        }
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        activePickerDelegate = null
    }
}

private fun presentIosDocumentPicker(
    onBytesPicked: (ByteArray) -> Unit,
    onError: (String) -> Unit,
) {
    dispatch_async(dispatch_get_main_queue()) {
        val hostVc = topViewController() ?: return@dispatch_async
        val types = listOf(UTTypeJSON, UTTypePlainText, UTTypeItem)
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        val delegate = DocumentPickerDelegate(onBytesPicked, onError)
        activePickerDelegate = delegate
        picker.delegate = delegate
        picker.allowsMultipleSelection = false
        hostVc.presentViewController(picker, animated = true, completion = null)
    }
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    val controller = remember { StudioController(IosStudioPlatform()) }

    DisposableEffect(Unit) {
        onDispose { controller.close() }
    }

    StudioScreen(
        controller = controller,
        onPickImportFile = {
            presentIosDocumentPicker(
                onBytesPicked = controller::importPickedBytes,
                onError = { controller.appendLog("[Import Error] $it") }
            )
        },
        onPickVerifyFile = {
            presentIosDocumentPicker(
                onBytesPicked = controller::verifyPickedBytes,
                onError = { controller.appendLog("[Verify Error] $it") }
            )
        }
    )
}
