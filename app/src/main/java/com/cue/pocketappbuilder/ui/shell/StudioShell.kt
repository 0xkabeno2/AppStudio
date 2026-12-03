package com.cue.pocketappbuilder.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Publish
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cue.pocketappbuilder.core.model.ProjectSummary
import com.cue.pocketappbuilder.core.model.ProjectTemplate
import com.cue.pocketappbuilder.ui.StudioTab
import com.cue.pocketappbuilder.ui.preview.ProjectTab
import java.text.DateFormat
import java.util.Date

// Pocket App Studio's own AI-workspace layout (requirement J). Own name, Material Symbols, no third-party branding.

/** Dashboard entries shown in the drawer's "< Dashboard" sub-menu and on the Dashboard screen. */
enum class DashItem(val section: String, val label: String, val icon: ImageVector) {
    KEYS("PROJECT", "AI keys", Icons.Outlined.Key),
    PROJECTS("PROJECT", "Projects", Icons.Outlined.Folder),
    USAGE("USAGE", "AI usage", Icons.Outlined.BarChart),
    LIMITS("USAGE", "Rate limits", Icons.Outlined.Speed),
    STORAGE("USAGE", "Storage & cache", Icons.Outlined.Storage),
    BUILD_LOGS("OBSERVE", "Build logs", Icons.Outlined.Terminal),
    CRASH_LOGS("OBSERVE", "Crash logs", Icons.Outlined.BugReport),
    TOOLCHAIN("", "Toolchain", Icons.Outlined.Build),
    CHANGELOG("", "Changelog", Icons.AutoMirrored.Outlined.OpenInNew),
}

@Composable
fun AppDrawer(
    current: StudioTab,
    dashboardMode: Boolean,
    toolchainReady: Boolean,
    githubConnected: Boolean,
    onNavigate: (StudioTab) -> Unit,
    onNewApp: () -> Unit,
    onDocs: () -> Unit,
    onTools: () -> Unit,
    onDash: (DashItem) -> Unit,
    onExitDashboard: () -> Unit,
    onBell: () -> Unit,
    onSearch: () -> Unit,
    onKeys: () -> Unit,
    onClose: () -> Unit,
) {
    ModalDrawerSheet(modifier = Modifier.testTag("studio_drawer")) {
        Column(Modifier.fillMaxHeight().padding(horizontal = 12.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pocket App Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(start = 12.dp))
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Menu, "Collapse") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (dashboardMode) {
                    NavigationDrawerItem(
                        label = { Text("Dashboard", fontWeight = FontWeight.SemiBold) },
                        icon = { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) },
                        selected = false, onClick = onExitDashboard,
                    )
                    var lastSection = "-"
                    DashItem.entries.forEach { item ->
                        if (item.section != lastSection) {
                            lastSection = item.section
                            if (item.section.isNotEmpty()) SectionLabel(item.section) else HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        }
                        NavigationDrawerItem(label = { Text(item.label) }, icon = { Icon(item.icon, null) }, selected = false, onClick = { onDash(item) })
                    }
                } else {
                    SectionLabel("EXPLORE")
                    DrawerItem("Playground", Icons.AutoMirrored.Outlined.Chat, current == StudioTab.START, "drawer_playground") { onNavigate(StudioTab.START) }
                    DrawerItem("History", Icons.Outlined.History, current == StudioTab.HISTORY, "drawer_history") { onNavigate(StudioTab.HISTORY) }
                    DrawerItem("Learn", Icons.Outlined.School, current == StudioTab.LEARN, "drawer_learn") { onNavigate(StudioTab.LEARN) }
                    SectionLabel("BUILD")
                    DrawerItem("New app", Icons.Outlined.AddCircleOutline, false, "drawer_new_app", onNewApp)
                    DrawerItem("My apps", Icons.Outlined.Apps, current == StudioTab.HOME, "nav_tab_projects") { onNavigate(StudioTab.HOME) }
                    DrawerItem("Gallery", Icons.Outlined.Widgets, current == StudioTab.GALLERY, "drawer_gallery") { onNavigate(StudioTab.GALLERY) }
                    SectionLabel("MANAGE")
                    DrawerItem("Dashboard", Icons.Outlined.Dashboard, current == StudioTab.DASHBOARD, "drawer_dashboard") { onNavigate(StudioTab.DASHBOARD) }
                    DrawerItem("Free tools", Icons.Outlined.Build, false, "drawer_tools", onTools)
                    DrawerItem("Documentation", Icons.AutoMirrored.Outlined.MenuBook, false, "drawer_docs", onDocs)
                }
            }
            Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (toolchainReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error))
                    Spacer(Modifier.width(8.dp))
                    Text(if (toolchainReady) "Toolchain ready 8/8" else "Toolchain needs setup", style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = onBell) { Icon(Icons.Outlined.Notifications, "Notifications") }
                IconButton(onClick = { onNavigate(StudioTab.SETTINGS) }, modifier = Modifier.testTag("nav_tab_settings")) { Icon(Icons.Outlined.Settings, "Settings") }
                IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, "Search") }
                IconButton(onClick = onKeys) { Icon(Icons.Outlined.Key, "AI keys") }
            }
            AssistChip(
                onClick = onKeys,
                label = { Text(if (githubConnected) "GitHub account" else "Local profile") },
                leadingIcon = { Icon(Icons.Outlined.Person, null) },
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp))
}

