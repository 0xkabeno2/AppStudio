package com.cue.pocketappbuilder.core.cloud

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Minimal GitHub REST client for cloud builds with the user's token (needs `repo` + `workflow` scopes).
 * Uses its own OkHttp client: artifact downloads redirect to Azure blob hosts outside the app allowlist;
 * OkHttp drops the Authorization header on cross-host redirects.
 */
class GitHubCloudBuilder(
    private val token: String,
    private val apiBase: String = "https://api.github.com",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build(),
) {
    data class RunInfo(val id: Long, val status: String, val conclusion: String, val htmlUrl: String)

    private val json = "application/json; charset=utf-8".toMediaType()

    private fun req(path: String) = Request.Builder().url(if (path.startsWith("http")) path else apiBase + path)
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")

    private fun call(r: Request): JSONObject = client.newCall(r).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) error("GitHub ${resp.code}: ${body.take(300)}")
        if (body.isBlank()) JSONObject() else JSONObject(body)
    }

    fun login(): String = call(req("/user").build()).getString("login")

    /** Creates a repo with a first commit (auto_init) and returns owner/name. */
    fun createRepo(name: String, private: Boolean = true): String {
        val body = JSONObject().put("name", name).put("private", private).put("auto_init", true)
            .put("description", "Built with Pocket App Studio").toString().toRequestBody(json)
        return call(req("/user/repos").post(body).build()).getString("full_name")
    }

    fun putFile(fullName: String, path: String, content: String, message: String) {
        val body = JSONObject().put("message", message)
            .put("content", Base64.getEncoder().encodeToString(content.toByteArray()))
            .toString().toRequestBody(json)
        call(req("/repos/$fullName/contents/$path").put(body).build())
    }

    fun putBytes(fullName: String, path: String, bytes: ByteArray, message: String) {
        val body = JSONObject().put("message", message)
            .put("content", Base64.getEncoder().encodeToString(bytes))
            .toString().toRequestBody(json)
        call(req("/repos/$fullName/contents/$path").put(body).build())
    }

    /** Turns on GitHub Pages from the default branch root and returns the site URL. */
    fun enablePages(fullName: String): String {
        val body = JSONObject().put("source", JSONObject().put("branch", "main").put("path", "/")).toString().toRequestBody(json)
        val res = runCatching { call(req("/repos/$fullName/pages").post(body).build()) }.getOrNull()
        return res?.optString("html_url")?.ifBlank { null }
            ?: "https://${fullName.substringBefore('/').lowercase()}.github.io/${fullName.substringAfter('/')}/"
    }

    fun latestRun(fullName: String): RunInfo? {
        val runs = call(req("/repos/$fullName/actions/runs?per_page=1").build()).optJSONArray("workflow_runs")
        if (runs == null || runs.length() == 0) return null
        val r = runs.getJSONObject(0)
        return RunInfo(r.getLong("id"), r.optString("status"), r.optString("conclusion", ""), r.optString("html_url"))
    }

    /** Downloads the run's first artifact and extracts the first .apk into [dest]. */
    fun downloadApk(fullName: String, runId: Long, dest: File): File {
        val arts = call(req("/repos/$fullName/actions/runs/$runId/artifacts").build()).getJSONArray("artifacts")
        require(arts.length() > 0) { "The run has no artifacts" }
        val url = arts.getJSONObject(0).getString("archive_download_url")
        client.newCall(req(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) error("Artifact download ${resp.code}")
            ZipInputStream(resp.body!!.byteStream()).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    if (!e.isDirectory && e.name.endsWith(".apk")) {
                        dest.parentFile?.mkdirs()
                        dest.outputStream().use { zip.copyTo(it) }
                        return dest
                    }
                    e = zip.nextEntry
                }
            }
        }
        error("No .apk inside the artifact")
    }
}
