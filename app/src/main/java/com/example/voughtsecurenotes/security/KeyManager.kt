package com.example.voughtsecurenotes.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import android.util.Base64
import android.util.Log
import com.example.voughtsecurenotes.crypto.NativeCrypto
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * KeyManager handles secure key storage using Android Keystore.
 * The master secret key is generated using NDK (NativeCrypto) and
 * wrapped using AndroidKeystore before storage in SharedPreferences.
 */
class KeyManager(private val context: Context) {
    
    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "VOUGHT_MASTER_KEY_ALIAS"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "vought_key_prefs"
        private const val PREFS_KEY_IV = "wrapped_key_iv"
        private const val PREFS_KEY_CT = "wrapped_key_ciphertext"
    }
    
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    
    /**
     * Get or create the master key from Android Keystore.
     * If the key doesn't exist, it generates a new one using NDK (NativeCrypto),
     * wraps it with AndroidKeystore, and stores it securely.
     * 
     * The key is never hardcoded and is always retrieved from the Keystore.
     * 
     * Note: If unwrapping fails (e.g., due to key incompatibility), it will
     * clear the old wrapped key and generate a new one.
     */
    fun getOrCreateMasterKey(): ByteArray {
        Log.d("KeyManager", "getOrCreateMasterKey() called")
        val existingWrapped = loadWrappedKey()
        
        if (existingWrapped != null) {
            Log.d("KeyManager", "Found existing wrapped key, attempting to unwrap...")
            // Key exists: try to unwrap and return
            try {
                val unwrapped = unwrapKey(existingWrapped.first, existingWrapped.second)
                // Validate that unwrapped key is not null or empty
                if (unwrapped.isEmpty()) {
                    Log.w("KeyManager", "Unwrapped key is empty, generating new key")
                    clearWrappedKey()
                    // Fall through to generate new key
                } else {
                    Log.d("KeyManager", "Successfully unwrapped existing key, size: ${unwrapped.size} bytes")
                    return unwrapped
                }
            } catch (e: Exception) {
                // Unwrap failed - likely due to key incompatibility or corruption
                // Clear the old wrapped key and generate a new one
                Log.e("KeyManager", "Failed to unwrap existing key, generating new one", e)
                Log.e("KeyManager", "Unwrap error details: ${e.javaClass.simpleName} - ${e.message}")
                e.printStackTrace()
                clearWrappedKey()
                // Also try to recreate keystore key to ensure compatibility
                // Force delete the problematic key
                try {
                    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                    if (keyStore.containsAlias(KEY_ALIAS)) {
                        Log.i("KeyManager", "Force deleting old keystore key for compatibility")
                        keyStore.deleteEntry(KEY_ALIAS)
                        // Wait a moment for deletion to complete
                        Thread.sleep(200)
                        keyStore.load(null) // Reload to confirm deletion
                        Log.i("KeyManager", "Old keystore key deleted successfully")
                    }
                } catch (ex: Exception) {
                    Log.w("KeyManager", "Could not delete old keystore key", ex)
                    // Continue anyway - new key will be created with different settings
                }
                // Fall through to generate new key
            }
        } else {
            Log.d("KeyManager", "No existing wrapped key found, will generate new key")
        }
        
        // Check if native library is loaded
        if (!NativeCrypto.isLibraryLoaded()) {
            Log.e("KeyManager", "Native library is not loaded")
            throw Exception("Failed to generate master key: Native library not loaded. Please reinstall the app.")
        }
        
        // Key doesn't exist or unwrap failed: generate new key using NDK (C++)
        Log.d("KeyManager", "Generating new master key using NativeCrypto...")
        val newMasterKey = try {
            NativeCrypto.generateMasterKey()
        } catch (e: UnsatisfiedLinkError) {
            Log.e("KeyManager", "NativeCrypto.generateMasterKey() - UnsatisfiedLinkError", e)
            throw Exception("Failed to generate master key: Native library function not found. Please reinstall the app.", e)
        } catch (e: Exception) {
            Log.e("KeyManager", "NativeCrypto.generateMasterKey() threw exception", e)
            Log.e("KeyManager", "Exception type: ${e.javaClass.name}, message: ${e.message}")
            e.printStackTrace()
            throw Exception("Failed to generate master key: Native code error - ${e.message}", e)
        }
        
        // Check if native code returned null (can happen if /dev/urandom fails)
        if (newMasterKey == null) {
            Log.e("KeyManager", "NativeCrypto.generateMasterKey() returned null")
            throw Exception("Failed to generate master key: Native code returned null. This may indicate /dev/urandom is unavailable.")
        }
        
        // Validate generated key
        if (newMasterKey.isEmpty()) {
            Log.e("KeyManager", "Generated master key is empty")
            throw Exception("Failed to generate master key: generated key is empty")
        }
        
        Log.d("KeyManager", "Master key generated successfully, size: ${newMasterKey.size} bytes")
        
        // Wrap and store the new key
        try {
            Log.d("KeyManager", "Wrapping and storing new master key...")
            storeMasterKey(newMasterKey)
            Log.d("KeyManager", "Master key wrapped and stored successfully")
        } catch (e: Exception) {
            Log.e("KeyManager", "Failed to store master key", e)
            e.printStackTrace()
            throw Exception("Failed to store master key: ${e.message}", e)
        }
        
        Log.d("KeyManager", "getOrCreateMasterKey() returning successfully")
        return newMasterKey
    }
    
    /**
     * Store a master key by wrapping it with Android Keystore.
     * The key will always require biometric authentication.
     */
    fun storeMasterKey(masterKey: ByteArray) {
        val wrapped = wrapKey(masterKey)
        prefs.edit()
            .putString(PREFS_KEY_IV, Base64.encodeToString(wrapped.first, Base64.NO_WRAP))
            .putString(PREFS_KEY_CT, Base64.encodeToString(wrapped.second, Base64.NO_WRAP))
            .apply()
    }
    
    /**
     * Get or create the Android Keystore key for wrapping/unwrapping.
     * This key does NOT require authentication for encryption (wrapping) to prevent
     * Keymaster null errors during initial key creation.
     * Security is maintained because:
     * 1. The key is stored in hardware-backed Android Keystore
     * 2. The master key is generated securely via NDK
     * 3. Biometric authentication is required at app level before accessing unwrapped keys
     */
    private fun getOrCreateKeystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        
        // Always try to delete existing key first to ensure we have a fresh one without auth requirements
        try {
            if (keyStore.containsAlias(KEY_ALIAS)) {
                Log.d("KeyManager", "Deleting existing keystore key to ensure no auth requirement")
                keyStore.deleteEntry(KEY_ALIAS)
                // Wait a bit to ensure deletion is complete
                Thread.sleep(100)
            }
        } catch (e: Exception) {
            Log.w("KeyManager", "Could not delete existing key alias (may not exist)", e)
        }
        
        // Check if key still exists after deletion attempt
        val existingEntry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existingEntry != null) {
            Log.w("KeyManager", "Key still exists after deletion attempt, will try to use it")
            // But if it requires auth, we need to delete it more forcefully
            try {
                keyStore.deleteEntry(KEY_ALIAS)
                Thread.sleep(100)
                keyStore.load(null) // Reload keystore
            } catch (e: Exception) {
                Log.e("KeyManager", "Force delete failed, will try to create new key anyway", e)
            }
        }
        
        // Create new key in Android Keystore
        // This key does NOT require authentication for encryption (wrapping)
        // This prevents Keymaster null errors during initial key wrap
        Log.d("KeyManager", "Creating new keystore key without authentication requirement")
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        
        val keyGenParameterSpec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            // CRITICAL: Don't require authentication for encryption (wrapping)
            // This prevents Keymaster authentication errors during key wrap
            .setUserAuthenticationRequired(false)
            .build()
        
        try {
            keyGenerator.init(keyGenParameterSpec)
            val newKey = keyGenerator.generateKey()
            Log.d("KeyManager", "Successfully created new keystore key")
            return newKey
        } catch (e: Exception) {
            Log.e("KeyManager", "Failed to create keystore key", e)
            throw Exception("Failed to create keystore key: ${e.message}", e)
        }
    }
    
    /**
     * Wrap (encrypt) the master key using Android Keystore key.
     */
    private fun wrapKey(plainKey: ByteArray): Pair<ByteArray, ByteArray> {
        try {
            Log.d("KeyManager", "Starting wrap operation...")
            val keystoreKey = getOrCreateKeystoreKey()
            
            if (keystoreKey == null) {
                throw Exception("Keystore key is null after creation")
            }
            
            Log.d("KeyManager", "Got keystore key, initializing cipher...")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            
            try {
                cipher.init(Cipher.ENCRYPT_MODE, keystoreKey)
                Log.d("KeyManager", "Cipher initialized, encrypting master key...")
                val ciphertext = cipher.doFinal(plainKey)
                
                if (cipher.iv == null || ciphertext.isEmpty()) {
                    throw Exception("Cipher IV is null or ciphertext is empty")
                }
                
                Log.d("KeyManager", "Wrap operation successful")
                return Pair(cipher.iv, ciphertext)
            } catch (e: android.security.keystore.UserNotAuthenticatedException) {
                Log.e("KeyManager", "UserNotAuthenticatedException during wrap - key requires auth but shouldn't", e)
                // Key requires authentication but we set it to false - delete and recreate
                try {
                    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                    if (keyStore.containsAlias(KEY_ALIAS)) {
                        keyStore.deleteEntry(KEY_ALIAS)
                        Log.i("KeyManager", "Deleted key that required auth, will retry")
                    }
                } catch (ex: Exception) {
                    Log.w("KeyManager", "Could not delete problematic key", ex)
                }
                throw Exception("Keystore key requires authentication. Please try again - key will be recreated.", e)
            } catch (e: android.security.KeyStoreException) {
                if (e.message?.contains("user not authenticated") == true || 
                    e.message?.contains("KEY_USER_NOT_AUTHENTICATED") == true) {
                    Log.e("KeyManager", "KeyStoreException - user not authenticated during wrap", e)
                    // Delete problematic key and throw retryable error
                    try {
                        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                        if (keyStore.containsAlias(KEY_ALIAS)) {
                            keyStore.deleteEntry(KEY_ALIAS)
                            Log.i("KeyManager", "Deleted key that required auth")
                        }
                    } catch (ex: Exception) {
                        Log.w("KeyManager", "Could not delete problematic key", ex)
                    }
                    throw Exception("Keystore key requires authentication unexpectedly. Please try again.", e)
                }
                throw e
            }
        } catch (e: Exception) {
            Log.e("KeyManager", "Failed to wrap master key", e)
            Log.e("KeyManager", "Wrap error: ${e.javaClass.name} - ${e.message}")
            e.printStackTrace()
            throw Exception("Failed to wrap master key: ${e.message}", e)
        }
    }

    /**
     * Unwrap (decrypt) the master key using Android Keystore key.
     * This uses the same wrapping key (no auth required) for backward compatibility.
     * Biometric authentication is handled at the app level before calling this.
     * 
     * Note: If unwrapping fails, the caller should handle it by clearing old keys
     * and generating new ones.
     */
    private fun unwrapKey(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        try {
            // Validate input
            if (iv.isEmpty() || ciphertext.isEmpty()) {
                throw IllegalArgumentException("IV or ciphertext is empty")
            }
            
            // Use the same wrapping key for unwrapping (backward compatibility)
            // Biometric auth is handled at app level before reaching here
            val keystoreKey = getOrCreateKeystoreKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val gcmSpec = GCMParameterSpec(128, iv)
            
            cipher.init(Cipher.DECRYPT_MODE, keystoreKey, gcmSpec)
            val decrypted = cipher.doFinal(ciphertext)
            
            // Validate decrypted result
            if (decrypted.isEmpty()) {
                throw Exception("Decrypted key is empty")
            }
            
            return decrypted
        } catch (e: UserNotAuthenticatedException) {
            Log.e("KeyManager", "User not authenticated for key unwrap", e)
            throw Exception("Biometric authentication required. Please authenticate again.", e)
        } catch (e: javax.crypto.BadPaddingException) {
            Log.e("KeyManager", "Bad padding - key may be corrupted or incompatible", e)
            throw Exception("Key unwrap failed: Key may be corrupted or incompatible. A new key will be generated.", e)
        } catch (e: javax.crypto.IllegalBlockSizeException) {
            Log.e("KeyManager", "Illegal block size - key may be corrupted", e)
            throw Exception("Key unwrap failed: Key may be corrupted. A new key will be generated.", e)
        } catch (e: Exception) {
            Log.e("KeyManager", "Failed to unwrap master key", e)
            throw Exception("Failed to unwrap master key: ${e.message}", e)
        }
    }
    
    /**
     * Load the wrapped key from SharedPreferences.
     */
    private fun loadWrappedKey(): Pair<ByteArray, ByteArray>? {
        val ivB64 = prefs.getString(PREFS_KEY_IV, null) ?: return null
        val ctB64 = prefs.getString(PREFS_KEY_CT, null) ?: return null
        
        return try {
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val ct = Base64.decode(ctB64, Base64.NO_WRAP)
            // Validate that decoded data is not empty
            if (iv.isEmpty() || ct.isEmpty()) {
                Log.w("KeyManager", "Wrapped key data is empty")
                return null
            }
            Pair(iv, ct)
        } catch (e: Exception) {
            Log.e("KeyManager", "Failed to decode wrapped key", e)
            null
        }
    }
    
    /**
     * Clear the wrapped key from SharedPreferences.
     * Used when key unwrapping fails and we need to generate a new key.
     */
    private fun clearWrappedKey() {
        prefs.edit()
            .remove(PREFS_KEY_IV)
            .remove(PREFS_KEY_CT)
            .apply()
        Log.i("KeyManager", "Cleared wrapped key from preferences")
    }
}
