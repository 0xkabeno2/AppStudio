package com.cue.pocketappbuilder.ai

import org.json.JSONArray
import org.json.JSONObject

data class ProviderPreset(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val secretKeyName: String,
)

object ProviderPresets {
    val GROQ = ProviderPreset(
        id = "groq",
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        secretKeyName = "ai_key_groq",
    )
    val OPENROUTER = ProviderPreset(
        id = "openrouter",
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        secretKeyName = "ai_key_openrouter",
    )
    val GEMINI = ProviderPreset(
        id = "gemini",
        displayName = "Google Gemini (Native REST)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        secretKeyName = "ai_key_gemini",
    )
    val CUSTOM = ProviderPreset(
        id = "custom",
        displayName = "Custom OpenAI-Compatible",
        defaultBaseUrl = "",
        secretKeyName = "ai_key_custom",
    )

    val all = listOf(GROQ, OPENROUTER, GEMINI, CUSTOM)

    fun byId(id: String): ProviderPreset = all.firstOrNull { it.id == id } ?: GROQ
}

data class ProviderRuntimeConfig(
    val preset: ProviderPreset,
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
)

data class ToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String,
)

data class ChatMessagePayload(
    val role: String,
    val content: String? = null,
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val name: String? = null,
    val imageBase64: String? = null,
    val imageMimeType: String = "image/jpeg",
) {
    fun toJson(): JSONObject {
        val obj = JSONObject().put("role", role)
        if (!imageBase64.isNullOrBlank() && role == "user") {
            val parts = JSONArray()
            if (!content.isNullOrBlank()) {
                parts.put(JSONObject().put("type", "text").put("text", content))
            }
            parts.put(
                JSONObject()
                    .put("type", "image_url")
                    .put(
                        "image_url",
                        JSONObject().put("url", "data:$imageMimeType;base64,$imageBase64"),
                    ),
            )
            obj.put("content", parts)
        } else if (content != null) {
            obj.put("content", content)
        }
        if (toolCallId != null) obj.put("tool_call_id", toolCallId)
        if (name != null) obj.put("name", name)
        if (toolCalls.isNotEmpty()) {
            val arr = JSONArray()
            toolCalls.forEach { tc ->
                arr.put(
                    JSONObject()
                        .put("id", tc.id)
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", tc.name)
                                .put("arguments", tc.argumentsJson),
                        ),
                )
            }
            obj.put("tool_calls", arr)
        }
        return obj
    }
}

data class TokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
)

data class ChatCompletionResult(
    val content: String,
    val toolCalls: List<ToolCall>,
    val usage: TokenUsage,
)

object UnifiedDiffApplier {

    fun apply(original: String, unifiedDiff: String): String {
        val origLines = original.split("\n").toMutableList()
        val diffLines = unifiedDiff.replace("\r\n", "\n").lines()
        val hunkHeaderRegex = Regex("^@@\\s+-(\\d+)(?:,(\\d+))?\\s+\\+(\\d+)(?:,(\\d+))?\\s+@@.*$")

        var i = 0
        var offset = 0
        var appliedHunks = 0
        while (i < diffLines.size) {
            val m = hunkHeaderRegex.matchEntire(diffLines[i])
            if (m == null) {
                i++
                continue
            }
            appliedHunks++
            val oldStart = (m.groupValues[1].toIntOrNull() ?: 1).coerceAtLeast(1) - 1
            i++
            val hunkBody = mutableListOf<String>()
            while (i < diffLines.size && !hunkHeaderRegex.matches(diffLines[i])) {
                val l = diffLines[i]
                if (!l.startsWith("\\ No newline")) {
                    hunkBody += l
                }
                i++
            }
            val expectedOld = hunkBody.filter { it.startsWith(" ") || it.startsWith("-") }
                .map { it.drop(1) }
            val replacement = hunkBody.filter { it.startsWith(" ") || it.startsWith("+") }
                .map { it.drop(1) }

            val anchorIdx = findAnchor(origLines, expectedOld, (oldStart + offset).coerceIn(0, origLines.size))
                ?: error("Patch hunk did not match target file around line ${oldStart + 1}.")

            for (k in expectedOld.indices) {
                origLines.removeAt(anchorIdx)
            }
            origLines.addAll(anchorIdx, replacement)
            offset += (replacement.size - expectedOld.size)
        }
        require(appliedHunks > 0) { "Unified diff contained no valid @@ hunks." }
        return origLines.joinToString("\n")
    }

    private fun findAnchor(lines: List<String>, needle: List<String>, hint: Int): Int? {
        if (needle.isEmpty()) return hint.coerceIn(0, lines.size)
        if (matchesAt(lines, needle, hint)) return hint
        for (delta in 1..lines.size) {
            if (hint - delta >= 0 && matchesAt(lines, needle, hint - delta)) return hint - delta
            if (hint + delta <= lines.size - needle.size && matchesAt(lines, needle, hint + delta)) return hint + delta
        }
        return null
    }

    private fun matchesAt(lines: List<String>, needle: List<String>, idx: Int): Boolean {
        if (idx < 0 || idx + needle.size > lines.size) return false
        for (j in needle.indices) {
            if (lines[idx + j] != needle[j]) return false
        }
        return true
    }
}
