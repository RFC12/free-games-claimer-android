package com.rfc12.freegames.data

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** App languages with the flag shown in the picker and the codes each store expects. */
object Lang {
    data class Option(val code: String, val flag: String, val label: String, val epic: String, val steam: String)

    val all = listOf(
        Option("es", flagOf("ES"), "Español", "es-ES", "spanish"),
        Option("en", flagOf("US"), "English", "en-US", "english"),
        Option("pt", flagOf("BR"), "Português", "pt-BR", "brazilian"),
        Option("fr", flagOf("FR"), "Français", "fr", "french"),
        Option("ja", flagOf("JP"), "日本語", "ja", "japanese"),
    )

    /** Language in use, set by the activity or restored from settings by the background worker. */
    @Volatile var code: String = ""

    fun current(): Option {
        val c = code.ifBlank { Locale.getDefault().language }
        return all.firstOrNull { it.code == c } ?: all.first { it.code == "en" }
    }

    /** Context whose resources use the app language (background notifications on Android 12 and older). */
    fun localized(context: Context): Context {
        if (code.isBlank()) return context
        val cfg = Configuration(context.resources.configuration)
        cfg.setLocale(Locale.forLanguageTag(code))
        return context.createConfigurationContext(cfg)
    }
}

/** Flag emoji for an ISO country code ("CO" gives the Colombian flag); empty when the code is not valid. */
fun flagOf(country: String): String {
    if (country.length != 2 || country.any { it !in 'A'..'Z' }) return ""
    return country.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

fun countryName(country: String): String =
    Locale.Builder().setRegion(country).build().getDisplayCountry(Locale.forLanguageTag(Lang.current().code)).ifBlank { country }
