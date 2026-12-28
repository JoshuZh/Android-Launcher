package app.perch.launcher.ui

import kotlin.math.roundToInt
import java.util.Locale
import androidx.compose.ui.unit.em
import app.perch.launcher.system.BatteryWatch
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.perch.launcher.LocalLauncher
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Backdrop
import app.perch.launcher.data.Face
import app.perch.launcher.data.GadgetItem
import app.perch.launcher.data.GadgetKind
import app.perch.launcher.data.GadgetStyle
import app.perch.launcher.data.Moment
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.TextTint
import app.perch.launcher.data.smartPick
import app.perch.launcher.system.Battery
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.TextStyle as DayStyle
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How text inside a Perch widget is drawn, set once by its frame. */
data class GadgetText(val color: Color, val family: FontFamily, val weight: FontWeight?, val shadow: Shadow?)

private val LocalGadgetText = staticCompositionLocalOf { GadgetText(Color.White, FontFamily.Default, null, null) }

@Composable
fun GadgetCard(home: HomeScope, item: GadgetItem, w: Int, h: Int, onHold: (Rect) -> Unit, modifier: Modifier = Modifier) {
    GadgetFrame(home.ink, item.style, item.kind.label, gadgetClick(home, item.id, item.kind), onHold, modifier) {
        GadgetBody(home, item.id, item.kind, item.note, w, h, onHold)
    }
}

/** Several widgets in one spot. Swipe up or down to flip; a smart stack also turns by itself. */
@Composable
fun StackCard(home: HomeScope, item: StackItem, w: Int, h: Int, onHold: (Rect) -> Unit, modifier: Modifier = Modifier) {
    val kinds = item.kinds.ifEmpty { listOf(GadgetKind.DATE) }
    val pager = rememberPagerState { kinds.size }
    if (item.smart) {
        val launcher = LocalLauncher.current
        val now = rememberNow()
        val track by launcher.nowPlaying.track.collectAsStateWithLifecycle()
        val battery by rememberBattery()
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { launcher.nowPlaying.refresh() }
        val hour = remember(now) { Calendar.getInstance().apply { time = now }.get(Calendar.HOUR_OF_DAY) }
        val pick = smartPick(kinds, Moment(hour, track?.playing == true, battery.level, battery.charging))
        // Turns when the moment changes. A swipe of your own stays until it changes again.
        LaunchedEffect(pick, kinds) { if (pick in kinds.indices && pager.currentPage != pick) pager.animateScrollToPage(pick) }
    }
    val current = kinds.getOrElse(pager.currentPage) { kinds.first() }
    GadgetFrame(home.ink, item.style, "Smart stack, showing ${current.label}", gadgetClick(home, item.id, current), onHold, modifier) {
        Box(Modifier.fillMaxSize()) {
            VerticalPager(pager, Modifier.fillMaxSize(), key = { kinds[it].name }) { page ->
                GadgetBody(home, item.id, kinds[page], item.note, w, h, onHold)
            }
            if (kinds.size > 1) {
                val text = LocalGadgetText.current
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 0.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    kinds.indices.forEach { i ->
                        Box(Modifier.size(4.dp).clip(CircleShape).background(text.color.copy(alpha = if (i == pager.currentPage) 0.9f else 0.3f)))
                    }
                }
            }
        }
    }
}

