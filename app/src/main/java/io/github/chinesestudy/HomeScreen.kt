@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.chinesestudy

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate

private val tabs = listOf(
    "Search" to Icons.Default.Search,
    "Study" to Icons.Default.School,
    "Tones" to Icons.Default.GraphicEq,
    "Lists" to Icons.AutoMirrored.Filled.List,
    "More" to Icons.Default.Settings,
)

@Composable
fun HomeScreen(nav: Nav, tab: Int, onTab: (Int) -> Unit) {
    var newList by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (tab == 0) "Chinese Study" else tabs[tab].first) },
                actions = { if (tab <= 1) ScriptToggle() },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(selected = tab == i, onClick = { onTab(i) }, icon = { Icon(icon, null) }, label = { Text(label) })
                }
            }
        },
        floatingActionButton = {
            if (tab == 3) FloatingActionButton(onClick = { newList = true }) { Icon(Icons.Default.Add, "New list") }
        },
    ) { pad ->
        val padding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 88.dp)
        when (tab) {
            0 -> SearchTab(nav, padding)
            1 -> StudyTab(nav, padding)
            2 -> ToneTab(padding)
            3 -> ListsTab(nav, padding)
            else -> MoreTab(nav, padding)
        }
    }
    if (newList) NameDialog("New list", "", onDismiss = { newList = false }) { Store.newList(it); newList = false }
}

