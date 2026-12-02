package com.cue.pocketappbuilder.buildtools

import android.content.Context
import android.os.StatFs
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class DownloadProgress(
    val stage: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
)

class InsufficientStorageException(message: String) : IllegalStateException(message)
class SdkTermsNotAcceptedException(message: String) : IllegalStateException(message)

class SdkDownloader(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val platformUrl: String = ToolchainPins.PLATFORM_36_URL,
    private val lambdaStubsUrl: String = ToolchainPins.CORE_LAMBDA_STUBS_URL,
    private val minimumFreeBytes: Long = 1024L * 1024L * 1024L, // 1 GiB
) {
    val sdkRoot: File
        get() = File(context.filesDir, "toolchain/sdk").apply { mkdirs() }

    val androidJarFile: File
        get() = File(sdkRoot, "android-36.jar")

    val coreLambdaStubsFile: File
        get() = File(sdkRoot, "core-lambda-stubs.jar")

    fun availableFreeBytes(): Long {
        val stat = StatFs(context.filesDir.absolutePath)
        return stat.availableBytes
    }

    fun isAndroidJarValid(): Boolean =
        androidJarFile.exists() && ElfInspector.sha256(androidJarFile) == ToolchainPins.ANDROID_JAR_36_SHA256

    fun isCoreLambdaStubsValid(): Boolean =
        coreLambdaStubsFile.exists() && ElfInspector.sha256(coreLambdaStubsFile) == ToolchainPins.CORE_LAMBDA_STUBS_SHA256

    suspend fun downloadAndVerifySdk(
        termsAccepted: Boolean,
        forceRedownload: Boolean = false,
        onProgress: (DownloadProgress) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        if (!termsAccepted) {
            throw SdkTermsNotAcceptedException("Android SDK License terms must be accepted before downloading.")
        }
        val free = availableFreeBytes()
        if (free < minimumFreeBytes) {
            val freeMb = free / (1024 * 1024)
            throw InsufficientStorageException(
                "At least 1 GiB (1024 MiB) free storage is required to download and extract Android SDK Platform 36. Available: $freeMb MiB."
            )
        }

        if (forceRedownload || !isCoreLambdaStubsValid()) {
            onProgress(DownloadProgress("Downloading core-lambda-stubs.jar", 0, 0))
            downloadFileWithResume(
                url = lambdaStubsUrl,
                target = coreLambdaStubsFile,
                expectedSha256 = ToolchainPins.CORE_LAMBDA_STUBS_SHA256,
                decodeBase64 = lambdaStubsUrl.contains("format=TEXT"),
                onProgress = { got, total ->
                    onProgress(DownloadProgress("Downloading core-lambda-stubs.jar", got, total))
                },
            )
        }

        if (forceRedownload || !isAndroidJarValid()) {
            val zipFile = File(sdkRoot, "platform-36_r02.zip")
            val existingZipValid = zipFile.exists() && ElfInspector.sha256(zipFile) == ToolchainPins.PLATFORM_36_ZIP_SHA256
            if (!existingZipValid) {
                onProgress(DownloadProgress("Downloading platform-36_r02.zip", 0, 0))
                downloadFileWithResume(
                    url = platformUrl,
                    target = zipFile,
                    expectedSha256 = ToolchainPins.PLATFORM_36_ZIP_SHA256,
                    decodeBase64 = false,
                    onProgress = { got, total ->
                        onProgress(DownloadProgress("Downloading platform-36_r02.zip", got, total))
                    },
                )
            }
            onProgress(DownloadProgress("Extracting android.jar", 0, 0))
            extractAndroidJar(zipFile, androidJarFile)
            val jarSha = ElfInspector.sha256(androidJarFile)
            check(jarSha == ToolchainPins.ANDROID_JAR_36_SHA256) {
                androidJarFile.delete()
                "android.jar SHA-256 mismatch: expected ${ToolchainPins.ANDROID_JAR_36_SHA256}, got $jarSha"
            }
            zipFile.delete()
        }
    }

    internal fun downloadFileWithResume(
        url: String,
        target: File,
        expectedSha256: String,
        decodeBase64: Boolean,
        onProgress: (Long, Long) -> Unit,
    ) {
        val part = File(target.parentFile, "${target.name}.part")
        if (decodeBase64) {
            // googlesource ?format=TEXT returns base64 text directly
            val req = Request.Builder().url(url).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "HTTP ${resp.code} downloading $url" }
                val b64 = resp.body?.string() ?: error("Empty response body from $url")
                val decoded = Base64.decode(b64.replace("\n", "").replace("\r", ""), Base64.DEFAULT)
                val tmp = File(target.parentFile, ".tmp-${target.name}")
                tmp.writeBytes(decoded)
                val sha = ElfInspector.sha256(tmp)
                check(sha == expectedSha256) {
                    tmp.delete()
                    "SHA-256 mismatch for ${target.name}: expected $expectedSha256, got $sha"
                }
                tmp.renameTo(target)
                onProgress(decoded.size.toLong(), decoded.size.toLong())
            }
            return
        }

        val existingBytes = if (part.exists()) part.length() else 0L
        val reqBuilder = Request.Builder().url(url).get()
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            when {
                resp.code == 416 && existingBytes > 0L -> {
                    // Range not satisfiable; check if already complete
                }
                !resp.isSuccessful -> {
                    error("HTTP ${resp.code} downloading $url")
                }
                else -> {
                    val isResumed = resp.code == 206 && existingBytes > 0L
                    if (!isResumed && part.exists()) {
                        part.delete()
                    }
                    val contentLen = resp.body?.contentLength() ?: -1L
                    val total = if (isResumed && contentLen > 0) existingBytes + contentLen else contentLen
                    var written = if (isResumed) existingBytes else 0L
                    val bodyStream = resp.body?.byteStream() ?: error("Null response body from $url")
                    RandomAccessFile(part, "rw").use { raf ->
                        if (isResumed) raf.seek(existingBytes) else raf.setLength(0L)
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val read = bodyStream.read(buf)
                            if (read <= 0) break
                            raf.write(buf, 0, read)
                            written += read
                            onProgress(written, total)
                        }
                    }
                    if (total > 0 && part.length() != total) {
                        error("Incomplete download for ${target.name}: got ${part.length()} of $total bytes")
                    }
                }
            }
        }

        val sha = ElfInspector.sha256(part)
        if (sha != expectedSha256) {
            part.delete()
            error("SHA-256 mismatch for ${target.name}: expected $expectedSha256, got $sha")
        }
        if (target.exists()) target.delete()
        check(part.renameTo(target)) { "Failed to finalize ${target.name}" }
    }

    private fun extractAndroidJar(zipFile: File, destJar: File) {
        ZipInputStream(zipFile.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.endsWith("/android.jar") || entry.name == "android.jar") {
                    val tmp = File(destJar.parentFile, ".tmp-android.jar")
                    FileOutputStream(tmp).use { out -> zis.copyTo(out) }
                    if (destJar.exists()) destJar.delete()
                    check(tmp.renameTo(destJar)) { "Failed to move extracted android.jar" }
                    return
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        error("android.jar not found inside ${zipFile.name}")
    }
}
