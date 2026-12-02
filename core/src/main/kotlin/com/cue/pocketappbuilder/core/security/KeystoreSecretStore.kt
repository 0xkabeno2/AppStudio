package com.cue.pocketappbuilder.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretCipher {
    fun encrypt(secretName: String, plaintext: ByteArray): Pair<ByteArray, ByteArray>
    fun decrypt(secretName: String, iv: ByteArray, ciphertext: ByteArray): ByteArray
}

class AndroidKeystoreSecretCipher(
    private val keyAlias: String = "pocket_app_studio_secret_master_v1",
) : SecretCipher {

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    override fun encrypt(secretName: String, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(secretName.toByteArray(Charsets.UTF_8))
        val ciphertext = cipher.doFinal(plaintext)
        return cipher.iv to ciphertext
    }

    override fun decrypt(secretName: String, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        cipher.updateAAD(secretName.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(ciphertext)
    }
}

/**
 * Software AES-GCM cipher with explicit AAD binding for JVM/Robolectric unit testing.
 */
class InMemoryAesGcmCipher(private val key: SecretKey = generateAesKey()) : SecretCipher {
    private val rng = SecureRandom()

    override fun encrypt(secretName: String, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(secretName.toByteArray(Charsets.UTF_8))
        return iv to cipher.doFinal(plaintext)
    }

    override fun decrypt(secretName: String, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(secretName.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        fun generateAesKey(): SecretKey {
            val kg = KeyGenerator.getInstance("AES")
            kg.init(256)
            return kg.generateKey()
        }
    }
}

class KeystoreSecretStore(
    private val context: Context,
    private val cipher: SecretCipher = AndroidKeystoreSecretCipher(),
) {
    private val storeFile: File
        get() = File(context.filesDir, "secrets/keystore_secrets.json").apply {
            parentFile?.mkdirs()
        }

    @Synchronized
    fun putSecret(secretName: String, value: String) {
        val trimmed = value.trim()
        val json = readStoreJson()
        if (trimmed.isEmpty()) {
            json.remove(secretName)
        } else {
            val (iv, ct) = cipher.encrypt(secretName, trimmed.toByteArray(Charsets.UTF_8))
            val entry = JSONObject()
                .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .put("ct", Base64.encodeToString(ct, Base64.NO_WRAP))
            json.put(secretName, entry)
        }
        writeStoreJson(json)
    }

    @Synchronized
    fun getSecret(secretName: String): String? {
        val json = readStoreJson()
        val entry = json.optJSONObject(secretName) ?: return null
        val iv = Base64.decode(entry.getString("iv"), Base64.NO_WRAP)
        val ct = Base64.decode(entry.getString("ct"), Base64.NO_WRAP)
        return cipher.decrypt(secretName, iv, ct).toString(Charsets.UTF_8)
    }

    @Synchronized
    fun hasSecret(secretName: String): Boolean = readStoreJson().has(secretName)

    @Synchronized
    fun deleteSecret(secretName: String) {
        val json = readStoreJson()
        json.remove(secretName)
        writeStoreJson(json)
    }

    private fun readStoreJson(): JSONObject {
        val f = storeFile
        if (!f.exists()) return JSONObject()
        return runCatching { JSONObject(f.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
    }

    private fun writeStoreJson(json: JSONObject) {
        val f = storeFile
        val tmp = File(f.parentFile, ".tmp-secrets.json")
        tmp.writeText(json.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(f)) {
            tmp.copyTo(f, overwrite = true)
            tmp.delete()
        }
    }
}
