package app.perch.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.perch.launcher.data.Backdrop
import app.perch.launcher.data.Face
import app.perch.launcher.data.GadgetColors
import app.perch.launcher.data.GadgetItem
import app.perch.launcher.data.GadgetKind
import app.perch.launcher.data.GadgetStyle
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.TextTint
import app.perch.launcher.data.restyle
import app.perch.launcher.data.setNote
import app.perch.launcher.data.setStack
import kotlin.math.roundToInt

/** Styles one Perch widget or stack, with a live preview at the top. Every change saves as it is made. */
@Composable
fun GadgetEditor(home: HomeScope, id: Long) {
    val state = home.state
    val store = state.launcher.layout
    val placed = home.layout.find(id) ?: return
    val item = placed.item
    val style: GadgetStyle
    val note: String
    val kinds: List<GadgetKind>
    when (item) {
        is GadgetItem -> { style = item.style; note = item.note; kinds = listOf(item.kind) }
        is StackItem -> { style = item.style; note = item.note; kinds = item.kinds }
        else -> return
    }
    fun restyleWith(change: (GadgetStyle) -> GadgetStyle) = store.update { it.restyle(id, change(style)) }
    // The preview sits on a dark sample wallpaper, so it is drawn as it would be on a dark one.
    val preview = HomeScope(state, home.settings, home.layout, home.apps, home.dots, Ink.OnDark, home.open, home.openShortcut)
    // Typing is kept here so the cursor doesn't jump while each letter saves.
    var draft by remember(id) { mutableStateOf(note) }

    BottomPanel({ state.editing = null }) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 680.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (item is StackItem) "Smart stack" else kinds.first().label, style = MaterialTheme.typography.titleLarge)
            Box(
                Modifier.fillMaxWidth().height((placed.h * 84).coerceIn(84, 252).dp).clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF233A6E), Color(0xFF7B4D9E), Color(0xFFE5845A)))).padding(8.dp),
            ) {
                when (item) {
                    is GadgetItem -> GadgetCard(preview, item, placed.w, placed.h, onHold = {}, modifier = Modifier.fillMaxSize())
                    is StackItem -> StackCard(preview, item, placed.w, placed.h, onHold = {}, modifier = Modifier.fillMaxSize())
                    else -> Unit
                }
            }

            if (item is StackItem) {
                Label("In this stack")
                Chips(GadgetKind.entries.filter { it != GadgetKind.MONTH || placed.h >= 3 }, { it in kinds }, { it.label }) { kind ->
                    val next = if (kind in kinds) kinds - kind else kinds + kind
                    if (next.isNotEmpty()) store.update { it.setStack(id, next, item.smart) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Turn by itself", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Shows music while something plays, the battery while it charges or runs low, and the date, apps or note as the day goes on",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(item.smart, { on -> store.update { it.setStack(id, kinds, on) } })
                }
            }

            if (GadgetKind.NOTE in kinds) {
                OutlinedTextField(
                    draft,
                    { draft = it; store.update { l -> l.setNote(id, it) } },
                    Modifier.fillMaxWidth(),
                    label = { Text("Note") },
                    minLines = 2,
                    maxLines = 6,
                )
            }

            Label("Background")
            Chips(Backdrop.entries, { it == style.backdrop }, { it.label }) { b -> restyleWith { it.copy(backdrop = b) } }
            if (style.backdrop == Backdrop.SOLID) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GadgetColors.forEach { c ->
                        val chosen = c == style.color
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(Color(c))
                                .border(if (chosen) 3.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f), CircleShape)
                                .clickable(onClickLabel = "Use this colour") { restyleWith { it.copy(color = c) } }
                                .semantics { contentDescription = "Colour"; selected = chosen },
                        )
                    }
                }
            }
            if (style.backdrop != Backdrop.NONE) {
                Label("Opacity")
                Slider(style.opacity, { v -> restyleWith { it.copy(opacity = v) } }, valueRange = 0.15f..1f)
            }

            Label("Text colour")
            Chips(TextTint.entries, { it == style.text }, { it.label }) { t -> restyleWith { it.copy(text = t) } }

            Label("Font")
            Chips(Face.entries, { it == style.face }, { it.label }) { f -> restyleWith { it.copy(face = f) } }

            Label("Corners")
            Slider(style.corners.toFloat(), { v -> restyleWith { it.copy(corners = v.roundToInt()) } }, valueRange = 0f..40f)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ restyleWith { GadgetStyle() } }) { Text("Reset style") }
                TextButton({ state.editing = null }) { Text("Done") }
            }
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun <T> Chips(options: List<T>, isOn: (T) -> Boolean, label: (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(isOn(option), { onPick(option) }, { Text(label(option)) })
        }
    }
}

