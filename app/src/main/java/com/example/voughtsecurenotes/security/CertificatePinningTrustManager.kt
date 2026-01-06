package com.example.voughtsecurenotes.security

import okhttp3.OkHttpClient
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * CertificatePinningTrustManager provides custom TrustManager implementation
 * for certificate pinning with OkHttp.
 * 
 * This combines the default system trust manager with custom pinning logic
 * to ensure both system certificate validation and custom pinning.
 */
object CertificatePinningTrustManager {

    /**
     * Creates an OkHttpClient with custom TrustManager for certificate pinning.
     * 
     * @param pinnedCertificates Set of SHA-256 certificate hashes (format: "sha256/...")
     * @return OkHttpClient configured with custom TrustManager
     */
    fun createClientWithCustomTrustManager(pinnedCertificates: Set<String>): OkHttpClient {
        // Get default TrustManager
        val trustManagerFactory = TrustManagerFactory.getInstance(
            TrustManagerFactory.getDefaultAlgorithm()
        )
        trustManagerFactory.init(null as KeyStore?)

        val defaultTrustManager = trustManagerFactory.trustManagers
            .firstOrNull { it is X509TrustManager } as? X509TrustManager
            ?: throw IllegalStateException("No X509TrustManager found")

        // Create custom TrustManager with pinning
        val customTrustManager = CustomTrustManager(pinnedCertificates)

        // Create SSLContext with custom TrustManager
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf<TrustManager>(customTrustManager), java.security.SecureRandom())

        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, defaultTrustManager)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

