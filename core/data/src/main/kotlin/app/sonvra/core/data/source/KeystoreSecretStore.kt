package app.sonvra.core.data.source

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretStore {
    fun put(sourceId: String, secret: String)
    fun get(sourceId: String): String?
    fun remove(sourceId: String)
}

/**
 * Keystore-backed secret storage. The AES-256/GCM key is generated inside
 * AndroidKeyStore and never leaves it; ciphertext lives in
 * `noBackupFilesDir`, so it is excluded from cloud backup even if the
 * manifest flag is ever changed. The source id is bound as AAD, which stops a
 * ciphertext from being moved between rows.
 */
class KeystoreSecretStore(
    private val file: File,
) : SecretStore {

    private val lock = Any()

    override fun put(sourceId: String, secret: String) {
        synchronized(lock) {
            val entries = readEntries().toMutableMap()
            entries[sourceId] = encrypt(sourceId, secret)
            writeEntries(entries)
        }
    }

    override fun get(sourceId: String): String? = synchronized(lock) {
        readEntries()[sourceId]?.let { encoded -> decrypt(sourceId, encoded) }
    }

    override fun remove(sourceId: String) {
        synchronized(lock) {
            val entries = readEntries().toMutableMap()
            if (entries.remove(sourceId) != null) writeEntries(entries)
        }
    }

    private fun readEntries(): Map<String, String> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            file.readLines()
                .mapNotNull { line ->
                    val split = line.indexOf(' ')
                    if (split <= 0) null
                    else line.substring(0, split) to line.substring(split + 1)
                }
                .toMap()
        }.getOrDefault(emptyMap())
    }

    private fun writeEntries(entries: Map<String, String>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(entries.entries.joinToString("\n") { "${it.key} ${it.value}" })
        tmp.setReadable(false, false)
        tmp.setReadable(true, true)
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun encrypt(sourceId: String, secret: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // Android 17 rejects a caller-provided IV for Keystore keys. Let the
        // Keystore generate a fresh random IV and store it with the payload.
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        cipher.updateAAD(sourceId.toByteArray(Charsets.UTF_8))
        val payload = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + payload, Base64.NO_WRAP)
    }

    private fun decrypt(sourceId: String, encoded: String): String? = runCatching {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val iv = bytes.copyOfRange(0, IV_BYTES)
        val payload = bytes.copyOfRange(IV_BYTES, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        cipher.updateAAD(sourceId.toByteArray(Charsets.UTF_8))
        String(cipher.doFinal(payload), Charsets.UTF_8)
    }.getOrNull()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.secretKey
            ?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "sonvra_source_secrets_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
