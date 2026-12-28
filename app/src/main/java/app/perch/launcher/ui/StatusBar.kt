package app.perch.launcher.ui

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
 * Perch's own top bar: the time, a dark pill in the middle that shows the lock, the charge while charging or a
 * moving beat while music plays, then signal bars, Wi-Fi and a slim battery with the percentage inside.
 * Notification icons aren't shown, since only Android can draw those; a swipe from the top brings its bar back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerchStatusBar(ink: Ink, modifier: Modifier = Modifier) {
    val launcher = LocalLauncher.current
    val context = LocalContext.current
    val battery by rememberBattery()
    val track by launcher.nowPlaying.track.collectAsStateWithLifecycle()
    val now = rememberNow()
    var signal by remember { mutableIntStateOf(-1) }
    var wifi by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            signal = signalLevel(context)
            wifi = onWifi(context)
            delay(10_000)
        }
    }
    val color = ink.color
    val time = SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", Locale.getDefault()).format(now)
    Box(modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBarsIgnoringVisibility).heightIn(min = 32.dp).padding(horizontal = 18.dp)) {
        Text(time, Modifier.align(Alignment.CenterStart), color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        // The pill sits over the camera hole on most phones, so it reads as part of the screen.
        Row(
            Modifier.align(Alignment.Center).animateContentSize().height(26.dp).widthIn(min = 104.dp)
                .clip(RoundedCornerShape(13.dp)).background(Color.Black).padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                battery.charging -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bolt, "Charging", Modifier.size(15.dp), tint = Color(0xFF34C759))
                    Text("${battery.level}%", color = Color(0xFF34C759), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                track?.playing == true -> Beat()
                else -> Icon(Icons.Rounded.LockOpen, "Unlocked", Modifier.size(14.dp), tint = Color.White)
            }
            Spacer(Modifier.width(18.dp))
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF151A26)))
        }
        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            SignalBars(signal, color)
            if (wifi) Icon(Icons.Rounded.Wifi, "Wi-Fi", Modifier.size(16.dp), tint = color)
            SlimBattery(battery.level, battery.charging, color)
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
    Canvas(Modifier.size(width = 16.dp, height = 11.dp)) {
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

@Composable
private fun SlimBattery(level: Int, charging: Boolean, color: Color) {
    val fill = batteryColor(level, charging, color)
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(width = 27.dp, height = 13.dp)) {
            val nub = 2.dp.toPx()
            val body = Size(size.width - nub - 1.dp.toPx(), size.height)
            val line = 1.dp.toPx()
            drawRoundRect(color.copy(alpha = 0.55f), Offset(line / 2, line / 2), Size(body.width - line, body.height - line), CornerRadius(4.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(line))
            drawRoundRect(color.copy(alpha = 0.55f), Offset(body.width + 1.dp.toPx(), size.height * 0.33f), Size(nub, size.height * 0.34f), CornerRadius(nub))
            val pad = 2.dp.toPx()
            drawRoundRect(
                fill.copy(alpha = if (fill == color) 0.35f else 0.95f), Offset(pad, pad),
                Size((body.width - pad * 2) * (level.coerceIn(0, 100) / 100f), body.height - pad * 2), CornerRadius(2.5.dp.toPx()),
            )
        }
        Text(if (level >= 0) "$level" else "", Modifier.padding(end = 3.dp), color = if (fill != color && level > 45) Color(0xFF111418) else color, fontSize = 8.sp, fontWeight = FontWeight.Bold)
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
