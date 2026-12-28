package app.perch.launcher

import app.perch.launcher.data.Backdrop
import app.perch.launcher.data.Cell
import app.perch.launcher.data.GadgetItem
import app.perch.launcher.data.GadgetKind
import app.perch.launcher.data.GadgetStyle
import app.perch.launcher.data.HomeLayout
import app.perch.launcher.data.Moment
import app.perch.launcher.data.PerchJson
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.StarterStack
import app.perch.launcher.data.restyle
import app.perch.launcher.data.setNote
import app.perch.launcher.data.setStack
import app.perch.launcher.data.smartPick
import app.perch.launcher.data.Settings
import app.perch.launcher.data.ThemePreset
import app.perch.launcher.data.withTheme
import app.perch.launcher.data.IconShape
import org.junit.Assert.assertEquals
import org.junit.Test

class GadgetsTest {
    // A stack with the battery added back in, as someone could choose in the editor.
    private val stack = listOf(GadgetKind.DATE, GadgetKind.APPS, GadgetKind.MUSIC, GadgetKind.BATTERY, GadgetKind.NOTE)

    private fun pick(hour: Int, playing: Boolean = false, battery: Int = 80, charging: Boolean = false) =
        stack[smartPick(stack, Moment(hour, playing, battery, charging))]

    @Test fun musicWinsWhilePlaying() = assertEquals(GadgetKind.MUSIC, pick(9, playing = true, charging = true))

    @Test fun batteryWhileChargingOrLow() {
        assertEquals(GadgetKind.BATTERY, pick(14, charging = true))
        assertEquals(GadgetKind.BATTERY, pick(14, battery = 12))
    }

    @Test fun followsTheDay() {
        assertEquals(GadgetKind.DATE, pick(7))
        assertEquals(GadgetKind.APPS, pick(13))
        assertEquals(GadgetKind.MUSIC, pick(20))
        assertEquals(GadgetKind.BATTERY, pick(2))
    }

    @Test fun fallsBackToTheFirstWidget() {
        assertEquals(0, smartPick(listOf(GadgetKind.SEARCH, GadgetKind.NOTE), Moment(7, false, 80, false)))
        assertEquals(0, smartPick(emptyList(), Moment(7, false, 80, false)))
    }

    @Test fun widgetsSurviveSaving() {
        val layout = HomeLayout()
            .place(Cell(0, 0, 0), 4, 2) { StackItem(it, stack, smart = false) }
            .place(Cell(0, 0, 2), 2, 2) { GadgetItem(it, GadgetKind.NOTE, GadgetStyle(backdrop = Backdrop.SOLID, color = 0xFFEF4444), "Milk") }
        val text = PerchJson.encodeToString(HomeLayout.serializer(), layout)
        assertEquals(layout, PerchJson.decodeFromString(HomeLayout.serializer(), text))
    }

    @Test fun editsApplyToTheRightItem() {
        var layout = HomeLayout().place(Cell(0, 0, 0), 4, 2) { StackItem(it, stack) }
        val id = layout.placed.single().item.id
        layout = layout.restyle(id, GadgetStyle(corners = 8)).setNote(id, "Hi").setStack(id, listOf(GadgetKind.DATE), smart = false)
        val item = layout.placed.single().item as StackItem
        assertEquals(8, item.style.corners)
        assertEquals("Hi", item.note)
        assertEquals(listOf(GadgetKind.DATE), item.kinds)
        assertEquals(false, item.smart)
        // A stack always keeps at least one widget.
        assertEquals(item, layout.setStack(id, emptyList(), smart = true).placed.single().item)
    }

    @Test fun themesSetTheLookAndEveryWidget() {
        val layout = HomeLayout()
            .place(Cell(0, 0, 0), 4, 2) { StackItem(it, stack) }
            .place(Cell(0, 0, 2), 2, 2) { GadgetItem(it, GadgetKind.NOTE) }
        val themed = layout.withTheme(ThemePreset.MINIMAL)
        themed.placed.forEach {
            val style = (it.item as? GadgetItem)?.style ?: (it.item as StackItem).style
            assertEquals(Backdrop.NONE, style.backdrop)
        }
        val settings = ThemePreset.MINIMAL.applyTo(Settings(homeLabels = true))
        assertEquals(IconShape.CIRCLE, settings.iconShape)
        assertEquals(false, settings.homeLabels)
        assertEquals(ThemePreset.MINIMAL, settings.preset)
    }
}
