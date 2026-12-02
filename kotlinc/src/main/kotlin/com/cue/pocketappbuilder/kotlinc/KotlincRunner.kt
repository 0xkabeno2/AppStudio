package com.cue.pocketappbuilder.kotlinc

import android.os.Build
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.EcjCompiler
import com.cue.pocketappbuilder.buildtools.IssueSeverity
import com.cue.pocketappbuilder.buildtools.KotlinCompileRequest
import com.cue.pocketappbuilder.buildtools.KotlinCompileResult
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import java.io.File
import java.nio.file.Files

object KotlincRunner {

    @Volatile
    private var envInitialized = false

    fun ensureEnvironment(kotlincHomeDir: File) {
        if (!kotlincHomeDir.exists()) kotlincHomeDir.mkdirs()
        File(kotlincHomeDir, "bin").mkdirs()
        File(kotlincHomeDir, "lib").mkdirs()
        File(kotlincHomeDir, "plugins").mkdirs()

        if (!envInitialized) {
            System.setProperty("idea.home.path", kotlincHomeDir.absolutePath)
            System.setProperty("idea.ignore.disabled.plugins", "true")
            System.setProperty("idea.io.use.nio2", "false")
            System.setProperty("java.awt.headless", "true")
            System.setProperty("kotlin.environment.keepalive", "true")
            System.setProperty("idea.use.native.fs.for.win", "false")
            if (Build.VERSION.SDK_INT >= 28) {
                runCatching {
                    val cls = Class.forName("org.lsposed.hiddenapibypass.HiddenApiBypass")
                    val method = cls.getMethod("addHiddenApiExemptions", Array<String>::class.java)
                    method.invoke(null, arrayOf(""))
                }
            }
            envInitialized = true
        }
    }

    fun compile(
        request: KotlinCompileRequest,
        kotlincHomeDir: File,
        onLog: (String) -> Unit = {},
    ): KotlinCompileResult {
        ensureEnvironment(kotlincHomeDir)
        if (request.kotlinFiles.isEmpty()) {
            return KotlinCompileResult(ok = true, issues = emptyList(), logs = listOf("No Kotlin files to compile."))
        }
        request.outputClassesDir.mkdirs()

        val composePluginJar = if (request.enableCompose) {
            runCatching {
                ensureComposePluginBridgeJar(kotlincHomeDir).also {
                    onLog("kotlinc: Compose compiler plugin enabled via ${it.name}")
                }
            }.onFailure { err ->
                onLog("kotlinc: Compose plugin bridge error: ${err.message}")
            }.getOrNull()
        } else null

        val jvmTarget = normalizeJvmTarget(request.javaLevel)
        val firstAttempt = invokeCompiler(
            args = buildKotlincArgs(
                classpathEntries = request.classpathJars,
                jvmTarget = jvmTarget,
                moduleName = request.moduleName,
                outputClassesDir = request.outputClassesDir,
                kotlinFiles = request.kotlinFiles,
                javaFiles = request.javaFiles,
                composePluginJar = composePluginJar,
            ),
            projectRoot = request.projectRoot,
            onLog = onLog,
        )
        if (firstAttempt.ok) {
            return firstAttempt.result
        }

        // Kotlin 2.x K2 with -no-jdk can fail resolving java.lang.* from raw .java source files.
        // Pre-compile Kotlin-independent .java sources with ECJ into bytecode so K2 resolves them as .class files.
        if (request.javaFiles.isNotEmpty() && firstAttempt.shouldRetryWithPrecompiledJava) {
            val msg = "kotlinc: pre-compiling Java dependencies via ECJ and retrying Kotlin-only pass"
            onLog(msg)
            val preJavaDir = Files.createTempDirectory("kotlinc_prejava_").toFile()
            try {
                val compiledCount = precompileIndependentJavaFiles(request, preJavaDir)
                if (compiledCount > 0) {
                    val secondAttempt = invokeCompiler(
                        args = buildKotlincArgs(
                            classpathEntries = listOf(preJavaDir) + request.classpathJars,
                            jvmTarget = jvmTarget,
                            moduleName = request.moduleName,
                            outputClassesDir = request.outputClassesDir,
                            kotlinFiles = request.kotlinFiles,
                            javaFiles = emptyList(),
                            composePluginJar = composePluginJar,
                        ),
                        projectRoot = request.projectRoot,
                        onLog = onLog,
                    )
                    return secondAttempt.result.copy(
                        logs = firstAttempt.result.logs + msg + secondAttempt.result.logs,
                    )
                }
            } finally {
                preJavaDir.deleteRecursively()
            }
        }

        return firstAttempt.result
    }

