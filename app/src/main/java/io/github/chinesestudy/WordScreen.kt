@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.chinesestudy

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WordScreen(nav: Nav, key: String) {
    val word = remember(key) { Dict.word(key) }
    val trad = Store.data.settings.traditional
    var showLists by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    ScriptToggle()
                    IconButton(onClick = { Store.toggleStar(key) }) {
                        if (Store.isStarred(key)) Icon(Icons.Default.Star, "Unstar", tint = MaterialTheme.colorScheme.primary) else Icon(Icons.Default.StarBorder, "Star")
                    }
                    IconButton(onClick = { showLists = true }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to list") }
                },
            )
        },
    ) { pad ->
        if (word == null) {
            Text("Word not found", Modifier.padding(pad).padding(16.dp))
            return@Scaffold
        }
        val examples by produceState(emptyList<Example>(), key) { value = withContext(Dispatchers.IO) { Dict.examples(word.simp) } }
        val related by produceState(emptyList<Word>(), key) {
            value = if (word.simp.length == 1) withContext(Dispatchers.IO) { Dict.wordsWith(word.simp).filter { it.key != key } } else emptyList()
        }
        val chars = word.hanzi(trad).split(" / ").first().codePoints().toArray().map { String(Character.toChars(it)) }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 32.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tonedHanzi(word.hanzi(trad), word.pinyin, Store.data.settings.toneColoredHanzi), style = hanziStyle(56.sp))
                        val other = word.hanzi(!trad)
                        if (other != word.hanzi(trad)) Text((if (trad) "Simplified " else "Traditional ") + other, style = hanziStyle(18.sp, !trad), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(tonedPinyin(word.pinyin), style = MaterialTheme.typography.headlineSmall)
                    }
                    IconButton(onClick = { Speech.speak(word.simp) }, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, "Play", Modifier.size(32.dp))
                    }
                }
                val badge = hskBadge(word)
                if (badge.isNotEmpty()) Text(badge, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                SectionLabel("Meaning")
                word.defs.forEachIndexed { i, d ->
                    Text("${i + 1}. " + Pinyin.markRefs(d), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 4.dp))
                }
                val others = remember(key) { Dict.readings(word.simp).filter { it.key != key } }
                if (others.isNotEmpty()) {
                    SectionLabel("Other readings")
                    others.forEach { o -> WordRow(o, { nav.go(Screen.WordPage(o.key)) }) }
                }
                SectionLabel("Stroke order")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(chars) { ch -> StrokeOrder(ch, onOpen = if (chars.size > 1) ({ Dict.readings(ch).firstOrNull()?.let { nav.go(Screen.WordPage(it.key)) } }) else null) }
                }
                if (examples.isNotEmpty()) SectionLabel("Examples")
            }
            items(examples) { ex ->
                val text = if (trad) ex.cmn else ex.simp
                Row(Modifier.fillMaxWidth().clickable { Speech.speak(ex.simp) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(highlight(text, word.hanzi(trad).split(" / ").first(), word.simp), style = hanziStyle(20.sp))
                        Text(ex.eng, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, "Play", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (examples.isNotEmpty()) item {
                Text("Example sentences from Tatoeba (CC BY 2.0 FR).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
            if (related.isNotEmpty()) {
                item { SectionLabel("Words with ${word.hanzi(trad)}") }
                items(related, key = { it.key }) { w -> WordRow(w, { nav.go(Screen.WordPage(w.key)) }) }
            }
        }
    }
    if (showLists) ListsDialog(key) { showLists = false }
}

@Composable
private fun highlight(text: String, vararg words: String): androidx.compose.ui.text.AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    return androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        for (w in words.distinct()) {
            var i = text.indexOf(w)
            while (w.isNotEmpty() && i >= 0) {
                addStyle(androidx.compose.ui.text.SpanStyle(color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), i, i + w.length)
                i = text.indexOf(w, i + w.length)
            }
        }
    }
}

/** Animated stroke order from Make Me a Hanzi data. Tap to replay. */
@Composable
fun StrokeOrder(ch: String, onOpen: (() -> Unit)?) {
    val data by produceState<StrokeData?>(null, ch) { value = withContext(Dispatchers.IO) { runCatching { Dict.strokes(ch) }.getOrNull() } }
    val d = data
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val ghost = MaterialTheme.colorScheme.surfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val active = MaterialTheme.colorScheme.primary
    val progress = remember(ch) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    suspend fun play(n: Int) {
        progress.snapTo(0f)
        progress.animateTo(n.toFloat(), tween(durationMillis = n * 600, easing = LinearEasing))
    }
    LaunchedEffect(d) { if (d != null) play(d.strokes.size) }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        OutlinedCard(shape = RoundedCornerShape(8.dp)) {
            if (d == null) {
                Text(ch, style = hanziStyle(96.sp), modifier = Modifier.size(140.dp).padding(8.dp))
            } else {
                val outlines = remember(d) { d.strokes.map { PathParser().parsePathString(it).toPath() } }
                val medians = remember(d) {
                    d.medians.map { pts -> Path().apply { pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) } } }
                }
                Canvas(Modifier.size(140.dp).clickable { scope.launch { play(d.strokes.size) } }) {
                    val w = size.width
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                    drawLine(gridColor, Offset(0f, 0f), Offset(w, w), pathEffect = dash)
                    drawLine(gridColor, Offset(w, 0f), Offset(0f, w), pathEffect = dash)
                    drawLine(gridColor, Offset(w / 2, 0f), Offset(w / 2, w), pathEffect = dash)
                    drawLine(gridColor, Offset(0f, w / 2), Offset(w, w / 2), pathEffect = dash)
                    val s = w / 1024f
                    // Make Me a Hanzi uses a 1024 box with y pointing up and the baseline at 900.
                    translate(top = 900f * s) {
                        scale(s, -s, pivot = Offset.Zero) {
                            val p = progress.value
                            outlines.forEachIndexed { i, outline ->
                                when {
                                    p >= i + 1 -> drawPath(outline, ink)
                                    p > i -> {
                                        drawPath(outline, ghost)
                                        val pm = PathMeasure().apply { setPath(medians[i], false) }
                                        val seg = Path()
                                        pm.getSegment(0f, pm.length * (p - i), seg, true)
                                        clipPath(outline) { drawPath(seg, active, style = Stroke(width = 140f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                                    }
                                    else -> drawPath(outline, ghost)
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (d != null) {
                Text("${d.strokes.size} strokes", style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { scope.launch { play(d.strokes.size) } }) { Icon(Icons.Default.Replay, "Replay") }
            } else {
                Text("No stroke data", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 12.dp))
            }
            if (onOpen != null) Text("Open", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable(onClick = onOpen).padding(8.dp))
        }
    }
}