@Composable
private fun DrawerItem(label: String, icon: ImageVector, selected: Boolean, tag: String, onClick: () -> Unit) {
    NavigationDrawerItem(label = { Text(label) }, icon = { Icon(icon, null) }, selected = selected, onClick = onClick,
        modifier = Modifier.testTag(tag))
}

/** Small card under "New app": Android app or Website (requirement N). */
@Composable
fun NewAppChooser(onAndroid: () -> Unit, onWebsite: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(8.dp).width(260.dp)) {
                Text("What do you want to build?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(12.dp))
                ChooserRow(Icons.Outlined.Android, "Android app", "A real app you install on phones", "new_app_android", onAndroid)
                ChooserRow(Icons.Outlined.Language, "Website", "HTML, CSS and JavaScript", "new_app_website", onWebsite)
            }
        }
    }
}

@Composable
private fun ChooserRow(icon: ImageVector, title: String, sub: String, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(12.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null); Spacer(Modifier.width(12.dp))
        Column { Text(title, fontWeight = FontWeight.SemiBold); Text(sub, style = MaterialTheme.typography.bodySmall) }
    }
}

enum class Framework(val label: String, val template: ProjectTemplate) {
    VIEWS_JAVA("Views (Java)", ProjectTemplate.EMPTY_JAVA_XML),
    VIEWS_KOTLIN("Views (Kotlin)", ProjectTemplate.KOTLIN_EXPERIMENTAL),
    COMPOSE("Jetpack Compose", ProjectTemplate.COMPOSE_KOTLIN),
    WEBVIEW("WebView", ProjectTemplate.WEBVIEW_JAVA),
    GAME("Game (Canvas)", ProjectTemplate.CANVAS_GAME_JAVA),
}

