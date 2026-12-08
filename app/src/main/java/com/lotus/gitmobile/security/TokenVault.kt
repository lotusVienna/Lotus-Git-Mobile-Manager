package com.lotus.gitmobile.security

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
 * 多账号令牌保险库：每个账号一份令牌，AES-GCM 加密后存放，密钥由 Android Keystore 保管，
 * 密钥本身不会离开系统安全存储。
 */
class TokenVault(context: Context) {
    private val prefs = context.getSharedPreferences("lgm_secure_github", Context.MODE_PRIVATE)
    private val alias = "lgm.github.token.aes.v1"

    private fun ivKey(login: String) = "iv:" + login.lowercase()
    private fun dataKey(login: String) = "data:" + login.lowercase()

    @Synchronized
    fun save(login: String, token: String) {
        require(login.isNotBlank()) { "账号不能为空" }
        require(token.isNotBlank()) { "Token 不能为空" }
        val encrypted = encrypt(token.trim())
        prefs.edit()
            .putString(ivKey(login), encrypted.first)
            .putString(dataKey(login), encrypted.second)
            .apply()
    }

    @Synchronized
    fun read(login: String): String? {
        val iv = prefs.getString(ivKey(login), null) ?: return null
        val data = prefs.getString(dataKey(login), null) ?: return null
        return decrypt(iv, data) ?: run { delete(login); null }
    }

    @Synchronized
    fun has(login: String): Boolean = prefs.contains(dataKey(login))

    @Synchronized
    fun delete(login: String) {
        prefs.edit().remove(ivKey(login)).remove(dataKey(login)).apply()
    }

    /** 旧版（单账号）保存的令牌，用于升级后自动迁移。 */
    @Synchronized
    fun readLegacy(): String? {
        val iv = prefs.getString("token_iv", null) ?: return null
        val data = prefs.getString("token_data", null) ?: return null
        return decrypt(iv, data)
    }

    @Synchronized
    fun deleteLegacy() {
        prefs.edit().remove("token_iv").remove("token_data").apply()
    }

    private fun encrypt(plain: String): Pair<String, String> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Pair(
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP),
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        )
    }

    private fun decrypt(ivText: String, dataText: String): String? {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(dataText, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
