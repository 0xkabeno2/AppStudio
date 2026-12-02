package com.cue.pocketappbuilder.core.git

import com.github.difflib.DiffUtils
import com.github.difflib.UnifiedDiffUtils
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Base64

enum class GitStatusState {
    ADDED,
    MODIFIED,
    DELETED,
    UNTRACKED,
}

data class GitFileStatus(
    val relativePath: String,
    val state: GitStatusState,
)

data class GitCommitRecord(
    val id: String,
    val branch: String,
    val message: String,
    val author: String,
    val timestampMs: Long,
    val parentId: String? = null,
    val files: Map<String, String> = emptyMap(), // relPath -> sha256
)

data class GitPushResult(
    val ok: Boolean,
    val filesSynced: Int,
    val detail: String,
)

/**
 * Pure-Kotlin .git metadata & GitHub REST synchronization engine safe on Android ART
 * (avoids desktop JGit java.lang.management / ManagementFactory traps).
 */
object GitManager {

    private val ignoredPrefixes = listOf(".git/", ".pab/", "build/")

    fun isInitialized(repoDir: File): Boolean = File(repoDir, ".git/HEAD").exists()

    fun init(repoDir: File, defaultBranch: String = "main") {
        val gitDir = File(repoDir, ".git").apply { mkdirs() }
        File(gitDir, "refs/heads").mkdirs()
        File(gitDir, "pab-objects").mkdirs()
        File(gitDir, "HEAD").writeText("ref: refs/heads/$defaultBranch\n")
        val branchRef = File(gitDir, "refs/heads/$defaultBranch")
        if (!branchRef.exists()) branchRef.writeText("")
    }

    fun currentBranch(repoDir: File): String {
        val headFile = File(repoDir, ".git/HEAD")
        if (!headFile.exists()) return "main"
        val raw = headFile.readText().trim()
        return raw.removePrefix("ref: refs/heads/").ifBlank { "main" }
    }

    fun listBranches(repoDir: File): List<String> {
        val headsDir = File(repoDir, ".git/refs/heads")
        if (!headsDir.exists()) return listOf("main")
        return headsDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
            .ifEmpty { listOf("main") }
    }

    fun createBranch(repoDir: File, branchName: String) {
        if (!isInitialized(repoDir)) init(repoDir)
        val clean = branchName.trim().replace(Regex("[^A-Za-z0-9._/-]+"), "-")
        require(clean.isNotEmpty()) { "Branch name cannot be empty" }
        val headCommit = headCommitId(repoDir, currentBranch(repoDir)).orEmpty()
        val refFile = File(repoDir, ".git/refs/heads/$clean").apply { parentFile?.mkdirs() }
        refFile.writeText(headCommit)
        File(repoDir, ".git/HEAD").writeText("ref: refs/heads/$clean\n")
    }

    fun checkoutBranch(repoDir: File, branchName: String) {
        val refFile = File(repoDir, ".git/refs/heads/$branchName")
        require(refFile.exists()) { "Branch '$branchName' does not exist" }
        File(repoDir, ".git/HEAD").writeText("ref: refs/heads/$branchName\n")
    }

    fun status(repoDir: File): List<GitFileStatus> {
        if (!isInitialized(repoDir)) return emptyList()
        val lastCommit = headCommitId(repoDir, currentBranch(repoDir))?.let { readCommit(repoDir, it) }
        val committed = lastCommit?.files.orEmpty()
        val working = scanWorkingTreeHashes(repoDir)

        val statuses = mutableListOf<GitFileStatus>()
        working.forEach { (rel, hash) ->
            val oldHash = committed[rel]
            when {
                oldHash == null -> statuses += GitFileStatus(rel, if (committed.isEmpty()) GitStatusState.UNTRACKED else GitStatusState.ADDED)
                oldHash != hash -> statuses += GitFileStatus(rel, GitStatusState.MODIFIED)
            }
        }
        committed.keys.filter { it !in working }.forEach { deletedPath ->
            statuses += GitFileStatus(deletedPath, GitStatusState.DELETED)
        }
        return statuses.sortedBy { it.relativePath }
    }

    fun commit(
        repoDir: File,
        message: String,
        author: String = "Pocket App Studio",
    ): GitCommitRecord {
        if (!isInitialized(repoDir)) init(repoDir)
        val branch = currentBranch(repoDir)
        val parent = headCommitId(repoDir, branch)?.takeIf { it.isNotBlank() }
        val working = scanWorkingTreeHashes(repoDir)
        val ts = System.currentTimeMillis()
        val idInput = "$branch|$parent|$ts|$message|${working.entries.joinToString(",")}"
        val commitId = sha256Hex(idInput.toByteArray()).take(16)

        val snapDir = File(repoDir, ".git/pab-objects/trees/$commitId").apply { mkdirs() }
        working.keys.forEach { rel ->
            val src = File(repoDir, rel)
            if (src.exists()) {
                val dst = File(snapDir, rel)
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
            }
        }

        val record = GitCommitRecord(
            id = commitId,
            branch = branch,
            message = message.ifBlank { "Commit changes" },
            author = author,
            timestampMs = ts,
            parentId = parent,
            files = working,
        )
        writeCommit(repoDir, record)
        val refFile = File(repoDir, ".git/refs/heads/$branch").apply { parentFile?.mkdirs() }
        refFile.writeText(commitId)
        return record
    }

