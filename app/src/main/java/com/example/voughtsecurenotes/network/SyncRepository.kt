package com.example.voughtsecurenotes.network

import com.example.voughtsecurenotes.security.NetworkSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/**
 * SyncRepository provides secure synchronization of encrypted notes with a remote server.
 * 
 * This repository uses certificate pinning and secure communication protocols
 * to ensure data integrity and confidentiality during network transmission.
 * 
 * Security features:
 * - Certificate pinning for server authentication
 * - HTTPS/TLS encryption for data in transit
 * - Encrypted payload (notes are already encrypted with AES/GCM)
 * - Secure key exchange (if needed)
 */
class SyncRepository {
    
    private val networkService = SecureNetworkService()
    
    // Example: Replace with your actual server endpoint
    private val baseUrl = "https://api.example.com/v1"
    
    /**
     * Syncs encrypted notes to the remote server.
     * 
     * @param encryptedNotes List of encrypted note data (already encrypted with AES/GCM)
     * @return true if sync successful, false otherwise
     */
    suspend fun syncNotes(encryptedNotes: List<Pair<String, String>>): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val jsonBody = JSONObject().apply {
                    put("notes", encryptedNotes.map { (nonce, ciphertext) ->
                        JSONObject().apply {
                            put("nonce", nonce)
                            put("ciphertext", ciphertext)
                        }
                    })
                }
                
                val response = networkService.postJson("$baseUrl/sync", jsonBody)
                response != null
            } catch (e: Exception) {
                false
            }
        }
    }
    
    /**
     * Fetches encrypted notes from the remote server.
     * 
     * @return List of encrypted note data (nonce, ciphertext pairs), or null if failed
     */
    suspend fun fetchNotes(): List<Pair<String, String>>? {
        return withContext(Dispatchers.IO) {
            try {
                val response = networkService.get("$baseUrl/notes")
                if (response != null) {
                    val json = JSONObject(response)
                    val notesArray = json.getJSONArray("notes")
                    (0 until notesArray.length()).map { i ->
                        val note = notesArray.getJSONObject(i)
                        Pair(
                            note.getString("nonce"),
                            note.getString("ciphertext")
                        )
                    }
                } else {
                    null
                }
            } catch (e: Exception) {
                null
            }
        }
    }
    
    /**
     * Checks server connectivity and certificate validation.
     * 
     * @return true if server is reachable and certificate is valid, false otherwise
     */
    suspend fun checkServerConnection(): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                networkService.get("$baseUrl/health") != null
            } catch (e: Exception) {
                false
            }
        }
    }
}

