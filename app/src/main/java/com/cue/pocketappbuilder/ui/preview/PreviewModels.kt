package com.cue.pocketappbuilder.ui.preview

import android.os.Bundle
import com.cue.pocketappbuilder.service.RemotePreviewService as R

enum class ProjectTab(val label: String) { CHAT("Chat"), PREVIEW("Preview"), CODE("Code") }

data class PreviewState(
    val apkPath: String? = null,
    val pkg: String? = null,
    val tick: Long = 0,
    val building: Boolean = false,
    val lastMs: Long? = null,
    val error: String? = null,
    val rawError: String? = null,
    val crash: String? = null,
    val unsupported: String? = null,
    val dark: Boolean = false,
    val landscape: Boolean = false,
    val inspect: Boolean = false,
    val tapped: TappedElement? = null,
)

/** What the inspector found under the finger in the preview. */
data class TappedElement(
    val kind: String,
    val id: String?,
    val cls: String,
    val text: String?,
    val color: String?,
    val sizeSp: Float?,
    val paddingDp: Int?,
) {
    companion object {
        fun from(b: Bundle) = TappedElement(
            kind = b.getString(R.KEY_T_KIND) ?: "view",
            id = b.getString(R.KEY_T_ID),
            cls = b.getString(R.KEY_T_CLASS) ?: "View",
            text = b.getString(R.KEY_T_TEXT),
            color = b.getString(R.KEY_T_COLOR),
            sizeSp = if (b.containsKey(R.KEY_T_SIZE)) b.getFloat(R.KEY_T_SIZE) else null,
            paddingDp = if (b.containsKey(R.KEY_T_PADDING)) b.getInt(R.KEY_T_PADDING) else null,
        )
    }
}

/** Turns compiler and runtime errors into one plain sentence for non-coders (the raw text stays for "Fix with AI"). */
object PlainErrors {
    fun explain(raw: String): String {
        val r = raw.lowercase()
        return when {
            "unresolved reference" in r || "cannot find symbol" in r || "cannot be resolved" in r ->
                "The code uses a name that doesn't exist (a typo or a missing import)."
            "expecting" in r || "syntax error" in r || "unexpected" in r ->
                "There's a typing mistake in the code (a missing bracket, comma or quote)."
            "type mismatch" in r || "incompatible types" in r ->
                "A value of the wrong kind is used (for example text where a number is needed)."
            "nullpointer" in r || "null cannot be cast" in r ->
                "The app tried to use something that wasn't there yet."
            "resource" in r && ("not found" in r || "aapt" in r) ->
                "A picture, color, text or layout file is missing or misspelled."
            "classnotfound" in r || "noclassdeffound" in r ->
                "A library the app needs isn't included."
            "outofmemory" in r -> "The phone ran out of memory while building. Close other apps and try again."
            else -> "Something went wrong while building the preview."
        } + " Tap \"Fix with AI\" to repair it."
    }

    /** First meaningful line of a stack trace, without package noise. */
    fun crashHeadline(stack: String): String =
        stack.lineSequence().firstOrNull { it.isNotBlank() }?.replace(Regex("^(?:[a-z0-9_]+\\.)+"), "")?.take(200)
            ?: "The app crashed"
}