/** Start screen ("Build your ideas"): composer with glow border, + menu, mode dropdown, mic, send, suggestions. */
@Composable
fun StartScreen(
    website: Boolean,
    planMode: Boolean,
    framework: Framework,
    miuix: Boolean,
    attachmentName: String?,
    busy: Boolean,
    onPlanMode: (Boolean) -> Unit,
    onSend: (String) -> Unit,
    onVoice: () -> Unit,
    onPlus: (String) -> Unit,
    onClearAttachment: () -> Unit,
    onMenu: () -> Unit,
    onGear: () -> Unit,
    onToggleWebsite: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var contextChip by remember(website) { mutableStateOf(true) }
    var plusOpen by remember { mutableStateOf(false) }
    var modeOpen by remember { mutableStateOf(false) }
    val suggestions = if (website) {
        listOf("Portfolio page with my photos", "Restaurant menu site", "Landing page for my shop", "Event invite page")
    } else {
        listOf("Counter app with big buttons", "To-do list that saves", "Tip calculator", "Quiz game with scores", "Notes app with dark mode")
    }
    Column(Modifier.fillMaxSize().imePadding().testTag("start_screen")) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu, modifier = Modifier.testTag("open_drawer")) { Icon(Icons.Outlined.Menu, "Menu") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onGear, modifier = Modifier.testTag("advanced_settings")) { Icon(Icons.Outlined.Tune, "Advanced settings") }
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            AssistChip(onClick = {}, label = { Text(if (website) "Live website preview" else "Kotlin 2.4.0 on device") })
            Spacer(Modifier.height(12.dp))
            Text("Build your ideas", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        }
        val glow = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary))
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).border(BorderStroke(1.5.dp, glow), RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (contextChip) {
                        InputChip(
                            selected = false, onClick = onToggleWebsite,
                            label = {
                                Text(if (website) "Build a website – HTML, CSS, JavaScript" else "Build an Android app – ${framework.label}${if (miuix) ", MIUIX" else ", Material 3"}",
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            leadingIcon = { Icon(if (website) Icons.Outlined.Language else Icons.Outlined.SmartToy, null) },
                            trailingIcon = { Icon(Icons.Outlined.Close, "Remove", Modifier.clickable { contextChip = false }) },
                        )
                    }
                    attachmentName?.let { InputChip(selected = false, onClick = onClearAttachment, label = { Text(it, maxLines = 1) },
                        trailingIcon = { Icon(Icons.Outlined.Close, "Remove") }) }
                }
                TextField(
                    value = text, onValueChange = { text = it },
                    placeholder = { Text(if (website) "Describe a website and let AI do the rest" else "Describe an app and let AI do the rest") },
                    modifier = Modifier.fillMaxWidth().testTag("start_prompt"),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedIndicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    maxLines = 6,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(onClick = { plusOpen = true }, modifier = Modifier.testTag("composer_plus")) { Icon(Icons.Outlined.Add, "Add") }
                        DropdownMenu(plusOpen, { plusOpen = false }) {
                            listOf(
                                Triple("github", "Import from GitHub", Icons.Outlined.Code),
                                Triple("zip", "Import ZIP", Icons.Outlined.FolderZip),
                                Triple("upload", "Upload files", Icons.Outlined.UploadFile),
                                Triple("camera", "Camera (photo or sketch)", Icons.Outlined.CameraAlt),
                                Triple("hand", "Build by hand", Icons.Outlined.Code),
                                Triple("templates", "Templates", Icons.Outlined.Widgets),
                            ).forEach { (id, label, icon) ->
                                DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { plusOpen = false; onPlus(id) })
                            }
                        }
                    }
                    Box {
                        TextButton(onClick = { modeOpen = true }) { Text(if (planMode) "Plan mode" else "Default mode") }
                        DropdownMenu(modeOpen, { modeOpen = false }) {
                            DropdownMenuItem(text = { Column { Text("Plan mode"); Text("Make a plan before changes", style = MaterialTheme.typography.bodySmall) } },
                                onClick = { modeOpen = false; onPlanMode(true) })
                            DropdownMenuItem(text = { Column { Text("Default mode"); Text("Change right away", style = MaterialTheme.typography.bodySmall) } },
                                onClick = { modeOpen = false; onPlanMode(false) })
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onVoice) { Icon(Icons.Outlined.Mic, "Speak") }
                    FilledIconButton(
                        onClick = { if (text.isNotBlank()) { onSend(text.trim()); text = "" } },
                        enabled = text.isNotBlank() && !busy,
                        modifier = Modifier.testTag("start_send"),
                    ) { Icon(Icons.AutoMirrored.Outlined.Send, "Send") }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            suggestions.forEach { s -> AssistChip(onClick = { text = s }, label = { Text(s) }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSettingsSheet(
    models: List<String>,
    model: String,
    framework: Framework,
    miuix: Boolean,
    instructions: String,
    usageLine: String,
    onModel: (String) -> Unit,
    onFramework: (Framework) -> Unit,
    onStyle: (Boolean) -> Unit,
    onInstructions: (String) -> Unit,
    onFetchModels: () -> Unit,
    onDismiss: () -> Unit,
    learnMode: Boolean = false,
    onLearnMode: (Boolean) -> Unit = {},
) {
    var modelOpen by remember { mutableStateOf(false) }
    var instr by remember { mutableStateOf(instructions) }
    ModalBottomSheet(onDismissRequest = { onInstructions(instr); onDismiss() }) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Advanced settings", style = MaterialTheme.typography.titleLarge)
            Text("Model", style = MaterialTheme.typography.labelLarge)
            Box {
                OutlinedButton(onClick = { modelOpen = true; if (models.isEmpty()) onFetchModels() }, modifier = Modifier.fillMaxWidth()) {
                    Text(model.ifBlank { "Pick a model" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(modelOpen, { modelOpen = false }) {
                    if (models.isEmpty()) DropdownMenuItem(text = { Text("Loading models… add an AI key in Settings first") }, onClick = { modelOpen = false })
                    models.take(60).forEach { m ->
                        DropdownMenuItem(
                            text = { Column { Text(m); Text(if (":free" in m || "free" in m) "Free" else "Uses your key's quota", style = MaterialTheme.typography.bodySmall) } },
                            onClick = { modelOpen = false; onModel(m) },
                        )
                    }
                }
            }
            Text("Framework", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Framework.entries.forEach { f -> FilterChip(framework == f, { onFramework(f) }, label = { Text(f.label) }) }
            }
            Text("Look of new apps", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!miuix, { onStyle(false) }, label = { Text("Material 3") })
                FilterChip(miuix, { onStyle(true) }, label = { Text("MIUIX") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Learn mode", style = MaterialTheme.typography.labelLarge)
                    Text("The AI explains each step in simple words", style = MaterialTheme.typography.bodySmall)
                }
                androidx.compose.material3.Switch(learnMode, onLearnMode)
            }
            OutlinedTextField(instr, { instr = it }, label = { Text("Custom instructions for the AI") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            Card { Text(usageLine, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall) }
            Button(onClick = { onInstructions(instr); onDismiss() }, modifier = Modifier.align(Alignment.End)) { Text("Done") }
        }
    }
}

private fun updated(p: ProjectSummary): String =
    "Updated " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(p.updatedAt))

/** Home = My apps only (Nabil 2026-12-03 10:43): small title, search, By you / Recents / Templates, app cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyAppsScreen(
    projects: List<ProjectSummary>,
    websites: Set<String>,
    toolchainReady: Boolean,
    onMenu: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNew: () -> Unit,
    onFixToolchain: () -> Unit,
    onUseTemplate: (ProjectTemplate) -> Unit,
    focusSearch: Boolean = false,
) {
    var filter by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<ProjectSummary?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu, modifier = Modifier.testTag("open_drawer")) { Icon(Icons.Outlined.Menu, "Menu") }
            Text("My apps", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onNew, modifier = Modifier.testTag("new_project_fab")) { Icon(Icons.Outlined.Add, "New app") }
        }
        if (!toolchainReady) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onFixToolchain),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text("The phone build tools aren't ready yet. Tap to set them up.", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedTextField(query, { query = it }, placeholder = { Text("Search apps") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            singleLine = true, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("apps_search"))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            listOf("By you", "Recents", "Templates").forEachIndexed { i, l ->
                SegmentedButton(filter == i, { filter = i }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
            }
        }
        if (filter == 2) {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(ProjectTemplate.entries.filter { query.isBlank() || it.title.contains(query, true) }) { t ->
                    AppCard(t.title, t.subtitle, "Template", false, onClick = { onUseTemplate(t) })
                }
            }
        } else {
            val shown = projects
                .filter { query.isBlank() || it.name.contains(query, true) || it.packageName.contains(query, true) }
                .let { l -> if (filter == 1) l.sortedByDescending { it.updatedAt }.take(10) else l.sortedByDescending { it.createdAt } }
            LazyColumn(Modifier.testTag("projects_list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (shown.isEmpty()) item {
                    Text("No apps yet. Tap + or open the menu and choose New app.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
                }
                items(shown, key = { it.id }) { p ->
                    AppCard(p.name, p.packageName, if (p.id in websites) "Website" else "Android", true, updated(p),
                        onClick = { onOpen(p.id) }, onDelete = { confirmDelete = p })
                }
                item { Text("${projects.size} total", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(8.dp)) }
            }
        }
    }
    confirmDelete?.let { p ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${p.name}?") },
            text = { Text("This removes the app's files from this phone.") },
            confirmButton = { TextButton(onClick = { onDelete(p.id); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AppCard(title: String, sub: String, chip: String, own: Boolean, meta: String? = null, onClick: () -> Unit, onDelete: (() -> Unit)? = null) {
    Card(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick), shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(if (chip == "Website") Icons.Outlined.Language else Icons.Outlined.Android, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(chip, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 11.sp)
                    }
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                meta?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (own && onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Delete") }
        }
    }
}

@Composable
fun HistoryScreen(projects: List<ProjectSummary>, chatIds: Set<String>, onMenu: () -> Unit, onOpen: (String) -> Unit) {
    var filter by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, "Menu") }
        }
        Text("History", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            listOf("All", "Apps", "Chats").forEachIndexed { i, l -> SegmentedButton(filter == i, { filter = i }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) } }
        }
        OutlinedTextField(query, { query = it }, placeholder = { Text("Search") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true,
            shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().padding(16.dp))
        val list = projects.sortedByDescending { it.updatedAt }
            .filter { query.isBlank() || it.name.contains(query, true) }
            .filter { when (filter) { 1 -> true; 2 -> it.id in chatIds; else -> true } }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { p ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(p.id) }, shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (p.id in chatIds) Icons.AutoMirrored.Outlined.Chat else Icons.Outlined.Android, null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Text("Created by you · ${updated(p)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Outlined.MoreHoriz, null)
                    }
                }
            }
        }
    }
}

data class GalleryItem(val id: String, val title: String, val description: String, val cloud: Boolean)

@Composable
fun GalleryScreen(items: List<GalleryItem>, onMenu: () -> Unit, onUse: (GalleryItem) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, "Menu") }
            Text("Gallery", style = MaterialTheme.typography.titleLarge)
        }
        LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { it.id }) { g ->
                Card(shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Box(Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))),
                            contentAlignment = Alignment.Center) {
                            Icon(if (g.cloud) Icons.Outlined.Publish else Icons.Outlined.Android, null, Modifier.size(36.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(g.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(g.description, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis, minLines = 3)
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { onUse(g) }, modifier = Modifier.fillMaxWidth()) { Text(if (g.cloud) "Build on GitHub" else "Use") }
                    }
                }
            }
        }
    }
}

@Composable
fun DashboardScreen(usageLine: String, storageLine: String, onMenu: () -> Unit, onItem: (DashItem) -> Unit, onImport: () -> Unit, onNew: () -> Unit, onDocs: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, "Menu") }
            Text("Dashboard", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onDocs) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "Docs") }
            IconButton(onClick = onNew) { Icon(Icons.Outlined.Add, "New app") }
            TextButton(onClick = onImport) { Text("Import projects") }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) { Text("AI usage", fontWeight = FontWeight.SemiBold); Text(usageLine, style = MaterialTheme.typography.bodySmall) } } }
            item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) { Text("Storage & cache", fontWeight = FontWeight.SemiBold); Text(storageLine, style = MaterialTheme.typography.bodySmall) } } }
            items(DashItem.entries) { d ->
                Card(Modifier.fillMaxWidth().clickable { onItem(d) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(d.icon, null); Spacer(Modifier.width(12.dp)); Text(d.label, Modifier.weight(1f))
                        if (d.section.isNotEmpty()) Text(d.section.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/** Project view: Chat | Preview | Code with a floating bottom pill, Run in the top bar, ⋯ for Remix/Sharing/Publish/Settings. */
@Composable
fun ProjectView(
    name: String,
    isWebsite: Boolean,
    tab: ProjectTab,
    running: Boolean,
    status: String,
    onTab: (ProjectTab) -> Unit,
    onBack: () -> Unit,
    onRun: () -> Unit,
    onMore: () -> Unit,
    content: @Composable (ProjectTab) -> Unit,
) {
    Column(Modifier.fillMaxSize().testTag("project_view")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AnimatedVisibility(status.isNotBlank()) { Text(status, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Button(onClick = onRun, enabled = !running, contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.testTag("project_run")) {
                Icon(if (isWebsite) Icons.Outlined.Visibility else Icons.Outlined.PlayArrow, null)
                Spacer(Modifier.width(4.dp)); Text(if (isWebsite) "Open" else "Run")
            }
            Spacer(Modifier.width(8.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content(tab) }
        Surface(
            Modifier.align(Alignment.CenterHorizontally).padding(10.dp),
            shape = RoundedCornerShape(28.dp), tonalElevation = 4.dp, shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                ProjectTab.entries.forEach { t ->
                    val sel = t == tab
                    Surface(
                        onClick = { onTab(t) }, shape = RoundedCornerShape(22.dp),
                        color = if (sel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.testTag("project_tab_${t.name.lowercase()}"),
                    ) { Text(t.label, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal) }
                }
                IconButton(onClick = onMore, modifier = Modifier.testTag("project_more")) { Icon(Icons.Outlined.MoreHoriz, "More") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectMoreSheet(onRemix: () -> Unit, onSharing: () -> Unit, onPublish: () -> Unit, onSettings: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(Modifier.fillMaxWidth().padding(16.dp).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple("Remix", Icons.Outlined.ContentCopy, onRemix),
                Triple("Sharing", Icons.Outlined.Share, onSharing),
                Triple("Publish", Icons.Outlined.Publish, onPublish),
                Triple("Settings", Icons.Outlined.Settings, onSettings),
            ).forEach { (label, icon, action) ->
                Card(Modifier.weight(1f).clickable { action() }.testTag("more_${label.lowercase()}"), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icon, null); Spacer(Modifier.height(6.dp)); Text(label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

/** Simple list sheet for Sharing / Publish / Settings choices. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceSheet(title: String, choices: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
            choices.forEach { (label, action) ->
                Text(label, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { action() }.padding(14.dp))
            }
        }
    }
}

@Composable
fun FolderIcon() = Icon(Icons.Outlined.Folder, null)


/** "What changed" card after each AI change (requirement M1): short, plain, tap to learn more. */
@Composable
fun WhatChangedCard(files: Set<String>, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    var expanded by remember(files) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable { expanded = !expanded }.testTag("what_changed"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("The AI changed ${files.size} file(s). Tap to learn what they do.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Dismiss") }
            }
            if (expanded) files.take(8).forEach { f ->
                Text("• ${f.substringAfterLast('/')}: ${explainFile(f)}", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(f) }.padding(vertical = 3.dp))
            }
        }
    }
}
