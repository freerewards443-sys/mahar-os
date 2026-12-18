package ai.zee.assistant.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * User's own AI API keys (one per provider, like Mahar AI), encrypted with
 * an Android Keystore AES-256-GCM key. Keys are never hardcoded, never
 * logged, never stored in plain text, and never shown after saving
 * (UI shows only a masked "saved" state).
 */
object SecureKey {
    private const val ALIAS = "zee_ai_keys"
    private const val PREFS = "zee_secure"

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun save(context: Context, provider: String, plain: String) {
        if (plain.isBlank()) { clear(context, provider); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ct = cipher.doFinal(plain.trim().toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ct_$provider", Base64.encodeToString(ct, Base64.NO_WRAP))
            .putString("iv_$provider", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    fun load(context: Context, provider: String): String? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ct = p.getString("ct_$provider", null) ?: return null
        val iv = p.getString("iv_$provider", null) ?: return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, secretKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(ct, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    fun has(context: Context, provider: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("ct_$provider")

    fun clear(context: Context, provider: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("ct_$provider").remove("iv_$provider").apply()
    }
}
