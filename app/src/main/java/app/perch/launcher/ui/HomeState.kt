package app.perch.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import app.perch.launcher.Launcher
import app.perch.launcher.data.AppItem
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Cell
import app.perch.launcher.data.DOCK
import app.perch.launcher.data.FolderItem
import app.perch.launcher.data.GadgetItem
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.Gesture
import app.perch.launcher.data.GestureAction
import app.perch.launcher.data.Item
import app.perch.launcher.data.ShortcutItem
import app.perch.launcher.data.WidgetItem
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What is being held or dragged, and where it came from. */
sealed interface Held {
    val app: AppKey?

    data class Placed(val item: Item) : Held {
        override val app get() = (item as? AppItem)?.app
    }

    data class FromDrawer(override val app: AppKey) : Held
    data class FromFolder(val folderId: Long, override val app: AppKey) : Held
    data class FromList(override val app: AppKey) : Held
}

data class ItemMenu(val held: Held, val anchor: Rect)

data class Drag(
    val held: Held,
    val at: Offset,
    /** Finger position within the item, so it does not jump when picked up. */
    val grab: Offset,
    val size: androidx.compose.ui.geometry.Size,
    val w: Int,
    val h: Int,
)

sealed interface DropTarget {
    data class ToCell(val cell: Cell, val accepted: Boolean, val w: Int = 1, val h: Int = 1) : DropTarget
    data object Remove : DropTarget
    data object Uninstall : DropTarget
}

enum class Sheet { HOME_MENU, WIDGETS }

/** Everything about the home screen that is on display right now but not saved. */
class HomeState(val launcher: Launcher, private val scope: CoroutineScope) {
    /** 0 is closed, 1 is open. Follows the finger during a swipe. */
    val drawer = Animatable(0f)
    /** 0 to 1. Plays when you come back from an app, so the home screen settles in gently. */
    val settle = Animatable(1f)
    /** Whether the drawer's Private tab has been unlocked. It locks again whenever the drawer closes. */
    var privateOpen by mutableStateOf(false)
    /** Asks for the screen lock, then sets [privateOpen]. Set by the home screen. */
    var onUnlockPrivate: () -> Unit = {}
    var focusSearch by mutableStateOf(false)
    var query by mutableStateOf("")

    var openFolder by mutableStateOf<Long?>(null)
    /** Where the open folder's icon sits, so the folder can grow out of it. */
    var folderFrom by mutableStateOf(Rect.Zero)
    var menu by mutableStateOf<ItemMenu?>(null)
    var sheet by mutableStateOf<Sheet?>(null)
    var resizing by mutableStateOf<Long?>(null)
    /** The Perch widget or stack being styled. */
    var editing by mutableStateOf<Long?>(null)
    var renaming by mutableStateOf<AppKey?>(null)
    /** Picking apps for a folder: a folder's id, or [NEW_FOLDER] to make one. */
    var fillingFolder by mutableStateOf<Long?>(null)
    var recategorising by mutableStateOf<AppKey?>(null)
    var browsingList by mutableStateOf(false)

    var page by mutableIntStateOf(0)
    var pageToShow by mutableStateOf<Int?>(null)

    var drag by mutableStateOf<Drag?>(null)
        private set
    private var pending: Pair<ItemMenu, Offset>? = null
    var pointer = Offset.Zero

    // Where things are on screen, in pixels. Set during layout.
    var gridBounds by mutableStateOf(Rect.Zero)
    var dockBounds by mutableStateOf(Rect.Zero)
    var dropBarBottom = 0f
    var screenWidth = 0f

    fun openDrawer(search: Boolean = false) {
        focusSearch = search
        pulledTo = null
        scope.launch { drawer.animateTo(1f, spring(stiffness = 500f)) }
    }

