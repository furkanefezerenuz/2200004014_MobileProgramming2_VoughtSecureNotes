package com.example.voughtsecurenotes.crypto

import android.util.Log

object NativeCrypto {

    private var libraryLoaded = false

    // Uygulama açılınca C++ kütüphanesini (native-lib) yükle
    init {
        try {
            System.loadLibrary("native-lib")
            libraryLoaded = true
            Log.d("NativeCrypto", "Native library loaded successfully")
        } catch (e: UnsatisfiedLinkError) {
            Log.e("NativeCrypto", "Failed to load native library", e)
            libraryLoaded = false
        } catch (e: Exception) {
            Log.e("NativeCrypto", "Exception while loading native library", e)
            libraryLoaded = false
        }
    }

    // 1. Rastgele 32 byte'lık Master Key üretir (C++ tarafında)
    external fun generateMasterKey(): ByteArray

    // 2. Metni şifreler: String alır -> Şifreli ByteArray döner
    external fun encrypt(plainText: String, key: ByteArray): ByteArray

    // 3. Şifreyi çözer: Şifreli ByteArray alır -> Okunabilir String döner
    external fun decrypt(cipherData: ByteArray, key: ByteArray): String
    
    /**
     * Check if native library is loaded
     */
    fun isLibraryLoaded(): Boolean = libraryLoaded
}