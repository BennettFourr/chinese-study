package io.github.chinesestudy

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/** Something you can study or export: an HSK level, one of your lists, or your starred words. */
sealed interface Deck {
    data class Hsk(val sys: Int, val level: Int) : Deck
    data class UserList(val id: String) : Deck
    data object Starred : Deck
}

/** All progress, kept in one JSON file in the app's private storage. */
object Store {
    var data by mutableStateOf(AppData())
        private set

    private var file: File? = null
    private val pending = Channel<AppData>(Channel.CONFLATED)

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, "progress.json")
        file = f
        if (f.exists()) {
            try {
                data = parseAppData(JSONObject(f.readText()))
            } catch (e: Exception) {
                Log.e("ChineseStudy", "Could not read progress file; keeping a copy", e)
                f.copyTo(File(context.filesDir, "progress-corrupt-${System.currentTimeMillis()}.json"))
            }
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (snapshot in pending) {
                val tmp = File(f.parentFile, "progress.json.tmp")
                tmp.writeText(snapshot.toJson().toString())
                tmp.renameTo(f)
            }
        }
    }

    fun update(change: (AppData) -> AppData) {
        data = change(data)
        pending.trySend(data)
    }

    fun replaceAll(newData: AppData) = update { newData }
    fun settings(change: (Settings) -> Settings) = update { it.copy(settings = change(it.settings)) }

    // ---------- Decks ----------

    fun deckName(d: Deck): String = when (d) {
        is Deck.Hsk -> (if (d.sys == 2) "HSK 2.0 · " else "HSK 3.0 · ") + Dict.levelName(d.sys, d.level)
        is Deck.UserList -> data.lists.firstOrNull { it.id == d.id }?.name ?: "List"
        Deck.Starred -> "Starred"
    }

    fun deckWords(d: Deck): List<String> = when (d) {
        is Deck.Hsk -> Dict.hsk[d.sys to d.level].orEmpty()
        is Deck.UserList -> data.lists.firstOrNull { it.id == d.id }?.words.orEmpty()
        Deck.Starred -> data.starred
    }

    data class DeckStats(val total: Int, val learned: Int, val known: Int, val due: Int)

    fun stats(d: Deck, now: Long = System.currentTimeMillis()): DeckStats {
        val words = deckWords(d)
        val cards = data.cards
        var learned = 0; var known = 0; var due = 0
        for (k in words) {
            val r = cards[cardId(k, RECOGNITION)]
            if (r != null && !r.isNew) { learned++; if (r.known) known++ }
            for (kind in 0..1) cards[cardId(k, kind)]?.let { if (it.due <= now) due++ }
        }
        return DeckStats(words.size, learned, known, due)
    }

    fun newToday(): Int = data.days[today()]?.newCards ?: 0

    /** Cards for a study session: due reviews first, then new words up to today's limit. */
    fun buildSession(d: Deck, now: Long = System.currentTimeMillis()): List<Card> {
        val words = deckWords(d).distinct()
        val cards = data.cards
        val due = words.flatMap { k -> (0..1).mapNotNull { cards[cardId(k, it)] } }
            .filter { it.due <= now && !(it.isNew && it.kind == RECOGNITION) }
            .sortedBy { it.due }
        val dueNew = due.filter { it.isNew } // recall cards unlocked after learning a word
        val reviews = due.filter { !it.isNew }
        val quota = (data.settings.newPerDay - newToday()).coerceAtLeast(0)
        val fresh = words.filter { cards[cardId(it, RECOGNITION)] == null }.take(quota).map { Card(it, RECOGNITION) }
        return reviews + dueNew + fresh
    }

    /** Extra new words beyond today's limit, for "Learn more". */
    fun moreNew(d: Deck, n: Int): List<Card> {
        val cards = data.cards
        return deckWords(d).distinct().filter { cards[cardId(it, RECOGNITION)] == null }.take(n).map { Card(it, RECOGNITION) }
    }

    fun answer(card: Card, grade: Int, now: Long = System.currentTimeMillis()): Card {
        val next = Fsrs.review(card, grade, now)
        update { d ->
            var cards = d.cards + (next.id to next)
            // Learning a word's meaning unlocks its recall card (English -> hanzi) for tomorrow.
            if (card.kind == RECOGNITION && grade >= 3 && cards[cardId(card.key, RECALL)] == null) {
                val recall = Card(card.key, RECALL, due = now + Fsrs.DAY / 2)
                cards = cards + (recall.id to recall)
            }
            val day = d.days[today()] ?: DayStat()
            d.copy(cards = cards, days = d.days + (today() to day.copy(reviews = day.reviews + 1, newCards = day.newCards + if (card.isNew && card.kind == RECOGNITION) 1 else 0)))
        }
        return next
    }

    // ---------- Lists and stars ----------

    fun isStarred(key: String) = key in data.starred
    fun toggleStar(key: String) = update { d -> d.copy(starred = if (key in d.starred) d.starred - key else listOf(key) + d.starred) }

    fun newList(name: String): WordList {
        val l = WordList(newId(), name.trim().ifEmpty { "New list" }, emptyList(), System.currentTimeMillis())
        update { it.copy(lists = it.lists + l) }
        return l
    }

    fun renameList(id: String, name: String) = update { d -> d.copy(lists = d.lists.map { if (it.id == id) it.copy(name = name.trim()) else it }) }
    fun deleteList(id: String) = update { d -> d.copy(lists = d.lists.filter { it.id != id }) }

    fun setInList(id: String, key: String, present: Boolean) = update { d ->
        d.copy(lists = d.lists.map { l ->
            if (l.id != id) l else if (present) (if (key in l.words) l else l.copy(words = l.words + key)) else l.copy(words = l.words - key)
        })
    }

    fun removeFromDeck(deck: Deck, key: String) = when (deck) {
        is Deck.UserList -> setInList(deck.id, key, false)
        Deck.Starred -> if (isStarred(key)) toggleStar(key) else Unit
        is Deck.Hsk -> Unit
    }
}
