package com.cue.pocketappbuilder.service

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Free tools (requirement L): library search and a local PocketBase database. Not device-tested. */
object FreeTools {
    data class Hit(val title: String, val subtitle: String, val value: String)

    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    private fun get(url: String, token: String? = null): JSONObject {
        val b = Request.Builder().url(url).header("User-Agent", "PocketAppStudio")
        if (!token.isNullOrBlank()) b.header("Authorization", "Bearer $token")
        http.newCall(b.build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) error("HTTP ${r.code}")
            return JSONObject(body)
        }
    }

    /** Maven Central search; value = group:artifact:version ready for Dependencies. */
    fun searchMaven(query: String): List<Hit> {
        val q = URLEncoder.encode(query, "UTF-8")
        val docs = get("https://search.maven.org/solrsearch/select?q=$q&rows=25&wt=json").getJSONObject("response").getJSONArray("docs")
        return (0 until docs.length()).map { i ->
            val d = docs.getJSONObject(i)
            val coord = "${d.getString("g")}:${d.getString("a")}:${d.optString("latestVersion", d.optString("v"))}"
            Hit(d.getString("a"), d.getString("g"), coord)
        }
    }

    /** GitHub repository search; value = clone URL. */
    fun searchGitHub(query: String, token: String?): List<Hit> {
        val q = URLEncoder.encode("$query language:kotlin OR language:java OR language:html", "UTF-8")
        val items = get("https://api.github.com/search/repositories?q=$q&per_page=25", token).getJSONArray("items")
        return (0 until items.length()).map { i ->
            val r = items.getJSONObject(i)
            val lic = r.optJSONObject("license")?.optString("spdx_id").orEmpty()
            Hit(r.getString("full_name"), "★${r.optInt("stargazers_count")} · ${lic.ifBlank { "no license" }} · ${r.optString("description").take(80)}",
                r.getString("clone_url"))
        }
    }
}

/** PocketBase (MIT) bundled as libpocketbase.so, served on 127.0.0.1:8090 with data in the app's files. */
object PocketBaseRunner {
    const val PORT = 8090
    const val ADMIN_URL = "http://127.0.0.1:8090/_/"
    @Volatile private var process: Process? = null

    fun binary(ctx: Context) = File(ctx.applicationInfo.nativeLibraryDir, "libpocketbase.so")
    fun available(ctx: Context) = binary(ctx).isFile
    fun running() = process?.isAlive == true

    fun start(ctx: Context): String {
        if (running()) return "Already running on port $PORT"
        val bin = binary(ctx)
        if (!bin.isFile) return "PocketBase isn't in this build (arm64 phones only)"
        val data = File(ctx.filesDir, "pocketbase/pb_data").apply { mkdirs() }
        val log = File(ctx.filesDir, "pocketbase/log.txt")
        process = ProcessBuilder(bin.absolutePath, "serve", "--http=127.0.0.1:$PORT", "--dir=${data.absolutePath}")
            .redirectErrorStream(true).redirectOutput(log).start()
        Thread.sleep(800)
        return if (running()) "Running at $ADMIN_URL" else "Stopped: " + log.readText().takeLast(300)
    }

    fun stop(): String {
        process?.destroy(); process = null
        return "Stopped"
    }
}
