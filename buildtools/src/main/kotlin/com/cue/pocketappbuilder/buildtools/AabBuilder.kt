package com.cue.pocketappbuilder.buildtools

import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin Android App Bundle (.aab) assembler and JAR signer using libaapt2.so (--proto-format)
 * and PKCS#7/JAR v1 signatures. Zero desktop bundletool/gRPC/sun.security bloat on ART.
 */
object AabBuilder {

    fun assembleBundle(
        protoResourcesZip: File,
        dexFiles: List<File>,
        assetsDirs: List<File>,
        jniDirs: List<File>,
        outputAab: File,
        signingKey: Pair<PrivateKey, X509Certificate>? = null,
    ): File {
        outputAab.parentFile?.mkdirs()
        val entries = linkedMapOf<String, ByteArray>()

        // 1. BundleConfig.pb at archive root
        entries["BundleConfig.pb"] = encodeBundleConfigPb()

        // 2. Proto-format base module resources + manifest from aapt2 link --proto-format
        ZipInputStream(protoResourcesZip.inputStream()).use { zis ->
            var ze = zis.nextEntry
            while (ze != null) {
                if (!ze.isDirectory) {
                    val data = zis.readBytes()
                    val destName = when (ze.name) {
                        "AndroidManifest.xml" -> "base/manifest/AndroidManifest.xml"
                        else -> "base/${ze.name}"
                    }
                    entries[destName] = data
                }
                zis.closeEntry()
                ze = zis.nextEntry
            }
        }

        // 3. Compiled DEX files
        dexFiles.sortedBy { it.name }.forEach { dex ->
            if (dex.exists()) {
                entries["base/dex/${dex.name}"] = dex.readBytes()
            }
        }

        // 4. Assets
        for (dir in assetsDirs) {
            if (!dir.isDirectory) continue
            dir.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(dir).path.replace('\\', '/')
                entries["base/assets/$rel"] = f.readBytes()
            }
        }

        // 5. Native libraries
        for (dir in jniDirs) {
            if (!dir.isDirectory) continue
            dir.walkTopDown().filter { it.isFile && it.extension == "so" }.forEach { f ->
                val rel = f.relativeTo(dir).path.replace('\\', '/')
                entries["base/lib/$rel"] = f.readBytes()
            }
        }

        // 6. Optional JAR signature for Google Play upload
        if (signingKey != null) {
            val (privKey, cert) = signingKey
            val signatureEntries = buildJarSignatureEntries(entries, privKey, cert)
            entries.putAll(signatureEntries)
        }

