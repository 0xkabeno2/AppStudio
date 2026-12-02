package com.cue.pocketappbuilder.ui.starter

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** One streamed line in the live log: the AI's reasoning, a plan step, a code chunk, or a build stage. */
data class LiveEvent(val kind: Kind, val text: String) {
    enum class Kind { REASONING, PLAN, CODE, BUILD, ERROR }
}

/** Everything the live Starter page shows. A ViewModel fills it from AgentEngine streaming + OnDeviceBackend logs. */
data class LiveStarterState(
    val events: List<LiveEvent> = emptyList(),
    val working: Boolean = false,
    val stageLabel: String = "",
    val progress: Float? = null,
    val apkReady: Boolean = false,
    val styleIsMiuix: Boolean = false,
)

/**
 * Live Starter workspace (requirement E). Split screen like iOS/Mac vibe builders:
 * top = streaming reasoning, plan and code; bottom = live preview of the app being built; composer at the bottom.
 * [preview] is supplied by the host (LivePreviewHost) so this screen stays pure UI.
 */
@Composable
fun LiveStarterScreen(
    state: LiveStarterState,
    onSend: (String) -> Unit,
    onVoice: () -> Unit,
    onInstall: () -> Unit,
    onStyleChange: (miuix: Boolean) -> Unit,
    preview: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(state.events.size) {
        if (state.events.isNotEmpty()) listState.animateScrollToItem(state.events.lastIndex)
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        // Top half: live stream
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column {
                if (state.working) {
                    val p = state.progress
                    if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (state.events.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "Describe your app. You'll watch it being planned, written and built here.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().testTag("live_stream"),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                    ) {
                        items(state.events) { e -> LiveEventRow(e) }
                    }
                }
            }
        }

        // Bottom half: live preview
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 2.dp,
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (state.working) state.stageLabel.ifBlank { "Building…" } else "Live preview",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = !state.styleIsMiuix,
                            onClick = { onStyleChange(false) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("Material You") }
                        SegmentedButton(
                            selected = state.styleIsMiuix,
                            onClick = { onStyleChange(true) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text("MIUIX") }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().testTag("live_preview")) { preview() }
                AnimatedVisibility(state.apkReady) {
                    Button(
                        onClick = onInstall,
                        modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("live_install"),
                    ) {
                        Icon(Icons.Filled.InstallMobile, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Install on this phone")
                    }
                }
            }
        }

        // Composer
        Surface(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(6.dp)) {
                IconButton(onClick = onVoice) { Icon(Icons.Filled.Mic, contentDescription = "Speak") }
                TextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f).testTag("live_input"),
                    placeholder = { Text(if (state.events.isEmpty()) "A notes app with dark mode…" else "Change something…") },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    maxLines = 4,
                )
                FilledIconButton(
                    onClick = { if (input.isNotBlank()) { onSend(input.trim()); input = "" } },
                    enabled = input.isNotBlank() && !state.working,
                    modifier = Modifier.testTag("live_send"),
                ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Send") }
            }
        }
    }
}

@Composable
private fun LiveEventRow(e: LiveEvent) {
    val cs = MaterialTheme.colorScheme
    when (e.kind) {
        LiveEvent.Kind.CODE -> Text(
            e.text,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth()
                .background(cs.surfaceContainerHighest, RoundedCornerShape(10.dp))
                .padding(10.dp),
        )
        LiveEvent.Kind.REASONING -> Text(e.text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        LiveEvent.Kind.PLAN -> Text("• " + e.text, style = MaterialTheme.typography.bodyMedium)
        LiveEvent.Kind.BUILD -> Text(e.text, style = MaterialTheme.typography.labelMedium, color = cs.primary)
        LiveEvent.Kind.ERROR -> Text(e.text, style = MaterialTheme.typography.bodySmall, color = cs.error)
    }
}
