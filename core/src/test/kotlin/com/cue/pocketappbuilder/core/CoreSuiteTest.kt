package com.cue.pocketappbuilder.core

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cue.pocketappbuilder.core.crash.CrashReportStore
import com.cue.pocketappbuilder.core.model.ProjectTemplate
import com.cue.pocketappbuilder.core.security.HostAllowlistRegistry
import com.cue.pocketappbuilder.core.security.InMemoryAesGcmCipher
import com.cue.pocketappbuilder.core.security.KeystoreSecretStore
import com.cue.pocketappbuilder.core.security.NetworkAllowlistInterceptor
import com.cue.pocketappbuilder.core.settings.SettingsStore
import com.cue.pocketappbuilder.core.settings.ThemeMode
import com.cue.pocketappbuilder.core.settings.UiStyle
import com.cue.pocketappbuilder.core.storage.FileTooLargeException
import com.cue.pocketappbuilder.core.storage.PathSecurityException
import com.cue.pocketappbuilder.core.storage.ProjectRepository
import com.cue.pocketappbuilder.core.storage.StudioDatabase
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoreSuiteTest {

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
    fun `all 5 templates scaffold required files and WebView defaults JS off`() = runBlocking {
        assertEquals(5, ProjectTemplate.entries.size)
        for (tpl in ProjectTemplate.entries) {
            val summary = repo.createProject("App_${tpl.id}", "com.cue.${tpl.id}", tpl, "1.8")
            val tree = repo.listFileTree(summary.id).map { it.relativePath }.toSet()
            assertTrue("Missing pab.json for ${tpl.id}", "pab.json" in tree)
            assertTrue("Missing gradle/libs.versions.toml for ${tpl.id}", "gradle/libs.versions.toml" in tree)
            assertTrue("Missing settings.gradle.kts for ${tpl.id}", "settings.gradle.kts" in tree)
            assertTrue("Missing build.gradle.kts for ${tpl.id}", "build.gradle.kts" in tree)
            assertTrue("Missing app/build.gradle.kts for ${tpl.id}", "app/build.gradle.kts" in tree)
            assertTrue("Missing AndroidManifest.xml for ${tpl.id}", "app/src/main/AndroidManifest.xml" in tree)

            if (tpl == ProjectTemplate.WEBVIEW_JAVA) {
                val mainJava = repo.readFile(summary.id, "app/src/main/java/com/cue/${tpl.id}/MainActivity.java")
                assertTrue("WebView JS must default to false", mainJava.contains("setJavaScriptEnabled(false)"))
            }
            if (tpl == ProjectTemplate.COMPOSE_KOTLIN) {
                val pab = repo.readPabConfig(summary.id)
                assertTrue("Compose template must enableCompose", pab.enableCompose)
                assertTrue(pab.deps.any { it.contains("androidx.compose") })
            }
            repo.deleteProject(summary.id)
        }
    }

    @Test
    fun `repository rejects traversal absolute paths and 1MiB oversized writes`() = runBlocking {
        val proj = repo.createProject("SecTest", "com.cue.sectest", ProjectTemplate.EMPTY_JAVA_XML)
        val traversalErr = runCatching { repo.readFile(proj.id, "../outside.txt") }.exceptionOrNull()
        assertTrue(traversalErr is PathSecurityException)

        val absErr = runCatching { repo.writeFile(proj.id, "/etc/passwd", "x") }.exceptionOrNull()
        assertTrue(absErr is PathSecurityException)

        val huge = "A".repeat((ProjectRepository.MAX_EDITOR_FILE_BYTES + 16).toInt())
        val sizeErr = runCatching { repo.writeFile(proj.id, "app/src/main/assets/big.txt", huge) }.exceptionOrNull()
        assertTrue(sizeErr is FileTooLargeException)

        // 50 repeated atomic file edits and listings remain stable
        repeat(50) { idx ->
            repo.writeFile(proj.id, "app/src/main/assets/counter.txt", "step=$idx")
            assertEquals("step=$idx", repo.readFile(proj.id, "app/src/main/assets/counter.txt"))
        }
        repo.deleteProject(proj.id)
    }

    @Test
    fun `zip export strips keystores and build cache and import blocks zip slip`() = runBlocking {
        val proj = repo.createProject("ZipTest", "com.cue.ziptest", ProjectTemplate.EMPTY_JAVA_XML)
        val root = File(proj.rootPath)
        File(root, "secret.jks").writeText("FAKE_JKS")
        File(root, "key.p12").writeText("FAKE_P12")
        File(root, ".pab/cache.txt").apply { parentFile?.mkdirs(); writeText("CACHE") }

        val exportedZip = File(ctx.cacheDir, "export_test.zip")
        repo.exportProjectZip(proj.id, exportedZip)
        ZipFile(exportedZip).use { z ->
            val names = z.entries().toList().map { it.name }
            assertFalse(names.any { it.endsWith(".jks") || it.endsWith(".p12") || it.startsWith(".pab") })
            assertTrue("pab.json" in names)
        }
        exportedZip.delete()

        val evilZipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("../../evil.txt"))
                zos.write("pwn".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        val zipErr = runCatching { repo.importProjectZip(ByteArrayInputStream(evilZipBytes)) }.exceptionOrNull()
        assertTrue(zipErr is PathSecurityException)
        repo.deleteProject(proj.id)
    }

    @Test
    fun `keystore secret store binds ciphertext to secret name AAD`() {
        val cipher = InMemoryAesGcmCipher()
        val store = KeystoreSecretStore(ctx, cipher)
        store.putSecret("ai_key_groq", "gsk_test_secret_123456")
        assertEquals("gsk_test_secret_123456", store.getSecret("ai_key_groq"))

        val (iv, ct) = cipher.encrypt("ai_key_groq", "secret-val".toByteArray())
        val wrongAad = runCatching { cipher.decrypt("ai_key_openrouter", iv, ct) }.exceptionOrNull()
        assertTrue(wrongAad is AEADBadTagException)
        store.deleteSecret("ai_key_groq")
        assertFalse(store.hasSecret("ai_key_groq"))
    }

    @Test
    fun `network interceptor blocks insecure http and non-allowlisted domains`() {
        val registry = HostAllowlistRegistry()
        val client = OkHttpClient.Builder()
            .addInterceptor(NetworkAllowlistInterceptor(registry))
            .build()

        val httpErr = runCatching {
            client.newCall(Request.Builder().url("http://repo1.maven.org/maven2/foo").build()).execute()
        }.exceptionOrNull()
        assertTrue(httpErr is SecurityException)

        val evilErr = runCatching {
            client.newCall(Request.Builder().url("https://untrusted.example.org/data").build()).execute()
        }.exceptionOrNull()
        assertTrue(evilErr is SecurityException)

        assertTrue(registry.isHostAllowed("dl.google.com"))
        assertTrue(registry.isHostAllowed("repo1.maven.org"))
        assertTrue(registry.isHostAllowed("api.groq.com"))
        registry.allowAiProviderBaseUrl("https://my-custom-llm.example.net/v1")
        assertTrue(registry.isHostAllowed("my-custom-llm.example.net"))
    }

    @Test
    fun `crash report store persists interrupted run and redacts secrets`() {
        val store = CrashReportStore(ctx, "0.3.0", 8)
        store.deleteLastReport()
        store.markRunStep("build", "ecj_compile", "Bearer sk-abcdefghij1234567890")
        val report = store.checkInterruptedRunOnStartup()
        assertNotNull(report)
        assertTrue(report!!.reason.contains("Interrupted build"))
        assertTrue(report.content.contains("Last Durable Step: build: ecj_compile"))
        assertFalse(report.content.contains("sk-abcdefghij1234567890"))
        assertTrue(report.content.contains("[REDACTED]"))
        store.deleteLastReport()
    }

    @Test
    fun `settings store persists ui style theme mode and studio mode`() = runBlocking {
        val store = SettingsStore(ctx)
        assertEquals(UiStyle.MATERIAL_YOU, store.current().uiStyle)
        assertEquals(UiStyle.MATERIAL_YOU, UiStyle.fromId("material_expressive"))
        store.setUiStyle(UiStyle.MIUIX)
        store.setThemeMode(ThemeMode.DARK)
        store.setStudioMode(com.cue.pocketappbuilder.core.settings.StudioMode.STARTER)
        store.setPlanApprovalMode(true)
        store.setCacheLimitMb(1024)
        val updated = store.current()
        assertEquals(UiStyle.MIUIX, updated.uiStyle)
        assertEquals(ThemeMode.DARK, updated.themeMode)
        assertEquals(com.cue.pocketappbuilder.core.settings.StudioMode.STARTER, updated.studioMode)
        assertTrue(updated.planApprovalMode)
        assertEquals(1024, updated.cacheLimitMb)
        store.setUiStyle(UiStyle.MATERIAL_YOU)
        store.setThemeMode(ThemeMode.LIGHT)
        store.setStudioMode(com.cue.pocketappbuilder.core.settings.StudioMode.ADVANCED)
        store.setPlanApprovalMode(false)
    }

    @Test
    fun `pabConfig parses repos and buildConfigFields and allowlist accepts jitpack and custom repos`() {
        val json = """
            {
              "appName": "CustomRepoApp",
              "packageName": "com.example.custom",
              "repos": [
                "https://dl.google.com/dl/android/maven2/",
                "https://repo1.maven.org/maven2/",
                "https://jitpack.io/",
                "https://maven.pkg.jetbrains.space/public/p/compose/dev/"
              ],
              "buildConfigFields": [
                { "type": "String", "name": "API_BASE", "value": "https://api.example.com" },
                { "type": "boolean", "name": "ENABLE_LOGS", "value": "true" }
              ]
            }
        """.trimIndent()
        val parsed = com.cue.pocketappbuilder.core.model.PabConfig.fromJson(json)
        assertEquals(4, parsed.repos.size)
        assertTrue(com.cue.pocketappbuilder.core.model.PabConfig.JITPACK_REPO in parsed.repos)
        assertEquals(2, parsed.buildConfigFields.size)
        assertEquals("API_BASE", parsed.buildConfigFields[0].name)

        val roundTripped = com.cue.pocketappbuilder.core.model.PabConfig.fromJson(parsed.toJson())
        assertEquals(parsed, roundTripped)

        val registry = HostAllowlistRegistry()
        assertTrue(registry.isHostAllowed("jitpack.io"))
        registry.allowMavenRepositoryUrls(parsed.repos)
        assertTrue(registry.isHostAllowed("maven.pkg.jetbrains.space"))
    }

    @Test
    fun `gradleProjectSync imports version catalog and exports bidirectionally`() {
        val dir = java.nio.file.Files.createTempDirectory("gradle_sync_test").toFile()
        try {
            val pab = com.cue.pocketappbuilder.core.model.PabConfig(
                appName = "Sync Demo",
                packageName = "com.example.syncdemo",
                minSdk = 26,
                targetSdk = 35,
                versionCode = 3,
                versionName = "1.4.0",
                javaLevel = "1.8",
                language = "kotlin",
                deps = listOf("com.squareup.okhttp3:okhttp:4.12.0"),
                minifyEnabled = true,
                enableCompose = true,
                modules = listOf(":shared"),
            )
            com.cue.pocketappbuilder.core.gradle.GradleProjectSync.exportToGradle(dir, pab)
            val toml = File(dir, "gradle/libs.versions.toml").readText()
            assertTrue(toml.contains("okhttp"))
            val catalog = com.cue.pocketappbuilder.core.gradle.GradleProjectSync.parseVersionCatalog(toml)
            assertTrue(catalog.values.contains("com.squareup.okhttp3:okhttp:4.12.0"))

            val imported = com.cue.pocketappbuilder.core.gradle.GradleProjectSync.importFromGradle(dir)
            assertNotNull(imported)
            assertEquals("com.example.syncdemo", imported!!.packageName)
            assertTrue(imported.minifyEnabled)
            assertTrue(imported.enableCompose)
            assertTrue("com.squareup.okhttp3:okhttp:4.12.0" in imported.deps)
            assertTrue(":shared" in imported.modules)
        } finally {
            dir.deleteRecursively()
        }
    }
}
