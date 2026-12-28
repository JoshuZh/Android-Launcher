package app.perch.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * When the phone is plugged in: a soft green light rises from the bottom edge and fades, and a small
 * "Charging" note drops in at the top for a few seconds. Nothing shows when it's unplugged or already charging
 * when Perch starts, so the effect only ever answers the moment of plugging in.
 */
@Composable
fun ChargingGlow(enabled: Boolean, reduceMotion: Boolean, showNote: Boolean = true) {
    val battery by rememberBattery()
    var seen by remember { mutableStateOf<Boolean?>(null) }
    var note by remember { mutableStateOf(false) }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(battery.charging) {
        val was = seen
        seen = battery.charging
        if (!enabled || was != false || !battery.charging) return@LaunchedEffect
        note = showNote
        if (!reduceMotion) {
            launch {
                rise.snapTo(0f)
                rise.animateTo(1f, tween(1400, easing = LinearEasing))
                rise.snapTo(0f)
            }
        }
        delay(3500)
        note = false
    }
    Box(Modifier.fillMaxSize()) {
        if (rise.value > 0f) {
            val p = rise.value
            Canvas(Modifier.fillMaxSize()) {
                // Rises over the first half, then fades out.
                val height = size.height * (0.12f + 0.38f * FastOutSlowInEasing.transform((p * 2f).coerceAtMost(1f)))
                val alpha = if (p < 0.5f) 0.5f else 0.5f * (1f - (p - 0.5f) * 2f)
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xFF34C759).copy(alpha = alpha * 0.55f), Color(0xFF34C759).copy(alpha = alpha)),
                        startY = size.height - height, endY = size.height,
                    ),
                    topLeft = Offset(0f, size.height - height),
                    size = androidx.compose.ui.geometry.Size(size.width, height),
                )
            }
        }
        AnimatedVisibility(
            note,
            Modifier.align(Alignment.TopCenter).topBarPadding().padding(top = 6.dp),
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
        ) {
            Row(
                Modifier.background(Color(0xE6111418), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Bolt, null, Modifier.size(16.dp), tint = Color(0xFF34C759))
                Text(
                    if (battery.level >= 0) "Charging · ${battery.level}%" else "Charging",
                    Modifier.padding(start = 6.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
