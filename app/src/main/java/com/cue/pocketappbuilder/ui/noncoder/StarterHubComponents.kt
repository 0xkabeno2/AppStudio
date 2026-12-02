package com.cue.pocketappbuilder.ui.noncoder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.BuildResult
import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.core.noncoder.AppRecipe
import com.cue.pocketappbuilder.core.noncoder.AppRecipeCatalog
import com.cue.pocketappbuilder.core.noncoder.FeatureBlocksCatalog
import com.cue.pocketappbuilder.core.noncoder.PlainErrorExplainer
import com.cue.pocketappbuilder.core.noncoder.ScreenBlockType
import com.cue.pocketappbuilder.core.noncoder.VisualScreenBuilder
import com.cue.pocketappbuilder.core.settings.UiStyle
import com.cue.pocketappbuilder.ui.components.StudioBadge
import com.cue.pocketappbuilder.ui.components.StudioCard
import com.cue.pocketappbuilder.ui.components.StudioFilterPill
import com.cue.pocketappbuilder.ui.components.StudioPrimaryButton
import com.cue.pocketappbuilder.ui.components.StudioSecondaryButton
import com.cue.pocketappbuilder.ui.components.StudioSectionHeader
import com.cue.pocketappbuilder.ui.components.StudioTextField
import com.cue.pocketappbuilder.ui.theme.StatusFailRed
import com.cue.pocketappbuilder.ui.theme.StatusPassGreen

