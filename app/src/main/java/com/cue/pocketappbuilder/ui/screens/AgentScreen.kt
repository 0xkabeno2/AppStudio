package com.cue.pocketappbuilder.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.ai.ProviderPresets
import com.cue.pocketappbuilder.ai.TokenUsage
import com.cue.pocketappbuilder.core.settings.StudioSettings
import com.cue.pocketappbuilder.core.storage.AgentMessageEntity
import com.cue.pocketappbuilder.ui.components.StudioBadge
import com.cue.pocketappbuilder.ui.components.StudioCard
import com.cue.pocketappbuilder.ui.components.StudioDangerButton
import com.cue.pocketappbuilder.ui.components.StudioPrimaryButton
import com.cue.pocketappbuilder.ui.components.StudioSecondaryButton
import com.cue.pocketappbuilder.ui.components.StudioTextField
import com.cue.pocketappbuilder.ui.theme.CodeFontFamily
import com.cue.pocketappbuilder.ui.theme.StatusFailRed
import com.cue.pocketappbuilder.ui.theme.StatusPassGreen
import com.cue.pocketappbuilder.ui.theme.StatusWarnAmber
import com.cue.pocketappbuilder.ui.theme.StudioLogoCyan
import com.cue.pocketappbuilder.ui.theme.StudioObsidian
import com.cue.pocketappbuilder.ui.theme.StudioObsidianBorder

