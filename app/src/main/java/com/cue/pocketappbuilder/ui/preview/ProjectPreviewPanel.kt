package com.cue.pocketappbuilder.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Preview tab (requirement K5): the app inside a rounded phone frame with a floating control rail on the right.
 * Updates after every save, AI edit or visual edit. Not device-tested.
 */
@Composable
fun ProjectPreviewPanel(
    state: PreviewState,
    isMiuix: Boolean,
    onToggleStyle: () -> Unit,
    onDark: (Boolean) -> Unit,
    onRotate: () -> Unit,
    onReload: () -> Unit,
    onRun: () -> Unit,
    onInspect: (Boolean) -> Unit,
    onTapped: (TappedElement) -> Unit,
    onCrash: (String) -> Unit,
    onFixWithAi: () -> Unit,
    onApplyEdit: (TappedElement, String, String, String, String, Boolean) -> Unit,
    onShowCode: (TappedElement) -> Unit,
    onAskAi: (TappedElement, String) -> Unit,
    onDismissTapped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var backSignal by remember { mutableLongStateOf(0L) }
    Row(modifier.fillMaxSize().padding(12.dp).testTag("preview_panel"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            StatusLine(state)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val frame = Modifier
                    .aspectRatio(if (state.landscape) 19.5f / 9f else 9f / 19.5f, matchHeightConstraintsFirst = !state.landscape)
                    .clip(RoundedCornerShape(28.dp))
                    .border(6.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                Box(frame, contentAlignment = Alignment.Center) {
                    when {
                        state.unsupported != null -> Hint(state.unsupported, "Run on device", onRun)
                        state.crash != null -> CrashCard(state.crash, onFixWithAi, onReload)
                        state.error != null && state.apkPath == null -> CrashCard(state.error, onFixWithAi, onReload, title = "Preview can't update")
                        state.apkPath != null && state.pkg != null && File(state.apkPath).exists() ->
                            RemotePreviewSurface(
                                apkPath = state.apkPath, pkg = state.pkg, tick = state.tick, dark = state.dark,
                                inspect = state.inspect, onTapped = onTapped, onCrash = onCrash,
                                modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(22.dp)), backSignal = backSignal,
                            )
                        state.building -> CircularProgressIndicator()
                        else -> Hint("Your app appears here. Describe it in Chat, or edit any file.", null, null)
                    }
                }
            }
            if (state.error != null && state.apkPath != null) {
                Spacer(Modifier.height(8.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(state.error, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onFixWithAi) { Text("Fix with AI") }
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(shape = RoundedCornerShape(24.dp), tonalElevation = 3.dp, shadowElevation = 4.dp) {
            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RailButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back") { backSignal++ }
                RailButton(Icons.Outlined.Home, "Home") { onReload() }
                RailButton(Icons.Outlined.ScreenRotation, "Rotate", onClick = onRotate)
                RailButton(if (state.dark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, "Light or dark") { onDark(!state.dark) }
                RailButton(Icons.Outlined.Palette, if (isMiuix) "Switch to Material 3" else "Switch to MIUIX", onClick = onToggleStyle)
                RailButton(Icons.Outlined.Edit, "Tap to edit", selected = state.inspect) { onInspect(!state.inspect) }
                RailButton(Icons.Outlined.Refresh, "Reload", onClick = onReload)
                RailButton(Icons.Outlined.PlayArrow, "Run on device", onClick = onRun)
            }
        }
    }
    state.tapped?.let { InspectorSheet(it, onApplyEdit, onShowCode, onAskAi, onDismissTapped) }
}

@Composable
private fun StatusLine(state: PreviewState) {
    val text = when {
        state.building -> "Updating preview…"
        state.inspect -> "Tap any element to change it"
        state.lastMs != null -> "Up to date · rebuilt in ${"%.1f".format(state.lastMs / 1000f)} s"
        else -> "Live preview"
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RailButton(icon: ImageVector, label: String, selected: Boolean = false, onClick: () -> Unit) {
    if (selected) {
        FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(44.dp)) { Icon(icon, contentDescription = label) }
    } else {
        IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) { Icon(icon, contentDescription = label) }
    }
}

@Composable
private fun Hint(text: String, action: String?, onAction: (() -> Unit)?) {
    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun CrashCard(text: String, onFix: () -> Unit, onReload: () -> Unit, title: String = "The app stopped") {
    val plain = if ("\n" in text || "Exception" in text) PlainErrors.crashHeadline(text) else text
    Column(
        Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(plain, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
        Text("The Studio is fine. Your app's code needs a fix.", style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onFix, modifier = Modifier.testTag("preview_fix_ai")) {
            Icon(Icons.Outlined.AutoFixHigh, null); Spacer(Modifier.width(6.dp)); Text("Fix with AI")
        }
        TextButton(onClick = onReload) { Text("Reload") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InspectorSheet(
    t: TappedElement,
    onApply: (TappedElement, String, String, String, String, Boolean) -> Unit,
    onShowCode: (TappedElement) -> Unit,
    onAskAi: (TappedElement, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(t) { mutableStateOf(t.text.orEmpty()) }
    var color by remember(t) { mutableStateOf(t.color.orEmpty()) }
    var size by remember(t) { mutableStateOf(t.sizeSp?.let { "%.0f".format(it) }.orEmpty()) }
    var padding by remember(t) { mutableStateOf(t.paddingDp?.toString().orEmpty()) }
    var visible by remember(t) { mutableStateOf(true) }
    var ask by remember(t) { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text(t.id?.let { "${t.cls} · $it" } ?: t.cls, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            if (t.text != null) OutlinedTextField(text, { text = it }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth())
            if (t.kind == "view") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(color, { color = it }, label = { Text("Color #RRGGBB") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(size, { size = it }, label = { Text("Size (sp)") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(padding, { padding = it }, label = { Text("Padding (dp)") }, modifier = Modifier.weight(1f), singleLine = true)
                    Spacer(Modifier.width(12.dp)); Text("Visible"); Switch(visible, { visible = it })
                }
            } else {
                Text("For colors and sizes on this screen, ask the AI below.", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onApply(t, text, color, size, padding, visible) }, modifier = Modifier.testTag("inspector_apply")) { Text("Save change") }
                OutlinedButton(onClick = { onShowCode(t) }) { Icon(Icons.Outlined.Code, null); Spacer(Modifier.width(4.dp)); Text("Show me the code") }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(ask, { ask = it }, label = { Text("Or ask AI: \"make it bigger and blue\"") }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { if (ask.isNotBlank()) onAskAi(t, ask) }, enabled = ask.isNotBlank()) { Text("Ask AI") }
        }
    }
}
