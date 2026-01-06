package com.example.voughtsecurenotes.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * NoteEntity stores encrypted notes in the Room database.
 * The encryptedData field contains the AES/GCM encrypted ciphertext as a Base64-encoded string.
 * The nonce field contains the AES/GCM nonce (IV) as a Base64-encoded string.
 * Encryption/decryption is performed using AES/GCM with secure key storage.
 */
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val encryptedData: String, // Base64-encoded AES/GCM ciphertext
    val nonce: String, // Base64-encoded AES/GCM nonce (12 bytes)
    val createdAt: Long
)
