package com.screenrecorderstudio.app.security

import android.content.Context
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.PrepareIntegrityTokenRequest
import com.google.android.play.core.integrity.StandardIntegrityTokenRequest
import com.screenrecorderstudio.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID

/**
 * Performs a server-verified Play Integrity check for a sensitive operation.
 *
 * This class does not grant premium entitlements. The backend verifies the token,
 * then provisions a per-installation HMAC key that the app imports into Android
 * Keystore. Keep this flow off the UI thread.
 */
class PlayIntegrityEnrollment(context: Context) {
    private val appContext = context.applicationContext
    private val integrityManager = IntegrityManagerFactory.createStandard(appContext)
    private val deviceHmacSigner = DeviceHmacSigner()

    suspend fun attestInstallation(): AttestationResult = withContext(Dispatchers.IO) {
        val cloudProjectNumber = BuildConfig.PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER.toLongOrNull()
            ?.takeIf { it > 0L }
            ?: error("Play Integrity Cloud project number is not configured.")
        val baseUrl = BuildConfig.SECURITY_BACKEND_BASE_URL.trim().trimEnd('/')
            .takeIf { it.startsWith("https://") }
            ?: error("Security backend HTTPS URL is not configured.")

        val deviceId = getOrCreateInstallationId()
        val challengeResponse = postJson(
            "$baseUrl/v1/integrity/challenge",
            JSONObject().put("deviceId", deviceId)
        )
        val challenge = challengeResponse.getString("challenge")

        val requestHash = sha256Hex(
            listOf(
                "screen-recorder-installation-v1",
                BuildConfig.APPLICATION_ID,
                deviceId,
                challenge
            ).joinToString("\n")
        )

        val provider = integrityManager.prepareIntegrityToken(
            PrepareIntegrityTokenRequest.builder()
                .setCloudProjectNumber(cloudProjectNumber)
                .build()
        ).await()

        val integrityToken = provider.request(
            StandardIntegrityTokenRequest.builder()
                .setRequestHash(requestHash)
                .build()
        ).await().token()

        val verdict = postJson(
            "$baseUrl/v1/integrity/verify",
            JSONObject()
                .put("deviceId", deviceId)
                .put("challenge", challenge)
                .put("requestHash", requestHash)
                .put("integrityToken", integrityToken)
        )

        val trusted = verdict.optString("deviceId") == deviceId &&
            verdict.optBoolean("attested", false) &&
            verdict.optBoolean("appRecognized", false) &&
            verdict.optBoolean("deviceRecognized", false) &&
            verdict.optBoolean("licensed", false)
        if (!trusted) error("This installation did not pass server-side Play Integrity verification.")

        val provisionedKey = verdict.optString("deviceHmacKeyBase64")
            .takeIf { it.isNotBlank() }
            ?: error("The security server did not provision a device signing key.")
        deviceHmacSigner.provisionKeyFromBase64(provisionedKey)

        AttestationResult(
            deviceId = deviceId,
            appRecognized = true,
            deviceRecognized = true,
            licensed = true,
            hmacKeyProvisioned = deviceHmacSigner.hasProvisionedKey()
        )
    }

    fun getOrCreateInstallationId(): String {
        val preferences = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = preferences.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "install_" + UUID.randomUUID().toString().replace("-", "")
        preferences.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    private fun postJson(endpoint: String, payload: JSONObject): JSONObject {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            connection.outputStream.use {
                it.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException("Security verification failed (HTTP $status).")
            }
            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        private const val PREFS = "security_installation"
        private const val KEY_DEVICE_ID = "device_id"
    }
}

data class AttestationResult(
    val deviceId: String,
    val appRecognized: Boolean,
    val deviceRecognized: Boolean,
    val licensed: Boolean,
    val hmacKeyProvisioned: Boolean
) {
    val trusted: Boolean
        get() = appRecognized && deviceRecognized && licensed && hmacKeyProvisioned
}
