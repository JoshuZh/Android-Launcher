package app.perch.launcher

import android.database.sqlite.SQLiteDatabase
import app.perch.launcher.apps.NovaBackup
import app.perch.launcher.apps.NovaRow
import app.perch.launcher.data.AppItem
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.DOCK
import app.perch.launcher.data.FolderItem
import app.perch.launcher.data.HomeLayout
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NovaImportTest {
    private val installed = listOf("com.whatsapp", "com.tencent.mm", "com.android.chrome", "com.spotify.music", "com.google.android.youtube", "com.android.camera")
    private val resolve = { pkg: String, _: String? -> if (pkg in installed) AppKey(pkg, "$pkg.Main", 0) else null }
    private fun intent(pkg: String) = "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;component=$pkg/.Main;end"

    @Test fun readsTheAppFromALauncherIntent() {
        assertEquals("com.whatsapp" to "com.whatsapp.Main", NovaBackup.component(intent("com.whatsapp")))
        assertEquals("com.x" to "com.x.ui.Home", NovaBackup.component("#Intent;component=com.x/com.x.ui.Home;end"))
        assertEquals("com.y" to null, NovaBackup.component("#Intent;package=com.y;end"))
    }

    private val rows = listOf(
        NovaRow(1, "WhatsApp", intent("com.whatsapp"), NovaBackup.DESKTOP, 0, 0, 4),
        NovaRow(2, "Social", null, NovaBackup.DESKTOP, 0, 3, 4, type = 2),
        NovaRow(3, "WeChat", intent("com.tencent.mm"), 2, 0, 0, 0, rank = 1),
        NovaRow(4, "Chrome", intent("com.android.chrome"), 2, 0, 1, 0, rank = 0),
        NovaRow(5, "Gone", intent("com.gone.app"), NovaBackup.DESKTOP, 1, 2, 2),
        NovaRow(6, "Spotify", intent("com.spotify.music"), NovaBackup.DESKTOP, 1, 1, 1),
        NovaRow(7, null, null, NovaBackup.DESKTOP, 0, 0, 0, 4, 2, type = 4),
        NovaRow(8, "YouTube", intent("com.google.android.youtube"), NovaBackup.HOTSEAT, 1, 1, 0),
        NovaRow(9, "Camera", intent("com.android.camera"), NovaBackup.HOTSEAT, 0, 0, 0),
    )

    @Test fun rebuildsPagesDockAndFolders() {
        val r = NovaBackup.toLayout(rows, HomeLayout(), resolve)
        val l = r.layout
        assertEquals(2, r.pages)
        assertEquals(1, r.widgets)
        assertEquals(1, r.missing)
        assertEquals(1, r.folders)
        val folder = l.placed.map { it.item }.filterIsInstance<FolderItem>().single()
        assertEquals("Social", folder.name)
        assertEquals(listOf("com.android.chrome", "com.tencent.mm"), folder.apps.map { it.pkg })
        val dock = l.on(DOCK).sortedBy { it.x }.map { (it.item as AppItem).app.pkg }
        assertEquals(listOf("com.android.camera", "com.google.android.youtube"), dock)
        val spotify = l.placed.single { (it.item as? AppItem)?.app?.pkg == "com.spotify.music" }
        assertEquals(1, spotify.page)
        // No two items overlap.
        for (a in l.placed) for (b in l.placed) if (a !== b && a.page == b.page) assertTrue(!a.overlaps(b.x, b.y, b.w, b.h))
    }

    @Test fun fineGridKeepsIconsTheirSize() {
        val r = NovaBackup.toLayout(rows, HomeLayout().refine(true), resolve)
        assertTrue(r.layout.placed.filter { it.page != DOCK }.all { it.w == 2 && it.h == 2 })
    }

    @Test fun findsTheDatabaseInsideAZip() {
        val dir = File(System.getProperty("java.io.tmpdir"), "nova-test-" + System.nanoTime()).apply { mkdirs() }
        val dbFile = File(dir, "anything.db")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("CREATE TABLE favorites (_id INTEGER PRIMARY KEY, title TEXT, intent TEXT, container INTEGER, screen INTEGER, cellX INTEGER, cellY INTEGER, spanX INTEGER, spanY INTEGER, itemType INTEGER)")
            db.execSQL("INSERT INTO favorites VALUES (1, 'WhatsApp', '${intent("com.whatsapp")}', -100, 0, 1, 2, 1, 1, 0)")
            db.execSQL("INSERT INTO favorites VALUES (2, 'Camera', '${intent("com.android.camera")}', -101, 0, 0, 0, 1, 1, 0)")
        }
        val zipped = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("prefs.xml")); z.write("<map/>".toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("data/launcher_db")); z.write(dbFile.readBytes()); z.closeEntry()
            }
        }.toByteArray()
        val read = NovaBackup.read(zipped.inputStream(), File(dir, "scratch"))
        assertNotNull(read)
        assertEquals(2, read!!.size)
        assertEquals(NovaBackup.HOTSEAT, read.single { it.title == "Camera" }.container)
        assertEquals(null, NovaBackup.read("not a backup".toByteArray().inputStream(), File(dir, "scratch")))
    }
}
