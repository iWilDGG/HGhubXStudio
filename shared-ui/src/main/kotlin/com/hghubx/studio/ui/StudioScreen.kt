package com.hghubx.studio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hghubx.studio.controller.StudioController
import com.hghubx.studio.controller.StudioUiState
import com.hghubx.studio.core.HealthStatus
import com.hghubx.studio.model.AiProvider
import com.hghubx.studio.model.FilterMode
import com.hghubx.studio.model.I18n
import com.hghubx.studio.model.Lang
import com.hghubx.studio.model.StudioStrings
import com.hghubx.studio.model.ThemeMode

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4CC2FF),
    onPrimary = Color(0xFF101820),
    background = Color(0xFF1E1E1E),
    onBackground = Color(0xFFF0F0F0),
    surface = Color(0xFF28282B),
    onSurface = Color(0xFFF0F0F0),
    surfaceVariant = Color(0xFF2C2C30),
    onSurfaceVariant = Color(0xFFB8BCC4),
    outline = Color(0xFF424248),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0067C0),
    onPrimary = Color.White,
    background = Color(0xFFF3F3F3),
    onBackground = Color(0xFF181818),
    surface = Color.White,
    onSurface = Color(0xFF181818),
    surfaceVariant = Color(0xFFE8E8EC),
    onSurfaceVariant = Color(0xFF4A4A52),
    outline = Color(0xFFD0D0D6),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    controller: StudioController,
    onPickImportFile: () -> Unit,
    onPickVerifyFile: () -> Unit,
) {
    val state by controller.uiState.collectAsState()
    val s = I18n.get(state.lang)
    val isDark = state.theme == ThemeMode.DARK
    val colors = if (isDark) DarkColors else LightColors
    val listBg = if (isDark) Color(0xFF18181A) else Color.White

    var showLangMenu by remember { mutableStateOf(false) }

    MaterialTheme(colorScheme = colors) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(s.appTitle, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1)
                            Text(
                                s.badgeFor(controller.platform.platformName),
                                fontSize = 11.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    },
                    actions = {
                        Box {
                            OutlinedButton(
                                onClick = { showLangMenu = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(state.lang.displayLabel, fontSize = 12.sp)
                            }
                            DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                                Lang.entries.forEach { lang ->
                                    DropdownMenuItem(
                                        text = { Text(lang.displayLabel) },
                                        onClick = {
                                            controller.setLang(lang)
                                            showLangMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { controller.toggleTheme() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text(if (isDark) s.themeDark else s.themeLight, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.background,
                        titleContentColor = colors.onBackground
                    )
                )
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .background(colors.background)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                val isWide = maxWidth >= 900.dp

                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isWide) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            BatchCheckCard(
                                state = state,
                                s = s,
                                colors = colors,
                                controller = controller,
                                onPickImportFile = onPickImportFile,
                                modifier = Modifier.weight(1f)
                            )
                            SingleSiteBuilderCard(
                                state = state,
                                s = s,
                                colors = colors,
                                controller = controller,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        BatchCheckCard(
                            state = state,
                            s = s,
                            colors = colors,
                            controller = controller,
                            onPickImportFile = onPickImportFile,
                            modifier = Modifier.fillMaxWidth()
                        )
                        SingleSiteBuilderCard(
                            state = state,
                            s = s,
                            colors = colors,
                            controller = controller,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Progress + Stats + Tools
                    if (state.busy || state.progressTotal > 0) {
                        val progress = if (state.progressTotal > 0) state.progressDone.toFloat() / state.progressTotal else 0f
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    }

                    Text(
                        state.statsText,
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        OutlinedButton(
                            onClick = onPickVerifyFile,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(s.btnVerify, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = controller::mergeStandalonePlugins,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(s.btnMerge, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = controller::clearLogs,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(s.btnClear, fontSize = 12.sp)
                        }
                        FilterMode.entries.forEach { fm ->
                            FilterChip(
                                selected = state.filterMode == fm,
                                onClick = { controller.setFilterMode(fm) },
                                label = { Text(s.filterLabel(fm), fontSize = 11.sp) }
                            )
                        }
                    }

                    // Results List + Console Log (Side-by-side on Desktop wide windows, stacked on Phone)
                    if (isWide) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth().weight(1f)
                        ) {
                            ResultsListPanel(
                                state = state,
                                colors = colors,
                                listBg = listBg,
                                onRowTap = controller::onRowTapped,
                                modifier = Modifier.weight(0.54f).fillMaxHeight()
                            )
                            ConsoleLogPanel(
                                logs = state.logs,
                                colors = colors,
                                listBg = listBg,
                                modifier = Modifier.weight(0.46f).fillMaxHeight()
                            )
                        }
                    } else {
                        ResultsListPanel(
                            state = state,
                            colors = colors,
                            listBg = listBg,
                            onRowTap = controller::onRowTapped,
                            modifier = Modifier.fillMaxWidth().weight(0.54f).heightIn(min = 120.dp)
                        )
                        ConsoleLogPanel(
                            logs = state.logs,
                            colors = colors,
                            listBg = listBg,
                            modifier = Modifier.fillMaxWidth().weight(0.46f).heightIn(min = 100.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchCheckCard(
    state: StudioUiState,
    s: StudioStrings,
    colors: ColorScheme,
    controller: StudioController,
    onPickImportFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outline),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = state.inputSource,
                    onValueChange = controller::updateInputSource,
                    label = { Text(s.lblSource, fontSize = 12.sp) },
                    placeholder = { Text(s.cueSource, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = onPickImportFile, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text(s.btnPickFile, fontSize = 12.sp)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = state.proxy,
                    onValueChange = controller::updateProxy,
                    label = { Text(s.lblProxy, fontSize = 12.sp) },
                    placeholder = { Text(s.cueProxy, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Checkbox(checked = state.autoHeal, onCheckedChange = controller::updateAutoHeal)
                Text(s.chkAutoHeal, fontSize = 12.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = controller::startBatchCheckAndHeal,
                    enabled = !state.busy,
                    modifier = Modifier.weight(1.4f),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(s.btnRunBatch, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = controller::stopActiveJob,
                    enabled = state.busy,
                    modifier = Modifier.weight(0.7f),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(s.btnStop, fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = controller::shareLatestOutput,
                    modifier = Modifier.weight(0.9f),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(
                        s.outputActionLabel(controller.platform.isDesktop),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SingleSiteBuilderCard(
    state: StudioUiState,
    s: StudioStrings,
    colors: ColorScheme,
    controller: StudioController,
    modifier: Modifier = Modifier,
) {
    var showAiMenu by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outline),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = state.siteUrl,
                onValueChange = controller::updateSiteUrl,
                label = { Text(s.lblSiteUrl, fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.weight(1.25f)) {
                    OutlinedButton(
                        onClick = { showAiMenu = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(s.providerLabel(state.aiProvider), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = showAiMenu, onDismissRequest = { showAiMenu = false }) {
                        AiProvider.entries.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(s.providerLabel(p), fontSize = 13.sp) },
                                onClick = {
                                    controller.updateAiProvider(p)
                                    showAiMenu = false
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                OutlinedTextField(
                    value = state.aiKey,
                    onValueChange = controller::updateAiKey,
                    placeholder = { Text(s.cueAiKey, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = controller::startBuildSite,
                    enabled = !state.busy,
                    modifier = Modifier.weight(1.2f),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                ) {
                    Text(s.btnBuildJson, fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = controller::copyShareCode,
                    modifier = Modifier.weight(0.95f),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(s.btnCopyShare, fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = controller::copyAiPrompt,
                    modifier = Modifier.weight(0.95f),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(s.btnCopyPrompt, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ResultsListPanel(
    state: StudioUiState,
    colors: ColorScheme,
    listBg: Color,
    onRowTap: (com.hghubx.studio.core.CheckEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = listBg,
        border = BorderStroke(1.dp, colors.outline),
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    ) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(state.visibleRows) { idx, row ->
                val statusColor = when (row.status) {
                    HealthStatus.HEALTHY -> Color(0xFF4ADE80)
                    HealthStatus.BROWSER_REQUIRED -> Color(0xFF60A5FA)
                    HealthStatus.BLOCKED_OR_CF -> Color(0xFFFBBF24)
                    HealthStatus.BAD_COVER, HealthStatus.DEAD -> Color(0xFFF87171)
                    HealthStatus.CANCELLED -> colors.onSurfaceVariant
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRowTap(row) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "${idx + 1}. ${row.name} (${row.host})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("${row.status.label(state.lang)} · ${row.latencyMs}ms", fontSize = 11.sp, color = statusColor)
                    }
                    Text(
                        "${row.id} · ${row.detail}",
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun ConsoleLogPanel(
    logs: String,
    colors: ColorScheme,
    listBg: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = listBg,
        border = BorderStroke(1.dp, colors.outline),
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    ) {
        val logScroll = rememberScrollState()
        LaunchedEffect(logs.length) {
            logScroll.scrollTo(logScroll.maxValue)
        }
        SelectionContainer {
            Text(
                text = logs,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(logScroll)
                    .padding(8.dp)
            )
        }
    }
}
