package com.cue.pocketappbuilder.buildtools

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class IssueSeverity { ERROR, WARNING }

data class BuildIssue(
    val file: String,
    val line: Int,
    val col: Int,
    val severity: IssueSeverity,
    val message: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("file", file)
        .put("line", line)
        .put("col", col)
        .put("severity", severity.name)
        .put("message", message)

    companion object {
        fun fromJson(obj: JSONObject): BuildIssue = BuildIssue(
            file = obj.optString("file"),
            line = obj.optInt("line", 1),
            col = obj.optInt("col", 1),
            severity = runCatching { IssueSeverity.valueOf(obj.optString("severity", "ERROR")) }
                .getOrDefault(IssueSeverity.ERROR),
            message = obj.optString("message"),
        )
    }
}

data class BuildStepResult(
    val name: String,
    val ok: Boolean,
    val cached: Boolean,
    val durationMs: Long,
    val detail: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("ok", ok)
        .put("cached", cached)
        .put("durationMs", durationMs)
        .put("detail", detail)

    companion object {
        fun fromJson(obj: JSONObject): BuildStepResult = BuildStepResult(
            name = obj.optString("name"),
            ok = obj.optBoolean("ok"),
            cached = obj.optBoolean("cached"),
            durationMs = obj.optLong("durationMs"),
            detail = obj.optString("detail"),
        )
    }
}

data class BuildResult(
    val ok: Boolean,
    val variant: String,
    val apkPath: String?,
    val sizeBytes: Long,
    val durationMs: Long,
    val steps: List<BuildStepResult>,
    val issues: List<BuildIssue>,
    val logTail: List<String>,
) {
    fun toJson(): String {
        val obj = JSONObject()
            .put("ok", ok)
            .put("variant", variant)
            .put("apkPath", apkPath ?: JSONObject.NULL)
            .put("sizeBytes", sizeBytes)
            .put("durationMs", durationMs)
        val stepsArr = JSONArray()
        steps.forEach { stepsArr.put(it.toJson()) }
        obj.put("steps", stepsArr)
        val issuesArr = JSONArray()
        issues.forEach { issuesArr.put(it.toJson()) }
        obj.put("issues", issuesArr)
        val tailArr = JSONArray()
        logTail.takeLast(150).forEach { tailArr.put(it) }
        obj.put("logTail", tailArr)
        return obj.toString(2)
    }

    companion object {
        fun fromJson(raw: String): BuildResult {
            val obj = JSONObject(raw)
            val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
            val issuesArr = obj.optJSONArray("issues") ?: JSONArray()
            val tailArr = obj.optJSONArray("logTail") ?: JSONArray()
            return BuildResult(
                ok = obj.optBoolean("ok"),
                variant = obj.optString("variant", "debug"),
                apkPath = if (obj.isNull("apkPath")) null else obj.optString("apkPath"),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                durationMs = obj.optLong("durationMs", 0L),
                steps = (0 until stepsArr.length()).map { BuildStepResult.fromJson(stepsArr.getJSONObject(it)) },
                issues = (0 until issuesArr.length()).map { BuildIssue.fromJson(issuesArr.getJSONObject(it)) },
                logTail = (0 until tailArr.length()).map { tailArr.getString(it) },
            )
        }
    }
}

data class BundleResult(
    val ok: Boolean,
    val aabPath: String?,
    val sizeBytes: Long,
    val durationMs: Long,
    val message: String,
    val logTail: List<String> = emptyList(),
)

interface BuildBackend {
    suspend fun build(
        projectRoot: File,
        variant: String = "debug",
        releasePassword: String? = null,
        onLog: (String) -> Unit = {},
        onStep: (String) -> Unit = {},
    ): BuildResult

    suspend fun buildBundle(
        projectRoot: File,
        variant: String = "release",
        releasePassword: String? = null,
        onLog: (String) -> Unit = {},
        onStep: (String) -> Unit = {},
    ): BundleResult = BundleResult(
        ok = false,
        aabPath = null,
        sizeBytes = 0L,
        durationMs = 0L,
        message = "AAB export is not implemented for this backend.",
    )
}

data class KotlinCompileRequest(
    val kotlinFiles: List<File>,
    val javaFiles: List<File>,
    val classpathJars: List<File>,
    val outputClassesDir: File,
    val javaLevel: String,
    val moduleName: String,
    val projectRoot: File?,
    val enableCompose: Boolean = false,
)

data class KotlinCompileResult(
    val ok: Boolean,
    val issues: List<BuildIssue>,
    val logs: List<String> = emptyList(),
)

interface KotlinCompilerHook {
    suspend fun compileKotlin(
        request: KotlinCompileRequest,
        onLog: (String) -> Unit,
    ): KotlinCompileResult
}
