package com.screenrecorderstudio.app.security

import android.content.Context
import com.screenrecorderstudio.app.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sends operations through the first-party HTTPS proxy, signing exact request
 * bytes with the installation key held by Android Keystore.
 *
 * Do not use this as account authorization. Backend operations must still check
 * the authenticated account, entitlement and operation-specific permissions.
 */
class SignedBackendClient(
    context: Context,
    private val signer: DeviceHmacSigner = DeviceHmacSigner()
) {
    private val enrollment = PlayIntegrityEnrollment(context.applicationContext)

    suspend fun executeOperation(
        operation: String,
        payload: JSONObject = JSONObject()
    ): JSONObject = withContext(Dispatchers.IO) {
        require(operation.matches(Regex("^[A-Za-z0-9_-]{1,40}$"))) {
            "Invalid operation identifier."
        }
        val baseUrl = BuildConfig.SECURITY_BACKEND_BASE_URL.trim().trimEnd('/')
        require(baseUrl.startsWith("https://")) {
            "A first-party HTTPS security backend must be configured."
        }
        val deviceId = enrollment.getOrCreateInstallationId()
        if (!signer.hasProvisionedKey()) {
            val result = enrollment.attestInstallation()
            require(result.trusted) {
                "This installation failed Play Integrity verification or device-key provisioning."
            }
        }

        val body = JSONObject()
            .put("operation", operation)
            .put("payload", payload)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val requestPath = "/v1/proxy"
        val headers = signer.sign(
            deviceId = deviceId,
            method = "POST",
            pathAndQuery = requestPath,
            body = body
        )

        val connection = URL(baseUrl + requestPath).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            headers.asMap().forEach(connection::setRequestProperty)
            connection.outputStream.use { it.write(body) }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException("Protected request failed (HTTP $status).")
            }
            JSONObject(responseBody)
        } finally {
            connection.disconnect()
            body.fill(0)
        }
    }
}
