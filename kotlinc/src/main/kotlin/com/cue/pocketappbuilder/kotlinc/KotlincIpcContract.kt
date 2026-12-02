package com.cue.pocketappbuilder.kotlinc

import android.os.Bundle
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.KotlinCompileRequest
import com.cue.pocketappbuilder.buildtools.KotlinCompileResult
import org.json.JSONArray
import java.io.File

internal object KotlincIpcContract {
    const val MSG_COMPILE_REQUEST = 1
    const val MSG_COMPILE_RESPONSE = 2
    const val MSG_PING = 3
    const val MSG_PONG = 4

    const val KEY_REQUEST_ID = "request_id"
    const val KEY_KOTLIN_FILES = "kotlin_files"
    const val KEY_JAVA_FILES = "java_files"
    const val KEY_CLASSPATH_JARS = "classpath_jars"
    const val KEY_OUTPUT_CLASSES_DIR = "output_classes_dir"
    const val KEY_JAVA_LEVEL = "java_level"
    const val KEY_MODULE_NAME = "module_name"
    const val KEY_PROJECT_ROOT = "project_root"
    const val KEY_ENABLE_COMPOSE = "enable_compose"

    const val KEY_OK = "ok"
    const val KEY_ISSUES_JSON = "issues_json"
    const val KEY_LOGS = "logs"

    fun encodeRequest(requestId: String, request: KotlinCompileRequest): Bundle =
        Bundle().apply {
            putString(KEY_REQUEST_ID, requestId)
            putStringArrayList(KEY_KOTLIN_FILES, ArrayList(request.kotlinFiles.map { it.absolutePath }))
            putStringArrayList(KEY_JAVA_FILES, ArrayList(request.javaFiles.map { it.absolutePath }))
            putStringArrayList(KEY_CLASSPATH_JARS, ArrayList(request.classpathJars.map { it.absolutePath }))
            putString(KEY_OUTPUT_CLASSES_DIR, request.outputClassesDir.absolutePath)
            putString(KEY_JAVA_LEVEL, request.javaLevel)
            putString(KEY_MODULE_NAME, request.moduleName)
            request.projectRoot?.let { putString(KEY_PROJECT_ROOT, it.absolutePath) }
            putBoolean(KEY_ENABLE_COMPOSE, request.enableCompose)
        }

    fun decodeRequest(bundle: Bundle): Pair<String, KotlinCompileRequest> {
        val requestId = bundle.getString(KEY_REQUEST_ID).orEmpty()
        val kotlinFiles = bundle.getStringArrayList(KEY_KOTLIN_FILES).orEmpty().map(::File)
        val javaFiles = bundle.getStringArrayList(KEY_JAVA_FILES).orEmpty().map(::File)
        val classpathJars = bundle.getStringArrayList(KEY_CLASSPATH_JARS).orEmpty().map(::File)
        val outputDir = File(bundle.getString(KEY_OUTPUT_CLASSES_DIR).orEmpty())
        val javaLevel = bundle.getString(KEY_JAVA_LEVEL, "1.8")
        val moduleName = bundle.getString(KEY_MODULE_NAME, "app")
        val projectRoot = bundle.getString(KEY_PROJECT_ROOT)?.takeIf { it.isNotBlank() }?.let(::File)
        val enableCompose = bundle.getBoolean(KEY_ENABLE_COMPOSE, false)
        return requestId to KotlinCompileRequest(
            kotlinFiles = kotlinFiles,
            javaFiles = javaFiles,
            classpathJars = classpathJars,
            outputClassesDir = outputDir,
            javaLevel = javaLevel,
            moduleName = moduleName,
            projectRoot = projectRoot,
            enableCompose = enableCompose,
        )
    }

    fun encodeResponse(requestId: String, result: KotlinCompileResult): Bundle {
        val arr = JSONArray()
        result.issues.forEach { arr.put(it.toJson()) }
        return Bundle().apply {
            putString(KEY_REQUEST_ID, requestId)
            putBoolean(KEY_OK, result.ok)
            putString(KEY_ISSUES_JSON, arr.toString())
            putStringArrayList(KEY_LOGS, ArrayList(result.logs.takeLast(200)))
        }
    }

    fun decodeResponse(bundle: Bundle): Pair<String, KotlinCompileResult> {
        val requestId = bundle.getString(KEY_REQUEST_ID).orEmpty()
        val ok = bundle.getBoolean(KEY_OK, false)
        val rawIssues = bundle.getString(KEY_ISSUES_JSON, "[]")
        val issues = runCatching {
            val arr = JSONArray(rawIssues)
            (0 until arr.length()).map { BuildIssue.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        val logs = bundle.getStringArrayList(KEY_LOGS).orEmpty()
        return requestId to KotlinCompileResult(ok = ok, issues = issues, logs = logs)
    }
}