/** The background, corners and text style every Perch widget shares. */
@Composable
private fun GadgetFrame(
    ink: Ink,
    style: GadgetStyle,
    label: String,
    onClick: (Rect) -> Unit,
    onHold: (Rect) -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    // Glass takes the phone theme's colour when widgets follow the theme, otherwise the wallpaper's own.
    val tint = if (LocalWidgetsFollowTheme.current) MaterialTheme.colorScheme.primary else LocalWallTint.current
    // Android 12 and later already take the accent from the wallpaper; earlier versions borrow it here.
    val accent = if (android.os.Build.VERSION.SDK_INT < 31 && tint != null) tint else MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(style.corners.dp)
    val onDark = ink.shadow != null
    val solid = Color(style.color)
    val background = when (style.backdrop) {
        Backdrop.NONE -> Color.Transparent
        Backdrop.GLASS -> (if (tint != null) lerp(Color.White, tint, 0.45f) else Color.White).copy(alpha = (if (onDark) 0.24f else 0.55f) * style.opacity)
        Backdrop.SOLID -> solid.copy(alpha = style.opacity)
    }
    val color = when (style.text) {
        TextTint.AUTO -> when {
            style.backdrop == Backdrop.SOLID && style.opacity > 0.5f -> if (solid.luminance() > 0.5f) Color(0xFF111418) else Color.White
            else -> ink.color
        }
        TextTint.WHITE -> Color.White
        TextTint.BLACK -> Color(0xFF111418)
        TextTint.ACCENT -> accent
    }
    val shadow = if (style.backdrop == Backdrop.NONE && color.luminance() > 0.5f) ink.shadow ?: Ink.OnDark.shadow else null
    val (family, weight) = when (style.face) {
        Face.DEFAULT -> FontFamily.Default to null
        Face.LIGHT -> FontFamily.Default to FontWeight.Light
        Face.BOLD -> FontFamily.Default to FontWeight.Bold
        Face.SERIF -> FontFamily.Serif to null
        Face.MONO -> FontFamily.Monospace to null
    }
    val liquid = style.backdrop == Backdrop.GLASS && LocalLiquidGlass.current
    Box(
        modifier.padding(5.dp).clip(shape)
            .then(
                when {
                    // A hair-thin edge, just enough to show where the widget ends.
                    liquid -> Modifier.liquidGlass(shape, tint, onDark, style.opacity).border(0.5.dp, Color.White.copy(alpha = if (onDark) 0.16f else 0.4f), shape)
                    style.backdrop == Backdrop.GLASS -> Modifier.background(background).border(0.5.dp, Color.White.copy(alpha = if (onDark) 0.16f else 0.4f), shape)
                    else -> Modifier.background(background)
                },
            )
            .holdable(label, onClick = onClick, onHold = onHold)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        CompositionLocalProvider(LocalGadgetText provides GadgetText(color, family, weight, shadow)) { content() }
    }
}

/** Text in the widget's colour and font. [weight] is the widget's own emphasis; a Light or Bold font wins over it. */
@Composable
private fun GText(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    alpha: Float = 1f,
    maxLines: Int = 1,
    align: TextAlign? = null,
) {
    val t = LocalGadgetText.current
    Text(
        text,
        modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = t.color.copy(alpha = t.color.alpha * alpha),
            fontSize = size,
            lineHeight = size * 1.15f,
            fontFamily = t.family,
            fontWeight = t.weight ?: weight,
            shadow = t.shadow,
            textAlign = align ?: TextAlign.Unspecified,
        ),
    )
}

private fun gadgetClick(home: HomeScope, id: Long, kind: GadgetKind): (Rect) -> Unit = {
    val launcher = home.state.launcher
    when (kind) {
        GadgetKind.DIGITAL_CLOCK, GadgetKind.ANALOG_CLOCK, GadgetKind.BIG_CLOCK -> launcher.system.openClock()
        GadgetKind.DATE, GadgetKind.MONTH -> launcher.system.openCalendar()
        GadgetKind.NOTE -> home.state.editing = id
        GadgetKind.MUSIC -> if (launcher.nowPlaying.allowed.value) launcher.nowPlaying.openPlayer() else launcher.system.openDotsSettings()
        GadgetKind.SEARCH -> home.state.openDrawer(search = true)
        GadgetKind.BATTERY -> launcher.system.start(android.content.Intent(android.content.Intent.ACTION_POWER_USAGE_SUMMARY))
        GadgetKind.APPS -> Unit
    }
}

@Composable
fun rememberBattery(): State<Battery> {
    val watch = LocalLauncher.current.battery
    DisposableEffect(watch) {
        watch.start()
        onDispose { watch.stop() }
    }
    return watch.battery.collectAsStateWithLifecycle()
}

