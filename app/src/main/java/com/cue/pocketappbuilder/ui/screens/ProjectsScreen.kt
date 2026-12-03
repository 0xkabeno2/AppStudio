package com.cue.pocketappbuilder.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.R
import com.cue.pocketappbuilder.core.model.ProjectLanguage
import com.cue.pocketappbuilder.core.model.ProjectSummary
import com.cue.pocketappbuilder.core.model.ProjectTemplate
import com.cue.pocketappbuilder.core.settings.UiStyle
import com.cue.pocketappbuilder.ui.components.StudioBadge
import com.cue.pocketappbuilder.ui.components.StudioCard
import com.cue.pocketappbuilder.ui.components.StudioFilterPill
import com.cue.pocketappbuilder.ui.components.StudioPrimaryButton
import com.cue.pocketappbuilder.ui.components.StudioSecondaryButton
import com.cue.pocketappbuilder.ui.components.StudioSectionHeader
import com.cue.pocketappbuilder.ui.components.StudioTextField
import com.cue.pocketappbuilder.ui.theme.CodeFontFamily
import com.cue.pocketappbuilder.ui.theme.LocalUiStyle
import com.cue.pocketappbuilder.ui.theme.StatusPassGreen
import com.cue.pocketappbuilder.ui.theme.StatusWarnAmber
import com.cue.pocketappbuilder.ui.theme.StudioLogoCyan
import com.cue.pocketappbuilder.ui.theme.StudioObsidian
import com.cue.pocketappbuilder.ui.theme.StudioObsidianBorder
import com.cue.pocketappbuilder.ui.theme.StudioObsidianElevated

