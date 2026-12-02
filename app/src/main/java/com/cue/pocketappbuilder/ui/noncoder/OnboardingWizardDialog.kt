package com.cue.pocketappbuilder.ui.noncoder

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.core.settings.StudioMode
import com.cue.pocketappbuilder.core.settings.UiStyle
import com.cue.pocketappbuilder.ui.components.StudioFilterPill

@Composable
fun OnboardingWizardDialog(
    currentMode: StudioMode,
    currentUiStyle: UiStyle,
    onSelectMode: (StudioMode) -> Unit,
    onSelectUiStyle: (UiStyle) -> Unit,
    onFinishOnboarding: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var chosenMode by remember { mutableStateOf(currentMode) }
    var chosenStyle by remember { mutableStateOf(currentUiStyle) }

    AlertDialog(
        onDismissRequest = onFinishOnboarding,
        title = {
            Text(
                when (step) {
                    0 -> "Welcome to Pocket App Studio"
                    1 -> "Choose Your Experience Level"
                    else -> "Ready to Build on Phone"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (step) {
                    0 -> {
                        Text(
                            "Build, preview, sign, and install real Android apps 100% on your device — with visual recipes, an AI coding agent, or a full developer IDE.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text("Visual Style", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            UiStyle.entries.forEach { st ->
                                StudioFilterPill(
                                    selected = chosenStyle == st,
                                    onClick = {
                                        chosenStyle = st
                                        onSelectUiStyle(st)
                                    },
                                    label = st.label,
                                )
                            }
                        }
                    }
                    1 -> {
                        StudioMode.entries.forEach { mode ->
                            val selected = chosenMode == mode
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        chosenMode = mode
                                        onSelectMode(mode)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = selected,
                                        onClick = {
                                            chosenMode = mode
                                            onSelectMode(mode)
                                        },
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Column {
                                        Text(mode.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Text(
                            "You selected ${chosenMode.label} mode with ${chosenStyle.label}. " +
                                "You can switch between Starter, Agent, and Advanced modes anytime from the header pill or Settings.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (step < 2) step++ else onFinishOnboarding()
                },
                modifier = Modifier.testTag("onboarding_next_button"),
            ) {
                Text(if (step < 2) "Next" else "Start Building")
            }
        },
        dismissButton = {
            TextButton(onClick = onFinishOnboarding) {
                Text("Skip")
            }
        },
    )
}
