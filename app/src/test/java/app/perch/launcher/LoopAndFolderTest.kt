package app.perch.launcher

import app.perch.launcher.data.AppKey
import app.perch.launcher.data.FolderItem
import app.perch.launcher.data.HomeLayout
import app.perch.launcher.data.withTheme
import app.perch.launcher.ui.PageLoop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopAndFolderTest {
    @Test fun pagesLoopRoundBothWays() {
        val loop = PageLoop()
        loop.update(true, 3, PageLoop.MIDDLE)
        assertEquals(0, loop.real(PageLoop.MIDDLE))
        assertEquals(2, loop.real(PageLoop.MIDDLE + 2))
        assertEquals(0, loop.real(PageLoop.MIDDLE + 3))
        assertEquals(2, loop.real(PageLoop.MIDDLE - 1))
        // From the last page, the first is one step on, not two back.
        assertEquals(PageLoop.MIDDLE + 3, loop.near(PageLoop.MIDDLE + 2, 0))
    }

    @Test fun aSparePageKeepsTheSamePageOnScreen() {
        val loop = PageLoop()
        loop.update(true, 3, PageLoop.MIDDLE)
        val here = PageLoop.MIDDLE + 5 // page 2
        loop.update(true, 3, here)
        loop.update(true, 4, here)
        assertEquals(2, loop.real(here))
    }

    @Test fun newFolderHoldsThePickedApps() {
        val apps = listOf(AppKey("a.b", "A", 0), AppKey("c.d", "C", 0))
        val layout = HomeLayout().addFolder(0, "Folder", apps)
        val folder = layout.placed.single().item as FolderItem
        assertEquals(apps, folder.apps)
        val one = layout.setFolderApps(folder.id, apps.take(1))
        assertTrue(one.folder(folder.id) == null)
    }
}

class OwnIconNamesTest {
    @Test fun namesMatchLooselyByLabelOrPackage() {
        assertEquals("whatsapp", app.perch.launcher.apps.OwnIcons.norm("WhatsApp"))
        assertEquals(app.perch.launcher.apps.OwnIcons.norm("Whats App"), app.perch.launcher.apps.OwnIcons.norm("whats-app"))
        assertEquals("comwhatsapp", app.perch.launcher.apps.OwnIcons.norm("com.whatsapp"))
    }
}

class BatteryMathTest {
    private fun s(min: Int, level: Int, charging: Boolean = false) =
        app.perch.launcher.system.BatterySample(min * 60_000L, level, charging)

    @Test fun timeLeftFromTheDrainSinceUnplugging() {
        // Unplugged at 100%, now 90% an hour later: about nine more hours.
        val history = listOf(s(0, 100, true), s(10, 100), s(70, 90))
        val left = app.perch.launcher.system.BatteryWatch.timeLeft(history, 70 * 60_000L, 90)!!
        assertEquals(9 * 60, (left / 60_000).toInt())
    }

    @Test fun noGuessWithoutEnoughToGoOn() {
        val history = listOf(s(0, 80), s(5, 79))
        assertEquals(null, app.perch.launcher.system.BatteryWatch.timeLeft(history, 5 * 60_000L, 79))
    }

    @Test fun monoMakesEveryIconTheSameColour() {
        val s = app.perch.launcher.data.ThemePreset.MONO.applyTo(app.perch.launcher.data.Settings())
        assertEquals(app.perch.launcher.data.IconColor.CUSTOM, s.iconColor)
        assertEquals(0f, s.iconOwnHint)
    }
}

class CleanThemeTest {
    @Test fun cleanGivesWhiteCircleSimpleIcons() {
        val s = app.perch.launcher.data.ThemePreset.CLEAN.applyTo(app.perch.launcher.data.Settings())
        assertEquals(app.perch.launcher.data.IconColor.LIGHT, s.iconColor)
        assertEquals(app.perch.launcher.data.IconShape.CIRCLE, s.iconShape)
        assertTrue(s.simpleIcons)
    }

    @Test fun cleanMakesTheSearchBarWhite() {
        val layout = HomeLayout().add(0, 4, 1) {
            app.perch.launcher.data.GadgetItem(it, app.perch.launcher.data.GadgetKind.SEARCH, app.perch.launcher.data.GadgetStyle())
        }
        val out = layout.withTheme(app.perch.launcher.data.ThemePreset.CLEAN)
        assertEquals(app.perch.launcher.data.CleanSearch, (out.placed.single().item as app.perch.launcher.data.GadgetItem).style)
    }
}

class WidgetScaleTest {
    @Test fun textGrowsAndShrinksGentlyWithTheWidget() {
        val battery = app.perch.launcher.data.GadgetKind.BATTERY
        assertEquals(1f, app.perch.launcher.ui.gadgetScale(battery, 4f, 2f), 0.001f)
        assertTrue(app.perch.launcher.ui.gadgetScale(battery, 2f, 2f) < 1f)
        assertTrue(app.perch.launcher.ui.gadgetScale(battery, 4f, 4f) == 1f)
        assertTrue(app.perch.launcher.ui.gadgetScale(battery, 1f, 1f) >= 0.72f)
    }
}