@Composable
private fun GadgetBody(home: HomeScope, id: Long, kind: GadgetKind, note: String, w: Int, h: Int, onHold: (Rect) -> Unit) {
    when (kind) {
        GadgetKind.DIGITAL_CLOCK -> DigitalClock(h)
        GadgetKind.ANALOG_CLOCK -> AnalogClock()
        GadgetKind.DATE -> DateFace()
        GadgetKind.MONTH -> MonthFace()
        GadgetKind.BATTERY -> BatteryFace(w / home.layout.span, h / home.layout.span)
        GadgetKind.BIG_CLOCK -> BigClockFace(w / home.layout.span, h / home.layout.span)
        GadgetKind.NOTE -> NoteFace(note)
        GadgetKind.MUSIC -> MusicFace(h)
        GadgetKind.APPS -> AppsFace(home, w, onHold)
        GadgetKind.SEARCH -> SearchFace()
    }
}

@Composable
private fun timeText(now: java.util.Date): String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"
    return SimpleDateFormat(pattern, locale).format(now)
}

@Composable
private fun dateText(now: java.util.Date, skeleton: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(now)
}

/** A fixed pattern. A "best" pattern for one field can come back in a form older Java date code can't read. */
@Composable
private fun plainDate(now: java.util.Date, pattern: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return SimpleDateFormat(pattern, locale).format(now)
}

@Composable
private fun DigitalClock(h: Int) {
    val now = rememberNow()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        GText(timeText(now), if (h <= 1) 32.sp else 56.sp, weight = FontWeight.Normal)
        GText(dateText(now, "EEEEdMMMM"), 14.sp, weight = FontWeight.Medium, alpha = 0.85f)
    }
}

@Composable
private fun AnalogClock() {
    val now = rememberNow()
    val text = LocalGadgetText.current
    val accent = MaterialTheme.colorScheme.primary
    val cal = remember(now) { Calendar.getInstance().apply { time = now } }
    val minutes = cal.get(Calendar.MINUTE)
    val hours = cal.get(Calendar.HOUR) + minutes / 60f
    Box(Modifier.fillMaxSize().semantics { contentDescription = "Clock" }, Alignment.Center) {
        Canvas(Modifier.fillMaxHeight().aspectRatio(1f).padding(4.dp)) {
            val r = size.minDimension / 2
            val c = center
            drawCircle(text.color.copy(alpha = 0.12f), r)
            for (i in 0 until 12) {
                val a = i * PI / 6
                val inner = if (i % 3 == 0) 0.78f else 0.84f
                drawLine(
                    text.color.copy(alpha = if (i % 3 == 0) 0.9f else 0.45f),
                    Offset(c.x + sin(a).toFloat() * r * inner, c.y - cos(a).toFloat() * r * inner),
                    Offset(c.x + sin(a).toFloat() * r * 0.92f, c.y - cos(a).toFloat() * r * 0.92f),
                    strokeWidth = r * 0.035f,
                    cap = StrokeCap.Round,
                )
            }
            fun hand(turn: Float, length: Float, width: Float, color: Color) {
                val a = turn * 2 * PI
                drawLine(color, c, Offset(c.x + sin(a).toFloat() * r * length, c.y - cos(a).toFloat() * r * length), strokeWidth = width, cap = StrokeCap.Round)
            }
            hand(hours / 12f, 0.5f, r * 0.08f, text.color)
            hand(minutes / 60f, 0.72f, r * 0.055f, text.color)
            drawCircle(accent, r * 0.07f, c)
        }
    }
}

@Composable
private fun DateFace() {
    val now = rememberNow()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        GText(plainDate(now, "EEEE"), 15.sp, weight = FontWeight.SemiBold, alpha = 0.8f)
        GText(plainDate(now, "d"), 52.sp, weight = FontWeight.Light)
        GText(plainDate(now, "MMMM"), 14.sp, weight = FontWeight.Medium, alpha = 0.8f)
    }
}

