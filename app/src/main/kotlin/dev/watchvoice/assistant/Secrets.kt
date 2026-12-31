package dev.watchvoice.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class Secret { WATCH, GEMINI }

/** Both keys, encrypted with a key that the phone made and that cannot leave its key store. Never logged, shown or backed up. */
class Secrets(context: Context) {
    private val store = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    fun has(s: Secret) = store.contains(s.name)
    /** Null when there is none, or the phone cannot open it any more. */
    operator fun get(s: Secret): String? = store.getString(s.name, null)?.let { runCatching { open(Base64.decode(it, Base64.NO_WRAP)).decodeToString() }.getOrNull() }
    /** False when the phone cannot keep it safe. */
    fun save(s: Secret, text: String): Boolean {
        val locked = runCatching { lock(text.toByteArray()) }.getOrNull() ?: return false
        store.edit { putString(s.name, Base64.encodeToString(locked, Base64.NO_WRAP)) }
        return true
    }

    private fun key(): SecretKey {
        val keys = KeyStore.getInstance(STORE).apply { load(null) }
        (keys.getKey(NAME, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }
    private fun lock(content: ByteArray): ByteArray = Cipher.getInstance(KIND).run { init(Cipher.ENCRYPT_MODE, key()); iv + doFinal(content) }
    private fun open(locked: ByteArray): ByteArray = Cipher.getInstance(KIND).run { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, locked, 0, 12)); doFinal(locked, 12, locked.size - 12) }

    private companion object { const val STORE = "AndroidKeyStore"; const val NAME = "secrets"; const val KIND = "AES/GCM/NoPadding" }
}
