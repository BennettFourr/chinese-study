package io.github.chinesestudy

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.File
import java.util.zip.Inflater

/** A dictionary headword: all CC-CEDICT entries sharing one simplified form and one pinyin reading. */
data class Word(
    val simp: String,
    val trad: String,
    val pinyin: String,
    val defs: List<String>,
    val hsk2: Int,
    val hsk3: Int,
) {
    val key: String get() = wordKey(simp, pinyin)
    fun hanzi(traditional: Boolean) = if (traditional) trad else simp
    fun gloss(): String = defs.joinToString("; ") { Pinyin.markRefs(it) }
}

/** Stable identifier for a word across dictionary updates: simplified form + CC-CEDICT pinyin. */
fun wordKey(simp: String, pinyin: String) = "$simp\t$pinyin"
fun keySimp(key: String) = key.substringBefore('\t')

data class Example(val cmn: String, val simp: String, val eng: String)
data class HskWord(val sys: Int, val level: Int, val key: String)
class StrokeData(val strokes: List<String>, val medians: List<List<Pair<Float, Float>>>)

/** Read-only access to the bundled dictionary database (see tools/build_assets.py). */
object Dict {
    private lateinit var db: SQLiteDatabase
    val ready get() = ::db.isInitialized

    /** HSK word lists, keyed by (system, level). Small enough to keep in memory. */
    lateinit var hsk: Map<Pair<Int, Int>, List<String>>
        private set
    lateinit var meta: Map<String, String>
        private set
    /** Bundled recordings: "s:zhong1" syllables and "w:中国" words. */
    var audio: Set<String> = emptySet()
        private set
    var hskKeys: Set<String> = emptySet()
        private set

