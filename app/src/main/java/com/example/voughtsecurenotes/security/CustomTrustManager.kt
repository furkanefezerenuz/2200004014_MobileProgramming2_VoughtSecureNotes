package com.example.voughtsecurenotes.security

import android.util.Log
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/**
 * Custom TrustManager for certificate pinning.
 * 
 * This TrustManager validates server certificates against a known set of
 * certificate hashes (pins) to prevent man-in-the-middle attacks.
 * 
 * Implementation Details:
 * - Validates certificate chain against pinned certificates
 * - Uses SHA-256 hashing for certificate validation
 * - Throws CertificateException if certificate doesn't match any pin
 */
class CustomTrustManager(
    private val pinnedCertificates: Set<String> // SHA-256 hashes in base64 format
) : X509TrustManager {

    companion object {
        private const val TAG = "CustomTrustManager"
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        // Client certificates not used in this implementation
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        if (chain == null || chain.isEmpty()) {
            throw CertificateException("Certificate chain is empty")
        }

        // Validate each certificate in the chain
        for (certificate in chain) {
            val certHash = certificate.publicKey.encoded
                .let { java.security.MessageDigest.getInstance("SHA-256").digest(it) }
                .let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }

            val sha256Pin = "sha256/$certHash"

            if (pinnedCertificates.contains(sha256Pin)) {
                Log.d(TAG, "Certificate pin matched: $sha256Pin")
                return // Certificate is valid
            }
        }

        // No certificate in chain matched any pin
        throw CertificateException("Certificate pinning validation failed. No matching certificate found.")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> {
        return emptyArray()
    }
}

