/**
 * Provides a network-anchored clock so lottery timing cannot be changed through the device clock.
 *
 * Outstanding issues: Time-based lottery checks are unavailable until a network time sample succeeds.
 */

package com.example.coders

import android.os.SystemClock
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Supplies a shared clock for lottery decisions, independent of the device's wall clock.
 * A network time sample is anchored to Android's monotonic clock, which continues to advance
 * even if the user or emulator changes its displayed time.
 */
object LotteryClock {
    private const val TIME_URL = "https://www.google.com/generate_204"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000

    @Volatile
    private var serverEpochAtAnchorMillis: Long? = null

    @Volatile
    private var elapsedRealtimeAtAnchorMillis: Long? = null

    /** Fetches a fresh server time sample. Returns false if no trustworthy sample is available. */
    suspend fun synchronize(): Boolean = withContext(Dispatchers.IO) {
        val requestStartedAt = SystemClock.elapsedRealtime()
        val connection = (URL(TIME_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
        }

        try {
            connection.responseCode
            val dateHeader = connection.getHeaderField("Date") ?: return@withContext false
            val serverEpoch = runCatching {
                DateTimeFormatter.RFC_1123_DATE_TIME.parse(dateHeader, Instant::from).toEpochMilli()
            }.getOrNull() ?: return@withContext false
            val requestFinishedAt = SystemClock.elapsedRealtime()
            val estimatedServerTimeAtFinish = serverEpoch +
                (requestFinishedAt - requestStartedAt) / 2

            serverEpochAtAnchorMillis = estimatedServerTimeAtFinish
            elapsedRealtimeAtAnchorMillis = requestFinishedAt
            true
        } catch (_: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }

    /** Current synchronized time in Edmonton, or null until a server sample succeeds. */
    fun now(): LocalDateTime? {
        val serverEpoch = serverEpochAtAnchorMillis ?: return null
        val elapsedAtAnchor = elapsedRealtimeAtAnchorMillis ?: return null
        val elapsedNow = SystemClock.elapsedRealtime()
        val estimatedEpoch = serverEpoch + (elapsedNow - elapsedAtAnchor)
        return LocalDateTime.ofInstant(
            Instant.ofEpochMilli(estimatedEpoch),
            LOTTERY_TIME_ZONE
        )
    }
}
