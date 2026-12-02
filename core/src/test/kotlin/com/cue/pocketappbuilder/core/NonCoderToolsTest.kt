package com.cue.pocketappbuilder.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.cue.pocketappbuilder.core.cache.CacheHygieneManager
import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.core.noncoder.AiQuotaTracker
import com.cue.pocketappbuilder.core.noncoder.AppRecipeCatalog
import com.cue.pocketappbuilder.core.noncoder.FeatureBlocksCatalog
import com.cue.pocketappbuilder.core.noncoder.IconAndResourceTools
import com.cue.pocketappbuilder.core.noncoder.PlainErrorExplainer
import com.cue.pocketappbuilder.core.noncoder.PublishChecklistChecker
import com.cue.pocketappbuilder.core.noncoder.ScreenBlock
import com.cue.pocketappbuilder.core.noncoder.ScreenBlockType
import com.cue.pocketappbuilder.core.noncoder.SmartPermissionsHelper
import com.cue.pocketappbuilder.core.noncoder.StringResEntry
import com.cue.pocketappbuilder.core.noncoder.UndoSnapshotManager
import com.cue.pocketappbuilder.core.noncoder.VisualScreenBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NonCoderToolsTest {

    @Test
    fun `all 10 app recipes generate valid layouts and activities`() {
        assertEquals(10, AppRecipeCatalog.recipes.size)
        for (recipe in AppRecipeCatalog.recipes) {
            val files = AppRecipeCatalog.buildRecipeFiles(
                recipeId = recipe.id,
                appName = recipe.title,
                packageName = "dev.cue.${recipe.defaultPackageSuffix}",
                uiStyle = "miuix",
            )
            assertTrue("Missing pab.json for ${recipe.id}", "pab.json" in files)
            assertTrue("Missing activity_main.xml for ${recipe.id}", "app/src/main/res/layout/activity_main.xml" in files)
            val mainJava = files.keys.firstOrNull { it.endsWith("MainActivity.java") }
            assertTrue("Missing MainActivity.java for ${recipe.id}", mainJava != null)
        }
    }

    @Test
    fun `visual screen builder round-trips blocks and xml`() {
        val blocks = listOf(
            ScreenBlock(type = ScreenBlockType.TITLE, text = "My Screen"),
            ScreenBlock(type = ScreenBlockType.INPUT, text = "Enter email"),
            ScreenBlock(type = ScreenBlockType.BUTTON, text = "Continue"),
        )
        val xml = VisualScreenBuilder.generateLayoutXml(blocks, "material_you")
        assertTrue(xml.contains("My Screen"))
        assertTrue(xml.contains("Continue"))
        val parsed = VisualScreenBuilder.parseLayoutXml(xml)
        assertEquals(3, parsed.size)
        assertEquals(ScreenBlockType.TITLE, parsed[0].type)
        assertEquals(ScreenBlockType.INPUT, parsed[1].type)
        assertEquals(ScreenBlockType.BUTTON, parsed[2].type)
    }

    @Test
    fun `undo snapshot manager creates unified diff and restores previous content`() {
        val root = Files.createTempDirectory("snap_test").toFile()
        try {
            val mainFile = File(root, "app/src/main/java/dev/cue/App.java").apply { parentFile?.mkdirs() }
            mainFile.writeText("class App { int x = 1; }\n")
            val snap = UndoSnapshotManager.createSnapshot(root, "initial")

            mainFile.writeText("class App { int x = 99; }\n")
            val diff = UndoSnapshotManager.unifiedDiffForFile(root, snap.id, "app/src/main/java/dev/cue/App.java")
            assertTrue(diff.contains("-class App { int x = 1; }"))
            assertTrue(diff.contains("+class App { int x = 99; }"))

            UndoSnapshotManager.restoreSnapshot(root, snap.id)
            assertEquals("class App { int x = 1; }\n", mainFile.readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `plain error explainer, smart permissions, svg converter, publish checklist and cache hygiene work`() {
        val root = Files.createTempDirectory("noncoder_suite").toFile()
        try {
            val explained = PlainErrorExplainer.explainCompilerMessage(
                "MainActivity.java",
                12,
                "cannot find symbol: class OkHttpClient",
            )
            assertTrue(explained.title.contains("OkHttpClient"))
            assertTrue(explained.aiFixPrompt.contains("MainActivity.java:12"))

            val crashExplained = PlainErrorExplainer.explainRuntimeCrash("java.lang.NetworkOnMainThreadException: foo")
            assertTrue(crashExplained.title.contains("UI Thread"))

            val manifest = File(root, "app/src/main/AndroidManifest.xml").apply { parentFile?.mkdirs() }
            manifest.writeText("<manifest package=\"dev.cue.app\"><application /></manifest>")
            FeatureBlocksCatalog.applyFeatureBlock(root, "dev.cue.app", "kotlin", "haptics")
            FeatureBlocksCatalog.applyFeatureBlock(root, "dev.cue.app", "java", "local_storage")
            assertTrue(manifest.readText().contains("android.permission.VIBRATE"))

            val findings = SmartPermissionsHelper.auditProject(root)
            assertFalse(findings.any { it.isProhibitedBroadStorage })

            IconAndResourceTools.applyAdaptiveIconAndSplash(root, "#0B1120", "#38BDF8", "spark")
            assertTrue(File(root, "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml").readText().contains("<monochrome"))
            assertTrue(File(root, "app/src/main/res/values-v31/themes.xml").exists())

            val vectorXml = IconAndResourceTools.convertSvgToVectorXml(
                """<svg viewBox="0 0 24 24"><path fill="#FF0000" d="M0,0L24,24"/></svg>""",
            )
            assertTrue(vectorXml.contains("<vector") && vectorXml.contains("M0,0L24,24"))

            val stringsXml = IconAndResourceTools.buildStringsXml(listOf(StringResEntry("app_name", "Habit Hero")))
            assertEquals("Habit Hero", IconAndResourceTools.parseStringsXml(stringsXml).first().value)

            IconAndResourceTools.injectAboutAndLicenses(root, "dev.cue.app", "Habit Hero")
            val pab = PabConfig(
                appName = "Habit Hero",
                packageName = "dev.cue.habithero",
                targetSdk = 35,
                releaseKeyAlias = "upload",
                minifyEnabled = true,
            )
            val report = PublishChecklistChecker.evaluate(root, pab)
            assertTrue("Expected checklist pass: ${report.items}", report.allPassed)

            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val quota = AiQuotaTracker(ctx)
            quota.reset("groq")
            quota.recordCall("groq")
            assertEquals(1, quota.getCalls("groq"))

            val fakeCache = File(root, "maven-cache/old.jar").apply { parentFile?.mkdirs() }
            fakeCache.writeBytes(ByteArray(2 * 1024 * 1024))
            val inspectBefore = CacheHygieneManager.inspect(root)
            assertTrue(inspectBefore.mavenBytes >= 2 * 1024 * 1024)
            val prune = CacheHygieneManager.enforceCap(root, capMb = 1)
            assertTrue(prune.freedBytes > 0)
        } finally {
            root.deleteRecursively()
        }
    }
}
