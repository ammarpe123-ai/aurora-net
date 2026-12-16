package com.auroranet.app.data.diagnostics

import com.auroranet.app.core.metrics.Statistics
import com.auroranet.app.core.model.StopReason
import com.auroranet.app.core.model.TransferDirection
import com.auroranet.app.core.model.TransferResult
import com.auroranet.app.core.validation.EndpointValidator
import com.auroranet.app.core.validation.UrlValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext
import kotlin.math.min

/**
 * Conservative, user-initiated throughput measurement. It only talks to a URL the user supplies,
 * is capped in both bytes and time, and reports the exact byte count, duration and stop reason so
 * the result can be judged rather than trusted blindly.
 *
 * A single transfer through one connection is a rough sample, not an operator benchmark.
 */
class SpeedTestRunner {

    suspend fun download(
        url: String?,
        maxBytes: Long,
        maxDurationMillis: Long,
        onProgress: (bytes: Long, elapsedMillis: Long) -> Unit = { _, _ -> },
    ): TransferResult = withContext(Dispatchers.IO) {
        val validated = validate(url) ?: return@withContext notConfigured(TransferDirection.DOWNLOAD)
        val byteCap = maxBytes.coerceIn(MIN_BYTES, MAX_BYTES)
        val timeCap = maxDurationMillis.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(validated.url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", LatencyProbe.USER_AGENT)
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                return@withContext errorResult(TransferDirection.DOWNLOAD, validated.host, status, "HTTP $status")
            }

            val input = connection.inputStream
            val buffer = ByteArray(BUFFER_SIZE)
            var bytes = 0L
            var firstByteNanos: Long? = null
            var stopReason = StopReason.COMPLETED

            input.use { stream ->
                while (true) {
                    coroutineContext.ensureActive()
                    if (bytes >= byteCap) {
                        stopReason = StopReason.BYTE_LIMIT
                        break
                    }
                    val remaining = (byteCap - bytes).coerceAtMost(buffer.size.toLong()).toInt()
                    val read = stream.read(buffer, 0, remaining)
                    if (read <= 0) break
                    if (firstByteNanos == null) firstByteNanos = System.nanoTime()
                    bytes += read
                    val elapsed = (System.nanoTime() - firstByteNanos) / 1_000_000
                    onProgress(bytes, elapsed)
                    if (elapsed >= timeCap) {
                        stopReason = StopReason.TIME_LIMIT
                        break
                    }
                }
            }

            val duration = firstByteNanos?.let { (System.nanoTime() - it) / 1_000_000 } ?: 0L
            if (bytes == 0L) {
                return@withContext errorResult(TransferDirection.DOWNLOAD, validated.host, status, "empty_response")
            }
            TransferResult(
                direction = TransferDirection.DOWNLOAD,
                host = validated.host,
                bytes = bytes,
                durationMillis = duration.coerceAtLeast(1),
                bitsPerSecond = Statistics.bitsPerSecond(bytes, duration),
                stopReason = stopReason,
                httpStatus = status,
            )
        } catch (e: IOException) {
            errorResult(TransferDirection.DOWNLOAD, validated.host, null, e.javaClass.simpleName)
        } catch (e: RuntimeException) {
            errorResult(TransferDirection.DOWNLOAD, validated.host, null, e.javaClass.simpleName)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    suspend fun upload(
        url: String?,
        maxBytes: Long,
        maxDurationMillis: Long,
        onProgress: (bytes: Long, elapsedMillis: Long) -> Unit = { _, _ -> },
    ): TransferResult = withContext(Dispatchers.IO) {
        val validated = validate(url) ?: return@withContext notConfigured(TransferDirection.UPLOAD)
        val byteCap = maxBytes.coerceIn(MIN_BYTES, MAX_BYTES)
        val timeCap = maxDurationMillis.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(validated.url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setChunkedStreamingMode(BUFFER_SIZE)
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", LatencyProbe.USER_AGENT)
            }

            val payload = ByteArray(BUFFER_SIZE) { 0x41 }
            var bytes = 0L
            var firstWriteNanos: Long? = null
            var stopReason = StopReason.COMPLETED

            connection.outputStream.use { stream ->
                while (true) {
                    coroutineContext.ensureActive()
                    if (bytes >= byteCap) {
                        stopReason = StopReason.BYTE_LIMIT
                        break
                    }
                    val chunk = min(payload.size.toLong(), byteCap - bytes).toInt()
                    stream.write(payload, 0, chunk)
                    if (firstWriteNanos == null) firstWriteNanos = System.nanoTime()
                    bytes += chunk
                    val elapsed = (System.nanoTime() - firstWriteNanos) / 1_000_000
                    onProgress(bytes, elapsed)
                    if (elapsed >= timeCap) {
                        stopReason = StopReason.TIME_LIMIT
                        break
                    }
                }
                stream.flush()
            }

            val status = runCatching { connection.responseCode }.getOrDefault(-1)
            val duration = firstWriteNanos?.let { (System.nanoTime() - it) / 1_000_000 } ?: 0L
            if (bytes == 0L) {
                return@withContext errorResult(TransferDirection.UPLOAD, validated.host, status, "no_bytes_sent")
            }
            TransferResult(
                direction = TransferDirection.UPLOAD,
                host = validated.host,
                bytes = bytes,
                durationMillis = duration.coerceAtLeast(1),
                bitsPerSecond = Statistics.bitsPerSecond(bytes, duration),
                stopReason = stopReason,
                httpStatus = status.takeIf { it > 0 },
                error = if (status in 200..399 || status == -1) null else "HTTP $status",
            )
        } catch (e: IOException) {
            errorResult(TransferDirection.UPLOAD, validated.host, null, e.javaClass.simpleName)
        } catch (e: RuntimeException) {
            errorResult(TransferDirection.UPLOAD, validated.host, null, e.javaClass.simpleName)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun validate(url: String?): UrlValidation.Valid? {
        if (url.isNullOrBlank()) return null
        return when (val result = EndpointValidator.validateHttps(url)) {
            is UrlValidation.Valid -> result
            is UrlValidation.Invalid -> null
        }
    }

    private fun notConfigured(direction: TransferDirection) = TransferResult(
        direction = direction,
        host = null,
        bytes = 0,
        durationMillis = 0,
        bitsPerSecond = null,
        stopReason = StopReason.NOT_CONFIGURED,
    )

    private fun errorResult(
        direction: TransferDirection,
        host: String?,
        status: Int?,
        error: String,
    ) = TransferResult(
        direction = direction,
        host = host,
        bytes = 0,
        durationMillis = 0,
        bitsPerSecond = null,
        stopReason = StopReason.ERROR,
        httpStatus = status,
        error = error,
    )

    companion object {
        const val MIN_BYTES = 256L * 1024
        const val MAX_BYTES = 50L * 1024 * 1024
        const val MIN_DURATION_MS = 2_000L
        const val MAX_DURATION_MS = 60_000L
        private const val BUFFER_SIZE = 32 * 1024
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
    }
}
