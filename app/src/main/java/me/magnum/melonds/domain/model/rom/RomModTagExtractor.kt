package me.magnum.melonds.domain.model.rom

import me.magnum.melonds.domain.model.RomModFilter
import me.magnum.melonds.domain.model.RomModFilterOption
import java.util.Locale

object RomModTagExtractor {
    private val EXTENSION_REGEX = Regex("""(?i)\.(nds|dsi|srl|zip|7z|rar)$""")
    private val BRACKET_GROUP_REGEX = Regex("""\[([^\]]+)]|\(([^)]+)\)""")
    private val UNICODE_DASH_REGEX = Regex("""[\u2010-\u2015\u2212]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    // Case A: starts with standalone MOD, optional separator and payload
    private val MOD_PREFIX_REGEX = Regex("""(?i)^MOD(?:\s*[-:_/]\s*(.+)|\s+(.+))?$""")
    // Case B: ends with standalone MOD after separator
    private val MOD_SUFFIX_REGEX = Regex("""(?i)^(.+?)\s*[-:_/]\s*MOD$""")

    // Strip trailing explicit/dotted version tokens while keeping 60FPS, 16:9, 2x, HD, D-Pad Controls
    private val TRAILING_VERSION_REGEX = Regex("""(?i)(?:\s+(?:v|ver|rev)\.?\s*\d+(?:\.\d+)*|\s+\d+\.\d+(?:\.\d+)*)$""")
    private val M_SPACING_REGEX = Regex("""(?i)\bM\.(\p{L})""")
    private val RUSSIAN_MOD_REGEX = Regex("""(?i)(?:^|[\s.\-_/])(?:RUS|RU|RUSSIAN)(?:$|[\s.\-_/])""")
    private val ASCII_LOWER_OR_UPPER_REGEX = Regex("""[a-zA-Z]""")

    fun extractModTags(vararg sources: String?): List<String> {
        val deduped = LinkedHashMap<String, String>()
        for (rawSource in sources) {
            val cleaned = rawSource?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val withoutExt = EXTENSION_REGEX.replace(cleaned, "")
            for (match in BRACKET_GROUP_REGEX.findAll(withoutExt)) {
                val inner = (match.groupValues[1].ifEmpty { match.groupValues[2] })
                    .let { UNICODE_DASH_REGEX.replace(it, "-") }
                    .let { WHITESPACE_REGEX.replace(it, " ") }
                    .trim()
                if (inner.isEmpty()) continue

                val tag = parseGroupToModTag(inner) ?: continue
                val key = tag.uppercase(Locale.ROOT)
                if (!deduped.containsKey(key)) {
                    deduped[key] = tag
                }
            }
        }
        return deduped.values.toList()
    }

    private fun parseGroupToModTag(inner: String): String? {
        val prefixMatch = MOD_PREFIX_REGEX.matchEntire(inner)
        val rawPart: String? = if (prefixMatch != null) {
            val part = prefixMatch.groupValues[1].ifEmpty { prefixMatch.groupValues[2] }.trim()
            if (part.isEmpty()) {
                return "MOD"
            }
            part
        } else {
            val suffixMatch = MOD_SUFFIX_REGEX.matchEntire(inner) ?: return null
            suffixMatch.groupValues[1].trim()
        }

        if (rawPart.isNullOrBlank()) return "MOD"

        val withoutVersion = TRAILING_VERSION_REGEX.replace(rawPart, "")
            .trim()
            .trim('-', ':', '_', '/', '.')
            .trim()

        if (withoutVersion.isEmpty()) return "MOD"

        val mSpaced = M_SPACING_REGEX.replace(withoutVersion) { m ->
            "M. ${m.groupValues[1]}"
        }
        val normalized = normalizeCasePreservingMixed(mSpaced)
        return if (normalized.isEmpty()) "MOD" else "MOD - $normalized"
    }

    private fun normalizeCasePreservingMixed(value: String): String {
        val hasLetters = ASCII_LOWER_OR_UPPER_REGEX.containsMatchIn(value)
        if (!hasLetters) return value
        val hasLower = value.any { it.isLetter() && it.isLowerCase() }
        val hasUpper = value.any { it.isLetter() && it.isUpperCase() }
        // Mixed-case labels like "D-Pad Controls" or "Widescreen" are preserved;
        // uniform lowercase or uppercase tags like "m. rus" / "undub" are uppercased.
        return if (hasLower && hasUpper) {
            value
        } else {
            value.uppercase(Locale.ROOT)
        }
    }

    fun extractModTags(rom: Rom): List<String> {
        return extractModTags(rom.fileName, rom.config.customName, rom.name)
    }

    fun primaryModTag(rom: Rom): String? {
        val tags = extractModTags(rom)
        if (tags.isEmpty()) return null
        return tags.firstOrNull { isRussianModTag(it) } ?: tags.first()
    }

    fun isRussianModTag(tag: String): Boolean {
        return RUSSIAN_MOD_REGEX.containsMatchIn(tag)
    }

    fun sortModFilterOptions(counts: Map<String, Int>): List<RomModFilterOption> {
        return counts.entries
            .filter { it.key.isNotBlank() && it.value > 0 }
            .map { RomModFilterOption(tag = it.key, count = it.value) }
            .sortedWith(
                Comparator { a, b ->
                    val pa = modPriority(a.tag)
                    val pb = modPriority(b.tag)
                    if (pa != pb) return@Comparator pa.compareTo(pb)
                    val countCmp = b.count.compareTo(a.count)
                    if (countCmp != 0) return@Comparator countCmp
                    a.tag.lowercase(Locale.ROOT).compareTo(b.tag.lowercase(Locale.ROOT))
                },
            )
    }

    private fun modPriority(tag: String): Int {
        val upper = tag.uppercase(Locale.ROOT)
        return when {
            upper == "MOD - M. RUS" -> 0
            upper == "MOD - RUS" -> 1
            isRussianModTag(tag) -> 2
            else -> 3
        }
    }

    fun matchesModFilter(tags: List<String>, modFilter: RomModFilter): Boolean {
        return when (modFilter) {
            RomModFilter.NONE -> true
            RomModFilter.ANY_MOD -> tags.isNotEmpty()
            is RomModFilter.SPECIFIC -> tags.any { it.equals(modFilter.tag, ignoreCase = true) }
        }
    }
}
