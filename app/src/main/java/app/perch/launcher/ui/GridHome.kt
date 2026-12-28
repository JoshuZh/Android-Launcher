package app.perch.launcher.ui

import android.app.WallpaperManager
import android.view.ViewGroup
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.PI
import kotlin.math.abs
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.perch.launcher.LocalLauncher
import app.perch.launcher.apps.AppEntry
import app.perch.launcher.data.AppItem
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Cell
import app.perch.launcher.data.ClockItem
import app.perch.launcher.data.DOCK
import app.perch.launcher.data.FolderItem
import app.perch.launcher.data.GadgetItem
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.HomeLayout
import app.perch.launcher.data.Placed
import app.perch.launcher.data.Settings
import app.perch.launcher.data.ShortcutItem
import app.perch.launcher.data.WidgetItem
import app.perch.launcher.system.NotificationDotsService
import app.perch.launcher.widgets.HoldableWidgetView
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow

/** What the home surfaces need to draw apps and respond to them. */
class HomeScope(
    val state: HomeState,
    val settings: Settings,
    val layout: HomeLayout,
    val apps: Map<AppKey, AppEntry>,
    val dots: Set<String>,
    val ink: Ink,
    val open: (AppKey, Rect) -> Unit,
    val openShortcut: (ShortcutItem, Rect) -> Unit,
    val pickIcon: (AppKey) -> Unit = {},
) {
    fun hasDot(app: AppKey) = settings.dots && NotificationDotsService.dotKey(app.pkg, app.user) in dots
}

@Composable
fun GridHome(home: HomeScope, modifier: Modifier = Modifier) {
    val state = home.state
    val dragging = state.drag != null
    // A spare page appears during a drag, so there is always somewhere new to drop things.
    val pageCount by rememberUpdatedState(home.layout.pages + if (dragging) 1 else 0)
    // With looping on, the pager runs over a long strip of repeated pages, so swiping past the last page
    // carries straight on to the first. [loops] turns a place on that strip into a real page.
    val loop = home.settings.loopPages && home.layout.pages > 1
    val loops = remember { PageLoop() }
    val pager = rememberPagerState { if (loop) PageLoop.STRIP else pageCount }
    loops.update(loop, pageCount, pager.currentPage)
    LaunchedEffect(loop) {
        val real = state.page.coerceIn(0, pageCount - 1)
        pager.scrollToPage(if (loop) PageLoop.MIDDLE + real else real)
    }

    LaunchedEffect(pager) { snapshotFlow { loops.real(pager.currentPage) }.collect { state.page = it } }
    LaunchedEffect(state.pageToShow) {
        state.pageToShow?.let {
            val real = it.coerceAtMost(pageCount - 1)
            pager.animateScrollToPage(if (loops.on) loops.near(pager.currentPage, real) else real)
            state.pageToShow = null
        }
    }
    ScrollWallpaper(home.layout.pages) { loops.real(pager.currentPage) + pager.currentPageOffsetFraction }
    DragTicks(state)

    // Holding an item against the edge of the screen turns the page.
    val edge by remember {
        derivedStateOf {
            val x = state.drag?.at?.x
            when {
                x == null -> 0
                x < state.screenWidth * 0.06f -> -1
                x > state.screenWidth * 0.94f -> 1
                else -> 0
            }
        }
    }
    LaunchedEffect(edge) {
        while (edge != 0) {
            delay(550)
            val next = pager.currentPage + edge
            if (loops.on || next in 0 until pageCount) pager.animateScrollToPage(next)
        }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val tint = LocalWallTint.current
    Column(modifier.fillMaxSize().topBarPadding().padding(horizontal = 8.dp)) {
        HorizontalPager(
            pager,
            Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp).onGloballyPositioned { state.gridBounds = it.boundsInRoot() },
            userScrollEnabled = !dragging && state.resizing == null,
            beyondViewportPageCount = 1,
        ) { slot ->
            val page = loops.real(slot)
            // Neighbouring pages sit back a little and fade as they slide, which gives paging some depth.
            CellGrid(
                home, page, home.layout.cols, home.layout.rows,
                Modifier.fillMaxSize().graphicsLayer {
                    val away = abs((pager.currentPage - slot) + pager.currentPageOffsetFraction).coerceAtMost(1f)
                    alpha = 1f - 0.35f * away
                    scaleX = 1f - 0.05f * away
                    scaleY = scaleX
                },
            )
        }
        if (home.settings.pageDots) PageDots(pageCount, loops.real(pager.currentPage), home.ink, Modifier.align(Alignment.CenterHorizontally))
        Box(
            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = (navBottom + home.settings.dockLift.dp).coerceAtLeast(0.dp)).padding(horizontal = 4.dp)
                .then(if (home.settings.dockBackground) Modifier.glass(home.ink, tint) else Modifier),
        ) {
            CellGrid(
                home, DOCK, home.layout.dockCols, 1,
                Modifier.fillMaxWidth().height(84.dp).onGloballyPositioned { state.dockBounds = it.boundsInRoot() },
            )
        }
    }
}

