package ai.racore.biandan.auth
import ai.racore.biandan.network.CredentialStore
import ai.racore.biandan.network.StoredCredential
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
/** AES-GCM key in the Android Keystore; ciphertext (iv + data) in noBackupFilesDir. Unreadable data counts as signed out. */
class KeystoreCredentialStore(context: Context, private val alias: String = "biandan_credential_v1") : CredentialStore {
    private val file = File(context.noBackupFilesDir, "credential.bin")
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
    @Synchronized override fun load(): StoredCredential? {
        if (!file.exists()) return null
        return try {
            val blob = file.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
            StoredCredential.fromJson(String(cipher.doFinal(blob, 12, blob.size - 12), Charsets.UTF_8))
        } catch (e: Exception) { null }
    }
    @Synchronized override fun save(credential: StoredCredential) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val blob = cipher.iv + cipher.doFinal(credential.toJson().toByteArray(Charsets.UTF_8))
        val tmp = File(file.parentFile, "credential.tmp")
        tmp.writeBytes(blob)
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }
    @Synchronized override fun clear() { file.delete() }
}
