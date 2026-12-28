package app.perch.launcher.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Identifies one launchable activity for one user profile. Format: `package/class@userSerial`. */
@Serializable
@JvmInline
value class AppKey(val raw: String) {
    constructor(pkg: String, cls: String, user: Long) : this("$pkg/$cls@$user")

    val pkg: String get() = raw.substringBefore('/')
    val cls: String get() = raw.substringAfter('/').substringBeforeLast('@')
    val user: Long get() = raw.substringAfterLast('@').toLongOrNull() ?: 0L
}

@Serializable
sealed interface Item {
    val id: Long
}

@Serializable
@SerialName("app")
data class AppItem(override val id: Long, val app: AppKey) : Item

@Serializable
@SerialName("folder")
data class FolderItem(override val id: Long, val name: String, val apps: List<AppKey>) : Item

@Serializable
@SerialName("shortcut")
data class ShortcutItem(
    override val id: Long,
    val pkg: String,
    val shortcutId: String,
    val user: Long,
    val label: String,
) : Item

@Serializable
@SerialName("widget")
data class WidgetItem(override val id: Long, val widgetId: Int, val provider: String) : Item

@Serializable
@SerialName("clock")
data class ClockItem(override val id: Long) : Item

/** The dock is stored as a page of its own, one row high. */
const val DOCK = -1

@Serializable
data class Cell(val page: Int, val x: Int, val y: Int)

@Serializable
data class Placed(
    val item: Item,
    val page: Int,
    val x: Int,
    val y: Int,
    val w: Int = 1,
    val h: Int = 1,
) {
    fun overlaps(ox: Int, oy: Int, ow: Int, oh: Int) =
        x < ox + ow && ox < x + w && y < oy + oh && oy < y + h
}

/**
 * Everything on the home screen. Immutable: each operation returns a new layout, and returns `this`
 * unchanged when the request does not fit. No two placed items ever overlap.
 */
