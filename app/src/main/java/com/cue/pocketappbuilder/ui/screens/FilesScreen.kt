package com.cue.pocketappbuilder.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.core.model.FileNode
import com.cue.pocketappbuilder.ui.components.StudioCard
import com.cue.pocketappbuilder.ui.components.StudioSecondaryButton
import com.cue.pocketappbuilder.ui.components.StudioTextField
import com.cue.pocketappbuilder.ui.components.SyntaxCodeEditor
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

@Composable
fun FilesScreen(
    useSoraEditor: Boolean = false,
    activeProjectId: String?,
    fileTree: List<FileNode>,
    openFilePath: String?,
    openFileContent: String,
    openFileDirty: Boolean,
    issues: List<BuildIssue>,
    jumpToLine: Int?,
    onJumpHandled: () -> Unit,
    onOpenFile: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onSaveFile: () -> Unit,
    onCreateEntry: (path: String, isFolder: Boolean) -> Unit,
    onRenameEntry: (oldPath: String, newPath: String) -> Unit,
    onDeleteEntry: (path: String) -> Unit,
    recentlyChanged: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
) {
    var showTreePanel by remember { mutableStateOf(openFilePath == null) }
    var createDialogFolder by remember { mutableStateOf<Boolean?>(null) }
    var renameTarget by remember { mutableStateOf<FileNode?>(null) }
    var showLayoutPreview by remember { mutableStateOf(false) }

    if (activeProjectId == null) {
        Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            StudioCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                    Text("No active project", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Open or create a project on the Projects tab to inspect and edit files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(14.dp),
    ) {
        // Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StudioSecondaryButton(
                onClick = { showTreePanel = !showTreePanel },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.testTag("toggle_file_tree_button"),
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Toggle File Tree", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (showTreePanel) "Hide Tree" else "Files (${fileTree.size})")
            }

            if (openFilePath?.endsWith(".xml") == true && openFilePath.contains("/layout/")) {
                StudioSecondaryButton(
                    onClick = { showLayoutPreview = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("layout_preview_button"),
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = "Preview XML Layout", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Preview")
                }
            }

            Spacer(Modifier.weight(1f))

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row {
                    IconButton(
                        onClick = { createDialogFolder = false },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("create_file_button"),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "New File")
                    }
                    IconButton(
                        onClick = { createDialogFolder = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("create_folder_button"),
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder")
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (showTreePanel || openFilePath == null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (openFilePath == null) 1f else 0.42f),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(fileTree, key = { it.relativePath }) { node ->
                        val selected = node.relativePath == openFilePath
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                )
                                .clickable(enabled = !node.isDirectory) {
                                    onOpenFile(node.relativePath)
                                    showTreePanel = false
                                }
                                .padding(start = (10 + node.depth * 14).dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                                .testTag("tree_node_${node.relativePath}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (node.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                contentDescription = null,
                                tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (node.relativePath in recentlyChanged) "${node.name}  •  changed by AI" else node.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected || node.relativePath in recentlyChanged) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else if (node.relativePath in recentlyChanged) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { renameTarget = node },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename ${node.name}", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { onDeleteEntry(node.relativePath) },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${node.name}", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (openFilePath != null) {
            val fileIssues = remember(issues, openFilePath) {
                issues.filter { it.file == openFilePath || openFilePath.endsWith(it.file) }
            }
            if (useSoraEditor) {
                com.cue.pocketappbuilder.ui.components.SoraCodeEditor(
                    filePath = openFilePath,
                    content = openFileContent,
                    onContentChange = onContentChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (showTreePanel) 0.58f else 1f),
                )
            } else SyntaxCodeEditor(
                filePath = openFilePath,
                content = openFileContent,
                isDirty = openFileDirty,
                issues = fileIssues,
                jumpToLine = jumpToLine,
                onJumpHandled = onJumpHandled,
                onContentChange = onContentChange,
                onSave = onSaveFile,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (showTreePanel) 0.58f else 1f),
            )
        }
    }

    createDialogFolder?.let { isFolder ->
        var pathInput by remember { mutableStateOf(if (isFolder) "app/src/main/java/newdir" else "app/src/main/java/Helper.java") }
        AlertDialog(
            onDismissRequest = { createDialogFolder = null },
            title = { Text(if (isFolder) "New Folder" else "New File") },
            text = {
                StudioTextField(
                    value = pathInput,
                    onValueChange = { pathInput = it },
                    label = "Relative path",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_entry_path_input"),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = pathInput.trim()
                    createDialogFolder = null
                    if (clean.isNotEmpty()) onCreateEntry(clean, isFolder)
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { createDialogFolder = null }) { Text("Cancel") }
            },
        )
    }

    renameTarget?.let { target ->
        var newPath by remember { mutableStateOf(target.relativePath) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename ${target.name}") },
            text = {
                StudioTextField(
                    value = newPath,
                    onValueChange = { newPath = it },
                    label = "New relative path",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = newPath.trim()
                    renameTarget = null
                    if (clean.isNotEmpty() && clean != target.relativePath) {
                        onRenameEntry(target.relativePath, clean)
                    }
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    if (showLayoutPreview) {
        LayoutXmlPreviewDialog(
            xmlContent = openFileContent,
            onDismiss = { showLayoutPreview = false },
        )
    }
}

@Composable
private fun LayoutXmlPreviewDialog(
    xmlContent: String,
    onDismiss: () -> Unit,
) {
    val widgets = remember(xmlContent) { parseSimpleLayoutWidgets(xmlContent) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Layout XML Preview") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (widgets.isEmpty()) {
                    Text("No TextView/Button elements parsed.", style = MaterialTheme.typography.bodySmall)
                } else {
                    widgets.forEach { (tag, label) ->
                        when (tag) {
                            "Button", "MaterialButton" -> Button(onClick = {}) { Text(label) }
                            else -> Text(label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private fun parseSimpleLayoutWidgets(xml: String): List<Pair<String, String>> {
    return runCatching {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(xml))
        val list = mutableListOf<Pair<String, String>>()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val tag = parser.name.substringAfterLast('.')
                if (tag in setOf("TextView", "Button", "MaterialButton", "EditText")) {
                    val textAttr = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "text")
                        ?: parser.getAttributeValue(null, "android:text")
                        ?: tag
                    list += tag to textAttr
                }
            }
            ev = parser.next()
        }
        list
    }.getOrDefault(emptyList())
}
