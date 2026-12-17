package com.wyvernsystems.relay

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Status of The Keep backend as seen from this device. */
enum class KeepStatus { CHECKING, ONLINE, OFFLINE, NOT_CONFIGURED }

/** An HTTP error from The Keep. [code] 401 means the session is no longer valid. */
class KeepApiException(val code: Int, message: String) : Exception(message) {
    val isUnauthorized: Boolean get() = code == 401
}

/** Minimal HTTP client for The Keep. All calls run on the IO dispatcher. */
class KeepClient(private val baseUrl: String = BuildConfig.KEEP_URL) {

    private companion object {
        const val TAG = "KeepClient"
        const val TIMEOUT_MS = 3_000
    }

    suspend fun checkHealth(): KeepStatus {
        if (baseUrl.isBlank()) return KeepStatus.NOT_CONFIGURED
        return try {
            if (request("GET", "/healthz").trim() == "ok") KeepStatus.ONLINE else KeepStatus.OFFLINE
        } catch (e: Exception) {
            Log.w(TAG, "Health check to $baseUrl failed: $e")
            KeepStatus.OFFLINE
        }
    }

    suspend fun signIn(displayName: String): KeepSession =
        KeepJson.parseSession(request("POST", "/v1/session", body = KeepJson.signInBody(displayName)))

    suspend fun frequencies(token: String): List<Frequency> =
        KeepJson.parseFrequencies(request("GET", "/v1/frequencies", token))

    suspend fun join(token: String, id: String): Frequency =
        KeepJson.parseFrequency(request("POST", "/v1/frequencies/$id/join", token))

    suspend fun leave(token: String, id: String): Frequency =
        KeepJson.parseFrequency(request("POST", "/v1/frequencies/$id/leave", token))

    /** Sends a request and returns the body, or throws [KeepApiException] on a non-2xx status. */
    private suspend fun request(
        method: String,
        path: String,
        token: String? = null,
        body: String? = null,
    ): String = withContext(Dispatchers.IO) {
        check(baseUrl.isNotBlank()) { "No backend address configured" }
        val conn = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw KeepApiException(code, KeepJson.parseError(text) ?: "HTTP $code")
            }
            text
        } finally {
            conn.disconnect()
        }
    }
}
