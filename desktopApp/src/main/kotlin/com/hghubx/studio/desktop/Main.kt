package com.hghubx.studio.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.hghubx.studio.controller.StudioController
import com.hghubx.studio.model.I18n
import com.hghubx.studio.ui.StudioScreen
import java.awt.Color
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Polygon
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.swing.UIManager

fun main() {
    runCatching {
        System.setProperty("apple.awt.application.appearance", "system")
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
    }

    application {
        val controller = remember { StudioController(DesktopStudioPlatform()) }
        val state by controller.uiState.collectAsState()
        val strings = I18n.get(state.lang)
        val windowState = rememberWindowState(width = 1160.dp, height = 780.dp)
        val appIcon = remember { createStudioIconPainter() }

        DisposableEffect(Unit) {
            onDispose { controller.close() }
        }

        Window(
            onCloseRequest = {
                controller.close()
                exitApplication()
            },
            title = strings.appTitle,
            icon = appIcon,
            state = windowState,
        ) {
            LaunchedEffect(window) {
                window.minimumSize = Dimension(760, 580)
            }

            StudioScreen(
                controller = controller,
                onPickImportFile = {
                    pickLocalSourceFile(
                        parent = window,
                        title = strings.btnPickFile,
                        onSelected = controller::importPickedFile
                    )
                },
                onPickVerifyFile = {
                    pickLocalSourceFile(
                        parent = window,
                        title = strings.btnVerify,
                        onSelected = controller::verifyPickedFile
                    )
                }
            )
        }
    }
}

private fun pickLocalSourceFile(
    parent: Frame?,
    title: String,
    onSelected: (File) -> Unit,
) {
    EventQueue.invokeLater {
        val dialog = FileDialog(parent, title, FileDialog.LOAD).apply {
            file = "*.json;*.txt"
            setFilenameFilter { _, name ->
                val lower = name.lowercase()
                lower.endsWith(".json") || lower.endsWith(".txt")
            }
            isVisible = true
        }
        val dir = dialog.directory
        val fileName = dialog.file
        if (!dir.isNullOrBlank() && !fileName.isNullOrBlank()) {
            val selected = File(dir, fileName)
            if (selected.exists() && selected.isFile) {
                onSelected(selected)
            }
        }
    }
}

private fun createStudioIconPainter(): Painter {
    val size = 128
    val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val g = img.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        // Dark background matching Android ic_launcher.xml
        g.color = Color(0x1E, 0x1E, 0x1E)
        g.fillRoundRect(0, 0, size, size, 24, 24)
        // Cyan rounded media rectangle (#4CC2FF)
        g.color = Color(0x4C, 0xC2, 0xFF)
        g.fillRoundRect(18, 30, 92, 68, 16, 16)
        // Dark play triangle (#18181A)
        g.color = Color(0x18, 0x18, 0x1A)
        val triangle = Polygon(
            intArrayOf(52, 84, 52),
            intArrayOf(46, 64, 82),
            3
        )
        g.fillPolygon(triangle)
    } finally {
        g.dispose()
    }
    return BitmapPainter(img.toComposeImageBitmap())
}
