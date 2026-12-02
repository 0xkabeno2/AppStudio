package com.cue.pocketappbuilder.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.BuildResult
import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.ui.components.StudioBadge
import com.cue.pocketappbuilder.ui.components.StudioCard
import com.cue.pocketappbuilder.ui.components.StudioDangerButton
import com.cue.pocketappbuilder.ui.components.StudioFilterPill
import com.cue.pocketappbuilder.ui.components.StudioPrimaryButton
import com.cue.pocketappbuilder.ui.components.StudioSecondaryButton
import com.cue.pocketappbuilder.ui.components.StudioSectionHeader
import com.cue.pocketappbuilder.ui.components.StudioTextField
import com.cue.pocketappbuilder.ui.theme.CodeFontFamily
import com.cue.pocketappbuilder.ui.theme.StatusFailRed
import com.cue.pocketappbuilder.ui.theme.StatusPassGreen
import com.cue.pocketappbuilder.ui.theme.StatusWarnAmber
import com.cue.pocketappbuilder.ui.theme.StudioLogoCyan
import com.cue.pocketappbuilder.ui.theme.StudioObsidian
import com.cue.pocketappbuilder.ui.theme.StudioObsidianBorder

@Composable
fun BuildScreen(
    activeProjectId: String?,
    pabConfig: PabConfig?,
    manifestPermissions: List<String>,
    variant: String,
    javaLevel: String,
    buildRunning: Boolean,
    currentStep: String,
    liveLogs: List<String>,
    lastBuildResult: BuildResult?,
    issues: List<BuildIssue>,
    installedPackageLaunchable: String?,
    onSetVariant: (String) -> Unit,
    onBuildClick: (releasePassword: String?) -> Unit,
    onCancelClick: () -> Unit,
    onCleanClick: () -> Unit,
    onInstallClick: () -> Unit,
    onLaunchInstalledClick: () -> Unit,
    onExportClick: () -> Unit,
    onShareClick: () -> Unit,
    onIssueClick: (BuildIssue) -> Unit,
    onOpenDependencies: () -> Unit,
    onUpdateManifest: (newLabel: String, permissions: Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var askReleasePassword by remember { mutableStateOf(false) }
    var showManifestEditor by remember { mutableStateOf(false) }

    if (activeProjectId == null) {
        Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            StudioCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                    Text("No active project", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Open or create a project first to run on-device compilation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pabConfig?.appName ?: "Active Project",
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Java $javaLevel • ${pabConfig?.language?.uppercase() ?: "JAVA"} • Deps: ${pabConfig?.deps?.size ?: 0}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudioSecondaryButton(
                            onClick = { showManifestEditor = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("open_manifest_editor_button"),
                        ) {
                            Text("Manifest", style = MaterialTheme.typography.labelLarge)
                        }
                        StudioSecondaryButton(
                            onClick = onOpenDependencies,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("open_dependencies_button"),
                        ) {
                            Icon(Icons.Default.Extension, contentDescription = "Dependencies", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Deps", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("debug", "release").forEach { v ->
                        StudioFilterPill(
                            selected = variant == v,
                            onClick = { onSetVariant(v) },
                            label = v.replaceFirstChar { it.uppercase() },
                            modifier = Modifier.testTag("variant_chip_$v"),
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (buildRunning) {
                        StudioDangerButton(
                            onClick = onCancelClick,
                            modifier = Modifier.weight(1f).testTag("cancel_build_button"),
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop Build")
                            Spacer(Modifier.width(6.dp))
                            Text("Stop Build")
                        }
                    } else {
                        StudioPrimaryButton(
                            onClick = {
                                if (variant == "release" && !pabConfig?.releaseKeyAlias.isNullOrBlank()) {
                                    askReleasePassword = true
                                } else {
                                    onBuildClick(null)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("run_build_button"),
                        ) {
                            Icon(Icons.Default.Build, contentDescription = "Build APK", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Build APK")
                        }
                    }

                    StudioSecondaryButton(
                        onClick = onCleanClick,
                        enabled = !buildRunning,
                        modifier = Modifier.testTag("clean_build_button"),
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = "Clean", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clean")
                    }
                }

                if (buildRunning) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                    )
                    Text(
                        text = "Step: $currentStep",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (lastBuildResult != null) {
            item {
                val accent = if (lastBuildResult.ok) StatusPassGreen else StatusFailRed
                StudioCard(
                    containerColor = accent.copy(alpha = 0.08f),
                    borderColor = accent.copy(alpha = 0.35f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (lastBuildResult.ok) Icons.Default.CheckCircle else Icons.Default.Error,
                                contentDescription = null,
                                tint = accent,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (lastBuildResult.ok) "APK Ready" else "Build Failed",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (lastBuildResult.ok) {
                                        "${lastBuildResult.sizeBytes / 1024} KB • ${lastBuildResult.durationMs} ms"
                                    } else {
                                        "Completed in ${lastBuildResult.durationMs} ms"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        StudioBadge(
                            text = if (lastBuildResult.ok) "PASS" else "FAIL",
                            containerColor = accent.copy(alpha = 0.16f),
                            contentColor = accent,
                        )
                    }

                    if (lastBuildResult.ok) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            StudioPrimaryButton(
                                onClick = onInstallClick,
                                containerColor = StatusPassGreen,
                                contentColor = Color.White,
                                modifier = Modifier.weight(1f).testTag("install_apk_button"),
                            ) {
                                Icon(Icons.Default.InstallMobile, contentDescription = "Install APK", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Install")
                            }
                            StudioSecondaryButton(
                                onClick = onExportClick,
                                modifier = Modifier.testTag("export_apk_button"),
                            ) {
                                Icon(Icons.Default.Download, contentDescription = "Export APK", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Export")
                            }
                            StudioSecondaryButton(
                                onClick = onShareClick,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("share_apk_button"),
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share APK", modifier = Modifier.size(18.dp))
                            }
                        }

                        if (installedPackageLaunchable != null) {
                            StudioPrimaryButton(
                                onClick = onLaunchInstalledClick,
                                containerColor = StatusPassGreen,
                                contentColor = Color.White,
                                modifier = Modifier.fillMaxWidth().testTag("open_installed_app_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open installed app")
                                Spacer(Modifier.width(6.dp))
                                Text("Open Installed App")
                            }
                        }
                    }

                    // Step timings
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        lastBuildResult.steps.forEach { st ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(if (st.ok) StatusPassGreen else StatusFailRed),
                                        )
                                        Text(
                                            text = "${st.name}${if (st.cached) " (cached)" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    Text(
                                        text = "${st.durationMs} ms • ${st.detail}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (issues.isNotEmpty()) {
            item {
                StudioSectionHeader(
                    title = "Compiler Issues",
                    trailing = "Tap to jump",
                )
            }
            items(issues) { issue ->
                Surface(
                    color = StatusFailRed.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, StatusFailRed.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onIssueClick(issue) }
                        .testTag("build_issue_item"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "${issue.file}:${issue.line}:${issue.col}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusFailRed,
                        )
                        Text(issue.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        val logsToShow = if (liveLogs.isNotEmpty()) liveLogs else lastBuildResult?.logTail.orEmpty()
        if (logsToShow.isNotEmpty()) {
            item {
                StudioSectionHeader(
                    title = "Build Output Console",
                    trailing = "${logsToShow.size} lines",
                )
            }
            item {
                Surface(
                    color = StudioObsidian,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, StudioObsidianBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Default.Terminal,
                                contentDescription = null,
                                tint = StudioLogoCyan,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "pab-pipeline",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioLogoCyan,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        logsToShow.takeLast(80).forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = CodeFontFamily),
                                color = when {
                                    line.contains("ERROR", true) -> Color(0xFFFCA5A5)
                                    line.contains("WARN", true) -> Color(0xFFFCD34D)
                                    else -> Color(0xFFE2E8F0)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (askReleasePassword) {
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askReleasePassword = false },
            title = { Text("Unlock Release Keystore (${pabConfig?.releaseKeyAlias})") },
            text = {
                StudioTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = "Keystore Password",
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    askReleasePassword = false
                    onBuildClick(pass)
                }) { Text("Sign & Build") }
            },
            dismissButton = {
                TextButton(onClick = { askReleasePassword = false }) { Text("Cancel") }
            },
        )
    }

    if (showManifestEditor) {
        ManifestEditorDialog(
            currentLabel = pabConfig?.appName ?: "My App",
            currentPermissions = manifestPermissions.toSet(),
            onDismiss = { showManifestEditor = false },
            onSave = { label, perms ->
                showManifestEditor = false
                onUpdateManifest(label, perms)
            },
        )
    }
}

@Composable
private fun ManifestEditorDialog(
    currentLabel: String,
    currentPermissions: Set<String>,
    onDismiss: () -> Unit,
    onSave: (String, Set<String>) -> Unit,
) {
    var label by remember(currentLabel) { mutableStateOf(currentLabel) }
    var selected by remember(currentPermissions) { mutableStateOf(currentPermissions) }
    val availablePermissions = listOf(
        "android.permission.INTERNET" to "Internet Access",
        "android.permission.VIBRATE" to "Vibrate",
        "android.permission.CAMERA" to "Camera",
        "android.permission.ACCESS_FINE_LOCATION" to "Fine Location",
        "android.permission.POST_NOTIFICATIONS" to "Notifications (Android 13+)",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manifest Editor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = "App Label",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manifest_label_input"),
                )
                Text("Permissions", style = MaterialTheme.typography.labelLarge)
                availablePermissions.forEach { (perm, title) ->
                    val enabled = perm in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selected = if (enabled) selected - perm else selected + perm
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(title, style = MaterialTheme.typography.bodySmall)
                        StudioFilterPill(
                            selected = enabled,
                            onClick = { selected = if (enabled) selected - perm else selected + perm },
                            label = if (enabled) "On" else "Off",
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(label, selected) },
                modifier = Modifier.testTag("save_manifest_button"),
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