@Composable
private fun MonthFace() {
    val now = rememberNow()
    val locale = LocalConfiguration.current.locales[0]
    val today = remember(now) { LocalDate.now() }
    val first = today.withDayOfMonth(1)
    val firstDay = java.time.temporal.WeekFields.of(locale).firstDayOfWeek
    val lead = (first.dayOfWeek.value - firstDay.value + 7) % 7
    val days = today.lengthOfMonth()
    val accent = MaterialTheme.colorScheme.primary
    val weekdays = (0 until 7).map { firstDay.plus(it.toLong()).getDisplayName(DayStyle.NARROW, locale) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
        GText(plainDate(now, "MMMM yyyy"), 14.sp, weight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth()) { weekdays.forEach { GText(it, 11.sp, Modifier.weight(1f), alpha = 0.6f, align = TextAlign.Center) } }
        val cells = (0 until lead).map { 0 } + (1..days).toList()
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { i ->
                    val day = week.getOrNull(i) ?: 0
                    Box(Modifier.weight(1f), Alignment.Center) {
                        if (day == today.dayOfMonth) Box(Modifier.size(20.dp).clip(CircleShape).background(accent))
                        if (day > 0) {
                            if (day == today.dayOfMonth) {
                                Text("$day", style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                            } else {
                                GText("$day", 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryFace(w: Int, h: Int) {
    val launcher = LocalLauncher.current
    val battery by rememberBattery()
    val history by launcher.battery.history.collectAsStateWithLifecycle()
    val gadgets by rememberGadgets()
    val text = LocalGadgetText.current
    val accent = MaterialTheme.colorScheme.primary
    val now = rememberNow().time
    val level = battery.level
    if (w <= 2) {
        // Small: a ring for the phone and for each connected gadget, the way a batteries widget usually looks.
        val rings = listOf(Triple(Icons.Rounded.Smartphone, level, battery.charging)) +
            gadgets.take(3).map { Triple(gadgetIcon(it.type), it.level, false) }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            rings.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    row.forEach { (icon, lv, chg) -> BatteryRing(icon, lv, chg, batteryColor(lv, chg, accent), Modifier.weight(1f).fillMaxHeight()) }
                    if (row.size == 1 && rings.size > 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        return
    }
    val left = BatteryWatch.timeLeft(history, now, level)
    val change = BatteryWatch.sinceSwitch(history, now, level, battery.charging)
    val clock = LocalContext.current.let { if (android.text.format.DateFormat.is24HourFormat(it)) "H:mm" else "h:mm a" }
    val until: String? = when {
        battery.charging && battery.toFullMs > 0 -> "Full at " + SimpleDateFormat(clock, Locale.getDefault()).format(java.util.Date(now + battery.toFullMs))
        !battery.charging && left != null -> "Until " + SimpleDateFormat(clock, Locale.getDefault()).format(java.util.Date(now + left))
        else -> null
    }
    val status = when {
        battery.charging && level >= 100 -> "Fully charged"
        battery.charging && battery.toFullMs > 0 -> "${span(battery.toFullMs)} to full"
        battery.charging -> "Charging" + (battery.plug?.let { " · $it" } ?: "")
        left != null -> "${span(left)} left"
        else -> "Working out the time left"
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    GText(if (level >= 0) "$level" else "–", 40.sp, weight = FontWeight.Light)
                    GText("%", 18.sp, Modifier.padding(start = 2.dp, bottom = 6.dp), alpha = 0.7f)
                    if (battery.charging) Icon(Icons.Rounded.Bolt, "Charging", Modifier.padding(start = 4.dp, bottom = 8.dp).size(18.dp), tint = Color(0xFF34C759))
                }
                GText(status, 13.sp, weight = FontWeight.Medium, alpha = 0.85f)
            }
            if (until != null) {
                GText(until, 12.sp, Modifier.clip(RoundedCornerShape(10.dp)).background(text.color.copy(alpha = 0.1f)).padding(horizontal = 8.dp, vertical = 4.dp), alpha = 0.9f)
            }
        }
        if (h >= 3) BatteryGraph(history, now, text.color, accent, Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp))
        else LevelDots(level, batteryColor(level, battery.charging, text.color), text.color, Modifier.fillMaxWidth().padding(vertical = 6.dp))
        // Facts: the change since it was last plugged in or unplugged, temperature and current.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val (d, t) = change ?: (0 to 0L)
            GText(if (change == null || t < 60_000) "–" else "${if (d > 0) "+" else ""}$d% in ${span(t)}", 12.sp, alpha = 0.8f)
            battery.temperature?.let { GText("${it.roundToInt()}°C", 12.sp, alpha = 0.8f) }
            battery.currentMa?.let { GText("${if (battery.charging) "In" else "Out"} $it mA", 12.sp, alpha = 0.8f) }
        }
        if (h >= 3 || gadgets.isNotEmpty()) GadgetRow(gadgets, accent, Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}

@Composable
private fun rememberGadgets(): androidx.compose.runtime.State<List<app.perch.launcher.system.Gadget>> {
    val watch = LocalLauncher.current.gadgets
    LaunchedEffect(watch) {
        while (true) {
            watch.start()
            kotlinx.coroutines.delay(60_000)
        }
    }
    return watch.gadgets.collectAsStateWithLifecycle()
}

private fun gadgetIcon(type: app.perch.launcher.system.GadgetType) = when (type) {
    app.perch.launcher.system.GadgetType.EARBUDS -> Icons.Rounded.Headphones
    app.perch.launcher.system.GadgetType.WATCH -> Icons.Rounded.Watch
    app.perch.launcher.system.GadgetType.OTHER -> Icons.Rounded.Bluetooth
}

/** "1 h 5 min", "45 min". */
private fun span(ms: Long): String {
    val m = (ms / 60_000).toInt()
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}

@Composable
private fun BatteryRing(icon: androidx.compose.ui.graphics.vector.ImageVector, level: Int, charging: Boolean, color: Color, modifier: Modifier) {
    val text = LocalGadgetText.current
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f, fill = false).aspectRatio(1f), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.1f
                val inset = stroke / 2
                val arc = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                drawArc(text.color.copy(alpha = 0.16f), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                if (level >= 0) drawArc(color, -90f, 360f * level / 100f, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Icon(if (charging) Icons.Rounded.Bolt else icon, null, Modifier.fillMaxSize(0.42f), tint = text.color)
        }
        GText(if (level >= 0) "$level%" else "–", 11.sp, alpha = 0.85f)
    }
}

/** Forty dots filling up with the charge, in the widget's own colour until it runs low. */
@Composable
private fun LevelDots(level: Int, fill: Color, base: Color, modifier: Modifier) {
    Canvas(modifier.height(22.dp)) {
        val cols = 20
        val rows = 2
        val gap = size.width / cols
        val r = minOf(gap, size.height / rows) * 0.36f
        val lit = (level.coerceIn(0, 100) * cols * rows / 100f).roundToInt()
        var n = 0
        for (c in 0 until cols) for (row in 0 until rows) {
            val on = n++ < lit
            drawCircle(if (on) fill.copy(alpha = if (fill == base) 0.9f else 1f) else base.copy(alpha = 0.14f), r, Offset(gap * (c + 0.5f), size.height / rows * (row + 0.5f)))
        }
    }
}

/** The level over the last day: a line, with charging stretches in green. */
@Composable
private fun BatteryGraph(history: List<app.perch.launcher.system.BatterySample>, now: Long, line: Color, accent: Color, modifier: Modifier) {
    Canvas(modifier) {
        val start = now - BatteryWatch.DAY
        fun x(t: Long) = ((t - start).toFloat() / BatteryWatch.DAY) * size.width
        fun y(l: Int) = size.height * (1f - l / 100f)
        for (k in 1..3) drawLine(line.copy(alpha = 0.08f), Offset(0f, size.height * k / 4f), Offset(size.width, size.height * k / 4f), 1f)
        val pts = history.filter { it.at >= start }
        if (pts.size < 2) return@Canvas
        for (k in 1 until pts.size) {
            val a = pts[k - 1]
            val b = pts[k]
            drawLine(if (a.charging) Color(0xFF34C759) else accent, Offset(x(a.at), y(a.level)), Offset(x(b.at), y(b.level)), 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun GadgetRow(gadgets: List<app.perch.launcher.system.Gadget>, accent: Color, modifier: Modifier) {
    val launcher = LocalLauncher.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) launcher.gadgets.start()
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!launcher.gadgets.allowed()) {
            GText(
                "Show earbuds and watch", 12.sp,
                Modifier.clip(RoundedCornerShape(10.dp)).clickable { ask.launch(android.Manifest.permission.BLUETOOTH_CONNECT) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                weight = FontWeight.Medium,
            )
        } else if (gadgets.isEmpty()) {
            GText("No earbuds or watch connected", 12.sp, alpha = 0.6f)
        } else {
            gadgets.take(3).forEach { g ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(gadgetIcon(g.type), null, Modifier.size(16.dp), tint = LocalGadgetText.current.color)
                    GText(if (g.level >= 0) " ${g.level}%" else " ${g.name.take(10)}", 12.sp, alpha = 0.9f)
                }
            }
        }
    }
}

/**
 * The big clock: hours over minutes in tall, thin numbers, see-through so the wallpaper shows in them.
 * On a wide, short spot they sit side by side instead.
 */
@Composable
private fun BigClockFace(w: Int, h: Int) {
    val now = rememberNow()
    val context = LocalContext.current
    val hours = SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(context)) "HH" else "hh", Locale.getDefault()).format(now)
    val minutes = SimpleDateFormat("mm", Locale.getDefault()).format(now)
    val stacked = h >= 3
    val text = LocalGadgetText.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val size = with(androidx.compose.ui.platform.LocalDensity.current) {
            (if (stacked) minOf(maxHeight.toPx() * 0.46f, maxWidth.toPx() * 0.62f) else minOf(maxHeight.toPx() * 0.8f, maxWidth.toPx() * 0.3f)).toSp()
        }
        val style = TextStyle(
            color = text.color.copy(alpha = 0.62f),
            fontSize = size,
            lineHeight = size * 0.92f,
            fontWeight = FontWeight.Thin,
            fontFamily = FontFamily.SansSerif,
            letterSpacing = (-0.04).em,
            textAlign = TextAlign.Center,
        )
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            GText(dateText(now, "EEEdMMM").uppercase(), 12.sp, weight = FontWeight.Medium, alpha = 0.8f)
            if (stacked) {
                Text(hours, style = style, maxLines = 1)
                Text(minutes, style = style, maxLines = 1)
            } else {
                Text("$hours:$minutes", style = style, maxLines = 1)
            }
        }
    }
}

/**
 * Liquid glass: a see-through pane that is brighter at the top, with a rim that catches the light on its top-left
 * edge and fades round the sides, the way a curved piece of glass looks. Android draws the wallpaper behind the
 * launcher, so the pane can't blur it; the sheen and rim give the glass feel without that.
 */
internal fun Modifier.liquidGlass(shape: androidx.compose.ui.graphics.Shape, tint: Color?, onDark: Boolean, opacity: Float = 1f): Modifier {
    val base = if (tint != null) lerp(Color.White, tint, 0.3f) else Color.White
    val top = base.copy(alpha = (if (onDark) 0.26f else 0.5f) * opacity)
    val bottom = base.copy(alpha = (if (onDark) 0.1f else 0.3f) * opacity)
    return background(Brush.verticalGradient(listOf(top, bottom)), shape)
        .drawWithContent {
            drawContent()
            // A soft light pooled near the top-left corner.
            drawRect(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = if (onDark) 0.16f else 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.2f, 0f), radius = size.maxDimension * 0.7f,
                ),
            )
        }
}

