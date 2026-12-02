package com.cue.pocketappbuilder.buildtools

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Date
import javax.security.auth.x500.X500Principal

data class ReleaseKeyInfo(
    val alias: String,
    val fileName: String,
    val subjectDn: String,
    val createdAt: Long,
)

class ApkSigningManager(private val context: Context) {

    companion object {
        private const val DEBUG_KEYSTORE_ALIAS = "pocket_app_studio_proj_debug_v1"
    }

    val keystoresDir: File
        get() = File(context.filesDir, "keystores").apply { mkdirs() }

    fun signAndVerifyDebug(unsignedApk: File, signedApk: File, minSdk: Int = 26) {
        val (privateKey, cert) = getOrCreateDebugCredentials()
        signAndVerify(unsignedApk, signedApk, privateKey, cert, "PocketDebug", minSdk = minSdk)
    }

    fun signAndVerifyRelease(
        unsignedApk: File,
        signedApk: File,
        alias: String,
        password: String,
        minSdk: Int = 26,
    ) {
        val (key, cert) = getReleaseSigningCredentials(alias, password)
        signAndVerify(unsignedApk, signedApk, key, cert, alias, minSdk = minSdk)
    }

    fun getDebugSigningCredentials(): Pair<PrivateKey, X509Certificate> = getOrCreateDebugCredentials()

    fun getReleaseSigningCredentials(alias: String, password: String): Pair<PrivateKey, X509Certificate> {
        val p12File = File(keystoresDir, "$alias.p12")
        require(p12File.exists()) { "Release keystore '$alias' not found." }
        val ks = KeyStore.getInstance("PKCS12")
        FileInputStream(p12File).use { ks.load(it, password.toCharArray()) }
        val key = ks.getKey(alias, password.toCharArray()) as? PrivateKey
            ?: error("Invalid keystore password or missing private key for alias '$alias'.")
        val cert = ks.getCertificate(alias) as? X509Certificate
            ?: error("Missing X509 certificate for alias '$alias'.")
        return key to cert
    }

    private fun signAndVerify(
        unsignedApk: File,
        signedApk: File,
        privateKey: PrivateKey,
        cert: X509Certificate,
        signerName: String,
        minSdk: Int = 26,
    ) {
        val signerConfig = ApkSigner.SignerConfig.Builder(
            signerName,
            privateKey,
            listOf(cert),
        ).build()

        val enableV1 = minSdk < 24
        val tmpSigned = File(signedApk.parentFile, ".tmp-${signedApk.name}")
        val signer = ApkSigner.Builder(listOf(signerConfig))
            .setInputApk(unsignedApk)
            .setOutputApk(tmpSigned)
            .setMinSdkVersion(minSdk)
            .setV1SigningEnabled(enableV1)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .build()
        signer.sign()

        val verifyResult = ApkVerifier.Builder(tmpSigned)
            .setMinCheckedPlatformVersion(minSdk)
            .build()
            .verify()
        check(
            verifyResult.isVerified &&
                verifyResult.isVerifiedUsingV2Scheme &&
                (!enableV1 || verifyResult.isVerifiedUsingV1Scheme),
        ) {
            tmpSigned.delete()
            val errs = verifyResult.errors.joinToString("; ") { it.toString() }
            "APK signature verification failed: $errs"
        }
        if (signedApk.exists()) signedApk.delete()
        check(tmpSigned.renameTo(signedApk)) { "Failed to finalize signed APK" }
    }

    fun listReleaseKeys(): List<ReleaseKeyInfo> {
        return keystoresDir.listFiles { f -> f.extension == "p12" && f.nameWithoutExtension != "debug_fallback" }
            ?.map { f ->
                ReleaseKeyInfo(
                    alias = f.nameWithoutExtension,
                    fileName = f.name,
                    subjectDn = "CN=${f.nameWithoutExtension}",
                    createdAt = f.lastModified(),
                )
            }
            ?.sortedByDescending { it.createdAt }
            ?: emptyList()
    }

