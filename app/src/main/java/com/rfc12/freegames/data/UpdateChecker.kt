package com.rfc12.freegames.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class GhAsset(val name: String = "", val browser_download_url: String = "")

@Serializable
data class GhRelease(val tag_name: String = "", val body: String? = null, val html_url: String = "", val assets: List<GhAsset> = emptyList())

data class UpdateInfo(val version: String, val notes: String, val downloadUrl: String)

sealed interface UpdateResult {
    data class Available(val info: UpdateInfo) : UpdateResult
    data object UpToDate : UpdateResult
    data object Failed : UpdateResult
}

/**
 * Checks the latest GitHub release of this project. Only an anonymous GET to the public
 * GitHub API is made; no personal data is sent.
 */
object UpdateChecker {
    /** Only the newest section of the changelog, without Markdown marks. */
    fun latestNotes(notes: String): String {
        val lines = notes.lines()
        val from = lines.indexOfFirst { it.startsWith("## ") }
        val body = if (from < 0) lines else lines.drop(from + 1).takeWhile { !it.startsWith("## ") }
        return body.joinToString("\n") { it.replace("**", "").replace("`", "").replace(Regex("^[-*] "), "• ") }.trim()
    }

    const val LATEST_URL = "https://api.github.com/repos/RFC12/free-games-claimer-android/releases/latest"
    private val json = Json { ignoreUnknownKeys = true }

    /** Compares dotted versions ("v1.2.10" > "1.2.9"). Non-numeric suffixes are ignored. */
    fun isNewer(remote: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-', '+').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val a = parts(remote); val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun parse(body: String, current: String): UpdateResult {
        val r = runCatching { json.decodeFromString<GhRelease>(body) }.getOrNull() ?: return UpdateResult.Failed
        if (r.tag_name.isBlank()) return UpdateResult.Failed
        if (!isNewer(r.tag_name, current)) return UpdateResult.UpToDate
        val apk = r.assets.firstOrNull { it.name.endsWith(".apk") }?.browser_download_url ?: r.html_url
        return UpdateResult.Available(UpdateInfo(r.tag_name.removePrefix("v"), r.body.orEmpty().take(1500), apk))
    }

    suspend fun check(current: String): UpdateResult = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(LATEST_URL).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "FreeGamesClaimer-Android")
            try {
                if (c.responseCode != 200) UpdateResult.Failed
                else parse(c.inputStream.bufferedReader().use { it.readText() }, current)
            } finally { c.disconnect() }
        }.getOrDefault(UpdateResult.Failed)
    }
}
