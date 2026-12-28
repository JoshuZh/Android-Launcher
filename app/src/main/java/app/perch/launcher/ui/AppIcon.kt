package app.perch.launcher.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.perch.launcher.LocalLauncher
import app.perch.launcher.apps.AppEntry
import app.perch.launcher.data.ShortcutItem

/** Text colour for anything drawn straight on the wallpaper. */
data class Ink(val color: Color, val shadow: Shadow?) {
    companion object {
        val OnDark = Ink(Color.White, Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 5f))
        val OnLight = Ink(Color(0xFF17212B), null)
    }
}

@Composable
fun rememberIcon(app: AppEntry?): ImageBitmap? {
    val icons = LocalLauncher.current.icons
    val style = LocalIconStyle.current
    if (app == null) return null
    val icon by produceState(icons.cached(app, style), app.key, app.revision, style) { value = icons.load(app, style) }
    return icon
}

@Composable
fun rememberShortcutIcon(item: ShortcutItem): ImageBitmap? {
    val launcher = LocalLauncher.current
    val style = LocalIconStyle.current
    val icon by produceState<ImageBitmap?>(null, item, style) {
        value = launcher.pinned(item)?.let { launcher.icons.load(it, style) }
    }
    return icon
}

@Composable
fun IconImage(icon: ImageBitmap?, size: Dp, modifier: Modifier = Modifier, dot: Boolean = false) {
    Box(modifier.size(size)) {
        if (icon != null) {
            val tint = LocalWallTint.current
            val blend = LocalIconBlend.current
            Image(
                icon, contentDescription = null, modifier = Modifier.fillMaxSize(),
                // A light wash of the wallpaper colour, so plain icons sit with the wallpaper rather than against it.
                colorFilter = if (tint != null && blend > 0f) ColorFilter.tint(tint.copy(alpha = blend), BlendMode.SrcAtop) else null,
            )
        } else {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(Color.Gray.copy(alpha = 0.25f)))
        }
        if (dot) {
            Box(
                Modifier.align(Alignment.TopEnd).size(size * 0.24f).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface).padding(1.5.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/** An icon with its label, as shown on the home screen, in the dock, in folders and in the drawer. */
@Composable
fun IconCell(
    label: String,
    ink: Ink,
    onClick: (Rect) -> Unit,
    onHold: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    icon: @Composable (Modifier) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Sinks a little under the finger and springs back with a slight bounce when let go.
    val press by animateFloatAsState(
        if (pressed) 0.9f else 1f,
        spring(dampingRatio = if (pressed) 0.9f else 0.6f, stiffness = if (pressed) 1400f else 500f),
        label = "press",
    )
    Column(
        modifier.holdable(label, source, onClick, onHold).padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon(Modifier.graphicsLayer { scaleX = press; scaleY = press })
        if (showLabel) {
            val look = LocalLabelLook.current
            Spacer(Modifier.height(5.dp))
            Text(
                label,
                color = ink.color,
                style = TextStyle(
                    fontSize = look.size.sp, lineHeight = (look.size * 1.25f).sp, shadow = ink.shadow, textAlign = TextAlign.Center,
                    fontFamily = look.family, fontWeight = look.weight,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Tap and long press, each given the item's position so that menus and animations can start from it. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.holdable(
    label: String,
    source: MutableInteractionSource? = null,
    onClick: (Rect) -> Unit,
    onHold: (Rect) -> Unit,
): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    var bounds by remember { mutableStateOf(Rect.Zero) }
    onGloballyPositioned { bounds = it.boundsInRoot() }
        .combinedClickable(
            interactionSource = source ?: remember { MutableInteractionSource() },
            indication = null,
            onClickLabel = "Open",
            onLongClickLabel = "Show options for $label",
            onClick = { onClick(bounds) },
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onHold(bounds)
            },
        )
}
