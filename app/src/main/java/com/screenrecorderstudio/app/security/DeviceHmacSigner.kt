package com.screenrecorderstudio.app.security

import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * HMAC-SHA256 request signer for a per-installation key provisioned by the backend.
 *
 * Never put a shared HMAC secret in BuildConfig, resources, or the APK. Provision
 * the same random 32-byte key to this Android Keystore alias and the server's
 * device-key registry over an authenticated HTTPS enrollment flow.
 *
 * Call provisionKeyFromBase64() and sign() on a background dispatcher. The
 * encoded key exists briefly in app memory during provisioning; clear caller
 * buffers after use. Android Keystore protects the imported key at rest.
 */
class DeviceHmacSigner {
    fun hasProvisionedKey(): Boolean = withKeyStore { containsAlias(KEY_ALIAS) }

    fun provisionKeyFromBase64(encodedKey: String) {
        val rawKey = Base64.decode(encodedKey, Base64.DEFAULT)
        try {
            require(rawKey.size == KEY_BYTES) { "Device signing key must be exactly 32 bytes." }
            val key = SecretKeySpec(rawKey, HMAC_ALGORITHM)
            val protection = KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
            withKeyStore { setEntry(KEY_ALIAS, KeyStore.SecretKeyEntry(key), protection) }
        } finally {
            rawKey.fill(0)
        }
    }

    fun sign(
        deviceId: String,
        method: String,
        pathAndQuery: String,
        body: ByteArray,
        timestampSeconds: Long = System.currentTimeMillis() / 1_000L
    ): SignedRequestHeaders {
        require(Regex(DEVICE_ID_PATTERN).matches(deviceId)) { "Invalid device identifier." }
        require(Regex(HTTP_METHOD_PATTERN).matches(method)) { "Invalid HTTP method." }
        require(pathAndQuery.startsWith("/") && !pathAndQuery.startsWith("//")) {
            "Request target must be an origin-form path."
        }

        val nonceBytes = ByteArray(NONCE_BYTES).also(SecureRandom()::nextBytes)
        val nonce = Base64.encodeToString(
            nonceBytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        nonceBytes.fill(0)

        val bodyHash = MessageDigest.getInstance("SHA-256")
            .digest(body)
            .toHex()
        val canonical = listOf(
            method.uppercase(Locale.US),
            pathAndQuery,
            timestampSeconds.toString(),
            nonce,
            bodyHash
        ).joinToString("\n")

        val key = withKeyStore {
            getKey(KEY_ALIAS, null) as? javax.crypto.SecretKey
        } ?: error("No device signing key is provisioned. Complete authenticated enrollment first.")

        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(key)
        val signature = mac.doFinal(canonical.toByteArray(Charsets.UTF_8)).toHex()
        return SignedRequestHeaders(
            deviceId = deviceId,
            timestamp = timestampSeconds.toString(),
            nonce = nonce,
            signature = signature
        )
    }

    fun deleteProvisionedKey() {
        withKeyStore { if (containsAlias(KEY_ALIAS)) deleteEntry(KEY_ALIAS) }
    }

    private inline fun <T> withKeyStore(block: KeyStore.() -> T): T {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.block()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "screen_recorder_device_hmac_v1"
        private const val HMAC_ALGORITHM = "HmacSHA256"
        private const val KEY_BYTES = 32
        private const val NONCE_BYTES = 18
        private const val DEVICE_ID_PATTERN = "^[A-Za-z0-9_-]{8,80}$"
        private const val HTTP_METHOD_PATTERN = "^[A-Za-z]{3,10}$"
    }
}

data class SignedRequestHeaders(
    val deviceId: String,
    val timestamp: String,
    val nonce: String,
    val signature: String
) {
    fun asMap(): Map<String, String> = mapOf(
        "X-Device-Id" to deviceId,
        "X-Timestamp" to timestamp,
        "X-Nonce" to nonce,
        "X-Signature" to signature
    )
}
