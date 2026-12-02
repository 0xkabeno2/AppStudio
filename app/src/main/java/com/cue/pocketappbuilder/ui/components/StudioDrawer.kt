package com.cue.pocketappbuilder.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.core.model.ProjectSummary

/** Kelivo-style side drawer: actions on top, projects (chats) in the middle, settings at the bottom. */
@Composable
fun StudioDrawer(
    projects: List<ProjectSummary>,
    activeProjectId: String?,
    onLive: () -> Unit,
    onNewChat: () -> Unit,
    onCloud: () -> Unit,
    onCloneGit: () -> Unit,
    onOpenProject: (String) -> Unit,
    onSettings: () -> Unit,
) {
    ModalDrawerSheet(modifier = Modifier.testTag("studio_drawer")) {
        Column(Modifier.fillMaxHeight().padding(horizontal = 12.dp, vertical = 16.dp)) {
            Text("Pocket App Studio", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(12.dp))
            NavigationDrawerItem(label = { Text("Build with AI (live)") }, selected = false, onClick = onLive)
            NavigationDrawerItem(label = { Text("New agent chat") }, selected = false, onClick = onNewChat)
            NavigationDrawerItem(label = { Text("Sample apps (GitHub)") }, selected = false, onClick = onCloud)
            NavigationDrawerItem(label = { Text("Clone from Git") }, selected = false, onClick = onCloneGit)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Projects", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                projects.forEach { p ->
                    NavigationDrawerItem(
                        label = { Text(p.name) },
                        selected = p.id == activeProjectId,
                        onClick = { onOpenProject(p.id) },
                    )
                }
            }
            Spacer(Modifier.padding(4.dp))
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            NavigationDrawerItem(label = { Text("Settings") }, selected = false, onClick = onSettings, modifier = Modifier.testTag("drawer_settings"))
        }
    }
}
