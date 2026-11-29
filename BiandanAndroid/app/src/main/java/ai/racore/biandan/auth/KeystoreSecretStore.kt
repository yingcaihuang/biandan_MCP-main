package ai.racore.biandan.auth

import ai.racore.biandan.data.SecretStore
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Same scheme as [KeystoreCredentialStore], one ciphertext file per secret name in noBackupFilesDir/secrets. Unreadable data reads as absent. */
class KeystoreSecretStore(context: Context, private val alias: String = "biandan_secret_v1") : SecretStore {
    private val dir = File(context.noBackupFilesDir, "secrets")

    private fun file(name: String) = File(dir, name.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) } + ".bin")

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    @Synchronized override fun get(name: String): String? {
        val f = file(name)
        if (!f.exists()) return null
        return try {
            val blob = f.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
            String(cipher.doFinal(blob, 12, blob.size - 12), Charsets.UTF_8)
        } catch (e: Exception) { null }
    }

    @Synchronized override fun put(name: String, value: String) {
        dir.mkdirs()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val blob = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val target = file(name)
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeBytes(blob)
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
    }

    @Synchronized override fun remove(name: String) { file(name).delete() }
}
