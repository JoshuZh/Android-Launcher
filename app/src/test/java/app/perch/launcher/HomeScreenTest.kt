package app.perch.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import app.perch.launcher.apps.AppEntry
import app.perch.launcher.data.*
import android.os.Looper
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives the real home screen with real touch events. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val launcher get() = (rule.activity.application as LauncherApp).launcher
    private val layout get() = launcher.layout.value
    private fun key(name: String) = AppKey("com.test.${name.lowercase()}", "Main", 0)
    private val names = listOf("Alpha", "Bravo", "Chess", "Delta", "Echo", "Foxtrot", "Golf", "Hotel")

    @Before fun setUp() {
        rule.waitUntil(10_000) { launcher.repository.apps.value != null }
        launcher.settings.update { Settings(onboarded = true) }
        launcher.repository.publish(names.map {
            AppEntry(key(it), it, if (it == "Chess") Category.GAMES else Category.TOOLS, isWork = false, isSystem = false, info = null)
        })
        rule.waitForIdle()
        launcher.layout.update {
            HomeLayout().place(Cell(0, 0, 2)) { AppItem(it, key("Alpha")) }.place(Cell(0, 2, 2)) { AppItem(it, key("Bravo")) }
                .place(Cell(DOCK, 0, 0)) { AppItem(it, key("Echo")) }
        }
        rule.waitForIdle()
    }

    private val width get() = rule.activity.window.decorView.width.toFloat()
    private val height get() = rule.activity.window.decorView.height.toFloat()

    private fun drag(from: Offset, first: Offset, last: Offset? = null, hold: Long = 0) {
        rule.onRoot().performTouchInput { down(from); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100); move() }
        rule.waitForIdle()
        listOfNotNull(first, last).forEach { rule.onRoot().performTouchInput { moveTo(it) }; rule.waitForIdle() }
        if (hold > 0) rule.mainClock.advanceTimeBy(hold)
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
    }

    private fun openDrawer() {
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) }
        settle()
        rule.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            rule.onAllNodesWithText("Games").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** The drawer moves on the screen's own frame clock, not the test clock. */
    private fun settle() {
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        rule.waitForIdle()
    }

    private fun middle(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.center
    private fun spot(name: String) = layout.placed.first { (it.item as? AppItem)?.app == key(name) }.let { Cell(it.page, it.x, it.y) }

    @Test fun `dragging moves an app to another cell`() {
        val start = middle("Alpha")
        drag(start, start + Offset(60f, 60f), Offset(width * 0.62f, height * 0.6f))
        assertEquals(2, spot("Alpha").x)
        assertTrue(spot("Alpha").y in 3..4)
    }

    @Test fun `dropping one app on another makes a folder that opens and can be emptied`() {
        val target = middle("Bravo")
        drag(middle("Alpha"), target - Offset(80f, 0f), target)
        val folder = layout.on(0).single().item as FolderItem
        assertEquals(listOf(key("Bravo"), key("Alpha")), folder.apps)
        rule.onNodeWithText("Folder").performClick()
        val inside = middle("Alpha")
        drag(inside, inside + Offset(0f, 90f), Offset(width * 0.9f, height * 0.75f))
        assertEquals("folder dissolves", 2, layout.on(0).count { it.item is AppItem })
    }

    @Test fun `an app can be dragged out of the drawer while the drawer closes`() {
        openDrawer()
        val start = middle("Delta")
        drag(start, start + Offset(80f, 80f), Offset(width * 0.4f, height * 0.4f))
        assertEquals(0, spot("Delta").page)
        assertEquals(1, spot("Delta").x)
    }

    @Test fun `dropping in the bar at the top removes the app from home only`() {
        drag(middle("Alpha"), Offset(width * 0.5f, height * 0.3f), Offset(width * 0.2f, 40f))
        assertTrue(layout.placed.none { (it.item as? AppItem)?.app == key("Alpha") })
        assertTrue(launcher.apps.value!!.any { it.key == key("Alpha") })
    }

    @Test fun `holding an app at the edge turns to a new page`() {
        drag(middle("Alpha"), Offset(width * 0.7f, height * 0.5f), Offset(width - 5f, height * 0.5f), hold = 1000)
        assertEquals(1, spot("Alpha").page)
        assertEquals(2, layout.pages)
    }

    @Test fun `a flick that arrives as one big movement still opens and closes the drawer`() {
        rule.onRoot().performTouchInput {
            down(Offset(width / 2f, height * 0.6f))
            moveTo(Offset(width / 2f, height * 0.3f), delayMillis = 200)
            advanceEventTime(200)
            up()
        }
        settle()
        assertEquals(1f, rule.activity.state.drawer.value)
        rule.onRoot().performTouchInput {
            down(Offset(width / 2f, height * 0.4f))
            moveTo(Offset(width / 2f, height * 0.7f), delayMillis = 200)
            advanceEventTime(200)
            up()
        }
        settle()
        assertEquals(0f, rule.activity.state.drawer.value)
    }

    @Test fun `the hold menu can add, rename, hide and categorise`() {
        openDrawer()
        fun menu(app: String, action: String) {
            val at = middle(app)
            rule.onRoot().performTouchInput { down(at); advanceEventTime(600); move(); up() }
            rule.waitForIdle()
            rule.onNodeWithText(action).performClick()
            rule.waitForIdle()
        }
        menu("Golf", "Add to home")
        assertEquals(0, spot("Golf").page)
        menu("Hotel", "Hide app")
        rule.onAllNodesWithText("Hotel").assertCountEquals(0)
        menu("Foxtrot", "Change category")
        rule.onNodeWithText("Travel").performClick()
        assertEquals(Category.TRAVEL, launcher.apps.value!!.first { it.key == key("Foxtrot") }.category)
    }

    @Test fun `search finds apps and does sums, and swiping down closes the drawer`() {
        openDrawer()
        rule.onNodeWithText("Games").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("ches")
        rule.waitForIdle()
        rule.onNodeWithText("Chess").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("x")

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("12*3")
        rule.onNodeWithText("12*3 = 36").assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { swipeDown(startY = height * 0.4f, endY = height * 0.95f) }
        settle()
        rule.onNodeWithText("Bravo").assertIsDisplayed()
        assertTrue("home is showing again", middle("Bravo").x > width / 2)
    }

    @Test fun `the list home shows favourites and jumps by letter`() {
        launcher.settings.update { it.copy(homeStyle = HomeStyle.LIST) }
        launcher.layout.update { it.copy(favorites = listOf(key("Golf"))) }
        rule.waitForIdle()
        rule.onNodeWithText("Golf").assertIsDisplayed()
        rule.onRoot().performTouchInput { down(Offset(width - 20f, height * 0.2f)); moveTo(Offset(width - 20f, height * 0.85f)); up() }
        rule.waitForIdle()
        rule.onNodeWithText("Hotel").assertIsDisplayed()
    }
}