    fun playSettle() {
        scope.launch {
            settle.snapTo(0f)
            settle.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 260f))
        }
    }

    fun closeDrawer() {
        pulledTo = null
        privateOpen = false
        scope.launch {
            drawer.animateTo(0f, spring(stiffness = 500f))
            query = ""
            focusSearch = false
        }
    }

    /**
     * Where the finger has pulled the drawer to, or null when it isn't being pulled. Kept apart from
     * [drawer], which catches up on the next frame: a quick flick can be over before then.
     */
    var pulledTo: Float? = null
        private set
    private var pulledFromOpen = false

    fun moveDrawer(by: Float) {
        if (pulledTo == null) pulledFromOpen = drawer.targetValue > 0.5f
        val to = ((pulledTo ?: drawer.value) + by).coerceIn(0f, 1f)
        pulledTo = to
        scope.launch { drawer.snapTo(to) }
    }

    /** Finishes a swipe. [velocity] is in pixels a second, negative upwards. */
    fun settleDrawer(velocity: Float) {
        val at = pulledTo ?: return
        pulledTo = null
        val open = when {
            velocity < -FLING -> true
            velocity > FLING -> false
            pulledFromOpen -> at > 0.85f
            else -> at > 0.15f
        }
        if (open) openDrawer(focusSearch || launcher.settings.value.drawerKeyboard) else closeDrawer()
    }

    /** Handles Back and the Home button. Returns true if there was something to close. */
    fun closeTop(): Boolean {
        when {
            menu != null -> menu = null
            editing != null -> editing = null
            resizing != null -> resizing = null
            sheet != null -> sheet = null
            openFolder != null -> openFolder = null
            drawer.value > 0f && query.isNotEmpty() -> query = ""
            drawer.targetValue > 0f || drawer.value > 0f -> closeDrawer()
            browsingList -> browsingList = false
            page != 0 -> pageToShow = 0
            else -> return false
        }
        return true
    }

    fun goHome() {
        val nothingOpen = menu == null && resizing == null && editing == null && sheet == null && openFolder == null &&
            drawer.value == 0f && !browsingList
        cancelDrag()
        menu = null
        resizing = null
        editing = null
        sheet = null
        openFolder = null
        renaming = null
        recategorising = null
        browsingList = false
        closeDrawer()
        if (nothingOpen) pageToShow = 0
    }

    /** Runs a gesture. [toSettings] opens Perch settings. */
    fun run(gesture: Gesture, toSettings: () -> Unit) {
        val system = launcher.system
        when (gesture.action) {
            GestureAction.NONE -> Unit
            GestureAction.DRAWER -> openDrawer()
            GestureAction.SEARCH -> openDrawer(search = true)
            GestureAction.NOTIFICATIONS -> if (!system.openNotifications()) needsService()
            GestureAction.LOCK -> if (!system.lockScreen()) needsService()
            GestureAction.SETTINGS -> toSettings()
            GestureAction.APP -> gesture.app?.let { if (system.open(it)) launcher.opened(it) }
        }
    }

    private fun needsService() =
        launcher.system.say("Turn on Perch gestures in Perch settings to use this")

    // region Holding and dragging

    fun hold(held: Held, bounds: Rect) {
        if (drag != null) return
        val opened = ItemMenu(held, bounds)
        menu = opened
        pending = opened to pointer
    }

    /** Called for each finger movement. Returns true once the movement belongs to a drag. */
    fun fingerMoved(to: Offset, slop: Float): Boolean {
        pointer = to
        drag?.let {
            drag = it.copy(at = to)
            return true
        }
        val (opened, from) = pending ?: return false
        if ((to - from).getDistance() > slop) startDrag(opened, to)
        return true
    }

    fun fingerLifted() {
        pending = null
        if (drag != null) drop()
    }

    fun cancelDrag() {
        pending = null
        drag = null
    }

    private fun startDrag(from: ItemMenu, at: Offset) {
        if (from.held is Held.FromList) return
        val placed = (from.held as? Held.Placed)?.let { launcher.layout.value.find(it.item.id) }
        menu = null
        openFolder = null
        pending = null
        scope.launch { drawer.snapTo(0f) }
        query = ""
        drag = Drag(from.held, at, at - from.anchor.topLeft, from.anchor.size, placed?.w ?: 1, placed?.h ?: 1)
    }

    val canUninstall: Boolean
        get() = drag?.held?.app?.let { key -> launcher.apps.value?.firstOrNull { it.key == key }?.isSystem == false } ?: false

    fun dropTarget(): DropTarget? {
        val now = drag ?: return null
        if (now.at.y < dropBarBottom) {
            return if (canUninstall && now.at.x > screenWidth / 2) DropTarget.Uninstall else DropTarget.Remove
        }
        val layout = launcher.layout.value
        // Apps, folders and shortcuts are icons: one cell in the dock, layout.span cells each way on a page.
        val icon = when (val held = now.held) {
            is Held.Placed -> held.item is AppItem || held.item is FolderItem || held.item is ShortcutItem
            else -> true
        }
        val inDock = icon && dockBounds.contains(now.at)
        val w = if (icon) layout.iconSize(if (inDock) DOCK else page) else now.w
        val h = if (icon) layout.iconSize(if (inDock) DOCK else page) else now.h
        val cell = when {
            inDock -> cellAt(now.at, dockBounds, DOCK, layout.dockCols, 1)
            w == 1 && h == 1 -> cellAt(now.at, gridBounds, page, layout.cols, layout.rows)
            else -> {
                val cellW = gridBounds.width / layout.cols
                val cellH = gridBounds.height / layout.rows
                // Icons are centred on the finger; widgets keep the spot where they were picked up.
                val corner = if (icon) now.at - gridBounds.topLeft - Offset(cellW * w / 2f, cellH * h / 2f) else now.at - now.grab - gridBounds.topLeft
                Cell(
                    page,
                    (corner.x / cellW).roundToInt().coerceIn(0, layout.cols - w),
                    (corner.y / cellH).roundToInt().coerceIn(0, layout.rows - h),
                )
            }
        }
        val movingId = (now.held as? Held.Placed)?.item?.id
        return DropTarget.ToCell(cell, layout.accepts(cell, w, h, movingId, now.held.app != null), w, h)
    }

    private fun cellAt(at: Offset, bounds: Rect, page: Int, cols: Int, rows: Int) = Cell(
        page,
        floor((at.x - bounds.left) / (bounds.width / cols)).toInt().coerceIn(0, cols - 1),
        floor((at.y - bounds.top) / (bounds.height / rows)).toInt().coerceIn(0, rows - 1),
    )

    private fun drop() {
        val held = drag?.held ?: return
        val target = dropTarget()
        drag = null
        when (target) {
            DropTarget.Remove -> remove(held)
            DropTarget.Uninstall -> held.app?.let(launcher.system::uninstall)
            is DropTarget.ToCell -> launcher.layout.update { layout ->
                when (held) {
                    is Held.Placed -> layout.move(held.item.id, target.cell)
                    is Held.FromDrawer, is Held.FromList -> layout.dropApp(held.app!!, target.cell)
                    is Held.FromFolder -> layout.moveOutOfFolder(held.folderId, held.app, target.cell)
                }
            }
            null -> Unit
        }
        launcher.layout.update { it.trimPages() }
    }

    // endregion

    fun remove(held: Held) {
        when (held) {
            is Held.Placed -> launcher.layout.update { it.remove(held.item.id).trimPages() }
            is Held.FromFolder -> launcher.layout.update { it.removeFromFolder(held.folderId, held.app) }
            is Held.FromList -> launcher.layout.update { it.toggleFavorite(held.app) }
            is Held.FromDrawer -> Unit
        }
        if (held is Held.Placed && held.item is WidgetItem) launcher.forgetUnusedWidgets()
    }

    fun titleOf(item: Item): String = when (item) {
        is AppItem -> launcher.apps.value?.firstOrNull { it.key == item.app }?.label.orEmpty()
        is FolderItem -> item.name
        is ShortcutItem -> item.label
        is WidgetItem -> launcher.widgets.label(item.widgetId) ?: "Widget"
        is GadgetItem -> item.kind.label
        is StackItem -> "Smart stack"
        else -> "Clock"
    }

    private companion object {
        const val FLING = 900f
    }
}

const val NEW_FOLDER = -1L
