package app.perch.launcher

import app.perch.launcher.data.AppItem
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Cell
import app.perch.launcher.data.DOCK
import app.perch.launcher.data.HomeLayout
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.StarterStack
import org.junit.Assert.assertEquals
import org.junit.Test

class FineGridTest {
    private fun app(n: Int) = AppKey("com.test.a$n", "Main", 0)

    private val normal = HomeLayout()
        .place(Cell(0, 0, 0), 4, 2) { StackItem(it, StarterStack) }
        .place(Cell(0, 1, 3)) { AppItem(it, app(1)) }
        .place(Cell(DOCK, 0, 0)) { AppItem(it, app(2)) }

    @Test fun doublesEverythingOnPagesButNotTheDock() {
        val fine = normal.refine(true)
        assertEquals(8, fine.cols)
        assertEquals(12, fine.rows)
        assertEquals(2, fine.span)
        val stack = fine.placed.first { it.item is StackItem }
        assertEquals(listOf(0, 0, 8, 4), listOf(stack.x, stack.y, stack.w, stack.h))
        val icon = fine.placed.first { (it.item as? AppItem)?.app == app(1) }
        assertEquals(listOf(2, 6, 2, 2), listOf(icon.x, icon.y, icon.w, icon.h))
        val docked = fine.placed.first { it.page == DOCK }
        assertEquals(listOf(0, 0, 1, 1), listOf(docked.x, docked.y, docked.w, docked.h))
    }

    @Test fun roundTripsBackToTheNormalGrid() {
        val back = normal.refine(true).refine(false)
        assertEquals(normal.copy(placed = emptyList()), back.copy(placed = emptyList()))
        assertEquals(normal.placed.sortedBy { it.item.id }, back.placed.sortedBy { it.item.id })
    }

    @Test fun iconsCanSitBetweenTheUsualSpots() {
        val fine = normal.refine(true)
        val id = fine.placed.first { (it.item as? AppItem)?.app == app(1) }.item.id
        val moved = fine.move(id, Cell(0, 3, 7)).find(id)!!
        assertEquals(listOf(3, 7, 2, 2), listOf(moved.x, moved.y, moved.w, moved.h))
    }

    @Test fun iconsShrinkIntoTheDockAndGrowBackOut() {
        val fine = normal.refine(true)
        val id = fine.placed.first { (it.item as? AppItem)?.app == app(1) }.item.id
        val docked = fine.move(id, Cell(DOCK, 2, 0))
        assertEquals(1, docked.find(id)!!.w)
        assertEquals(2, docked.move(id, Cell(0, 4, 8)).find(id)!!.w)
    }

    @Test fun newAppsTakeTheIconSize() {
        val fine = normal.refine(true)
        val added = fine.dropApp(app(3), Cell(0, 5, 9)).placed.first { (it.item as? AppItem)?.app == app(3) }
        assertEquals(2, added.w)
    }
}
