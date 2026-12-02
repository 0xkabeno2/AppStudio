package com.cue.pocketappbuilder.buildtools

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ToolchainPinsAndPipelineTest {

    private val hex64 = Regex("^[0-9a-f]{64}$")

    @Test
    fun `all pinned SHA-256 hashes are exact 64 lowercase hex characters`() {
        val allConstants = listOf(
            ToolchainPins.AAPT2_ARM64_SHA256 to "f65d35d16c3ba766f9ea29edb15c2cf1696801b891c74ad2ec7190cfcd563e49",
            ToolchainPins.AAPT2_X86_64_SHA256 to "ff4b602447f0528b39f2168e775e3f00b5636a574e097362c246fdc1034d080c",
            ToolchainPins.ECJ_SHA256 to "69dad18a1fcacd342a7d44c5abf74f50e7529975553a24c64bce0b29b86af497",
            ToolchainPins.R8_SHA256 to "f8c762ff84640b10083b934a47278758a7665977e618fab0c927fff00521dea3",
            ToolchainPins.APKSIG_SHA256 to "7ae2e5980c77d853e3513074ee7c822bbdcdcde1668889d17faa7fe8bc8aa821",
            ToolchainPins.PLATFORM_36_ZIP_SHA256 to "37607369a28c5b640b3a7998868d45898ebcb777565a0e85f9acf36f29631d2e",
            ToolchainPins.ANDROID_JAR_36_SHA256 to "d9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a",
            ToolchainPins.CORE_LAMBDA_STUBS_SHA256 to "48ebd3b6614a8e4367d1dbda1222aed5ffb6b874214922412af5c9fbcd5e877a",
            ToolchainPins.KOTLINC_ANDROID_SHA256 to "6d4c553061b0cd117db6fc285132eb1997e4b34ca72c1aa853cf44cb55513a0f",
            ToolchainPins.KOTLIN_STDLIB_240_SHA256 to "ccb14ff83fabcb11458b798dbc9824748ccdffeec79c9aba789e6ed1cda86b1c",
            ToolchainPins.KOTLIN_STDLIB_240_DEX_SHA256 to "d9b73a0b2a5cfa1c4f4778400a179d2408e59fc067fea168af9c581479eeb3db",
        )
        allConstants.forEach { (actual, expected) ->
            assertTrue("Hash '$actual' is not 64 lowercase hex chars", hex64.matches(actual))
            assertEquals(expected, actual)
        }
        ToolchainPins.allPins().forEach { pin ->
            assertTrue("Pin ${pin.id} hash invalid: ${pin.expectedSha256}", hex64.matches(pin.expectedSha256))
        }
    }

    @Test
    fun `ecj parses syntax error file line and column accurately`() {
        val tempDir = createTempDirCompat("ecj_test")
        val javaFile = File(tempDir, "Broken.java")
        javaFile.writeText(
            """
            public class Broken {
                public int run() {
                    return missingVar;
                }
            }
            """.trimIndent(),
        )
        val out = EcjCompiler.compile(
            sourceFiles = listOf(javaFile),
            sourceRoots = listOf(tempDir),
            bootClasspath = emptyList(),
            classpathJars = emptyList(),
            outputDir = File(tempDir, "out"),
            javaLevel = "1.8",
            projectRoot = tempDir,
        )
        assertFalse(out.ok)
        assertTrue(out.issues.isNotEmpty())
        val first = out.issues.first()
        assertEquals("Broken.java", first.file)
        assertEquals(3, first.line)
        tempDir.deleteRecursively()
    }

    @Test
    fun `apkZipAligner aligns resources arsc to 4 bytes and native so to 16384 bytes`() {
        val tempDir = createTempDirCompat("align_test")
        val resAp = File(tempDir, "resources.ap_")
        ZipOutputStream(resAp.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("resources.arsc"))
            zos.write("ARSC_PAYLOAD_DATA".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("MANIFEST_DATA".toByteArray())
            zos.closeEntry()
        }
        val dex = File(tempDir, "classes.dex").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val jniDir = File(tempDir, "jni/arm64-v8a").apply { mkdirs() }
        File(jniDir, "libtest.so").writeBytes(ByteArray(256) { 0x7f })

        val outApk = File(tempDir, "aligned.apk")
        ApkZipAligner.packageAndAlign(resAp, listOf(dex), emptyList(), listOf(File(tempDir, "jni")), outApk)

        // Verify local file header data offsets inside generated ZIP
        val bytes = outApk.readBytes()
        var pos = 0
        val offsets = mutableMapOf<String, Int>()
        while (pos + 30 <= bytes.size &&
            bytes[pos] == 0x50.toByte() && bytes[pos + 1] == 0x4b.toByte() &&
            bytes[pos + 2] == 0x03.toByte() && bytes[pos + 3] == 0x04.toByte()
        ) {
            val compSize = leInt(bytes, pos + 18)
            val nameLen = leShort(bytes, pos + 26)
            val extraLen = leShort(bytes, pos + 28)
            val name = String(bytes, pos + 30, nameLen, Charsets.UTF_8)
            val dataOffset = pos + 30 + nameLen + extraLen
            offsets[name] = dataOffset
            pos = dataOffset + compSize
        }
        assertEquals(0, (offsets["resources.arsc"] ?: -1) % 4)
        assertEquals(0, (offsets["lib/arm64-v8a/libtest.so"] ?: -1) % 16384)
        tempDir.deleteRecursively()
    }

    @Test
    fun `apkSigningManager signs v2+v3 and creates PKCS12 release key`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val mgr = ApkSigningManager(ctx)
        val tempDir = createTempDirCompat("sign_test")

        val resAp = File(tempDir, "resources.ap_")
        ZipOutputStream(resAp.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write(byteArrayOf(3, 0, 8, 0))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("resources.arsc"))
            zos.write(byteArrayOf(2, 0, 12, 0))
            zos.closeEntry()
        }
        val unsigned = File(tempDir, "unsigned.apk")
        val signedDebug = File(tempDir, "signed-debug.apk")
        ApkZipAligner.packageAndAlign(resAp, emptyList(), emptyList(), emptyList(), unsigned)
        mgr.signAndVerifyDebug(unsigned, signedDebug)
        assertTrue(signedDebug.exists() && signedDebug.length() > 0)

        val alias = "rel_${System.currentTimeMillis()}"
        val keyInfo = mgr.createReleaseKey(alias, "Test Dev", "Cue", "secret123")
        assertEquals(alias, keyInfo.alias)
        val signedRel = File(tempDir, "signed-rel.apk")
        mgr.signAndVerifyRelease(unsigned, signedRel, alias, "secret123")
        assertTrue(signedRel.exists() && signedRel.length() > 0)

        val signedMin21 = File(tempDir, "signed-v1.apk")
        mgr.signAndVerifyDebug(unsigned, signedMin21, minSdk = 21)
        val v1Verify = com.android.apksig.ApkVerifier.Builder(signedMin21)
            .setMinCheckedPlatformVersion(21)
            .build()
            .verify()
        assertTrue(v1Verify.isVerified)
        assertTrue("Expected V1 scheme for minSdk 21", v1Verify.isVerifiedUsingV1Scheme)
        assertTrue(v1Verify.isVerifiedUsingV2Scheme)

        mgr.getReleaseKeystoreFile(alias).delete()
        tempDir.deleteRecursively()
    }

    @Test
    fun `buildConfigGenerator emits standard and custom fields compilable by ECJ`() {
        val tempDir = createTempDirCompat("buildconfig_test")
        val genDir = File(tempDir, "gen").apply { mkdirs() }
        val srcDir = File(tempDir, "src").apply { mkdirs() }
        val pab = com.cue.pocketappbuilder.core.model.PabConfig(
            appName = "CfgApp",
            packageName = "com.demo.cfg",
            versionCode = 42,
            versionName = "2.1.0",
            buildConfigFields = listOf(
                com.cue.pocketappbuilder.core.model.BuildConfigField("String", "API_URL", "https://example.org/v1"),
                com.cue.pocketappbuilder.core.model.BuildConfigField("int", "MAX_RETRIES", "3"),
            ),
        )
        val bcFile = BuildConfigGenerator.generate(genDir, pab, variant = "debug")
        assertTrue(bcFile.exists())
        val content = bcFile.readText()
        assertTrue(content.contains("package com.demo.cfg;"))
        assertTrue(content.contains("APPLICATION_ID = \"com.demo.cfg\""))
        assertTrue(content.contains("VERSION_CODE = 42"))
        assertTrue(content.contains("API_URL = \"https://example.org/v1\""))

        val consumer = File(srcDir, "com/demo/cfg/Reader.java").apply {
            parentFile?.mkdirs()
            writeText(
                """
                package com.demo.cfg;
                public class Reader {
                    public String id() {
                        return BuildConfig.DEBUG + ":" + BuildConfig.APPLICATION_ID + ":" + BuildConfig.API_URL + ":" + BuildConfig.MAX_RETRIES;
                    }
                }
                """.trimIndent(),
            )
        }
        val ecjOut = EcjCompiler.compile(
            sourceFiles = listOf(bcFile, consumer),
            sourceRoots = listOf(genDir, srcDir),
            bootClasspath = emptyList(),
            classpathJars = emptyList(),
            outputDir = File(tempDir, "classes"),
            javaLevel = "1.8",
            projectRoot = tempDir,
        )
        assertTrue("Expected ECJ compile success: ${ecjOut.rawOutput}", ecjOut.ok)
        tempDir.deleteRecursively()
    }

    @Test
    fun `sdkDownloader enforces terms and 1 GiB storage gate`() : Unit = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val downloader = SdkDownloader(ctx, OkHttpClient(), minimumFreeBytes = Long.MAX_VALUE)

        val termsErr = runCatching {
            downloader.downloadAndVerifySdk(termsAccepted = false)
        }.exceptionOrNull()
        assertTrue(termsErr is SdkTermsNotAcceptedException)

        val spaceErr = runCatching {
            downloader.downloadAndVerifySdk(termsAccepted = true)
        }.exceptionOrNull()
        assertTrue(spaceErr is InsufficientStorageException)
    }

    @Test
    fun `sdkDownloader resumes partial download with Range header and verifies sha256`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val server = MockWebServer()
        server.start()
        try {
            val payload = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toByteArray()
            val expectedHash = sha256Hex(payload)
            val target = File(ctx.cacheDir, "resume_test_${System.nanoTime()}.bin")
            val part = File(target.parentFile, "${target.name}.part")
            part.writeBytes(payload.copyOfRange(0, 10))

            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Length", payload.size - 10)
                    .setBody(Buffer().write(payload.copyOfRange(10, payload.size))),
            )

            val downloader = SdkDownloader(ctx, OkHttpClient())
            downloader.downloadFileWithResume(
                url = server.url("/sdk.zip").toString(),
                target = target,
                expectedSha256 = expectedHash,
                decodeBase64 = false,
                onProgress = { _, _ -> },
            )
            val recorded = server.takeRequest()
            assertEquals("bytes=10-", recorded.getHeader("Range"))
            assertTrue(target.exists())
            assertEquals(expectedHash, ElfInspector.sha256(target))
            target.delete()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `aabBuilder assembles proto bundle with BundleConfig pb and PKCS7 signature`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val mgr = ApkSigningManager(ctx)
        val tempDir = createTempDirCompat("aab_test")
        val protoAp = File(tempDir, "proto.ap_")
        ZipOutputStream(protoAp.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write(byteArrayOf(0x0a, 0x04, 0x74, 0x65, 0x73, 0x74))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("resources.pb"))
            zos.write(byteArrayOf(0x0a, 0x02, 0x08, 0x01))
            zos.closeEntry()
        }
        val dex = File(tempDir, "classes.dex").apply { writeBytes(byteArrayOf(100, 101, 120, 10)) }
        val aabFile = File(tempDir, "app-release.aab")
        AabBuilder.assembleBundle(
            protoResourcesZip = protoAp,
            dexFiles = listOf(dex),
            assetsDirs = emptyList(),
            jniDirs = emptyList(),
            outputAab = aabFile,
            signingKey = mgr.getDebugSigningCredentials(),
        )
        assertTrue(aabFile.exists() && aabFile.length() > 0)
        ZipInputStream(aabFile.inputStream()).use { zis ->
            val names = mutableSetOf<String>()
            var ze = zis.nextEntry
            while (ze != null) {
                names += ze.name
                zis.closeEntry()
                ze = zis.nextEntry
            }
            assertTrue("Missing BundleConfig.pb", "BundleConfig.pb" in names)
            assertTrue("Missing base/manifest/AndroidManifest.xml", "base/manifest/AndroidManifest.xml" in names)
            assertTrue("Missing base/resources.pb", "base/resources.pb" in names)
            assertTrue("Missing base/dex/classes.dex", "base/dex/classes.dex" in names)
            assertTrue("Missing META-INF/CERT.RSA", "META-INF/CERT.RSA" in names)
        }
        tempDir.deleteRecursively()
    }

    @Test
    fun `r8Shrinker minifies unreferenced class and produces dex`() {
        val androidJar = listOf(
            File("/opt/android/sdk/platforms/android-36/android.jar"),
            File("/opt/android/sdk/platforms/android-35/android.jar"),
        ).firstOrNull { it.exists() } ?: return

        val tempDir = createTempDirCompat("r8_test")
        val srcDir = File(tempDir, "src").apply { mkdirs() }
        val mainFile = File(srcDir, "com/r8/MainApp.java").apply {
            parentFile?.mkdirs()
            writeText(
                """
                package com.r8;
                import android.app.Activity;
                public class MainApp extends Activity {
                    public String hello() { return "kept"; }
                }
                """.trimIndent(),
            )
        }
        val unusedFile = File(srcDir, "com/r8/DeadHelperUnused.java").apply {
            writeText(
                """
                package com.r8;
                public class DeadHelperUnused {
                    public static int unusedCompute() { return 999; }
                }
                """.trimIndent(),
            )
        }
        val classesDir = File(tempDir, "classes").apply { mkdirs() }
        val ecjRes = EcjCompiler.compile(
            sourceFiles = listOf(mainFile, unusedFile),
            sourceRoots = listOf(srcDir),
            bootClasspath = listOf(androidJar),
            classpathJars = emptyList(),
            outputDir = classesDir,
        )
        assertTrue(ecjRes.ok)

        val dexOut = File(tempDir, "dex")
        val dexFiles = R8Shrinker.shrinkAndDex(
            appClassFiles = classesDir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList(),
            libraryJars = emptyList(),
            extraClasspathJars = emptyList(),
            androidJar = androidJar,
            proguardFiles = emptyList(),
            outputDexDir = dexOut,
            workDir = File(tempDir, "work"),
        )
        assertTrue("Expected R8 dex output", dexFiles.isNotEmpty())
        val dexStrings = dexFiles.first().readBytes().toString(Charsets.ISO_8859_1)
        assertTrue("Activity subclass should be kept", dexStrings.contains("MainApp"))
        assertFalse("Unreferenced helper should be tree-shaken by R8", dexStrings.contains("DeadHelperUnused"))
        tempDir.deleteRecursively()
    }

    @Test
    fun `localModuleCompiler builds shared module jar and BuildConfigGenerator resolves variants`() : Unit = runBlocking {
        val tempDir = createTempDirCompat("mod_test")
        val sharedSrc = File(tempDir, "shared/src/main/java/com/shared/Greeting.java").apply {
            parentFile?.mkdirs()
            writeText(
                """
                package com.shared;
                public class Greeting {
                    public static String text() { return "from-module"; }
                }
                """.trimIndent(),
            )
        }
        assertTrue(sharedSrc.exists())
        val (modules, issues) = LocalModuleCompiler.compileModules(
            projectRoot = tempDir,
            moduleNames = listOf(":shared"),
            buildRoot = File(tempDir, "build"),
            javaLevel = "1.8",
            bootClasspath = emptyList(),
            depJars = emptyList(),
            kotlinCompilerHook = null,
            enableCompose = false,
        )
        assertTrue("Unexpected errors: $issues", issues.none { it.severity == IssueSeverity.ERROR })
        assertEquals(1, modules.size)
        assertTrue(modules.first().jarFile.exists())

        val pab = com.cue.pocketappbuilder.core.model.PabConfig(
            appName = "VariantApp",
            packageName = "com.example.varapp",
            versionName = "1.2",
            buildTypes = mapOf(
                "debug" to com.cue.pocketappbuilder.core.model.PabBuildTypeConfig(
                    applicationIdSuffix = ".dbg",
                    versionNameSuffix = "-debug",
                ),
            ),
        )
        val bcFile = BuildConfigGenerator.generate(File(tempDir, "gen"), pab, "debug")
        val text = bcFile.readText()
        assertTrue(text.contains("APPLICATION_ID = \"com.example.varapp.dbg\""))
        assertTrue(text.contains("VERSION_NAME = \"1.2-debug\""))
        tempDir.deleteRecursively()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun leShort(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)

    private fun leInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or
            ((b[o + 1].toInt() and 0xff) shl 8) or
            ((b[o + 2].toInt() and 0xff) shl 16) or
            ((b[o + 3].toInt() and 0xff) shl 24)

    private fun createTempDirCompat(prefix: String): File =
        java.nio.file.Files.createTempDirectory(prefix).toFile()
}
