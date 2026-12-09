@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.chinesestudy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class ToneQuestion(val hanzi: String, val pinyin: String, val options: List<List<Int>>) {
    val answer: List<Int> = Pinyin.syllablesOf(pinyin).map { Pinyin.toneOf(it) }
    val bare: String = Pinyin.syllablesOf(pinyin).joinToString(" ") { it.dropLast(1).replace("u:", "ü").replace("v", "ü") }
}

private val toneNames = listOf("1st  ˉ  high level", "2nd  ˊ  rising", "3rd  ˇ  dipping", "4th  ˋ  falling")

/** Listen to a syllable or a two-syllable word and pick its tones. */
@Composable
fun ToneTab(padding: PaddingValues) {
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 single syllables, 1 tone pairs
    val singles = remember { Dict.toneSyllables() }
    val pairs = remember { Dict.tonePairs() }
    fun next(): ToneQuestion? {
        return if (mode == 0) {
            val (h, p) = singles.randomOrNull() ?: return null
            ToneQuestion(h, p, (1..4).map { listOf(it) })
        } else {
            val (h, p) = pairs.randomOrNull() ?: return null
            val ans = Pinyin.syllablesOf(p).map { Pinyin.toneOf(it) }
            val all = (1..4).flatMap { a -> (1..4).map { b -> listOf(a, b) } }.filter { it != listOf(3, 3) && it != ans }
            ToneQuestion(h, p, (all.shuffled().take(3) + listOf(ans)).sortedBy { it[0] * 10 + it[1] })
        }
    }
    var q by remember(mode) { mutableStateOf(next()) }
    var picked by remember(q) { mutableStateOf<List<Int>?>(null) }
    var right by rememberSaveable { mutableIntStateOf(0) }
    var asked by rememberSaveable { mutableIntStateOf(0) }
    var run by rememberSaveable { mutableIntStateOf(0) }
    fun say(x: ToneQuestion) = if (mode == 0) Speech.syllable(x.pinyin) else Speech.key(wordKey(x.hanzi, x.pinyin))
    LaunchedEffect(q) { q?.let { say(it) } }

    Column(Modifier.padding(padding).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Single syllables", "Two-syllable words").forEachIndexed { i, label ->
                SegmentedButton(selected = mode == i, onClick = { mode = i }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
            }
        }
        Text(
            if (asked == 0) "Listen, then pick the tone${if (mode == 1) "s" else ""}." else "$right / $asked correct · streak $run",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp),
        )
        val question = q
        if (question == null) {
            Text("No practice words available.")
            return@Column
        }
        FilledIconButton(onClick = { say(question) }, modifier = Modifier.size(96.dp)) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, "Play again", Modifier.size(48.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(question.bare, style = MaterialTheme.typography.headlineMedium)
        val p = picked
        if (p != null) {
            Text(question.hanzi, style = hanziStyle(48.sp))
            Text(tonedPinyin(question.pinyin), style = MaterialTheme.typography.headlineSmall)
            Dict.readings(question.hanzi).firstOrNull()?.let { Text(it.gloss(), style = MaterialTheme.typography.bodyMedium, maxLines = 2) }
        }
        Spacer(Modifier.height(16.dp))
        val colors = toneColors()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            question.options.forEach { opt ->
                val label = if (mode == 0) toneNames[opt[0] - 1] else opt.joinToString(" + ") { toneNames[it - 1].substringBefore("  ") }
                val isAnswer = opt == question.answer
                val onClick: () -> Unit = {
                    if (p == null) {
                        picked = opt
                        asked++
                        if (isAnswer) { right++; run++ } else run = 0
                    }
                }
                if (p != null && (isAnswer || opt == p)) {
                    Button(
                        onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isAnswer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        ),
                    ) { Text((if (isAnswer) "✓ " else "✗ ") + label) }
                } else {
                    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        if (mode == 0) Text(label, color = colors[opt[0] - 1]) else Text(label)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (p != null) Button(onClick = { q = next() }, modifier = Modifier.fillMaxWidth()) { Text("Next") }
        Row(Modifier.padding(top = 16.dp)) {
            Text(
                "Words with 一 or 不, and third-tone pairs, are left out because their tones change in speech (tone sandhi).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
