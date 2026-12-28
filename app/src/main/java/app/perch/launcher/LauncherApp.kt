package app.perch.launcher

import android.app.Application
import androidx.compose.runtime.staticCompositionLocalOf
import app.perch.launcher.apps.AppEntry
import app.perch.launcher.apps.AppRepository
import app.perch.launcher.apps.IconLoader
import app.perch.launcher.data.AppItem
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Backup
import app.perch.launcher.data.Category
import app.perch.launcher.data.DOCK
import app.perch.launcher.data.Cell
import app.perch.launcher.data.HomeLayout
import app.perch.launcher.data.JsonStore
import app.perch.launcher.data.PerchJson
import app.perch.launcher.data.Settings
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.StarterStack
import app.perch.launcher.data.Usage
import app.perch.launcher.data.WidgetItem
import app.perch.launcher.system.BatteryWatch
import app.perch.launcher.system.BluetoothBatteries
import app.perch.launcher.system.NowPlaying
import app.perch.launcher.system.SystemActions
import app.perch.launcher.widgets.Widgets
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LauncherApp : Application() {
    lateinit var launcher: Launcher
        private set

    override fun onCreate() {
        super.onCreate()
        launcher = Launcher(this).also { it.start() }
    }
}

val LocalLauncher = staticCompositionLocalOf<Launcher> { error("No launcher provided") }

/** The parts of the launcher that outlive any one screen. */
class Launcher(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val repository = AppRepository(app, scope)

    val settings = JsonStore(File(app.filesDir, "settings.json"), Settings.serializer(), ::Settings, scope)
    val layout = JsonStore(File(app.filesDir, "layout.json"), HomeLayout.serializer(), ::HomeLayout, scope)
    val usage = JsonStore(File(app.filesDir, "usage.json"), Usage.serializer(), ::Usage, scope)
    val icons = IconLoader(app)
    val widgets = Widgets(app)
    val system = SystemActions(app, repository::user)
    val nowPlaying = NowPlaying(app)
    // Always on, so the battery widget has a day of readings to draw and to work out the time left.
    val battery = BatteryWatch(app).also { it.start() }
    val gadgets = BluetoothBatteries(app)

    /** Installed apps with the user's own names and categories applied. Null until loaded. */
    val apps: StateFlow<List<AppEntry>?> = combine(repository.apps, settings.flow) { apps, prefs ->
        apps?.map { app ->
            app.copy(
                label = prefs.labels[app.key] ?: app.label,
                category = prefs.categories[app.key] ?: app.category,
            )
        }?.sortedBy { it.label.lowercase() }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    fun start() {
        repository.onRemoved = { pkg, user ->
            layout.update { it.prune { p, u, _ -> p == pkg && u == user } }
        }
        repository.start()
        scope.launch {
            val installed = apps.filterNotNull().first { it.isNotEmpty() }
            if (layout.existed) dropMissing(installed) else layout.update { starterLayout(installed) }
            forgetUnusedWidgets()
        }
    }

    fun quickActions(app: AppKey) = repository.quickActions(app)
    fun pinned(item: app.perch.launcher.data.ShortcutItem) = repository.pinned(item)
    fun serial(user: android.os.UserHandle) = repository.serial(user)

    fun opened(app: AppKey) = usage.update { it.opened(app, System.currentTimeMillis()) }

    /** The app's original name, before any rename. */
    fun originalLabel(key: AppKey) = repository.apps.value?.firstOrNull { it.key == key }?.label

    fun forgetUnusedWidgets() {
        widgets.forgetAllExcept(layout.value.placed.mapNotNull { (it.item as? WidgetItem)?.widgetId }.toSet())
    }

    fun exportBackup(): String =
        PerchJson.encodeToString(Backup.serializer(), Backup(settings = settings.value, layout = layout.value))

    /** Returns false if the text isn't a Perch backup. Widgets from another phone can't be carried over. */
    fun importBackup(text: String): Boolean {
        val backup = try {
            PerchJson.decodeFromString(Backup.serializer(), text)
        } catch (_: IllegalArgumentException) {
            return false
        }
        val restored = backup.layout.copy(
            placed = backup.layout.placed.filter { p ->
                val widget = p.item as? WidgetItem ?: return@filter true
                widgets.info(widget.widgetId)?.provider?.flattenToString() == widget.provider
            },
        )
        settings.update { backup.settings.copy(onboarded = true) }
        layout.update { restored }
        apps.value?.let(::dropMissing)
        forgetUnusedWidgets()
        return true
    }

    /** Catches apps that were uninstalled while Perch wasn't running. */
    private fun dropMissing(installed: List<AppEntry>) {
        val keys = installed.map { it.key }.toSet()
        val packages = installed.map { it.key.pkg to it.key.user }.toSet()
        val readable = repository.readableUsers()
        layout.update {
            it.prune { pkg, user, app ->
                user in readable && if (app != null) app !in keys else (pkg to user) !in packages
            }
        }
    }

    private fun starterLayout(installed: List<AppEntry>): HomeLayout {
        val personal = installed.filter { !it.isWork && it.key.pkg != app.packageName }
        val dock = StarterApps.dock(app, personal)
        val rest = StarterApps.home(personal, dock)
        var layout = HomeLayout(dockCols = dock.size.coerceIn(3, 5), favorites = dock + rest).place(Cell(0, 0, 0), 4, 2) { StackItem(it, StarterStack) }
        dock.forEachIndexed { x, key -> layout = layout.place(Cell(DOCK, x, 0)) { AppItem(it, key) } }
        rest.forEachIndexed { i, key ->
            val cell = Cell(0, i % layout.cols, layout.rows - 1 - i / layout.cols)
            layout = layout.place(cell) { AppItem(it, key) }
        }
        // New home screens start on the fine grid, so icons and widgets can be placed exactly.
        return layout.refine(true)
    }
}

/** Picks apps for a first home screen, so it isn't empty. */
private object StarterApps {
    fun dock(app: Application, apps: List<AppEntry>): List<AppKey> {
        val intents = listOf(
            android.content.Intent(android.content.Intent.ACTION_DIAL),
            android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")),
            android.content.Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        val chosen = intents.mapNotNull { intent ->
            val pkg = app.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
            apps.firstOrNull { it.key.pkg == pkg }?.key
        }
        val store = apps.firstOrNull { it.key.pkg == "com.android.vending" }?.key
        return (chosen + listOfNotNull(store)).distinct().take(5)
    }

    fun home(apps: List<AppEntry>, dock: List<AppKey>): List<AppKey> {
        val wanted = listOf(
            Category.COMMUNICATION, Category.PHOTOS, Category.TRAVEL, Category.MEDIA,
            Category.PRODUCTIVITY, Category.INTERNET, Category.SOCIAL, Category.TOOLS,
        )
        return wanted.mapNotNull { category -> apps.firstOrNull { it.category == category && it.key !in dock }?.key }.take(4)
    }
}
