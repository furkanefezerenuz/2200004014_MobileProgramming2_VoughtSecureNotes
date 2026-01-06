package com.example.voughtsecurenotes.crypto


import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncBlob(val nonce: ByteArray, val ciphertext: ByteArray)

object AesGcm {
    fun encrypt(key32: ByteArray, plaintext: ByteArray): EncBlob {
        require(key32.size == 32)
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key32, "AES"),
            GCMParameterSpec(128, nonce)
        )
        val ct = cipher.doFinal(plaintext) // ciphertext + tag birlikte
        return EncBlob(nonce, ct)
    }

    fun decrypt(key32: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray {
        require(key32.size == 32 && nonce.size == 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key32, "AES"),
            GCMParameterSpec(128, nonce)
        )
        return cipher.doFinal(ciphertext)
    }
}
