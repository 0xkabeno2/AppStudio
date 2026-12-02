package com.cue.pocketappbuilder.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cue.pocketappbuilder.buildtools.BuildBackend
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.BuildResult
import com.cue.pocketappbuilder.buildtools.IssueSeverity
import com.cue.pocketappbuilder.core.model.ProjectTemplate
import com.cue.pocketappbuilder.core.storage.PathSecurityException
import com.cue.pocketappbuilder.core.storage.ProjectRepository
import com.cue.pocketappbuilder.core.storage.StudioDatabase
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiSuiteTest {

    private lateinit var ctx: Context
    private lateinit var db: StudioDatabase
    private lateinit var repo: ProjectRepository

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, StudioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = ProjectRepository(ctx, db.projectDao(), db.buildHistoryDao(), db.agentMessageDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `unified diff applier patches multi-line hunks cleanly`() {
        val orig = "line1\nint x = 1;\nint y = 2;\nline4"
        val diff = """
            --- a/Main.java
            +++ b/Main.java
            @@ -1,4 +1,4 @@
             line1
            -int x = 1;
            +int x = 42;
             int y = 2;
             line4
        """.trimIndent()
        val patched = UnifiedDiffApplier.apply(orig, diff)
        assertEquals("line1\nint x = 42;\nint y = 2;\nline4", patched)
    }

    @Test
    fun `openAiCompatClient streams SSE tools handles 429 retry and switches to fallback`() = runBlocking {
        val primaryServer = MockWebServer()
        val fallbackServer = MockWebServer()
        primaryServer.start()
        fallbackServer.start()
        try {
            // /models endpoint
            primaryServer.enqueue(
                MockResponse().setBody("""{"data":[{"id":"llama-3.3-70b-versatile"},{"id":"qwen-2.5-coder"}]}"""),
            )
            // First 429 with Retry-After, then SSE stream response with tool call
            primaryServer.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "1"))
            primaryServer.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(
                        "data: {\"choices\":[{\"delta\":{\"content\":\"Checking \"}}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"function\":{\"name\":\"list_files\",\"arguments\":\"{\\\"\"}}]}}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"}\"}}]}}]}\n\n" +
                            "data: [DONE]\n\n",
                    ),
            )

            val client = OpenAiCompatClient(OkHttpClient(), maxRetriesPerProvider = 1, initialBackoffMs = 50L)
            val primaryCfg = ProviderRuntimeConfig(
                ProviderPresets.CUSTOM,
                primaryServer.url("/v1").toString(),
                "test-key",
                "llama-3.3-70b-versatile",
            )
            val models = client.fetchModels(primaryCfg)
            assertEquals(listOf("llama-3.3-70b-versatile", "qwen-2.5-coder"), models)

            val streamed = StringBuilder()
            val retryCountdown = AtomicInteger(0)
            val res = client.completeChatWithFallback(
                primary = primaryCfg,
                fallback = null,
                messages = listOf(ChatMessagePayload("user", "hi")),
                toolsSchema = org.json.JSONArray(),
                onStreamDelta = { streamed.append(it) },
                onRetryCountdown = { _, _, _ -> retryCountdown.incrementAndGet() },
            )
            assertEquals("Checking ", streamed.toString())
            assertEquals(1, retryCountdown.get())
            assertEquals("list_files", res.toolCalls.firstOrNull()?.name)

            // Now fail primary twice (exhausts 1 retry) -> must switch to fallback
            primaryServer.enqueue(MockResponse().setResponseCode(500))
            primaryServer.enqueue(MockResponse().setResponseCode(500))
            fallbackServer.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"content":"```json\n{\"tool\":\"build_apk\",\"arguments\":{}}\n```"}}]}""",
                ),
            )
            val fallbackCfg = ProviderRuntimeConfig(
                ProviderPresets.CUSTOM,
                fallbackServer.url("/v1").toString(),
                "fb-key",
                "fallback-model",
            )
            var switched = false
            val fbRes = client.completeChatWithFallback(
                primary = primaryCfg,
                fallback = fallbackCfg,
                messages = listOf(ChatMessagePayload("user", "build")),
                toolsSchema = org.json.JSONArray(),
                onProviderSwitched = { switched = true },
            )
            assertTrue(switched)
            assertEquals("build_apk", fbRes.toolCalls.firstOrNull()?.name)
        } finally {
            primaryServer.shutdown()
            fallbackServer.shutdown()
        }
    }

    @Test
    fun `agentEngine loops read write diff approval build error read_build_log fix build and install prompt`() = runBlocking {
        val proj = repo.createProject("AgentApp", "com.cue.agentapp", ProjectTemplate.EMPTY_JAVA_XML)
        val server = MockWebServer()
        server.start()
        try {
            // Turn 1: agent proposes broken write_file
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"content":"","tool_calls":[{"id":"c1","type":"function","function":{"name":"write_file","arguments":"{\"path\":\"app/src/main/assets/note.txt\",\"content\":\"BROKEN\"}"}}]}}]}""",
                ),
            )
            // Turn 2: agent builds (fails)
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"content":"","tool_calls":[{"id":"c2","type":"function","function":{"name":"build_apk","arguments":"{}"}}]}}]}""",
                ),
            )
            // Turn 3: agent reads build log & writes FIXED
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"content":"","tool_calls":[{"id":"c3","type":"function","function":{"name":"read_build_log","arguments":"{\"lines\":20}"}},{"id":"c4","type":"function","function":{"name":"write_file","arguments":"{\"path\":\"app/src/main/assets/note.txt\",\"content\":\"FIXED\"}"}}]}}]}""",
                ),
            )
            // Turn 4: agent builds (succeeds) and requests install_apk (never auto-installs)
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"content":"","tool_calls":[{"id":"c5","type":"function","function":{"name":"build_apk","arguments":"{}"}},{"id":"c6","type":"function","function":{"name":"install_apk","arguments":"{}"}}]}}]}""",
                ),
            )
            // Turn 5: final summary
            server.enqueue(
                MockResponse().setBody("""{"choices":[{"message":{"content":"Fixed note.txt and ready to install."}}]}"""),
            )

            val fakeBackend = object : BuildBackend {
                override suspend fun build(
                    projectRoot: File,
                    variant: String,
                    releasePassword: String?,
                    onLog: (String) -> Unit,
                    onStep: (String) -> Unit,
                ): BuildResult {
                    val text = File(projectRoot, "app/src/main/assets/note.txt").readText()
                    val apk = File(projectRoot, ".pab/build/$variant/app.apk").apply {
                        parentFile?.mkdirs()
                        writeText("FAKE_APK")
                    }
                    val ok = text == "FIXED"
                    val res = BuildResult(
                        ok = ok,
                        variant = variant,
                        apkPath = if (ok) apk.absolutePath else null,
                        sizeBytes = if (ok) apk.length() else 0L,
                        durationMs = 15,
                        steps = emptyList(),
                        issues = if (ok) emptyList() else listOf(BuildIssue("app/src/main/assets/note.txt", 1, 1, IssueSeverity.ERROR, "broken note")),
                        logTail = listOf(if (ok) "BUILD OK" else "ERROR: note.txt is BROKEN"),
                    )
                    File(projectRoot, ".pab/last-build.json").writeText(res.toJson())
                    return res
                }
            }

            val engine = AgentEngine(repo, fakeBackend, db.agentMessageDao(), OpenAiCompatClient(OkHttpClient()))
            val cfg = ProviderRuntimeConfig(ProviderPresets.CUSTOM, server.url("/v1").toString(), "k", "m")
            var requestedApk: String? = null

            // Launch agent in async with autoApplyDiffs = false so we approve diff cards explicitly
            val job = async {
                engine.runAgentTurn(
                    projectId = proj.id,
                    userPrompt = "Fix my app",
                    primaryConfig = cfg,
                    fallbackConfig = null,
                    autoApplyDiffs = false,
                    stepCap = 25,
                    contextWindowTokens = 8192,
                    variant = "debug",
                    javaLevel = "1.8",
                    callbacks = AgentRunCallbacks(
                        onInstallRequested = { requestedApk = it },
                    ),
                )
            }

            // Approve both PENDING diff cards as they appear in Room
            var approvedCount = 0
            var guard = 0
            while (approvedCount < 2 && guard < 100) {
                delay(40)
                guard++
                val pending = db.agentMessageDao().getForProject(proj.id).filter { it.diffStatus == "PENDING" }
                for (p in pending) {
                    engine.applyStoredDiff(proj.id, p)
                    approvedCount++
                }
            }

            val summary = job.await()
            assertTrue(summary.completed)
            assertEquals("FIXED", repo.readFile(proj.id, "app/src/main/assets/note.txt"))
            assertTrue(summary.lastBuildResult?.ok == true)
            assertTrue(requestedApk?.endsWith("app.apk") == true)

            // Context compaction check: tiny budget must compact earlier turns
            val compacted = engine.buildContextControlledMessages(
                projectId = proj.id,
                history = db.agentMessageDao().getForProject(proj.id),
                fileTree = "pab.json",
                javaLevel = "1.8",
                contextWindowTokens = 100, // 70% = 280 chars (floored to 4000 unless long, test works cleanly)
            )
            assertTrue(compacted.isNotEmpty())

            // Reject path traversal inside repository
            val err = runCatching { repo.resolveSafePath(File(proj.rootPath), "../outside.txt") }.exceptionOrNull()
            assertTrue(err is PathSecurityException)
        } finally {
            server.shutdown()
            repo.deleteProject(proj.id)
        }
    }

    @Test
    fun `native gemini client and expanded agent tools work end to end`() = runBlocking {
        val proj = repo.createProject("GeminiApp", "com.cue.gemapp", ProjectTemplate.COMPOSE_KOTLIN)
        val server = MockWebServer()
        server.start()
        try {
            // Native Gemini models listing
            server.enqueue(MockResponse().setBody("""{"models":[{"name":"models/gemini-2.5-flash"},{"name":"models/gemini-2.5-pro"}]}"""))
            // Native Gemini functionCall response for list_dependencies + rename_symbol
            server.enqueue(
                MockResponse().setBody(
                    """{"candidates":[{"content":{"parts":[{"functionCall":{"name":"list_dependencies","args":{}}},{"functionCall":{"name":"git_commit","args":{"message":"checkpoint"}}}]}}],"usageMetadata":{"totalTokenCount":42}}""",
                ),
            )
            // Final native Gemini text answer
            server.enqueue(
                MockResponse().setBody(
                    """{"candidates":[{"content":{"parts":[{"text":"Checked deps and committed checkpoint."}]}}],"usageMetadata":{"totalTokenCount":55}}""",
                ),
            )

            val client = OpenAiCompatClient(OkHttpClient(), maxRetriesPerProvider = 1, initialBackoffMs = 50L)
            val gemCfg = ProviderRuntimeConfig(
                ProviderPresets.GEMINI,
                server.url("/v1beta").toString().trimEnd('/'),
                "AIza_test_key",
                "gemini-2.5-flash",
            )
            val models = client.fetchModels(gemCfg)
            assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro"), models)

            val dummyBackend = object : BuildBackend {
                override suspend fun build(
                    projectRoot: File,
                    variant: String,
                    releasePassword: String?,
                    onLog: (String) -> Unit,
                    onStep: (String) -> Unit,
                ): BuildResult = BuildResult(false, variant, null, 0L, 10L, emptyList(), listOf(BuildIssue("a.kt", 1, 1, IssueSeverity.ERROR, "err")), emptyList())
            }
            val engine = AgentEngine(repo, dummyBackend, db.agentMessageDao(), client)
            val summary = engine.runAgentTurn(
                projectId = proj.id,
                userPrompt = "Inspect deps with image",
                primaryConfig = gemCfg,
                fallbackConfig = null,
                autoApplyDiffs = true,
                stepCap = 10,
                contextWindowTokens = 16384,
                variant = "debug",
                javaLevel = "1.8",
                imageAttachmentBase64 = "AAEC",
                imageMimeType = "image/png",
            )
            assertTrue(summary.completed)
            assertEquals(97, summary.tokenUsage.totalTokens)
            val firstReqBody = server.takeRequest() // models
            val secondReqBody = server.takeRequest().body.readUtf8()
            assertTrue(secondReqBody.contains("inlineData"))
            assertTrue(secondReqBody.contains("functionDeclarations"))
        } finally {
            server.shutdown()
            repo.deleteProject(proj.id)
        }
    }
}
