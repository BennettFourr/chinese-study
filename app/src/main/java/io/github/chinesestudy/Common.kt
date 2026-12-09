package io.github.chinesestudy

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Text style for Chinese characters. The locale makes Android pick the Simplified or Traditional Chinese
 * glyph forms of the system Noto CJK font instead of Japanese ones.
 */
@Composable
fun hanziStyle(size: TextUnit, traditional: Boolean = Store.data.settings.traditional): TextStyle =
    TextStyle(
        fontSize = size,
        lineHeight = size * 1.25f,
        fontFamily = if (Store.data.settings.serifHanzi) FontFamily.Serif else FontFamily.SansSerif,
        localeList = LocaleList(if (traditional) "zh-TW" else "zh-CN"),
    )

@Composable
fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
}

@Composable
fun WideOutlinedButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Text(text) }
}

@Composable
fun hskBadge(w: Word): String = listOfNotNull(
    w.hsk2.takeIf { it > 0 }?.let { "HSK2·$it" },
    w.hsk3.takeIf { it > 0 }?.let { "HSK3·" + if (it == 7) "7-9" else "$it" },
).joinToString("  ")

@Composable
fun WordRow(w: Word, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val trad = Store.data.settings.traditional
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        headlineContent = {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(tonedHanzi(w.hanzi(trad), w.pinyin, Store.data.settings.toneColoredHanzi), style = hanziStyle(24.sp))
                Text("  ")
                Text(tonedPinyin(w.pinyin), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 2.dp))
            }
        },
        supportingContent = {
            Column {
                Text(w.gloss(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val b = hskBadge(w)
                if (b.isNotEmpty()) Text(b, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        },
        trailingContent = trailing,
    )
}

/** Checkbox list of your word lists, to add or remove one word. */
@Composable
fun ListsDialog(key: String, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to list") },
        text = {
            Column {
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(Store.data.lists, key = { it.id }) { l ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = key in l.words, onCheckedChange = { Store.setInList(l.id, key, it) })
                            Text(l.name)
                        }
                    }
                }
                OutlinedTextField(newName, { newName = it }, label = { Text("New list") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (newName.isNotBlank()) { val l = Store.newList(newName); Store.setInList(l.id, key, true); newName = "" } else onDismiss()
            }) { Text(if (newName.isNotBlank()) "Create" else "Done") }
        },
    )
}

/** "Export CSV" and "Send to AnkiDroid" buttons for a set of words. */
@Composable
fun ExportButtons(name: String, keys: () -> List<String>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val text = CsvExport.build(keys())
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }
                Toast.makeText(ctx, "Exported", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(ctx, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
    fun sendToAnki() {
        busy = true
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { Anki.add(ctx, keys(), name) }
                Toast.makeText(ctx, "Added ${r.added} to AnkiDroid deck \"Chinese Study\"" + if (r.skipped > 0) " (${r.skipped} already there)" else "", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(ctx, "AnkiDroid refused: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) sendToAnki() else Toast.makeText(ctx, "Without access to AnkiDroid, use Export CSV and import it in Anki instead.", Toast.LENGTH_LONG).show()
    }
    WideOutlinedButton("Export CSV") { csvLauncher.launch(name.replace(Regex("[^A-Za-z0-9.-]+"), "-").trim('-') + ".csv") }
    WideOutlinedButton(if (busy) "Sending to AnkiDroid…" else "Send to AnkiDroid") {
        when {
            busy -> {}
            !Anki.installed(ctx) -> Toast.makeText(ctx, "AnkiDroid is not installed, or is too old to accept cards from other apps.", Toast.LENGTH_LONG).show()
            Anki.hasPermission(ctx) -> sendToAnki()
            else -> permLauncher.launch(Anki.PERMISSION)
        }
    }
}
