package app.perch.launcher.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Perch's own widgets. They are drawn by Perch itself, so they need no other app, start instantly and
 * take Perch's styling. None of them uses the internet.
 */
@Serializable
enum class GadgetKind(val label: String, val detail: String, val w: Int, val h: Int) {
    DIGITAL_CLOCK("Clock", "The time and date, small", 4, 1),
    ANALOG_CLOCK("Analog clock", "A round clock face", 2, 2),
    DATE("Date", "Today’s day and date, large", 2, 2),
    MONTH("Month", "This month’s calendar", 4, 3),
    BATTERY("Batteries", "Your phone, earbuds and watch: time left, drain, temperature and a day’s graph", 4, 2),
    BIG_CLOCK("Big clock", "Tall, thin numbers that let your wallpaper show through", 4, 3),
    NOTE("Note", "A few lines of your own text", 2, 2),
    MUSIC("Music", "What’s playing, with play, pause and skip", 4, 2),
    APPS("Suggested apps", "The apps you open most, kept up to date", 4, 1),
    SEARCH("Search bar", "Opens app search", 4, 1),
}

/** What a stack starts with when it is added. */
val StarterStack = listOf(GadgetKind.DATE, GadgetKind.APPS, GadgetKind.MUSIC, GadgetKind.NOTE)

@Serializable
enum class Backdrop(val label: String) { NONE("None"), GLASS("Glass"), SOLID("Colour"), THEME("Theme card") }

@Serializable
enum class TextTint(val label: String) { AUTO("Auto"), WHITE("White"), BLACK("Black"), ACCENT("Accent") }

@Serializable
enum class Face(val label: String) { DEFAULT("Default"), LIGHT("Light"), BOLD("Bold"), SERIF("Serif"), MONO("Mono") }

/** How one widget or stack looks. Every Perch widget can be styled the same way. */
@Serializable
data class GadgetStyle(
    val backdrop: Backdrop = Backdrop.GLASS,
    /** ARGB, used when [backdrop] is [Backdrop.SOLID]. */
    val color: Long = 0xFF1E2430,
    /** How see-through the background is, 0 to 1. */
    val opacity: Float = 0.85f,
    val text: TextTint = TextTint.AUTO,
    val face: Face = Face.DEFAULT,
    /** Corner radius in dp. */
    val corners: Int = 24,
)

/** Colours offered for a solid background. */
val GadgetColors = listOf(
    0xFF1E2430, 0xFF0F172A, 0xFFF8FAFC, 0xFFEF4444, 0xFFF97316, 0xFFFACC15,
    0xFF22C55E, 0xFF14B8A6, 0xFF3B82F6, 0xFF8B5CF6, 0xFFEC4899, 0xFF78716C,
)

@Serializable
@SerialName("gadget")
data class GadgetItem(
    override val id: Long,
    val kind: GadgetKind,
    val style: GadgetStyle = GadgetStyle(),
    val note: String = "",
) : Item

/** Several widgets in one spot. Swipe up and down to flip between them. */
@Serializable
@SerialName("stack")
data class StackItem(
    override val id: Long,
    val kinds: List<GadgetKind>,
    /** Turn to the widget that suits the moment by itself. */
    val smart: Boolean = true,
    val style: GadgetStyle = GadgetStyle(),
    val note: String = "",
) : Item

/** What a smart stack looks at to choose a widget. */
data class Moment(val hour: Int, val playing: Boolean, val battery: Int, val charging: Boolean)

/**
 * The widget a smart stack should show right now, as an index into [kinds]. Music wins while something
 * plays, then the battery while it charges or runs low, then whatever suits the time of day.
 */
fun smartPick(kinds: List<GadgetKind>, now: Moment): Int {
    if (kinds.isEmpty()) return 0
    val wanted = buildList {
        if (now.playing) add(GadgetKind.MUSIC)
        if (now.charging || now.battery in 0..20) add(GadgetKind.BATTERY)
        when (now.hour) {
            in 5..10 -> addAll(listOf(GadgetKind.DATE, GadgetKind.MONTH, GadgetKind.DIGITAL_CLOCK, GadgetKind.APPS))
            in 11..17 -> addAll(listOf(GadgetKind.APPS, GadgetKind.NOTE, GadgetKind.MONTH, GadgetKind.DATE))
            in 18..22 -> addAll(listOf(GadgetKind.MUSIC, GadgetKind.APPS, GadgetKind.NOTE, GadgetKind.DATE))
            else -> addAll(listOf(GadgetKind.ANALOG_CLOCK, GadgetKind.DIGITAL_CLOCK, GadgetKind.BATTERY, GadgetKind.DATE))
        }
    }
    return wanted.map(kinds::indexOf).firstOrNull { it >= 0 } ?: 0
}

fun HomeLayout.restyle(id: Long, style: GadgetStyle) = mapPerch(id) { item ->
    when (item) {
        is GadgetItem -> item.copy(style = style)
        is StackItem -> item.copy(style = style)
        else -> item
    }
}

fun HomeLayout.setNote(id: Long, note: String) = mapPerch(id) { item ->
    when (item) {
        is GadgetItem -> item.copy(note = note)
        is StackItem -> item.copy(note = note)
        else -> item
    }
}

/** Changes which widgets a stack holds. A stack always keeps at least one. */
fun HomeLayout.setStack(id: Long, kinds: List<GadgetKind>, smart: Boolean) = mapPerch(id) { item ->
    if (item is StackItem && kinds.isNotEmpty()) item.copy(kinds = kinds.distinct(), smart = smart) else item
}

private fun HomeLayout.mapPerch(id: Long, change: (Item) -> Item) =
    copy(placed = placed.map { if (it.item.id == id) it.copy(item = change(it.item)) else it })
