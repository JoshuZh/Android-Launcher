package app.perch.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import android.content.pm.ShortcutInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.ClockItem
import app.perch.launcher.data.GadgetItem
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.StarterStack
import app.perch.launcher.data.Gesture
import app.perch.launcher.data.HomeStyle
import app.perch.launcher.data.ShortcutItem
import app.perch.launcher.system.NotificationDotsService

/** What the home screen needs its activity to do. */
interface HomeActions {
    fun open(app: AppKey, from: Rect)
    fun open(shortcut: ShortcutInfo, from: Rect)
    fun addWidget(info: AppWidgetProviderInfo, w: Int, h: Int)
    fun openSettings()
    fun askToBeHome()
    fun unlockPrivate()
    /** Lets the user pick a picture to use as [app]'s icon. */
    fun pickIcon(app: AppKey)
}

@Composable
fun HomeScreen(state: HomeState, actions: HomeActions, ink: Ink, isDefaultHome: Boolean) {
    val launcher = state.launcher
    val settings by launcher.settings.flow.collectAsStateWithLifecycle()
    val layout by launcher.layout.flow.collectAsStateWithLifecycle()
    val apps by launcher.apps.collectAsStateWithLifecycle()
    val usage by launcher.usage.flow.collectAsStateWithLifecycle()
    val dots by NotificationDotsService.dots.collectAsStateWithLifecycle()

    val byKey = remember(apps) { apps.orEmpty().associateBy { it.key } }
    val visible = remember(apps, settings.hidden, settings.privateApps) {
        apps.orEmpty().filter { it.key !in settings.hidden && it.key !in settings.privateApps }
    }
    val locked = remember(apps, settings.privateApps) { apps.orEmpty().filter { it.key in settings.privateApps } }
    state.onUnlockPrivate = actions::unlockPrivate
    val openShortcut = { item: ShortcutItem, from: Rect ->
        val shortcut = launcher.pinned(item)
        if (shortcut != null) actions.open(shortcut, from) else launcher.system.say("That shortcut no longer works")
    }
    val home = HomeScope(state, settings, layout, byKey, dots, ink, actions::open, openShortcut, actions::pickIcon)

    val drawerOpen = state.drawer.targetValue > 0.5f
    var bannerDismissed by remember { mutableStateOf(false) }
    var height by remember { mutableFloatStateOf(0f) }

    // The home screen is the bottom of the stack, so Back never leaves it.
    BackHandler { state.closeTop() }

    Box(
        Modifier.fillMaxSize()
            .onSizeChanged {
                height = it.height.toFloat()
                state.screenWidth = it.width.toFloat()
            }
            .followDrags(state),
    ) {
        // Softens the home screen behind an open folder. Android 12 and later only; older phones skip it.
        val folderBlur by animateDpAsState(if (state.openFolder != null) 16.dp else 0.dp, spring(stiffness = 400f), label = "blur")
        val surface = Modifier.homeGestures(state, height, settings.swipeDown, settings.doubleTap, settings.pinch, actions::openSettings)
            .graphicsLayer {
                val open = state.drawer.value
                val settle = state.settle.value
                alpha = (1f - (open * 1.6f).coerceAtMost(1f)) * (0.35f + 0.65f * settle)
                scaleX = (1f - 0.06f * open) * (0.93f + 0.07f * settle)
                scaleY = scaleX
            }
            .blur(folderBlur)
            .hiddenFromScreenReaders(drawerOpen)
        if (settings.homeStyle == HomeStyle.GRID) GridHome(home, surface) else ListHome(home, visible, surface)

        Drawer(home, visible, locked, usage, height, Modifier.hiddenFromScreenReaders(!drawerOpen))
        val context = androidx.compose.ui.platform.LocalContext.current
        val still = remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
        ChargingGlow(settings.chargingGlow, still, showNote = !settings.ownStatusBar)
        if (settings.ownStatusBar) PerchStatusBar(if (state.drawer.value > 0.5f) Ink(MaterialTheme.colorScheme.onSurface, null) else ink, Modifier.align(Alignment.TopCenter))

        state.openFolder?.let { id -> layout.folder(id)?.let { FolderOverlay(home, it) } }
        state.resizing?.let { ResizeOverlay(home, it) }
        state.editing?.let { GadgetEditor(home, it) }
        when (state.sheet) {
            Sheet.HOME_MENU -> HomeMenuSheet(home, actions::openSettings)
            Sheet.WIDGETS -> WidgetSheet(
                home,
                addClock = {
                    launcher.layout.update { it.add(state.page, 4 * it.span, 2 * it.span, ::ClockItem) }
                    state.sheet = null
                },
                addGadget = { kind ->
                    launcher.layout.update { l ->
                        if (kind == null) l.add(state.page, 4 * l.span, 2 * l.span) { StackItem(it, StarterStack) }
                        else l.add(state.page, kind.w * l.span, kind.h * l.span) { GadgetItem(it, kind) }
                    }
                    state.sheet = null
                },
                add = { info ->
                    val (w, h) = home.spanOf(info)
                    state.sheet = null
                    actions.addWidget(info, w, h)
                },
            )
            null -> Unit
        }
        state.menu?.let { ItemMenuOverlay(home, it, actions::open) }
        state.drag?.let { DragLayer(home, it) }
        state.renaming?.let { RenameDialog(home, it) }
        state.fillingFolder?.let { id ->
            val folder = home.layout.folder(id)
            val choices = visible.sortedBy { it.label.lowercase() }
            ChooseApps(folder?.name ?: "your new folder", choices, folder?.apps.orEmpty().toSet(), onDismiss = { state.fillingFolder = null }) { picked ->
                launcher.layout.update { l ->
                    if (folder == null) l.addFolder(state.page, "Folder", picked)
                    else l.setFolderApps(id, folder.apps.filter { it in picked } + picked.filterNot { it in folder.apps })
                }
                state.fillingFolder = null
            }
        }
        state.recategorising?.let { CategoryDialog(home, it) }

        if (!settings.onboarded) {
            Welcome { style ->
                launcher.settings.update { it.copy(onboarded = true, homeStyle = style) }
                if (!isDefaultHome) actions.askToBeHome()
            }
        } else if (!isDefaultHome && !bannerDismissed && state.drawer.value == 0f && state.drag == null) {
            DefaultHomeBanner(actions::askToBeHome, { bannerDismissed = true }, Modifier.align(Alignment.TopCenter).statusBarsPadding())
        }
    }
}