@Composable
fun VoicePromptMicButton(
    languageTag: String = "en-US",
    onTranscript: (String) -> Unit,
    onUnavailable: (String) -> Unit,
) {
    val context = LocalContext.current
    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        val matches = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        val spoken = matches?.firstOrNull()?.trim().orEmpty()
        if (spoken.isNotEmpty()) onTranscript(spoken)
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchVoiceIntent(context, languageTag, speechLauncher::launch, onUnavailable)
        } else {
            onUnavailable("Microphone permission denied — type your request instead.")
        }
    }

    IconButton(
        onClick = {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (granted) {
                launchVoiceIntent(context, languageTag, speechLauncher::launch, onUnavailable)
            } else {
                permLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        modifier = Modifier.testTag("voice_prompt_mic_button"),
    ) {
        Icon(Icons.Default.Mic, contentDescription = "Speak app idea")
    }
}

private fun launchVoiceIntent(
    context: android.content.Context,
    languageTag: String,
    launch: (Intent) -> Unit,
    onUnavailable: (String) -> Unit,
) {
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe the Android app you want to build")
    }
    if (intent.resolveActivity(context.packageManager) != null) {
        runCatching { launch(intent) }.onFailure {
            onUnavailable("Voice recognition unavailable on this device.")
        }
    } else {
        onUnavailable("No speech service installed on this device.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StarterHubView(
    activeProjectId: String?,
    pabConfig: PabConfig?,
    layoutXml: String,
    buildRunning: Boolean,
    buildStep: String,
    lastBuildResult: BuildResult?,
    buildIssues: List<BuildIssue>,
    lastAppCrashTrace: String?,
    onCreateFromRecipe: (AppRecipe, String, String, UiStyle) -> Unit,
    onBuildAndInstall: () -> Unit,
    onOpenScreenBuilder: () -> Unit,
    onApplyFeatureBlock: (String) -> Unit,
    onOpenSnapshots: () -> Unit,
    onOpenPublishChecklist: () -> Unit,
    onOpenQrShare: () -> Unit,
    onAuditPermissions: () -> Unit,
    onAskAiToFix: (String) -> Unit,
    onOpenConcept: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedRecipeForCreate by remember { mutableStateOf<AppRecipe?>(null) }
    var showFeatureBlocksDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            StudioCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Guided App Studio", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    if (activeProjectId == null) {
                        "Pick a ready-made App Recipe below to launch a real working Android app in one tap."
                    } else {
                        "Editing '${pabConfig?.appName ?: "App"}'. Visually arrange your screen, snap in features, or tap Build & Run."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (activeProjectId != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StudioPrimaryButton(
                            onClick = onBuildAndInstall,
                            enabled = !buildRunning,
                            modifier = Modifier.testTag("starter_build_run_button"),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Build and Install", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (buildRunning) "Building..." else "Build & Install")
                        }
                        StudioSecondaryButton(onClick = onOpenScreenBuilder) {
                            Icon(Icons.Default.DashboardCustomize, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Screen Builder")
                        }
                        StudioSecondaryButton(onClick = { showFeatureBlocksDialog = true }) {
                            Icon(Icons.Default.Extension, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Feature")
                        }
                    }

                    if (buildRunning) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Step: $buildStep", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StudioFilterPill(selected = false, onClick = onOpenSnapshots, label = "Undo History", leadingIcon = Icons.Default.History)
                        StudioFilterPill(selected = false, onClick = onAuditPermissions, label = "Permissions", leadingIcon = Icons.Default.Security)
                        StudioFilterPill(selected = false, onClick = onOpenPublishChecklist, label = "Publish Check", leadingIcon = Icons.Default.Checklist)
                        if (lastBuildResult?.ok == true) {
                            StudioFilterPill(selected = false, onClick = onOpenQrShare, label = "Share / QR", leadingIcon = Icons.Default.QrCode2)
                        }
                    }
                }
            }
        }

        if (!lastAppCrashTrace.isNullOrBlank()) {
            item {
                val explained = remember(lastAppCrashTrace) { PlainErrorExplainer.explainRuntimeCrash(lastAppCrashTrace) }
                StudioCard(
                    containerColor = StatusFailRed.copy(alpha = 0.08f),
                    borderColor = StatusFailRed.copy(alpha = 0.4f),
                ) {
                    Text("App Crash Captured: ${explained.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = StatusFailRed)
                    Text(explained.plainSummary, style = MaterialTheme.typography.bodySmall)
                    Text("Tip: ${explained.howToFix}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StudioPrimaryButton(onClick = { onAskAiToFix(explained.aiFixPrompt) }) {
                        Text("Fix Crash with AI")
                    }
                }
            }
        }

        if (buildIssues.isNotEmpty()) {
            item {
                val first = buildIssues.first()
                val explained = remember(first) { PlainErrorExplainer.explainCompilerMessage(first.file, first.line, first.message) }
                StudioCard(
                    containerColor = StatusFailRed.copy(alpha = 0.08f),
                    borderColor = StatusFailRed.copy(alpha = 0.4f),
                ) {
                    Text(explained.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = StatusFailRed)
                    Text(explained.plainSummary, style = MaterialTheme.typography.bodySmall)
                    Text("How to fix: ${explained.howToFix}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StudioPrimaryButton(onClick = { onAskAiToFix(explained.aiFixPrompt) }) {
                        Text("Fix with AI")
                    }
                }
            }
        }

        if (activeProjectId != null && layoutXml.isNotBlank()) {
            item {
                LivePreviewCard(
                    appName = pabConfig?.appName ?: "Preview",
                    layoutXml = layoutXml,
                    onEditVisual = onOpenScreenBuilder,
                )
            }
        }

        item {
            StudioSectionHeader(
                title = "Ready-Made App Recipes",
                trailing = "${AppRecipeCatalog.recipes.size} starters",
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(AppRecipeCatalog.recipes, key = { it.id }) { recipe ->
                    StudioCard(
                        onClick = { selectedRecipeForCreate = recipe },
                        modifier = Modifier.width(210.dp).testTag("recipe_card_${recipe.id}"),
                    ) {
                        StudioBadge(
                            text = recipe.category,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(recipe.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(recipe.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            StudioCard(onClick = { onOpenConcept("What is an APK and AAB?") }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("Tip: APK installs directly on your phone; AAB is for Google Play. Tap to learn more.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    selectedRecipeForCreate?.let { recipe ->
        RecipeCreateDialog(
            recipe = recipe,
            onDismiss = { selectedRecipeForCreate = null },
            onConfirm = { name, pkg, style ->
                selectedRecipeForCreate = null
                onCreateFromRecipe(recipe, name, pkg, style)
            },
        )
    }

    if (showFeatureBlocksDialog) {
        AlertDialog(
            onDismissRequest = { showFeatureBlocksDialog = false },
            title = { Text("Add Pre-Built Feature Block") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FeatureBlocksCatalog.blocks.forEach { block ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showFeatureBlocksDialog = false
                                    onApplyFeatureBlock(block.id)
                                },
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(block.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(block.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFeatureBlocksDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
fun LivePreviewCard(
    appName: String,
    layoutXml: String,
    onEditVisual: () -> Unit,
) {
    val blocks = remember(layoutXml) { VisualScreenBuilder.parseLayoutXml(layoutXml) }
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Live Screen Preview", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onEditVisual) { Text("Edit Blocks") }
        }
        Surface(
            color = Color(0xFFF8FAFC),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(appName, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                if (blocks.isEmpty()) {
                    Text("Custom XML layout (open XML Preview in Files)", style = MaterialTheme.typography.bodySmall, color = Color(0xFF334155))
                } else {
                    blocks.take(7).forEach { block ->
                        when (block.type) {
                            ScreenBlockType.TITLE -> Text(block.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                            ScreenBlockType.SUBTITLE -> Text(block.text, style = MaterialTheme.typography.bodySmall, color = Color(0xFF475569))
                            ScreenBlockType.CARD -> Box(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White).padding(10.dp),
                            ) {
                                Text(block.text, style = MaterialTheme.typography.bodySmall, color = Color(0xFF0F172A))
                            }
                            ScreenBlockType.BUTTON -> Box(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary).padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(block.text, style = MaterialTheme.typography.labelLarge, color = Color.White)
                            }
                            ScreenBlockType.INPUT -> Box(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White).padding(10.dp),
                            ) {
                                Text(block.text, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                            }
                            ScreenBlockType.COUNTER -> Box(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White).padding(12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(block.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                            }
                            ScreenBlockType.SPACER -> Spacer(Modifier.size(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeCreateDialog(
    recipe: AppRecipe,
    onDismiss: () -> Unit,
    onConfirm: (name: String, pkg: String, style: UiStyle) -> Unit,
) {
    var name by remember(recipe.id) { mutableStateOf(recipe.title) }
    var pkg by remember(recipe.id) { mutableStateOf("dev.pocket.${recipe.defaultPackageSuffix}") }
    var style by remember { mutableStateOf(UiStyle.MATERIAL_YOU) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create ${recipe.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(recipe.subtitle, style = MaterialTheme.typography.bodySmall)
                StudioTextField(value = name, onValueChange = { name = it }, label = "App Name", modifier = Modifier.fillMaxWidth())
                StudioTextField(value = pkg, onValueChange = { pkg = it }, label = "Package ID", modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UiStyle.entries.forEach { st ->
                        StudioFilterPill(selected = style == st, onClick = { style = st }, label = st.label)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(name, pkg, style) }) { Text("Create App") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
