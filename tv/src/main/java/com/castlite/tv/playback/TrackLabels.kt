package com.castlite.tv.playback

import java.util.Locale

/** Readable names for audio and subtitle tracks (pure logic, unit-tested). */
object TrackLabels {

    /**
     * "English", "Urdu · 5.1", "English · Commentary", or "Track 2" if the file says nothing.
     * [language] is an ISO code from the file ("en", "eng", "und"…).
     */
    fun of(number: Int, language: String?, title: String?, channels: Int = 0, forced: Boolean = false): String {
        val lang = languageName(language)
        val name = title?.trim()?.takeIf { it.isNotEmpty() && !it.equals(lang, ignoreCase = true) }
        val parts = listOfNotNull(
            lang,
            name,
            when {
                channels >= 8 -> "7.1"
                channels == 6 -> "5.1"
                channels == 1 -> "Mono"
                else -> null
            },
            if (forced) "Forced" else null,
        )
        return if (lang == null && name == null) (listOf("Track $number") + parts).joinToString(" · ") else parts.joinToString(" · ")
    }

    fun languageName(code: String?): String? {
        val tag = code?.trim()?.replace('_', '-')?.takeIf { it.isNotEmpty() && !it.equals("und", true) && !it.equals("zxx", true) } ?: return null
        val name = Locale.forLanguageTag(tag).getDisplayLanguage(Locale.ENGLISH)
        return if (name.isNullOrEmpty() || name.equals(tag, ignoreCase = true)) tag.uppercase(Locale.ROOT) else name
    }
}
