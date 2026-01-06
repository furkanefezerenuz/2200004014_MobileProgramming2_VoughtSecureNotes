package com.example.voughtsecurenotes.network

import com.example.voughtsecurenotes.security.NetworkSecurity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/**
 * SecureNetworkService provides secure network communication with certificate pinning.
 * 
 * This service uses OkHttpClient with certificate pinning enabled to prevent
 * man-in-the-middle attacks. All network requests are secured with TLS and
 * certificate validation.
 * 
 * Features:
 * - Certificate pinning for server identity verification
 * - Secure HTTPS communication
 * - Timeout configuration
 * - Error handling
 */
class SecureNetworkService {
    
    private val client: OkHttpClient = NetworkSecurity.createSecureClient()
    
    companion object {
        private const val JSON_MEDIA_TYPE = "application/json; charset=utf-8"
    }
    
    /**
     * Performs a secure GET request to the specified URL.
     * 
     * @param url The URL to request
     * @return Response body as String, or null if request fails
     * @throws IOException if network error occurs
     */
    @Throws(IOException::class)
    fun get(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .get()
            .build()
        
        return client.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                response.body?.string()
            } else {
                throw IOException("Unexpected code ${response.code}: ${response.message}")
            }
        }
    }
    
    /**
     * Performs a secure POST request with JSON body.
     * 
     * @param url The URL to post to
     * @param jsonBody The JSON body as String
     * @return Response body as String, or null if request fails
     * @throws IOException if network error occurs
     */
    @Throws(IOException::class)
    fun post(url: String, jsonBody: String): String? {
        val requestBody = jsonBody.toRequestBody(JSON_MEDIA_TYPE.toMediaType())
        
        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .addHeader("Content-Type", JSON_MEDIA_TYPE)
            .build()
        
        return client.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                response.body?.string()
            } else {
                throw IOException("Unexpected code ${response.code}: ${response.message}")
            }
        }
    }
    
    /**
     * Performs a secure POST request with JSON object.
     * 
     * @param url The URL to post to
     * @param jsonObject The JSON object to send
     * @return Response body as String, or null if request fails
     * @throws IOException if network error occurs
     */
    @Throws(IOException::class)
    fun postJson(url: String, jsonObject: JSONObject): String? {
        return post(url, jsonObject.toString())
    }
    
    /**
     * Checks if the network service is available and can connect.
     * 
     * @param testUrl Optional test URL to check connectivity
     * @return true if network is available, false otherwise
     */
    fun isNetworkAvailable(testUrl: String = "https://www.google.com"): Boolean {
        return try {
            get(testUrl)
            true
        } catch (e: Exception) {
            false
        }
    }
}

