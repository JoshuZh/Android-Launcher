package app.perch.launcher.data

import kotlinx.serialization.Serializable

enum class HomeStyle(val label: String) { GRID("Icon grid"), LIST("Minimal list") }

enum class ThemeMode(val label: String) { SYSTEM("Follow system"), LIGHT("Light"), DARK("Dark") }

enum class IconShape(val label: String) {
    SYSTEM("System"), CIRCLE("Circle"), SQUIRCLE("Squircle"), ROUNDED("Rounded square"), SQUARE("Square"), TEARDROP("Teardrop")
}

enum class Category(val label: String) {
    COMMUNICATION("Communication"),
    SOCIAL("Social"),
    INTERNET("Internet"),
    MEDIA("Media"),
    PHOTOS("Photos"),
    GAMES("Games"),
    PRODUCTIVITY("Productivity"),
    MONEY("Shopping & money"),
    TRAVEL("Travel"),
    HEALTH("Health"),
    TOOLS("Tools"),
}

enum class GestureAction(val label: String) {
    NONE("Do nothing"),
    DRAWER("Open app drawer"),
    SEARCH("Search"),
    NOTIFICATIONS("Open notifications"),
    LOCK("Lock screen"),
    SETTINGS("Perch settings"),
    APP("Open an app"),
}

/** A drawer tab of your own, holding the apps you put in it. */
@Serializable
data class CustomTab(val name: String, val apps: List<AppKey> = emptyList())

@Serializable
data class Gesture(val action: GestureAction, val app: AppKey? = null)

@Serializable
data class Settings(
    val onboarded: Boolean = false,
    val homeStyle: HomeStyle = HomeStyle.GRID,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val iconScale: Float = 1f,
    val iconShape: IconShape = IconShape.SQUIRCLE,
    /** Flattens busy icon backgrounds to one colour. */
    val simpleIcons: Boolean = true,
    /** How strongly icons take on the wallpaper colour when they aren't tinted, 0 to 0.5. */
    val iconBlend: Float = 0.18f,
    val iconPack: String? = null,
    val themedIcons: Boolean = true,
    val homeLabels: Boolean = true,
    val dockBackground: Boolean = false,
    val pageDots: Boolean = false,
    /** How far the dock sits above or below its normal place, in dp. Negative is lower. */
    val dockLift: Int = -10,
    val preset: ThemePreset = ThemePreset.TINTED,
    /** Your own drawer tabs, in the order they show after All. */
    val customTabs: List<CustomTab> = emptyList(),
    val workTab: Boolean = true,
    val privateTab: Boolean = true,
    /** Tints glass widgets and the dock with the wallpaper's own colour, and picks text colours that read on it. */
    val matchWallpaper: Boolean = true,
    /** Kept out of the home screen, search and suggestions, and shown in the drawer's Private tab once unlocked. */
    val privateApps: Set<AppKey> = emptySet(),
    val drawerCols: Int = 4,
    val drawerCategories: Boolean = true,
    val drawerSuggestions: Boolean = true,
    val drawerOpacity: Float = 0.92f,
    val drawerKeyboard: Boolean = false,
    val dots: Boolean = true,
    val swipeDown: Gesture = Gesture(GestureAction.NOTIFICATIONS),
    val doubleTap: Gesture = Gesture(GestureAction.LOCK),
    val pinch: Gesture = Gesture(GestureAction.SETTINGS),
    val hidden: Set<AppKey> = emptySet(),
    val labels: Map<AppKey, String> = emptyMap(),
    val categories: Map<AppKey, Category> = emptyMap(),
)

/** How often an app is opened, fading by half each week so old habits drop out of the suggestions. */
@Serializable
data class Use(val score: Double, val at: Long) {
    fun scoreAt(now: Long) = score * Math.pow(0.5, (now - at).coerceAtLeast(0) / WEEK_MS)

    private companion object {
        const val WEEK_MS = 7 * 24 * 60 * 60 * 1000.0
    }
}

@Serializable
data class Usage(val apps: Map<AppKey, Use> = emptyMap()) {
    fun opened(app: AppKey, now: Long) =
        copy(apps = apps + (app to Use((apps[app]?.scoreAt(now) ?: 0.0) + 1, now)))

    fun score(app: AppKey, now: Long) = apps[app]?.scoreAt(now) ?: 0.0
}

@Serializable
data class Backup(val version: Int = 1, val settings: Settings, val layout: HomeLayout)