    fun createReleaseKey(
        alias: String,
        commonName: String,
        organization: String,
        password: String,
        validityYears: Int = 25,
    ): ReleaseKeyInfo {
        val cleanAlias = alias.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        require(cleanAlias.isNotBlank()) { "Key alias cannot be empty." }
        require(password.length >= 6) { "Keystore password must be at least 6 characters." }
        val p12File = File(keystoresDir, "$cleanAlias.p12")
        require(!p12File.exists()) { "A key with alias '$cleanAlias' already exists." }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val dn = "CN=${commonName.ifBlank { cleanAlias }}, O=${organization.ifBlank { "Pocket App Studio" }}"
        val cert = SelfSignedX509Builder.build(kp.public, kp.private, dn, validityYears * 365L)

        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setKeyEntry(cleanAlias, kp.private, password.toCharArray(), arrayOf(cert))
        FileOutputStream(p12File).use { ks.store(it, password.toCharArray()) }
        return ReleaseKeyInfo(
            alias = cleanAlias,
            fileName = p12File.name,
            subjectDn = dn,
            createdAt = p12File.lastModified(),
        )
    }

    fun getReleaseKeystoreFile(alias: String): File = File(keystoresDir, "$alias.p12")

    fun importReleaseKeystore(
        inputStream: java.io.InputStream,
        sourcePassword: String,
        sourceAlias: String?,
        targetAlias: String,
        targetPassword: String,
    ): ReleaseKeyInfo {
        val cleanAlias = targetAlias.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        require(cleanAlias.isNotBlank()) { "Target alias cannot be empty." }
        require(targetPassword.length >= 6) { "Password must be at least 6 characters." }
        val p12File = File(keystoresDir, "$cleanAlias.p12")
        require(!p12File.exists()) { "A key with alias '$cleanAlias' already exists." }

        val rawBytes = inputStream.readBytes()
        require(rawBytes.isNotEmpty()) { "Empty keystore file." }
        val passChars = sourcePassword.toCharArray()
        val loadedKs = listOf("PKCS12", "JKS", "BKS").firstNotNullOfOrNull { type ->
            runCatching {
                KeyStore.getInstance(type).apply {
                    ByteArrayInputStream(rawBytes).use { load(it, passChars) }
                }
            }.getOrNull()
        } ?: error("Unsupported or invalid keystore format/password (supported: PKCS12, JKS, BKS).")

        val chosenAlias = sourceAlias?.takeIf { it.isNotBlank() && loadedKs.containsAlias(it) }
            ?: loadedKs.aliases().asSequence().firstOrNull { loadedKs.isKeyEntry(it) }
            ?: error("No private key entry found in imported keystore.")
        val key = loadedKs.getKey(chosenAlias, passChars) as? PrivateKey
            ?: error("Could not unlock private key for alias '$chosenAlias'.")
        val chain = loadedKs.getCertificateChain(chosenAlias)
            ?: arrayOf(loadedKs.getCertificate(chosenAlias))
        require(chain.isNotEmpty() && chain.first() is X509Certificate) {
            "Missing X509 certificate chain in imported keystore."
        }
        val cert = chain.first() as X509Certificate

        val outKs = KeyStore.getInstance("PKCS12")
        outKs.load(null, null)
        outKs.setKeyEntry(cleanAlias, key, targetPassword.toCharArray(), chain)
        FileOutputStream(p12File).use { outKs.store(it, targetPassword.toCharArray()) }
        return ReleaseKeyInfo(
            alias = cleanAlias,
            fileName = p12File.name,
            subjectDn = cert.subjectX500Principal?.name ?: "CN=$cleanAlias",
            createdAt = p12File.lastModified(),
        )
    }

    private fun getOrCreateDebugCredentials(): Pair<PrivateKey, X509Certificate> {
        // Prefer AndroidKeyStore when running on Android device; fall back cleanly to PKCS12 in unit tests
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existingKey = ks.getKey(DEBUG_KEYSTORE_ALIAS, null) as? PrivateKey
            val existingCert = ks.getCertificate(DEBUG_KEYSTORE_ALIAS) as? X509Certificate
            if (existingKey != null && existingCert != null) {
                return existingKey to existingCert
            }
            val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
            val now = Date()
            val end = Date(now.time + 3650L * 24 * 3600 * 1000)
            kpg.initialize(
                KeyGenParameterSpec.Builder(
                    DEBUG_KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
                )
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .setCertificateSubject(X500Principal("CN=Pocket App Studio Debug, O=PocketAppStudio"))
                    .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
                    .setCertificateNotBefore(now)
                    .setCertificateNotAfter(end)
                    .build(),
            )
            kpg.generateKeyPair()
            val key = ks.getKey(DEBUG_KEYSTORE_ALIAS, null) as PrivateKey
            val cert = ks.getCertificate(DEBUG_KEYSTORE_ALIAS) as X509Certificate
            return key to cert
        }

