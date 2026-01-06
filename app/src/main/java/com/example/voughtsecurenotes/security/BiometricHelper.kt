package com.example.voughtsecurenotes.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

object BiometricHelper {
    
    private const val BIOMETRIC_KEY_ALIAS = "BIOMETRIC_ENCRYPTION_KEY"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /**
     * Checks if biometric authentication is available on the device.
     * Returns detailed status information.
     */
    fun getBiometricStatus(activity: FragmentActivity): BiometricStatus {
        val mgr = BiometricManager.from(activity)
        val status = mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        
        return when (status) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricStatus.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricStatus.NO_HARDWARE
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricStatus.HW_UNAVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricStatus.NONE_ENROLLED
            else -> BiometricStatus.UNKNOWN
        }
    }

    fun canAuth(activity: FragmentActivity): Boolean {
        return getBiometricStatus(activity) == BiometricStatus.AVAILABLE
    }
    
    enum class BiometricStatus {
        AVAILABLE,
        NO_HARDWARE,
        HW_UNAVAILABLE,
        NONE_ENROLLED,
        UNKNOWN
    }

    /**
     * Creates a Cipher for biometric-protected encryption.
     * The cipher is initialized with a key that requires biometric authentication.
     */
    private fun createBiometricCipher(): Cipher? {
        return try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            
            // Get or create biometric-protected key
            if (!keyStore.containsAlias(BIOMETRIC_KEY_ALIAS)) {
                val keyGenerator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    "AndroidKeyStore"
                )
                
                val keyGenParameterSpec = KeyGenParameterSpec.Builder(
                    BIOMETRIC_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationValidityDurationSeconds(-1)
                    .setInvalidatedByBiometricEnrollment(true)
                    .build()
                
                keyGenerator.init(keyGenParameterSpec)
                keyGenerator.generateKey()
            }
            
            val secretKey = keyStore.getKey(BIOMETRIC_KEY_ALIAS, null) as SecretKey
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            cipher
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Authenticate with biometric and return CryptoObject for encryption operations.
     * This uses BiometricPrompt with CryptoObject as required by the project specification.
     */
    fun authenticateWithCrypto(
        activity: FragmentActivity,
        onSuccess: (Cipher) -> Unit,
        onFail: (String) -> Unit
    ) {
        val cipher = createBiometricCipher()
        if (cipher == null) {
            onFail("Failed to create encryption cipher")
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val cryptoObject = androidx.biometric.BiometricPrompt.CryptoObject(cipher)

        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authenticatedCipher = result.cryptoObject?.cipher
                    if (authenticatedCipher != null) {
                        onSuccess(authenticatedCipher)
                    } else {
                        onFail("CryptoObject not available")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onFail(errString.toString())
                }

                override fun onAuthenticationFailed() {
                    onFail("Doğrulama başarısız.")
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Vought Secure Notes")
            .setSubtitle("Notları görmek için doğrula")
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        prompt.authenticate(info, cryptoObject)
    }

    /**
     * Simple biometric authentication without CryptoObject (for UI unlock).
     */
    fun authenticate(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onFail: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)

        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onFail(errString.toString())
                }

                override fun onAuthenticationFailed() {
                    onFail("Doğrulama başarısız.")
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Vought Secure Notes")
            .setSubtitle("Notları görmek için doğrula")
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        prompt.authenticate(info)
    }
}
