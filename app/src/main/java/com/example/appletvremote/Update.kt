package com.example.appletvremote

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The latest GitHub release, as far as this app cares about it. */
data class UpdateInfo(
    val version: String,
    val url: String,
    val size: Long,
    val sha256: String?,
)

/** What the update section in settings is currently doing. */
data class UpdateState(
    val checking: Boolean = false,
    val checked: Boolean = false,
    val available: UpdateInfo? = null,
    val downloading: Boolean = false,
    val progress: Float? = null,
    val ready: Boolean = false,
    val error: String? = null,
)

/** Dotted version comparison, tolerant of a leading `v` and suffixes. */
object Versions {

    fun isNewer(latest: String, current: String): Boolean = compare(latest, current) > 0

    fun compare(a: String, b: String): Int {
        val left = parts(a)
        val right = parts(b)
        val size = maxOf(left.size, right.size)
        for (i in 0 until size) {
            val l = left.getOrElse(i) { 0 }
            val r = right.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    private fun parts(value: String): List<Int> =
        value.trim()
            .removePrefix("v")
            .removePrefix("V")
            .split('.', '-', '+')
            .mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
}

/**
 * GitHub Releases as an update feed.
 *
 * The check is the only request this app makes outside the local network, and
 * it happens only when the user opens the update section or taps the button.
 */
object GitHubUpdates {

    private const val API = "https://api.github.com/repos/%s/releases/latest"
    private const val USER_AGENT = "atv-remote-android"

    /** Parse a `releases/latest` body; kept separate so it can be tested. */
    fun parseRelease(body: String): UpdateInfo {
        val json = JSONObject(body)
        val version = json.getString("tag_name")
            .removePrefix("v")
            .removePrefix("V")
        val assets = json.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (!asset.optString("name").endsWith(".apk", ignoreCase = true)) continue
            return UpdateInfo(
                version = version,
                url = asset.getString("browser_download_url"),
                size = asset.optLong("size", 0L),
                sha256 = asset.optString("digest")
                    .takeIf { it.startsWith("sha256:") }
                    ?.removePrefix("sha256:"),
            )
        }
        throw IOException("в релизе нет APK")
    }

    suspend fun latest(repo: String): UpdateInfo {
        val connection = URL(API.format(repo)).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IOException("GitHub: HTTP $code")
            return parseRelease(body)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Download the release APK, reporting progress in 0..1, and verify the
     * SHA-256 GitHub publishes for the asset when it is present.
     */
    suspend fun download(
        info: UpdateInfo,
        target: File,
        onProgress: (Float?) -> Unit,
    ): File {
        val connection = URL(info.url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 60_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("GitHub: HTTP $code")
            val total = connection.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            target.parentFile?.mkdirs()
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read = 0L
                    var nextReport = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        read += count
                        if (total > 0 && read >= nextReport) {
                            onProgress(read.toFloat() / total)
                            nextReport = read + (total / 50).coerceAtLeast(1)
                        }
                    }
                }
            }
            onProgress(1f)
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (info.sha256 != null && !actual.equals(info.sha256, ignoreCase = true)) {
                target.delete()
                throw IOException("контрольная сумма не совпала")
            }
            return target
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            connection.disconnect()
        }
    }
}
