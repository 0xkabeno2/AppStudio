package com.cue.pocketappbuilder.core.web

import com.cue.pocketappbuilder.core.cloud.GitHubCloudBuilder
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Website projects (requirement N). A website is a WebView app project whose site lives in
 * `app/src/main/assets/` (so "Turn into Android app" is a normal build). `.pab/website.json` marks it and,
 * for linked sites, stores the Git remote. Pull/Publish always take a backup first; Undo restores the newest one.
 * Not device-tested.
 */
object WebsiteManager {
    data class Info(val linkedUrl: String?, val branch: String?, val pagesUrl: String?)

    fun siteDir(projectRoot: File) = File(projectRoot, "app/src/main/assets")
    private fun marker(projectRoot: File) = File(projectRoot, ".pab/website.json")
    private fun backups(projectRoot: File) = File(projectRoot, ".pab/site-backups")

    fun isWebsite(projectRoot: File) = marker(projectRoot).isFile

    fun info(projectRoot: File): Info? = runCatching {
        val o = JSONObject(marker(projectRoot).readText())
        Info(o.optString("linkedUrl").ifBlank { null }, o.optString("branch").ifBlank { null }, o.optString("pagesUrl").ifBlank { null })
    }.getOrNull()

    fun writeInfo(projectRoot: File, info: Info) {
        marker(projectRoot).apply { parentFile?.mkdirs() }.writeText(
            JSONObject().put("linkedUrl", info.linkedUrl ?: "").put("branch", info.branch ?: "").put("pagesUrl", info.pagesUrl ?: "").toString(2),
        )
    }

    /** Turns a fresh WebView project into a website project with a starter page. */
    fun initStarter(projectRoot: File, title: String) {
        val site = siteDir(projectRoot).apply { mkdirs() }
        File(site, "index.html").writeText(
            """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>$title</title>
              <link rel="stylesheet" href="style.css">
            </head>
            <body>
              <main>
                <h1>$title</h1>
                <p>Describe your website in Chat and watch it change here.</p>
                <button id="hello">Say hello</button>
              </main>
              <script src="script.js"></script>
            </body>
            </html>
            """.trimIndent() + "\n",
        )
        File(site, "style.css").writeText(
            "body{font-family:system-ui,sans-serif;margin:0;padding:24px;background:#fff;color:#111}\n" +
                "@media (prefers-color-scheme: dark){body{background:#111;color:#eee}}\n" +
                "main{max-width:720px;margin:auto}button{padding:12px 20px;border-radius:24px;border:0;background:#3b6ef5;color:#fff}\n",
        )
        File(site, "script.js").writeText("document.getElementById('hello').onclick = () => alert('Hello!');\n")
        enableJavaScriptInHost(projectRoot)
        writeInfo(projectRoot, Info(null, null, null))
    }

    /** The WebView template ships with JavaScript off; websites need it on. */
    fun enableJavaScriptInHost(projectRoot: File) {
        File(projectRoot, "app/src/main/java").walkTopDown().filter { it.isFile && it.extension in setOf("java", "kt") }.forEach { f ->
            val s = f.readText()
            val t = s.replace("setJavaScriptEnabled(false)", "setJavaScriptEnabled(true)").replace("javaScriptEnabled = false", "javaScriptEnabled = true")
            if (t != s) f.writeText(t)
        }
    }

    /** Clones a linked site (GitHub repo) into the site folder. */
    fun linkGit(projectRoot: File, url: String, branch: String?, token: String?) {
        val site = siteDir(projectRoot)
        site.deleteRecursively()
        val cmd = Git.cloneRepository().setURI(url).setDirectory(site).setCloneAllBranches(false)
        if (!branch.isNullOrBlank()) cmd.setBranch(branch)
        creds(token)?.let { cmd.setCredentialsProvider(it) }
        val used = cmd.call().use { it.repository.branch }
        enableJavaScriptInHost(projectRoot)
        writeInfo(projectRoot, Info(url, used, null))
    }

    fun pull(projectRoot: File, token: String?): String {
        backup(projectRoot, "before-pull")
        Git.open(siteDir(projectRoot)).use { git ->
            val cmd = git.pull()
            creds(token)?.let { cmd.setCredentialsProvider(it) }
            val r = cmd.call()
            return if (r.isSuccessful) "Up to date with the live site" else "Pull needs attention: ${r.mergeResult?.mergeStatus}"
        }
    }

    /** Commits every change in the site folder and pushes it; hosts like Pages/Netlify/Vercel/Cloudflare redeploy on push. */
    fun publishGit(projectRoot: File, token: String?, message: String): String {
        backup(projectRoot, "before-publish")
        Git.open(siteDir(projectRoot)).use { git ->
            git.add().addFilepattern(".").call()
            git.add().addFilepattern(".").setUpdate(true).call()
            if (git.status().call().isClean) return "Nothing new to publish"
            git.commit().setMessage(message).setAuthor("Pocket App Studio", "pocket-app-studio@users.noreply.github.com").call()
            val push = git.push()
            creds(token)?.let { push.setCredentialsProvider(it) }
            push.call()
            return "Published"
        }
    }

    /** Publishes a non-linked site to a new public GitHub repo with Pages turned on. Returns the site URL. */
    fun publishToPages(projectRoot: File, token: String, repoName: String): String {
        backup(projectRoot, "before-publish")
        val gh = GitHubCloudBuilder(token)
        val repo = gh.createRepo(repoName, private = false)
        siteDir(projectRoot).walkTopDown().onEnter { it.name != ".git" }.filter { it.isFile }.forEach { f ->
            gh.putBytes(repo, f.relativeTo(siteDir(projectRoot)).invariantSeparatorsPath, f.readBytes(), "Publish ${f.name}")
        }
        val url = gh.enablePages(repo)
        val old = info(projectRoot)
        writeInfo(projectRoot, Info(old?.linkedUrl, old?.branch, url))
        return url
    }

    fun backup(projectRoot: File, label: String): File {
        val dir = backups(projectRoot).apply { mkdirs() }
        val out = File(dir, "${System.currentTimeMillis()}-$label.zip")
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            val site = siteDir(projectRoot)
            site.walkTopDown().onEnter { it.name != ".git" }.filter { it.isFile }.forEach { f ->
                zip.putNextEntry(ZipEntry(f.relativeTo(site).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        dir.listFiles()?.sortedByDescending { it.name }?.drop(10)?.forEach { it.delete() }
        return out
    }

    /** One-tap undo: restores the newest backup (the .git folder is kept). */
    fun undo(projectRoot: File): Boolean {
        val latest = backups(projectRoot).listFiles()?.maxByOrNull { it.name } ?: return false
        val site = siteDir(projectRoot)
        site.listFiles()?.filter { it.name != ".git" }?.forEach { it.deleteRecursively() }
        ZipInputStream(latest.inputStream().buffered()).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                val target = File(site, e.name).canonicalFile
                require(target.path.startsWith(site.canonicalPath)) { "Bad backup entry" }
                if (!e.isDirectory) { target.parentFile?.mkdirs(); target.outputStream().use { zip.copyTo(it) } }
                e = zip.nextEntry
            }
        }
        latest.delete()
        return true
    }

    private fun creds(token: String?) =
        token?.takeIf { it.isNotBlank() }?.let { UsernamePasswordCredentialsProvider("x-access-token", it) }
}