    /** Copies the database out of the APK when it is missing or the app was updated. Slow: call off the main thread. */
    fun open(context: Context) {
        if (ready) return
        val file = context.getDatabasePath("chinese.db")
        val stamp = File(file.parentFile, "chinese.db.version")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (!file.exists() || !stamp.exists() || stamp.readText() != version) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "chinese.db.tmp")
            context.assets.open("chinese.db").use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
            File(file.path + "-journal").delete()
            tmp.renameTo(file)
            stamp.writeText(version)
        }
        val d = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        meta = buildMap { d.rawQuery("SELECT k, v FROM meta", null).use { c -> while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }
        Pinyin.syllables = meta["syllables"].orEmpty().split(' ').toSet()
        val lists = mutableMapOf<Pair<Int, Int>, MutableList<String>>()
        d.rawQuery("SELECT sys, level, simp, pinyin FROM hsk ORDER BY sys, level, ord", null).use { c ->
            while (c.moveToNext()) lists.getOrPut(c.getInt(0) to c.getInt(1)) { mutableListOf() }.add(wordKey(c.getString(2), c.getString(3)))
        }
        hsk = lists
        hskKeys = lists.values.flatten().toSet()
        audio = buildSet { d.rawQuery("SELECT name FROM audio", null).use { c -> while (c.moveToNext()) add(c.getString(0)) } }
        db = d
    }

    fun levels(sys: Int): List<Int> = hsk.keys.filter { it.first == sys }.map { it.second }.sorted()
    fun levelName(sys: Int, level: Int) = if (sys == 3 && level == 7) "HSK 7–9" else "HSK $level"

    private val cache = object : LinkedHashMap<String, Word?>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Word?>?) = size > 2000
    }

    private const val COLS = "simp, trad, pinyin, defs, hsk2, hsk3, rank"

    private class Row(val simp: String, val trad: String, val pinyin: String, val defs: String, val hsk2: Int, val hsk3: Int)

    private fun rows(sql: String, args: Array<String>): List<Row> =
        db.rawQuery(sql, args).use { c ->
            buildList { while (c.moveToNext()) add(Row(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4), c.getInt(5))) }
        }

    /** Groups entry rows into words by (simp, pinyin), keeping first-seen order. */
    private fun group(rows: List<Row>): List<Word> {
        val map = LinkedHashMap<String, MutableList<Row>>()
        for (r in rows) map.getOrPut(wordKey(r.simp, r.pinyin)) { mutableListOf() }.add(r)
        return map.values.map { rs ->
            val trads = rs.map { it.trad }.distinct()
            Word(
                simp = rs[0].simp,
                trad = trads.joinToString(" / "),
                pinyin = rs[0].pinyin,
                defs = rs.flatMap { it.defs.split('\n') }.distinct(),
                hsk2 = rs.map { it.hsk2 }.filter { it > 0 }.minOrNull() ?: 0,
                hsk3 = rs.map { it.hsk3 }.filter { it > 0 }.minOrNull() ?: 0,
            )
        }
    }

    fun word(key: String): Word? = synchronized(cache) {
        if (cache.containsKey(key)) return cache[key]
        val w = group(rows("SELECT $COLS FROM entries WHERE simp = ? AND pinyin = ? ORDER BY id", arrayOf(keySimp(key), key.substringAfter('\t')))).firstOrNull()
        cache[key] = w
        w
    }

    /** All readings of a headword (simplified or traditional). */
    fun readings(hanzi: String): List<Word> =
        group(rows("SELECT $COLS FROM entries WHERE simp = ?1 OR trad = ?1 ORDER BY rank, id", arrayOf(hanzi)))

    fun search(input: String): List<Word> {
        val q = input.trim()
        if (q.isEmpty()) return emptyList()
        return if (q.any { isHanzi(it) }) searchHanzi(q.filter { !it.isWhitespace() }) else searchLatin(q)
    }

    fun isHanzi(c: Char) = Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN

    private fun searchHanzi(q: String): List<Word> {
        val esc = q.replace("[", "[[]").replace("*", "[*]").replace("?", "[?]")
        val r = rows(
            """SELECT $COLS FROM (
                 SELECT *, 0 AS g FROM entries WHERE simp = ?1 OR trad = ?1
                 UNION ALL SELECT *, 1 FROM (SELECT * FROM entries WHERE simp GLOB ?2 OR trad GLOB ?2 ORDER BY rank LIMIT 150)
                 UNION ALL SELECT *, 2 FROM (SELECT * FROM entries WHERE (instr(simp, ?1) > 1 OR instr(trad, ?1) > 1) ORDER BY rank LIMIT 60)
               ) ORDER BY g, length(simp), rank""",
            arrayOf(q, "$esc?*"),
        )
        return group(r)
    }

    private fun searchLatin(q: String): List<Word> {
        val pinyin = Pinyin.parseQuery(q)?.let { pq ->
            val r = if (pq.hasTones) {
                rows("SELECT $COLS FROM entries WHERE pytone GLOB ?1 ORDER BY (pykey = ?2) DESC, rank LIMIT 150", arrayOf(pq.glob, pq.letters))
            } else {
                rows("SELECT $COLS FROM entries WHERE pykey GLOB ?1 ORDER BY (pykey = ?2) DESC, rank LIMIT 150", arrayOf(pq.letters + "*", pq.letters))
            }
            group(r)
        }.orEmpty()
        val english = searchEnglish(q)
        // Words whose meaning is exactly the query go first, then pinyin matches, then other English matches.
        val (exact, rest) = english.partition { englishScore(it, q) == 0 }
        return (exact + pinyin + rest).distinctBy { it.key }
    }

    private fun normGloss(s: String) = s.lowercase().replace(Regex("\\([^)]*\\)"), "").replace(Regex("\\[[^]]*]"), "")
        .trim().removePrefix("to ").removePrefix("a ").removePrefix("an ").removePrefix("the ").trim()

    private fun englishScore(w: Word, q: String): Int {
        val nq = normGloss(q)
        val glosses = w.defs.flatMap { it.split(';') }.map { normGloss(it) }
        return when {
            glosses.any { it == nq } -> 0
            glosses.any { it.startsWith("$nq ") || it.startsWith("$nq,") } -> 1
            else -> 2
        }
    }

    private fun searchEnglish(q: String): List<Word> {
        val terms = q.lowercase().split(Regex("[^a-z0-9']+")).filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()
        val match = terms.joinToString(" ") { it.replace("'", "") + if (it == terms.last() && it.length >= 3) "*" else "" }
        val r = try {
            rows(
                "SELECT $COLS FROM entries WHERE id IN (SELECT docid FROM defs_fts WHERE defs_fts MATCH ?1) ORDER BY rank LIMIT 400",
                arrayOf(match),
            )
        } catch (e: Exception) {
            emptyList()
        }
        return group(r).sortedWith(compareBy({ englishScore(it, q) }, { if (it.hsk2 > 0 || it.hsk3 > 0) 0 else 1 }))
    }

    /**
     * Splits Chinese text into dictionary words by longest match, for playing a sentence from recordings.
     * Returns word keys; punctuation and unknown characters are skipped.
     */
    fun segment(text: String): List<String> {
        val chars = text.codePoints().toArray().map { String(Character.toChars(it)) }
        val out = mutableListOf<String>()
        var i = 0
        while (i < chars.size) {
            var found: Word? = null
            var len = minOf(4, chars.size - i)
            while (len >= 1 && found == null) {
                val sub = chars.subList(i, i + len).joinToString("")
                if (sub.all { isHanzi(it) }) {
                    // Prefer the HSK reading, then the most common one.
                    val rs = readings(sub)
                    found = rs.firstOrNull { it.key in hskKeys } ?: rs.firstOrNull()
                }
                if (found == null) len--
            }
            if (found != null) { out.add(found.key); i += len } else i++
        }
        return out
    }

    /** Short example sentences containing the word, from Tatoeba. */
    fun examples(simp: String, limit: Int = 6): List<Example> =
        db.rawQuery("SELECT cmn, simp, eng FROM sentences WHERE instr(simp, ?) > 0 ORDER BY length(simp) LIMIT ?", arrayOf(simp, limit.toString())).use { c ->
            buildList { while (c.moveToNext()) add(Example(c.getString(0), c.getString(1), c.getString(2))) }
        }

    /** Words containing this character, most common first. */
    fun wordsWith(ch: String, limit: Int = 12): List<Word> =
        group(rows("SELECT $COLS FROM entries WHERE instr(simp, ?1) > 0 AND length(simp) > 1 AND (hsk2 > 0 OR hsk3 > 0) ORDER BY rank LIMIT ?2", arrayOf(ch, limit.toString())))

    fun strokes(ch: String): StrokeData? {
        val cp = ch.codePointAt(0)
        val blob = db.rawQuery("SELECT data FROM strokes WHERE cp = ?", arrayOf(cp.toString())).use { c -> if (c.moveToFirst()) c.getBlob(0) else null } ?: return null
        val inf = Inflater()
        inf.setInput(blob)
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
        }
        inf.end()
        val j = JSONObject(out.toString(Charsets.UTF_8.name()))
        val s = j.getJSONArray("s")
        val m = j.getJSONArray("m")
        return StrokeData(
            strokes = List(s.length()) { s.getString(it) },
            medians = List(m.length()) { i ->
                val pts = m.getJSONArray(i)
                List(pts.length()) { k -> pts.getJSONArray(k).let { it.getDouble(0).toFloat() to it.getDouble(1).toFloat() } }
            },
        )
    }

    /** Single characters with one unambiguous reading, for tone practice: (hanzi, numbered pinyin). */
    fun toneSyllables(): List<Pair<String, String>> {
        val hskChars = hsk.values.flatten().map { keySimp(it) }.filter { it.length == 1 }.toSet()
        val out = mutableListOf<Pair<String, String>>()
        db.rawQuery(
            "SELECT simp, min(lower(pinyin)), count(DISTINCT lower(pinyin)) FROM entries WHERE length(simp) = 1 GROUP BY simp", null,
        ).use { c ->
            while (c.moveToNext()) {
                val ch = c.getString(0)
                val py = c.getString(1)
                if (ch in hskChars && c.getInt(2) == 1 && Pinyin.toneOf(py) in 1..4 && ' ' !in py) out.add(ch to py)
            }
        }
        return out
    }

    /** Two-syllable HSK words for tone-pair practice, skipping words affected by tone sandhi. */
    fun tonePairs(): List<Pair<String, String>> = hsk.values.flatten().distinct().mapNotNull { key ->
        val simp = keySimp(key)
        val py = key.substringAfter('\t')
        val syls = Pinyin.syllablesOf(py)
        if (simp.length != 2 || syls.size != 2 || '一' in simp || '不' in simp || py.first().isUpperCase()) return@mapNotNull null
        val t = syls.map { Pinyin.toneOf(it) }
        if (t.any { it !in 1..4 } || (t[0] == 3 && t[1] == 3)) null else simp to py
    }
}