/**
 * A soft frosted panel. Android draws the wallpaper behind the launcher's window, so it can't be blurred
 * from here: a light tint and a fine edge give the same feel without the cost.
 */
@Composable
private fun Modifier.glass(ink: Ink, tint: Color?): Modifier {
    val shape = RoundedCornerShape(30.dp)
    val onDark = ink.shadow != null
    if (LocalLiquidGlass.current) return clip(shape).liquidGlass(shape, tint, onDark)
    val base = if (tint != null) androidx.compose.ui.graphics.lerp(Color.White, tint, 0.45f) else Color.White
    return clip(shape)
        .background(base.copy(alpha = if (onDark) 0.18f else 0.42f), shape)
        .border(0.5.dp, Color.White.copy(alpha = if (onDark) 0.22f else 0.6f), shape)
}

/** Ticks gently each time a dragged item moves over a new cell, like a detent. */
@Composable
private fun DragTicks(state: HomeState) {
    val view = LocalView.current
    LaunchedEffect(state) {
        var last: Cell? = null
        snapshotFlow { if (state.drag == null) null else (state.dropTarget() as? DropTarget.ToCell)?.cell }
            .distinctUntilChanged()
            .collect { cell ->
                // The long press already buzzed on pick-up, so only moves after that tick.
                if (cell != null && last != null) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                last = cell
            }
    }
}

/** While something is being dragged, everything else on the home screen wobbles to show it can move. */
@Composable
private fun rememberWiggle(): State<Float> {
    val wiggle = rememberInfiniteTransition(label = "wiggle")
    return wiggle.animateFloat(0f, 1f, infiniteRepeatable(tween(240, easing = LinearEasing)), label = "wiggle")
}

private fun wobble(clock: Float, seed: Long): Float {
    // Spreads neighbours out of step, so the screen shimmers rather than rocking as one.
    val phase = ((seed * 2654435761L) and 0xFFFF).toFloat() / 65536f
    return sin((clock + phase) * 2f * PI.toFloat()) * 2.8f
}

@Composable
private fun PageDots(count: Int, current: Int, ink: Ink, modifier: Modifier) {
    Row(
        modifier.height(20.dp).clearAndSetSemantics { contentDescription = "Page ${current + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (count > 1) repeat(count) { i ->
            val width by animateDpAsState(if (i == current) 16.dp else 6.dp, label = "dot")
            Box(Modifier.height(6.dp).width(width).clip(CircleShape).background(ink.color.copy(alpha = if (i == current) 0.95f else 0.45f)))
        }
    }
}

@Composable
private fun CellGrid(home: HomeScope, page: Int, cols: Int, rows: Int, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val cellW = maxWidth / cols
        val cellH = maxHeight / rows
        val unit = home.layout.iconSize(page)
        val labels = home.settings.homeLabels && (page != DOCK || home.settings.dockLabels)
        val iconSize = homeIconSize(home.settings, cellW * unit, cellH * unit, labels)
        // While something is held, faint dots mark every spot on the grid it can snap to.
        if (home.state.drag != null && page != DOCK) GridDots(cols, rows, home.ink)
        DropHighlight(home.state, page, cellW, cellH)
        val wiggle = if (home.state.drag != null) rememberWiggle() else null
        home.layout.on(page).forEach { placed ->
            key(placed.item.id) {
                val picked = (home.state.drag?.held as? Held.Placed)?.item?.id == placed.item.id
                Box(
                    Modifier.offset(cellW * placed.x, cellH * placed.y).size(cellW * placed.w, cellH * placed.h)
                        .alpha(if (picked) 0.25f else 1f)
                        .graphicsLayer { rotationZ = wiggle?.let { wobble(it.value, placed.item.id) } ?: 0f },
                ) {
                    PlacedItem(home, placed, iconSize, labels)
                }
            }
        }
    }
}

