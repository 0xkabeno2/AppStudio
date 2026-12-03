package com.cue.pocketappbuilder.ui.preview

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.io.File

/**
 * Website preview (requirement N): the site's index.html in a WebView that reloads on every save or AI edit,
 * phone/tablet/desktop widths, light/dark, and JavaScript console errors with "Fix with AI". Not device-tested.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebsitePreview(
    siteDir: File,
    tick: Long,
    dark: Boolean,
    onDark: (Boolean) -> Unit,
    onFixWithAi: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var width by remember { mutableStateOf(0) } // 0 phone, 1 tablet, 2 desktop
    val errors = remember(tick) { mutableStateListOf<String>() }
    val viewportPx = listOf(390, 820, 1280)[width]
    Column(modifier.fillMaxSize().padding(12.dp).testTag("website_preview")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Phone", "Tablet", "Desktop").forEachIndexed { i, l -> FilterChip(width == i, { width = i }, label = { Text(l) }) }
            FilterChip(dark, { onDark(!dark) }, label = { Text("Dark") })
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .border(4.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            val index = File(siteDir, "index.html")
            if (!index.isFile) {
                Text("No index.html yet. Describe your site in Chat.", Modifier.align(Alignment.Center).padding(24.dp))
            } else {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            webViewClient = WebViewClient()
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                                    if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                        errors += "${m.message()} (${m.sourceId().substringAfterLast('/')}:${m.lineNumber()})"
                                    }
                                    return true
                                }
                            }
                        }
                    },
                    update = { wv ->
                        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, dark)
                        }
                        wv.setInitialScale(0)
                        wv.tag = "$tick|$width|$dark"
                        wv.loadUrl(index.toURI().toString() + "?v=$tick&w=$viewportPx")
                        wv.evaluateJavascript(
                            "document.querySelector('meta[name=viewport]')?.setAttribute('content','width=$viewportPx')", null,
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (errors.isNotEmpty()) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${errors.size} script error(s): ${errors.first()}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    TextButton(onClick = { onFixWithAi(errors.joinToString("\n")) }) { Text("Fix with AI") }
                }
            }
        }
    }
}

@Suppress("unused")
private fun Modifier.fullHeight() = fillMaxHeight()
