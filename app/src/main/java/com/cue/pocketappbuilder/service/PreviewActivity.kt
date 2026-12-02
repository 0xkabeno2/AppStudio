package com.cue.pocketappbuilder.service

import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import java.io.File

/** Full-screen live preview in its own process (android:process=":preview") so a crash in generated code can't take down the IDE. */
class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val apk = intent.getStringExtra(EXTRA_APK)
        val pkg = intent.getStringExtra(EXTRA_PKG)
        val loaded = if (apk != null && pkg != null) {
            LivePreviewHost(this, slot = "preview_dex_proc").load(File(apk), pkg)
        } else {
            LivePreviewHost.Loaded(null, "No build to preview")
        }
        setContentView(
            loaded.view ?: TextView(this).apply {
                text = "Preview unavailable: ${loaded.error}"
                setPadding(48, 96, 48, 48)
            },
        )
    }

    companion object {
        const val EXTRA_APK = "apk"
        const val EXTRA_PKG = "pkg"
    }
}