fun homeIconSize(settings: Settings, cellW: Dp, cellH: Dp, labelled: Boolean): Dp {
    val room = min(cellW - 8.dp, cellH - if (labelled) 26.dp else 8.dp)
    return min(56.dp * settings.iconScale, room).coerceAtLeast(24.dp)
}

@Composable
private fun GridDots(cols: Int, rows: Int, ink: Ink) {
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val cw = size.width / cols
        val ch = size.height / rows
        val r = 1.6.dp.toPx()
        for (y in 1 until rows) for (x in 1 until cols) {
            drawCircle(ink.color.copy(alpha = 0.35f), r, androidx.compose.ui.geometry.Offset(x * cw, y * ch))
        }
    }
}

@Composable
private fun DropHighlight(state: HomeState, page: Int, cellW: Dp, cellH: Dp) {
    val target by remember(page) {
        derivedStateOf { (state.dropTarget() as? DropTarget.ToCell)?.takeIf { it.cell.page == page } }
    }
    val drag = state.drag
    val spot = target
    if (drag == null || spot == null) return
    val color = if (spot.accepted) Color.White else Color(0xFFFF8A80)
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.offset(cellW * spot.cell.x, cellH * spot.cell.y).size(cellW * spot.w, cellH * spot.h).padding(3.dp)
            .background(color.copy(alpha = 0.18f), shape).border(1.5.dp, color.copy(alpha = 0.7f), shape),
    )
}

@Composable
private fun PlacedItem(home: HomeScope, placed: Placed, iconSize: Dp, labels: Boolean) {
    val state = home.state
    val hold = { bounds: Rect -> state.hold(Held.Placed(placed.item), bounds) }
    val fill = Modifier.fillMaxSize()
    when (val item = placed.item) {
        is AppItem -> {
            val app = home.apps[item.app]
            val icon = rememberIcon(app)
            IconCell(app?.label.orEmpty(), home.ink, { home.open(item.app, it) }, hold, fill, labels) {
                IconImage(icon, iconSize, it, home.hasDot(item.app))
            }
        }
        is FolderItem -> IconCell(item.name, home.ink, { state.folderFrom = it; state.openFolder = item.id }, hold, fill, labels) {
            FolderIcon(home, item, iconSize, it)
        }
        is ShortcutItem -> {
            val icon = rememberShortcutIcon(item)
            IconCell(item.label, home.ink, { home.openShortcut(item, it) }, hold, fill, labels) { IconImage(icon, iconSize, it) }
        }
        is ClockItem -> Clock(home.ink, hold, fill, compact = placed.h == 1)
        is WidgetItem -> WidgetView(item, hold, fill)
        is GadgetItem -> GadgetCard(home, item, placed.w, placed.h, hold, fill)
        is StackItem -> StackCard(home, item, placed.w, placed.h, hold, fill)
    }
}

@Composable
private fun FolderIcon(home: HomeScope, folder: FolderItem, size: Dp, modifier: Modifier) {
    val base = if (home.ink.shadow != null) Color.White else Color.Black
    Box(modifier.size(size).clip(CircleShape).background(base.copy(alpha = 0.22f)), Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(size * 0.04f)) {
            folder.apps.take(4).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(size * 0.04f)) {
                    row.forEach { IconImage(rememberIcon(home.apps[it]), size * 0.32f) }
                }
            }
        }
        if (folder.apps.any(home::hasDot)) {
            Box(Modifier.align(Alignment.TopEnd).padding(size * 0.08f).size(size * 0.18f).clip(CircleShape).background(Color(0xFFF6C667)))
        }
    }
}

@Composable
fun rememberNow(): Date {
    val ticks = remember {
        flow {
            while (true) {
                val now = System.currentTimeMillis()
                emit(now)
                delay(60_000 - now % 60_000)
            }
        }
    }
    val now by ticks.collectAsStateWithLifecycle(System.currentTimeMillis())
    return Date(now)
}

