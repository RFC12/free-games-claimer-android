package com.rfc12.freegames.data

import android.content.Context
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Country used to choose which giveaways to show. Asked to Steam's own store page, which already answers with the
 * country of the connection; no other service is involved. Without network: the phone network, then the system language.
 */
object Region {
    private val cookie = Regex("steamCountry=([A-Z]{2})(?![A-Za-z])")

    fun fromHeaders(setCookie: List<String>): String? = setCookie.firstNotNullOfOrNull { cookie.find(it)?.groupValues?.get(1) }

    private fun valid(c: String?) = c?.uppercase()?.takeIf { it.length == 2 && it.all { x -> x in 'A'..'Z' } }

    suspend fun detect(c: Context): String? = withContext(Dispatchers.IO) {
        val fromStore = runCatching {
            val h = URL("https://store.steampowered.com/about/").openConnection() as HttpURLConnection
            h.connectTimeout = 8000; h.readTimeout = 8000
            try { h.responseCode; fromHeaders(h.headerFields.filterKeys { it.equals("Set-Cookie", true) }.values.flatten()) } finally { h.disconnect() }
        }.getOrNull()
        fromStore ?: valid(c.getSystemService(TelephonyManager::class.java)?.networkCountryIso) ?: valid(Locale.getDefault().country)
    }
}
