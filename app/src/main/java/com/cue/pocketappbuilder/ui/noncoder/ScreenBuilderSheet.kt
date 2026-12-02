package com.cue.pocketappbuilder.ui.noncoder

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.core.noncoder.ScreenBlock
import com.cue.pocketappbuilder.core.noncoder.ScreenBlockType
import com.cue.pocketappbuilder.core.noncoder.VisualScreenBuilder
import com.cue.pocketappbuilder.core.settings.UiStyle
import com.cue.pocketappbuilder.ui.components.StudioCard
import com.cue.pocketappbuilder.ui.components.StudioPrimaryButton
import com.cue.pocketappbuilder.ui.components.StudioSecondaryButton
import com.cue.pocketappbuilder.ui.components.StudioSubScreenHeader
import com.cue.pocketappbuilder.ui.components.StudioTextField

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenBuilderSheet(
    appName: String,
    initialXml: String,
    uiStyle: UiStyle,
    onSaveXml: (String) -> Unit,
    onSketchToAi: (Uri) -> Unit,
    onBack: () -> Unit,
) {
    var blocks by remember(initialXml) {
        val parsed = VisualScreenBuilder.parseLayoutXml(initialXml)
        mutableStateOf(if (parsed.isNotEmpty()) parsed else VisualScreenBuilder.defaultBlocks(appName))
    }

    val sketchPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onSketchToAi(uri)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioSubScreenHeader(
            title = "Visual Screen Builder",
            subtitle = "Blocks -> activity_main.xml",
            onBack = onBack,
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                StudioCard {
                    Text("Add Screen Blocks", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ScreenBlockType.entries.forEach { t ->
                            StudioSecondaryButton(
                                onClick = {
                                    blocks = blocks + ScreenBlock(type = t, text = t.label)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text("+ ${t.label}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    StudioSecondaryButton(
                        onClick = {
                            sketchPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth().testTag("sketch_to_ui_button"),
                    ) {
                        Icon(Icons.Default.ImageSearch, contentDescription = "Pick sketch photo", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import Sketch Photo (AI -> UI)")
                    }
                }
            }

            itemsIndexed(blocks, key = { _, b -> b.id }) { index, block ->
                StudioCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(block.type.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        IconButton(
                            enabled = index > 0,
                            onClick = {
                                if (index > 0) {
                                    val mutable = blocks.toMutableList()
                                    val item = mutable.removeAt(index)
                                    mutable.add(index - 1, item)
                                    blocks = mutable
                                }
                            },
                        ) { Icon(Icons.Default.ArrowUpward, contentDescription = "Move up") }
                        IconButton(
                            enabled = index < blocks.lastIndex,
                            onClick = {
                                if (index < blocks.lastIndex) {
                                    val mutable = blocks.toMutableList()
                                    val item = mutable.removeAt(index)
                                    mutable.add(index + 1, item)
                                    blocks = mutable
                                }
                            },
                        ) { Icon(Icons.Default.ArrowDownward, contentDescription = "Move down") }
                        IconButton(
                            onClick = { blocks = blocks.filterNot { it.id == block.id } },
                        ) { Icon(Icons.Default.DeleteOutline, contentDescription = "Remove block") }
                    }

                    if (block.type != ScreenBlockType.SPACER) {
                        StudioTextField(
                            value = block.text,
                            onValueChange = { updated ->
                                blocks = blocks.map { if (it.id == block.id) it.copy(text = updated) else it }
                            },
                            label = "Text / Hint",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StudioSecondaryButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                Text("Cancel")
            }
            StudioPrimaryButton(
                onClick = {
                    val xml = VisualScreenBuilder.generateLayoutXml(blocks, uiStyle.id)
                    onSaveXml(xml)
                    onBack()
                },
                modifier = Modifier.weight(1f).testTag("save_visual_screen_button"),
            ) {
                Text("Save Layout XML")
            }
        }
    }
}
