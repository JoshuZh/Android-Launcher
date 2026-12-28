package app.perch.launcher

import app.perch.launcher.data.*
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private fun app(n: Int) = AppKey("app$n", "Main", 0)
    private fun HomeLayout.at(page: Int, x: Int, y: Int) = placed.firstOrNull { it.page == page && it.overlaps(x, y, 1, 1) }?.item
    private fun HomeLayout.allApps() = placed.flatMap {
        when (val i = it.item) {
            is AppItem -> listOf(i.app)
            is FolderItem -> i.apps
            else -> emptyList()
        }
    }

    private fun HomeLayout.check() = apply {
        placed.forEach { a ->
            assertTrue("$a outside the grid", a.x >= 0 && a.y >= 0 && a.x + a.w <= colsOf(a.page) && a.y + a.h <= rowsOf(a.page))
            assertTrue("$a on a missing page", a.page < pages)
            assertTrue("$a overlaps", placed.none { b -> b.item.id != a.item.id && b.page == a.page && b.overlaps(a.x, a.y, a.w, a.h) })
        }
        assertEquals("ids are unique", placed.size, placed.map { it.item.id }.toSet().size)
    }

    @Test fun `app key survives odd names`() {
        val key = AppKey("com.a", "com.a.Main\$Alias", 10)
        assertEquals(listOf("com.a", "com.a.Main\$Alias", 10L), listOf(key.pkg, key.cls, key.user))
    }

    @Test fun `adding to a full page starts a new one`() {
        var layout = HomeLayout(cols = 2, rows = 2)
        repeat(5) { n -> layout = layout.add { AppItem(it, app(n)) } }
        assertEquals(2, layout.check().pages)
        assertEquals(app(4), (layout.at(1, 0, 0) as AppItem).app)
    }

    @Test fun `dropping an app on another makes a folder and a third joins it`() {
        val layout = HomeLayout().place(Cell(0, 0, 0)) { AppItem(it, app(1)) }.place(Cell(0, 1, 0)) { AppItem(it, app(2)) }
        val merged = layout.move(layout.at(0, 0, 0)!!.id, Cell(0, 1, 0)).check()
        assertEquals(listOf(app(2), app(1)), (merged.at(0, 1, 0) as FolderItem).apps)
        assertNull(merged.at(0, 0, 0))
        assertEquals(3, (merged.dropApp(app(3), Cell(0, 1, 0)).check().at(0, 1, 0) as FolderItem).apps.size)
    }

    @Test fun `dropping an item where it already is changes nothing`() {
        val layout = HomeLayout().place(Cell(0, 0, 0)) { AppItem(it, app(1)) }
        assertEquals(layout, layout.move(1, Cell(0, 0, 0)))
        assertEquals(layout, layout.dropApp(app(1), Cell(0, 0, 0)))
    }

    @Test fun `an app dropped on a widget goes back`() {
        val layout = HomeLayout().place(Cell(0, 0, 0), 4, 2) { WidgetItem(it, 9, "p") }.place(Cell(0, 0, 3)) { AppItem(it, app(1)) }
        assertEquals(layout, layout.move(2, Cell(0, 1, 1)))
        assertTrue(!layout.accepts(Cell(0, 1, 1), 1, 1, 2, true))
    }

    @Test fun `a widget can shift over its own cells but not off the grid`() {
        val layout = HomeLayout().place(Cell(0, 0, 0), 2, 2) { WidgetItem(it, 9, "p") }
        assertEquals(1, layout.move(1, Cell(0, 1, 1)).find(1)!!.x)
        assertEquals(layout, layout.move(1, Cell(0, 3, 0)))
        assertEquals(layout, layout.move(1, Cell(DOCK, 0, 0)))
    }

    @Test fun `resizing stops at neighbours`() {
        val layout = HomeLayout().place(Cell(0, 0, 0), 2, 2) { WidgetItem(it, 9, "p") }.place(Cell(0, 3, 0)) { AppItem(it, app(1)) }
        assertEquals(3, layout.resize(1, 0, 0, 3, 2).find(1)!!.w)
        assertEquals(layout, layout.resize(1, 0, 0, 4, 2))
        assertEquals(layout, layout.resize(1, 0, 0, 0, 2))
    }

    @Test fun `a folder with one app left becomes that app`() {
        val layout = HomeLayout().place(Cell(0, 0, 0)) { FolderItem(it, "F", listOf(app(1), app(2))) }
        val out = layout.moveOutOfFolder(1, app(1), Cell(0, 2, 2)).check()
        assertEquals(app(2), (out.at(0, 0, 0) as AppItem).app)
        assertEquals(app(1), (out.at(0, 2, 2) as AppItem).app)
    }

    @Test fun `an app dragged out of a folder onto a widget stays in the folder`() {
        val layout = HomeLayout().place(Cell(0, 0, 0)) { FolderItem(it, "F", listOf(app(1), app(2))) }
            .place(Cell(0, 0, 2), 4, 2) { WidgetItem(it, 9, "p") }
        assertEquals(layout, layout.moveOutOfFolder(1, app(1), Cell(0, 1, 2)))
        assertEquals(layout, layout.moveOutOfFolder(1, app(1), Cell(0, 0, 0)))
    }

    @Test fun `uninstalling removes the app everywhere`() {
        val layout = HomeLayout(favorites = listOf(app(1), app(2)))
            .place(Cell(0, 0, 0)) { AppItem(it, app(1)) }
            .place(Cell(0, 1, 0)) { FolderItem(it, "F", listOf(app(1), app(2))) }
            .place(Cell(0, 2, 0)) { ShortcutItem(it, "app1", "s", 0, "S") }
        val left = layout.prune { pkg, _, _ -> pkg == "app1" }.check()
        assertEquals(listOf(app(2)), left.allApps())
        assertEquals(listOf(app(2)), left.favorites)
        assertEquals(1, left.placed.size)
    }

    @Test fun `trimming closes gaps between pages and keeps one`() {
        val layout = HomeLayout(pages = 4).place(Cell(2, 0, 0)) { AppItem(it, app(1)) }.place(Cell(DOCK, 0, 0)) { AppItem(it, app(2)) }
        val trimmed = layout.trimPages().check()
        assertEquals(1, trimmed.pages)
        assertEquals(app(1), (trimmed.at(0, 0, 0) as AppItem).app)
        assertEquals(app(2), (trimmed.at(DOCK, 0, 0) as AppItem).app)
        assertEquals(1, HomeLayout().trimPages().pages)
    }

    @Test fun `random edits never lose apps or overlap items`() {
        repeat(300) { seed ->
            val random = Random(seed)
            var layout = HomeLayout().place(Cell(0, 0, 0), 4, 2) { ClockItem(it) }
            repeat(20) { n -> layout = layout.add { AppItem(it, app(n)) } }
            val apps = layout.allApps().toSet()
            repeat(60) {
                val id = layout.placed.random(random).item.id
                val page = random.nextInt(-1, layout.pages + 1)
                val cell = Cell(page, random.nextInt(layout.colsOf(page)), random.nextInt(layout.rowsOf(page)))
                layout = when (random.nextInt(5)) {
                    0 -> layout.regrid(random.nextInt(3, 8), random.nextInt(4, 10), random.nextInt(3, 8))
                    1 -> layout.folder(id)?.let { f -> layout.moveOutOfFolder(id, f.apps.random(random), cell) } ?: layout
                    2 -> layout.trimPages()
                    else -> layout.move(id, cell)
                }.check()
                assertEquals("seed $seed", apps, layout.allApps().toSet())
                assertEquals("seed $seed", apps.size, layout.allApps().size)
            }
        }
    }

    @Test fun `layout and settings survive being saved`() {
        val layout = HomeLayout(favorites = listOf(app(1)))
            .place(Cell(0, 0, 0), 4, 2) { ClockItem(it) }
            .place(Cell(0, 0, 2)) { FolderItem(it, "F", listOf(app(1), app(2))) }
            .place(Cell(0, 1, 2)) { ShortcutItem(it, "p", "s", 0, "S") }
            .place(Cell(0, 2, 2), 2, 2) { WidgetItem(it, 3, "p/c") }
        val settings = Settings(labels = mapOf(app(1) to "One"), hidden = setOf(app(2)), categories = mapOf(app(1) to Category.GAMES))
        val backup = Backup(settings = settings, layout = layout)
        assertEquals(backup, PerchJson.decodeFromString(Backup.serializer(), PerchJson.encodeToString(Backup.serializer(), backup)))
    }
}