/** The home screen and drawer are both always there, so only the one in use may be read out. */
private fun Modifier.hiddenFromScreenReaders(hidden: Boolean) = if (hidden) clearAndSetSemantics {} else this

/**
 * Watches every touch before the rest of the screen does. Once a held item starts to move, this takes
 * over, so the drag survives its page or the drawer going away underneath it.
 */
private fun Modifier.followDrags(state: HomeState) = pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        state.pointer = down.position
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (state.fingerMoved(change.position, viewConfiguration.touchSlop)) event.changes.forEach { it.consume() }
                if (!change.pressed) {
                    state.fingerLifted()
                    break
                }
            }
        } finally {
            state.cancelDrag()
        }
    }
}

@Composable
private fun Modifier.homeGestures(
    state: HomeState,
    height: Float,
    swipeDown: Gesture,
    doubleTap: Gesture,
    pinch: Gesture,
    toSettings: () -> Unit,
): Modifier {
    val threshold = with(LocalDensity.current) { 56.dp.toPx() }
    val onSwipeDown by rememberUpdatedState { state.run(swipeDown, toSettings) }
    val onDoubleTap by rememberUpdatedState { state.run(doubleTap, toSettings) }
    val onPinch by rememberUpdatedState { state.run(pinch, toSettings) }
    var pulled by remember { mutableFloatStateOf(0f) }
    return this
        .pointerInput(state) {
            detectTapGestures(onDoubleTap = { onDoubleTap() }, onLongPress = { state.sheet = Sheet.HOME_MENU })
        }
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var zoom = 1f
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.none { it.pressed }) break
                    if (event.changes.count { it.pressed } >= 2) {
                        zoom *= event.calculateZoom()
                        event.changes.forEach { it.consume() }
                        if (zoom < 0.75f) {
                            onPinch()
                            break
                        }
                    }
                }
            }
        }
        .draggable(
            rememberDraggableState { by ->
                if (state.pulledTo != null || by < 0) {
                    if (height > 0) state.moveDrawer(-by / height)
                } else {
                    pulled += by
                    if (pulled > threshold) {
                        pulled = Float.NEGATIVE_INFINITY // once per swipe
                        onSwipeDown()
                    }
                }
            },
            Orientation.Vertical,
            enabled = state.resizing == null,
            onDragStarted = { pulled = 0f },
            onDragStopped = { velocity -> state.settleDrawer(velocity) },
        )
}
