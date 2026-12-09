package io.github.chinesestudy

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

const val RECOGNITION = 0 // hanzi -> pinyin and meaning
const val RECALL = 1      // English -> hanzi

/** One flashcard's spaced-repetition state. reps == 0 means not yet studied. */
data class Card(
    val key: String,
    val kind: Int,
    val due: Long = 0,
    val stability: Double = 0.0,
    val difficulty: Double = 0.0,
    val reps: Int = 0,
    val lapses: Int = 0,
    val last: Long = 0,
) {
    val id get() = cardId(key, kind)
    val isNew get() = reps == 0
    val known get() = stability >= 21.0
}

fun cardId(key: String, kind: Int) = "$kind|$key"

data class WordList(val id: String, val name: String, val words: List<String>, val created: Long)

data class DayStat(val reviews: Int = 0, val newCards: Int = 0)

data class Settings(
    val traditional: Boolean = false,
    val hskSystem: Int = 2,
    val newPerDay: Int = 10,
    val serifHanzi: Boolean = false,
    val toneColoredHanzi: Boolean = true,
    val speechRate: Float = 0.85f,
)

data class AppData(
    val cards: Map<String, Card> = emptyMap(),
    val lists: List<WordList> = emptyList(),
    val starred: List<String> = emptyList(),
    val days: Map<String, DayStat> = emptyMap(),
    val settings: Settings = Settings(),
)

fun newId(): String = UUID.randomUUID().toString().take(8)
fun today(): String = LocalDate.now().toString()

/** Consecutive days with at least one review, ending today (or yesterday if nothing yet today). */
fun streak(days: Map<String, DayStat>): Int {
    var d = LocalDate.now()
    if ((days[d.toString()]?.reviews ?: 0) == 0) d = d.minusDays(1)
    var n = 0
    while ((days[d.toString()]?.reviews ?: 0) > 0) { n++; d = d.minusDays(1) }
    return n
}

// ---------- FSRS-4.5 scheduler (default parameters, 90% target retention) ----------

object Fsrs {
    private val w = doubleArrayOf(0.4872, 1.4003, 3.7145, 13.8206, 5.1618, 1.2298, 0.8975, 0.031, 1.6474, 0.1367, 1.0461, 2.1072, 0.0793, 0.3246, 1.587, 0.2272, 2.8755)
    private const val DECAY = -0.5
    private const val FACTOR = 19.0 / 81.0
    private const val RETENTION = 0.9
    const val DAY = 86_400_000L
    const val AGAIN_DELAY = 60_000L

    private fun retrievability(elapsedDays: Double, s: Double) = (1 + FACTOR * elapsedDays / s).pow(DECAY)
    private fun initD(g: Int) = (w[4] - (g - 3) * w[5]).coerceIn(1.0, 10.0)
    private fun interval(s: Double) = (s / FACTOR * (RETENTION.pow(1 / DECAY) - 1)).roundToInt().coerceIn(1, 36500)

    /** Returns the card after answering with grade 1 (again) .. 4 (easy). */
    fun review(c: Card, g: Int, now: Long): Card {
        val s: Double
        val d: Double
        if (c.isNew) {
            s = w[g - 1]
            d = initD(g)
        } else {
            val t = max(0.0, (now - c.last).toDouble() / DAY)
            val r = retrievability(t, c.stability)
            val dNext = c.difficulty - w[6] * (g - 3)
            d = (w[7] * initD(3) + (1 - w[7]) * dNext).coerceIn(1.0, 10.0)
            s = if (g == 1) {
                min(c.stability, w[11] * c.difficulty.pow(-w[12]) * ((c.stability + 1).pow(w[13]) - 1) * exp(w[14] * (1 - r)))
            } else {
                val hard = if (g == 2) w[15] else 1.0
                val easy = if (g == 4) w[16] else 1.0
                c.stability * (exp(w[8]) * (11 - c.difficulty) * c.stability.pow(-w[9]) * (exp(w[10] * (1 - r)) - 1) * hard * easy + 1)
            }
        }
        val due = if (g == 1) now + AGAIN_DELAY else now + intervalDays(s, g, c) * DAY
        return c.copy(
            due = due, stability = max(0.1, s), difficulty = d, reps = c.reps + 1,
            lapses = c.lapses + if (g == 1 && !c.isNew) 1 else 0, last = now,
        )
    }

