package app.perch.launcher.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.perch.launcher.LocalLauncher
import app.perch.launcher.apps.AppEntry
import app.perch.launcher.apps.IconPack
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Gesture
import app.perch.launcher.data.GestureAction
import app.perch.launcher.data.HomeStyle
import app.perch.launcher.data.IconShape
import app.perch.launcher.data.Settings
import app.perch.launcher.data.ThemeMode
import app.perch.launcher.data.withTheme
import app.perch.launcher.data.ThemePreset
import app.perch.launcher.system.GestureService
import app.perch.launcher.system.NotificationDotsService
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onClose: () -> Unit, askToBeHome: () -> Unit, saveBackup: () -> Unit, loadBackup: () -> Unit) {
    val launcher = LocalLauncher.current
    val settings by launcher.settings.flow.collectAsStateWithLifecycle()
    var hiding by rememberSaveable { mutableStateOf(false) }
    BackHandler(hiding) { hiding = false }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (hiding) "Hidden apps" else "Perch settings") },
                navigationIcon = {
                    IconButton({ if (hiding) hiding = false else onClose() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        if (hiding) {
            HiddenApps(settings, Modifier.padding(padding))
        } else {
            MainSettings(settings, askToBeHome, { hiding = true }, saveBackup, loadBackup, Modifier.padding(padding))
        }
    }
}

@Composable
private fun MainSettings(
    settings: Settings,
    askToBeHome: () -> Unit,
    editHidden: () -> Unit,
    saveBackup: () -> Unit,
    loadBackup: () -> Unit,
    modifier: Modifier,
) {
    val launcher = LocalLauncher.current
    val context = LocalContext.current
    val layout by launcher.layout.flow.collectAsStateWithLifecycle()
    val change = { edit: (Settings) -> Settings -> launcher.settings.update(edit); Unit }

    // These are turned on in Android's own settings, so look again whenever the user comes back.
    var isHome by remember { mutableStateOf(launcher.system.isDefaultHome()) }
    var gesturesOn by remember { mutableStateOf(GestureService.isEnabled) }
    var dotsOn by remember { mutableStateOf(NotificationDotsService.isEnabled(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isHome = launcher.system.isDefaultHome()
        gesturesOn = GestureService.isEnabled
        dotsOn = NotificationDotsService.isEnabled(context)
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        if (!isHome) Entry("Make Perch your home app", "The Home button still opens another launcher", onClick = askToBeHome)

        Heading("Home screen")
        Choice("Style", settings.homeStyle, HomeStyle.entries, { it.label }) { v -> change { it.copy(homeStyle = v) } }
        if (settings.homeStyle == HomeStyle.GRID) {
            Stepper("Columns", layout.cols / layout.span, 3..7) { v -> launcher.layout.update { it.regrid(cols = v * it.span) } }
            Stepper("Rows", layout.rows / layout.span, 4..9) { v -> launcher.layout.update { it.regrid(rows = v * it.span) } }
            Toggle("Fine grid", "Half-size spots, so icons can sit between the usual places and widgets resize in half steps", layout.span == 2) { v -> launcher.layout.update { it.refine(v) } }
            Stepper("Dock icons", layout.dockCols, 3..7) { v -> launcher.layout.update { it.regrid(dockCols = v) } }
            Toggle("App names", null, settings.homeLabels) { v -> change { it.copy(homeLabels = v) } }
            Toggle("Dock background", "Off lets the dock blend into the wallpaper", settings.dockBackground) { v -> change { it.copy(dockBackground = v) } }
            Toggle("Page dots", "Shows which home screen page you are on", settings.pageDots) { v -> change { it.copy(pageDots = v) } }
            Range("Dock position", settings.dockLift.toFloat(), -24f..40f, { if (it.roundToInt() == 0) "Normal" else if (it < 0) "Lower" else "Higher" }) { v -> change { it.copy(dockLift = v.roundToInt()) } }
        }

        Heading("Look")
        Choice("Theme", settings.preset, ThemePreset.entries, { it.label }, note = settings.preset.detail) { v ->
            change { v.applyTo(it) }
            launcher.layout.update { it.withTheme(v) }
        }
        Toggle("Match wallpaper", "Tints glass widgets and the dock with your wallpaper’s colour, and picks text that reads well on it", settings.matchWallpaper) { v -> change { it.copy(matchWallpaper = v) } }
        Choice("Light or dark", settings.theme, ThemeMode.entries, { it.label }) { v -> change { it.copy(theme = v) } }
        Range("Icon size", settings.iconScale, 0.75f..1.35f, { "${(it * 100).roundToInt()}%" }) { v -> change { it.copy(iconScale = v) } }
        Choice("Icon shape", settings.iconShape, IconShape.entries, { it.label }) { v -> change { it.copy(iconShape = v) } }
        val packs = remember { IconPack.installed(context) }
        Choice(
            "Icon pack", packs.firstOrNull { it.pkg == settings.iconPack }, listOf<IconPack.Installed?>(null) + packs,
            { it?.label ?: "None" },
            note = if (packs.isEmpty()) "Install any icon pack made for Nova or ADW and it will show up here" else null,
        ) { v -> change { it.copy(iconPack = v?.pkg) } }
        Toggle("Tinted icons", "Every icon takes on the wallpaper’s colours, keeping a hint of its own", settings.themedIcons) { v -> change { it.copy(themedIcons = v) } }
        Toggle("Simple icons", "Flattens busy icon backgrounds to one colour", settings.simpleIcons) { v -> change { it.copy(simpleIcons = v) } }
        if (!settings.themedIcons && settings.matchWallpaper) {
            Range("Blend icons with wallpaper", settings.iconBlend, 0f..0.5f, { "${(it * 200).roundToInt()}%" }) { v -> change { it.copy(iconBlend = v) } }
        }

        Heading("App drawer")
        Stepper("Columns", settings.drawerCols, 3..7) { v -> change { it.copy(drawerCols = v) } }
        Toggle("Sort into categories", "Adds a tab for each kind of app", settings.drawerCategories) { v -> change { it.copy(drawerCategories = v) } }
        Toggle("Work tab", "Shows apps from your work profile on their own", settings.workTab) { v -> change { it.copy(workTab = v) } }
        Toggle("Private tab", "Apps that open only after your screen lock", settings.privateTab) { v -> change { it.copy(privateTab = v) } }
        Toggle("Suggestions", "Shows the apps you open most in the top row", settings.drawerSuggestions) { v -> change { it.copy(drawerSuggestions = v) } }
        Toggle("Open the keyboard straight away", null, settings.drawerKeyboard) { v -> change { it.copy(drawerKeyboard = v) } }
        Range("Background", settings.drawerOpacity, 0.4f..1f, { "${(it * 100).roundToInt()}% solid" }) { v -> change { it.copy(drawerOpacity = v) } }
        Entry("Hidden apps", if (settings.hidden.isEmpty()) "None" else "${settings.hidden.size} hidden", onClick = editHidden)

        Heading("Gestures")
        Entry("Swipe up", "Opens the app drawer")
        GestureChoice("Swipe down", settings.swipeDown) { v -> change { it.copy(swipeDown = v) } }
        GestureChoice("Double tap", settings.doubleTap) { v -> change { it.copy(doubleTap = v) } }
        GestureChoice("Pinch in", settings.pinch) { v -> change { it.copy(pinch = v) } }
        Entry(
            "Perch gestures service",
            if (gesturesOn) "On" else "Off. Needed to lock the screen. Turn on Perch gestures under Accessibility.",
            onClick = { launcher.system.openGestureServiceSettings() },
        )

        Heading("Notification dots")
        Toggle("Show dots", "Marks apps that have a notification waiting", settings.dots) { v -> change { it.copy(dots = v) } }
        if (settings.dots) {
            Entry(
                "Notification access",
                if (dotsOn) "On" else "Off. Dots need this. Perch notes which app has a notification, never what it says.",
                onClick = { launcher.system.openDotsSettings() },
            )
        }

        Heading("Backup")
        Entry("Save a backup", "Your layout and settings, as one file", onClick = saveBackup)
        Entry("Restore a backup", "Replaces your current layout and settings", onClick = loadBackup)
        Spacer(Modifier.heightIn(min = 24.dp))
    }
}

@Composable
private fun HiddenApps(settings: Settings, modifier: Modifier) {
    val launcher = LocalLauncher.current
    val apps by launcher.apps.collectAsStateWithLifecycle()
    LazyColumn(modifier.fillMaxSize()) {
        item {
            Text(
                "Hidden apps leave the drawer and search. They stay installed, and stay on your home screen if you put them there.",
                Modifier.padding(24.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(apps.orEmpty(), key = { it.key.raw }) { app ->
            val hidden = app.key in settings.hidden
            AppRow(app, Modifier.clickable(role = Role.Checkbox) {
                launcher.settings.update { it.copy(hidden = if (hidden) it.hidden - app.key else it.hidden + app.key) }
            }) { Checkbox(hidden, null) }
        }
    }
}

@Composable
private fun AppRow(app: AppEntry, modifier: Modifier, end: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        IconImage(rememberIcon(app), 40.dp)
        Text(app.label, Modifier.weight(1f).padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge)
        end()
    }
}

@Composable
private fun Heading(text: String) = Text(
    text,
    Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun Entry(title: String, detail: String?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, end: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        end()
    }
}

@Composable
private fun Toggle(title: String, detail: String?, on: Boolean, onChange: (Boolean) -> Unit) =
    Entry(title, detail, Modifier.clickable(role = Role.Switch) { onChange(!on) }) { Switch(on, null, Modifier.padding(start = 16.dp)) }

@Composable
private fun Stepper(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) = Entry(title, null) {
    TextButton({ onChange(value - 1) }, enabled = value > range.first) { Text("−", style = MaterialTheme.typography.titleLarge) }
    Text("$value", style = MaterialTheme.typography.titleMedium)
    TextButton({ onChange(value + 1) }, enabled = value < range.last) { Text("+", style = MaterialTheme.typography.titleLarge) }
}

@Composable
private fun Range(title: String, value: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String, onChange: (Float) -> Unit) {
    var shown by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(show(shown), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(shown, { shown = it }, valueRange = range, onValueChangeFinished = { onChange(shown) })
    }
}

@Composable
private fun <T> Choice(title: String, value: T, options: List<T>, label: (T) -> String, note: String? = null, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Entry(title, label(value), onClick = { open = true })
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            LazyColumn {
                items(options) { option ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.RadioButton) {
                            open = false
                            onPick(option)
                        }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(option == value, null)
                        Text(label(option), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (note != null) item { Text(note, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text("Cancel") } },
    )
}

@Composable
private fun GestureChoice(title: String, value: Gesture, onPick: (Gesture) -> Unit) {
    val apps by LocalLauncher.current.apps.collectAsStateWithLifecycle()
    var pickingApp by remember { mutableStateOf(false) }
    val nameOf = { key: AppKey? -> apps?.firstOrNull { it.key == key }?.label ?: "an app" }
    Choice(title, value.action, GestureAction.entries, { if (it == GestureAction.APP && value.app != null) "Open ${nameOf(value.app)}" else it.label }) {
        if (it == GestureAction.APP) pickingApp = true else onPick(Gesture(it))
    }
    if (!pickingApp) return
    AlertDialog(
        onDismissRequest = { pickingApp = false },
        title = { Text("App to open") },
        text = {
            LazyColumn {
                items(apps.orEmpty(), key = { it.key.raw }) { app ->
                    AppRow(app, Modifier.clickable {
                        pickingApp = false
                        onPick(Gesture(GestureAction.APP, app.key))
                    })
                }
            }
        },
        confirmButton = { TextButton({ pickingApp = false }) { Text("Cancel") } },
    )
}
