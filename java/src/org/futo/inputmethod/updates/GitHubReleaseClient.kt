package org.futo.inputmethod.updates

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

const val GITHUB_LATEST_RELEASE_URL =
    "https://api.github.com/repos/Techkilladis/tanglish-keyboard/releases/latest"
const val GITHUB_RELEASES_PAGE_URL =
    "https://github.com/Techkilladis/tanglish-keyboard/releases"
private const val DEFAULT_USER_AGENT = "Tanglish-Keyboard-Updater"
private const val DEFAULT_CONNECT_TIMEOUT_MS = 10_000
private const val DEFAULT_READ_TIMEOUT_MS = 10_000

data class HttpTextResponse(
    val statusCode: Int,
    val body: String
)

fun interface HttpGetTextTransport {
    fun get(url: String, headers: Map<String, String>): HttpTextResponse
}

object HttpUrlConnectionTextTransport : HttpGetTextTransport {
    override fun get(url: String, headers: Map<String, String>): HttpTextResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = DEFAULT_CONNECT_TIMEOUT_MS
            readTimeout = DEFAULT_READ_TIMEOUT_MS
            instanceFollowRedirects = true
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        return try {
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            HttpTextResponse(statusCode = statusCode, body = body)
        } finally {
            connection.disconnect()
        }
    }
}

@Serializable
private data class GitHubReleasePayload(
    @SerialName("tag_name") val tagName: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubReleaseAsset> = emptyList()
)

@Serializable
private data class GitHubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long? = null
)

object GitHubReleaseClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val apkVersionRegex = Regex("""(?:^|[-_.])vc(\d+)\.apk$""", RegexOption.IGNORE_CASE)
    private val patchVersionRegex = Regex("""(?:^|[-_.])patch[-_.]vc(\d+)-to-vc(\d+)\.bsdiff$""", RegexOption.IGNORE_CASE)

    fun fetchLatestRelease(
        transport: HttpGetTextTransport = HttpUrlConnectionTextTransport,
        url: String = GITHUB_LATEST_RELEASE_URL,
        userAgent: String = DEFAULT_USER_AGENT
    ): UpdateResult? {
        val headers = mapOf(
            "Accept" to "application/vnd.github+json",
            "User-Agent" to userAgent
        )
        val response = try {
            transport.get(url, headers)
        } catch (_: Exception) {
            return null
        }

        if (response.statusCode !in 200..299 || response.body.isBlank()) {
            return null
        }

        val release = try {
            json.decodeFromString<GitHubReleasePayload>(response.body)
        } catch (_: Exception) {
            return null
        }

        if (release.tagName.isBlank() || release.draft || release.prerelease) {
            return null
        }

        var apkVersionCode: Int? = null
        var apkUrl: String? = null
        var apkSizeBytes = -1L
        val patches = mutableListOf<Pair<UpdatePatch, Int>>()

        for (asset in release.assets) {
            if (asset.browserDownloadUrl.isBlank()) continue
            if (apkUrl == null) {
                val apkMatch = apkVersionRegex.find(asset.name)
                if (apkMatch != null) {
                    val parsedVersion = apkMatch.groupValues[1].toIntOrNull()
                    if (parsedVersion != null) {
                        apkVersionCode = parsedVersion
                        apkUrl = asset.browserDownloadUrl
                        apkSizeBytes = asset.size ?: -1L
                        continue
                    }
                }
            }
            val patchMatch = patchVersionRegex.find(asset.name)
            if (patchMatch != null) {
                val fromVc = patchMatch.groupValues[1].toIntOrNull() ?: continue
                val toVc = patchMatch.groupValues[2].toIntOrNull() ?: continue
                patches.add(
                    UpdatePatch(
                        fromVersionCode = fromVc,
                        patchUrl = asset.browserDownloadUrl,
                        sizeBytes = asset.size ?: -1L
                    ) to toVc
                )
            }
        }

        val resolvedVersion = apkVersionCode ?: return null
        val resolvedApkUrl = apkUrl ?: return null
        val matchingPatches = patches
            .filter { (_, toVc) -> toVc == resolvedVersion }
            .map { (patch, _) -> patch }

        return UpdateResult(
            nextVersion = resolvedVersion,
            apkUrl = resolvedApkUrl,
            nextVersionString = release.tagName,
            apkSizeBytes = apkSizeBytes,
            releaseNotes = release.body.trim(),
            patches = matchingPatches
        )
    }
}
