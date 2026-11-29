package com.screenrecorderstudio.app.security

import android.content.Context
import com.screenrecorderstudio.app.BuildConfig
import org.json.JSONObject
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
    private val transport by lazy { SecurityHttpClient() }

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

        try {
            try {
                transport.post(requestPath, body, headers.asMap())
            } catch (firstFailure: SecurityBackendException) {
                if (firstFailure.statusCode != 401) throw firstFailure
                // Recover from expired server-side device keys or cleared app data.
                signer.deleteProvisionedKey()
                val renewed = enrollment.attestInstallation()
                require(renewed.trusted) { "Device re-enrollment did not pass Play Integrity verification." }
                val renewedHeaders = signer.sign(
                    deviceId = renewed.deviceId,
                    method = "POST",
                    pathAndQuery = requestPath,
                    body = body
                )
                transport.post(requestPath, body, renewedHeaders.asMap())
            }
        } finally {
            body.fill(0)
        }
    }
}
