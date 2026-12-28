package app.perch.launcher.apps

import android.content.pm.ApplicationInfo
import app.perch.launcher.data.Category
import app.perch.launcher.data.Category.*

/**
 * Sorts apps into drawer categories without a network lookup. Known names win, because the category an
 * app declares is optional and often missing or vague. Anything unrecognised lands in Tools.
 */
object Categorizer {
    fun categorize(pkg: String, label: String, declared: Int): Category {
        val name = pkg.lowercase()
        val words = (name.split('.', '_') + label.lowercase().split(Regex("[^\\p{L}\\p{N}]+"))).toSet()
        known.forEach { (prefix, category) -> if (name == prefix || name.startsWith("$prefix.")) return category }
        if (declared == ApplicationInfo.CATEGORY_GAME) return GAMES
        rules.forEach { (category, keys) -> if (keys.any { it in words }) return category }
        return fromDeclared(declared) ?: TOOLS
    }

    private fun fromDeclared(declared: Int) = when (declared) {
        ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> MEDIA
        ApplicationInfo.CATEGORY_IMAGE -> PHOTOS
        ApplicationInfo.CATEGORY_SOCIAL -> SOCIAL
        ApplicationInfo.CATEGORY_NEWS -> INTERNET
        ApplicationInfo.CATEGORY_MAPS -> TRAVEL
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> PRODUCTIVITY
        else -> null
    }

    private val known = listOf(
        "com.whatsapp" to COMMUNICATION,
        "org.telegram" to COMMUNICATION,
        "org.thoughtcrime.securesms" to COMMUNICATION,
        "com.google.android.gm" to COMMUNICATION,
        "com.google.android.apps.tachyon" to COMMUNICATION,
        "com.facebook.orca" to COMMUNICATION,
        "com.discord" to COMMUNICATION,
        "com.slack" to COMMUNICATION,
        "com.microsoft.teams" to COMMUNICATION,
        "us.zoom" to COMMUNICATION,
        "com.facebook.katana" to SOCIAL,
        "com.instagram" to SOCIAL,
        "com.twitter" to SOCIAL,
        "com.reddit" to SOCIAL,
        "com.snapchat" to SOCIAL,
        "com.zhiliaoapp.musically" to SOCIAL,
        "com.linkedin" to SOCIAL,
        "com.pinterest" to SOCIAL,
        "com.android.chrome" to INTERNET,
        "org.mozilla" to INTERNET,
        "com.google.android.googlequicksearchbox" to INTERNET,
        "com.google.android.youtube" to MEDIA,
        "com.spotify" to MEDIA,
        "com.netflix" to MEDIA,
        "com.google.android.apps.photos" to PHOTOS,
        "com.google.android.apps.maps" to TRAVEL,
        "com.ubercab" to TRAVEL,
        "com.google.android.apps.docs" to PRODUCTIVITY,
        "com.google.android.keep" to PRODUCTIVITY,
        "com.android.vending" to TOOLS,
        "com.google.android.apps.walletnfcrel" to MONEY,
        "com.paypal" to MONEY,
    )

    private val rules = listOf(
        COMMUNICATION to setOf(
            "dialer", "phone", "contacts", "messaging", "messages", "messenger", "sms", "mms", "mail", "email", "chat", "outlook", "meet",
        ),
        PHOTOS to setOf("camera", "camera2", "gallery", "gallery3d", "photos", "photo", "lightroom", "snapseed"),
        INTERNET to setOf("browser", "chrome", "firefox", "brave", "opera", "duckduckgo", "edge", "news", "wikipedia"),
        MEDIA to setOf("music", "video", "player", "podcast", "podcasts", "radio", "tv", "audible", "audiobook", "kindle", "twitch", "soundcloud"),
        MONEY to setOf("bank", "banking", "wallet", "pay", "shop", "shopping", "store", "amazon", "ebay", "etsy", "finance", "invest", "crypto"),
        TRAVEL to setOf("maps", "map", "travel", "transit", "taxi", "flight", "flights", "hotel", "airbnb", "booking", "waze", "trains", "opal"),
        HEALTH to setOf("health", "fitness", "fit", "workout", "strava", "sleep", "meditation", "medical", "doctor"),
        PRODUCTIVITY to setOf(
            "calendar", "notes", "note", "keep", "docs", "drive", "office", "word", "excel", "powerpoint", "sheets", "slides", "notion",
            "tasks", "todo", "todoist", "planner", "onenote", "reminder", "pdf", "classroom", "study",
        ),
        SOCIAL to setOf("social", "community", "forum", "mastodon", "bluesky", "threads"),
        GAMES to setOf("game", "games", "chess", "puzzle", "solitaire"),
    )
}