/** 简 / 繁 switch for simplified or traditional characters. */
@Composable
fun ScriptToggle() {
    val trad = Store.data.settings.traditional
    TextButton(onClick = { Store.settings { it.copy(traditional = !trad) } }) {
        Text(if (trad) "繁" else "简", style = hanziStyle(MaterialTheme.typography.titleLarge.fontSize, traditional = trad))
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------- Search ----------

private var lastQuery by mutableStateOf("")

@Composable
private fun SearchTab(nav: Nav, padding: PaddingValues) {
    var query by remember { mutableStateOf(lastQuery) }
    var results by remember { mutableStateOf<List<Word>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        lastQuery = query
        if (query.isBlank()) { results = emptyList(); return@LaunchedEffect }
        delay(150)
        searching = true
        results = withContext(Dispatchers.IO) { Dict.search(query) }
        searching = false
    }
    LazyColumn(contentPadding = padding) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("汉字, pinyin (ni3hao, nǐhǎo) or English") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, "Clear") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        if (query.isBlank()) {
            item {
                Text(
                    "Search ${"%,d".format(125000)}+ CC-CEDICT entries by characters, by pinyin with or without tones, or by English meaning. " +
                        "Tap 简/繁 to switch between simplified and traditional characters.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            val recent = Store.data.starred.take(10)
            if (recent.isNotEmpty()) {
                item { SectionLabel("Starred") }
                items(recent) { k -> Dict.word(k)?.let { w -> WordRow(w, { nav.go(Screen.WordPage(k)) }) } }
            }
        } else if (results.isEmpty() && !searching) {
            item { Text("No matches", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(results, key = { it.key }) { w -> WordRow(w, { nav.go(Screen.WordPage(w.key)) }) }
    }
}

// ---------- Study and progress ----------

@Composable
private fun StudyTab(nav: Nav, padding: PaddingValues) {
    val data = Store.data
    val sys = data.settings.hskSystem
    LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            val streak = streak(data.days)
            val todayStat = data.days[today()] ?: DayStat()
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocalFireDepartment, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (streak == 1) "1 day streak" else "$streak day streak", style = MaterialTheme.typography.titleMedium)
                        Text("Today: ${todayStat.reviews} reviews · ${todayStat.newCards} new words", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                WeekStrip(data.days)
            }
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(2 to "HSK 2.0 (1–6)", 3 to "HSK 3.0 (1–9)").forEachIndexed { i, (s, label) ->
                    SegmentedButton(
                        selected = sys == s, onClick = { Store.settings { it.copy(hskSystem = s) } },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text(label) }
                }
            }
        }
        items(Dict.levels(sys)) { level ->
            val deck = Deck.Hsk(sys, level)
            DeckCard(nav, deck, Dict.levelName(sys, level))
        }
        item {
            val known = Dict.levels(sys).sumOf { Store.stats(Deck.Hsk(sys, it)).known }
            Text(
                "\"Known\" means the card's memory stability is three weeks or more. Words come in the list's order, most frequent first.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("$known words known in ${if (sys == 2) "HSK 2.0" else "HSK 3.0"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WeekStrip(days: Map<String, DayStat>) {
    val d0 = LocalDate.now()
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 6 downTo 0) {
            val d = d0.minusDays(i.toLong())
            val n = days[d.toString()]?.reviews ?: 0
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelSmall)
                Text(if (n > 0) "●" else "○", color = if (n > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
fun DeckCard(nav: Nav, deck: Deck, title: String) {
    val st = Store.stats(deck)
    Card(onClick = { nav.go(Screen.DeckPage(deck)) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text("${st.total} words · ${st.learned} learned · ${st.known} known", style = MaterialTheme.typography.bodyMedium)
                    if (st.due > 0) Text("${st.due} due", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                FilledTonalButton(onClick = { nav.go(Screen.Study(deck)) }, enabled = st.total > 0) { Text("Study") }
            }
            if (st.total > 0) {
                Spacer(Modifier.padding(4.dp))
                LinearProgressIndicator(progress = { st.learned.toFloat() / st.total }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// ---------- Lists ----------

@Composable
private fun ListsTab(nav: Nav, padding: PaddingValues) {
    LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(onClick = { nav.go(Screen.DeckPage(Deck.Starred)) }, modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    leadingContent = { Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text("Starred") },
                    supportingContent = { Text("${Store.data.starred.size} words") },
                )
            }
        }
        items(Store.data.lists, key = { it.id }) { l -> DeckCard(nav, Deck.UserList(l.id), l.name) }
        if (Store.data.lists.isEmpty()) item {
            Text(
                "Make your own word lists with +, or add words from any word page. Star words to collect them in Starred.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------- More: settings, backup, about ----------

@Composable
private fun MoreTab(nav: Nav, padding: PaddingValues) {
    val ctx = LocalContext.current
    val s = Store.data.settings
    var pendingImport by remember { mutableStateOf<AppData?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Store.data.toJson().toString(1).toByteArray()) }
            Toast.makeText(ctx, "Exported", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(ctx, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            pendingImport = parseAppData(JSONObject(text))
        } catch (e: Exception) {
            Toast.makeText(ctx, "Import failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    LazyColumn(contentPadding = padding) {
        item {
            SectionLabel("Characters")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !s.traditional, onClick = { Store.settings { it.copy(traditional = false) } }, label = { Text("Simplified 简体") })
                FilterChip(selected = s.traditional, onClick = { Store.settings { it.copy(traditional = true) } }, label = { Text("Traditional 繁體") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !s.serifHanzi, onClick = { Store.settings { it.copy(serifHanzi = false) } }, label = { Text("Sans 黑体", style = hanziStyle(MaterialTheme.typography.labelLarge.fontSize).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif)) })
                FilterChip(selected = s.serifHanzi, onClick = { Store.settings { it.copy(serifHanzi = true) } }, label = { Text("Serif 宋体", style = hanziStyle(MaterialTheme.typography.labelLarge.fontSize).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Colour characters by tone", Modifier.weight(1f))
                Switch(checked = s.toneColoredHanzi, onCheckedChange = { v -> Store.settings { it.copy(toneColoredHanzi = v) } })
            }
            SectionLabel("Study")
            Text("New words per day: ${s.newPerDay}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 20, 30, 50).forEach { n ->
                    FilterChip(selected = s.newPerDay == n, onClick = { Store.settings { it.copy(newPerDay = n) } }, label = { Text("$n") })
                }
            }
            Text(
                "Cards are scheduled with FSRS-4.5 for 90% recall. Each new word starts as a recognition card (characters → meaning); once you know it, a recall card (English → characters) follows.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SectionLabel("Audio")
            Text(
                "Words and syllables play native-speaker recordings built into the app, so audio works offline on any phone.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.padding(4.dp))
            Text("Sentence voice speed: ${"%.2f".format(s.speechRate)}×")
            Slider(value = s.speechRate, onValueChange = { v -> Store.settings { it.copy(speechRate = (v * 20).toInt() / 20f) } }, valueRange = 0.5f..1.2f)
            Text(
                when (Speech.ttsState) {
                    Speech.State.Ready -> "Example sentences use your phone's Mandarin text-to-speech voice."
                    Speech.State.Starting -> "Checking for a text-to-speech voice…"
                    else -> "Your phone has no Mandarin text-to-speech voice, so example sentences are pieced together from the word recordings. " +
                        "For smoother sentences, optionally install an offline engine with a Mandarin voice, such as SherpaTTS or eSpeak NG from F-Droid."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WideOutlinedButton("Test audio: 你好，欢迎学习中文") { Speech.sentence("你好，欢迎学习中文") }

            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            SectionLabel("Your data")
            Text(
                "This app has no internet permission, no accounts, no analytics and is excluded from Google backup. " +
                    "Your progress lives only in this app on this phone. Export a backup file to keep a copy or move it to another phone.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.padding(6.dp))
            WideOutlinedButton("Export backup (JSON)") { exportLauncher.launch("chinese-study-${today()}.json") }
            WideOutlinedButton("Import backup") { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            val d = Store.data
            Text(
                "${d.cards.values.count { !it.isNew }} cards studied · ${d.lists.size} lists · ${d.starred.size} starred",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            WideOutlinedButton("About and data sources") { nav.go(Screen.About) }
        }
    }

    pendingImport?.let { imported ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Replace all progress?") },
            text = { Text("The backup has ${imported.cards.size} cards, ${imported.lists.size} lists and ${imported.starred.size} starred words. Everything currently in the app will be replaced.") },
            confirmButton = {
                TextButton(onClick = { Store.replaceAll(imported); pendingImport = null; Toast.makeText(ctx, "Imported", Toast.LENGTH_SHORT).show() }) {
                    Text("Replace", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel") } },
        )
    }
}