        // Software PKCS12 debug keystore fallback (e.g. Robolectric / JVM tests)
        val fallbackFile = File(keystoresDir, "debug_fallback.p12")
        val pass = "pocketdebug".toCharArray()
        val ks = KeyStore.getInstance("PKCS12")
        if (fallbackFile.exists()) {
            FileInputStream(fallbackFile).use { ks.load(it, pass) }
            val key = ks.getKey("debug", pass) as PrivateKey
            val cert = ks.getCertificate("debug") as X509Certificate
            return key to cert
        }
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val cert = SelfSignedX509Builder.build(kp.public, kp.private, "CN=Pocket App Studio Debug", 3650L)
        ks.load(null, null)
        ks.setKeyEntry("debug", kp.private, pass, arrayOf(cert))
        FileOutputStream(fallbackFile).use { ks.store(it, pass) }
        return kp.private to cert
    }
}

/**
 * Pure Java/Kotlin minimal X.509 v3 DER self-signed certificate builder using SHA256withRSA.
 * Requires zero BouncyCastle or sun.security.* private APIs (100% ART-compatible).
 */
internal object SelfSignedX509Builder {
    fun build(
        publicKey: java.security.PublicKey,
        privateKey: PrivateKey,
        commonNameDn: String,
        validityDays: Long,
    ): X509Certificate {
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 60_000L)
        val notAfter = Date(now + validityDays * 86_400_000L)
        val serial = BigInteger(64, java.security.SecureRandom()).abs().max(BigInteger.ONE)

        val cnValue = commonNameDn.substringAfter("CN=").substringBefore(",").ifBlank { "PocketAppStudio" }
        val nameDer = derSequence(
            derSet(
                derSequence(
                    derOid(intArrayOf(2, 5, 4, 3)), // CN
                    derUtf8String(cnValue),
                ),
            ),
        )
        val sigAlgDer = derSequence(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)), // sha256WithRSAEncryption
            byteArrayOf(0x05, 0x00),
        )
        val validityDer = derSequence(
            derGeneralizedTime(notBefore),
            derGeneralizedTime(notAfter),
        )
        val tbsCert = derSequence(
            derExplicitTag(0, derInteger(BigInteger.valueOf(2))), // v3
            derInteger(serial),
            sigAlgDer,
            nameDer, // issuer
            validityDer,
            nameDer, // subject
            publicKey.encoded, // SubjectPublicKeyInfo
        )

        val sig = java.security.Signature.getInstance("SHA256withRSA")
        sig.initSign(privateKey)
        sig.update(tbsCert)
        val signatureBytes = sig.sign()

        val fullCert = derSequence(
            tbsCert,
            sigAlgDer,
            derBitString(signatureBytes),
        )
        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(fullCert)) as X509Certificate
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
    private fun derExplicitTag(tagNum: Int, inner: ByteArray): ByteArray = derTag(0xA0 or tagNum, inner)
    private fun derInteger(v: BigInteger): ByteArray = derTag(0x02, v.toByteArray())
    private fun derUtf8String(s: String): ByteArray = derTag(0x0C, s.toByteArray(Charsets.UTF_8))
    private fun derBitString(bytes: ByteArray): ByteArray = derTag(0x03, byteArrayOf(0x00) + bytes)

    private fun derGeneralizedTime(date: Date): ByteArray {
        val fmt = java.text.SimpleDateFormat("yyyyMMddHHmmss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return derTag(0x18, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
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
        val total = parts.sumOf { it.size }
        val res = ByteArray(total)
        var pos = 0
        for (p in parts) {
            System.arraycopy(p, 0, res, pos, p.size)
            pos += p.size
        }
        return res
    }
}
