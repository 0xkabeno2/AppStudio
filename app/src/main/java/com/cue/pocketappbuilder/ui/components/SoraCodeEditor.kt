package com.cue.pocketappbuilder.ui.components

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.cue.pocketappbuilder.ui.theme.LocalIsDarkTheme
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.langs.java.JavaLanguage
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import io.github.rosemoe.sora.widget.schemes.SchemeDarcula

/** Opt-in sora-editor (LGPL-2.1) code editor; the built-in SyntaxCodeEditor stays the default. */
@Composable
fun SoraCodeEditor(
    filePath: String,
    content: String,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalIsDarkTheme.current
    val onChange by rememberUpdatedState(onContentChange)
    key(filePath, dark) {
        AndroidView(
            modifier = modifier.testTag("sora_editor"),
            factory = { ctx ->
                CodeEditor(ctx).apply {
                    typefaceText = Typeface.MONOSPACE
                    isLineNumberEnabled = true
                    colorScheme = if (dark) SchemeDarcula() else EditorColorScheme()
                    if (filePath.endsWith(".java")) setEditorLanguage(JavaLanguage())
                    setText(content)
                    subscribeEvent(ContentChangeEvent::class.java) { _, _ -> onChange(text.toString()) }
                }
            },
            update = { editor -> if (editor.text.toString() != content) editor.setText(content) },
        )
    }
}
