package com.cue.pocketappbuilder.ai

import com.cue.pocketappbuilder.buildtools.BuildBackend
import com.cue.pocketappbuilder.buildtools.BuildResult
import com.cue.pocketappbuilder.core.git.GitManager
import com.cue.pocketappbuilder.core.noncoder.PlainErrorExplainer
import com.cue.pocketappbuilder.core.noncoder.UndoSnapshotManager
import com.cue.pocketappbuilder.core.storage.AgentMessageDao
import com.cue.pocketappbuilder.core.storage.AgentMessageEntity
import com.cue.pocketappbuilder.core.storage.ProjectRepository
import com.cue.pocketappbuilder.deps.MavenResolver
import com.cue.pocketappbuilder.deps.UnsupportedDependencyGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AgentRunCallbacks(
    val onStatus: (String) -> Unit = {},
    val onStreamDelta: (String) -> Unit = {},
    val onTokenUsage: (TokenUsage) -> Unit = {},
    val onInstallRequested: (apkPath: String) -> Unit = {},
)

data class AgentRunSummary(
    val completed: Boolean,
    val stepsUsed: Int,
    val lastBuildResult: BuildResult?,
    val waitingForDiffApproval: Boolean = false,
    val waitingForUserQuestion: String? = null,
    val tokenUsage: TokenUsage = TokenUsage(),
)

