package com.cue.pocketappbuilder.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID
import kotlin.coroutines.coroutineContext

class OpenAiCompatClient(
    private val okHttpClient: OkHttpClient,
    private val maxRetriesPerProvider: Int = 3,
    private val initialBackoffMs: Long = 1000L,
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun isNativeGemini(config: ProviderRuntimeConfig): Boolean =
        config.preset.id == "gemini" && !config.baseUrl.contains("/openai", ignoreCase = true)

    suspend fun fetchModels(config: ProviderRuntimeConfig): List<String> = withContext(Dispatchers.IO) {
        val base = config.baseUrl.trimEnd('/')
        require(base.isNotBlank()) { "Provider base URL is empty." }
        if (isNativeGemini(config)) {
            val req = Request.Builder()
                .url("$base/models?key=${config.apiKey}")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "GET Gemini models failed (${resp.code}): ${body.take(300)}" }
                val arr = JSONObject(body).optJSONArray("models") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val name = arr.optJSONObject(i)?.optString("name")?.removePrefix("models/")?.trim().orEmpty()
                        if (name.isNotEmpty()) add(name)
                    }
                }.sorted()
            }
        } else {
            val req = Request.Builder()
                .url("$base/models")
                .header("Authorization", "Bearer ${config.apiKey}")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                check(resp.isSuccessful) { "GET /models failed (${resp.code}): ${body.take(300)}" }
                val root = JSONObject(body)
                val data = root.optJSONArray("data") ?: JSONArray()
                buildList {
                    for (i in 0 until data.length()) {
                        val id = data.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                        if (id.isNotEmpty()) add(id)
                    }
                }.sorted()
            }
        }
    }

    suspend fun completeChatWithFallback(
        primary: ProviderRuntimeConfig,
        fallback: ProviderRuntimeConfig?,
        messages: List<ChatMessagePayload>,
        toolsSchema: JSONArray,
        onStreamDelta: (String) -> Unit = {},
        onRetryCountdown: (Int, Int, String) -> Unit = { _, _, _ -> },
        onProviderSwitched: (String) -> Unit = {},
    ): ChatCompletionResult {
        return try {
            completeWithRetries(primary, messages, toolsSchema, onStreamDelta, onRetryCountdown)
        } catch (ce: CancellationException) {
            throw ce
        } catch (primaryErr: Throwable) {
            if (fallback != null && fallback.baseUrl.isNotBlank() && fallback.apiKey.isNotBlank() && fallback.modelId.isNotBlank()) {
                onProviderSwitched("Primary (${primary.preset.displayName}) failed: ${primaryErr.message}. Falling back to ${fallback.preset.displayName}...")
                completeWithRetries(fallback, messages, toolsSchema, onStreamDelta, onRetryCountdown)
            } else {
                throw primaryErr
            }
        }
    }

    private suspend fun completeWithRetries(
        config: ProviderRuntimeConfig,
        messages: List<ChatMessagePayload>,
        toolsSchema: JSONArray,
        onStreamDelta: (String) -> Unit,
        onRetryCountdown: (Int, Int, String) -> Unit,
    ): ChatCompletionResult {
        var attempt = 0
        var backoffMs = initialBackoffMs
        while (true) {
            coroutineContext.ensureActive()
            try {
                return if (isNativeGemini(config)) {
                    executeGeminiNativeCompletion(config, messages, toolsSchema, onStreamDelta)
                } else {
                    executeSingleCompletion(config, messages, toolsSchema, onStreamDelta)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: RetryableHttpException) {
                attempt++
                if (attempt > maxRetriesPerProvider) throw e
                val waitMs = e.retryAfterSeconds?.let { it * 1000L } ?: backoffMs
                val totalSecs = ((waitMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                for (sec in totalSecs downTo 1) {
                    coroutineContext.ensureActive()
                    onRetryCountdown(sec, attempt, "HTTP ${e.code}")
                    delay(1000L)
                }
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private suspend fun executeGeminiNativeCompletion(
        config: ProviderRuntimeConfig,
        messages: List<ChatMessagePayload>,
        toolsSchema: JSONArray,
        onStreamDelta: (String) -> Unit,
    ): ChatCompletionResult = withContext(Dispatchers.IO) {
        val base = config.baseUrl.trimEnd('/')
        require(base.isNotBlank()) { "Gemini base URL is empty." }
        require(config.modelId.isNotBlank()) { "Gemini Model ID is empty." }
        require(config.apiKey.isNotBlank()) { "Gemini API key is missing." }

        val systemTexts = mutableListOf<String>()
        val contents = JSONArray()
        for (m in messages) {
            if (m.role == "system") {
                if (!m.content.isNullOrBlank()) systemTexts += m.content
                continue
            }
            val parts = JSONArray()
            if (m.role == "tool") {
                parts.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject()
                            .put("name", m.name ?: "tool")
                            .put("response", JSONObject().put("result", m.content.orEmpty())),
                    ),
                )
                contents.put(JSONObject().put("role", "user").put("parts", parts))
                continue
            }
            if (!m.content.isNullOrBlank()) {
                parts.put(JSONObject().put("text", m.content))
            }
            if (!m.imageBase64.isNullOrBlank()) {
                parts.put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject()
                            .put("mimeType", m.imageMimeType)
                            .put("data", m.imageBase64),
                    ),
                )
            }
            m.toolCalls.forEach { tc ->
                val argsObj = runCatching { JSONObject(tc.argumentsJson) }.getOrDefault(JSONObject())
                parts.put(
                    JSONObject().put(
                        "functionCall",
                        JSONObject().put("name", tc.name).put("args", argsObj),
                    ),
                )
            }
            if (parts.length() > 0) {
                contents.put(
                    JSONObject()
                        .put("role", if (m.role == "assistant") "model" else "user")
                        .put("parts", parts),
                )
            }
        }

        val payload = JSONObject().put("contents", contents)
        if (systemTexts.isNotEmpty()) {
            payload.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemTexts.joinToString("\n\n")))),
            )
        }
        if (toolsSchema.length() > 0) {
            val decls = JSONArray()
            for (i in 0 until toolsSchema.length()) {
                toolsSchema.optJSONObject(i)?.optJSONObject("function")?.let { decls.put(it) }
            }
            if (decls.length() > 0) {
                payload.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decls)))
            }
        }

        val modelName = config.modelId.removePrefix("models/")
        val req = Request.Builder()
            .url("$base/models/$modelName:generateContent?key=${config.apiKey}")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 429 || resp.code in 500..599) {
                val retryAfter = resp.header("Retry-After")?.trim()?.toIntOrNull()
                val errBody = resp.body?.string().orEmpty().take(300)
                throw RetryableHttpException(resp.code, retryAfter, "HTTP ${resp.code}: $errBody")
            }
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Gemini error (${resp.code}): ${raw.take(500)}")
            }
            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates") ?: JSONArray()
            val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val textBuf = StringBuilder()
            val tools = mutableListOf<ToolCall>()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val txt = part.optString("text", "")
                if (txt.isNotEmpty()) {
                    textBuf.append(txt)
                    onStreamDelta(txt)
                }
                val fn = part.optJSONObject("functionCall")
                if (fn != null) {
                    val name = fn.optString("name", "")
                    if (name.isNotBlank()) {
                        val argsStr = fn.optJSONObject("args")?.toString() ?: "{}"
                        tools += ToolCall(
                            id = "gem_${UUID.randomUUID().toString().take(8)}",
                            name = name,
                            argumentsJson = argsStr,
                        )
                    }
                }
            }
            val usageObj = root.optJSONObject("usageMetadata")
            val usage = TokenUsage(
                promptTokens = usageObj?.optInt("promptTokenCount", 0) ?: 0,
                completionTokens = usageObj?.optInt("candidatesTokenCount", 0) ?: 0,
                totalTokens = usageObj?.optInt("totalTokenCount", 0) ?: 0,
            )
            val finalText = textBuf.toString()
            ChatCompletionResult(
                content = finalText,
                toolCalls = tools.ifEmpty { parseJsonInTextFallback(finalText) },
                usage = usage,
            )
        }
    }

    private suspend fun executeSingleCompletion(
        config: ProviderRuntimeConfig,
        messages: List<ChatMessagePayload>,
        toolsSchema: JSONArray,
        onStreamDelta: (String) -> Unit,
    ): ChatCompletionResult = withContext(Dispatchers.IO) {
        val base = config.baseUrl.trimEnd('/')
        require(base.isNotBlank()) { "Provider base URL is not configured." }
        require(config.modelId.isNotBlank()) { "Model ID is empty. Enter a model ID or tap Fetch models." }
        require(config.apiKey.isNotBlank()) { "API key is missing for ${config.preset.displayName}." }

        val msgArray = JSONArray()
        messages.forEach { msgArray.put(it.toJson()) }

        val payload = JSONObject()
            .put("model", config.modelId)
            .put("messages", msgArray)
            .put("stream", true)
        if (toolsSchema.length() > 0) {
            payload.put("tools", toolsSchema)
            payload.put("tool_choice", "auto")
        }

        val req = Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("Accept", "text/event-stream, application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 429 || resp.code in 500..599) {
                val retryAfter = resp.header("Retry-After")?.trim()?.toIntOrNull()
                val errBody = resp.body?.string().orEmpty().take(300)
                throw RetryableHttpException(resp.code, retryAfter, "HTTP ${resp.code}: $errBody")
            }
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty().take(500)
                error("Provider error (${resp.code}): $errBody")
            }

            val contentType = resp.header("Content-Type").orEmpty()
            val body = resp.body ?: error("Empty response body")
            if (contentType.contains("text/event-stream", ignoreCase = true)) {
                parseSseStream(body.byteStream(), onStreamDelta)
            } else {
                val raw = body.string()
                if (raw.lstrip().startsWith("data:")) {
                    parseSseStream(raw.byteInputStream(), onStreamDelta)
                } else {
                    parseNonStreamingJson(raw, onStreamDelta)
                }
            }
        }
    }

    private fun parseSseStream(
        stream: java.io.InputStream,
        onStreamDelta: (String) -> Unit,
    ): ChatCompletionResult {
        val contentBuf = StringBuilder()
        val toolAccumulators = linkedMapOf<Int, MutableToolAccumulator>()
        var promptTokens = 0
        var completionTokens = 0
        var totalTokens = 0

        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (!trimmed.startsWith("data:")) continue
                val data = trimmed.removePrefix("data:").trim()
                if (data == "[DONE]") break
                if (data.isEmpty()) continue

                val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                chunk.optJSONObject("usage")?.let { u ->
                    promptTokens = u.optInt("prompt_tokens", promptTokens)
                    completionTokens = u.optInt("completion_tokens", completionTokens)
                    totalTokens = u.optInt("total_tokens", totalTokens)
                }
                val choices = chunk.optJSONArray("choices") ?: continue
                if (choices.length() == 0) continue
                val delta = choices.getJSONObject(0).optJSONObject("delta") ?: continue

                val deltaContent = delta.optString("content", "")
                if (deltaContent.isNotEmpty() && deltaContent != "null") {
                    contentBuf.append(deltaContent)
                    onStreamDelta(deltaContent)
                }

                val tcArr = delta.optJSONArray("tool_calls")
                if (tcArr != null) {
                    for (i in 0 until tcArr.length()) {
                        val tcObj = tcArr.optJSONObject(i) ?: continue
                        val idx = tcObj.optInt("index", i)
                        val acc = toolAccumulators.getOrPut(idx) { MutableToolAccumulator() }
                        tcObj.optString("id", "").takeIf { it.isNotBlank() }?.let { acc.id = it }
                        val fn = tcObj.optJSONObject("function")
                        if (fn != null) {
                            fn.optString("name", "").takeIf { it.isNotBlank() }?.let { acc.name += it }
                            fn.optString("arguments", "").takeIf { it.isNotEmpty() }?.let { acc.args += it }
                        }
                    }
                }
            }
        }

        val fullText = contentBuf.toString()
        val nativeTools = toolAccumulators.values
            .filter { it.name.isNotBlank() }
            .map {
                ToolCall(
                    id = it.id.ifBlank { "call_${UUID.randomUUID().toString().take(8)}" },
                    name = it.name,
                    argumentsJson = it.args.ifBlank { "{}" },
                )
            }
        val finalTools = nativeTools.ifEmpty { parseJsonInTextFallback(fullText) }
        val estPrompt = if (promptTokens > 0) promptTokens else 0
        val estCompletion = if (completionTokens > 0) completionTokens else (fullText.length / 4).coerceAtLeast(1)
        val estTotal = if (totalTokens > 0) totalTokens else (estPrompt + estCompletion)

        return ChatCompletionResult(
            content = fullText,
            toolCalls = finalTools,
            usage = TokenUsage(estPrompt, estCompletion, estTotal),
        )
    }

    private fun parseNonStreamingJson(raw: String, onStreamDelta: (String) -> Unit): ChatCompletionResult {
        val root = JSONObject(raw)
        val choices = root.optJSONArray("choices") ?: JSONArray()
        val msg = choices.optJSONObject(0)?.optJSONObject("message") ?: JSONObject()
        val content = msg.optString("content", "").let { if (it == "null") "" else it }
        if (content.isNotEmpty()) onStreamDelta(content)

        val tcArr = msg.optJSONArray("tool_calls")
        val nativeTools = buildList {
            if (tcArr != null) {
                for (i in 0 until tcArr.length()) {
                    val tc = tcArr.optJSONObject(i) ?: continue
                    val fn = tc.optJSONObject("function") ?: continue
                    val name = fn.optString("name", "")
                    if (name.isNotBlank()) {
                        add(
                            ToolCall(
                                id = tc.optString("id", "call_$i"),
                                name = name,
                                argumentsJson = fn.optString("arguments", "{}"),
                            ),
                        )
                    }
                }
            }
        }
        val usageObj = root.optJSONObject("usage")
        val usage = TokenUsage(
            promptTokens = usageObj?.optInt("prompt_tokens", 0) ?: 0,
            completionTokens = usageObj?.optInt("completion_tokens", 0) ?: 0,
            totalTokens = usageObj?.optInt("total_tokens", 0) ?: 0,
        )
        return ChatCompletionResult(
            content = content,
            toolCalls = nativeTools.ifEmpty { parseJsonInTextFallback(content) },
            usage = usage,
        )
    }

    internal fun parseJsonInTextFallback(text: String): List<ToolCall> {
        val candidates = mutableListOf<String>()
        Regex("```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```").findAll(text).forEach {
            candidates += it.groupValues[1]
        }
        val trimmed = text.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            candidates += trimmed
        }
        for (c in candidates) {
            val parsed = runCatching {
                val obj = JSONObject(c)
                val name = obj.optString("tool").ifBlank { obj.optString("name") }
                if (name.isNotBlank()) {
                    val args = obj.optJSONObject("arguments")?.toString()
                        ?: obj.optString("arguments", "{}").ifBlank { "{}" }
                    ToolCall(
                        id = "fallback_${UUID.randomUUID().toString().take(8)}",
                        name = name,
                        argumentsJson = args,
                    )
                } else null
            }.getOrNull()
            if (parsed != null) return listOf(parsed)
        }
        return emptyList()
    }

    private fun String.lstrip(): String = trimStart()

    private class MutableToolAccumulator(
        var id: String = "",
        var name: String = "",
        var args: String = "",
    )

    class RetryableHttpException(
        val code: Int,
        val retryAfterSeconds: Int?,
        message: String,
    ) : RuntimeException(message)
}
