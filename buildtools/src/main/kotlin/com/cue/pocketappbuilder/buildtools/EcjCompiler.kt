package com.cue.pocketappbuilder.buildtools

import org.eclipse.jdt.internal.compiler.batch.Main
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintWriter

data class EcjCompileOutput(
    val ok: Boolean,
    val issues: List<BuildIssue>,
    val rawOutput: String,
)

object EcjCompiler {

    fun compile(
        sourceFiles: List<File>,
        sourceRoots: List<File>,
        bootClasspath: List<File>,
        classpathJars: List<File>,
        outputDir: File,
        javaLevel: String = "1.8",
        projectRoot: File? = null,
        annotationProcessorJars: List<File> = emptyList(),
        generatedAptDir: File? = null,
    ): EcjCompileOutput {
        outputDir.mkdirs()
        if (sourceFiles.isEmpty()) {
            return EcjCompileOutput(ok = true, issues = emptyList(), rawOutput = "No Java sources to compile.")
        }

        val outBuf = ByteArrayOutputStream()
        val errBuf = ByteArrayOutputStream()
        val outWriter = PrintWriter(outBuf, true)
        val errWriter = PrintWriter(errBuf, true)

        val validApJars = annotationProcessorJars.filter { it.exists() && it.length() > 0L }
        val aptSupportedOnRuntime = validApJars.isNotEmpty() && isJsr269Available()
        var aptNotice = ""

        val args = mutableListOf<String>()
        args += listOf("-source", javaLevel, "-target", javaLevel, "-encoding", "UTF-8", "-g")
        if (aptSupportedOnRuntime && generatedAptDir != null) {
            generatedAptDir.mkdirs()
            args += listOf("-processorpath", validApJars.joinToString(File.pathSeparator) { it.absolutePath })
            args += listOf("-s", generatedAptDir.absolutePath)
        } else {
            args += "-proc:none"
            if (validApJars.isNotEmpty() && !aptSupportedOnRuntime) {
                aptNotice = "WARNING: JSR-269 annotation processing APIs (javax.annotation.processing) are unavailable on Android ART; compiling with -proc:none.\n"
            }
        }

        if (bootClasspath.isNotEmpty()) {
            args += listOf("-bootclasspath", bootClasspath.joinToString(File.pathSeparator) { it.absolutePath })
        }
        val cpEntries = buildList {
            add(outputDir.absolutePath)
            classpathJars.filter { it.exists() }.forEach { add(it.absolutePath) }
        }
        if (cpEntries.isNotEmpty()) {
            args += listOf("-classpath", cpEntries.joinToString(File.pathSeparator))
        }
        if (sourceRoots.isNotEmpty()) {
            args += listOf("-sourcepath", sourceRoots.joinToString(File.pathSeparator) { it.absolutePath })
        }
        args += listOf("-d", outputDir.absolutePath)
        sourceFiles.forEach { args += it.absolutePath }

        val ok = Main.compile(args.toTypedArray(), outWriter, errWriter, null)
        outWriter.flush()
        errWriter.flush()

        val raw = buildString {
            if (aptNotice.isNotEmpty()) append(aptNotice)
            val stdout = outBuf.toString(Charsets.UTF_8.name())
            val stderr = errBuf.toString(Charsets.UTF_8.name())
            if (stdout.isNotBlank()) appendLine(stdout.trimEnd())
            if (stderr.isNotBlank()) appendLine(stderr.trimEnd())
        }
        val issues = buildList {
            if (aptNotice.isNotEmpty()) {
                add(BuildIssue("pab.json", 1, 1, IssueSeverity.WARNING, aptNotice.trim()))
            }
            addAll(parseDiagnostics(raw, projectRoot))
        }
        return EcjCompileOutput(ok = ok, issues = issues, rawOutput = raw)
    }

    private fun isJsr269Available(): Boolean = runCatching {
        Class.forName("javax.annotation.processing.Processor")
        true
    }.getOrDefault(false)

    fun detectHighestSupportedJavaLevel(
        workDir: File,
        androidJar: File,
        coreLambdaStubs: File?,
    ): Pair<String, Map<String, Boolean>> {
        val candidates = listOf("1.8", "9", "10", "11")
        val results = linkedMapOf<String, Boolean>()
        val probeDir = File(workDir, "java_level_probe").apply {
            deleteRecursively()
            mkdirs()
        }
        val src = File(probeDir, "Probe.java")
        src.writeText(
            """
            public class Probe {
                public String greet() {
                    Runnable r = () -> {};
                    r.run();
                    return "ok";
                }
            }
            """.trimIndent(),
        )
        val boot = listOfNotNull(androidJar, coreLambdaStubs?.takeIf { it.exists() })
        var best = "1.8"
        for (level in candidates) {
            val outDir = File(probeDir, "out_$level").apply { mkdirs() }
            val res = runCatching {
                compile(
                    sourceFiles = listOf(src),
                    sourceRoots = listOf(probeDir),
                    bootClasspath = boot,
                    classpathJars = emptyList(),
                    outputDir = outDir,
                    javaLevel = level,
                ).ok
            }.getOrDefault(false)
            results[level] = res
            if (res) best = level
        }
        probeDir.deleteRecursively()
        return best to results
    }

    fun parseDiagnostics(rawOutput: String, projectRoot: File?): List<BuildIssue> {
        val lines = rawOutput.lines()
        val issues = mutableListOf<BuildIssue>()
        val headerRegex = Regex("^\\d+\\.\\s+(ERROR|WARNING)\\s+in\\s+(.+?)\\s+\\(at line (\\d+)\\)\\s*$")
        var i = 0
        while (i < lines.size) {
            val m = headerRegex.matchEntire(lines[i].trim())
            if (m != null) {
                val severity = if (m.groupValues[1] == "WARNING") IssueSeverity.WARNING else IssueSeverity.ERROR
                val rawFile = m.groupValues[2].trim()
                val relFile = projectRoot?.let { root ->
                    runCatching {
                        File(rawFile).canonicalFile.relativeTo(root.canonicalFile).path.replace('\\', '/')
                    }.getOrNull()
                } ?: rawFile
                val lineNum = m.groupValues[3].toIntOrNull() ?: 1
                var col = 1
                val msgLines = mutableListOf<String>()
                var j = i + 1
                while (j < lines.size && !lines[j].trim().startsWith("----------") && !headerRegex.matches(lines[j].trim())) {
                    val l = lines[j]
                    val trimmed = l.trim()
                    if (trimmed.contains('^')) {
                        col = (l.indexOf('^') + 1).coerceAtLeast(1)
                    } else if (trimmed.isNotEmpty() && j > i + 1 && !trimmed.endsWith(";")) {
                        msgLines += trimmed
                    } else if (j > i + 2 && trimmed.isNotEmpty()) {
                        msgLines += trimmed
                    }
                    j++
                }
                val message = msgLines.lastOrNull()?.ifBlank { null }
                    ?: lines.getOrNull(i + 3)?.trim()?.ifBlank { null }
                    ?: "Compilation ${severity.name.lowercase()}"
                issues += BuildIssue(
                    file = relFile,
                    line = lineNum,
                    col = col,
                    severity = severity,
                    message = message,
                )
                i = j
            } else {
                i++
            }
        }
        return issues
    }
}