@Composable
fun Clock(
    ink: Ink,
    onHold: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    /** One row high: a small time and date set to the left, leaving the rest of the screen for apps and widgets. */
    compact: Boolean = false,
) {
    val context = LocalContext.current
    val system = LocalLauncher.current.system
    val now = rememberNow()
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"
    val locale = LocalConfiguration.current.locales[0]
    val time = java.text.SimpleDateFormat(pattern, locale).format(now)
    val date = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(now)
    Column(
        modifier.holdable("clock", onClick = { system.openClock() }, onHold = onHold).then(if (compact) Modifier.padding(start = 14.dp) else Modifier),
        horizontalAlignment = if (compact) Alignment.Start else alignment,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            time,
            style = if (compact) TextStyle(ink.color, 34.sp, FontWeight.Normal, lineHeight = 38.sp, letterSpacing = (-0.5).sp, shadow = ink.shadow)
            else TextStyle(ink.color, 68.sp, FontWeight.Light, lineHeight = 72.sp, letterSpacing = (-2).sp, shadow = ink.shadow),
        )
        Text(
            date,
            Modifier.clickable(interactionSource = null, indication = null, onClickLabel = "Open calendar") { system.openCalendar() },
            style = TextStyle(ink.color, if (compact) 14.sp else 16.sp, FontWeight.Medium, shadow = ink.shadow),
        )
    }
}

@Composable
private fun WidgetView(item: WidgetItem, onHold: (Rect) -> Unit, modifier: Modifier) {
    val widgets = LocalLauncher.current.widgets
    val info = remember(item.widgetId) { widgets.info(item.widgetId) }
    if (info == null) {
        Box(
            modifier.padding(6.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.35f))
                .holdable("widget", onClick = {}, onHold = onHold),
            Alignment.Center,
        ) { Text("This widget isn’t available", color = Color.White, fontSize = 13.sp) }
        return
    }
    val density = LocalDensity.current
    val bounds = remember { arrayOf(Rect.Zero) }
    val hold by rememberUpdatedState(onHold)
    BoxWithConstraints(modifier.onGloballyPositioned { bounds[0] = it.boundsInRoot() }) {
        val width = maxWidth
        val height = maxHeight
        AndroidView(
            factory = { context ->
                widgets.host.createView(context, item.widgetId, info).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    (this as HoldableWidgetView).onHold = {
                        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                        hold(bounds[0])
                    }
                }
            },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = "Widget" },
            update = { view ->
                val size = with(density) { width.roundToPx() to height.roundToPx() }
                if (view.tag != size) {
                    view.tag = size
                    widgets.reportSize(view, width.value, height.value)
                }
            },
        )
    }
}

@Composable
private fun ScrollWallpaper(pages: Int, position: () -> Float) {
    val view = LocalView.current
    LaunchedEffect(pages) {
        val wallpaper = WallpaperManager.getInstance(view.context)
        val last = (pages - 1).coerceAtLeast(1)
        wallpaper.setWallpaperOffsetSteps(1f / last, 1f)
        snapshotFlow(position).collect { at ->
            view.windowToken?.let { wallpaper.setWallpaperOffsets(it, if (pages == 1) 0.5f else (at / last).coerceIn(0f, 1f), 0.5f) }
        }
    }
}

/**
 * Maps places on the looping pager's long strip to real pages. When the number of pages changes (a spare page
 * appears while dragging), the strip is re-anchored so the page on screen stays the same.
 */
internal class PageLoop {
    var on = false
        private set
    private var count = 1
    private var origin = MIDDLE

    fun update(loop: Boolean, pages: Int, current: Int) {
        if (loop && on && pages != count) origin = current - Math.floorMod(current - origin, count)
        if (loop && !on) origin = MIDDLE
        on = loop
        count = pages.coerceAtLeast(1)
    }

    fun real(slot: Int) = if (on) Math.floorMod(slot - origin, count) else slot

    /** The place nearest [from] that shows [page], so a jump takes the short way round. */
    fun near(from: Int, page: Int): Int {
        if (!on) return page
        var d = page - real(from)
        if (d > count / 2) d -= count
        if (d < -count / 2) d += count
        return from + d
    }

    companion object {
        const val STRIP = 10_000
        const val MIDDLE = STRIP / 2
    }
}
