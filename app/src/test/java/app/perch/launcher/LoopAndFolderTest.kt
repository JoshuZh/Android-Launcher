package app.perch.launcher

import app.perch.launcher.data.AppKey
import app.perch.launcher.data.FolderItem
import app.perch.launcher.data.HomeLayout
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
