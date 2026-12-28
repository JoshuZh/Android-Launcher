package app.perch.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.perch.launcher.apps.AppEntry
import app.perch.launcher.search.Search
import kotlinx.coroutines.launch

/** The heading an app is filed under: its first letter, or # for anything else. */
fun letterOf(label: String): Char = Search.normalize(label).firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar() ?: '#'

/** A few favourites in reach of the thumb, with every other app one slide of the alphabet away. */
@Composable
fun ListHome(home: HomeScope, visibleApps: List<AppEntry>, modifier: Modifier = Modifier) {
    val state = home.state
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val sections = remember(visibleApps) { visibleApps.groupBy { letterOf(it.label) }.toSortedMap() }
    val rows = remember(sections) { sections.flatMap { (letter, apps) -> listOf<Any>(letter) + apps } }

    Row(modifier.fillMaxSize().systemBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (state.browsingList) {
                LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                    items(rows, key = { (it as? AppEntry)?.key?.raw ?: it.toString() }, contentType = { it is AppEntry }) { row ->
                        if (row is AppEntry) {
                            ListRow(home, row)
                        } else {
                            Text(
                                row.toString(),
                                Modifier.padding(start = 28.dp, top = 20.dp, bottom = 4.dp),
                                style = TextStyle(home.ink.color.copy(alpha = 0.75f), 15.sp, FontWeight.SemiBold, shadow = home.ink.shadow),
                            )
                        }
                    }
                    item { Spacer(Modifier.height(320.dp)) }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(bottom = 40.dp), verticalArrangement = Arrangement.Bottom) {
                    Clock(
                        home.ink,
                        onHold = { state.sheet = Sheet.HOME_MENU },
                        Modifier.fillMaxWidth().padding(start = 28.dp, bottom = 28.dp),
                        Alignment.Start,
                    )
                    val favorites = home.layout.favorites.mapNotNull { home.apps[it] }
                    favorites.take(MAX_FAVORITES).forEach { ListRow(home, it) }
                    if (favorites.isEmpty()) {
                        Text(
                            "Slide along the letters to find an app, then hold it and choose Add to favourites.",
                            Modifier.padding(horizontal = 28.dp),
                            style = TextStyle(home.ink.color, 15.sp, shadow = home.ink.shadow),
                        )
                    }
                }
            }
        }
        AlphabetRail(
            sections.keys.toList(),
            home.ink,
            onLetter = { letter ->
                state.browsingList = true
                scope.launch { list.scrollToItem(rows.indexOf(letter).coerceAtLeast(0)) }
            },
            Modifier.fillMaxHeight().padding(vertical = 48.dp),
        )
    }
}

private const val MAX_FAVORITES = 8

@Composable
private fun ListRow(home: HomeScope, app: AppEntry) {
    val icon = rememberIcon(app)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .holdable(app.label, onClick = { home.open(app.key, it) }, onHold = { home.state.hold(Held.FromList(app.key), it) })
            .padding(horizontal = 28.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconImage(icon, 42.dp * home.settings.iconScale, dot = home.hasDot(app.key))
        Spacer(Modifier.width(18.dp))
        Text(
            app.label,
            style = TextStyle(home.ink.color, 19.sp, shadow = home.ink.shadow),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Slide a finger along the letters to jump through the list. Letters swell under the finger. */
@Composable
fun AlphabetRail(letters: List<Char>, ink: Ink, onLetter: (Char) -> Unit, modifier: Modifier = Modifier) {
    var touched by remember { mutableStateOf<Int?>(null) }
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(letters)
    val pick by rememberUpdatedState(onLetter)
    Column(
        modifier.width(36.dp)
            // Screen reader users get the same apps from the list itself and from search.
            .clearAndSetSemantics {}
            .pointerInput(Unit) {
                awaitEachGesture {
                    var change = awaitFirstDown()
                    try {
                        while (change.pressed) {
                            change.consume()
                            val index = (change.position.y / size.height * current.size).toInt().coerceIn(0, current.lastIndex.coerceAtLeast(0))
                            if (index != touched && current.isNotEmpty()) {
                                touched = index
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                pick(current[index])
                            }
                            change = awaitPointerEvent().changes.firstOrNull { it.id == change.id } ?: break
                        }
                    } finally {
                        touched = null
                    }
                }
            },
    ) {
        letters.forEachIndexed { i, letter ->
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                Text(
                    letter.toString(),
                    Modifier.graphicsLayer {
                        val distance = touched?.let { kotlin.math.abs(it - i) } ?: Int.MAX_VALUE
                        val pull = if (distance < 4) (4 - distance) / 4f else 0f
                        translationX = -pull * 34.dp.toPx()
                        scaleX = 1f + pull * 0.9f
                        scaleY = scaleX
                    },
                    style = TextStyle(ink.color, 12.sp, FontWeight.Medium, shadow = ink.shadow),
                )
            }
        }
    }
}
