package app.perch.launcher.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import app.perch.launcher.data.AppKey
import java.net.URLEncoder

/** Launching things, and the few system features a home app needs. */
class SystemActions(private val context: Context, private val userOf: (Long) -> android.os.UserHandle) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)

    /** Returns true if the app opened. */
    fun open(app: AppKey, bounds: Rect? = null, options: Bundle? = null) = attempt("That app can’t be opened right now") {
        launcherApps.startMainActivity(ComponentName(app.pkg, app.cls), userOf(app.user), bounds, options)
    }

    fun open(shortcut: ShortcutInfo, bounds: Rect? = null, options: Bundle? = null) =
        attempt("That shortcut no longer works") { launcherApps.startShortcut(shortcut, bounds, options) }

    fun appInfo(app: AppKey) = attempt("App info isn’t available") {
        launcherApps.startAppDetailsActivity(ComponentName(app.pkg, app.cls), userOf(app.user), null, null)
    }

    /** Android asks the user to confirm before anything is removed. */
    fun uninstall(app: AppKey) = start(
        Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.pkg, null)).putExtra(Intent.EXTRA_USER, userOf(app.user)),
    )

    fun searchWeb(query: String): Boolean {
        val web = Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", query).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(web)
            true
        } catch (_: ActivityNotFoundException) {
            start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}")))
        }
    }

    fun searchStore(query: String) =
        start(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(query)}&c=apps")))

    fun openClock() = start(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))

    fun openCalendar() = start(
        Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
            .appendPath(System.currentTimeMillis().toString()).build()),
    )

    fun pickWallpaper() = start(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Choose wallpaper"))

    fun isDefaultHome(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val current = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return current?.activityInfo?.packageName == context.packageName
    }

    /** An intent that asks the user to make Perch the home app. Must be started for a result. */
    fun homeRoleRequest(): Intent {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                return roles.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS)
    }

    fun openHomeSettings() = start(Intent(Settings.ACTION_HOME_SETTINGS))

    fun openGestureServiceSettings() = start(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openDotsSettings() = start(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))

    /** Returns false when the lock gesture still needs the user to turn on the Perch gestures service. */
    fun lockScreen() = Build.VERSION.SDK_INT >= 28 && GestureService.perform(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)

    @SuppressLint("WrongConstant")
    fun openNotifications(): Boolean {
        if (GestureService.perform(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) return true
        // There is no public call for this. Home apps have long used this one, and it can fail on some phones.
        return try {
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(context.getSystemService("statusbar"))
            true
        } catch (e: ReflectiveOperationException) {
            Log.w("Perch", "Notification shade could not be opened", e)
            false
        }
    }

    fun start(intent: Intent) = attempt("Nothing on this phone can open that") {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun say(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    private fun attempt(failure: String, block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: RuntimeException) { // not found, disabled, paused profile, or not permitted
        Log.w("Perch", failure, e)
        say(failure)
        false
    }
}
