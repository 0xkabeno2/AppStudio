package com.cue.pocketappbuilder.kotlinc

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.cue.pocketappbuilder.buildtools.D8Dexer
import com.cue.pocketappbuilder.buildtools.EcjCompiler
import com.cue.pocketappbuilder.buildtools.IssueSeverity
import com.cue.pocketappbuilder.buildtools.KotlinCompileRequest
import com.cue.pocketappbuilder.buildtools.KotlinCompileResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KotlincCompilerTest {

    private fun resolveAndroidJar(): File {
        val sdkRoots = listOfNotNull(System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"), "/opt/android/sdk")
        val candidates = sdkRoots.flatMap { root ->
            listOf(File(root, "platforms/android-36/android.jar"), File(root, "platforms/android-35/android.jar"))
        } + listOf(
            File("/opt/android/sdk/platforms/android-36/android.jar"),
            File("/opt/android/sdk/platforms/android-35/android.jar"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Android SDK platform jar not found in container")
    }

    private fun resolveBundledStdlibJar(): File {
        val candidates = listOf(
            File("app/src/main/assets/kotlinc/kotlin-stdlib-2.4.0.jar"),
            File("../app/src/main/assets/kotlinc/kotlin-stdlib-2.4.0.jar"),
            File("../app/build/generated/assets/kotlinc/kotlinc/kotlin-stdlib-2.4.0.jar"),
            File("/tmp/kotlin-stdlib-2.4.0.jar"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Bundled kotlin-stdlib-2.4.0.jar not found")
    }

    private fun resolveBundledStdlibDexZip(): File {
        val candidates = listOf(
            File("app/src/main/assets/kotlinc/kotlin-stdlib-2.4.0.dex.zip"),
            File("../app/src/main/assets/kotlinc/kotlin-stdlib-2.4.0.dex.zip"),
            File("../app/build/generated/assets/kotlinc/kotlinc/kotlin-stdlib-2.4.0.dex.zip"),
            File("/tmp/kotlin-stdlib-2.4.0.dex.zip"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Bundled kotlin-stdlib-2.4.0.dex.zip not found")
    }

    @Test
    fun `counter app kotlin activity compiles cold and warm then dexes with pre-dexed stdlib`() {
        val workDir = Files.createTempDirectory("kotlinc_counter_test").toFile()
        try {
            val androidJar = resolveAndroidJar()
            val stdlibJar = resolveBundledStdlibJar()
            val stdlibDexZip = resolveBundledStdlibDexZip()
            val kotlincHome = File(workDir, "kotlinc-home")

            val srcRoot = File(workDir, "app/src/main/java/com/example/counter").apply { mkdirs() }
            val rJava = File(workDir, "gen/com/example/counter/R.java").apply { parentFile.mkdirs() }
            rJava.writeText(
                """
                package com.example.counter;
                public final class R {
                    public static final class layout {
                        public static final int activity_main = 0x7f010000;
                    }
                    public static final class id {
                        public static final int kotlinTitle = 0x7f020001;
                        public static final int kotlinInfo = 0x7f020002;
                        public static final int countButton = 0x7f020003;
                    }
                }
                """.trimIndent(),
            )
            val mainKt = File(srcRoot, "MainActivity.kt")
            mainKt.writeText(
                """
                package com.example.counter

                import android.app.Activity
                import android.os.Bundle
                import android.widget.Button
                import android.widget.TextView

                class MainActivity : Activity() {
                    private var count = 0
                    override fun onCreate(savedInstanceState: Bundle?) {
                        super.onCreate(savedInstanceState)
                        setContentView(R.layout.activity_main)
                        val info = findViewById<TextView>(R.id.kotlinInfo)
                        val btn = Button(this)
                        btn.setOnClickListener {
                            count++
                            info.text = "Counter: ${'$'}count"
                        }
                        info.text = "Compiled with Kotlin on device!"
                    }
                }
                """.trimIndent(),
            )

            val classesDir = File(workDir, "classes").apply { mkdirs() }
            val req = KotlinCompileRequest(
                kotlinFiles = listOf(mainKt),
                javaFiles = listOf(rJava),
                classpathJars = listOf(androidJar, stdlibJar),
                outputClassesDir = classesDir,
                javaLevel = "1.8",
                moduleName = "com.example.counter",
                projectRoot = workDir,
            )

            val coldStart = System.currentTimeMillis()
            val coldRes = KotlincRunner.compile(req, kotlincHome)
            val coldMs = System.currentTimeMillis() - coldStart
            assertTrue("Cold compile failed: ${coldRes.logs.joinToString("\n")}", coldRes.ok)
            val mainClass = File(classesDir, "com/example/counter/MainActivity.class")
            assertTrue("MainActivity.class missing", mainClass.exists())

            // Warm incremental compile
            val warmDir = File(workDir, "classes_warm").apply { mkdirs() }
            val warmStart = System.currentTimeMillis()
            val warmRes = KotlincRunner.compile(req.copy(outputClassesDir = warmDir), kotlincHome)
            val warmMs = System.currentTimeMillis() - warmStart
            assertTrue("Warm compile failed: ${warmRes.logs.joinToString("\n")}", warmRes.ok)
            assertTrue(File(warmDir, "com/example/counter/MainActivity.class").exists())

            // Compile R.java via ECJ (matching OnDeviceBackend) and dex with pre-dexed stdlib
            val ecjRes = EcjCompiler.compile(
                sourceFiles = listOf(rJava),
                sourceRoots = listOf(File(workDir, "gen")),
                bootClasspath = listOf(androidJar),
                classpathJars = listOf(stdlibJar, classesDir),
                outputDir = classesDir,
                javaLevel = "1.8",
                projectRoot = workDir,
            )
            assertTrue("ECJ step failed: ${ecjRes.rawOutput}", ecjRes.ok)

            val allClasses = classesDir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList()
            val dexDir = File(workDir, "dex").apply { mkdirs() }
            val dexFiles = D8Dexer.dexClassesAndMerge(
                appClassFiles = allClasses,
                libraryJars = emptyList(),
                androidJar = androidJar,
                preDexCacheDir = File(workDir, "predex"),
                outputDexDir = dexDir,
                isRelease = false,
                preDexedArchives = listOf(stdlibDexZip),
                extraClasspathJars = listOf(stdlibJar),
            )
            assertTrue("No dex files produced", dexFiles.isNotEmpty())
            val totalDexSize = dexFiles.sumOf { it.length() }
            assertTrue("Merged dex suspiciously small: $totalDexSize", totalDexSize > 100_000L)
            println("KOTLINC_BENCHMARK coldMs=$coldMs warmMs=$warmMs dexFiles=${dexFiles.size} dexBytes=$totalDexSize")
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `mixed kotlin and java classes interoperate across kotlinc and ecj`() {
        val workDir = Files.createTempDirectory("kotlinc_mixed_test").toFile()
        try {
            val androidJar = resolveAndroidJar()
            val stdlibJar = resolveBundledStdlibJar()
            val kotlincHome = File(workDir, "kotlinc-home")

            val pkgDir = File(workDir, "src/com/example/mixed").apply { mkdirs() }
            val javaHelper = File(pkgDir, "JavaGreeting.java")
            javaHelper.writeText(
                """
                package com.example.mixed;
                public class JavaGreeting {
                    public static String prefix() { return "Hello from Java -> "; }
                }
                """.trimIndent(),
            )
            val ktModel = File(pkgDir, "KotlinBanner.kt")
            ktModel.writeText(
                """
                package com.example.mixed
                class KotlinBanner {
                    fun message(): String = JavaGreeting.prefix() + "Kotlin"
                }
                """.trimIndent(),
            )
            val javaConsumer = File(pkgDir, "JavaConsumer.java")
            javaConsumer.writeText(
                """
                package com.example.mixed;
                public class JavaConsumer {
                    public String run() { return new KotlinBanner().message(); }
                }
                """.trimIndent(),
            )

            val classesDir = File(workDir, "classes").apply { mkdirs() }
            val ktRes = KotlincRunner.compile(
                KotlinCompileRequest(
                    kotlinFiles = listOf(ktModel),
                    javaFiles = listOf(javaHelper, javaConsumer),
                    classpathJars = listOf(androidJar, stdlibJar),
                    outputClassesDir = classesDir,
                    javaLevel = "1.8",
                    moduleName = "com.example.mixed",
                    projectRoot = workDir,
                ),
                kotlincHome,
            )
            assertTrue("Mixed kotlinc failed: ${ktRes.logs.joinToString("\n")}", ktRes.ok)
            assertTrue(File(classesDir, "com/example/mixed/KotlinBanner.class").exists())

            val ecjRes = EcjCompiler.compile(
                sourceFiles = listOf(javaHelper, javaConsumer),
                sourceRoots = listOf(File(workDir, "src")),
                bootClasspath = listOf(androidJar),
                classpathJars = listOf(stdlibJar, classesDir),
                outputDir = classesDir,
                javaLevel = "1.8",
                projectRoot = workDir,
            )
            assertTrue("Mixed ECJ failed: ${ecjRes.rawOutput}", ecjRes.ok)
            assertTrue(File(classesDir, "com/example/mixed/JavaConsumer.class").exists())
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `kotlin syntax error reports accurate file line column BuildIssue`() {
        val workDir = Files.createTempDirectory("kotlinc_error_test").toFile()
        try {
            val androidJar = resolveAndroidJar()
            val stdlibJar = resolveBundledStdlibJar()
            val kotlincHome = File(workDir, "kotlinc-home")

            val srcDir = File(workDir, "app/src/main/java/com/example/broken").apply { mkdirs() }
            val brokenKt = File(srcDir, "Broken.kt")
            brokenKt.writeText(
                """
                package com.example.broken

                class Broken {
                    fun greet(): String {
                        return missingSymbol
                    }
                }
                """.trimIndent(),
            )

            val res = KotlincRunner.compile(
                KotlinCompileRequest(
                    kotlinFiles = listOf(brokenKt),
                    javaFiles = emptyList(),
                    classpathJars = listOf(androidJar, stdlibJar),
                    outputClassesDir = File(workDir, "classes"),
                    javaLevel = "1.8",
                    moduleName = "com.example.broken",
                    projectRoot = workDir,
                ),
                kotlincHome,
            )

            assertFalse("Broken.kt unexpectedly compiled", res.ok)
            assertTrue("Expected at least one BuildIssue", res.issues.isNotEmpty())
            val firstErr = res.issues.first { it.severity == IssueSeverity.ERROR }
            assertEquals("app/src/main/java/com/example/broken/Broken.kt", firstErr.file)
            assertEquals(5, firstErr.line)
            assertTrue(firstErr.col >= 1)
            assertTrue(firstErr.message.contains("missingSymbol") || firstErr.message.contains("Unresolved reference"))
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `messenger IPC via ServiceKotlinCompilerHook compiles through KotlinCompilerService`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val controller = Robolectric.buildService(KotlinCompilerService::class.java).create()
        val service = controller.get()
        val binder = service.onBind(Intent(app, KotlinCompilerService::class.java))
        Shadows.shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, KotlinCompilerService::class.java),
            binder,
        )

        val workDir = Files.createTempDirectory("kotlinc_ipc_test").toFile()
        val hook = ServiceKotlinCompilerHook(app)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val androidJar = resolveAndroidJar()
            val stdlibJar = resolveBundledStdlibJar()
            val srcFile = File(workDir, "src/com/example/ipc/Ping.kt").apply { parentFile!!.mkdirs() }
            srcFile.writeText(
                """
                package com.example.ipc
                class Ping { fun value(): Int = 42 }
                """.trimIndent(),
            )
            val outDir = File(workDir, "classes").apply { mkdirs() }
            val future = executor.submit<KotlinCompileResult> {
                runBlocking {
                    hook.compileKotlin(
                        KotlinCompileRequest(
                            kotlinFiles = listOf(srcFile),
                            javaFiles = emptyList(),
                            classpathJars = listOf(androidJar, stdlibJar),
                            outputClassesDir = outDir,
                            javaLevel = "1.8",
                            moduleName = "com.example.ipc",
                            projectRoot = workDir,
                        ),
                        onLog = {},
                    )
                }
            }
            val deadline = System.currentTimeMillis() + 30_000L
            while (!future.isDone && System.currentTimeMillis() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
            val result = future.get(5, TimeUnit.SECONDS)
            assertTrue("Messenger IPC compile failed: ${result.logs.joinToString("\n")}", result.ok)
            assertTrue(File(outDir, "com/example/ipc/Ping.class").exists())
        } finally {
            executor.shutdownNow()
            hook.release()
            controller.destroy()
            workDir.deleteRecursively()
        }
    }

    @Test
    fun `enableCompose compiles Composable function with ComposePluginRegistrar and transforms bytecode`() {
        val workDir = Files.createTempDirectory("kotlinc_compose_test").toFile()
        try {
            val androidJar = resolveAndroidJar()
            val stdlibJar = resolveBundledStdlibJar()
            val kotlincHome = File(workDir, "kotlinc-home")

            // Minimal Compose runtime stubs so compilation runs offline in unit test
            val stubKt = File(workDir, "src/androidx/compose/runtime/ComposeStubs.kt").apply { parentFile!!.mkdirs() }
            stubKt.writeText(
                """
                package androidx.compose.runtime
                annotation class Composable
                interface Composer {
                    fun startRestartGroup(key: Int): Composer
                    fun endRestartGroup(): Any?
                }
                """.trimIndent(),
            )
            val appKt = File(workDir, "src/com/example/compose/HelloCard.kt").apply { parentFile!!.mkdirs() }
            appKt.writeText(
                """
                package com.example.compose
                import androidx.compose.runtime.Composable

                @Composable
                fun HelloCard(title: String) {
                    val len = title.length
                }
                """.trimIndent(),
            )
            val outDir = File(workDir, "classes").apply { mkdirs() }
            val composeRuntimeJar = System.getProperty("pab.composeRuntimeJar")?.let(::File)?.takeIf { it.exists() }
            val res = KotlincRunner.compile(
                KotlinCompileRequest(
                    kotlinFiles = if (composeRuntimeJar != null) listOf(appKt) else listOf(stubKt, appKt),
                    javaFiles = emptyList(),
                    classpathJars = listOfNotNull(androidJar, stdlibJar, composeRuntimeJar),
                    outputClassesDir = outDir,
                    javaLevel = "1.8",
                    moduleName = "com.example.compose",
                    projectRoot = workDir,
                    enableCompose = true,
                ),
                kotlincHome,
            )
            assertTrue("Compose compile failed: ${res.logs.joinToString("\n")}", res.ok)
            val compiledClass = File(outDir, "com/example/compose/HelloCardKt.class")
            assertTrue("HelloCardKt.class missing", compiledClass.exists())
            val bridgeJar = File(kotlincHome, "plugins/compose-plugin-bridge.jar")
            assertTrue("Compose bridge plugin JAR missing", bridgeJar.exists() && bridgeJar.length() > 0)
            // Verify Composer parameter was injected by Compose compiler plugin
            val bytecodeText = compiledClass.readBytes().toString(Charsets.ISO_8859_1)
            assertTrue("Expected Composer descriptor injected by Compose plugin", bytecodeText.contains("androidx/compose/runtime/Composer"))
        } finally {
            workDir.deleteRecursively()
        }
    }
}
