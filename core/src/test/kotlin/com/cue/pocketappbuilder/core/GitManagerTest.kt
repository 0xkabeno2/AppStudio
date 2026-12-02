package com.cue.pocketappbuilder.core

import com.cue.pocketappbuilder.core.git.GitManager
import com.cue.pocketappbuilder.core.git.GitStatusState
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GitManagerTest {

    @Test
    fun `git manager init commit branch diff and github push work end to end`() {
        val dir = Files.createTempDirectory("git_mgr_test").toFile()
        val server = MockWebServer()
        server.start()
        try {
            GitManager.init(dir)
            assertTrue(GitManager.isInitialized(dir))
            assertEquals("main", GitManager.currentBranch(dir))

            val mainFile = File(dir, "app/src/main/java/App.java").apply { parentFile?.mkdirs() }
            mainFile.writeText("class App { int a = 1; }\n")
            val untracked = GitManager.status(dir)
            assertEquals(1, untracked.size)
            assertEquals(GitStatusState.UNTRACKED, untracked[0].state)

            val c1 = GitManager.commit(dir, "Initial import")
            assertEquals("Initial import", c1.message)
            assertTrue(GitManager.status(dir).isEmpty())

            GitManager.createBranch(dir, "feature/ui")
            assertEquals("feature/ui", GitManager.currentBranch(dir))
            mainFile.writeText("class App { int a = 2; }\n")

            val modified = GitManager.status(dir)
            assertEquals(GitStatusState.MODIFIED, modified.first().state)
            val diff = GitManager.diffFile(dir, "app/src/main/java/App.java")
            assertTrue(diff.contains("-class App { int a = 1; }"))
            assertTrue(diff.contains("+class App { int a = 2; }"))

            GitManager.commit(dir, "Update value")
            val log = GitManager.log(dir)
            assertEquals(2, log.size)

            server.enqueue(MockResponse().setResponseCode(404)) // GET existing file check
            server.enqueue(MockResponse().setResponseCode(201).setBody("{}")) // PUT file
            val pushRes = GitManager.pushToGitHub(
                repoDir = dir,
                ownerRepo = "octocat/demo",
                branch = "feature/ui",
                patToken = "ghp_test_token",
                okHttpClient = OkHttpClient(),
                apiBaseUrl = server.url("").toString().trimEnd('/'),
            )
            assertTrue(pushRes.ok)
            assertEquals(1, pushRes.filesSynced)
        } finally {
            server.shutdown()
            dir.deleteRecursively()
        }
    }
}
