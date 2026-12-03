package com.cue.pocketappbuilder.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.service.FreeTools

/** Mini lessons (requirement M4): each one explains a topic in plain words, then builds a small app that shows it. */
data class Lesson(val title: String, val body: String, val tryPrompt: String)

val Lessons = listOf(
    Lesson("Screens and layouts",
        "Every screen is an Activity (or a Composable). Its look lives in a layout: boxes stacked in rows and columns. " +
            "Change a layout and the screen changes, no logic needed.",
        "A single screen app with a title, a picture placeholder and two buttons side by side, explained with comments"),
    Lesson("Buttons and taps",
        "A button runs a small piece of code when tapped (a click listener or onClick). That code can change text, open a screen or save something.",
        "A counter app: one big number and + and - buttons, with comments explaining each click handler"),
    Lesson("Lists",
        "A list shows many items with one row design repeated (RecyclerView or LazyColumn). You give it the data, it draws only what fits on screen.",
        "A shopping list app that shows 20 items in a scrolling list, with comments"),
    Lesson("Saving data",
        "Apps forget everything when closed unless they save. Small settings go in SharedPreferences or DataStore; bigger data goes in a database.",
        "A notes app that saves notes so they are still there after closing the app, with comments"),
    Lesson("Permissions",
        "Some features (camera, location, notifications) need the user's OK. The app declares the permission and asks at the moment it needs it.",
        "An app with a button that asks for notification permission and then shows a notification, with comments"),
    Lesson("Calling an API",
        "Apps get live data from the internet with an HTTP request. The answer is usually JSON, which the app turns into text on screen.",
        "An app that loads a random quote from a free public API and shows it, with a refresh button and comments"),
)

/** Plain one-line meaning of a changed file, for the "what changed" card (requirement M1). */
fun explainFile(path: String): String = when {
    path.endsWith("AndroidManifest.xml") -> "the app's ID card: its name, screens and permissions"
    "/res/layout/" in path -> "a screen's layout: where things sit and how they look"
    path.endsWith("strings.xml") -> "the texts the app shows"
    path.endsWith("colors.xml") || path.endsWith("themes.xml") -> "the app's colors and theme"
    "/res/drawable" in path -> "a picture or shape"
    path.endsWith("Activity.kt") || path.endsWith("Activity.java") -> "a screen's code: what happens when you tap things"
    path.endsWith(".kt") || path.endsWith(".java") -> "app logic"
    path.endsWith(".html") -> "the page's content"
    path.endsWith(".css") -> "the page's look"
    path.endsWith(".js") -> "the page's behavior"
    path.endsWith("pab.json") || "gradle" in path -> "build settings and libraries"
    else -> "a project file"
}

@Composable
fun LearnScreen(onMenu: () -> Unit, onTry: (Lesson) -> Unit) {
    var open by remember { mutableStateOf<Lesson?>(null) }
    Column(Modifier.fillMaxSize().testTag("learn_screen")) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu, modifier = Modifier.testTag("open_drawer")) { Icon(Icons.Outlined.Menu, "Menu") }
            Text("Learn", style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Lessons) { l ->
                Card(Modifier.fillMaxWidth().clickable { open = if (open == l) null else l }, shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.School, null); Spacer(Modifier.padding(4.dp))
                            Text(l.title, fontWeight = FontWeight.SemiBold)
                        }
                        if (open == l) {
                            Spacer(Modifier.height(8.dp))
                            Text(l.body, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { onTry(l) }) { Text("Build an example") }
                        }
                    }
                }
            }
        }
    }
}

/** Free tools (requirement L): library search (Maven Central, GitHub) and a local PocketBase database. */
@Composable
fun ToolsScreen(
    pbAvailable: Boolean,
    pbStatus: String,
    results: List<FreeTools.Hit>,
    searching: Boolean,
    onBack: () -> Unit,
    onSearch: (github: Boolean, query: String) -> Unit,
    onAddLibrary: (String) -> Unit,
    onClone: (String) -> Unit,
    onStartPb: () -> Unit,
    onStopPb: () -> Unit,
    onOpenPb: () -> Unit,
) {
    var source by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        com.cue.pocketappbuilder.ui.components.StudioSubScreenHeader(title = "Free tools", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Local database (PocketBase)", fontWeight = FontWeight.SemiBold)
                        Text(if (pbAvailable) "Runs on this phone at 127.0.0.1:8090. Your apps can save data to it. $pbStatus" else "Not in this build (arm64 phones only).",
                            style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onStartPb, enabled = pbAvailable) { Text("Start") }
                            OutlinedButton(onClick = onStopPb, enabled = pbAvailable) { Text("Stop") }
                            TextButton(onClick = onOpenPb, enabled = pbAvailable) { Text("Open admin") }
                        }
                    }
                }
            }
            item {
                Text("Find libraries and code", fontWeight = FontWeight.SemiBold)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    listOf("Maven Central", "GitHub").forEachIndexed { i, l -> SegmentedButton(source == i, { source = i }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("e.g. coil, retrofit, chart") }, modifier = Modifier.weight(1f))
                    TextButton(onClick = { if (query.isNotBlank()) onSearch(source == 1, query.trim()) }, enabled = !searching) { Text(if (searching) "…" else "Search") }
                }
            }
            items(results) { h ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(h.subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (h.value.endsWith(".git")) TextButton(onClick = { onClone(h.value) }) { Text("Clone") }
                        else TextButton(onClick = { onAddLibrary(h.value) }) { Text("Add") }
                    }
                }
            }
        }
    }
}