    internal fun ensureComposePluginBridgeJar(kotlincHomeDir: File): File {
        val pluginsDir = File(kotlincHomeDir, "plugins").apply { mkdirs() }
        val bridgeJar = File(pluginsDir, "compose-plugin-bridge.jar")
        val serviceEntry = "META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar"
        val registrarClass = "androidx.compose.compiler.plugins.kotlin.ComposePluginRegistrar\n"
        if (!bridgeJar.exists() || bridgeJar.length() == 0L) {
            java.util.zip.ZipOutputStream(bridgeJar.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry(serviceEntry))
                zos.write(registrarClass.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return bridgeJar
    }

    private fun buildKotlincArgs(
        classpathEntries: List<File>,
        jvmTarget: String,
        moduleName: String,
        outputClassesDir: File,
        kotlinFiles: List<File>,
        javaFiles: List<File>,
        composePluginJar: File? = null,
    ): List<String> {
        val classpathString = classpathEntries
            .filter { it.exists() }
            .distinctBy { it.absolutePath }
            .joinToString(File.pathSeparator) { it.absolutePath }

        return buildList {
            add("-no-jdk")
            add("-no-reflect")
            add("-no-stdlib")
            if (classpathString.isNotBlank()) {
                add("-classpath")
                add(classpathString)
            }
            if (composePluginJar != null && composePluginJar.exists()) {
                add("-Xplugin=${composePluginJar.absolutePath}")
            }
            add("-jvm-target")
            add(jvmTarget)
            add("-module-name")
            add(moduleName.ifBlank { "app" })
            add("-Xno-call-assertions")
            add("-Xno-param-assertions")
            add("-Xno-receiver-assertions")
            add("-Xuse-fast-jar-file-system")
            add("-d")
            add(outputClassesDir.absolutePath)
            kotlinFiles.forEach { add(it.absolutePath) }
            javaFiles.forEach { add(it.absolutePath) }
        }
    }

    private fun precompileIndependentJavaFiles(
        request: KotlinCompileRequest,
        preJavaDir: File,
    ): Int {
        val bootJars = request.classpathJars.filter {
            it.exists() && (it.name == "android.jar" || it.name.contains("core-lambda-stubs"))
        }
        val otherJars = request.classpathJars.filter { it.exists() && it !in bootJars }
        val effectiveBoot = bootJars.ifEmpty { request.classpathJars.filter { it.exists() } }
        val sourceRoots = inferJavaSourceRoots(request.javaFiles)

        // Fast batch try if all Java files are independent of Kotlin
        val batchRes = EcjCompiler.compile(
            sourceFiles = request.javaFiles,
            sourceRoots = sourceRoots,
            bootClasspath = effectiveBoot,
            classpathJars = otherJars,
            outputDir = preJavaDir,
            javaLevel = request.javaLevel,
            projectRoot = request.projectRoot,
        )
        if (batchRes.ok) {
            return request.javaFiles.size
        }

        // Clean partial outputs and compile individual Kotlin-independent Java files in passes
        preJavaDir.deleteRecursively()
        preJavaDir.mkdirs()
        val remaining = request.javaFiles.toMutableList()
        var totalCompiled = 0
        repeat(2) {
            if (remaining.isEmpty()) return totalCompiled
            var passProgress = 0
            val iter = remaining.iterator()
            while (iter.hasNext()) {
                val javaFile = iter.next()
                val stageDir = Files.createTempDirectory(preJavaDir.toPath(), ".stage_").toFile()
                try {
                    val res = EcjCompiler.compile(
                        sourceFiles = listOf(javaFile),
                        sourceRoots = sourceRoots,
                        bootClasspath = effectiveBoot,
                        classpathJars = listOf(preJavaDir) + otherJars,
                        outputDir = stageDir,
                        javaLevel = request.javaLevel,
                        projectRoot = request.projectRoot,
                    )
                    if (res.ok) {
                        copyClasses(stageDir, preJavaDir)
                        iter.remove()
                        totalCompiled++
                        passProgress++
                    }
                } finally {
                    stageDir.deleteRecursively()
                }
            }
            if (passProgress == 0) return totalCompiled
        }
        return totalCompiled
    }

    private fun inferJavaSourceRoots(javaFiles: List<File>): List<File> {
        val pkgRegex = Regex("^\\s*package\\s+([A-Za-z0-9_.]+)\\s*;", RegexOption.MULTILINE)
        return javaFiles.mapNotNull { file ->
            val head = runCatching { file.readText().take(2048) }.getOrNull() ?: return@mapNotNull null
            val pkg = pkgRegex.find(head)?.groupValues?.getOrNull(1)
            var dir: File? = file.parentFile
            if (!pkg.isNullOrBlank()) {
                repeat(pkg.split('.').size) {
                    dir = dir?.parentFile
                }
            }
            dir
        }.distinctBy { it.absolutePath }
    }

    private fun copyClasses(src: File, dst: File) {
        src.walkTopDown().forEach { f ->
            val rel = f.relativeTo(src)
            val target = File(dst, rel.path)
            if (f.isDirectory) {
                target.mkdirs()
            } else if (f.extension == "class") {
                target.parentFile?.mkdirs()
                f.copyTo(target, overwrite = true)
            }
        }
    }

    private data class AttemptOutcome(
        val ok: Boolean,
        val shouldRetryWithPrecompiledJava: Boolean,
        val result: KotlinCompileResult,
    )

    private fun invokeCompiler(
        args: List<String>,
        projectRoot: File?,
        onLog: (String) -> Unit,
    ): AttemptOutcome {
        val issues = mutableListOf<BuildIssue>()
        val logs = mutableListOf<String>()
        var sawException = false

        val collector = object : MessageCollector {
            override fun clear() {
                issues.clear()
            }

            override fun hasErrors(): Boolean =
                issues.any { it.severity == IssueSeverity.ERROR }

            override fun report(
                severity: CompilerMessageSeverity,
                message: String,
                location: CompilerMessageSourceLocation?,
            ) {
                if (severity == CompilerMessageSeverity.EXCEPTION) {
                    sawException = true
                }
                val filePath = location?.path?.let { raw ->
                    if (projectRoot != null) {
                        runCatching {
                            File(raw).relativeToOrSelf(projectRoot).path.replace('\\', '/')
                        }.getOrDefault(raw)
                    } else {
                        raw
                    }
                } ?: "kotlin"
                val line = (location?.line ?: 1).coerceAtLeast(1)
                val col = (location?.column ?: 1).coerceAtLeast(1)
                val formatted = if (location != null) {
                    "$filePath:$line:$col: ${severity.presentableName}: $message"
                } else {
                    "${severity.presentableName}: $message"
                }
                logs += formatted
                onLog(formatted)

                when (severity) {
                    CompilerMessageSeverity.ERROR,
                    CompilerMessageSeverity.EXCEPTION -> {
                        issues += BuildIssue(
                            file = filePath,
                            line = line,
                            col = col,
                            severity = IssueSeverity.ERROR,
                            message = message,
                        )
                    }

                    CompilerMessageSeverity.STRONG_WARNING,
                    CompilerMessageSeverity.WARNING -> {
                        issues += BuildIssue(
                            file = filePath,
                            line = line,
                            col = col,
                            severity = IssueSeverity.WARNING,
                            message = message,
                        )
                    }

                    else -> Unit
                }
            }
        }

        val exitCode = try {
            val compiler = K2JVMCompiler()
            val compilerArgs: K2JVMCompilerArguments = compiler.createArguments()
            compiler.parseArguments(args.toTypedArray(), compilerArgs)
            compilerArgs.useFastJarFileSystem = true
            compiler.exec(collector, Services.EMPTY, compilerArgs)
        } catch (t: Throwable) {
            sawException = true
            val msg = t.message ?: t.javaClass.simpleName
            logs += "kotlinc threw ${t.javaClass.name}: $msg"
            onLog("kotlinc threw ${t.javaClass.name}: $msg")
            issues += BuildIssue(
                file = "kotlin",
                line = 1,
                col = 1,
                severity = IssueSeverity.ERROR,
                message = "Kotlin compiler exception: $msg",
            )
            ExitCode.INTERNAL_ERROR
        }

        val ok = exitCode == ExitCode.OK && issues.none { it.severity == IssueSeverity.ERROR }
        if (!ok && issues.none { it.severity == IssueSeverity.ERROR }) {
            issues += BuildIssue(
                file = "kotlin",
                line = 1,
                col = 1,
                severity = IssueSeverity.ERROR,
                message = "kotlinc exited with $exitCode",
            )
        }
        val shouldRetry = !ok && (
            sawException ||
                exitCode == ExitCode.INTERNAL_ERROR ||
                exitCode == ExitCode.OOM_ERROR ||
                issues.any { it.message.contains("Cannot access class '") }
            )
        return AttemptOutcome(
            ok = ok,
            shouldRetryWithPrecompiledJava = shouldRetry,
            result = KotlinCompileResult(ok = ok, issues = issues.toList(), logs = logs.toList()),
        )
    }

    internal fun normalizeJvmTarget(javaLevel: String): String =
        when (javaLevel.trim()) {
            "11" -> "11"
            "10" -> "10"
            "9" -> "9"
            else -> "1.8"
        }
}