class AgentEngine(
    private val projectRepository: ProjectRepository,
    private val buildBackend: BuildBackend,
    private val agentMessageDao: AgentMessageDao,
    private val client: OpenAiCompatClient,
    private val mavenResolver: MavenResolver? = null,
) {
    private val pendingDecisions = mutableMapOf<Long, CompletableDeferred<Boolean>>()
    private var pendingUserReply: CompletableDeferred<String>? = null

    fun resolveDiffDecision(messageId: Long, approved: Boolean) {
        pendingDecisions.remove(messageId)?.complete(approved)
    }

    fun submitUserAnswer(answer: String) {
        pendingUserReply?.complete(answer)
        pendingUserReply = null
    }

    suspend fun applyStoredDiff(projectId: String, message: AgentMessageEntity) {
        val path = message.pendingDiffPath ?: return
        val after = message.pendingDiffAfter ?: return
        val root = projectRepository.requireProjectRoot(projectId)
        UndoSnapshotManager.createSnapshot(root, "before_ai_${File(path).name}")
        projectRepository.writeFile(projectId, path, after)
        agentMessageDao.updateDiffStatus(message.id, "APPLIED")
        resolveDiffDecision(message.id, true)
    }

    suspend fun rejectStoredDiff(message: AgentMessageEntity) {
        agentMessageDao.updateDiffStatus(message.id, "REJECTED")
        resolveDiffDecision(message.id, false)
    }

    suspend fun runAgentTurn(
        projectId: String,
        userPrompt: String,
        primaryConfig: ProviderRuntimeConfig,
        fallbackConfig: ProviderRuntimeConfig?,
        autoApplyDiffs: Boolean,
        stepCap: Int,
        contextWindowTokens: Int,
        variant: String,
        javaLevel: String,
        planApprovalMode: Boolean = false,
        imageAttachmentBase64: String? = null,
        imageMimeType: String = "image/jpeg",
        callbacks: AgentRunCallbacks = AgentRunCallbacks(),
    ): AgentRunSummary {
        val projectRoot = projectRepository.requireProjectRoot(projectId)
        val fileTree = projectRepository.listFileTree(projectId)
            .filter { !it.isDirectory }
            .joinToString("\n") { it.relativePath }

        val storedContent = if (!imageAttachmentBase64.isNullOrBlank()) {
            "$userPrompt\n[Attached screenshot/sketch image]"
        } else {
            userPrompt
        }
        val userMsgId = agentMessageDao.insert(
            AgentMessageEntity(
                projectId = projectId,
                role = "user",
                content = storedContent,
            ),
        )

        var steps = 0
        var autoFixAttempts = 0
        var repeatedSigCount = 0
        var lastErrorSignature: String? = null
        var lastBuildResult: BuildResult? = null
        var cumulativeTokens = TokenUsage()
        val readFilesMemory = linkedSetOf<String>()
        var snapshotTakenForTurn = false

        while (steps < stepCap) {
            currentCoroutineContext().ensureActive()
            steps++
            callbacks.onStatus("Agent step $steps / $stepCap...")

            val history = agentMessageDao.getForProject(projectId)
            val messages = buildContextControlledMessages(
                projectId = projectId,
                history = history,
                fileTree = fileTree,
                javaLevel = javaLevel,
                contextWindowTokens = contextWindowTokens,
                planApprovalMode = planApprovalMode,
                latestUserMessageId = userMsgId,
                imageBase64 = imageAttachmentBase64,
                imageMimeType = imageMimeType,
            )

            val response = client.completeChatWithFallback(
                primary = primaryConfig,
                fallback = fallbackConfig,
                messages = messages,
                toolsSchema = buildToolsSchema(),
                onStreamDelta = callbacks.onStreamDelta,
                onRetryCountdown = { sec, att, reason ->
                    callbacks.onStatus("Rate limited ($reason). Retry #$att in ${sec}s...")
                },
                onProviderSwitched = { msg -> callbacks.onStatus(msg) },
            )

            cumulativeTokens = TokenUsage(
                promptTokens = cumulativeTokens.promptTokens + response.usage.promptTokens,
                completionTokens = cumulativeTokens.completionTokens + response.usage.completionTokens,
                totalTokens = cumulativeTokens.totalTokens + response.usage.totalTokens,
            )
            callbacks.onTokenUsage(cumulativeTokens)

            val tcJson = if (response.toolCalls.isNotEmpty()) {
                JSONArray().apply {
                    response.toolCalls.forEach { tc ->
                        put(
                            JSONObject()
                                .put("id", tc.id)
                                .put("name", tc.name)
                                .put("arguments", tc.argumentsJson),
                        )
                    }
                }.toString()
            } else null

            agentMessageDao.insert(
                AgentMessageEntity(
                    projectId = projectId,
                    role = "assistant",
                    content = response.content,
                    toolCallsJson = tcJson,
                ),
            )

            if (response.toolCalls.isEmpty()) {
                return AgentRunSummary(
                    completed = true,
                    stepsUsed = steps,
                    lastBuildResult = lastBuildResult,
                    tokenUsage = cumulativeTokens,
                )
            }

            for (tc in response.toolCalls) {
                currentCoroutineContext().ensureActive()
                val args = runCatching { JSONObject(tc.argumentsJson) }.getOrDefault(JSONObject())
                if ((tc.name == "write_file" || tc.name == "apply_patch" || tc.name == "rename_symbol" || tc.name == "create_resource") && !snapshotTakenForTurn) {
                    UndoSnapshotManager.createSnapshot(projectRoot, "before_agent_step")
                    snapshotTakenForTurn = true
                }

                val toolOutput = executeTool(
                    projectId = projectId,
                    projectRoot = projectRoot,
                    tc = tc,
                    args = args,
                    autoApplyDiffs = autoApplyDiffs,
                    variant = variant,
                    readFilesMemory = readFilesMemory,
                    onBuildResult = { res ->
                        lastBuildResult = res
                        if (!res.ok) {
                            autoFixAttempts++
                            val sig = res.issues.take(5).joinToString("|") { "${it.file}:${it.line}:${it.message}" }
                                .ifBlank { res.logTail.takeLast(5).joinToString("|") }
                            if (sig == lastErrorSignature) {
                                repeatedSigCount++
                            } else {
                                repeatedSigCount = 0
                                lastErrorSignature = sig
                            }
                        } else {
                            autoFixAttempts = 0
                            repeatedSigCount = 0
                            lastErrorSignature = null
                        }
                    },
                    onBuildLog = { line -> callbacks.onStatus(line) },
                    onInstallRequest = callbacks.onInstallRequested,
                    onAskUser = { question ->
                        val deferred = CompletableDeferred<String>()
                        pendingUserReply = deferred
                        callbacks.onStatus("Waiting for user approval/answer: $question")
                        deferred.await()
                    },
                )

                val limitHit = tc.name == "build_apk" && lastBuildResult?.ok == false && (autoFixAttempts >= 5 || repeatedSigCount >= 2)
                val finalToolOut = when {
                    tc.name == "build_apk" && lastBuildResult?.ok == false && repeatedSigCount >= 2 ->
                        "$toolOutput\n[REPEATED IDENTICAL BUILD ERRORS DETECTED: Stop blind retries and explain the blocker or ask the user.]"
                    limitHit ->
                        "$toolOutput\n[AUTO-FIX LIMIT REACHED: 5 failed build attempts. Explain the remaining blocker to the user and stop editing.]"
                    else -> toolOutput
                }

                agentMessageDao.insert(
                    AgentMessageEntity(
                        projectId = projectId,
                        role = "tool",
                        content = finalToolOut,
                        toolCallId = tc.id,
                        toolName = tc.name,
                    ),
                )

                if (limitHit) {
                    return AgentRunSummary(
                        completed = false,
                        stepsUsed = steps,
                        lastBuildResult = lastBuildResult,
                        tokenUsage = cumulativeTokens,
                    )
                }
            }
        }

        return AgentRunSummary(
            completed = false,
            stepsUsed = steps,
            lastBuildResult = lastBuildResult,
            tokenUsage = cumulativeTokens,
        )
    }

    private suspend fun executeTool(
        projectId: String,
        projectRoot: File,
        tc: ToolCall,
        args: JSONObject,
        autoApplyDiffs: Boolean,
        variant: String,
        readFilesMemory: MutableSet<String>,
        onBuildResult: (BuildResult) -> Unit,
        onBuildLog: (String) -> Unit,
        onInstallRequest: (String) -> Unit,
        onAskUser: suspend (String) -> String,
    ): String {
        return try {
            when (tc.name) {
                "list_files" -> {
                    projectRepository.listFileTree(projectId)
                        .joinToString("\n") { if (it.isDirectory) "${it.relativePath}/" else "${it.relativePath} (${it.sizeBytes} B)" }
                }
                "read_file" -> {
                    val path = args.getString("path")
                    val start = args.optInt("start", 1)
                    val end = args.optInt("end", Int.MAX_VALUE)
                    readFilesMemory += path
                    projectRepository.readFileLines(projectId, path, start, end)
                }
                "write_file" -> {
                    val path = args.getString("path")
                    val content = args.getString("content")
                    val before = runCatching { projectRepository.readFile(projectId, path) }.getOrDefault("")
                    handleProposedEdit(projectId, path, before, content, autoApplyDiffs)
                }
                "apply_patch" -> {
                    val path = args.getString("path")
                    val diff = args.optString("diff").ifBlank { args.optString("patch") }
                    val before = projectRepository.readFile(projectId, path)
                    val after = UnifiedDiffApplier.apply(before, diff)
                    handleProposedEdit(projectId, path, before, after, autoApplyDiffs)
                }
                "delete_file" -> {
                    val path = args.getString("path")
                    projectRepository.deleteEntry(projectId, path)
                    "Deleted $path"
                }
                "search" -> {
                    val query = args.getString("query")
                    val hits = projectRepository.searchInProject(projectId, query)
                    if (hits.isEmpty()) "No matches for '$query'" else hits.joinToString("\n")
                }
                "search_maven" -> {
                    val query = args.getString("query")
                    if (mavenResolver == null) {
                        "Maven search unavailable in this test harness."
                    } else {
                        val hits = mavenResolver.searchMavenCentral(query, maxResults = 10)
                        if (hits.isEmpty()) {
                            "No Maven Central artifacts found for '$query'."
                        } else {
                            hits.joinToString("\n") { "${it.coordinate} (${it.packaging})" }
                        }
                    }
                }
                "list_dependencies" -> {
                    val pab = projectRepository.readPabConfig(projectId)
                    buildString {
                        appendLine("Repositories: ${pab.repos.joinToString()}")
                        appendLine("Dependencies (${pab.deps.size}):")
                        if (pab.deps.isEmpty()) appendLine("(none)") else pab.deps.forEach { appendLine("- $it") }
                    }
                }
                "add_dependency" -> {
                    val coord = args.getString("coordinate")
                    UnsupportedDependencyGuard.validateCoordinate(coord, allowCompose = true)
                    val pab = projectRepository.readPabConfig(projectId)
                    if (coord !in pab.deps) {
                        projectRepository.writePabConfig(projectId, pab.copy(deps = pab.deps + coord))
                    }
                    "Added dependency $coord to pab.json"
                }
                "rename_symbol" -> {
                    val oldName = args.getString("oldName")
                    val newName = args.getString("newName")
                    require(oldName.isNotBlank() && newName.isNotBlank()) { "oldName and newName must be non-empty" }
                    val regex = Regex("\\b${Regex.escape(oldName)}\\b")
                    var updatedCount = 0
                    val tree = projectRepository.listFileTree(projectId)
                    tree.filter { !it.isDirectory && (it.name.endsWith(".kt") || it.name.endsWith(".java") || it.name.endsWith(".xml")) }
                        .forEach { node ->
                            val raw = projectRepository.readFile(projectId, node.relativePath)
                            if (regex.containsMatchIn(raw)) {
                                projectRepository.writeFile(projectId, node.relativePath, raw.replace(regex, newName))
                                updatedCount++
                            }
                        }
                    "Renamed symbol '$oldName' -> '$newName' across $updatedCount file(s)."
                }
                "create_resource" -> {
                    val path = args.getString("path")
                    val content = args.getString("content")
                    projectRepository.writeFile(projectId, path, content)
                    "Created/updated resource $path"
                }
                "read_app_crash" -> {
                    val crashFile = File(projectRoot, ".pab/last-app-crash.txt")
                    if (!crashFile.exists()) {
                        "No forwarded app runtime crash recorded."
                    } else {
                        val trace = crashFile.readText()
                        val explained = PlainErrorExplainer.explainRuntimeCrash(trace)
                        "Summary: ${explained.title}\n${explained.plainSummary}\n\nRaw trace:\n${trace.take(2500)}"
                    }
                }
                "build_apk" -> {
                    val res = buildBackend.build(
                        projectRoot = projectRoot,
                        variant = variant,
                        onLog = onBuildLog,
                    )
                    onBuildResult(res)
                    if (res.ok) {
                        "BUILD SUCCEEDED in ${res.durationMs} ms. APK: ${res.apkPath} (${res.sizeBytes} bytes)."
                    } else {
                        val topIssues = res.issues.take(10)
                        if (topIssues.isNotEmpty()) {
                            buildString {
                                appendLine("BUILD FAILED (${res.issues.size} issue(s)):")
                                topIssues.forEachIndexed { idx, issue ->
                                    appendLine("${idx + 1}. ${issue.file}:${issue.line}:${issue.col} ${issue.message}")
                                }
                                val first = topIssues.first()
                                val around = runCatching {
                                    val start = (first.line - 15).coerceAtLeast(1)
                                    val end = first.line + 15
                                    projectRepository.readFileLines(projectId, first.file, start, end)
                                }.getOrDefault("")
                                if (around.isNotBlank()) {
                                    appendLine("\nCode context around ${first.file}:${first.line}:\n$around")
                                }
                            }
                        } else {
                            "Build failed. Tail:\n${res.logTail.takeLast(40).joinToString("\n")}"
                        }
                    }
                }
                "build_aab" -> {
                    val res = buildBackend.buildBundle(
                        projectRoot = projectRoot,
                        variant = variant,
                        onLog = onBuildLog,
                    )
                    if (res.ok) {
                        "AAB BUILD SUCCEEDED in ${res.durationMs} ms: ${res.aabPath} (${res.sizeBytes} bytes)."
                    } else {
                        "AAB BUILD FAILED: ${res.issues.firstOrNull()?.message ?: res.logTail.takeLast(15).joinToString("\n")}"
                    }
                }
                "git_commit" -> {
                    val message = args.optString("message", "Agent checkpoint")
                    val rec = GitManager.commit(projectRoot, message)
                    "Committed '${rec.message}' (${rec.id}) on branch ${rec.branch}."
                }
                "propose_plan" -> {
                    val plan = args.getString("plan")
                    val answer = onAskUser("Approve implementation plan?\n\n$plan")
                    "User plan decision: $answer"
                }
                "read_build_log" -> {
                    val tailLines = args.optInt("lines", 60).coerceIn(10, 150)
                    val f = File(projectRoot, ".pab/last-build.json")
                    if (!f.exists()) {
                        "No previous build log found."
                    } else {
                        val res = BuildResult.fromJson(f.readText(Charsets.UTF_8))
                        res.logTail.takeLast(tailLines).joinToString("\n")
                    }
                }
                "install_apk" -> {
                    val f = File(projectRoot, ".pab/last-build.json")
                    val res = if (f.exists()) BuildResult.fromJson(f.readText(Charsets.UTF_8)) else null
                    val apkPath = res?.apkPath
                    if (apkPath == null || !File(apkPath).exists()) {
                        "No built APK available to install. Run build_apk first."
                    } else {
                        onInstallRequest(apkPath)
                        "Prompted user with Tap-to-Install card for ${File(apkPath).name}. Never installs without user tap."
                    }
                }
                "ask_user" -> {
                    val question = args.getString("question")
                    val answer = onAskUser(question)
                    "User answered: $answer"
                }
                else -> "Unknown tool '${tc.name}'."
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            "Tool error (${tc.name}): ${t.message ?: t.javaClass.simpleName}"
        }
    }

    private suspend fun handleProposedEdit(
        projectId: String,
        path: String,
        before: String,
        after: String,
        autoApplyDiffs: Boolean,
    ): String {
        val root = projectRepository.requireProjectRoot(projectId)
        projectRepository.resolveSafePath(root, path)

        if (autoApplyDiffs) {
            projectRepository.writeFile(projectId, path, after)
            agentMessageDao.insert(
                AgentMessageEntity(
                    projectId = projectId,
                    role = "assistant",
                    content = "Auto-applied changes to $path",
                    pendingDiffPath = path,
                    pendingDiffBefore = before,
                    pendingDiffAfter = after,
                    diffStatus = "APPLIED",
                ),
            )
            return "Applied write to $path"
        }

        val deferred = CompletableDeferred<Boolean>()
        val msgId = agentMessageDao.insert(
            AgentMessageEntity(
                projectId = projectId,
                role = "assistant",
                content = "Proposed edit to $path (awaiting Apply/Reject)",
                pendingDiffPath = path,
                pendingDiffBefore = before,
                pendingDiffAfter = after,
                diffStatus = "PENDING",
            ),
        )
        pendingDecisions[msgId] = deferred
        val approved = deferred.await()
        return if (approved) {
            "User approved and applied edit to $path"
        } else {
            "User rejected the proposed edit to $path"
        }
    }

    internal suspend fun buildContextControlledMessages(
        projectId: String,
        history: List<AgentMessageEntity>,
        fileTree: String,
        javaLevel: String,
        contextWindowTokens: Int,
        planApprovalMode: Boolean = false,
        latestUserMessageId: Long = -1L,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg",
    ): List<ChatMessagePayload> {
        val planRule = if (planApprovalMode) {
            "\n- PLAN APPROVAL MODE IS ON: Before calling write_file or apply_patch, call propose_plan with a concise step list and wait for approval."
        } else {
            ""
        }
        val sysPrompt = """
            You are an Android engineer building inside Pocket App Studio using an on-device toolchain:
            - Resource compiler: aapt2 (with proto format AAB support)
            - Kotlin compiler: kotlinc 2.4.0 (-jvm-target 1.8) + Jetpack Compose compiler plugin 2.4.0
            - Java compiler: ECJ at Java source/target level $javaLevel
            - Dexer/Shrinker: D8 & R8, Signer: apksig (v1/v2/v3)
            Constraints:
            - Jetpack Compose (single-module Kotlin with compose-compiler-plugin) AND Kotlin/Java + XML views both work on device.
            - No Gradle daemon, no C++/NDK, no kapt/KSP codegen, no Data Binding.
            - Operate ONLY inside this project using the provided tools.$planRule
            - Make small, focused edits; run build_apk after edits and fix all reported issues cleanly.
            - Project file tree:
            $fileTree
        """.trimIndent()

        val thresholdChars = (contextWindowTokens * 0.70 * 4).toInt().coerceAtLeast(4000)
        val rawPayloads = history.map { entity ->
            val attachImg = entity.id == latestUserMessageId && !imageBase64.isNullOrBlank()
            entity.toChatPayload(
                imgB64 = if (attachImg) imageBase64 else null,
                imgMime = imageMimeType,
            )
        }
        val totalChars = sysPrompt.length + rawPayloads.sumOf { (it.content?.length ?: 0) + it.toolCalls.sumOf { tc -> tc.argumentsJson.length } }

        if (totalChars <= thresholdChars || rawPayloads.size <= 6) {
            return listOf(ChatMessagePayload(role = "system", content = sysPrompt)) + rawPayloads
        }

        val splitIdx = (rawPayloads.size - 6).coerceAtLeast(1)
        val oldTurns = rawPayloads.subList(0, splitIdx)
        val recentTurns = rawPayloads.subList(splitIdx, rawPayloads.size)
        val summaryText = buildString {
            appendLine("[Compacted earlier turns summary (${oldTurns.size} messages)]")
            oldTurns.forEach { m ->
                val snippet = m.content.orEmpty().replace('\n', ' ').take(120)
                if (snippet.isNotBlank()) appendLine("- ${m.role}: $snippet")
            }
        }
        return listOf(
            ChatMessagePayload(role = "system", content = sysPrompt),
            ChatMessagePayload(role = "system", content = summaryText),
        ) + recentTurns
    }

    private fun AgentMessageEntity.toChatPayload(imgB64: String?, imgMime: String): ChatMessagePayload {
        val parsedTools = toolCallsJson?.let { raw ->
            runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    ToolCall(o.getString("id"), o.getString("name"), o.getString("arguments"))
                }
            }.getOrDefault(emptyList())
        } ?: emptyList()

        return ChatMessagePayload(
            role = if (role == "system_summary") "system" else role,
            content = content.take(4000),
            toolCalls = parsedTools,
            toolCallId = toolCallId,
            name = toolName,
            imageBase64 = imgB64,
            imageMimeType = imgMime,
        )
    }

    fun buildToolsSchema(): JSONArray {
        fun tool(name: String, desc: String, props: JSONObject, required: List<String> = emptyList()): JSONObject {
            return JSONObject()
                .put("type", "function")
                .put(
                    "function",
                    JSONObject()
                        .put("name", name)
                        .put("description", desc)
                        .put(
                            "parameters",
                            JSONObject()
                                .put("type", "object")
                                .put("properties", props)
                                .put("required", JSONArray(required)),
                        ),
                )
        }

        fun strProp(desc: String) = JSONObject().put("type", "string").put("description", desc)
        fun intProp(desc: String) = JSONObject().put("type", "integer").put("description", desc)

        return JSONArray().apply {
            put(tool("list_files", "List all files and folders in the current project.", JSONObject()))
            put(
                tool(
                    "read_file",
                    "Read a file inside the project by line range.",
                    JSONObject()
                        .put("path", strProp("Relative path inside project"))
                        .put("start", intProp("1-indexed start line"))
                        .put("end", intProp("1-indexed end line")),
                    listOf("path"),
                ),
            )
            put(
                tool(
                    "write_file",
                    "Propose or write the full content of a project file.",
                    JSONObject()
                        .put("path", strProp("Relative path inside project"))
                        .put("content", strProp("Complete UTF-8 file contents")),
                    listOf("path", "content"),
                ),
            )
            put(
                tool(
                    "apply_patch",
                    "Apply a unified diff patch to an existing project file.",
                    JSONObject()
                        .put("path", strProp("Relative path inside project"))
                        .put("diff", strProp("Unified diff with @@ hunks")),
                    listOf("path", "diff"),
                ),
            )
            put(
                tool(
                    "delete_file",
                    "Delete a file or folder inside the project.",
                    JSONObject().put("path", strProp("Relative path inside project")),
                    listOf("path"),
                ),
            )
            put(
                tool(
                    "search",
                    "Search for text across project files.",
                    JSONObject().put("query", strProp("Search query")),
                    listOf("query"),
                ),
            )
            put(
                tool(
                    "search_maven",
                    "Search Maven Central for Android/Kotlin/Java artifacts.",
                    JSONObject().put("query", strProp("Library or artifact query")),
                    listOf("query"),
                ),
            )
            put(tool("list_dependencies", "List configured repositories and dependencies in pab.json.", JSONObject()))
            put(
                tool(
                    "add_dependency",
                    "Add a Maven dependency (group:artifact:version) to pab.json.",
                    JSONObject().put("coordinate", strProp("Maven coordinate group:artifact:version")),
                    listOf("coordinate"),
                ),
            )
            put(
                tool(
                    "rename_symbol",
                    "Safely rename a symbol/identifier across Kotlin, Java, and XML files.",
                    JSONObject()
                        .put("oldName", strProp("Current identifier name"))
                        .put("newName", strProp("New identifier name")),
                    listOf("oldName", "newName"),
                ),
            )
            put(
                tool(
                    "create_resource",
                    "Create or update an Android XML resource file.",
                    JSONObject()
                        .put("path", strProp("Relative path under app/src/main/res/"))
                        .put("content", strProp("UTF-8 XML content")),
                    listOf("path", "content"),
                ),
            )
            put(tool("read_app_crash", "Read the latest runtime crash captured from the debug app.", JSONObject()))
            put(tool("build_apk", "Build the current Android project APK on device.", JSONObject()))
            put(tool("build_aab", "Build an Android App Bundle (.aab) for Play publishing.", JSONObject()))
            put(
                tool(
                    "git_commit",
                    "Create a local Git commit snapshot of project changes.",
                    JSONObject().put("message", strProp("Commit message")),
                    listOf("message"),
                ),
            )
            put(
                tool(
                    "propose_plan",
                    "Propose a numbered implementation plan and wait for user approval before editing files.",
                    JSONObject().put("plan", strProp("Concise numbered plan")),
                    listOf("plan"),
                ),
            )
            put(
                tool(
                    "read_build_log",
                    "Read the tail of the latest build log.",
                    JSONObject().put("lines", intProp("Number of tail lines")),
                ),
            )
            put(tool("install_apk", "Present a tap-to-install prompt for the latest built APK.", JSONObject()))
            put(
                tool(
                    "ask_user",
                    "Ask the user a clarifying question before proceeding.",
                    JSONObject().put("question", strProp("Question for the user")),
                    listOf("question"),
                ),
            )
        }
    }
}
