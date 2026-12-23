package com.nebula.music.data.netease

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class NeteaseCryptoTest {

    @Test
    fun md5MatchesRfcVectors() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", NeteaseCrypto.md5(""))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", NeteaseCrypto.md5("abc"))
    }

    @Test
    fun weapiProducesValidBase64ParamsAnd256HexEncSecKey() {
        val a = NeteaseCrypto.weapi("""{"id":12345,"csrf_token":""}""")
        val b = NeteaseCrypto.weapi("""{"id":12345,"csrf_token":""}""")

        val paramsA = a.getValue("params")
        val keyA = a.getValue("encSecKey")
        assertTrue(Base64.getDecoder().decode(paramsA).isNotEmpty())
        assertEquals(256, keyA.length)
        assertTrue(keyA.all { it in '0'..'9' || it in 'a'..'f' })
        // Each call uses a fresh random 16-byte session key
        assertNotEquals(keyA, b.getValue("encSecKey"))
    }

    @Test
    fun eapiRoundTripMatchesExpectedWireFormat() {
        val path = "/api/song/lyric/v1"
        val payload = """{"id":536622304,"cp":false}"""
        val encryptedHex = NeteaseCrypto.eapi(path, payload).getValue("params")

        assertTrue(encryptedHex.isNotEmpty())
        assertTrue(encryptedHex.length % 2 == 0)
        assertTrue(encryptedHex.all { it in '0'..'9' || it in 'A'..'F' })

        val rawBytes = ByteArray(encryptedHex.length / 2) { i ->
            encryptedHex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec("e82ckenh8dichen8".toByteArray(), "AES"))
        val plain = String(cipher.doFinal(rawBytes))

        val expectedDigest = NeteaseCrypto.md5("nobody${path}use${payload}md5forencrypt")
        assertEquals("$path-36cd479b6b5-$payload-36cd479b6b5-$expectedDigest", plain)
    }

    @Test
    fun randomHexHasRequestedLengthAndHexDigits() {
        val hex = NeteaseCrypto.randomHex(32)
        assertEquals(32, hex.length)
        assertTrue(hex.all { it in '0'..'9' || it in 'a'..'f' })
    }
}
