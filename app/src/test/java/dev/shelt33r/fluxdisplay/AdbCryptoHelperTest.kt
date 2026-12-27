package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.core.shell.AdbCryptoHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class AdbCryptoHelperTest {

    @Test
    fun loadOrCreateKeyPair_persistsAndProducesValidAdbKeyAndSignature() {
        val tempDir = Files.createTempDirectory("flux_adb_test").toFile()
        try {
            val kp1 = AdbCryptoHelper.loadOrCreateKeyPair(tempDir)
            val kp2 = AdbCryptoHelper.loadOrCreateKeyPair(tempDir)

            assertEquals(kp1.public.encoded.toList(), kp2.public.encoded.toList())
            assertEquals(kp1.private.encoded.toList(), kp2.private.encoded.toList())

            val encoded = AdbCryptoHelper.encodeAdbPublicKey(kp1.public as RSAPublicKey, "test@host")
            val text = String(encoded, Charsets.US_ASCII)
            assertTrue(text.endsWith(" test@host\u0000"))

            val b64 = text.substringBefore(" ")
            val decodedStruct = Base64.getDecoder().decode(b64)
            assertEquals(524, decodedStruct.size)

            val fakeToken = ByteArray(20) { it.toByte() }
            val sig = AdbCryptoHelper.signAdbToken(kp1.private as RSAPrivateKey, fakeToken)
            assertEquals(256, sig.size)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
