package com.cue.pocketappbuilder.core.security

import okhttp3.Interceptor
import okhttp3.Response
import java.net.URI
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Single outbound network security gate enforcing HTTPS (except localhost/127.0.0.1 for tests)
 * and restricting hosts to Maven, Google SDK/AOSP, and the user-configured AI provider host.
 */
class HostAllowlistRegistry {
    private val staticAllowedHosts = setOf(
        "dl.google.com",
        "repo1.maven.org",
        "search.maven.org",
        "jitpack.io",
        "android.googlesource.com",
        "api.github.com",
        "github.com",
        "api.groq.com",
        "openrouter.ai",
        "generativelanguage.googleapis.com",
        "localhost",
        "127.0.0.1",
    )

    private val dynamicAiHosts = CopyOnWriteArraySet<String>()
    private val dynamicRepoHosts = CopyOnWriteArraySet<String>()

    fun allowAiProviderBaseUrl(baseUrl: String) {
        runCatching {
            val host = URI(baseUrl.trim()).host?.lowercase()
            if (!host.isNullOrBlank()) {
                dynamicAiHosts.add(host)
            }
        }
    }

    fun allowMavenRepositoryUrls(urls: Iterable<String>) {
        urls.forEach { raw ->
            runCatching {
                val uri = URI(raw.trim())
                val scheme = uri.scheme?.lowercase()
                val host = uri.host?.lowercase()
                val isLocal = host == "localhost" || host == "127.0.0.1"
                if (!host.isNullOrBlank() && (scheme == "https" || isLocal)) {
                    dynamicRepoHosts.add(host)
                }
            }
        }
    }

    fun isHostAllowed(host: String): Boolean {
        val lower = host.lowercase()
        return lower in staticAllowedHosts || lower in dynamicAiHosts || lower in dynamicRepoHosts
    }
}

class NetworkAllowlistInterceptor(
    private val registry: HostAllowlistRegistry,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val url = req.url
        val host = url.host.lowercase()
        val isLocalTest = host == "localhost" || host == "127.0.0.1"
        if (!url.isHttps && !isLocalTest) {
            throw SecurityException("Blocked insecure HTTP request to $host (HTTPS required)")
        }
        if (!registry.isHostAllowed(host)) {
            throw SecurityException("Blocked outbound request to non-allowlisted host: $host")
        }
        return chain.proceed(req)
    }
}
