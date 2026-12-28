package app.perch.launcher.data

import kotlinx.serialization.Serializable

/**
 * One-tap looks. Each sets the icon shape, labels, dock and the style of every Perch widget together,
 * and leaves everything else (layout, apps, gestures) alone. Any of it can still be changed afterwards.
 */
@Serializable
enum class ThemePreset(
    val label: String,
    val detail: String,
    val shape: IconShape,
    val labels: Boolean,
    val dock: Boolean,
    val themedIcons: Boolean,
    val widgets: GadgetStyle,
) {
    PERCH("Perch", "Soft glass widgets, rounded icons, a dock that blends in", IconShape.SQUIRCLE, true, false, false, GadgetStyle()),
    GLASS("Frosted", "Everything on frosted glass, dock included", IconShape.ROUNDED, true, true, false, GadgetStyle(opacity = 1f, corners = 28)),
    MINIMAL("Minimal", "No labels and no panels, just icons and light text", IconShape.CIRCLE, false, false, false, GadgetStyle(backdrop = Backdrop.NONE, face = Face.LIGHT)),
    BOLD("Bold", "Dark solid widgets with strong type", IconShape.SQUIRCLE, true, false, false, GadgetStyle(backdrop = Backdrop.SOLID, color = 0xFF111418, opacity = 0.9f, face = Face.BOLD, corners = 20)),
    PAPER("Paper", "Light cards with a book-like font", IconShape.ROUNDED, true, false, false, GadgetStyle(backdrop = Backdrop.SOLID, color = 0xFFF8FAFC, opacity = 0.95f, face = Face.SERIF, corners = 18)),
    CLEAN("Clean", "White circle icons, solid cards and a search bar with the date", IconShape.CIRCLE, true, false, true, GadgetStyle(backdrop = Backdrop.THEME, opacity = 0.96f, corners = 28)),
    MONO("Mono", "Dark and minimal: one-colour icons, clear widgets and a big clock", IconShape.CIRCLE, true, false, true, GadgetStyle(backdrop = Backdrop.NONE, face = Face.LIGHT)),
    TINTED("Tinted", "Every icon and widget takes on the wallpaper’s colours, with a hint of each app’s own", IconShape.SQUIRCLE, true, false, true, GadgetStyle(opacity = 0.9f)),
    ;

    fun applyTo(settings: Settings) = settings.copy(
        preset = this,
        iconShape = shape,
        homeLabels = labels,
        dockBackground = dock,
        themedIcons = themedIcons,
        iconColor = when {
            this == MONO -> IconColor.CUSTOM
            this == CLEAN -> IconColor.LIGHT
            themedIcons -> IconColor.WALLPAPER
            else -> IconColor.ORIGINAL
        },
        // Mono: every icon the same soft grey on a dark plate, with nothing of each app's own colour.
        iconPick = if (this == MONO) 0xFF8A93A6 else settings.iconPick,
        iconOwnHint = if (this == MONO || this == CLEAN) 0f else settings.iconOwnHint,
        liquidGlass = if (this == MONO || this == CLEAN) false else settings.liquidGlass,
        theme = if (this == MONO) ThemeMode.DARK else settings.theme,
        // Clean is built on simple symbols, so it turns them on.
        simpleIcons = if (this == CLEAN) true else settings.simpleIcons,
    )
}

/** The white search bar that Clean puts near the bottom of the home screen. */
val CleanSearch = GadgetStyle(backdrop = Backdrop.SOLID, color = 0xFFFFFFFF, opacity = 1f, corners = 40)

/** Gives every Perch widget and stack on the home screen the theme's widget style. */
fun HomeLayout.withTheme(theme: ThemePreset) = copy(
    placed = placed.map { p ->
        when (val item = p.item) {
            is GadgetItem -> p.copy(item = item.copy(style = if (theme == ThemePreset.CLEAN && item.kind == GadgetKind.SEARCH) CleanSearch else theme.widgets))
            is StackItem -> p.copy(item = item.copy(style = theme.widgets))
            else -> p
        }
    },
)