    fun log(repoDir: File, limit: Int = 30): List<GitCommitRecord> {
        if (!isInitialized(repoDir)) return emptyList()
        val out = mutableListOf<GitCommitRecord>()
        var cur = headCommitId(repoDir, currentBranch(repoDir))
        while (!cur.isNullOrBlank() && out.size < limit) {
            val rec = readCommit(repoDir, cur) ?: break
            out += rec
            cur = rec.parentId
        }
        return out
    }

    fun diffFile(repoDir: File, relativePath: String): String {
        val branch = currentBranch(repoDir)
        val headId = headCommitId(repoDir, branch)
        val committedFile = if (!headId.isNullOrBlank()) File(repoDir, ".git/pab-objects/trees/$headId/$relativePath") else null
        val oldLines = if (committedFile != null && committedFile.exists()) committedFile.readLines() else emptyList()
        val curFile = File(repoDir, relativePath)
        val newLines = if (curFile.exists()) curFile.readLines() else emptyList()
        val patch = DiffUtils.diff(oldLines, newLines)
        return UnifiedDiffUtils.generateUnifiedDiff("a/$relativePath", "b/$relativePath", oldLines, patch, 3)
            .joinToString("\n")
    }

    fun pushToGitHub(
        repoDir: File,
        ownerRepo: String, // e.g. "user/repo"
        branch: String,
        patToken: String,
        okHttpClient: OkHttpClient,
        apiBaseUrl: String = "https://api.github.com",
    ): GitPushResult {
        require(ownerRepo.contains("/")) { "Use owner/repo format (e.g. octocat/my-app)" }
        require(patToken.isNotBlank()) { "GitHub Personal Access Token (PAT) required" }

        val files = scanWorkingTreeHashes(repoDir).keys.sorted()
        var pushed = 0
        val cleanBase = apiBaseUrl.trimEnd('/')

        for (rel in files) {
            val file = File(repoDir, rel)
            val contentB64 = Base64.getEncoder().encodeToString(file.readBytes())
            val itemUrl = "$cleanBase/repos/$ownerRepo/contents/$rel"

            // Check existing SHA so updates succeed cleanly
            val getReq = Request.Builder()
                .url("$itemUrl?ref=$branch")
                .header("Authorization", "Bearer $patToken")
                .header("Accept", "application/vnd.github+json")
                .build()
            val existingSha = runCatching {
                okHttpClient.newCall(getReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        JSONObject(resp.body?.string().orEmpty()).optString("sha", "")
                    } else {
                        ""
                    }
                }
            }.getOrDefault("")

            val bodyJson = JSONObject().apply {
                put("message", "Sync $rel from Pocket App Studio")
                put("content", contentB64)
                put("branch", branch)
                if (existingSha.isNotBlank()) put("sha", existingSha)
            }
            val putReq = Request.Builder()
                .url(itemUrl)
                .header("Authorization", "Bearer $patToken")
                .header("Accept", "application/vnd.github+json")
                .put(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(putReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty().take(300)
                    return GitPushResult(false, pushed, "GitHub API ${resp.code} on $rel: $err")
                }
                pushed++
            }
        }
        return GitPushResult(true, pushed, "Pushed $pushed file(s) to $ownerRepo ($branch)")
    }

    private fun headCommitId(repoDir: File, branch: String): String? {
        val refFile = File(repoDir, ".git/refs/heads/$branch")
        return if (refFile.exists()) refFile.readText().trim().ifBlank { null } else null
    }

    private fun writeCommit(repoDir: File, rec: GitCommitRecord) {
        val commitsDir = File(repoDir, ".git/pab-objects/commits").apply { mkdirs() }
        val json = JSONObject().apply {
            put("id", rec.id)
            put("branch", rec.branch)
            put("message", rec.message)
            put("author", rec.author)
            put("timestampMs", rec.timestampMs)
            put("parentId", rec.parentId ?: JSONObject.NULL)
            val filesObj = JSONObject()
            rec.files.forEach { (k, v) -> filesObj.put(k, v) }
            put("files", filesObj)
        }
        File(commitsDir, "${rec.id}.json").writeText(json.toString(2))
    }

    private fun readCommit(repoDir: File, id: String): GitCommitRecord? {
        val f = File(repoDir, ".git/pab-objects/commits/$id.json")
        if (!f.exists()) return null
        return runCatching {
            val obj = JSONObject(f.readText())
            val filesObj = obj.optJSONObject("files") ?: JSONObject()
            val filesMap = buildMap<String, String> {
                filesObj.keys().forEach { k -> put(k, filesObj.getString(k)) }
            }
            GitCommitRecord(
                id = obj.getString("id"),
                branch = obj.optString("branch", "main"),
                message = obj.optString("message", ""),
                author = obj.optString("author", ""),
                timestampMs = obj.optLong("timestampMs", 0L),
                parentId = obj.optString("parentId").takeIf { it.isNotBlank() && it != "null" },
                files = filesMap,
            )
        }.getOrNull()
    }

    private fun scanWorkingTreeHashes(repoDir: File): Map<String, String> {
        val map = linkedMapOf<String, String>()
        repoDir.walkTopDown()
            .onEnter { dir ->
                dir == repoDir || (!dir.name.startsWith(".git") && dir.name != ".pab" && dir.name != "build")
            }
            .filter { f ->
                f.isFile &&
                    !f.name.endsWith(".jks") &&
                    !f.name.endsWith(".p12")
            }
            .forEach { file ->
                val rel = file.relativeTo(repoDir).path.replace('\\', '/')
                if (ignoredPrefixes.none { rel.startsWith(it) }) {
                    map[rel] = sha256Hex(file.readBytes())
                }
            }
        return map
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
