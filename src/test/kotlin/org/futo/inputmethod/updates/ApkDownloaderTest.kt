package org.futo.inputmethod.updates

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ApkDownloaderTest {
    @Test
    fun downloadStreamsApkBytesAndReportsProgress() {
        val apkBytes = ByteArray(32 * 1024) { index -> (index % 251).toByte() }
        val requests = mutableListOf<Pair<String, Map<String, String>>>()
        var closed = false
        val transport = HttpGetStreamTransport { url, headers ->
            requests.add(url to headers)
            HttpStreamResponse(
                statusCode = 200,
                contentLength = apkBytes.size.toLong(),
                bodyStream = ByteArrayInputStream(apkBytes),
                onClose = { closed = true }
            )
        }

        val output = ByteArrayOutputStream()
        val progressUpdates = mutableListOf<Int>()
        val apkUrl = "https://github.com/Techkilladis/tanglish-keyboard/releases/download/dev-42/tanglish-keyboard-unstable-vc12005.apk"

        val outcome = ApkDownloader.download(
            apkUrl = apkUrl,
            output = output,
            transport = transport,
            onProgress = { progressUpdates.add(it) }
        )

        assertEquals(1, requests.size)
        val (requestedUrl, headers) = requests.single()
        assertEquals(apkUrl, requestedUrl)
        assertTrue(!headers["User-Agent"].isNullOrBlank())

        assertTrue(outcome is ApkDownloadOutcome.Success)
        assertEquals(apkBytes.size.toLong(), (outcome as ApkDownloadOutcome.Success).bytesDownloaded)
        assertArrayEquals(apkBytes, output.toByteArray())
        assertTrue(progressUpdates.isNotEmpty())
        assertEquals(100, progressUpdates.last())
        assertEquals(progressUpdates.sorted(), progressUpdates)
        assertTrue(closed)
    }

    @Test
    fun downloadReturnsFailureOnNon2xxStatusCodes() {
        for (status in listOf(403, 404, 500)) {
            var closed = false
            val transport = HttpGetStreamTransport { _, _ ->
                HttpStreamResponse(
                    statusCode = status,
                    contentLength = 128L,
                    bodyStream = ByteArrayInputStream("error".toByteArray()),
                    onClose = { closed = true }
                )
            }
            val output = ByteArrayOutputStream()

            val outcome = ApkDownloader.download(
                apkUrl = "https://example.com/app.apk",
                output = output,
                transport = transport
            )

            assertTrue("Expected failure for HTTP $status", outcome is ApkDownloadOutcome.Failure)
            assertTrue((outcome as ApkDownloadOutcome.Failure).message.contains(status.toString()))
            assertEquals(0, output.size())
            assertTrue(closed)
        }
    }

    @Test
    fun downloadReturnsFailureWhenContentLengthIsMissingOrNonPositive() {
        for (length in listOf(-1L, 0L)) {
            var closed = false
            val transport = HttpGetStreamTransport { _, _ ->
                HttpStreamResponse(
                    statusCode = 200,
                    contentLength = length,
                    bodyStream = ByteArrayInputStream(byteArrayOf(1, 2, 3)),
                    onClose = { closed = true }
                )
            }
            val output = ByteArrayOutputStream()

            val outcome = ApkDownloader.download(
                apkUrl = "https://example.com/app.apk",
                output = output,
                transport = transport
            )

            assertTrue("Expected failure for contentLength=$length", outcome is ApkDownloadOutcome.Failure)
            assertEquals(0, output.size())
            assertTrue(closed)
        }
    }

    @Test
    fun downloadReturnsFailureWhenBodyStreamIsNull() {
        var closed = false
        val transport = HttpGetStreamTransport { _, _ ->
            HttpStreamResponse(
                statusCode = 200,
                contentLength = 100L,
                bodyStream = null,
                onClose = { closed = true }
            )
        }
        val output = ByteArrayOutputStream()

        val outcome = ApkDownloader.download(
            apkUrl = "https://example.com/app.apk",
            output = output,
            transport = transport
        )

        assertTrue(outcome is ApkDownloadOutcome.Failure)
        assertTrue(closed)
    }

    @Test
    fun downloadReturnsFailureOnTruncatedStream() {
        val transport = HttpGetStreamTransport { _, _ ->
            HttpStreamResponse(
                statusCode = 200,
                contentLength = 1024L,
                bodyStream = ByteArrayInputStream(ByteArray(256))
            )
        }
        val output = ByteArrayOutputStream()

        val outcome = ApkDownloader.download(
            apkUrl = "https://example.com/app.apk",
            output = output,
            transport = transport
        )

        assertTrue(outcome is ApkDownloadOutcome.Failure)
    }

    @Test
    fun downloadReturnsFailureWhenStreamThrowsMidTransfer() {
        var closed = false
        val failingStream = object : java.io.InputStream() {
            private var reads = 0
            override fun read(): Int = throw java.io.IOException("Unexpected EOF")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (reads++ == 0) {
                    b[off] = 42
                    return 1
                }
                throw java.io.IOException("Connection reset")
            }
        }
        val transport = HttpGetStreamTransport { _, _ ->
            HttpStreamResponse(
                statusCode = 200,
                contentLength = 100L,
                bodyStream = failingStream,
                onClose = { closed = true }
            )
        }
        val output = ByteArrayOutputStream()

        val outcome = ApkDownloader.download(
            apkUrl = "https://example.com/app.apk",
            output = output,
            transport = transport
        )

        assertTrue(outcome is ApkDownloadOutcome.Failure)
        assertTrue((outcome as ApkDownloadOutcome.Failure).message.contains("Connection reset"))
        assertTrue(closed)
    }

    @Test
    fun downloadReturnsFailureWhenTransportThrows() {
        val transport = HttpGetStreamTransport { _, _ ->
            throw java.io.IOException("Network unreachable")
        }
        val output = ByteArrayOutputStream()

        val outcome = ApkDownloader.download(
            apkUrl = "https://example.com/app.apk",
            output = output,
            transport = transport
        )

        assertTrue(outcome is ApkDownloadOutcome.Failure)
        assertTrue((outcome as ApkDownloadOutcome.Failure).message.contains("Network unreachable"))
    }
}
