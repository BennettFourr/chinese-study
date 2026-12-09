package io.github.chinesestudy

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.isSystemInDarkTheme

/** Pinyin helpers: tone numbers to marks, tone colours and parsing search queries. */
object Pinyin {
    private val marks = mapOf(
        'a' to "āáǎà", 'e' to "ēéěè", 'i' to "īíǐì", 'o' to "ōóǒò", 'u' to "ūúǔù", 'ü' to "ǖǘǚǜ",
    )
    private val unmark: Map<Char, Pair<Char, Int>> = buildMap {
        marks.forEach { (base, s) -> s.forEachIndexed { i, c -> put(c, base to i + 1) } }
    }

    /** Valid toneless syllables (ü written as v), loaded from the dictionary database. */
    var syllables: Set<String> = emptySet()

    /** "zhong1" -> "zhōng", "lv4" -> "lǜ", "ma5" -> "ma". Keeps case. */
    fun mark(syl: String): String {
        if (syl.isEmpty()) return syl
        val tone = syl.last().digitToIntOrNull()
        var s = (if (tone != null) syl.dropLast(1) else syl).replace("u:", "ü").replace("v", "ü").replace("U:", "Ü").replace("V", "Ü")
        if (tone == null || tone !in 1..4) return s
        val lower = s.lowercase()
        val idx = when {
            'a' in lower -> lower.indexOf('a')
            'e' in lower -> lower.indexOf('e')
            "ou" in lower -> lower.indexOf('o')
            else -> lower.indexOfLast { it in "aeiouü" }
        }
        if (idx < 0) return s
        val base = lower[idx]
        var m = marks[base]?.get(tone - 1) ?: return s
        if (s[idx].isUpperCase()) m = m.uppercaseChar()
        s = s.substring(0, idx) + m + s.substring(idx + 1)
        return s
    }

    /** "Zhong1 guo2" -> "Zhōngguó" (syllables joined like printed pinyin). */
    fun marked(numbered: String, spaced: Boolean = false): String =
        syllablesOf(numbered).joinToString(if (spaced) " " else "") { mark(it) }

    fun syllablesOf(numbered: String): List<String> = numbered.split(' ').filter { it.isNotEmpty() }

    fun toneOf(syl: String): Int = syl.lastOrNull()?.digitToIntOrNull()?.takeIf { it in 1..5 } ?: 5

    /** Replaces "[zhong1 guo2]" references inside CC-CEDICT definitions with marked pinyin. */
    fun markRefs(text: String): String =
        Regex("\\[([A-Za-z:1-5 ,·]+)]").replace(text) { "[" + marked(it.groupValues[1], spaced = true) + "]" }

    // ---------- Search query parsing ----------

    data class Query(val letters: String, val glob: String, val hasTones: Boolean)

    /**
     * Parses pinyin with tone numbers ("ni3hao3", "ni3 hao"), tone marks ("nǐhǎo") or none ("nihao").
     * Returns null if the text is not plausible pinyin. The last syllable may be incomplete, for search-as-you-type.
     */
    fun parseQuery(input: String): Query? {
        val text = input.trim().lowercase().replace("u:", "v").replace('ü', 'v')
        if (text.isEmpty() || syllables.isEmpty()) return null
        // Split into chunks at spaces, apostrophes and tone digits; each chunk is segmented on its own.
        data class Chunk(val letters: StringBuilder = StringBuilder(), val toneAt: MutableMap<Int, Int> = mutableMapOf(), var endTone: Int? = null)
        val chunks = mutableListOf(Chunk())
        for (c in text) {
            val cur = chunks.last()
            when {
                c in 'a'..'z' -> cur.letters.append(c)
                unmark.containsKey(c) -> {
                    val (base, tone) = unmark.getValue(c)
                    cur.toneAt[cur.letters.length] = tone
                    cur.letters.append(if (base == 'ü') 'v' else base)
                }
                c in '1'..'5' -> { if (cur.letters.isEmpty()) return null; cur.endTone = c - '0'; chunks.add(Chunk()) }
                c == ' ' || c == '\'' || c == '-' -> if (cur.letters.isNotEmpty()) chunks.add(Chunk())
                else -> return null
            }
        }
        if (chunks.last().letters.isEmpty()) chunks.removeAt(chunks.lastIndex)
        if (chunks.isEmpty()) return null

        val glob = StringBuilder()
        val letters = StringBuilder()
        var hasTones = false
        chunks.forEachIndexed { ci, ch ->
            val isLast = ci == chunks.lastIndex
            val segs = segment(ch.letters.toString(), allowPartialEnd = isLast && ch.endTone == null) ?: return null
            var pos = 0
            segs.forEachIndexed { si, syl ->
                val range = pos until pos + syl.length
                var tone = ch.toneAt.entries.firstOrNull { it.key in range }?.value
                if (si == segs.lastIndex && ch.endTone != null) tone = ch.endTone
                if (tone != null) hasTones = true
                letters.append(syl)
                glob.append(syl)
                val lastOfQuery = isLast && si == segs.lastIndex
                when {
                    tone != null -> glob.append(tone)
                    lastOfQuery -> {}
                    else -> glob.append("[1-5]")
                }
                pos += syl.length
            }
        }
        glob.append('*')
        return Query(letters.toString(), glob.toString(), hasTones)
    }

    /** Splits letters into valid syllables, preferring fewer, longer syllables. */
    private fun segment(s: String, allowPartialEnd: Boolean): List<String>? {
        val n = s.length
        val best = arrayOfNulls<List<String>>(n + 1)
        best[0] = emptyList()
        for (i in 0 until n) {
            val prev = best[i] ?: continue
            for (j in i + 1..minOf(n, i + 6)) {
                val part = s.substring(i, j)
                val ok = part in syllables || (allowPartialEnd && j == n && syllables.any { it.startsWith(part) })
                if (ok) {
                    val cand = prev + part
                    if (best[j] == null || cand.size < best[j]!!.size) best[j] = cand
                }
            }
        }
        return best[n]
    }
}

// ---------- Tone colours ----------

private val toneLight = listOf(Color(0xFFD32F2F), Color(0xFF2E7D32), Color(0xFF1565C0), Color(0xFF7B1FA2), Color(0xFF616161))
private val toneDark = listOf(Color(0xFFFF8A80), Color(0xFF81C784), Color(0xFF64B5F6), Color(0xFFCE93D8), Color(0xFFB0B0B0))

@Composable
fun toneColors(): List<Color> = if (isSystemInDarkTheme()) toneDark else toneLight

/** Marked pinyin with each syllable in its tone colour. */
@Composable
fun tonedPinyin(numbered: String): AnnotatedString {
    val colors = toneColors()
    val syls = Pinyin.syllablesOf(numbered)
    return buildAnnotatedString {
        syls.forEachIndexed { i, s ->
            if (i > 0) append(' ')
            withStyle(SpanStyle(color = colors[Pinyin.toneOf(s) - 1])) { append(Pinyin.mark(s)) }
        }
    }
}

/** Hanzi coloured by tone when each character lines up with one syllable. */
@Composable
fun tonedHanzi(hanzi: String, numbered: String, enabled: Boolean = true): AnnotatedString {
    val syls = Pinyin.syllablesOf(numbered)
    val chars = hanzi.codePoints().toArray().map { String(Character.toChars(it)) }
    if (!enabled || syls.size != chars.size) return AnnotatedString(hanzi)
    val colors = toneColors()
    return buildAnnotatedString {
        chars.forEachIndexed { i, c -> withStyle(SpanStyle(color = colors[Pinyin.toneOf(syls[i]) - 1])) { append(c) } }
    }
}