        val tmp = File(outputAab.parentFile, ".tmp-${outputAab.name}")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        if (outputAab.exists()) outputAab.delete()
        check(tmp.renameTo(outputAab)) { "Failed to finalize AAB bundle ${outputAab.name}" }
        return outputAab
    }

    /**
     * Encodes minimal valid proto3 android.bundle.BundleConfig:
     * message BundleConfig { Bundletool bundletool = 1; Optimizations optimizations = 2; }
     *   Bundletool { string version = 2; }
     *   Optimizations { UncompressNativeLibraries uncompress_native_libraries = 3; }
     */
    internal fun encodeBundleConfigPb(bundletoolVersion: String = "1.17.1"): ByteArray {
        val verBytes = bundletoolVersion.toByteArray(Charsets.UTF_8)
        val bundletoolMsg = protoBytes(2, verBytes)
        val uncompressMsg = protoVarint(1, 1L) // enabled = true
        val optimizationsMsg = protoBytes(3, uncompressMsg)
        return protoBytes(1, bundletoolMsg) + protoBytes(2, optimizationsMsg)
    }

    private fun protoBytes(fieldNumber: Int, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        writeVarint(out, ((fieldNumber shl 3) or 2).toLong())
        writeVarint(out, payload.size.toLong())
        out.write(payload)
        return out.toByteArray()
    }

    private fun protoVarint(fieldNumber: Int, value: Long): ByteArray {
        val out = ByteArrayOutputStream()
        writeVarint(out, ((fieldNumber shl 3) or 0).toLong())
        writeVarint(out, value)
        return out.toByteArray()
    }

    private fun writeVarint(out: ByteArrayOutputStream, rawValue: Long) {
        var v = rawValue
        while ((v and 0x7fL.inv()) != 0L) {
            out.write(((v and 0x7fL) or 0x80L).toInt())
            v = v ushr 7
        }
        out.write((v and 0x7fL).toInt())
    }

    private fun buildJarSignatureEntries(
        contentEntries: Map<String, ByteArray>,
        privateKey: PrivateKey,
        cert: X509Certificate,
    ): Map<String, ByteArray> {
        val b64 = Base64.getEncoder()
        val sha256 = MessageDigest.getInstance("SHA-256")
        val manifestSb = StringBuilder().apply {
            append("Manifest-Version: 1.0\r\n")
            append("Created-By: Pocket App Studio AabBuilder\r\n\r\n")
        }
        val sfBodySb = StringBuilder()

        for ((name, bytes) in contentEntries) {
            if (name.startsWith("META-INF/")) continue
            val digestB64 = b64.encodeToString(sha256.digest(bytes))
            val section = "Name: $name\r\nSHA-256-Digest: $digestB64\r\n\r\n"
            manifestSb.append(section)
            val sectionDigest = b64.encodeToString(sha256.digest(section.toByteArray(Charsets.UTF_8)))
            sfBodySb.append("Name: $name\r\nSHA-256-Digest: $sectionDigest\r\n\r\n")
        }

        val manifestBytes = manifestSb.toString().toByteArray(Charsets.UTF_8)
        val manifestDigestB64 = b64.encodeToString(sha256.digest(manifestBytes))
        val sfHeader = "Signature-Version: 1.0\r\nCreated-By: Pocket App Studio AabBuilder\r\nSHA-256-Digest-Manifest: $manifestDigestB64\r\n\r\n"
        val sfBytes = (sfHeader + sfBodySb.toString()).toByteArray(Charsets.UTF_8)

        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(privateKey)
        sig.update(sfBytes)
        val sigBytes = sig.sign()

        val pkcs7Block = buildCmsSignedData(cert, sigBytes)
        return linkedMapOf(
            "META-INF/MANIFEST.MF" to manifestBytes,
            "META-INF/CERT.SF" to sfBytes,
            "META-INF/CERT.RSA" to pkcs7Block,
        )
    }

    private fun buildCmsSignedData(cert: X509Certificate, signatureBytes: ByteArray): ByteArray {
        val sha256Oid = derOid(intArrayOf(2, 16, 840, 1, 101, 3, 4, 2, 1))
        val rsaOid = derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 1))
        val dataOid = derOid(intArrayOf(1, 2, 840, 113549, 1, 7, 1))
        val signedDataOid = derOid(intArrayOf(1, 2, 840, 113549, 1, 7, 2))

        val digestAlgId = derSequence(sha256Oid, byteArrayOf(0x05, 0x00))
        val sigAlgId = derSequence(rsaOid, byteArrayOf(0x05, 0x00))

        val issuerAndSerial = derSequence(
            cert.issuerX500Principal.encoded,
            derInteger(cert.serialNumber),
        )
        val signerInfo = derSequence(
            derInteger(BigInteger.ONE), // version 1
            issuerAndSerial,
            digestAlgId,
            sigAlgId,
            derTag(0x04, signatureBytes),
        )
        val signedData = derSequence(
            derInteger(BigInteger.ONE), // version 1
            derSet(digestAlgId),
            derSequence(dataOid), // external content (detached .SF)
            derTag(0xA0, cert.encoded), // certificates [0] IMPLICIT
            derSet(signerInfo),
        )
        return derSequence(
            signedDataOid,
            derTag(0xA0, signedData),
        )
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val len = content.size
        val lenBytes = when {
            len < 128 -> byteArrayOf(len.toByte())
            len <= 0xff -> byteArrayOf(0x81.toByte(), len.toByte())
            len <= 0xffff -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), len.toByte())
            else -> byteArrayOf(0x83.toByte(), (len shr 16).toByte(), (len shr 8).toByte(), len.toByte())
        }
        return byteArrayOf(tag.toByte()) + lenBytes + content
    }

    private fun derSequence(vararg parts: ByteArray): ByteArray = derTag(0x30, concat(*parts))
    private fun derSet(vararg parts: ByteArray): ByteArray = derTag(0x31, concat(*parts))
    private fun derInteger(v: BigInteger): ByteArray = derTag(0x02, v.toByteArray())

    private fun derOid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = ArrayDeque<Int>()
            stack.addFirst(v and 0x7f)
            v = v ushr 7
            while (v > 0) {
                stack.addFirst((v and 0x7f) or 0x80)
                v = v ushr 7
            }
            stack.forEach { out.write(it) }
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val res = ByteArray(parts.sumOf { it.size })
        var pos = 0
        for (p in parts) {
            System.arraycopy(p, 0, res, pos, p.size)
            pos += p.size
        }
        return res
    }
}
