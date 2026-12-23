package io.github.professorengineergit.tentako.data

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

/** where [Session] keeps its tokens */
interface Tokens {
    /** cheap, says nothing about whether it can still be decrypted */
    fun has(name: String): Boolean
    fun load(name: String): String?
    fun save(name: String, token: String)
    fun clear(name: String)
}

/** encrypted with a Keystore key, one entry per account. Pre-multi-account token lives under [LEGACY] */
class TokenStore(context: Context) : Tokens {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    // the Keystore can take tens of ms, once per account and process is enough
    private val plain = HashMap<String, String>()

    override fun has(name: String): Boolean = prefs.contains(name)

    @Synchronized
    override fun load(name: String): String? = plain[name] ?: decrypt(name)?.also { plain[name] = it }

    private fun decrypt(name: String): String? = runCatching {
        val (iv, data) = prefs.getString(name, null)!!.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data))
    }.getOrNull()

    @Synchronized
    override fun save(name: String, token: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val value = listOf(cipher.iv, cipher.doFinal(token.toByteArray()))
            .joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }
        prefs.edit { putString(name, value) }
        plain[name] = token
    }

    @Synchronized
    override fun clear(name: String) {
        plain.remove(name)
        prefs.edit { remove(name) }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as SecretKey?)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        const val LEGACY = "token"
        fun nameOf(login: String) = "token:$login"
        private const val ALIAS = "tentako-token"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
