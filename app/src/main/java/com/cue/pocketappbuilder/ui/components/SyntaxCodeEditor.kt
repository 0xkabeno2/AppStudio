package com.cue.pocketappbuilder.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.IssueSeverity
import com.cue.pocketappbuilder.ui.theme.CodeFontFamily
import com.cue.pocketappbuilder.ui.theme.StatusFailRed
import com.cue.pocketappbuilder.ui.theme.StatusPassGreen
import com.cue.pocketappbuilder.ui.theme.StatusWarnAmber
import com.cue.pocketappbuilder.ui.theme.SyntaxCommentDark
import com.cue.pocketappbuilder.ui.theme.SyntaxCommentLight
import com.cue.pocketappbuilder.ui.theme.SyntaxKeywordDark
import com.cue.pocketappbuilder.ui.theme.SyntaxKeywordLight
import com.cue.pocketappbuilder.ui.theme.SyntaxNumberDark
import com.cue.pocketappbuilder.ui.theme.SyntaxNumberLight
import com.cue.pocketappbuilder.ui.theme.SyntaxStringDark
import com.cue.pocketappbuilder.ui.theme.SyntaxStringLight
import com.cue.pocketappbuilder.ui.theme.SyntaxTypeDark
import com.cue.pocketappbuilder.ui.theme.SyntaxTypeLight
import kotlinx.coroutines.launch

