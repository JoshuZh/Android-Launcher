package app.perch.launcher.apps

import android.database.sqlite.SQLiteDatabase
import app.perch.launcher.data.AppItem
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Cell
import app.perch.launcher.data.DOCK
import app.perch.launcher.data.FolderItem
import app.perch.launcher.data.HomeLayout
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** One item from a launcher backup's home screen table: an app, folder, shortcut or widget, and where it sat. */
data class NovaRow(
    val id: Long,
    val title: String?,
    val intent: String?,
    val container: Long,
    val screen: Long,
    /** Cells and sizes can be fractions: Nova's subgrid puts items on half cells. */
    val x: Double,
    val y: Double,
    val w: Double = 1.0,
    val h: Double = 1.0,
    val type: Int = 0,
    val rank: Int = 0,
)

/** What an import brought across, for the message afterwards. */
data class NovaImport(
    val layout: HomeLayout,
    val apps: Int,
    val folders: Int,
    val pages: Int,
    val widgets: Int,
    val missing: Int,
)

/**
 * Reads a Nova Launcher backup (.novabackup) and rebuilds its home screen pages, dock and folders in Perch.
 *
 * Nova doesn't document its backup. It's a zip that holds an Android launcher database, with the same home
 * screen table that Android's own launcher uses: each row has a container (the home screen, the dock or a
 * folder), a page, a cell and a size. So this looks inside the zip for any SQLite database with that table,
 * and doesn't depend on file names that could change between Nova versions. Widgets can't be brought across:
 * Android only lets the launcher that added a widget show it, so they have to be added again.
 */
object NovaBackup {
    const val DESKTOP = -100L
    const val HOTSEAT = -101L
    private const val APP = 0
    private const val SHORTCUT = 1
    private const val FOLDER = 2
    private const val WIDGET = 4
    private const val CUSTOM_WIDGET = 5
    private const val NOVA = "com.teslacoilsw.launcher"
    private val SQLITE = "SQLite format 3\u0000".toByteArray()

