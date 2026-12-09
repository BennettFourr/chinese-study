@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.chinesestudy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------- Deck page: word list, progress, export ----------

@Composable
fun DeckScreen(nav: Nav, deck: Deck) {
    val name = Store.deckName(deck)
    val words = Store.deckWords(deck)
    val st = Store.stats(deck)
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    val now = remember { System.currentTimeMillis() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(name) },
                navigationIcon = { IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    ScriptToggle()
                    if (deck is Deck.UserList) {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menu = false; rename = true })
                            DropdownMenuItem(text = { Text("Delete list") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = { menu = false; delete = true })
                        }
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 32.dp)) {
            item {
                Text("${st.total} words · ${st.learned} learned · ${st.known} known · ${st.due} due", style = MaterialTheme.typography.bodyLarge)
                if (st.total > 0) LinearProgressIndicator(progress = { st.learned.toFloat() / st.total }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                Button(onClick = { nav.go(Screen.Study(deck)) }, enabled = st.total > 0, modifier = Modifier.fillMaxWidth()) { Text("Study") }
                if (st.total > 0) ExportButtons(name) { words }
                if (words.isEmpty()) Text(
                    if (deck == Deck.Starred) "Star words from their word page to collect them here." else "Add words from any word page with the list button.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp),
                )
                HorizontalDivider(Modifier.padding(top = 12.dp))
            }
            items(words, key = { it }) { k ->
                val w = Dict.word(k)
                if (w != null) {
                    val c = Store.data.cards[cardId(k, RECOGNITION)]
                    WordRow(w, { nav.go(Screen.WordPage(k)) }) {
                        Text(
                            when {
                                c == null || c.isNew -> ""
                                c.known -> "known"
                                c.due <= now -> "due"
                                else -> Fsrs.fmtInterval(c.due - now)
                            },
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
    if (rename && deck is Deck.UserList) NameDialog("Rename list", name, onDismiss = { rename = false }) { Store.renameList(deck.id, it); rename = false }
    if (delete && deck is Deck.UserList) AlertDialog(
        onDismissRequest = { delete = false },
        title = { Text("Delete \"$name\"?") },
        text = { Text("The list is removed. Your study progress on its words is kept.") },
        confirmButton = { TextButton(onClick = { delete = false; nav.back(); Store.deleteList(deck.id) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("Cancel") } },
    )
}

// ---------- Flashcard session ----------

/** Session state lives in the navigation stack entry, so opening a word page mid-session keeps your place. */
class StudySession(deck: Deck) {
    val queue = mutableStateListOf<Card>().apply { addAll(Store.buildSession(deck)) }
    var revealed by mutableStateOf(false)
    var done by mutableIntStateOf(0)
}

@Composable
fun StudyScreen(nav: Nav, deck: Deck, session: StudySession) {
    val queue = session.queue
    var revealed by session::revealed
    var done by session::done
    val trad = Store.data.settings.traditional
    val card = queue.firstOrNull()
    val total = done + queue.size

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(Store.deckName(deck)) },
                navigationIcon = { IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { ScriptToggle() },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).fillMaxSize()) {
            if (total > 0) LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            if (card == null) {
                SessionDone(nav, deck, done) { more -> queue.addAll(more) }
                return@Column
            }
            val w = remember(card.key) { Dict.word(card.key) }
            if (w == null) { LaunchedEffect(card) { queue.removeAt(0) }; return@Column }
            LaunchedEffect(card.id, revealed) {
                // Speak the word when it appears on a recognition card, and on the answer of a recall card.
                if ((card.kind == RECOGNITION && !revealed) || (card.kind == RECALL && revealed)) Speech.speak(w.simp)
            }
            Text(
                (if (card.kind == RECOGNITION) "What does this mean?" else "How do you write this?") + if (card.isNew && card.kind == RECOGNITION) "  · new word" else "",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp),
            )
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).clickable(enabled = !revealed) { revealed = true },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                if (card.kind == RECOGNITION) {
                    Text(w.hanzi(trad), style = hanziStyle(72.sp), textAlign = TextAlign.Center)
                    if (revealed) {
                        Text(tonedPinyin(w.pinyin), style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(12.dp))
                        Text(w.gloss(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    }
                } else {
                    Text(w.gloss(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    if (revealed) {
                        Spacer(Modifier.height(16.dp))
                        Text(tonedHanzi(w.hanzi(trad), w.pinyin, Store.data.settings.toneColoredHanzi), style = hanziStyle(72.sp), textAlign = TextAlign.Center)
                        Text(tonedPinyin(w.pinyin), style = MaterialTheme.typography.headlineMedium)
                    }
                }
                if (revealed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { Speech.speak(w.simp) }) { Icon(Icons.AutoMirrored.Filled.VolumeUp, "Play") }
                        TextButton(onClick = { nav.go(Screen.WordPage(card.key)) }) { Text("Word page") }
                    }
                }
            }
            if (!revealed) {
                Button(onClick = { revealed = true }, modifier = Modifier.fillMaxWidth().height(56.dp).padding(bottom = 8.dp)) { Text("Show answer") }
            } else {
                val now = System.currentTimeMillis()
                val labels = remember(card) { Fsrs.preview(card, now) }
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Again", "Hard", "Good", "Easy").forEachIndexed { i, label ->
                        val grade = i + 1
                        val onClick = {
                            val next = Store.answer(card, grade)
                            queue.removeAt(0)
                            if (grade == 1) queue.add(next) else done++
                            revealed = false
                        }
                        val content: @Composable () -> Unit = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(label)
                                Text(labels[i], style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (grade == 3) Button(onClick, Modifier.weight(1f).height(64.dp), contentPadding = PaddingValues(4.dp)) { content() }
                        else if (grade == 1) FilledTonalButton(onClick, Modifier.weight(1f).height(64.dp), contentPadding = PaddingValues(4.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer)) { content() }
                        else OutlinedButton(onClick, Modifier.weight(1f).height(64.dp), contentPadding = PaddingValues(4.dp)) { content() }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionDone(nav: Nav, deck: Deck, done: Int, onMore: (List<Card>) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("好！", style = hanziStyle(64.sp))
            Text(if (done == 0) "Nothing due right now." else "Session done: $done cards.", style = MaterialTheme.typography.titleMedium)
            val st = Store.stats(deck)
            Text("${st.learned} of ${st.total} words learned · ${streak(Store.data.days)} day streak", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val more = Store.moreNew(deck, 5)
            if (more.isNotEmpty()) OutlinedButton(onClick = { onMore(more) }) { Text("Learn 5 more new words") }
            Button(onClick = nav::back) { Text("Finish") }
        }
    }
}