/** Green while charging, red at 15% or below, yellow at 30% or below, otherwise the accent. */
fun batteryColor(level: Int, charging: Boolean, normal: Color) = when {
    charging -> Color(0xFF34C759)
    level in 0..15 -> Color(0xFFFF3B30)
    level in 0..30 -> Color(0xFFFFCC00)
    else -> normal
}

@Composable
private fun NoteFace(note: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        if (note.isBlank()) {
            GText("Note", 14.sp, weight = FontWeight.SemiBold)
            GText("Tap to write something", 13.sp, alpha = 0.7f, maxLines = 2)
        } else {
            GText(note, 15.sp, maxLines = 8)
        }
    }
}

@Composable
private fun MusicFace(h: Int) {
    val playing = LocalLauncher.current.nowPlaying
    val allowed by playing.allowed.collectAsStateWithLifecycle()
    val track by playing.track.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { playing.refresh() }
    LaunchedEffect(Unit) { playing.refresh() }
    val text = LocalGadgetText.current
    val now = track
    when {
        !allowed -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            GText("Music", 15.sp, weight = FontWeight.SemiBold)
            GText("Tap to allow notification access, so Perch can show what’s playing", 13.sp, alpha = 0.75f, maxLines = 3)
        }
        now == null -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(28.dp), tint = text.color.copy(alpha = 0.7f))
            Spacer(Modifier.width(10.dp))
            GText("Nothing playing", 15.sp, alpha = 0.8f)
        }
        else -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val art = remember(now.art) { now.art?.asImageBitmap() }
            val side = if (h <= 1) 40.dp else 64.dp
            Box(Modifier.size(side).clip(RoundedCornerShape(12.dp)).background(text.color.copy(alpha = 0.15f)), Alignment.Center) {
                if (art != null) Image(art, null, Modifier.fillMaxSize()) else Icon(Icons.Rounded.MusicNote, null, tint = text.color)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                GText(now.title.ifBlank { now.app }, 15.sp, weight = FontWeight.SemiBold)
                GText(now.artist.ifBlank { now.app }, 13.sp, alpha = 0.75f)
                if (h > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MusicButton(Icons.Rounded.SkipPrevious, "Previous", 30.dp) { playing.previous() }
                        MusicButton(if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now.playing) "Pause" else "Play", 40.dp) { playing.playPause() }
                        MusicButton(Icons.Rounded.SkipNext, "Next", 30.dp) { playing.next() }
                    }
                }
            }
            if (h <= 1) MusicButton(if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (now.playing) "Pause" else "Play", 36.dp) { playing.playPause() }
        }
    }
}

