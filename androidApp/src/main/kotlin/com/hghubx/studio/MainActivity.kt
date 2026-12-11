package com.hghubx.studio

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.hghubx.studio.model.ThemeMode
import com.hghubx.studio.ui.StudioScreen

class MainActivity : ComponentActivity() {
    private val viewModel: AndroidStudioViewModel by viewModels()

    private val pickImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importPickedUri(it) }
    }

    private val pickVerifyLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.verifyPickedUri(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#1E1E1E")),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#1E1E1E"))
        )
        setContent {
            val uiState by viewModel.controller.uiState.collectAsState()
            val isDark = uiState.theme == ThemeMode.DARK
            LaunchedEffect(isDark) {
                if (isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.parseColor("#1E1E1E")),
                        navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#1E1E1E"))
                    )
                } else {
                    val lightScrim = Color.parseColor("#F3F3F3")
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(lightScrim, lightScrim),
                        navigationBarStyle = SystemBarStyle.light(lightScrim, lightScrim)
                    )
                }
            }
            StudioScreen(
                controller = viewModel.controller,
                onPickImportFile = {
                    pickImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onPickVerifyFile = {
                    pickVerifyLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            )
        }
    }
}
