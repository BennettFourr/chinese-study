package io.github.chinesestudy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(applicationContext)
        Speech.init(applicationContext)
        setContent { AppTheme { App() } }
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    MaterialTheme(colorScheme = scheme, content = content)
}

sealed interface Screen {
    data object Home : Screen
    data class WordPage(val key: String) : Screen
    data class DeckPage(val deck: Deck) : Screen
    data class Study(val deck: Deck, val session: StudySession = StudySession(deck)) : Screen
    data object About : Screen
}

class Nav(private val stack: SnapshotStateList<Screen>) {
    fun go(s: Screen) { stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(Dict.ready) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (!ready) {
            try {
                withContext(Dispatchers.IO) { Dict.open(ctx.applicationContext) }
                ready = true
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            }
        }
    }
    if (!ready) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (error == null) {
                    CircularProgressIndicator()
                    Text("Preparing the dictionary…", Modifier, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Could not open the dictionary: $error")
                }
            }
        }
        return
    }

    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val nav = remember { Nav(stack) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = stack.size > 1) { nav.back() }

    when (val s = stack.last()) {
        Screen.Home -> HomeScreen(nav, tab) { tab = it }
        is Screen.WordPage -> WordScreen(nav, s.key)
        is Screen.DeckPage -> DeckScreen(nav, s.deck)
        is Screen.Study -> StudyScreen(nav, s.deck, s.session)
        Screen.About -> AboutScreen(nav)
    }
    SpeechHelpDialog()
}