@Composable
fun AgentScreen(
    activeProjectId: String?,
    settings: StudioSettings,
    messages: List<AgentMessageEntity>,
    agentRunning: Boolean,
    agentStatus: String,
    streamingText: String,
    tokenUsage: TokenUsage,
    pendingInstallApkPath: String?,
    onSendPrompt: (String) -> Unit,
    onStopAgent: () -> Unit,
    onApproveDiff: (AgentMessageEntity) -> Unit,
    onRejectDiff: (AgentMessageEntity) -> Unit,
    onInstallApk: (String) -> Unit,
    onReplyAskUser: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var promptInput by remember { mutableStateOf("") }

    if (activeProjectId == null) {
        Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            StudioCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.SmartToy, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                    Text("No active project", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Open or create a project before starting the AI coding agent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    val preset = ProviderPresets.byId(settings.activeProviderId)
    val modelName = settings.selectedModelByProvider[preset.id].orEmpty()

    Column(modifier = modifier.fillMaxSize().padding(14.dp)) {
        // Header strip
        StudioCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StudioBadge(
                            text = preset.displayName.uppercase(),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = modelName.ifBlank { "No model selected" },
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    Text(
                        text = "Tokens: ${tokenUsage.totalTokens} • Cap: ${settings.agentStepCap} • Auto-apply: ${if (settings.autoApplyDiffs) "ON" else "OFF"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (modelName.isBlank()) {
                    StudioSecondaryButton(
                        onClick = onOpenSettings,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) { Text("Setup") }
                } else {
                    IconButton(
                        onClick = onClearHistory,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clear_agent_history_button"),
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear agent history")
                    }
                }
            }
        }

        if (agentRunning || agentStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = agentStatus,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (messages.isEmpty() && streamingText.isEmpty()) {
                item {
                    StudioCard(contentPadding = PaddingValues(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.SmartToy, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            Column {
                                Text("On-Device Coding Agent", style = MaterialTheme.typography.titleMedium)
                                Text("BYOK OpenAI-compatible loop", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(
                            "Ask the agent to add layouts, implement Kotlin/Java logic, add Maven artifacts, or fix compiler diagnostics. All file edits display a Diff Card unless Auto-apply is enabled.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                when {
                    msg.pendingDiffPath != null -> {
                        DiffProposalCard(
                            msg = msg,
                            onApprove = { onApproveDiff(msg) },
                            onReject = { onRejectDiff(msg) },
                        )
                    }
                    msg.role == "tool" -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "TOOL • ${msg.toolName ?: "result"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = msg.content.take(450),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = CodeFontFamily),
                                )
                            }
                        }
                    }
                    else -> {
                        val isUser = msg.role == "user"
                        StudioCard(
                            containerColor = if (isUser) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            borderColor = if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else null,
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StudioBadge(
                                    text = if (isUser) "YOU" else "</> AGENT",
                                    containerColor = if (isUser) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        StudioObsidian
                                    },
                                    contentColor = if (isUser) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        StudioLogoCyan
                                    },
                                )
                            }
                            if (msg.content.isNotBlank()) {
                                Text(msg.content, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            if (streamingText.isNotBlank()) {
                item {
                    StudioCard(contentPadding = PaddingValues(14.dp)) {
                        StudioBadge(
                            text = "STREAMING",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(streamingText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (pendingInstallApkPath != null) {
                item {
                    StudioCard(
                        containerColor = StatusPassGreen.copy(alpha = 0.10f),
                        borderColor = StatusPassGreen.copy(alpha = 0.4f),
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("APK Ready to Install", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("User tap required to launch installer", style = MaterialTheme.typography.bodySmall)
                            }
                            StudioPrimaryButton(
                                onClick = { onInstallApk(pendingInstallApkPath) },
                                containerColor = StatusPassGreen,
                                contentColor = Color.White,
                                modifier = Modifier.testTag("agent_tap_to_install_button"),
                            ) {
                                Icon(Icons.Default.InstallMobile, contentDescription = "Install APK", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Install")
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Kelivo-style tool chips above the composer
        if (!agentRunning) {
            androidx.compose.foundation.lazy.LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("agent_tool_chips"),
            ) {
                val chips = listOf(
                    "Build" to "Build the project and fix any errors.",
                    "Fix errors" to "Fix the errors from the last build.",
                    "Add screen" to "Add a new screen and link it from the main screen.",
                    "Explain" to "Explain how this project is structured.",
                )
                items(chips.size) { i ->
                    val (label, prompt) = chips[i]
                    androidx.compose.material3.AssistChip(
                        onClick = { onSendPrompt(prompt) },
                        label = { Text(label) },
                        shape = RoundedCornerShape(20.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StudioTextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                label = "",
                placeholder = "Ask agent to edit, build, or fix...",
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.weight(1f).testTag("agent_prompt_input"),
            )
            if (agentRunning) {
                StudioDangerButton(
                    onClick = onStopAgent,
                    modifier = Modifier.testTag("agent_stop_button"),
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "Stop Agent")
                }
                if (agentStatus.startsWith("Waiting for user")) {
                    StudioPrimaryButton(
                        onClick = {
                            val reply = promptInput.trim()
                            if (reply.isNotEmpty()) {
                                promptInput = ""
                                onReplyAskUser(reply)
                            }
                        },
                    ) { Text("Reply") }
                }
            } else {
                StudioPrimaryButton(
                    onClick = {
                        val p = promptInput.trim()
                        if (p.isNotEmpty()) {
                            promptInput = ""
                            onSendPrompt(p)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    modifier = Modifier.testTag("agent_send_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt")
                }
            }
        }
    }
}

@Composable
private fun DiffProposalCard(
    msg: AgentMessageEntity,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val status = msg.diffStatus ?: "PENDING"
    val statusColor = when (status) {
        "APPLIED" -> StatusPassGreen
        "REJECTED" -> StatusFailRed
        else -> StatusWarnAmber
    }
    StudioCard(
        borderColor = statusColor.copy(alpha = 0.45f),
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier.testTag("diff_card_${msg.pendingDiffPath}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = msg.pendingDiffPath ?: "",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            StudioBadge(
                text = status,
                containerColor = statusColor.copy(alpha = 0.16f),
                contentColor = statusColor,
            )
        }

        val previewSnippet = remember(msg.pendingDiffAfter) {
            msg.pendingDiffAfter.orEmpty().lines().take(14).joinToString("\n")
        }
        Surface(
            color = StudioObsidian,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, StudioObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = previewSnippet,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = CodeFontFamily),
                color = Color(0xFFE2E8F0),
                modifier = Modifier.padding(10.dp),
            )
        }

        if (status == "PENDING") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioPrimaryButton(
                    onClick = onApprove,
                    containerColor = StatusPassGreen,
                    contentColor = Color.White,
                    modifier = Modifier.weight(1f).testTag("apply_diff_button"),
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Apply diff", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Apply")
                }
                StudioSecondaryButton(
                    onClick = onReject,
                    modifier = Modifier.weight(1f).testTag("reject_diff_button"),
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Reject diff", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reject")
                }
            }
        }
    }
}
