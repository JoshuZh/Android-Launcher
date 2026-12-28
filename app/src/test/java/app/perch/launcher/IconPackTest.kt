package app.perch.launcher

import android.graphics.RectF
import app.perch.launcher.apps.IconLoader
import app.perch.launcher.apps.IconPack
import app.perch.launcher.data.IconShape
import app.perch.launcher.widgets.Widgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParserFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconPackTest {
    @Test fun `reads a nova style icon pack`() {
        val xml = """<resources>
            <iconback img1="back"/>
            <item component="ComponentInfo{com.a/com.a.Main}" drawable="a"/>
            <item component="ComponentInfo{com.b/.Short}" drawable="b"/>
            <item component="ComponentInfo{com.a/com.a.Main}" drawable="second"/>
            <item component=":CALENDAR" drawable="junk"/>
            <item drawable="junk"/>
        </resources>"""
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(xml.reader()) }
        assertEquals(mapOf("com.a/com.a.Main" to "a", "com.b/com.b.Short" to "b"), IconPack.parse(parser))
    }

    @Test fun `every shape fills the icon without spilling out`() {
        IconShape.entries.forEach { shape ->
            val box = RectF()
            IconLoader.outline(shape, 200f).computeBounds(box, true)
            assertTrue("$shape is $box", box.left >= 0 && box.top >= 0 && box.right <= 200 && box.bottom <= 200 && box.width() > 190)
        }
    }

    @Test fun `widget spans round up and stay on the grid`() {
        assertEquals(2, Widgets.span(110, 100f, 4))
        assertEquals(1, Widgets.span(103, 100f, 4))
        assertEquals(4, Widgets.span(9000, 100f, 4))
        assertEquals(1, Widgets.span(100, 0f, 4))
    }
}
