package com.cue.pocketappbuilder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.ai.ProviderPreset
import com.cue.pocketappbuilder.ai.ProviderPresets
import com.cue.pocketappbuilder.buildtools.CheckStageResult
import com.cue.pocketappbuilder.buildtools.ReleaseKeyInfo
import com.cue.pocketappbuilder.buildtools.ToolchainArtifactPin
import com.cue.pocketappbuilder.core.cache.CacheBreakdown
import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.core.settings.StudioMode
import com.cue.pocketappbuilder.core.settings.StudioSettings
import com.cue.pocketappbuilder.core.settings.ThemeMode
import com.cue.pocketappbuilder.core.settings.UiStyle
import com.cue.pocketappbuilder.deps.MavenSearchHit
import com.cue.pocketappbuilder.ui.components.StudioAccordionSection
import com.cue.pocketappbuilder.ui.components.StudioBadge
import com.cue.pocketappbuilder.ui.components.StudioCard
import com.cue.pocketappbuilder.ui.components.StudioFilterPill
import com.cue.pocketappbuilder.ui.components.StudioPrimaryButton
import com.cue.pocketappbuilder.ui.components.StudioSecondaryButton
import com.cue.pocketappbuilder.ui.components.StudioSectionHeader
import com.cue.pocketappbuilder.ui.components.StudioSettingActionRow
import com.cue.pocketappbuilder.ui.components.StudioSubScreenHeader
import com.cue.pocketappbuilder.ui.components.StudioSwitchRow
import com.cue.pocketappbuilder.ui.components.StudioTextField
import com.cue.pocketappbuilder.ui.theme.CodeFontFamily
import com.cue.pocketappbuilder.ui.theme.StatusFailRed
import com.cue.pocketappbuilder.ui.theme.StatusPassGreen
import com.cue.pocketappbuilder.ui.theme.StatusWarnAmber

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsDetailScreen(
    section: SettingsSection,
    settings: StudioSettings,
    mavenCacheBytes: Long,
    cacheBreakdown: CacheBreakdown = CacheBreakdown(),
    getProviderKey: (ProviderPreset) -> String,
    onSaveProviderKey: (ProviderPreset, String) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetUiStyle: (UiStyle) -> Unit,
    onSetStudioMode: (StudioMode) -> Unit,
    onSetAutoApply: (Boolean) -> Unit,
    onSetPlanApprovalMode: (Boolean) -> Unit,
    onSetStepCap: (Int) -> Unit,
    onSetContextTokens: (Int) -> Unit,
    onSetCacheLimitMb: (Int) -> Unit,
    onSetUiTesterEnabled: (Boolean) -> Unit,
    onSetSoraEditor: (Boolean) -> Unit = {},
    onSetDebugCrashForwarder: (Boolean) -> Unit,
    onSetActiveProvider: (String) -> Unit,
    onSetFallbackProvider: (String) -> Unit,
    onSetCustomBaseUrl: (String) -> Unit,
    onSetProviderModel: (String, String) -> Unit,
    onFetchModels: () -> Unit,
    fetchedModels: List<String>,
    modelsLoading: Boolean,
    onClearMavenCache: () -> Unit,
    onPruneCacheToCap: () -> Unit = {},
    onOpenToolchain: () -> Unit,
    onOpenReleaseKeys: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenUiTesterSetup: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    onViewDiagnosticReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activePreset = ProviderPresets.byId(settings.activeProviderId)
    var keyInput by remember(activePreset.id) { mutableStateOf(getProviderKey(activePreset)) }
    var modelInput by remember(activePreset.id, settings.selectedModelByProvider) {
        mutableStateOf(settings.selectedModelByProvider[activePreset.id].orEmpty())
    }
    var customUrlInput by remember(settings.customBaseUrl) { mutableStateOf(settings.customBaseUrl) }
    var showModelMenu by remember { mutableStateOf(false) }

    var expandAppearance by remember { mutableStateOf(true) }
    var expandToolchain by remember { mutableStateOf(true) }
    var expandAiProvider by remember { mutableStateOf(true) }
    var expandAgentAndCache by remember { mutableStateOf(true) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (false) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "${settings.studioMode.label} mode • ${settings.uiStyle.label} • ${settings.themeMode.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (section == SettingsSection.APPEARANCE) StudioAccordionSection(
            title = "Appearance & Workspace Mode",
            subtitle = "${settings.studioMode.label} • ${settings.uiStyle.label} • ${settings.themeMode.label}",
            badge = settings.uiStyle.label,
            expanded = expandAppearance,
            onToggle = { expandAppearance = !expandAppearance },
            headerTestTag = "accordion_appearance",
        ) {
            Text("Workspace Mode", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StudioMode.entries.forEach { mode ->
                    StudioFilterPill(
                        selected = settings.studioMode == mode,
                        onClick = { onSetStudioMode(mode) },
                        label = mode.label,
                        modifier = Modifier.testTag("studio_mode_chip_${mode.id}"),
                    )
                }
            }
            Text(
                text = settings.studioMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text("Design System", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UiStyle.entries.forEach { style ->
                    StudioFilterPill(
                        selected = settings.uiStyle == style,
                        onClick = { onSetUiStyle(style) },
                        label = style.label,
                        modifier = Modifier.testTag("ui_style_chip_${style.id}"),
                    )
                }
            }
            Text(
                text = if (settings.uiStyle == UiStyle.MIUIX) {
                    "MIUIX HyperOS-style capsules, crisp cards, and translucent bottom bar."
                } else {
                    "Material You dynamic wallpaper colors on Android 12+ with rounded expressive hierarchy."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text("Color Mode", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.filter { it != ThemeMode.KELIVO }.forEach { mode ->
                    StudioFilterPill(
                        selected = settings.themeMode == mode,
                        onClick = { onSetThemeMode(mode) },
                        label = mode.label,
                        modifier = Modifier.testTag("theme_chip_${mode.id}"),
                    )
                }
            }

            TextButton(onClick = onReplayOnboarding) {
                Text("Open Guided Welcome Setup")
            }
        }

        if (section == SettingsSection.TOOLS) StudioAccordionSection(
            title = "Toolchain, Signing & Diagnostics",
            subtitle = "SDK Platform 36, PKCS12 keys, cache & reports",
            badge = "Java ${settings.onPhoneJavaLevel}",
            expanded = expandToolchain,
            onToggle = { expandToolchain = !expandToolchain },
            headerTestTag = "accordion_toolchain",
        ) {
            Text(
                text = "On-phone Java ${settings.onPhoneJavaLevel} • Kotlin 2.4.0 + Compose on-device",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StudioSettingActionRow(
                icon = Icons.Default.BuildCircle,
                title = "Toolchain, SDK & 8-Stage Self-Check",
                subtitle = "Verify aapt2, ECJ, Kotlin 2.4.0, D8 & apksig",
                onClick = onOpenToolchain,
                testTag = "settings_open_toolchain_button",
            )
            StudioSettingActionRow(
                icon = Icons.Default.Key,
                title = "Release Keystores (PKCS12)",
                subtitle = "Create, import, select, and back up signing keys",
                onClick = onOpenReleaseKeys,
                testTag = "settings_open_release_keys_button",
            )
            StudioSettingActionRow(
                icon = Icons.Default.BugReport,
                title = "View Diagnostic Report",
                subtitle = "Inspect redacted runtime & build crash logs",
                onClick = onViewDiagnosticReport,
                testTag = "settings_view_diagnostic_button",
            )
            StudioSettingActionRow(
                icon = Icons.Default.Policy,
                title = "Open Source Licenses (THIRD_PARTY.md)",
                subtitle = "View bundled compiler & SDK attributions",
                onClick = onOpenLicenses,
                testTag = "settings_open_licenses_button",
            )

            val totalKb = (cacheBreakdown.totalBytes.takeIf { it > 0 } ?: mavenCacheBytes) / 1024
            Text(
                text = "Storage Breakdown: $totalKb KB (Maven ${cacheBreakdown.mavenBytes / 1024} KB • Dex ${cacheBreakdown.dexedBytes / 1024} KB • Snapshots ${cacheBreakdown.snapshotsBytes / 1024} KB)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Cap: ${settings.cacheLimitMb} MB", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                listOf(256, 512, 1024).forEach { mb ->
                    StudioFilterPill(
                        selected = settings.cacheLimitMb == mb,
                        onClick = { onSetCacheLimitMb(mb) },
                        label = "${mb}M",
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onPruneCacheToCap) {
                    Text("Trim to Cap")
                }
                TextButton(
                    onClick = onClearMavenCache,
                    modifier = Modifier.testTag("clear_maven_cache_button"),
                ) {
                    Text("Clear Cache")
                }
            }
        }

        if (section == SettingsSection.AI) StudioAccordionSection(
            title = "AI Provider (BYOK)",
            subtitle = "${activePreset.displayName} • ${settings.selectedModelByProvider[activePreset.id].orEmpty().ifBlank { "No model set" }}",
            badge = "AES-GCM",
            expanded = expandAiProvider,
            onToggle = { expandAiProvider = !expandAiProvider },
            headerTestTag = "accordion_ai_provider",
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ProviderPresets.all.forEach { preset ->
                    StudioFilterPill(
                        selected = settings.activeProviderId == preset.id,
                        onClick = { onSetActiveProvider(preset.id) },
                        label = preset.id.replaceFirstChar { it.uppercase() },
                        modifier = Modifier.testTag("provider_chip_${preset.id}"),
                    )
                }
            }

            if (activePreset.id == "custom") {
                StudioTextField(
                    value = customUrlInput,
                    onValueChange = {
                        customUrlInput = it
                        onSetCustomBaseUrl(it)
                    },
                    label = "Custom HTTPS Base URL (e.g. https://.../v1)",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    text = "Endpoint: ${activePreset.defaultBaseUrl}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            StudioTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = "${activePreset.displayName} API Key (Keystore AES-GCM)",
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("provider_api_key_input"),
            )
            StudioPrimaryButton(
                onClick = { onSaveProviderKey(activePreset, keyInput) },
                modifier = Modifier.testTag("save_api_key_button"),
            ) {
                Icon(Icons.Default.Security, contentDescription = "Save encrypted key", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save Encrypted Key")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioTextField(
                    value = modelInput,
                    onValueChange = {
                        modelInput = it
                        onSetProviderModel(activePreset.id, it)
                    },
                    label = "Model ID",
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("model_id_input"),
                )
                StudioSecondaryButton(
                    onClick = {
                        onFetchModels()
                        showModelMenu = true
                    },
                    enabled = !modelsLoading,
                    modifier = Modifier.testTag("fetch_models_button"),
                ) {
                    Text(if (modelsLoading) "..." else "Fetch")
                }
                DropdownMenu(expanded = showModelMenu && fetchedModels.isNotEmpty(), onDismissRequest = { showModelMenu = false }) {
                    fetchedModels.take(25).forEach { m ->
                        DropdownMenuItem(
                            text = { Text(m) },
                            onClick = {
                                modelInput = m
                                onSetProviderModel(activePreset.id, m)
                                showModelMenu = false
                            },
                        )
                    }
                }
            }

            Text("Fallback Provider (optional)", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioFilterPill(
                    selected = settings.fallbackProviderId.isBlank(),
                    onClick = { onSetFallbackProvider("") },
                    label = "None",
                )
                ProviderPresets.all.filter { it.id != activePreset.id }.forEach { fb ->
                    StudioFilterPill(
                        selected = settings.fallbackProviderId == fb.id,
                        onClick = { onSetFallbackProvider(fb.id) },
                        label = fb.id,
                    )
                }
            }
        }

        if (section == SettingsSection.AGENT) StudioAccordionSection(
            title = "Agent Loop, Debugging & UI Tester",
            subtitle = "Steps ${settings.agentStepCap} • Plan approval ${if (settings.planApprovalMode) "ON" else "OFF"}",
            expanded = expandAgentAndCache,
            onToggle = { expandAgentAndCache = !expandAgentAndCache },
            headerTestTag = "accordion_agent_debug",
        ) {
            StudioSwitchRow(
                title = "Auto-apply agent diffs",
                subtitle = "Off by default — review Apply/Reject card per edit",
                checked = settings.autoApplyDiffs,
                onCheckedChange = onSetAutoApply,
                switchTestTag = "auto_apply_switch",
            )
            StudioSwitchRow(
                title = "Plan approval before edits",
                subtitle = "Ask user to approve step plan before touching files",
                checked = settings.planApprovalMode,
                onCheckedChange = onSetPlanApprovalMode,
                switchTestTag = "plan_approval_switch",
            )
            StudioSwitchRow(
                title = "Debug Crash Forwarder",
                subtitle = "Capture uncaught debug-app exceptions back into Studio",
                checked = settings.debugCrashForwarderEnabled,
                onCheckedChange = onSetDebugCrashForwarder,
                switchTestTag = "debug_crash_forwarder_switch",
            )
            StudioSwitchRow(
                title = "sora-editor code editor (beta)",
                subtitle = "Faster editor for big files; built-in editor keeps quick fixes and error marks",
                checked = settings.soraEditor,
                onCheckedChange = onSetSoraEditor,
                switchTestTag = "sora_editor_switch",
            )
            StudioSwitchRow(
                title = "Accessibility UI Tester (Opt-In)",
                subtitle = "Inspect layout clipping/accessibility in your built app",
                checked = settings.uiTesterEnabled,
                onCheckedChange = { enabled ->
                    onSetUiTesterEnabled(enabled)
                    if (enabled) onOpenUiTesterSetup()
                },
                switchTestTag = "ui_tester_switch",
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Step Cap: ${settings.agentStepCap}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                listOf(15, 25, 40).forEach { cap ->
                    StudioFilterPill(
                        selected = settings.agentStepCap == cap,
                        onClick = { onSetStepCap(cap) },
                        label = "$cap",
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Context: ${settings.contextWindowTokens / 1024}k", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                listOf(16384, 32768, 65536).forEach { ctx ->
                    StudioFilterPill(
                        selected = settings.contextWindowTokens == ctx,
                        onClick = { onSetContextTokens(ctx) },
                        label = "${ctx / 1024}k",
                    )
                }
            }
        }
    }
}

@Composable
fun ToolchainScreen(
    pins: List<ToolchainArtifactPin>,
    elfSummary: String,
    sdkInstalled: Boolean,
    sdkDownloading: Boolean,
    sdkDownloadStatus: String,
    selfCheckRunning: Boolean,
    selfCheckStages: List<CheckStageResult>,
    selfCheckReady: Boolean,
    javaLevel: String,
    onDownloadSdk: (force: Boolean) -> Unit,
    onRunSelfCheck: () -> Unit,
    onCopy16KbWorkflowHint: () -> Unit = {},
    onBack: () -> Unit,
) {
    var showTermsDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubScreenHeader(
            title = "Toolchain & 8-Stage Check",
            subtitle = "On-phone Java $javaLevel • Kotlin 2.4.0",
            onBack = onBack,
            backTestTag = "toolchain_back_button",
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                StudioCard(
                    borderColor = if (selfCheckReady) StatusPassGreen.copy(alpha = 0.45f) else null,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (selfCheckReady) "Status: READY (8/8 Passed)" else "Status: Setup Required",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selfCheckReady) StatusPassGreen else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        StudioBadge(
                            text = if (selfCheckReady) "READY" else "SETUP",
                            containerColor = (if (selfCheckReady) StatusPassGreen else MaterialTheme.colorScheme.primary).copy(alpha = 0.14f),
                            contentColor = if (selfCheckReady) StatusPassGreen else MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(elfSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (elfSummary.contains("0x1000", ignoreCase = true) || elfSummary.contains("4 KB", ignoreCase = true)) {
                        TextButton(onClick = onCopy16KbWorkflowHint) {
                            Text("Copy 16 KB aapt2 NDK Workflow Dispatch Command")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioSecondaryButton(
                            onClick = { showTermsDialog = true },
                            enabled = !sdkDownloading,
                            modifier = Modifier.weight(1f).testTag("download_sdk_button"),
                        ) {
                            Text(if (sdkInstalled) "Repair SDK" else "Download SDK")
                        }
                        StudioPrimaryButton(
                            onClick = onRunSelfCheck,
                            enabled = !selfCheckRunning && !sdkDownloading,
                            modifier = Modifier.weight(1f).testTag("run_self_check_button"),
                        ) {
                            Text("Run Check (8)")
                        }
                    }

                    if (sdkDownloading || sdkDownloadStatus.isNotBlank()) {
                        if (sdkDownloading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(sdkDownloadStatus, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                OutOfScopeNoticeCard(
                    title = "Not Supported On-Device (Desktop / CI Only)",
                    body = "NDK / C++ native compilation and kapt / KSP symbol processors require a full desktop toolchain. " +
                        "Export your project ZIP or push to GitHub to run Android Gradle builds for C++ or KSP modules.",
                )
            }

            if (selfCheckStages.isNotEmpty()) {
                item { StudioSectionHeader(title = "8-Stage Verification Results") }
                items(selfCheckStages) { stage ->
                    StudioCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (stage.passed) Icons.Default.CheckCircle else Icons.Default.Error,
                                contentDescription = null,
                                tint = if (stage.passed) StatusPassGreen else StatusFailRed,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${stage.stageNumber}. ${stage.title} (${stage.durationMs} ms)", style = MaterialTheme.typography.titleSmall)
                                Text(stage.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item { StudioSectionHeader(title = "Pinned Components & SHA-256") }
            items(pins, key = { it.id }) { pin ->
                StudioCard(contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${pin.name} (${pin.version})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        StudioBadge(
                            text = pin.licenseName,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text("SHA-256: ${pin.expectedSha256}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = CodeFontFamily))
                    Text("Source: ${pin.sourceUrl}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (pin.isDownloadedOnDevice) {
                        StudioSecondaryButton(
                            onClick = { showTermsDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Repair / Verify")
                        }
                    }
                }
            }
        }
    }

    if (showTermsDialog) {
        AlertDialog(
            onDismissRequest = { showTermsDialog = false },
            title = { Text("Android SDK License Terms") },
            text = {
                Text(
                    "To build Android apps on device, Pocket App Studio downloads Android SDK Platform 36 (platform-36_r02.zip) from dl.google.com and core-lambda-stubs.jar from AOSP. " +
                        "At least 1 GiB of free storage is required. By tapping Accept & Download, you agree to the Android Software Development Kit License Agreement.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTermsDialog = false
                        onDownloadSdk(sdkInstalled)
                    },
                    modifier = Modifier.testTag("accept_sdk_terms_button"),
                ) { Text("Accept & Download") }
            },
            dismissButton = {
                TextButton(onClick = { showTermsDialog = false }) { Text("Decline") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DependenciesScreen(
    pabConfig: PabConfig?,
    searchResults: List<MavenSearchHit> = emptyList(),
    searching: Boolean = false,
    onSearchMaven: (String) -> Unit = {},
    onAddDependency: (String) -> Unit,
    onRemoveDependency: (String) -> Unit,
    onBack: () -> Unit,
) {
    var coordInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubScreenHeader(
            title = "Project Dependencies",
            subtitle = "Maven Central, Google Maven & JitPack",
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudioTextField(
                        value = coordInput,
                        onValueChange = { coordInput = it },
                        label = "group:artifact:version",
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("dependency_coord_input"),
                    )
                    StudioPrimaryButton(
                        onClick = {
                            if (coordInput.isNotBlank()) {
                                onAddDependency(coordInput.trim())
                                coordInput = ""
                            }
                        },
                        modifier = Modifier.testTag("add_dependency_button"),
                    ) { Text("Add") }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudioTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "Search Maven Central (e.g. retrofit, room, compose)",
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("maven_search_input"),
                    )
                    StudioSecondaryButton(
                        onClick = { if (searchQuery.isNotBlank()) onSearchMaven(searchQuery.trim()) },
                        enabled = !searching,
                        modifier = Modifier.testTag("maven_search_button"),
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "Search Maven Central", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (searching) "..." else "Find")
                    }
                }
            }

            if (searchResults.isNotEmpty()) {
                item { StudioSectionHeader(title = "Search Results", trailing = "${searchResults.size}") }
                items(searchResults.take(15), key = { it.coordinate }) { hit ->
                    StudioCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(hit.coordinate, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Latest ${hit.latestVersion} (${hit.packaging})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onAddDependency(hit.coordinate) }) {
                                Icon(Icons.Default.Add, contentDescription = "Add ${hit.coordinate}")
                            }
                        }
                    }
                }
            }

            item {
                Text("Quick add", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.size(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioSecondaryButton(onClick = { onAddDependency("androidx.appcompat:appcompat:1.7.0") }) { Text("AppCompat 1.7") }
                    StudioSecondaryButton(onClick = { onAddDependency("com.google.android.material:material:1.12.0") }) { Text("Material 1.12") }
                    StudioSecondaryButton(onClick = { onAddDependency("com.squareup.okhttp3:okhttp:4.12.0") }) { Text("OkHttp 4.12") }
                    StudioSecondaryButton(onClick = { onAddDependency("androidx.activity:activity-compose:1.9.3") }) { Text("Compose Activity") }
                }
            }

            item {
                OutOfScopeNoticeCard(
                    title = "Not Compiled On Device",
                    body = "C++ / NDK native libraries and kapt / KSP code generators are desktop-only. " +
                        "Room runtime JARs resolve cleanly, while generated DAO code can be exported to full Android Gradle.",
                )
            }

            item {
                StudioSectionHeader(
                    title = "Configured Dependencies",
                    trailing = "${pabConfig?.deps?.size ?: 0}",
                )
            }
            items(pabConfig?.deps ?: emptyList()) { dep ->
                StudioCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(dep, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onRemoveDependency(dep) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove $dep")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReleaseKeysScreen(
    keys: List<ReleaseKeyInfo>,
    activeProjectKeyAlias: String?,
    onCreateKey: (alias: String, cn: String, org: String, pass: String) -> Unit,
    onImportKeystoreClick: () -> Unit = {},
    onSelectForProject: (String?) -> Unit,
    onExportKeyBackup: (String) -> Unit,
    onBack: () -> Unit,
) {
    var alias by remember { mutableStateOf("release") }
    var cn by remember { mutableStateOf("Pocket Studio Developer") }
    var org by remember { mutableStateOf("Cue Apps") }
    var pass by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubScreenHeader(
            title = "Release Keystores (PKCS12)",
            subtitle = "v2 + v3 APK & AAB signing",
            onBack = onBack,
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                StudioCard {
                    Text("Create or Import Release Key", style = MaterialTheme.typography.titleMedium)
                    StudioTextField(value = alias, onValueChange = { alias = it }, label = "Key Alias", singleLine = true, modifier = Modifier.fillMaxWidth())
                    StudioTextField(value = cn, onValueChange = { cn = it }, label = "Common Name (CN)", singleLine = true, modifier = Modifier.fillMaxWidth())
                    StudioTextField(value = org, onValueChange = { org = it }, label = "Organization", singleLine = true, modifier = Modifier.fillMaxWidth())
                    StudioTextField(value = pass, onValueChange = { pass = it }, label = "Password (min 6 chars)", visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioPrimaryButton(
                            onClick = { onCreateKey(alias, cn, org, pass); pass = "" },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Generate PKCS12")
                        }
                        StudioSecondaryButton(
                            onClick = onImportKeystoreClick,
                            modifier = Modifier.testTag("import_keystore_button"),
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = "Import Keystore", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import")
                        }
                    }
                }
            }
            item {
                StudioSecondaryButton(onClick = { onSelectForProject(null) }) {
                    Text(if (activeProjectKeyAlias == null) "✓ Active: Debug Keystore" else "Use Debug Keystore")
                }
            }
            items(keys, key = { it.alias }) { k ->
                val selected = activeProjectKeyAlias == k.alias
                StudioCard(
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
                    borderColor = if (selected) MaterialTheme.colorScheme.primary else null,
                    onClick = { onSelectForProject(k.alias) },
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${k.alias} ${if (selected) "(Active)" else ""}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(k.fileName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onExportKeyBackup(k.alias) }) {
                            Icon(Icons.Default.Share, contentDescription = "Backup ${k.alias}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LicensesScreen(
    licensesMarkdown: String,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubScreenHeader(
            title = "Third-Party Licenses",
            subtitle = "THIRD_PARTY.md",
            onBack = onBack,
        )
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item {
                StudioCard {
                    Text(licensesMarkdown, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun OutOfScopeNoticeCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    StudioCard(
        containerColor = StatusWarnAmber.copy(alpha = 0.09f),
        borderColor = StatusWarnAmber.copy(alpha = 0.35f),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = StatusWarnAmber, modifier = Modifier.size(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
