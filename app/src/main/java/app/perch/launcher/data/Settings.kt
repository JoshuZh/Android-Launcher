package app.perch.launcher.data

import kotlinx.serialization.Serializable

/** Where icon colours come from. */
enum class IconColor(val label: String, val detail: String) {
    ORIGINAL("Their own colours", "Each app's icon as its maker drew it"),
    WALLPAPER("Follow the wallpaper", "Every icon takes its colour from your wallpaper"),
    THEME("Theme colour", "Every icon in your phone's theme colour"),
    CUSTOM("One colour you pick", "Every icon in a colour you choose"),
    LIGHT("White circles", "White plates with plain grey symbols, clean and simple"),
    DARK("Dark circles", "Dark plates with light symbols"),
}

/** Colours offered for icons, borders and symbols. */
val IconSwatches = listOf(
    0xFF5B6BD0, 0xFF2F80ED, 0xFF14B8A6, 0xFF22A559, 0xFFE0A100, 0xFFF26B1D,
    0xFFE5484D, 0xFFD6409F, 0xFF8E4EC6, 0xFF6B7280, 0xFF1F2937, 0xFFFFFFFF,
)

/** Fonts for app names under icons. */
enum class LabelFont(val label: String) { DEFAULT("Default"), CONDENSED("Condensed"), LIGHT("Light"), MEDIUM("Medium"), SERIF("Serif"), MONO("Mono") }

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
    /** Where icon colours come from. ORIGINAL turns colouring off; the others colour every icon the same way. */
    val iconColor: IconColor = IconColor.WALLPAPER,
    /** The colour for [IconColor.CUSTOM]. */
    val iconPick: Long = 0xFF5B6BD0,
    /** How much of each app's own colour shows through when icons are coloured. 0 makes them all the same. */
    val iconOwnHint: Float = 0.2f,
    /** A colour for the symbol on coloured icons, or null to work it out from the plate. */
    val iconSymbol: Long? = null,
    /** A ring around every icon, in dp. 0 is none. */
    val iconBorder: Float = 0f,
    /** The ring's colour, or null to match the symbol. */
    val iconBorderColor: Long? = null,
    /** Draws a clean letter icon for apps that have none, or whose icon is a busy picture. */
    val autoIcons: Boolean = true,
    /** The name of the icon pack file the user imported, or null. */
    val ownPack: String? = null,
    /** Goes up whenever imported or picked icons change. */
    val ownIconsVersion: Int = 0,
    /** Widgets and the dock look like frosted, curved glass with a bright edge. */
    val liquidGlass: Boolean = true,
    /** Glass widgets take their colour from the phone's theme rather than straight from the wallpaper. */
    val widgetsFollowTheme: Boolean = true,
    /** A short glow and a note at the top when the phone starts charging. */
    val chargingGlow: Boolean = true,
    /** Perch draws its own top bar on the home screen in place of Android's, with a pill in the middle. */
    val ownStatusBar: Boolean = false,
    val homeLabels: Boolean = true,
    /** App names under dock icons too. */
    val dockLabels: Boolean = false,
    /** App name size in sp. */
    val labelSize: Float = 12f,
    val labelFont: LabelFont = LabelFont.DEFAULT,
    val dockBackground: Boolean = false,
    val pageDots: Boolean = false,
    /** Swiping past the last home page carries on to the first, and back. */
    val loopPages: Boolean = true,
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
