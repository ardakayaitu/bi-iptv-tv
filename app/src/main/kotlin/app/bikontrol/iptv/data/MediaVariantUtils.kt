package app.bikontrol.iptv.data

data class MediaVariantMeta(
    val canonicalKey: String,
    val cleanTitle: String,
    val langTag: String,
    val qualityTag: String,
)

object MediaVariantUtils {

    private val WS_RE = Regex("\\s+")
    private val NON_ALNUM_UPPER_RE = Regex("[^A-Z0-9]+")
    private val NON_ALNUM_LOWER_RE = Regex("[^a-z0-9]+")

    fun normalizeTurkish(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                'ç', 'Ç' -> sb.append('c')
                'ğ', 'Ğ' -> sb.append('g')
                'ı', 'İ' -> sb.append('i')
                'ö', 'Ö' -> sb.append('o')
                'ş', 'Ş' -> sb.append('s')
                'ü', 'Ü' -> sb.append('u')
                else -> sb.append(ch)
            }
        }
        return sb.toString().lowercase().trim().replace(WS_RE, " ")
    }

    fun sanitizeTmdbId(raw: String?): String {
        val t = raw?.trim().orEmpty()
        return if (t.isNotEmpty() && t != "0" && t.all { it.isDigit() }) t else ""
    }

    private fun hasWord(haystackUpper: String, needle: String): Boolean {
        return haystackUpper.split(NON_ALNUM_UPPER_RE).any { it == needle }
    }

    private val leadingBracketMap = mapOf(
        "TR" to "TR", "TUR" to "TR", "TR-TR" to "TR",
        "EN" to "EN", "ENG" to "EN", "UK" to "EN", "US" to "EN", "ORJ" to "EN", "ORIJINAL" to "EN",
        "DE" to "DE", "GER" to "DE",
        "FR" to "FR", "FRE" to "FR",
        "NL" to "NL", "DUT" to "NL",
        "IT" to "IT", "ITA" to "IT",
        "ES" to "ES", "SPA" to "ES",
        "RU" to "RU", "RUS" to "RU",
        "AR" to "AR", "ARA" to "AR",
        "PL" to "PL", "POL" to "PL",
        "PT" to "PT", "POR" to "PT",
        "MULTI" to "MULTI", "DUAL" to "DUAL",
    )

    private val leadingSepMap = leadingBracketMap + mapOf(
        "TR-DUBLAJ" to "TR",
        "TR-ALT" to "TR Alt",
        "TR ALTYAZI" to "TR Alt",
        "EN-US" to "EN",
        "EN-GB" to "EN",
    )

    private fun detectLeadingLangPrefix(s: String): Pair<String, String>? {
        val trimmed = s.trimStart()
        val pairs = listOf('|' to '|', '[' to ']', '(' to ')')
        for ((open, close) in pairs) {
            if (trimmed.startsWith(open)) {
                val end = trimmed.indexOf(close, startIndex = 1)
                if (end > 1) {
                    val inner = trimmed.substring(1, end).trim().uppercase()
                    val code = leadingBracketMap[inner]
                    if (code != null) {
                        return code to trimmed.substring(end + 1).trimStart()
                    }
                }
            }
        }
        val seps = listOf(":", " - ", " – ", "|", "•")
        for (sep in seps) {
            val idx = trimmed.indexOf(sep)
            if (idx in 1..12) {
                val prefix = trimmed.substring(0, idx).trim().uppercase()
                val code = leadingSepMap[prefix]
                if (code != null) {
                    return code to trimmed.substring(idx + sep.length).trimStart()
                }
            }
        }
        return null
    }

    private fun detectLangTag(name: String, groupName: String): String {
        val nUp = normalizeTurkish(name).uppercase()
        val gUp = normalizeTurkish(groupName).uppercase()

        for (src in listOf(nUp, gUp)) {
            if (src.contains("TR DUBLAJ") || src.contains("TURKCE DUBLAJ") || src.contains("DUBLAJLI") ||
                hasWord(src, "DUBLAJ") || hasWord(src, "DUB")
            ) {
                return "TR Dublaj"
            }
            if (src.contains("TR ALTYAZI") || src.contains("TURKCE ALTYAZI") ||
                hasWord(src, "ALTYAZILI") || hasWord(src, "ALTYAZI")
            ) {
                return "TR Alt"
            }
        }

        detectLeadingLangPrefix(name)?.let { return it.first }

        val nameTokens = listOf(
            "MULTI" to "MULTI", "DUAL" to "DUAL",
            "TR" to "TR", "TUR" to "TR",
            "ENG" to "EN", "EN" to "EN", "UK" to "EN", "US" to "EN",
            "GER" to "DE", "DE" to "DE",
            "FRE" to "FR", "FR" to "FR",
            "NL" to "NL", "IT" to "IT", "ES" to "ES", "RU" to "RU", "AR" to "AR", "PL" to "PL", "PT" to "PT",
        )
        for ((needle, label) in nameTokens) {
            if (hasWord(nUp, needle)) return label
        }

        detectLeadingLangPrefix(groupName)?.let { return it.first }

        val groupTokens = listOf(
            "TURKCE" to "TR", "TURKISH" to "TR", "YERLI" to "TR", "TR" to "TR",
            "ENGLISH" to "EN", "YABANCI" to "EN", "ENG" to "EN", "EN" to "EN",
            "GERMAN" to "DE", "ALMAN" to "DE", "DE" to "DE",
            "FRENCH" to "FR", "FRANSIZ" to "FR", "FR" to "FR",
            "DUTCH" to "NL", "NL" to "NL",
            "ITALIAN" to "IT", "SPANISH" to "ES", "RUSSIAN" to "RU", "ARABIC" to "AR",
        )
        for ((needle, label) in groupTokens) {
            if (hasWord(gUp, needle)) return label
        }
        return ""
    }

    private fun detectQualityTag(name: String, groupName: String): String {
        val nUp = normalizeTurkish(name).uppercase()
        val gUp = normalizeTurkish(groupName).uppercase()
        for (src in listOf(nUp, gUp)) {
            if (hasWord(src, "4K") || hasWord(src, "2160P") || hasWord(src, "UHD")) return "4K"
            if (hasWord(src, "1080P") || hasWord(src, "FHD")) return "FHD"
            if (hasWord(src, "720P") || hasWord(src, "HD")) return "HD"
            if (hasWord(src, "HEVC") || hasWord(src, "H265") || hasWord(src, "X265")) return "HEVC"
        }
        return ""
    }

    private val noiseParenSet = setOf(
        "TR", "TUR", "EN", "ENG", "UK", "US", "DE", "GER", "FR", "FRE",
        "NL", "IT", "ES", "RU", "AR", "PL", "PT",
        "4K", "UHD", "FHD", "HD", "SD", "1080P", "720P", "2160P",
        "HEVC", "H265", "H264", "X265", "X264", "HDR",
        "MULTI", "DUAL", "DUBLAJ", "TR DUBLAJ", "TURKCE DUBLAJ",
        "ALTYAZI", "ALTYAZILI", "TR ALTYAZI", "TURKCE ALTYAZI", "ORIJINAL",
    )

    private val noiseTokenSet = setOf(
        "4K", "UHD", "FHD", "HD", "SD", "1080P", "720P", "2160P",
        "HEVC", "H265", "H264", "X265", "X264", "HDR", "HDR10",
        "MULTI", "DUAL", "DUBLAJ", "ALTYAZILI", "ALTYAZI", "DUB",
        "WEBDL", "WEBRIP", "BLURAY", "BDRIP", "REMUX",
    )

    private fun stripNoiseBrackets(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '[') {
                val end = input.indexOf(']', i + 1)
                if (end > i) {
                    sb.append(' ')
                    i = end + 1
                    continue
                }
            }
            if (ch == '(') {
                val end = input.indexOf(')', i + 1)
                if (end > i) {
                    val inner = input.substring(i + 1, end).trim()
                    val isYear = inner.length == 4 && inner.all { it.isDigit() }
                    val up = normalizeTurkish(inner).uppercase()
                    if (isYear || !noiseParenSet.contains(up)) {
                        sb.append('(').append(inner).append(')')
                    } else {
                        sb.append(' ')
                    }
                    i = end + 1
                    continue
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    fun extract(name: String, groupName: String, tmdbId: String?): MediaVariantMeta {
        val langTag = detectLangTag(name, groupName)
        val qualityTag = detectQualityTag(name, groupName)

        var working = name.trim()
        repeat(2) {
            val res = detectLeadingLangPrefix(working)
            if (res != null) working = res.second
        }

        var cleaned = stripNoiseBrackets(working)
        val phrases = listOf(
            "TR DUBLAJ", "TÜRKÇE DUBLAJ", "TURKCE DUBLAJ",
            "TR ALTYAZILI", "TR ALTYAZI", "TÜRKÇE ALTYAZILI", "TÜRKÇE ALTYAZI",
            "TURKCE ALTYAZILI", "TURKCE ALTYAZI",
            "WEB-DL", "WEBRIP", "BLURAY", "BRRIP",
        )
        for (phrase in phrases) {
            val idx = cleaned.uppercase().indexOf(phrase)
            if (idx >= 0) {
                cleaned = cleaned.removeRange(idx, idx + phrase.length).let {
                    it.substring(0, idx) + " " + it.substring(idx)
                }
            }
        }

        val kept = cleaned.split(WS_RE).filter { tok ->
            val bare = tok.trim('-', ':', '|', '•', '/', ',', '.').uppercase()
            bare.isNotEmpty() && !noiseTokenSet.contains(bare)
        }
        val cleanTitle = kept.joinToString(" ").trim('-', ':', '|', '•', ' ').ifEmpty { name.trim() }

        val cleanTmdb = sanitizeTmdbId(tmdbId)
        val canonicalKey = if (cleanTmdb.isNotEmpty()) {
            "tmdb:$cleanTmdb"
        } else {
            val norm = normalizeTurkish(cleanTitle)
                .replace(NON_ALNUM_LOWER_RE, " ")
                .trim()
            "title:$norm"
        }

        return MediaVariantMeta(
            canonicalKey = canonicalKey,
            cleanTitle = cleanTitle,
            langTag = langTag,
            qualityTag = qualityTag,
        )
    }

    fun langSortRank(lang: String): Int = when (lang) {
        "EN" -> 0
        "TR Alt" -> 1
        "MULTI", "DUAL" -> 2
        "TR" -> 3
        "TR Dublaj" -> 4
        "" -> 5
        else -> 6
    }

    fun qualitySortRank(q: String): Int = when (q) {
        "4K" -> 0
        "FHD" -> 1
        "HD" -> 2
        "HEVC" -> 3
        else -> 4
    }
}