@Composable
private fun MusicButton(icon: ImageVector, label: String, size: Dp, onClick: () -> Unit) {
    val text = LocalGadgetText.current
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick), Alignment.Center) {
        Icon(icon, label, Modifier.size(size), tint = text.color)
    }
}

/** The apps opened most lately, so the row keeps itself up to date. */
@Composable
private fun AppsFace(home: HomeScope, w: Int, onHold: (Rect) -> Unit) {
    val launcher = LocalLauncher.current
    val usage by launcher.usage.flow.collectAsStateWithLifecycle()
    val count = (w.coerceAtLeast(1) * 1).coerceIn(2, 6)
    val apps = remember(usage, home.apps, home.settings.hidden, home.settings.privateApps) {
        val now = System.currentTimeMillis()
        val visible = home.apps.values.filter { it.key !in home.settings.hidden && it.key !in home.settings.privateApps && !it.isWork }
        val used = visible.filter { usage.score(it.key, now) > 0 }.sortedByDescending { usage.score(it.key, now) }
        (used + visible.sortedBy { it.label.lowercase() }).distinctBy { it.key }.take(count)
    }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        apps.forEach { app ->
            val key: AppKey = app.key
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                val size = minOf(maxWidth - 8.dp, maxHeight - 4.dp, 52.dp)
                IconImage(rememberIcon(app), size, Modifier.holdable(app.label, onClick = { home.open(key, it) }, onHold = onHold), home.hasDot(key))
            }
        }
    }
}

@Composable
private fun SearchFace() {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        val text = LocalGadgetText.current
        Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = text.color)
        Spacer(Modifier.width(10.dp))
        GText("Search apps", 16.sp, alpha = 0.85f)
    }
}
