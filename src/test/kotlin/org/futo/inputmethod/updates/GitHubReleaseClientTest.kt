package org.futo.inputmethod.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class GitHubReleaseClientTest {
    @Test
    fun fetchLatestReleaseParsesValidMultiAssetReleaseAndSendsExpectedRequest() {
        val requests = mutableListOf<Pair<String, Map<String, String>>>()
        val payload = """
            {
              "tag_name": "dev-42",
              "name": "Dev Build 42",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/Techkilladis/tanglish-keyboard/releases/download/dev-42/checksums.txt",
                  "size": 128
                },
                {
                  "name": "tanglish-keyboard-unstable-vc12005.apk",
                  "browser_download_url": "https://github.com/Techkilladis/tanglish-keyboard/releases/download/dev-42/tanglish-keyboard-unstable-vc12005.apk",
                  "size": 24500123
                }
              ]
            }
        """.trimIndent()

        val transport = HttpGetTextTransport { url, headers ->
            requests.add(url to headers)
            HttpTextResponse(statusCode = 200, body = payload)
        }

        val result = GitHubReleaseClient.fetchLatestRelease(transport = transport)

        assertEquals(1, requests.size)
        val (requestedUrl, headers) = requests.single()
        assertEquals("https://api.github.com/repos/Techkilladis/tanglish-keyboard/releases/latest", requestedUrl)
        assertEquals("application/vnd.github+json", headers["Accept"])
        assertTrue(!headers["User-Agent"].isNullOrBlank())

        assertNotNull(result)
        assertEquals(12005, result!!.nextVersion)
        assertEquals(
            "https://github.com/Techkilladis/tanglish-keyboard/releases/download/dev-42/tanglish-keyboard-unstable-vc12005.apk",
            result.apkUrl
        )
        assertEquals("dev-42", result.nextVersionString)
    }

    @Test
    fun isNewerComparesNextVersionAgainstCurrentVersionCode() {
        val result = UpdateResult(
            nextVersion = 12005,
            apkUrl = "https://example.com/app-vc12005.apk",
            nextVersionString = "dev-42"
        )

        assertTrue(result.isNewer(currentVersionCode = 12004))
        assertFalse(result.isNewer(currentVersionCode = 12005))
        assertFalse(result.isNewer(currentVersionCode = 12006))
    }

    @Test
    fun fetchLatestReleaseReturnsNullOnNon2xxStatusCodes() {
        for (status in listOf(403, 404, 500)) {
            val transport = HttpGetTextTransport { _, _ ->
                HttpTextResponse(statusCode = status, body = """{"message":"error"}""")
            }
            assertNull("Expected null for HTTP $status", GitHubReleaseClient.fetchLatestRelease(transport))
        }
    }

    @Test
    fun fetchLatestReleaseReturnsNullOnEmptyOrMalformedJson() {
        for (body in listOf("", "   ", "{not valid json", "[]")) {
            val transport = HttpGetTextTransport { _, _ ->
                HttpTextResponse(statusCode = 200, body = body)
            }
            assertNull(GitHubReleaseClient.fetchLatestRelease(transport))
        }
    }

    @Test
    fun fetchLatestReleaseReturnsNullWhenApkAssetIsMissingOrMalformed() {
        val payloads = listOf(
            // No apk asset
            """{"tag_name":"dev-42","assets":[{"name":"notes.txt","browser_download_url":"https://example.com/notes.txt"}]}""",
            // Apk without vc<VERSION_CODE>
            """{"tag_name":"dev-42","assets":[{"name":"tanglish-keyboard-unstable.apk","browser_download_url":"https://example.com/a.apk"}]}""",
            // Apk with non-numeric vc token
            """{"tag_name":"dev-42","assets":[{"name":"tanglish-keyboard-unstable-vcabc.apk","browser_download_url":"https://example.com/a.apk"}]}""",
            // Apk with overflowing vc token
            """{"tag_name":"dev-42","assets":[{"name":"tanglish-keyboard-unstable-vc99999999999999.apk","browser_download_url":"https://example.com/a.apk"}]}""",
            // Missing tag_name
            """{"tag_name":"","assets":[{"name":"tanglish-keyboard-unstable-vc12005.apk","browser_download_url":"https://example.com/a.apk"}]}""",
            // Missing browser_download_url
            """{"tag_name":"dev-42","assets":[{"name":"tanglish-keyboard-unstable-vc12005.apk","browser_download_url":""}]}"""
        )

        for (payload in payloads) {
            val transport = HttpGetTextTransport { _, _ ->
                HttpTextResponse(statusCode = 200, body = payload)
            }
            assertNull(GitHubReleaseClient.fetchLatestRelease(transport))
        }
    }

    @Test
    fun fetchLatestReleaseReturnsNullWhenTransportThrows() {
        val transport = HttpGetTextTransport { _, _ ->
            throw IOException("Network unreachable")
        }
        assertNull(GitHubReleaseClient.fetchLatestRelease(transport))
    }

    @Test
    fun fetchLatestReleaseParsesDeltaPatchesAndReleaseNotes() {
        val payload = """
            {
              "tag_name": "v0.1.5",
              "body": "Faster Tamil swipe & bug fixes",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "tanglish-keyboard-vc100005.apk",
                  "browser_download_url": "https://example.com/tanglish-keyboard-vc100005.apk",
                  "size": 120000000
                },
                {
                  "name": "tanglish-keyboard-patch-vc100004-to-vc100005.bsdiff",
                  "browser_download_url": "https://example.com/patch-100004.bsdiff",
                  "size": 1500000
                },
                {
                  "name": "tanglish-keyboard-patch-vc100003-to-vc100005.bsdiff",
                  "browser_download_url": "https://example.com/patch-100003.bsdiff",
                  "size": 2400000
                }
              ]
            }
        """.trimIndent()

        val result = GitHubReleaseClient.fetchLatestRelease(
            transport = { _, _ -> HttpTextResponse(200, payload) }
        )

        assertNotNull(result)
        assertEquals(100005, result!!.nextVersion)
        assertEquals(120000000L, result.apkSizeBytes)
        assertEquals("Faster Tamil swipe & bug fixes", result.releaseNotes)
        assertEquals(2, result.patches.size)
        assertEquals("https://example.com/patch-100004.bsdiff", result.patchFor(100004)?.patchUrl)
        assertEquals(1500000L, result.patchFor(100004)?.sizeBytes)
        assertNull(result.patchFor(100001))
    }

    @Test
    fun fetchLatestReleaseIgnoresDraftAndPrerelease() {
        val draftPayload = """{"tag_name":"v0.1.5","draft":true,"prerelease":false,"assets":[{"name":"app-vc100005.apk","browser_download_url":"https://example.com/a.apk"}]}"""
        val prePayload = """{"tag_name":"v0.1.5","draft":false,"prerelease":true,"assets":[{"name":"app-vc100005.apk","browser_download_url":"https://example.com/a.apk"}]}"""

        assertNull(GitHubReleaseClient.fetchLatestRelease(transport = { _, _ -> HttpTextResponse(200, draftPayload) }))
        assertNull(GitHubReleaseClient.fetchLatestRelease(transport = { _, _ -> HttpTextResponse(200, prePayload) }))
    }
}
