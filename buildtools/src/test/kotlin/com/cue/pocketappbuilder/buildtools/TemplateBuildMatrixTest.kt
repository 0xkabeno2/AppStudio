package com.cue.pocketappbuilder.buildtools

import com.cue.pocketappbuilder.core.gradle.GradleProjectSync
import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.core.model.ProjectTemplate
import com.cue.pocketappbuilder.core.templates.ProjectTemplateFactory
import com.cue.pocketappbuilder.deps.SimpleManifestMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TemplateBuildMatrixTest {

    @Test
    fun `all 5 templates across material_you and miuix styles sync merge manifests and generate BuildConfig`() {
        val rootParent = Files.createTempDirectory("template_matrix").toFile()
        try {
            val styles = listOf("material_you", "miuix")
            for (tpl in ProjectTemplate.entries) {
                for (style in styles) {
                    val projectDir = File(rootParent, "${tpl.id}_$style").apply { mkdirs() }
                    val pkg = "dev.matrix.${tpl.id.replace('_', '.')}"
                    val files = ProjectTemplateFactory.buildFiles(
                        template = tpl,
                        appName = "Matrix ${tpl.title}",
                        packageName = pkg,
                        javaLevel = "1.8",
                        uiStyle = style,
                    )
                    files.forEach { (rel, text) ->
                        File(projectDir, rel).apply {
                            parentFile?.mkdirs()
                            writeText(text)
                        }
                    }

                    val pab = PabConfig.fromJson(File(projectDir, "pab.json").readText())
                    val imported = GradleProjectSync.importFromGradle(projectDir)
                    assertNotNull("Gradle sync failed for ${tpl.id}/$style", imported)

                    val variant = pab.resolveVariant("debug")
                    val mergedFile = SimpleManifestMerger.merge(
                        appManifestFile = File(projectDir, "app/src/main/AndroidManifest.xml"),
                        libraryManifests = emptyList(),
                        applicationId = variant.effectiveApplicationId,
                        outputFile = File(projectDir, ".pab/merged/AndroidManifest.xml").apply { parentFile?.mkdirs() },
                        minSdkVersion = pab.minSdk,
                        targetSdkVersion = pab.targetSdk,
                        manifestPlaceholders = variant.manifestPlaceholders,
                    )
                    assertTrue(mergedFile.readText().contains(variant.effectiveApplicationId))

                    val genDir = File(projectDir, ".pab/gen")
                    val bc = BuildConfigGenerator.generate(genDir, pab, "debug")
                    assertTrue(bc.exists())
                    assertTrue(bc.readText().contains("APPLICATION_ID"))
                }
            }
        } finally {
            rootParent.deleteRecursively()
        }
    }

    @Test
    fun `jar symbol indexer indexes class entries and suggests imports`() {
        val tmpJar = File.createTempFile("idx_test", ".jar")
        try {
            ZipOutputStream(tmpJar.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("android/widget/Toast.class"))
                zos.write(byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte()))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("com/squareup/okhttp3/OkHttpClient.class"))
                zos.write(byteArrayOf(1, 2, 3))
                zos.closeEntry()
            }
            val index = JarSymbolIndexer.indexJars(listOf(tmpJar))
            assertEquals(listOf("android.widget.Toast"), JarSymbolIndexer.suggestImports("Toast", index))
            assertTrue("com.squareup.okhttp3.OkHttpClient" in JarSymbolIndexer.completePrefix("OkHttp", index))
        } finally {
            tmpJar.delete()
        }
    }
}
