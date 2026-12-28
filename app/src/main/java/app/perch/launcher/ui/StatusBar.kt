package app.perch.launcher.ui

import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.TelephonyManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.perch.launcher.LocalLauncher
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale

/** The space Android's top bar takes, kept even while Perch hides it, so nothing moves when it's swapped. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Modifier.topBarPadding(): Modifier = windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)

/**
 * Perch's own top bar: the time, an island round the camera hole that shows the lock, the charge while charging
 * or a moving beat while music plays, then signal bars, Wi-Fi and a slim battery with the percentage inside.
 * Tapping the island opens it to show what's playing, with controls, or the charge. The island takes the size
 * and place of the phone's own camera cutout, so it fits whichever phone it's on. Notification icons aren't
 * shown, since only Android can draw those; a swipe from the top brings its bar back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerchStatusBar(ink: Ink, modifier: Modifier = Modifier) {
    val launcher = LocalLauncher.current
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val battery by rememberBattery()
    val track by launcher.nowPlaying.track.collectAsStateWithLifecycle()
    val now = rememberNow()
    var signal by remember { mutableIntStateOf(-1) }
    var wifi by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    // Just plugged in: the island widens to say so for a few seconds, then shrinks back to the charge.
    var plugged by remember { mutableStateOf(false) }
    var seenCharging by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(battery.charging) {
        val was = seenCharging
        seenCharging = battery.charging
        if (was == false && battery.charging) {
            plugged = true
            delay(3500)
            plugged = false
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            signal = signalLevel(context)
            wifi = onWifi(context)
            delay(10_000)
        }
    }
    // Where the camera is: the top cutout's middle and height, or the middle of the screen if there's none.
    val cutout = remember(view) {
        if (android.os.Build.VERSION.SDK_INT >= 28) view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top <= 0 } else null
    }
    val color = ink.color
    val time = SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", Locale.getDefault()).format(now)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBarsIgnoringVisibility).heightIn(min = 30.dp)) {
        val widthPx = with(density) { maxWidth.toPx() }
        val camX = cutout?.exactCenterX() ?: (widthPx / 2)
        val camH = with(density) { (cutout?.height() ?: 0).toDp() }
        val pillH = maxOf(24.dp, camH - 4.dp).coerceAtMost(maxHeight - 4.dp)
        val pillW = if (open) maxWidth - 24.dp else if (plugged) 190.dp else if (battery.charging || track?.playing == true) 124.dp else 96.dp
        val pillWPx = with(density) { pillW.toPx() }
        // Keep the pill on screen, centred on the camera.
        val left = (camX - pillWPx / 2).coerceIn(with(density) { 8.dp.toPx() }, widthPx - pillWPx - with(density) { 8.dp.toPx() })
        val onLeft = camX < widthPx * 0.3f
        val onRight = camX > widthPx * 0.7f
        Text(
            time,
            Modifier.align(Alignment.CenterStart).padding(start = if (onLeft) with(density) { (left + pillWPx).toDp() } + 8.dp else 20.dp),
            color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        )
        Row(
            Modifier.align(Alignment.CenterEnd).padding(end = if (onRight) with(density) { (widthPx - left).toDp() } + 8.dp else 18.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            SignalBars(signal, color)
            if (wifi) Icon(Icons.Rounded.Wifi, "Wi-Fi", Modifier.size(13.dp), tint = color)
            SlimBattery(battery.level, battery.charging, color)
        }
        Box(
            Modifier.padding(top = if (open) 4.dp else (maxHeight - pillH) / 2)
                .offset { androidx.compose.ui.unit.IntOffset(left.toInt(), 0) }
                .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 420f))
                .width(pillW).heightIn(min = pillH)
                .clip(RoundedCornerShape(if (open) 24.dp else pillH / 2)).background(Color.Black)
                .clickable(onClickLabel = if (open) "Close" else "Open") { open = !open }
                .padding(horizontal = 12.dp),
        ) {
            if (!open) {
                Row(Modifier.height(pillH).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    when {
                        plugged -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Bolt, null, Modifier.size(15.dp), tint = Color(0xFF34C759))
                                Text("Charging", Modifier.padding(start = 4.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text("${battery.level}%", color = Color(0xFF34C759), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        battery.charging -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Bolt, "Charging", Modifier.size(13.dp), tint = Color(0xFF34C759))
                            Text("${battery.level}%", color = Color(0xFF34C759), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        track?.playing == true -> Beat()
                        else -> Icon(Icons.Rounded.LockOpen, "Unlocked", Modifier.size(12.dp), tint = Color.White)
                    }
                }
            } else {
                IslandOpen(launcher, track, battery)
            }
        }
    }
}

@Composable
private fun IslandOpen(launcher: app.perch.launcher.Launcher, track: app.perch.launcher.system.Track?, battery: app.perch.launcher.system.Battery) {
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        if (track != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(track.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(track.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
                }
                listOf(
                    Icons.Rounded.SkipPrevious to { launcher.nowPlaying.previous() },
                    (if (track.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow) to { launcher.nowPlaying.playPause() },
                    Icons.Rounded.SkipNext to { launcher.nowPlaying.next() },
                ).forEach { (icon, act) ->
                    Box(Modifier.size(36.dp).clip(CircleShape).clickable { act() }, Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = Color.White) }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, null, Modifier.size(18.dp), tint = if (battery.charging) Color(0xFF34C759) else Color.White.copy(alpha = 0.6f))
                Text(
                    when {
                        battery.charging && battery.toFullMs > 0 -> "${battery.level}% · full in ${battery.toFullMs / 60_000} min"
                        battery.charging -> "${battery.level}% · charging"
                        else -> "${battery.level}% battery"
                    },
                    Modifier.padding(start = 6.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun Beat() {
    val beat = rememberInfiniteTransition(label = "beat")
    Row(Modifier.height(12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        repeat(3) { i ->
            val h by beat.animateFloat(0.3f, 1f, infiniteRepeatable(tween(450 + i * 120), RepeatMode.Reverse), label = "bar")
            Box(Modifier.width(3.dp).height(12.dp * h).clip(RoundedCornerShape(2.dp)).background(Color(0xFFFF9F43)))
        }
    }
}

@Composable
private fun SignalBars(level: Int, color: Color) {
    if (level < 0) return
    Canvas(Modifier.size(width = 14.dp, height = 9.dp)) {
        val w = size.width / 4
        for (i in 0 until 4) {
            val h = size.height * (0.3f + 0.7f * i / 3f)
            drawRoundRect(
                color.copy(alpha = if (i < level) 1f else 0.3f),
                Offset(i * w + w * 0.15f, size.height - h), Size(w * 0.7f, h), CornerRadius(w * 0.3f),
            )
        }
    }
}

/** An iPhone-style battery: the body fills with the charge, with the number centred in the body, not the tip. */
@Composable
private fun SlimBattery(level: Int, charging: Boolean, color: Color) {
    val warn = batteryColor(level, charging, color)
    val fill = if (warn == color) color else warn
    Row(verticalAlignment = Alignment.CenterVertically) {
        // No bolt here: the island already shows when it's charging.
        Box(Modifier.size(width = 27.dp, height = 13.dp), Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val r = CornerRadius(3.8.dp.toPx())
                drawRoundRect(color.copy(alpha = 0.35f), cornerRadius = r)
                drawRoundRect(fill, size = Size(size.width * (level.coerceIn(0, 100) / 100f), size.height), cornerRadius = r)
            }
            Text(
                if (level >= 0) "$level" else "", color = if (level >= 50 || fill != color) Color(0xFF111418) else color,
                fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 10.5.sp, letterSpacing = (-0.2).sp,
            )
        }
        Canvas(Modifier.padding(start = 1.dp).size(width = 1.8.dp, height = 5.dp)) { drawRoundRect(color.copy(alpha = 0.4f), cornerRadius = CornerRadius(1.dp.toPx())) }
    }
}

/** 0 to 4 bars, or -1 when there's no SIM or Android won't say. No permission is needed. */
private fun signalLevel(context: Context): Int = try {
    if (android.os.Build.VERSION.SDK_INT >= 28) context.getSystemService(TelephonyManager::class.java)?.signalStrength?.level ?: -1 else -1
} catch (e: SecurityException) {
    -1
}

private fun onWifi(context: Context): Boolean = try {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
} catch (e: SecurityException) {
    false
}