@Composable
fun SyntaxCodeEditor(
    filePath: String,
    content: String,
    isDirty: Boolean,
    issues: List<BuildIssue>,
    jumpToLine: Int?,
    onJumpHandled: () -> Unit,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    symbolSuggestions: List<String> = emptyList(),
    onRequestAutocompletePrefix: (String) -> Unit = {},
    onInsertImport: (String) -> Unit = {},
    onExplainError: ((BuildIssue) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.4f
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    var showFindReplace by remember { mutableStateOf(false) }
    var showGoToLine by remember { mutableStateOf(false) }
    var wrapLines by remember { mutableStateOf(false) }
    var showImportAssist by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var goToLineInput by remember { mutableStateOf("") }
    var symbolPrefix by remember { mutableStateOf("") }

    val lines = remember(content) { content.split('\n') }
    val issueByLine = remember(issues) { issues.associateBy { it.line } }
    val ext = remember(filePath) { filePath.substringAfterLast('.', "").lowercase() }

    LaunchedEffect(jumpToLine, filePath) {
        if (jumpToLine != null && jumpToLine > 0) {
            val targetPx = ((jumpToLine - 1) * 44).coerceAtLeast(0)
            vScroll.animateScrollTo(targetPx)
            onJumpHandled()
        }
    }

    val transformation = remember(ext, isDark) {
        CodeSyntaxTransformation(
            extension = ext,
            keywordColor = if (isDark) SyntaxKeywordDark else SyntaxKeywordLight,
            stringColor = if (isDark) SyntaxStringDark else SyntaxStringLight,
            commentColor = if (isDark) SyntaxCommentDark else SyntaxCommentLight,
            typeColor = if (isDark) SyntaxTypeDark else SyntaxTypeLight,
            numberColor = if (isDark) SyntaxNumberDark else SyntaxNumberLight,
        )
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Editor header bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val badgeLabel = ext.uppercase().ifBlank { "TXT" }
                        val badgeColor = when (ext) {
                            "kt" -> Color(0xFF7C3AED)
                            "java" -> Color(0xFFD97706)
                            "xml" -> Color(0xFF0284C7)
                            else -> MaterialTheme.colorScheme.secondary
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeColor.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = filePath.substringAfterLast('/'),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isDirty) StatusWarnAmber else StatusPassGreen),
                                )
                                Text(
                                    text = if (isDirty) "Unsaved • ${lines.size}L" else "Saved • ${lines.size}L",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isDirty) StatusWarnAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showFindReplace = !showFindReplace },
                            modifier = Modifier.size(36.dp).testTag("editor_find_replace_toggle"),
                        ) {
                            Icon(
                                Icons.Default.FindReplace,
                                contentDescription = "Find and Replace",
                                tint = if (showFindReplace) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { showGoToLine = !showGoToLine },
                            modifier = Modifier.size(36.dp).testTag("editor_goto_line_toggle"),
                        ) {
                            Icon(
                                Icons.Default.FormatListNumbered,
                                contentDescription = "Go to Line",
                                tint = if (showGoToLine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { wrapLines = !wrapLines },
                            modifier = Modifier.size(36.dp).testTag("editor_wrap_toggle"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.WrapText,
                                contentDescription = "Toggle Word Wrap",
                                tint = if (wrapLines) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (ext == "kt" || ext == "java") {
                            IconButton(
                                onClick = { showImportAssist = !showImportAssist },
                                modifier = Modifier.size(36.dp).testTag("editor_symbol_assist_toggle"),
                            ) {
                                Icon(
                                    Icons.Default.AutoFixHigh,
                                    contentDescription = "Quick Import Symbols",
                                    tint = if (showImportAssist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        Button(
                            onClick = onSave,
                            enabled = isDirty,
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                            modifier = Modifier.testTag("save_file_button"),
                        ) {
                            Icon(
                                imageVector = if (isDirty) Icons.Default.Save else Icons.Default.Check,
                                contentDescription = "Save file",
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isDirty) "Save" else "Saved", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (showFindReplace) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StudioTextField(
                                value = findQuery,
                                onValueChange = { findQuery = it },
                                label = "Find",
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("editor_find_input"),
                            )
                            StudioTextField(
                                value = replaceQuery,
                                onValueChange = { replaceQuery = it },
                                label = "Replace",
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("editor_replace_input"),
                            )
                        }
                        val matchCount = remember(content, findQuery) {
                            if (findQuery.isEmpty()) 0 else content.windowed(findQuery.length).count { it.equals(findQuery, ignoreCase = false) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "$matchCount match(es)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    enabled = findQuery.isNotEmpty() && matchCount > 0,
                                    onClick = {
                                        val idx = content.indexOf(findQuery)
                                        if (idx >= 0) {
                                            val lineIdx = content.substring(0, idx).count { it == '\n' }
                                            scope.launch { vScroll.animateScrollTo((lineIdx * 44).coerceAtLeast(0)) }
                                        }
                                    },
                                ) { Text("Jump") }
                                TextButton(
                                    enabled = findQuery.isNotEmpty() && matchCount > 0,
                                    onClick = { onContentChange(content.replaceFirst(findQuery, replaceQuery)) },
                                ) { Text("Replace 1") }
                                TextButton(
                                    enabled = findQuery.isNotEmpty() && matchCount > 0,
                                    onClick = { onContentChange(content.replace(findQuery, replaceQuery)) },
                                ) { Text("All") }
                            }
                        }
                    }
                }

                if (showGoToLine) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StudioTextField(
                            value = goToLineInput,
                            onValueChange = { s -> goToLineInput = s.filter { it.isDigit() } },
                            label = "Line number (1..${lines.size})",
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("editor_goto_line_input"),
                        )
                        Button(
                            onClick = {
                                val target = (goToLineInput.toIntOrNull() ?: 1).coerceIn(1, lines.size.coerceAtLeast(1))
                                scope.launch { vScroll.animateScrollTo(((target - 1) * 44).coerceAtLeast(0)) }
                                showGoToLine = false
                            },
                        ) { Text("Go") }
                    }
                }

                if (showImportAssist && (ext == "kt" || ext == "java")) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            StudioTextField(
                                value = symbolPrefix,
                                onValueChange = { q ->
                                    symbolPrefix = q
                                    onRequestAutocompletePrefix(q)
                                },
                                label = "Class symbol prefix (e.g. RecyclerView, Intent)",
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (symbolSuggestions.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(symbolSuggestions.take(12)) { fqcn ->
                                    StudioFilterPill(
                                        selected = false,
                                        onClick = { onInsertImport(fqcn) },
                                        label = "+ ${fqcn.substringAfterLast('.')} (${fqcn.substringBeforeLast('.', "")})",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (issues.isNotEmpty()) {
            Surface(
                color = StatusFailRed.copy(alpha = 0.10f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StatusFailRed.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.ErrorOutline,
                        contentDescription = "Build issue",
                        tint = StatusFailRed,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    val first = issues.first()
                    Text(
                        text = "Line ${first.line}: ${first.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusFailRed,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (onExplainError != null) {
                        TextButton(onClick = { onExplainError(first) }) {
                            Text("Explain", color = StatusFailRed)
                        }
                    }
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = filePath,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (wrapLines) "UTF-8 • Wrap" else "UTF-8",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(vScroll)
                        .padding(vertical = 10.dp),
                ) {
                    // Gutter with line numbers & error markers
                    Column(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f))
                            .padding(horizontal = 9.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        for (idx in lines.indices) {
                            val lineNo = idx + 1
                            val issue = issueByLine[lineNo]
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (issue != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(
                                                if (issue.severity == IssueSeverity.ERROR) StatusFailRed else StatusWarnAmber,
                                                CircleShape,
                                            ),
                                    )
                                }
                                Text(
                                    text = lineNo.toString(),
                                    style = TextStyle(
                                        fontFamily = CodeFontFamily,
                                        fontSize = 12.sp,
                                        lineHeight = 20.sp,
                                        color = if (issue != null) StatusFailRed else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                        fontWeight = if (issue != null) FontWeight.Bold else FontWeight.Normal,
                                    ),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(10.dp))

                    val editorModifier = Modifier
                        .weight(1f)
                        .then(if (wrapLines) Modifier else Modifier.horizontalScroll(hScroll))
                        .padding(end = 16.dp)
                        .testTag("code_editor_input")

                    BasicTextField(
                        value = content,
                        onValueChange = onContentChange,
                        textStyle = TextStyle(
                            fontFamily = CodeFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        visualTransformation = transformation,
                        modifier = editorModifier,
                    )
                }
            }
        }
    }
}

private class CodeSyntaxTransformation(
    private val extension: String,
    private val keywordColor: Color,
    private val stringColor: Color,
    private val commentColor: Color,
    private val typeColor: Color,
    private val numberColor: Color,
) : VisualTransformation {

    private val javaKeywords = Regex(
        "\\b(package|import|public|private|protected|class|interface|extends|implements|return|void|int|float|double|boolean|long|final|static|new|if|else|for|while|switch|case|break|try|catch|throw|super|this|true|false|null|override|fun|val|var|object|when|data|sealed|suspend|companion|lateinit|by|in|is|as)\\b",
    )
    private val xmlTags = Regex("</?[A-Za-z0-9_.:-]+|/?\\s*>")
    private val xmlAttrs = Regex("\\b[a-z]+:[A-Za-z0-9_]+")
    private val stringsRegex = Regex("\"([^\"\\\\]|\\\\.)*\"")
    private val lineCommentRegex = Regex("//.*$", RegexOption.MULTILINE)
    private val blockCommentRegex = Regex("/\\*[\\s\\S]*?\\*/")
    private val numbersRegex = Regex("\\b\\d+(\\.\\d+)?[fFL]?\\b")
    private val annotationsRegex = Regex("@[A-Za-z_][A-Za-z0-9_]*")

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val highlighted = buildAnnotatedString {
            append(raw)
            if (extension == "xml" || extension == "html") {
                xmlTags.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                }
                xmlAttrs.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = typeColor), m.range.first, m.range.last + 1)
                }
                stringsRegex.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = stringColor), m.range.first, m.range.last + 1)
                }
            } else {
                javaKeywords.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                }
                annotationsRegex.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = typeColor), m.range.first, m.range.last + 1)
                }
                numbersRegex.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = numberColor), m.range.first, m.range.last + 1)
                }
                stringsRegex.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = stringColor), m.range.first, m.range.last + 1)
                }
                blockCommentRegex.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = commentColor), m.range.first, m.range.last + 1)
                }
                lineCommentRegex.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = commentColor), m.range.first, m.range.last + 1)
                }
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}
