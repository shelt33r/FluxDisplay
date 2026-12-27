package dev.shelt33r.fluxdisplay.core.shell

import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher

object AdbCryptoHelper {

    private const val PRIVATE_KEY_FILE = "adb_key.priv"
    private const val PUBLIC_KEY_FILE = "adb_key.pub"
    private const val RSA_KEY_SIZE_BITS = 2048
    private const val ADB_PUBLIC_KEY_WORDS = 64
    private const val ADB_PUBLIC_KEY_STRUCT_BYTES = 524

    // ASN.1 DER prefix for SHA-1 DigestInfo (used by AOSP libcrypto ADB auth)
    private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
        0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    )

    fun loadOrCreateKeyPair(filesDir: File): KeyPair {
        val privFile = File(filesDir, PRIVATE_KEY_FILE)
        val pubFile = File(filesDir, PUBLIC_KEY_FILE)

        if (privFile.exists() && pubFile.exists()) {
            val loaded = runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            }.getOrNull()
            if (loaded != null) return loaded
        }

        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(RSA_KEY_SIZE_BITS)
        val keyPair = generator.generateKeyPair()

        runCatching {
            filesDir.mkdirs()
            privFile.writeBytes(keyPair.private.encoded)
            pubFile.writeBytes(keyPair.public.encoded)
        }
        return keyPair
    }

    /**
     * Encodes an RSA 2048-bit public key into the 524-byte AOSP ADB RSAPublicKey binary struct,
     * Base64-encodes it, and appends " <label>\0".
     */
    fun encodeAdbPublicKey(
        publicKey: RSAPublicKey,
        label: String = "fluxdisplay@android"
    ): ByteArray {
        val structBytes = encodeAdbPublicKeyStruct(publicKey)
        val b64 = Base64.getEncoder().encodeToString(structBytes)
        return "$b64 $label\u0000".toByteArray(Charsets.US_ASCII)
    }

    internal fun encodeAdbPublicKeyStruct(publicKey: RSAPublicKey): ByteArray {
        val modulus = publicKey.modulus
        val exponent = publicKey.publicExponent

        val r32 = BigInteger.ONE.shiftLeft(32)
        val r = BigInteger.ONE.shiftLeft(ADB_PUBLIC_KEY_WORDS * 32)
        val rr = r.multiply(r).mod(modulus)
        val n0inv = modulus.modInverse(r32).negate().and(r32.subtract(BigInteger.ONE))

        val buffer = ByteBuffer.allocate(ADB_PUBLIC_KEY_STRUCT_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(ADB_PUBLIC_KEY_WORDS)
        buffer.putInt(n0inv.toInt())
        writeLittleEndianWords(buffer, modulus, ADB_PUBLIC_KEY_WORDS)
        writeLittleEndianWords(buffer, rr, ADB_PUBLIC_KEY_WORDS)
        buffer.putInt(exponent.toInt())
        return buffer.array()
    }

    /**
     * Signs a 20-byte ADB SHA-1 challenge token using PKCS#1 v1.5 padding over raw RSA.
     */
    fun signAdbToken(privateKey: RSAPrivateKey, token: ByteArray): ByteArray {
        val blockSize = RSA_KEY_SIZE_BITS / 8 // 256 bytes
        val padLength = blockSize - 3 - SHA1_DIGEST_INFO_PREFIX.size - token.size
        require(padLength >= 8) { "Invalid ADB token length: ${token.size}" }

        val padded = ByteArray(blockSize)
        var pos = 0
        padded[pos++] = 0x00
        padded[pos++] = 0x01
        for (i in 0 until padLength) {
            padded[pos++] = 0xFF.toByte()
        }
        padded[pos++] = 0x00
        System.arraycopy(SHA1_DIGEST_INFO_PREFIX, 0, padded, pos, SHA1_DIGEST_INFO_PREFIX.size)
        pos += SHA1_DIGEST_INFO_PREFIX.size
        System.arraycopy(token, 0, padded, pos, token.size)

        val cipher = Cipher.getInstance("RSA/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, privateKey)
        return cipher.doFinal(padded)
    }

    private fun writeLittleEndianWords(buffer: ByteBuffer, value: BigInteger, words: Int) {
        val mask = BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE)
        var remaining = value
        for (i in 0 until words) {
            buffer.putInt(remaining.and(mask).toInt())
            remaining = remaining.shiftRight(32)
        }
    }
}
