package com.cue.pocketappbuilder.ui.starter

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.service.PreviewActivity
import java.io.File

/** Loads the last good build's PocketPreviewEntry view; reloads when [tick] changes (hot reload after each change). */
@Composable
fun LivePreviewPane(apkPath: String?, packageName: String?, tick: Long) {
    val context = LocalContext.current
    if (apkPath == null || packageName.isNullOrBlank() || !File(apkPath).exists()) {
        Message("Describe an app below. Its preview appears here after the first build.")
        return
    }
    Box(Modifier.fillMaxSize()) {
        PreviewBody(apkPath, packageName, tick)
        TextButton(
            onClick = {
                context.startActivity(
                    Intent(context, PreviewActivity::class.java)
                        .putExtra(PreviewActivity.EXTRA_APK, apkPath)
                        .putExtra(PreviewActivity.EXTRA_PKG, packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
            modifier = Modifier.align(Alignment.BottomEnd),
        ) { Text("Full screen") }
    }
}

@Composable
private fun PreviewBody(apkPath: String, packageName: String, tick: Long) {
    var crash by remember(tick) { mutableStateOf<String?>(null) }
    crash?.let { Message("Preview stopped: ${com.cue.pocketappbuilder.ui.preview.PlainErrors.crashHeadline(it)}. Ask the AI to fix it."); return }
    com.cue.pocketappbuilder.ui.preview.RemotePreviewSurface(
        apkPath = apkPath, pkg = packageName, tick = tick, dark = false, inspect = false,
        onTapped = {}, onCrash = { crash = it },
    )
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    }
}
