package com.cue.pocketappbuilder.buildtools

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class CheckStageResult(
    val stageNumber: Int,
    val title: String,
    val passed: Boolean,
    val durationMs: Long,
    val detail: String,
)

data class SelfCheckReport(
    val allPassed: Boolean,
    val stages: List<CheckStageResult>,
    val detectedJavaLevel: String?,
    val javaLevelMatrix: Map<String, Boolean>,
)

class ToolchainSelfCheck(
    private val context: Context,
    private val sdkDownloader: SdkDownloader,
    private val signingManager: ApkSigningManager,
    private val kotlinCompilerHook: KotlinCompilerHook? = null,
) {
    fun getAapt2Executable(): File =
        File(context.applicationInfo.nativeLibraryDir, "libaapt2.so")

    suspend fun runAllStages(
        onStageUpdate: (CheckStageResult) -> Unit = {},
    ): SelfCheckReport = withContext(Dispatchers.IO) {
        val stages = mutableListOf<CheckStageResult>()
        val workDir = File(context.cacheDir, "toolchain_self_check").apply {
            deleteRecursively()
            mkdirs()
        }

        fun record(num: Int, title: String, startMs: Long, ok: Boolean, detail: String): CheckStageResult {
            val res = CheckStageResult(num, title, ok, System.currentTimeMillis() - startMs, detail)
            stages += res
            onStageUpdate(res)
            return res
        }

        // Stage 1: Page size + aapt2 ELF LOAD alignment + aapt2 version
        val aapt2 = getAapt2Executable()
        val s1Start = System.currentTimeMillis()
        val elf = ElfInspector.inspectAapt2(aapt2)
        if (!elf.aapt2Exists || !elf.isCompatible) {
            record(1, "Page size & aapt2 ELF alignment", s1Start, false, elf.diagnosticMessage)
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        val verOut = runCatching { runProcess(listOf(aapt2.absolutePath, "version")) }.getOrElse {
            record(1, "Page size & aapt2 ELF alignment", s1Start, false, "aapt2 failed to run: ${it.message}")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        if (verOut.first != 0) {
            record(1, "Page size & aapt2 ELF alignment", s1Start, false, "aapt2 version exit ${verOut.first}: ${verOut.second}")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        record(1, "Page size & aapt2 ELF alignment", s1Start, true, "${elf.diagnosticMessage}; ${verOut.second.trim()}")

        val androidJar = sdkDownloader.androidJarFile
        val stubsJar = sdkDownloader.coreLambdaStubsFile
        if (!sdkDownloader.isAndroidJarValid()) {
            record(2, "aapt2 compile/link Hello fixture", System.currentTimeMillis(), false, "android.jar missing or SHA-256 invalid. Download SDK first.")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }

        // Prepare Hello fixture
        val fixtureDir = File(workDir, "fixture").apply { mkdirs() }
        val resDir = File(fixtureDir, "res/values").apply { mkdirs() }
        File(resDir, "strings.xml").writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <resources><string name="app_name">SelfCheck</string></resources>
            """.trimIndent(),
        )
        val manifest = File(fixtureDir, "AndroidManifest.xml")
        manifest.writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="com.cue.selfcheck">
                <application android:label="@string/app_name">
                    <activity android:name=".MainActivity" android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
            """.trimIndent(),
        )

        // Stage 2: aapt2 compile & link + R.java
        val s2Start = System.currentTimeMillis()
        val compiledDir = File(workDir, "compiled").apply { mkdirs() }
        val genJavaDir = File(workDir, "gen").apply { mkdirs() }
        val resourcesAp_ = File(workDir, "resources.ap_")

        val cOut = runProcess(listOf(aapt2.absolutePath, "compile", "--dir", File(fixtureDir, "res").absolutePath, "-o", compiledDir.absolutePath))
        if (cOut.first != 0) {
            record(2, "aapt2 compile/link Hello fixture", s2Start, false, "aapt2 compile failed: ${cOut.second}")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        val flatFiles = compiledDir.listFiles { f -> f.extension == "flat" }?.map { it.absolutePath } ?: emptyList()
        val lArgs = mutableListOf(
            aapt2.absolutePath, "link",
            "-I", androidJar.absolutePath,
            "--manifest", manifest.absolutePath,
            "--auto-add-overlay",
            "--min-sdk-version", "26",
            "--target-sdk-version", "35",
            "--version-code", "1",
            "--version-name", "1.0",
            "--java", genJavaDir.absolutePath,
            "-o", resourcesAp_.absolutePath,
        ) + flatFiles
        val lOut = runProcess(lArgs)
        val rJava = File(genJavaDir, "com/cue/selfcheck/R.java")
        if (lOut.first != 0 || !rJava.exists() || !resourcesAp_.exists()) {
            record(2, "aapt2 compile/link Hello fixture", s2Start, false, "aapt2 link failed: ${lOut.second}")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        record(2, "aapt2 compile/link Hello fixture", s2Start, true, "Generated R.java & resources.ap_")

        // Stage 3: ECJ 3.18.0 compile
        val s3Start = System.currentTimeMillis()
        val srcDir = File(fixtureDir, "src/com/cue/selfcheck").apply { mkdirs() }
        val mainJava = File(srcDir, "MainActivity.java")
        mainJava.writeText(
            """
            package com.cue.selfcheck;
            import android.app.Activity;
            import android.os.Bundle;
            import android.widget.TextView;
            public class MainActivity extends Activity {
                @Override
                protected void onCreate(Bundle savedInstanceState) {
                    super.onCreate(savedInstanceState);
                    TextView tv = new TextView(this);
                    tv.setText(R.string.app_name);
                    setContentView(tv);
                }
            }
            """.trimIndent(),
        )
        val classesDir = File(workDir, "classes").apply { mkdirs() }
        val boot = listOfNotNull(androidJar, stubsJar.takeIf { it.exists() })
        val ecjOut = EcjCompiler.compile(
            sourceFiles = listOf(rJava, mainJava),
            sourceRoots = listOf(genJavaDir, File(fixtureDir, "src")),
            bootClasspath = boot,
            classpathJars = emptyList(),
            outputDir = classesDir,
            javaLevel = "1.8",
        )
        if (!ecjOut.ok) {
            record(3, "ECJ 3.18.0 compile (-source 1.8)", s3Start, false, ecjOut.rawOutput)
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        record(3, "ECJ 3.18.0 compile (-source 1.8)", s3Start, true, "Compiled fixture classes cleanly")

        // Stage 4: D8 dex
        val s4Start = System.currentTimeMillis()
        val dexDir = File(workDir, "dex").apply { mkdirs() }
        val classFiles = classesDir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList()
        val dexFiles = runCatching {
            D8Dexer.dexClassesAndMerge(
                appClassFiles = classFiles,
                libraryJars = emptyList(),
                androidJar = androidJar,
                preDexCacheDir = File(workDir, "predex"),
                outputDexDir = dexDir,
                isRelease = false,
            )
        }.getOrElse {
            record(4, "D8 9.5.29 dex", s4Start, false, "D8 failed: ${it.message}")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        if (dexFiles.isEmpty()) {
            record(4, "D8 9.5.29 dex", s4Start, false, "No classes.dex produced")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        record(4, "D8 9.5.29 dex", s4Start, true, "Produced ${dexFiles.joinToString { it.name }}")

        // Stage 5: Package unsigned APK
        val s5Start = System.currentTimeMillis()
        val unsignedApk = File(workDir, "unsigned.apk")
        runCatching {
            ApkZipAligner.packageAndAlign(resourcesAp_, dexFiles, emptyList(), emptyList(), unsignedApk)
        }.getOrElse {
            record(5, "Package unsigned aligned APK", s5Start, false, "Packaging failed: ${it.message}")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        record(5, "Package unsigned aligned APK", s5Start, true, "Packaged ${unsignedApk.length()} bytes")

        // Stage 6: Sign + verify with apksig
        val s6Start = System.currentTimeMillis()
        val signedApk = File(workDir, "signed.apk")
        runCatching {
            signingManager.signAndVerifyDebug(unsignedApk, signedApk)
        }.getOrElse {
            record(6, "apksig v2+v3 sign & verify", s6Start, false, "Signing/verify failed: ${it.message}")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        record(6, "apksig v2+v3 sign & verify", s6Start, true, "Verified v2+v3 APK signature")

        // Stage 7: PackageManager.getPackageArchiveInfo finds launcher activity
        val s7Start = System.currentTimeMillis()
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val pkgInfo = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(
                signedApk.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()),
            )
        } else {
            pm.getPackageArchiveInfo(signedApk.absolutePath, PackageManager.GET_ACTIVITIES)
        }
        val hasMain = pkgInfo?.activities?.any { it.name == "com.cue.selfcheck.MainActivity" } == true
        if (!hasMain) {
            record(7, "PackageManager archive inspection", s7Start, false, "MainActivity not found in parsed APK archive")
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        record(7, "PackageManager archive inspection", s7Start, true, "Found launcher activity com.cue.selfcheck.MainActivity")

        // Stage 8: kotlinc 2.4.0 compile one-line Kotlin file
        val s8Start = System.currentTimeMillis()
        if (kotlinCompilerHook == null) {
            record(8, "kotlinc 2.4.0 compile", s8Start, false, "Kotlin compiler service hook is not configured")
            workDir.deleteRecursively()
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        val ktCheckResult = runCatching {
            val stdlib = KotlincStdlibManager(context).ensureExtracted()
            val ktSrcDir = File(fixtureDir, "src/com/cue/selfcheck").apply { mkdirs() }
            val ktFile = File(ktSrcDir, "SelfCheckKt.kt")
            ktFile.writeText("package com.cue.selfcheck\nclass SelfCheckKt { fun ping(): String = \"ok\" }\n")
            val ktOutDir = File(workDir, "kt_classes").apply { mkdirs() }
            val bootJars = listOfNotNull(androidJar, stubsJar.takeIf { it.exists() }, stdlib.stdlibJar)
            val res = kotlinCompilerHook.compileKotlin(
                KotlinCompileRequest(
                    kotlinFiles = listOf(ktFile),
                    javaFiles = emptyList(),
                    classpathJars = bootJars,
                    outputClassesDir = ktOutDir,
                    javaLevel = "1.8",
                    moduleName = "com.cue.selfcheck",
                    projectRoot = fixtureDir,
                ),
                onLog = {},
            )
            val producedClass = File(ktOutDir, "com/cue/selfcheck/SelfCheckKt.class").exists()
            res to producedClass
        }.getOrElse { err ->
            record(8, "kotlinc 2.4.0 compile", s8Start, false, "kotlinc failed: ${err.message}")
            workDir.deleteRecursively()
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        val (ktRes, ktProduced) = ktCheckResult
        if (!ktRes.ok || !ktProduced) {
            val detail = ktRes.issues.firstOrNull()?.message ?: ktRes.logs.lastOrNull() ?: "No .class produced"
            record(8, "kotlinc 2.4.0 compile", s8Start, false, detail)
            workDir.deleteRecursively()
            return@withContext SelfCheckReport(false, stages, null, emptyMap())
        }
        record(8, "kotlinc 2.4.0 compile", s8Start, true, "Compiled SelfCheckKt.kt via :kotlinc")

        // Detect highest passing Java level for M3
        val (bestLevel, matrix) = EcjCompiler.detectHighestSupportedJavaLevel(
            workDir = workDir,
            androidJar = androidJar,
            coreLambdaStubs = stubsJar.takeIf { it.exists() },
        )

        workDir.deleteRecursively()
        SelfCheckReport(
            allPassed = stages.size == 8 && stages.all { it.passed },
            stages = stages,
            detectedJavaLevel = bestLevel,
            javaLevelMatrix = matrix,
        )
    }

    internal fun runProcess(command: List<String>): Pair<Int, String> {
        val pb = ProcessBuilder(command).redirectErrorStream(true)
        val proc = pb.start()
        val output = proc.inputStream.bufferedReader().readText()
        val code = proc.waitFor()
        return code to output
    }
}
