package com.castlite.protocol

/** Turns file names into titles people would write (pure logic, unit-tested). */
object Titles {
    private val EXTENSION = Regex("\\.(mp4|m4v|mkv|webm|mov|avi|ts|m2ts|mts|3gp|flv|wmv|mpg|mpeg|mp3|m4a|flac|ogg|opus|wav|aac|jpe?g|png|heic|heif|webp|gif)$", RegexOption.IGNORE_CASE)
    private val CAMERA = Regex("^(?:PXL|IMG|VID|MVIMG|DSC|VIDEO|IMAGE|Screenrecorder|Screenshot|Screen_Recording)?[-_ ]?(20\\d{2})-?([01]\\d)-?([0-3]\\d)[-_ T]([0-2]\\d)[-:.]?([0-5]\\d)[-:.]?[0-5]\\d.*$", RegexOption.IGNORE_CASE)
    private val WHATSAPP = Regex("^(VID|IMG|AUD|PTT)-(20\\d{2})([01]\\d)([0-3]\\d)-WA\\d+.*$", RegexOption.IGNORE_CASE)
    /** Where the technical part of a downloaded film's name starts. */
    private val TECHNICAL = Regex("^(\\d{3,4}[pi]|4k|uhd|hdr\\d*|sdr|blu-?ray|b[dr]rip|web|web-?(dl|rip)|hdtv|dvd(rip)?|x26[45]|h26[45]|hevc|avc|xvid|remux|proper|repack|extended|multi|dubbed|10bit)$", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("^(19[3-9]\\d|20[0-4]\\d)$")
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun pretty(fileName: String): String {
        val name = fileName.trim().replace(EXTENSION, "")
        WHATSAPP.find(name)?.let { m ->
            val (kind, y, mo, d) = m.destructured
            val what = when (kind.uppercase()) { "VID" -> "video"; "IMG" -> "photo"; else -> "audio" }
            date(y, mo, d)?.let { return "WhatsApp $what, $it" }
        }
        CAMERA.find(name)?.let { m ->
            val (y, mo, d, h, min) = m.destructured
            date(y, mo, d)?.let { return "$it, $h:$min" }
        }
        // "The.Long.Road.2024.1080p.WEB" or "my_holiday_film": separators stand for spaces.
        if (' ' in name || name.count { it == '.' || it == '_' } < 1) return name.ifEmpty { fileName }
        val words = name.split('.', '_').filter { it.isNotEmpty() }
        val technical = words.indexOfFirst { TECHNICAL.matches(it.substringBefore('-')) }
        val kept = if (technical > 0) words.take(technical) else words
        val year = kept.indexOfLast { YEAR.matches(it) }
        val titled = if (year > 0 && year == kept.lastIndex) kept.dropLast(1) + "(${kept[year]})" else kept
        return titled.joinToString(" ").ifEmpty { fileName }
    }

    private fun date(year: String, month: String, day: String): String? {
        val m = MONTHS.getOrNull(month.toInt() - 1) ?: return null
        return if (day.toInt() in 1..31) "${day.toInt()} $m $year" else null
    }
}
