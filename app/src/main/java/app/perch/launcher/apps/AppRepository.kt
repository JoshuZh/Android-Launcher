package app.perch.launcher.apps

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Category
import app.perch.launcher.data.ShortcutItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** One entry in the launcher. [label] and [category] already include the user's own changes. */
data class AppEntry(
    val key: AppKey,
    val label: String,
    val category: Category,
    val isWork: Boolean,
    val isSystem: Boolean,
    val info: LauncherActivityInfo?,
    /** Goes up when the app changes, so cached icons are redrawn. */
    val revision: Int = 0,
)

/** Installed apps across the personal and work profiles, kept current as apps come and go. */
class AppRepository(private val context: Context, private val scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val state = MutableStateFlow<List<AppEntry>?>(null)
    private val refresh = Channel<Unit>(Channel.CONFLATED)
    private val revisions = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Null until the first load finishes. */
    val apps: StateFlow<List<AppEntry>?> = state

    /** Called on the main thread when a package is really gone, not just updating. */
    var onRemoved: (pkg: String, user: Long) -> Unit = { _, _ -> }

    fun start() {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        scope.launch(Dispatchers.IO) { for (tick in refresh) publish(load()) }
        refresh.trySend(Unit)
    }

    /** Replaces the list of installed apps. */
    internal fun publish(apps: List<AppEntry>) {
        state.value = apps
    }

    fun serial(user: UserHandle) = users.getSerialNumberForUser(user)

    fun user(serial: Long): UserHandle = users.getUserForSerialNumber(serial) ?: Process.myUserHandle()

    /** Serials of the profiles whose apps can be listed right now. */
    fun readableUsers(): Set<Long> =
        launcherApps.profiles.filter { users.isUserUnlocked(it) && !users.isQuietModeEnabled(it) }.map(::serial).toSet()

    private fun load(): List<AppEntry> = launcherApps.profiles.flatMap { user ->
        val serial = serial(user)
        val isWork = user != Process.myUserHandle()
        val activities = try {
            launcherApps.getActivityList(null, user)
        } catch (e: RuntimeException) {
            Log.w("Perch", "Could not list apps for profile $serial", e)
            emptyList()
        }
        activities.filterNot { it.componentName.packageName == context.packageName && isWork }.map { info ->
            val pkg = info.componentName.packageName
            val label = info.label?.toString()?.trim().orEmpty().ifEmpty { pkg }
            AppEntry(
                key = AppKey(pkg, info.componentName.className, serial),
                label = label,
                category = Categorizer.categorize(pkg, label, info.applicationInfo.category),
                isWork = isWork,
                isSystem = info.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0,
                info = info,
                revision = revisions[pkg] ?: 0,
            )
        }
    }.sortedBy { it.label.lowercase() }

    /** Quick actions that an app offers. Android only answers the default home app. */
    fun quickActions(app: AppKey): List<ShortcutInfo> = queryShortcuts(app.user) {
        setPackage(app.pkg)
        setActivity(android.content.ComponentName(app.pkg, app.cls))
        setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
        )
    }.sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank })).take(4)

    fun pinned(item: ShortcutItem): ShortcutInfo? = queryShortcuts(item.user) {
        setPackage(item.pkg)
        setShortcutIds(listOf(item.shortcutId))
        setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
    }.firstOrNull()

    private fun queryShortcuts(user: Long, build: LauncherApps.ShortcutQuery.() -> Unit): List<ShortcutInfo> = try {
        if (launcherApps.hasShortcutHostPermission()) {
            launcherApps.getShortcuts(LauncherApps.ShortcutQuery().apply(build), user(user)).orEmpty()
        } else {
            emptyList()
        }
    } catch (e: RuntimeException) { // locked profile, or no longer the default home app
        Log.w("Perch", "Shortcuts unavailable", e)
        emptyList()
    }

    private fun changed(vararg packages: String) {
        packages.forEach { revisions.merge(it, 1, Int::plus) }
        refresh.trySend(Unit)
    }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            onRemoved(packageName, serial(user))
            changed(packageName)
        }
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) = changed(*packageNames)
        override fun onPackagesUnavailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) = changed(*packageNames)
    }
}
