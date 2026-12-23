package com.nebula.music.data.netease

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Re-implementation of the NetEase Cloud Music web/app request encryption.
 *
 *  - weapi: double AES-128-CBC (preset key + random key) + textbook RSA of the random key.
 *  - eapi : AES-128-ECB over "url-36cd479b6b5-json-36cd479b6b5-md5(...)".
 *
 * Verified against the live endpoints before being ported to Kotlin.
 */
object NeteaseCrypto {
    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val IV = "0102030405060708"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private val MODULUS = BigInteger(
        "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7",
        16,
    )
    private val EXPONENT = BigInteger("010001", 16)
    private const val CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private val random = SecureRandom()

    private fun aesCbcBase64(data: ByteArray, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(), "AES"), IvParameterSpec(IV.toByteArray()))
        return Base64.getEncoder().encodeToString(cipher.doFinal(data))
    }

    private fun aesEcb(data: ByteArray, key: String): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(), "AES"))
        return cipher.doFinal(data)
    }

    private fun rsa(secret: String): String {
        val reversed = secret.reversed().toByteArray()
        val n = BigInteger(1, reversed)
        return n.modPow(EXPONENT, MODULUS).toString(16).padStart(256, '0')
    }

    fun weapi(json: String): Map<String, String> {
        val secret = buildString { repeat(16) { append(CHARS[random.nextInt(CHARS.length)]) } }
        val params = aesCbcBase64(aesCbcBase64(json.toByteArray(), PRESET_KEY).toByteArray(), secret)
        return mapOf("params" to params, "encSecKey" to rsa(secret))
    }

    fun eapi(apiPath: String, json: String): Map<String, String> {
        val digest = md5("nobody${apiPath}use${json}md5forencrypt")
        val text = "$apiPath-36cd479b6b5-$json-36cd479b6b5-$digest"
        return mapOf("params" to aesEcb(text.toByteArray(), EAPI_KEY).toHex().uppercase())
    }

    fun md5(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray()).toHex()

    fun randomHex(len: Int): String = buildString {
        repeat(len) { append("0123456789abcdef"[random.nextInt(16)]) }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
