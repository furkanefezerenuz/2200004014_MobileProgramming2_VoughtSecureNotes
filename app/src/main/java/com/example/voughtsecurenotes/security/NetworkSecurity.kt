package com.example.voughtsecurenotes.security

import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * NetworkSecurity provides secure HTTP client configuration with certificate pinning.
 * Certificate pinning prevents man-in-the-middle attacks by validating server certificates
 * against a known set of certificate hashes.
 * 
 * Supports both:
 * - OkHttp CertificatePinner (simpler, recommended)
 * - Custom TrustManager (advanced, for custom validation logic)
 */
object NetworkSecurity {
    
    /**
     * Example certificate pins for demonstration.
     * In production, replace with actual certificate hashes from your server.
     */
    private val examplePins = setOf(
        "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", // Example pin
        "sha256/BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="  // Backup pin
    )
    
    /**
     * Creates an OkHttpClient with certificate pinning enabled using OkHttp CertificatePinner.
     * 
     * Example pinning format:
     * - "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=" for the public key
     * - Multiple pins can be added for certificate chain validation
     * 
     * Note: In a real application, replace the example pins with actual certificate hashes
     * from your server's SSL certificate.
     */
    fun createSecureClient(): OkHttpClient {
        val certificatePinner = CertificatePinner.Builder()
            // Example: Pin for example.com
            // In production, use: openssl s_client -connect example.com:443 -showcerts
            // Then extract the public key hash using: openssl x509 -pubkey -noout | openssl rsa -pubin -outform der | openssl dgst -sha256 -binary | openssl enc -base64
            .add("example.com", "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
            .add("*.example.com", "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
            // Add more certificate pins as needed
            .build()
        
        return OkHttpClient.Builder()
            .certificatePinner(certificatePinner)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    
    /**
     * Creates an OkHttpClient with custom TrustManager for certificate pinning.
     * This demonstrates the custom TrustManager implementation as required by the project.
     * 
     * @param pinnedCertificates Set of SHA-256 certificate hashes (format: "sha256/...")
     * @return OkHttpClient configured with custom TrustManager
     */
    fun createSecureClientWithCustomTrustManager(
        pinnedCertificates: Set<String> = examplePins
    ): OkHttpClient {
        return CertificatePinningTrustManager.createClientWithCustomTrustManager(pinnedCertificates)
    }
    
    /**
     * Creates an OkHttpClient without certificate pinning (for development/testing).
     * WARNING: Do not use in production!
     */
    fun createUnpinnedClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
