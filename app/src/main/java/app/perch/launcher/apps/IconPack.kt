package app.perch.launcher.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Log
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** An installed icon pack in the format that Nova and ADW launchers established (`appfilter.xml`). */
class IconPack private constructor(
    private val pkg: String,
    private val resources: Resources,
    private val icons: Map<String, String>,
) {
    fun icon(component: String, density: Int): Drawable? {
        val name = icons[component] ?: return null
        val id = resources.getIdentifier(name, "drawable", pkg)
        if (id == 0) return null
        return try {
            resources.getDrawableForDensity(id, density, null)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }

    data class Installed(val pkg: String, val label: String)

    companion object {
        private val actions = listOf("com.novalauncher.THEME", "org.adw.launcher.THEMES")

        fun installed(context: Context): List<Installed> {
            val pm = context.packageManager
            return actions.flatMap { pm.queryIntentActivities(Intent(it), 0) }
                .distinctBy { it.activityInfo.packageName }
                .map { Installed(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(pm).toString()) }
                .sortedBy { it.label.lowercase() }
        }

        fun load(context: Context, pkg: String): IconPack? = try {
            val resources = context.packageManager.getResourcesForApplication(pkg)
            val id = resources.getIdentifier("appfilter", "xml", pkg)
            val icons = if (id != 0) {
                resources.getXml(id).use { parse(it) }
            } else {
                resources.assets.open("appfilter.xml").use { stream ->
                    parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput(stream, null) })
                }
            }
            IconPack(pkg, resources, icons)
        } catch (e: PackageManager.NameNotFoundException) {
            Log.w("Perch", "Icon pack $pkg is not installed", e)
            null
        } catch (e: Exception) { // third-party file: malformed XML must not take the launcher down
            Log.w("Perch", "Icon pack $pkg could not be read", e)
            null
        }

        /** Returns `package/class` to drawable name. */
        fun parse(parser: XmlPullParser): Map<String, String> = buildMap {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
                val component = parser.getAttributeValue(null, "component") ?: continue
                val drawable = parser.getAttributeValue(null, "drawable") ?: continue
                val inner = component.substringAfter("ComponentInfo{", "").substringBefore('}')
                val pkg = inner.substringBefore('/', "")
                val cls = inner.substringAfter('/', "")
                if (pkg.isEmpty() || cls.isEmpty()) continue
                putIfAbsent("$pkg/${if (cls.startsWith('.')) pkg + cls else cls}", drawable)
            }
        }
    }
}
