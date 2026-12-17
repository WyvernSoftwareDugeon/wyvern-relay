package com.wyvernsystems.relay

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Status of The Keep backend as seen from this device. */
enum class KeepStatus { CHECKING, ONLINE, OFFLINE, NOT_CONFIGURED }

/** Minimal client for The Keep. Only the health check exists so far. */
class KeepClient(private val baseUrl: String = BuildConfig.KEEP_URL) {

    private companion object {
        const val TAG = "KeepClient"
    }

    suspend fun checkHealth(): KeepStatus {
        if (baseUrl.isBlank()) return KeepStatus.NOT_CONFIGURED
        return withContext(Dispatchers.IO) {
            try {
                val conn = URL("$baseUrl/healthz").openConnection() as HttpURLConnection
                conn.connectTimeout = 2_000
                conn.readTimeout = 2_000
                try {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    if (conn.responseCode == 200 && body.trim() == "ok") KeepStatus.ONLINE
                    else KeepStatus.OFFLINE
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Health check to $baseUrl failed: $e")
                KeepStatus.OFFLINE
            }
        }
    }
}
