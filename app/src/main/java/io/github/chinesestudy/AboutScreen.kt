@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.chinesestudy

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private class Source(val title: String, val body: String)

private val sources = listOf(
    Source(
        "CC-CEDICT",
        "Chinese–English dictionary, by MDBG and the CC-CEDICT contributors, based on CEDICT © 1997, 1998 Paul Andrew Denisowski. " +
            "Licensed under Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0). https://www.mdbg.net/chinese/dictionary?page=cc-cedict\n" +
            "The bundled copy is converted to a database and otherwise unchanged; that database is shared under the same licence.",
    ),
    Source(
        "HSK word lists",
        "HSK 2.0 levels 1–6 and HSK 3.0 levels 1–6 and 7–9, from Complete HSK Vocabulary © 2026 Yanis Zafirópulos (drkameleon), MIT License. " +
            "https://github.com/drkameleon/complete-hsk-vocabulary (which draws on clem109/hsk-vocabulary and elkmovie/hsk30). Only the words and levels are used; meanings come from CC-CEDICT.",
    ),
    Source(
        "Example sentences",
        "Mandarin–English sentence pairs from Tatoeba (https://tatoeba.org), licensed under Creative Commons Attribution 2.0 France (CC BY 2.0 FR). " +
            "Only sentences of 30 characters or fewer are bundled.",
    ),
    Source(
        "Stroke order",
        "Make Me a Hanzi by Shaunak Kishore (https://github.com/skishore/makemeahanzi). Its graphics.txt is derived from Arphic PL KaitiM GB and Arphic PL UKai " +
            "and is distributed under the Arphic Public License; the full licence text follows. " +
            "Modified: only characters used in HSK words are kept, and each entry is stored as compressed JSON. The tools/build_assets.py script in the source repository makes this change.",
    ),
    Source(
        "Audio",
        "Native-speaker recordings from audio-cmn by Hugo Lopez (https://github.com/hugolpz/audio-cmn): syllables read by Chen Wang and HSK words read by Yue Tan " +
            "(from the Shtooka cmn-caen-tan collection). Licensed under Creative Commons Attribution-ShareAlike (CC BY-SA). Bundled as the 24 kbps MP3 files, unchanged. " +
            "Sentences use your phone's text-to-speech voice if it has a Mandarin one.",
    ),
    Source("Fonts", "Characters are drawn with your phone's own Noto CJK fonts."),
)

@Composable
fun AboutScreen(nav: Nav) {
    val ctx = LocalContext.current
    val arphic = remember { runCatching { ctx.assets.open("licenses/ARPHICPL.TXT").use { it.readBytes().decodeToString() } }.getOrDefault("") }
    var showArphic by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = { IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 32.dp)) {
            item {
                Text("Chinese Study", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "A private, offline Mandarin dictionary and flashcard app. It has no internet permission, no accounts, no ads and no analytics. " +
                        "The app's code is under the MIT License. The bundled data keeps its own licences, listed below.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("Dictionary data: CC-CEDICT ${Dict.meta["cedict_date"].orEmpty().take(10)}, built ${Dict.meta["built"].orEmpty()}.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                sources.forEach { s ->
                    SectionLabel(s.title)
                    Text(s.body, style = MaterialTheme.typography.bodyMedium)
                }
                WideOutlinedButton(if (showArphic) "Hide Arphic Public License" else "Show Arphic Public License") { showArphic = !showArphic }
                if (showArphic) Text(arphic, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
