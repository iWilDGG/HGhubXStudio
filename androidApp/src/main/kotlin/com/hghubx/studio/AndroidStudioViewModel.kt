package com.hghubx.studio

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hghubx.studio.controller.StudioController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AndroidStudioViewModel(application: Application) : AndroidViewModel(application) {
    val controller: StudioController = StudioController(
        platform = AndroidStudioPlatform(application),
        scope = viewModelScope,
        ownsScope = false,
    )

    fun importPickedUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Cannot open file")
                }
            }
            bytes.onSuccess { controller.importPickedBytes(it) }
                .onFailure { controller.appendLog("[Import Error] ${it.message}") }
        }
    }

    fun verifyPickedUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Cannot open file")
                }
            }
            bytes.onSuccess { controller.verifyPickedBytes(it) }
                .onFailure { controller.appendLog("[Verify Error] ${it.message}") }
        }
    }

    override fun onCleared() {
        controller.close()
        super.onCleared()
    }
}
