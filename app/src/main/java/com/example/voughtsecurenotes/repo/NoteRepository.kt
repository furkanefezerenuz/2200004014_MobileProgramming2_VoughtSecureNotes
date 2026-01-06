package com.example.voughtsecurenotes.repo

import android.util.Base64
import com.example.voughtsecurenotes.crypto.AesGcm
import com.example.voughtsecurenotes.data.NoteDao
import com.example.voughtsecurenotes.data.NoteEntity
import java.nio.charset.StandardCharsets

/**
 * NoteRepository handles note encryption/decryption using AES/GCM with secure key storage.
 * Data flow: UI -> Repository -> AES/GCM (Encrypt) -> Room DB
 * Decryption flow: Room DB -> AES/GCM (Decrypt) -> Repository -> UI
 * 
 * Uses AES-256-GCM encryption for secure note storage.
 * Master key is stored securely in Android Keystore with biometric protection.
 */
class NoteRepository(
    private val dao: NoteDao,
    private val masterKey: ByteArray
) {

    /**
     * Add a new note by encrypting it using AES/GCM and storing in Room DB.
     */
    suspend fun addNote(text: String) {
        // Convert text to bytes
        val plaintextBytes = text.toByteArray(StandardCharsets.UTF_8)
        
        // Encrypt using AES/GCM
        val encryptedBlob = AesGcm.encrypt(masterKey, plaintextBytes)
        
        // Convert to Base64 strings for storage
        val encryptedDataB64 = Base64.encodeToString(encryptedBlob.ciphertext, Base64.NO_WRAP)
        val nonceB64 = Base64.encodeToString(encryptedBlob.nonce, Base64.NO_WRAP)
        
        // Store in Room database
        dao.insert(
            NoteEntity(
                encryptedData = encryptedDataB64,
                nonce = nonceB64,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Data class to hold both encrypted and decrypted note data
     */
    data class NoteData(
        val id: Long,
        val encryptedData: String, // Base64-encoded encrypted data
        val nonce: String, // Base64-encoded nonce
        val decryptedText: String, // Decrypted plain text
        val createdAt: Long
    )
    
    /**
     * Retrieve all notes with both encrypted and decrypted data.
     */
    suspend fun getNotesWithEncryption(): List<NoteData> {
        return dao.list().mapNotNull { entity ->
            try {
                // Decode Base64 to get encrypted data and nonce
                val encryptedBytes = Base64.decode(entity.encryptedData, Base64.NO_WRAP)
                val nonceBytes = Base64.decode(entity.nonce, Base64.NO_WRAP)
                
                // Decrypt using AES/GCM
                val decryptedBytes = AesGcm.decrypt(masterKey, nonceBytes, encryptedBytes)
                
                // Convert bytes to string
                val decryptedText = String(decryptedBytes, StandardCharsets.UTF_8)
                
                NoteData(
                    id = entity.id,
                    encryptedData = entity.encryptedData,
                    nonce = entity.nonce,
                    decryptedText = decryptedText,
                    createdAt = entity.createdAt
                )
            } catch (t: Throwable) {
                // If decryption fails (key mismatch, corrupted data, etc.), skip this note
                null
            }
        }
    }

    /**
     * Retrieve all notes by decrypting them using AES/GCM.
     */
    suspend fun getNotes(): List<String> {
        return getNotesWithEncryption().map { it.decryptedText }
    }
    
    /**
     * Delete a note by its ID.
     */
    suspend fun deleteNote(id: Long) {
        dao.delete(id)
    }
}

