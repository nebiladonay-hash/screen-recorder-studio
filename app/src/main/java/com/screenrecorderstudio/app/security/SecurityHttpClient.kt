package com.screenrecorderstudio.app.security

import com.screenrecorderstudio.app.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.CertificatePinner
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Pinned TLS transport for the first-party security backend only.
 *
 * Configure SECURITY_BACKEND_BASE_URL and SECURITY_BACKEND_SPKI_PINS as public
 * build configuration. Supply at least two current/backup sha256/ pins before
 * enabling the backend in a release. No pins are guessed or embedded here.
 */
class SecurityHttpClient {
    private val baseUrl = BuildConfig.SECURITY_BACKEND_BASE_URL.trim().trimEnd('/')
    private val host: String
    private val client: OkHttpClient

    init {
        require(baseUrl.startsWith("https://")) {
            "A first-party HTTPS security backend must be configured."
        }
        val backendUri = URI(baseUrl)
        require(backendUri.scheme == "https" &&
            backendUri.rawUserInfo == null &&
            backendUri.rawQuery == null &&
            backendUri.rawFragment == null &&
            (backendUri.rawPath.isNullOrEmpty() || backendUri.rawPath == "/")
        ) { "Security backend URL must be a clean HTTPS origin without credentials, path, query or fragment." }
        host = backendUri.host?.takeIf { it.isNotBlank() }
            ?: error("Security backend URL must include a valid host.")
        val pins = BuildConfig.SECURITY_BACKEND_SPKI_PINS
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        require(pins.distinct().size >= 2 && pins.all { it.matches(Regex("^sha256/[A-Za-z0-9+/]{43}=$")) }) {
            "Configure primary and backup SHA-256 SPKI certificate pins for the security backend."
        }
        val pinnerBuilder = CertificatePinner.Builder()
        pins.forEach { pinnerBuilder.add(host, it) }
        client = OkHttpClient.Builder()
            .certificatePinner(pinnerBuilder.build())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(75, TimeUnit.SECONDS)
            .build()
    }

    fun postJson(path: String, payload: JSONObject): JSONObject =
        post(path, payload.toString().toByteArray(Charsets.UTF_8))

    fun post(
        path: String,
        body: ByteArray,
        headers: Map<String, String> = emptyMap()
    ): JSONObject {
        require(path.startsWith("/") && !path.startsWith("//")) {
            "Backend request path must be origin-relative."
        }
        val requestBuilder = Request.Builder()
            .url(baseUrl + path)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
        headers.forEach { (name, value) -> requestBuilder.header(name, value) }
        client.newCall(requestBuilder.build()).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw SecurityBackendException(response.code)
            }
            return JSONObject(responseBody)
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

class SecurityBackendException(val statusCode: Int) :
    IllegalStateException("Security backend request failed (HTTP " + statusCode + ").")
