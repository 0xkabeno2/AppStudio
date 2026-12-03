package com.cue.pocketappbuilder.ui.preview

import java.io.File

/**
 * Writes inspector edits back to a project's source (requirement K6) and finds where an element is defined
 * ("Show me the code", requirement M2). XML views are matched by android:id; text is matched in strings.xml,
 * layouts and Kotlin/Java string literals. Returns the changed files (project-relative). Plain text edits only.
 */
object SourceEditor {

    private fun sources(root: File): List<File> {
        val main = File(root, "app/src/main")
        if (!main.isDirectory) return emptyList()
        return main.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java", "xml") && "/build/" !in it.path }
            .sortedBy { if (it.extension == "xml") 0 else 1 }
            .toList()
    }

    private fun rel(root: File, f: File) = f.relativeTo(root).path.replace('\\', '/')

    private fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
    private fun codeEscape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")

    fun locate(root: File, t: TappedElement): Pair<String, Int>? {
        val needles = buildList {
            t.id?.let { add("@+id/$it\""); add("R.id.$it") }
            t.text?.takeIf { it.isNotBlank() }?.let { add(">${xmlEscape(it)}<"); add("\"${xmlEscape(it)}\""); add("\"${codeEscape(it)}\"") }
        }
        for (n in needles) for (f in sources(root)) {
            val lines = f.readLines()
            val idx = lines.indexOfFirst { n in it }
            if (idx >= 0) return rel(root, f) to idx + 1
        }
        return null
    }

    fun applyEdit(
        root: File,
        t: TappedElement,
        newText: String,
        color: String,
        sizeSp: String,
        paddingDp: String,
        visible: Boolean,
    ): List<String> {
        val changed = linkedSetOf<String>()
        val files = sources(root)
        val old = t.text.orEmpty()
        if (old.isNotEmpty() && newText != old) {
            val pairs = listOf(
                ">${xmlEscape(old)}<" to ">${xmlEscape(newText)}<",
                "android:text=\"${xmlEscape(old)}\"" to "android:text=\"${xmlEscape(newText)}\"",
                "\"${codeEscape(old)}\"" to "\"${codeEscape(newText)}\"",
            )
            run done@{
                for ((from, to) in pairs) for (f in files) {
                    if (from == pairs[2].first && f.extension == "xml") continue
                    val s = f.readText()
                    if (from in s) { f.writeText(s.replaceFirst(from, to)); changed += rel(root, f); return@done }
                }
            }
        }
        val id = t.id ?: return changed.toList()
        val attrs = buildMap {
            if (color.isNotBlank() && color != t.color && Regex("#[0-9A-Fa-f]{6,8}").matches(color)) put("android:textColor", color)
            sizeSp.toFloatOrNull()?.let { put("android:textSize", "${it.toInt()}sp") }
            paddingDp.toIntOrNull()?.let { put("android:padding", "${it}dp") }
            if (!visible) put("android:visibility", "gone")
        }
        if (attrs.isEmpty()) return changed.toList()
        for (f in files.filter { it.extension == "xml" && "/res/layout" in it.path.replace('\\', '/') }) {
            val s = f.readText()
            val at = s.indexOf("@+id/$id\"").takeIf { it >= 0 } ?: continue
            val start = s.lastIndexOf('<', at)
            val end = s.indexOf('>', at).takeIf { it > 0 } ?: continue
            val selfClose = s[end - 1] == '/'
            var tag = s.substring(start, if (selfClose) end - 1 else end)
            for ((k, v) in attrs) {
                val re = Regex("""${Regex.escape(k)}="[^"]*"""")
                tag = if (re.containsMatchIn(tag)) tag.replace(re, "$k=\"$v\"") else tag.trimEnd() + "\n        $k=\"$v\""
            }
            f.writeText(s.substring(0, start) + tag + (if (selfClose) " /" else "") + s.substring(if (selfClose) end else end))
            changed += rel(root, f)
            break
        }
        return changed.toList()
    }
}