    private fun intervalDays(s: Double, g: Int, c: Card): Int {
        val i = interval(s)
        // Keep Good and Easy from ever scheduling sooner than the previous interval on a successful review.
        return if (!c.isNew && g >= 3) max(i, ((c.due - c.last) / DAY).toInt().coerceAtLeast(1)) else i
    }

    /** Human label of when the card would come back after each grade. */
    fun preview(c: Card, now: Long): List<String> = (1..4).map { g ->
        val n = review(c, g, now)
        fmtInterval(n.due - now)
    }

    fun fmtInterval(ms: Long): String {
        val days = ms / DAY.toDouble()
        return when {
            ms < 3_600_000 -> "${max(1, (ms / 60_000).toInt())} min"
            days < 1 -> "${(ms / 3_600_000)} h"
            days < 30 -> "${days.roundToInt()} d"
            days < 365 -> "${(days / 30).roundToInt()} mo"
            else -> "%.1f y".format(days / 365)
        }
    }
}

// ---------- JSON ----------

fun AppData.toJson(): JSONObject = JSONObject().apply {
    put("format", "chinese-study-backup")
    put("version", 1)
    put("cards", JSONArray().apply {
        cards.values.forEach { c ->
            put(JSONObject().apply {
                put("key", c.key); put("kind", c.kind); put("due", c.due); put("s", c.stability); put("d", c.difficulty)
                put("reps", c.reps); put("lapses", c.lapses); put("last", c.last)
            })
        }
    })
    put("lists", JSONArray().apply {
        lists.forEach { l -> put(JSONObject().apply { put("id", l.id); put("name", l.name); put("created", l.created); put("words", JSONArray(l.words)) }) }
    })
    put("starred", JSONArray(starred))
    put("days", JSONObject().apply { days.forEach { (k, v) -> put(k, JSONObject().apply { put("reviews", v.reviews); put("new", v.newCards) }) } })
    put("settings", JSONObject().apply {
        put("traditional", settings.traditional); put("hskSystem", settings.hskSystem); put("newPerDay", settings.newPerDay)
        put("serifHanzi", settings.serifHanzi); put("toneColoredHanzi", settings.toneColoredHanzi); put("speechRate", settings.speechRate.toDouble())
    })
}

private fun JSONArray.strings() = List(length()) { getString(it) }

fun parseAppData(j: JSONObject): AppData {
    require(j.optString("format") == "chinese-study-backup") { "Not a Chinese Study backup file" }
    val cards = j.optJSONArray("cards") ?: JSONArray()
    val lists = j.optJSONArray("lists") ?: JSONArray()
    val days = j.optJSONObject("days") ?: JSONObject()
    val s = j.optJSONObject("settings") ?: JSONObject()
    val d = Settings()
    return AppData(
        cards = List(cards.length()) { i ->
            val c = cards.getJSONObject(i)
            Card(c.getString("key"), c.getInt("kind"), c.optLong("due"), c.optDouble("s", 0.0), c.optDouble("d", 0.0), c.optInt("reps"), c.optInt("lapses"), c.optLong("last"))
        }.associateBy { it.id },
        lists = List(lists.length()) { i ->
            val l = lists.getJSONObject(i)
            WordList(l.getString("id"), l.getString("name"), (l.optJSONArray("words") ?: JSONArray()).strings(), l.optLong("created"))
        },
        starred = (j.optJSONArray("starred") ?: JSONArray()).strings(),
        days = days.keys().asSequence().associateWith { k ->
            val o = days.getJSONObject(k); DayStat(o.optInt("reviews"), o.optInt("new"))
        },
        settings = Settings(
            traditional = s.optBoolean("traditional", d.traditional),
            hskSystem = s.optInt("hskSystem", d.hskSystem),
            newPerDay = s.optInt("newPerDay", d.newPerDay),
            serifHanzi = s.optBoolean("serifHanzi", d.serifHanzi),
            toneColoredHanzi = s.optBoolean("toneColoredHanzi", d.toneColoredHanzi),
            speechRate = s.optDouble("speechRate", d.speechRate.toDouble()).toFloat(),
        ),
    )
}
