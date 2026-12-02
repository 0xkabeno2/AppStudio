package com.cue.pocketappbuilder.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.core.cloud.CloudTemplate
import com.cue.pocketappbuilder.ui.StudioViewModel

/** Sample apps that build on the user's GitHub Actions (they need desktop Gradle). */
@Composable
fun CloudTemplatesScreen(
    state: StudioViewModel.CloudBuildState,
    templates: List<CloudTemplate>,
    onSaveToken: (String) -> Unit,
    onBuild: (CloudTemplate) -> Unit,
    onInstall: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var token by remember { mutableStateOf("") }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("cloud_templates"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("Back") }
                Text("Sample apps (built on GitHub)", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                "These need desktop Gradle, so each one becomes a private repo on your GitHub and builds on Actions. " +
                    "All are Apache-2.0 samples, credited in Licenses.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!state.hasToken) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("GitHub token (scopes: repo, workflow)")
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = { onSaveToken(token); token = "" }, enabled = token.isNotBlank()) { Text("Save token") }
                    }
                }
            }
        }
        if (state.status.isNotBlank() || state.busy) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.repo?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                        Text(state.status)
                        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.runUrl?.let { url ->
                                TextButton(onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                }) { Text("Open run") }
                            }
                            if (state.apkPath != null) Button(onClick = onInstall) { Text("Install") }
                        }
                    }
                }
            }
        }
        items(templates, key = { it.id }) { t ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(t.title, style = MaterialTheme.typography.titleMedium)
                    Text(t.subtitle, style = MaterialTheme.typography.bodySmall)
                    Text("github.com/${t.upstream}${if (t.path.isBlank()) "" else "/${t.path}"} · ${t.license}", style = MaterialTheme.typography.labelSmall)
                    Button(
                        onClick = { onBuild(t) },
                        enabled = state.hasToken && !state.busy,
                        modifier = Modifier.padding(top = 4.dp).testTag("cloud_build_${t.id}"),
                    ) { Text("Build on GitHub") }
                }
            }
        }
    }
}