    /** The home screen rows in a backup, or null when it holds no launcher database. */
    fun read(input: InputStream, scratch: File): List<NovaRow>? {
        scratch.mkdirs()
        val bytes = input.readBytes()
        // A bare database works too, in case someone sends the file inside the backup.
        if (bytes.startsWith(SQLITE)) return rowsFrom(bytes, scratch)
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val data = zip.readBytes()
                if (data.startsWith(SQLITE)) rowsFrom(data, scratch)?.takeIf { it.isNotEmpty() }?.let { return it }
            }
        }
        return null
    }

    private fun ByteArray.startsWith(prefix: ByteArray) = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun rowsFrom(data: ByteArray, scratch: File): List<NovaRow>? {
        val file = File(scratch, "nova-import.db")
        File(scratch, "nova-import.db-journal").delete()
        file.writeBytes(data)
        return try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db -> rowsFrom(db) }
        } catch (e: Exception) {
            null
        } finally {
            file.delete()
        }
    }

    private fun rowsFrom(db: SQLiteDatabase): List<NovaRow>? {
        val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        // Android's own name first, then any table laid out like it.
        val table = (listOf("favorites") + tables).distinct().firstOrNull { name ->
            name in tables && columns(db, name).let { "container" in it && "cellX" in it && "cellY" in it }
        } ?: return null
        return db.rawQuery("SELECT * FROM \"$table\"", null).use { c ->
            fun col(name: String) = c.getColumnIndex(name)
            val id = col("_id")
            val title = col("title")
            val intent = col("intent")
            val container = col("container")
            val screen = col("screen")
            val x = col("cellX")
            val y = col("cellY")
            val w = col("spanX")
            val h = col("spanY")
            val type = col("itemType")
            val rank = col("rank")
            fun long(i: Int, or: Long) = if (i >= 0 && !c.isNull(i)) c.getLong(i) else or
            fun int(i: Int, or: Int) = if (i >= 0 && !c.isNull(i)) c.getInt(i) else or
            fun num(i: Int, or: Double) = if (i >= 0 && !c.isNull(i)) c.getDouble(i) else or
            fun text(i: Int) = if (i >= 0 && !c.isNull(i)) c.getString(i) else null
            buildList {
                while (c.moveToNext()) {
                    // Rows with no container hold Nova's own grid settings, not an item.
                    if (container >= 0 && c.isNull(container)) continue
                    add(
                        NovaRow(
                            id = long(id, c.position.toLong()), title = text(title), intent = text(intent),
                            container = long(container, DESKTOP), screen = long(screen, 0), x = num(x, 0.0), y = num(y, 0.0),
                            w = num(w, 1.0), h = num(h, 1.0), type = int(type, APP), rank = int(rank, 0),
                        ),
                    )
                }
            }
        }
    }

    private fun columns(db: SQLiteDatabase, table: String) = db.rawQuery("PRAGMA table_info(\"$table\")", null).use { c ->
        buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
    }

    /**
     * The app an intent opens: its package, and its activity class when the intent names one.
     * Launcher intents look like `#Intent;action=...;component=com.whatsapp/.Main;end`.
     */
    fun component(intent: String?): Pair<String, String?>? {
        if (intent.isNullOrBlank()) return null
        fun field(name: String) = Regex("(?:^|;)$name=([^;]+)").find(intent)?.groupValues?.get(1)
        field("component")?.let { comp ->
            val pkg = comp.substringBefore('/')
            val cls = comp.substringAfter('/', "").takeIf { it.isNotEmpty() }?.let { if (it.startsWith(".")) pkg + it else it }
            if (pkg.isNotEmpty()) return pkg to cls
        }
        return field("package")?.let { it to null }
    }

    /**
     * Builds a Perch home screen from the rows, on [base]'s grid. Each item keeps its page and lands as close
     * to its old spot as the grid allows, scaled from Nova's grid to Perch's. [resolve] finds the installed app
     * for a package and class; apps that aren't installed any more are left out.
     */
    fun toLayout(rows: List<NovaRow>, base: HomeLayout, resolve: (String, String?) -> AppKey?): NovaImport {
        // Nova's grid size isn't in the table, so take it from how far the items reach, and never less than a phone's usual grid.
        val desktop = rows.filter { it.container == DESKTOP }
        val srcCols = maxOf(4, kotlin.math.ceil(desktop.maxOfOrNull { it.x + it.w } ?: 4.0).toInt())
        val srcRows = maxOf(5, kotlin.math.ceil(desktop.maxOfOrNull { it.y + it.h } ?: 5.0).toInt())
        // Perch takes on Nova's grid, so everything lands where it was. Items on half cells need Perch's finer grid.
        val halves = desktop.any { listOf(it.x, it.y, it.w, it.h).any { v -> v != kotlin.math.floor(v) } }
        val span = if (halves || base.span == 2) 2 else 1
        val cols = srcCols.coerceIn(3, 7) * span
        val gridRows = srcRows.coerceIn(4, 9) * span
        var layout = HomeLayout(cols = cols, rows = gridRows, dockCols = base.dockCols, span = span, nextId = base.nextId)
        var missing = 0
        fun app(row: NovaRow): AppKey? {
            val (pkg, cls) = component(row.intent) ?: return null.also { missing++ }
            // Nova's own settings shortcut means nothing in Perch.
            if (pkg == NOVA) return null
            return resolve(pkg, cls).also { if (it == null) missing++ }
        }
        fun inFolder(folder: NovaRow) = rows.filter { it.container == folder.id && it.type != FOLDER }
            .sortedWith(compareBy({ it.rank }, { it.y }, { it.x }))
            .mapNotNull { if (it.type == APP || it.type == SHORTCUT) app(it) else null }
            .distinct()
        val widgets = rows.count { (it.type == WIDGET || it.type == CUSTOM_WIDGET) && (it.container == DESKTOP || it.container == HOTSEAT) }

        val pageOf = desktop.filter { it.type == APP || it.type == SHORTCUT || it.type == FOLDER }
            .map { it.screen }.distinct().sorted().withIndex().associate { (i, s) -> s to i }
        var apps = 0
        var folders = 0
        val icon = span

        fun put(page: Int, x: Double, y: Double, make: (Long) -> app.perch.launcher.data.Item) {
            val wantX = kotlin.math.round(x * cols / srcCols).toInt().coerceIn(0, cols - icon)
            val wantY = kotlin.math.round(y * gridRows / srcRows).toInt().coerceIn(0, gridRows - icon)
            val cell = Cell(page, wantX, wantY).takeIf { layout.fits(page, wantX, wantY, icon, icon) }
                ?: (page until maxOf(layout.pages, page + 1)).firstNotNullOfOrNull { layout.firstFree(it, icon, icon) }
                ?: Cell(maxOf(layout.pages, page + 1), 0, 0)
            layout = layout.place(cell, icon, icon, make)
        }

        for (row in desktop.sortedWith(compareBy({ it.screen }, { it.y }, { it.x }))) {
            val page = pageOf[row.screen] ?: continue
            when (row.type) {
                APP, SHORTCUT -> app(row)?.let { key -> put(page, row.x, row.y) { AppItem(it, key) }; apps++ }
                FOLDER -> {
                    val inside = inFolder(row)
                    when (inside.size) {
                        0 -> Unit
                        1 -> { put(page, row.x, row.y) { AppItem(it, inside.single()) }; apps++ }
                        else -> { put(page, row.x, row.y) { FolderItem(it, row.title?.takeIf { t -> t.isNotBlank() } ?: "Folder", inside) }; folders++; apps += inside.size }
                    }
                }
            }
        }

        // The dock, in its old order. Older launchers keep the dock's order in the page number, newer ones in the column.
        val dock = rows.filter { it.container == HOTSEAT && it.type in listOf(APP, SHORTCUT, FOLDER) }
            .sortedWith(compareBy({ it.x }, { it.screen }))
        if (dock.isNotEmpty()) layout = layout.copy(dockCols = dock.size.coerceIn(4, 6))
        var slot = 0
        for (row in dock) {
            val item: ((Long) -> app.perch.launcher.data.Item)? = if (row.type == FOLDER) {
                val inside = inFolder(row)
                val name = row.title?.takeIf { t -> t.isNotBlank() } ?: "Folder"
                when (inside.size) {
                    0 -> null
                    1 -> fun(id: Long): app.perch.launcher.data.Item = AppItem(id, inside.single())
                    else -> {
                        folders++
                        fun(id: Long): app.perch.launcher.data.Item = FolderItem(id, name, inside)
                    }
                }
            } else {
                app(row)?.let { key -> fun(id: Long): app.perch.launcher.data.Item = AppItem(id, key) }
            }
            if (item == null) continue
            apps++
            // A dock fuller than Perch's goes onto the first page.
            layout = if (slot < layout.dockCols) layout.place(Cell(DOCK, slot, 0), 1, 1, item) else layout.add(0, icon, icon, item)
            slot++
        }
        return NovaImport(layout, apps, folders, maxOf(1, layout.pages), widgets, missing)
    }
}