@Composable
fun ProjectsScreen(
    projects: List<ProjectSummary>,
    activeProjectId: String?,
    onCreateProject: (name: String, pkg: String, template: ProjectTemplate, uiStyle: UiStyle) -> Unit,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onExportZip: () -> Unit,
    onImportZipClick: () -> Unit,
    onGenerateIcon: (bgHex: String, ringHex: String, glyph: String) -> Unit,
    onOpenToolchain: () -> Unit,
    sdkInstalled: Boolean,
    selfCheckReady: Boolean,
    modifier: Modifier = Modifier,
    onOpenLiveStarter: () -> Unit = {},
    onOpenCloudTemplates: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
) {
    var showNewDialog by remember { mutableStateOf(false) }
    var showIconDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<ProjectSummary?>(null) }
    val uiStyle = LocalUiStyle.current

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.testTag("projects_list").fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.IconButton(onClick = onOpenDrawer, modifier = Modifier.testTag("open_drawer")) {
                        androidx.compose.material3.Icon(Icons.Filled.Menu, contentDescription = "Menu")
                    }
                    androidx.compose.material3.Button(
                        onClick = onOpenLiveStarter,
                        modifier = Modifier.weight(1f).testTag("open_live_starter"),
                    ) { androidx.compose.material3.Text("Build with AI (live)") }
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenCloudTemplates,
                    modifier = Modifier.fillMaxWidth().testTag("open_cloud_templates"),
                ) { androidx.compose.material3.Text("Sample apps (built on GitHub)") }
            }
            item {
                // Hero brand card matching the </> obsidian + cyan logo
                Surface(
                    shape = RoundedCornerShape(if (uiStyle == UiStyle.MIUIX) 20.dp else 28.dp),
                    border = BorderStroke(1.dp, StudioObsidianBorder),
                    color = StudioObsidian,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(StudioObsidian, StudioObsidianElevated),
                                ),
                            )
                            .padding(20.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, StudioLogoCyan.copy(alpha = 0.35f)),
                                    color = StudioObsidian,
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.app_logo_code_1795118357636),
                                        contentDescription = "Pocket App Studio logo",
                                        modifier = Modifier.size(54.dp),
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Pocket App Studio",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = Color(0xFFF8FAFC),
                                    )
                                    Text(
                                        text = "On-device Kotlin, Compose & Java APK builder",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF94A3B8),
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val statusColor = if (selfCheckReady) StatusPassGreen else StatusWarnAmber
                                Surface(
                                    color = Color(0xFF1E293B),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable(onClick = onOpenToolchain)
                                        .testTag("toolchain_status_pill"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(statusColor),
                                        )
                                        Text(
                                            text = when {
                                                selfCheckReady -> "Toolchain Ready (8/8)"
                                                sdkInstalled -> "SDK Ready • Run 8-Stage Check"
                                                else -> "Setup Toolchain & SDK →"
                                            },
                                            color = Color(0xFFF1F5F9),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StudioSecondaryButton(
                        onClick = onImportZipClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_zip_button"),
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = "Import ZIP", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import ZIP", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (activeProjectId != null) {
                        StudioSecondaryButton(
                            onClick = onExportZip,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_zip_button"),
                        ) {
                            Icon(Icons.Default.Archive, contentDescription = "Export ZIP", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export ZIP", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            IconButton(
                                onClick = { showIconDialog = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("icon_generator_button"),
                            ) {
                                Icon(Icons.Default.Palette, contentDescription = "App Icon Generator")
                            }
                        }
                    }
                }
            }

            if (projects.isEmpty()) {
                item {
                    StudioCard(
                        contentPadding = PaddingValues(28.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.Code,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                            Text("No projects yet", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Start with Compose, Kotlin 2.4.0 Activity, Java XML app, WebView host, or Canvas arcade game — built 100% on device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            StudioPrimaryButton(
                                onClick = { showNewDialog = true },
                                modifier = Modifier.testTag("empty_create_project_button"),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create First App")
                            }
                        }
                    }
                }
            } else {
                item {
                    StudioSectionHeader(
                        title = "Workspace Projects",
                        trailing = "${projects.size} total",
                    )
                }

                items(projects, key = { it.id }) { proj ->
                    val isActive = proj.id == activeProjectId
                    val langTag = when (proj.template) {
                        ProjectTemplate.COMPOSE_KOTLIN -> "COMPOSE"
                        ProjectTemplate.KOTLIN_EXPERIMENTAL -> "KT"
                        ProjectTemplate.WEBVIEW_JAVA -> "WEB"
                        ProjectTemplate.CANVAS_GAME_JAVA -> "GAME"
                        ProjectTemplate.EMPTY_JAVA_XML -> "JAVA"
                    }
                    val badgeColor = when (proj.template.language) {
                        ProjectLanguage.KOTLIN_EXPERIMENTAL -> Color(0xFF7C3AED)
                        ProjectLanguage.JAVA -> MaterialTheme.colorScheme.primary
                    }

                    StudioCard(
                        containerColor = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        borderColor = if (isActive) MaterialTheme.colorScheme.primary else null,
                        onClick = { onOpenProject(proj.id) },
                        modifier = Modifier.testTag("project_card_${proj.name}"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(badgeColor.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = langTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeColor,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = proj.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isActive) {
                                        StudioBadge(
                                            text = "ACTIVE",
                                            containerColor = StatusPassGreen.copy(alpha = 0.16f),
                                            contentColor = StatusPassGreen,
                                        )
                                    }
                                }
                                Text(
                                    text = proj.packageName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = CodeFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = proj.template.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { onOpenProject(proj.id) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_project_${proj.name}"),
                            ) {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = "Open project",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            IconButton(
                                onClick = { deleteCandidate = proj },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("delete_project_${proj.name}"),
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Delete project",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }

        ExtendedFloatingActionButton(
            onClick = { showNewDialog = true },
            shape = if (uiStyle == UiStyle.MIUIX) RoundedCornerShape(18.dp) else RoundedCornerShape(999.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            icon = { Icon(Icons.Default.Add, contentDescription = "New Project") },
            text = { Text("New Project", style = MaterialTheme.typography.labelLarge) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("new_project_fab"),
        )
    }

    if (showNewDialog) {
        NewProjectDialog(
            initialUiStyle = uiStyle,
            onDismiss = { showNewDialog = false },
            onConfirm = { name, pkg, template, chosenStyle ->
                showNewDialog = false
                onCreateProject(name, pkg, template, chosenStyle)
            },
        )
    }

    if (showIconDialog) {
        IconGeneratorDialog(
            onDismiss = { showIconDialog = false },
            onApply = { bg, ring, glyph ->
                showIconDialog = false
                onGenerateIcon(bg, ring, glyph)
            },
        )
    }

    deleteCandidate?.let { victim ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete '${victim.name}'?") },
            text = { Text("This deletes the project directory and chat history from this device.") },
            confirmButton = {
                Button(onClick = {
                    deleteCandidate = null
                    onDeleteProject(victim.id)
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
internal fun NewProjectDialog(
    initialUiStyle: UiStyle,
    onDismiss: () -> Unit,
    onConfirm: (String, String, ProjectTemplate, UiStyle) -> Unit,
    initialTemplate: ProjectTemplate? = null,
) {
    var name by remember { mutableStateOf(initialTemplate?.title ?: "Counter App") }
    var pkg by remember { mutableStateOf("com.example.counter") }
    var selectedTemplate by remember { mutableStateOf(initialTemplate ?: ProjectTemplate.EMPTY_JAVA_XML) }
    var selectedStyle by remember { mutableStateOf(initialUiStyle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Build by hand") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StudioTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "App Name",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_project_name_input"),
                )
                StudioTextField(
                    value = pkg,
                    onValueChange = { pkg = it },
                    label = "Package Name",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_project_package_input"),
                )
                Text("Generated App UI Style", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UiStyle.entries.forEach { st ->
                        StudioFilterPill(
                            selected = selectedStyle == st,
                            onClick = { selectedStyle = st },
                            label = st.label,
                        )
                    }
                }
                Text("Template", style = MaterialTheme.typography.labelLarge)
                ProjectTemplate.entries.forEach { tpl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedTemplate = tpl }
                            .padding(vertical = 4.dp)
                            .testTag("template_option_${tpl.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedTemplate == tpl,
                            onClick = { selectedTemplate = tpl },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tpl.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(tpl.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, pkg, selectedTemplate, selectedStyle) },
                modifier = Modifier.testTag("confirm_create_project_button"),
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun IconGeneratorDialog(
    onDismiss: () -> Unit,
    onApply: (String, String, String) -> Unit,
) {
    var bg by remember { mutableStateOf("#0B1120") }
    var ring by remember { mutableStateOf("#38BDF8") }
    var glyph by remember { mutableStateOf("code") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Project Icon Generator") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Palette", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("#0B1120" to "Obsidian", "#0F766E" to "Teal", "#1D4ED8" to "Cobalt").forEach { (hex, label) ->
                        StudioFilterPill(selected = bg == hex, onClick = { bg = hex }, label = label)
                    }
                }
                Text("Emblem Glyph", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("code" to "</>", "star" to "Star", "bolt" to "Bolt").forEach { (id, label) ->
                        StudioFilterPill(selected = glyph == id, onClick = { glyph = id }, label = label)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(bg, ring, glyph) }) { Text("Generate XML") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