@Serializable
data class HomeLayout(
    val cols: Int = 4,
    val rows: Int = 6,
    val dockCols: Int = 5,
    val pages: Int = 1,
    val placed: List<Placed> = emptyList(),
    val favorites: List<AppKey> = emptyList(),
    val nextId: Long = 1,
    /**
     * How many grid cells an app or folder takes each way on a home page. 2 is the fine grid: cells are
     * half as big, so icons can sit between the usual spots and widgets resize in half steps.
     */
    val span: Int = 1,
) {
    fun colsOf(page: Int) = if (page == DOCK) dockCols else cols
    /** The size an app, folder or shortcut takes on [page]. The dock always holds one per cell. */
    fun iconSize(page: Int) = if (page == DOCK) 1 else span

    /** Turns the fine grid on or off, keeping everything where it was as closely as the new grid allows. */
    fun refine(on: Boolean): HomeLayout {
        if (on == (span == 2)) return this
        if (on) {
            return copy(
                cols = cols * 2, rows = rows * 2, span = 2,
                placed = placed.map { if (it.page == DOCK) it else it.copy(x = it.x * 2, y = it.y * 2, w = it.w * 2, h = it.h * 2) },
            )
        }
        var next = copy(cols = (cols / 2).coerceAtLeast(1), rows = (rows / 2).coerceAtLeast(1), span = 1, placed = placed.filter { it.page == DOCK })
        val displaced = mutableListOf<Placed>()
        for (p in placed.filter { it.page != DOCK }) {
            val q = p.copy(x = p.x / 2, y = p.y / 2, w = ((p.w + 1) / 2).coerceIn(1, next.cols), h = ((p.h + 1) / 2).coerceIn(1, next.rows))
            if (next.fits(q.page, q.x, q.y, q.w, q.h)) next = next.copy(placed = next.placed + q) else displaced += q
        }
        for (p in displaced) {
            val spot = (p.page until next.pages).firstNotNullOfOrNull { next.firstFree(it, p.w, p.h) } ?: Cell(next.pages, 0, 0)
            next = next.copy(placed = next.placed + p.copy(page = spot.page, x = spot.x, y = spot.y), pages = maxOf(next.pages, spot.page + 1))
        }
        return next
    }
    fun rowsOf(page: Int) = if (page == DOCK) 1 else rows
    fun on(page: Int) = placed.filter { it.page == page }
    fun find(id: Long) = placed.firstOrNull { it.item.id == id }
    fun folder(id: Long) = find(id)?.item as? FolderItem

    fun fits(page: Int, x: Int, y: Int, w: Int, h: Int, ignore: Long? = null) =
        x >= 0 && y >= 0 && x + w <= colsOf(page) && y + h <= rowsOf(page) &&
            placed.none { it.page == page && it.item.id != ignore && it.overlaps(x, y, w, h) }

    fun firstFree(page: Int, w: Int, h: Int): Cell? {
        for (y in 0..rowsOf(page) - h) for (x in 0..colsOf(page) - w) {
            if (fits(page, x, y, w, h)) return Cell(page, x, y)
        }
        return null
    }

    /** Puts a new item at an exact cell. */
    fun place(cell: Cell, w: Int = 1, h: Int = 1, make: (Long) -> Item): HomeLayout {
        if (!fits(cell.page, cell.x, cell.y, w, h)) return this
        return copy(
            placed = placed + Placed(make(nextId), cell.page, cell.x, cell.y, w, h),
            nextId = nextId + 1,
            pages = maxOf(pages, cell.page + 1),
        )
    }

    /** Puts a new item in the first gap from [fromPage] on, adding a page when all are full. */
    fun add(fromPage: Int = 0, w: Int = 1, h: Int = 1, make: (Long) -> Item): HomeLayout {
        val width = w.coerceIn(1, cols)
        val height = h.coerceIn(1, rows)
        val cell = (fromPage.coerceAtLeast(0) until pages).firstNotNullOfOrNull { firstFree(it, width, height) }
            ?: Cell(pages, 0, 0)
        return place(cell, width, height, make)
    }

    /** Drops an app that is not on the home screen yet. An app or folder already in the cell absorbs it. */
    fun dropApp(app: AppKey, cell: Cell): HomeLayout {
        val target = at(cell) ?: return place(cell, iconSize(cell.page), iconSize(cell.page)) { AppItem(it, app) }
        return merge(target, app) ?: this
    }

    /** Moves an item, merging apps into folders where they land on one another. */
    fun move(id: Long, cell: Cell): HomeLayout {
        val moving = find(id) ?: return this
        // Icons take the size that suits where they land: one cell in the dock, [span] cells on a page.
        val icon = moving.item is AppItem || moving.item is FolderItem || moving.item is ShortcutItem
        val w = if (icon) iconSize(cell.page) else moving.w
        val h = if (icon) iconSize(cell.page) else moving.h
        if (fits(cell.page, cell.x, cell.y, w, h, ignore = id)) {
            return copy(
                placed = placed.map { if (it.item.id == id) it.copy(page = cell.page, x = cell.x, y = cell.y, w = w, h = h) else it },
                pages = maxOf(pages, cell.page + 1),
            )
        }
        val app = (moving.item as? AppItem)?.app ?: return this
        val target = at(cell)?.takeIf { it.item.id != id } ?: return this
        return remove(id).merge(target, app) ?: this
    }

    /** Whether something dropped here would be accepted. Used for the drop highlight. */
    fun accepts(cell: Cell, w: Int, h: Int, movingId: Long?, isApp: Boolean): Boolean {
        if (fits(cell.page, cell.x, cell.y, w, h, ignore = movingId)) return true
        val target = at(cell)?.item ?: return false
        return isApp && target.id != movingId && (target is AppItem || target is FolderItem)
    }

    fun resize(id: Long, x: Int, y: Int, w: Int, h: Int): HomeLayout {
        val item = find(id) ?: return this
        if (w < 1 || h < 1 || !fits(item.page, x, y, w, h, ignore = id)) return this
        return copy(placed = placed.map { if (it.item.id == id) it.copy(x = x, y = y, w = w, h = h) else it })
    }

    fun remove(id: Long) = copy(placed = placed.filterNot { it.item.id == id })

    fun renameFolder(id: Long, name: String) = mapItem(id) { (it as? FolderItem)?.copy(name = name) ?: it }

    /** Takes an app out of a folder. A folder left with one app turns back into that app. */
    fun removeFromFolder(id: Long, app: AppKey): HomeLayout {
        val folder = folder(id) ?: return this
        return withFolderApps(folder, folder.apps - app)
    }

    fun moveOutOfFolder(id: Long, app: AppKey, cell: Cell): HomeLayout {
        if (at(cell)?.item?.id == id) return this
        val taken = removeFromFolder(id, app)
        return taken.dropApp(app, cell).takeIf { it != taken } ?: this
    }

    fun toggleFavorite(app: AppKey) =
        copy(favorites = if (app in favorites) favorites - app else favorites + app)

    fun moveFavorite(app: AppKey, by: Int): HomeLayout {
        val from = favorites.indexOf(app)
        val to = from + by
        if (from < 0 || to !in favorites.indices) return this
        return copy(favorites = favorites.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Drops every app and shortcut that [gone] matches, including those inside folders. */
    fun prune(gone: (pkg: String, user: Long, app: AppKey?) -> Boolean): HomeLayout {
        val lost = { app: AppKey -> gone(app.pkg, app.user, app) }
        var next = copy(
            favorites = favorites.filterNot(lost),
            placed = placed.filterNot { p ->
                when (val item = p.item) {
                    is AppItem -> lost(item.app)
                    is ShortcutItem -> gone(item.pkg, item.user, null)
                    else -> false
                }
            },
        )
        next.placed.mapNotNull { it.item as? FolderItem }.forEach { folder ->
            val left = folder.apps.filterNot(lost)
            if (left.size != folder.apps.size) next = next.withFolderApps(folder, left)
        }
        return next
    }

    /** Changes the grid size. Items that no longer fit move to the nearest page with room. */
    fun regrid(cols: Int = this.cols, rows: Int = this.rows, dockCols: Int = this.dockCols): HomeLayout {
        var next = copy(cols = cols, rows = rows, dockCols = dockCols, placed = emptyList())
        val displaced = mutableListOf<Placed>()
        for (p in placed) {
            val w = p.w.coerceAtMost(cols)
            val h = p.h.coerceAtMost(rows)
            if (next.fits(p.page, p.x, p.y, w, h)) {
                next = next.copy(placed = next.placed + p.copy(w = w, h = h))
            } else {
                displaced += p.copy(w = w, h = h)
            }
        }
        for (p in displaced) {
            val start = p.page.coerceAtLeast(0)
            val spot = (start until next.pages).firstNotNullOfOrNull { next.firstFree(it, p.w, p.h) }
                ?: Cell(next.pages, 0, 0)
            next = next.copy(
                placed = next.placed + p.copy(page = spot.page, x = spot.x, y = spot.y),
                pages = maxOf(next.pages, spot.page + 1),
            )
        }
        return next
    }

    /** Removes empty pages and closes the gaps they leave. Always keeps one page. */
    fun trimPages(): HomeLayout {
        val used = placed.map { it.page }.filter { it >= 0 }.distinct().sorted()
        return copy(
            pages = used.size.coerceAtLeast(1),
            placed = placed.map { if (it.page >= 0) it.copy(page = used.indexOf(it.page)) else it },
        )
    }

    private fun at(cell: Cell) = placed.firstOrNull { it.page == cell.page && it.overlaps(cell.x, cell.y, 1, 1) }

    private fun merge(target: Placed, app: AppKey): HomeLayout? = when (val item = target.item) {
        is AppItem -> if (item.app == app) {
            this
        } else {
            copy(
                placed = placed.map {
                    if (it.item.id == item.id) it.copy(item = FolderItem(nextId, "Folder", listOf(item.app, app))) else it
                },
                nextId = nextId + 1,
            )
        }
        is FolderItem -> mapItem(item.id) { item.copy(apps = (item.apps + app).distinct()) }
        else -> null
    }

    /** A new folder holding [apps], in the first free spot from [fromPage] on. */
    fun addFolder(fromPage: Int, name: String, apps: List<AppKey>): HomeLayout = when (apps.size) {
        0 -> this
        1 -> add(fromPage, span, span) { AppItem(it, apps.single()) }
        else -> add(fromPage, span, span) { FolderItem(it, name, apps) }
    }

    /** Sets which apps a folder holds, in order. */
    fun setFolderApps(id: Long, apps: List<AppKey>): HomeLayout = folder(id)?.let { withFolderApps(it, apps) } ?: this

    private fun withFolderApps(folder: FolderItem, apps: List<AppKey>) = when (apps.size) {
        0 -> remove(folder.id)
        1 -> mapItem(folder.id) { AppItem(folder.id, apps.single()) }
        else -> mapItem(folder.id) { folder.copy(apps = apps) }
    }

    private fun mapItem(id: Long, change: (Item) -> Item) =
        copy(placed = placed.map { if (it.item.id == id) it.copy(item = change(it.item)) else it })
}
