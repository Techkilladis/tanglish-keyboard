package org.futo.inputmethod.updates

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

private const val DEFAULT_USER_AGENT = "Tanglish-Keyboard-Updater"
private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 30_000
private const val MAX_REDIRECTS = 5
private const val BUFFER_SIZE_BYTES = 16 * 1024

data class HttpStreamResponse(
    val statusCode: Int,
    val contentLength: Long,
    val bodyStream: InputStream?,
    private val onClose: () -> Unit = {}
) : Closeable {
    override fun close() {
        try {
            bodyStream?.close()
        } finally {
            onClose()
        }
    }
}

fun interface HttpGetStreamTransport {
    fun openStream(url: String, headers: Map<String, String>): HttpStreamResponse
}

object HttpUrlConnectionStreamTransport : HttpGetStreamTransport {
    override fun openStream(url: String, headers: Map<String, String>): HttpStreamResponse {
        var currentUrl = URL(url)
        repeat(MAX_REDIRECTS + 1) { hop ->
            val connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }

            val statusCode = try {
                connection.responseCode
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }

            if (statusCode in listOf(301, 302, 303, 307, 308)) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank() || hop == MAX_REDIRECTS) {
                    throw IOException("Redirect failed with HTTP $statusCode")
                }
                currentUrl = URL(currentUrl, location)
                return@repeat
            }

            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            return HttpStreamResponse(
                statusCode = statusCode,
                contentLength = connection.contentLengthLong,
                bodyStream = stream,
                onClose = { connection.disconnect() }
            )
        }
        throw IOException("Too many redirects")
    }
}

sealed class ApkDownloadOutcome {
    data class Success(val bytesDownloaded: Long) : ApkDownloadOutcome()
    data class Failure(val message: String, val cause: Throwable? = null) : ApkDownloadOutcome()
}

object ApkDownloader {
    fun download(
        apkUrl: String,
        output: OutputStream,
        transport: HttpGetStreamTransport = HttpUrlConnectionStreamTransport,
        userAgent: String = DEFAULT_USER_AGENT,
        onProgress: (Int) -> Unit = {},
        onProgressBytes: (bytesDownloaded: Long, totalBytes: Long, progress: Int) -> Unit = { _, _, _ -> }
    ): ApkDownloadOutcome {
        val headers = mapOf("User-Agent" to userAgent)
        val response = try {
            transport.openStream(apkUrl, headers)
        } catch (e: Exception) {
            return ApkDownloadOutcome.Failure(
                message = "Network error: ${e.message ?: e::class.java.simpleName}",
                cause = e
            )
        }

        return response.use { res ->
            if (res.statusCode !in 200..299) {
                return@use ApkDownloadOutcome.Failure("HTTP ${res.statusCode}")
            }
            if (res.contentLength <= 0L) {
                return@use ApkDownloadOutcome.Failure("Missing content length")
            }
            val bodyStream = res.bodyStream
                ?: return@use ApkDownloadOutcome.Failure("Empty response body")

            try {
                val buffer = ByteArray(BUFFER_SIZE_BYTES)
                var totalRead = 0L
                var lastProgress = -1
                while (true) {
                    val read = bodyStream.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    totalRead += read
                    val progress = ((totalRead * 100L) / res.contentLength).toInt().coerceIn(0, 100)
                    if (progress != lastProgress) {
                        lastProgress = progress
                        onProgress(progress)
                        onProgressBytes(totalRead, res.contentLength, progress)
                    }
                }
                if (totalRead < res.contentLength) {
                    return@use ApkDownloadOutcome.Failure(
                        "Incomplete download: expected ${res.contentLength} bytes, got $totalRead"
                    )
                }
                ApkDownloadOutcome.Success(bytesDownloaded = totalRead)
            } catch (e: Exception) {
                ApkDownloadOutcome.Failure(
                    message = "Stream error: ${e.message ?: e::class.java.simpleName}",
                    cause = e
                )
            }
        }
    }
}
