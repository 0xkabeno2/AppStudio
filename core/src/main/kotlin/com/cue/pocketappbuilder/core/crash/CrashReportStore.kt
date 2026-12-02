package com.cue.pocketappbuilder.core.crash

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagnosticReport(
    val id: String,
    val timestamp: String,
    val reason: String,
    val content: String,
)

class CrashReportStore(
    private val context: Context,
    private val appVersionName: String,
    private val appVersionCode: Int,
) {
    private val crashDir: File
        get() = File(context.filesDir, "crash").apply { mkdirs() }

    private val activeRunFile: File
        get() = File(crashDir, "active_run.json")

    private val reportFile: File
        get() = File(crashDir, "last_report.json")

    private val recentLogs = ArrayDeque<String>(64)

    @Synchronized
    fun logEvent(line: String) {
        val redacted = redactSensitive(line)
        if (recentLogs.size >= 60) recentLogs.removeFirst()
        recentLogs.addLast(redacted)
    }

    @Synchronized
    fun markRunStep(kind: String, step: String, detail: String = "") {
        val obj = JSONObject()
            .put("kind", kind)
            .put("step", step)
            .put("detail", redactSensitive(detail))
            .put("ts", System.currentTimeMillis())
        activeRunFile.writeText(obj.toString(), Charsets.UTF_8)
        logEvent("[$kind] $step ${if (detail.isNotEmpty()) "- $detail" else ""}".trim())
    }

    @Synchronized
    fun clearActiveRun() {
        if (activeRunFile.exists()) activeRunFile.delete()
    }

    @Synchronized
    fun checkInterruptedRunOnStartup(): DiagnosticReport? {
        if (activeRunFile.exists()) {
            val active = runCatching { JSONObject(activeRunFile.readText(Charsets.UTF_8)) }.getOrNull()
            activeRunFile.delete()
            if (active != null) {
                val report = buildReport(
                    reason = "Interrupted ${active.optString("kind", "operation")} at step '${active.optString("step", "unknown")}'",
                    lastStep = "${active.optString("kind")}: ${active.optString("step")}",
                    throwable = null,
                )
                saveReport(report)
                return report
            }
        }
        return readLastReport()
    }

    @Synchronized
    fun readLastReport(): DiagnosticReport? {
        if (!reportFile.exists()) return null
        return runCatching {
            val obj = JSONObject(reportFile.readText(Charsets.UTF_8))
            DiagnosticReport(
                id = obj.optString("id"),
                timestamp = obj.optString("timestamp"),
                reason = obj.optString("reason"),
                content = obj.optString("content"),
            )
        }.getOrNull()
    }

    @Synchronized
    fun deleteLastReport() {
        if (reportFile.exists()) reportFile.delete()
    }

    fun installGlobalUncaughtHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val activeStep = if (activeRunFile.exists()) {
                    runCatching {
                        val obj = JSONObject(activeRunFile.readText(Charsets.UTF_8))
                        "${obj.optString("kind")}: ${obj.optString("step")}"
                    }.getOrNull()
                } else null
                val report = buildReport(
                    reason = "Uncaught exception on ${thread.name}: ${throwable.javaClass.simpleName}",
                    lastStep = activeStep ?: "idle",
                    throwable = throwable,
                )
                saveReport(report)
                clearActiveRun()
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun buildDiagnosticSnapshot(reason: String = "Manual diagnostic snapshot"): DiagnosticReport {
        val report = buildReport(reason = reason, lastStep = "manual", throwable = null)
        saveReport(report)
        return report
    }

    private fun buildReport(
        reason: String,
        lastStep: String,
        throwable: Throwable?,
    ): DiagnosticReport {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
        val pageSize = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrDefault(-1L)
        val aapt2File = File(context.applicationInfo.nativeLibraryDir, "libaapt2.so")
        val aapt2Hash = if (aapt2File.exists()) sha256(aapt2File) else "missing (${aapt2File.absolutePath})"
        val alignments = if (aapt2File.exists()) readElfLoadAlignments(aapt2File) else "unavailable"
        val trace = if (throwable != null) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            redactSensitive(sw.toString())
        } else {
            "(no uncaught exception)"
        }

        val text = buildString {
            appendLine("=== Pocket App Studio Diagnostic Report ===")
            appendLine("Time: $ts")
            appendLine("Reason: ${redactSensitive(reason)}")
            appendLine("App: $appVersionName ($appVersionCode)")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine("OS Page Size: $pageSize bytes")
            appendLine("aapt2 SHA-256: $aapt2Hash")
            appendLine("aapt2 ELF PT_LOAD aligns: $alignments")
            appendLine("Last Durable Step: $lastStep")
            appendLine()
            appendLine("--- Recent Redacted Log ---")
            if (recentLogs.isEmpty()) {
                appendLine("(empty)")
            } else {
                recentLogs.forEach { appendLine(it) }
            }
            appendLine()
            appendLine("--- Stack Trace ---")
            appendLine(trace)
        }
        return DiagnosticReport(
            id = System.currentTimeMillis().toString(),
            timestamp = ts,
            reason = redactSensitive(reason),
            content = text,
        )
    }

    private fun saveReport(report: DiagnosticReport) {
        val obj = JSONObject()
            .put("id", report.id)
            .put("timestamp", report.timestamp)
            .put("reason", report.reason)
            .put("content", report.content)
        reportFile.writeText(obj.toString(), Charsets.UTF_8)
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = ins.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readElfLoadAlignments(file: File): String = runCatching {
        file.inputStream().use { ins ->
            val ehdr = ByteArray(64)
            if (ins.read(ehdr) < 64) return "invalid-elf"
            if (ehdr[0] != 0x7f.toByte() || ehdr[1] != 'E'.code.toByte()) return "not-elf"
            val is64 = ehdr[4].toInt() == 2
            if (!is64) return "elf32"
            val phoff = leLong(ehdr, 32)
            val phentsize = leShort(ehdr, 54)
            val phnum = leShort(ehdr, 56)
            val raf = java.io.RandomAccessFile(file, "r")
            raf.use { r ->
                val aligns = mutableListOf<String>()
                for (i in 0 until phnum) {
                    r.seek(phoff + i.toLong() * phentsize)
                    val ph = ByteArray(phentsize)
                    r.readFully(ph)
                    val pType = leInt(ph, 0)
                    if (pType == 1) { // PT_LOAD
                        val align = leLong(ph, 48)
                        aligns += "0x${align.toString(16)}"
                    }
                }
                aligns.joinToString(", ")
            }
        }
    }.getOrDefault("error")

    private fun leShort(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)

    private fun leInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or
            ((b[o + 1].toInt() and 0xff) shl 8) or
            ((b[o + 2].toInt() and 0xff) shl 16) or
            ((b[o + 3].toInt() and 0xff) shl 24)

    private fun leLong(b: ByteArray, o: Int): Long {
        var v = 0L
        for (i in 0 until 8) {
            v = v or ((b[o + i].toLong() and 0xff) shl (i * 8))
        }
        return v
    }

    companion object {
        private val SECRET_REGEX = Regex("(Bearer\\s+[A-Za-z0-9._-]+|sk-[A-Za-z0-9_-]{10,}|gsk_[A-Za-z0-9_-]{10,}|AIza[A-Za-z0-9_-]{10,})")
        fun redactSensitive(input: String): String = SECRET_REGEX.replace(input, "[REDACTED]")
    }
}
