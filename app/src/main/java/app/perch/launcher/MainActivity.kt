package app.perch.launcher

import kotlinx.coroutines.launch
import android.app.Activity
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.WidgetItem
import app.perch.launcher.ui.HomeActions
import app.perch.launcher.ui.HomeScreen
import app.perch.launcher.ui.HomeState
import app.perch.launcher.ui.Ink
import app.perch.launcher.ui.LocalWallTint
import app.perch.launcher.ui.PerchTheme
import app.perch.launcher.ui.isDark
import app.perch.launcher.widgets.Widgets
import kotlinx.coroutines.plus

/** The home screen. */
class MainActivity : ComponentActivity(), HomeActions {
    private val launcher by lazy { (application as LauncherApp).launcher }
    internal val state by lazy { HomeState(launcher, lifecycleScope + AndroidUiDispatcher.Main) }
    private val wallpaper by lazy { WallpaperManager.getInstance(this) }

    private var ink by mutableStateOf(Ink.OnDark)
    private var wallTint by mutableStateOf<androidx.compose.ui.graphics.Color?>(null)
    private var isDefaultHome by mutableStateOf(true)

    /** A widget part way through being added: Android may ask permission, then the widget may ask for setup. */
    private var adding: PendingWidget? = null

    private data class PendingWidget(val id: Int, val w: Int, val h: Int, val page: Int)

    private val askHome = registerForActivityResult(StartActivityForResult()) { isDefaultHome = launcher.system.isDefaultHome() }

    private var iconFor: AppKey? = null
    private val pickPicture = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        val app = iconFor ?: return@registerForActivityResult
        iconFor = null
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    contentResolver.openInputStream(uri)?.use { launcher.icons.ownIcons.setCustom(app, it) } == true
                } catch (e: Exception) {
                    false
                }
            }
            if (saved) {
                launcher.icons.clear()
                launcher.settings.update { it.copy(ownIconsVersion = it.ownIconsVersion + 1) }
            } else {
                launcher.system.say("That picture couldn’t be used")
            }
        }
    }

    override fun pickIcon(app: AppKey) {
        iconFor = app
        pickPicture.launch(arrayOf("image/*"))
    }

    private val confirmLock = registerForActivityResult(StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) state.privateOpen = true }

    private val bindWidget = registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) setUpWidget() else abandonWidget()
    }

    private val onWallpaperChanged = WallpaperManager.OnColorsChangedListener { colors, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) {
            launcher.icons.clear()
            useInkFor(colors)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clear = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        savedInstanceState?.getIntArray(ADDING)?.let { (id, w, h, page) -> adding = PendingWidget(id, w, h, page) }

        if (Build.VERSION.SDK_INT >= 27) {
            wallpaper.addOnColorsChangedListener(onWallpaperChanged, Handler(Looper.getMainLooper()))
            useInkFor(wallpaper.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
        }

        setContent {
            val settings by launcher.settings.flow.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalLauncher provides launcher, LocalWallTint provides wallTint.takeIf { settings.matchWallpaper }) {
                PerchTheme(settings) {
                    val dark = isDark(settings.theme)
                    val drawerOpen = state.drawer.targetValue > 0.5f
                    val sheetOpen = state.sheet != null
                    LaunchedEffect(dark, drawerOpen, sheetOpen, ink) {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = if (drawerOpen) !dark else ink == Ink.OnLight && !sheetOpen
                            isAppearanceLightNavigationBars = if (drawerOpen || sheetOpen) !dark else ink == Ink.OnLight
                        }
                    }
                    // With Perch's own top bar, Android's is hidden on the home screen; a swipe from the top still shows it.
                    LaunchedEffect(settings.ownStatusBar) {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            if (settings.ownStatusBar) hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
                            else show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
                        }
                    }
                    HomeScreen(state, this, ink, isDefaultHome)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        launcher.widgets.host.startListening()
    }

    override fun onRestart() {
        super.onRestart()
        // Back from an app: let the home screen settle in, unless something is open over it.
        if (state.drawer.value == 0f && state.openFolder == null) state.playSettle()
    }

    override fun onResume() {
        super.onResume()
        isDefaultHome = launcher.system.isDefaultHome()
    }

    override fun onStop() {
        super.onStop()
        launcher.widgets.host.stopListening()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 27) wallpaper.removeOnColorsChangedListener(onWallpaperChanged)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN) state.goHome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        adding?.let { outState.putIntArray(ADDING, intArrayOf(it.id, it.w, it.h, it.page)) }
    }

    private fun useInkFor(colors: WallpaperColors?) {
        val primary = colors?.primaryColor
        // Android 12 says outright whether dark text suits the wallpaper. Before that, judge by its main colour.
        val wantsDarkText = when {
            colors == null -> false
            Build.VERSION.SDK_INT >= 31 -> colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
            else -> primary != null && primary.luminance() > 0.6f
        }
        ink = if (wantsDarkText) Ink.OnLight else Ink.OnDark
        wallTint = primary?.let { androidx.compose.ui.graphics.Color(it.toArgb()) }
    }

    // region HomeActions

    override fun open(app: AppKey, from: Rect) {
        if (launcher.system.open(app, from.toAndroid(), growFrom(from))) launcher.opened(app)
    }

    override fun open(shortcut: ShortcutInfo, from: Rect) {
        launcher.system.open(shortcut, from.toAndroid(), growFrom(from))
    }

    override fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    override fun askToBeHome() = askHome.launch(launcher.system.homeRoleRequest())

    override fun unlockPrivate() {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isDeviceSecure) {
            state.privateOpen = true
            launcher.system.say("Set a screen lock in Android settings to keep Private apps locked")
            return
        }
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricPrompt.Builder(this)
                .setTitle("Unlock Private apps")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        state.privateOpen = true
                    }
                })
        } else {
            @Suppress("DEPRECATION")
            val ask = keyguard.createConfirmDeviceCredentialIntent("Unlock Private apps", null)
            if (ask == null) state.privateOpen = true else confirmLock.launch(ask)
        }
    }

    override fun addWidget(info: AppWidgetProviderInfo, w: Int, h: Int) {
        val id = launcher.widgets.host.allocateAppWidgetId()
        adding = PendingWidget(id, w, h, state.page)
        if (launcher.widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) {
            setUpWidget()
        } else {
            bindWidget.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile),
            )
        }
    }

    // endregion

    private fun setUpWidget() {
        val pending = adding ?: return
        val info = launcher.widgets.info(pending.id) ?: return abandonWidget()
        if (!Widgets.needsSetup(info)) return finishWidget()
        try {
            launcher.widgets.host.startAppWidgetConfigureActivityForResult(this, pending.id, 0, SET_UP_WIDGET, null)
        } catch (e: ActivityNotFoundException) {
            Log.w("Perch", "Widget setup screen is missing", e)
            finishWidget()
        } catch (e: SecurityException) {
            Log.w("Perch", "Widget setup screen is not open to other apps", e)
            finishWidget()
        }
    }

    // The widget host starts setup screens itself and only reports back through this older callback.
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SET_UP_WIDGET) if (resultCode == Activity.RESULT_OK) finishWidget() else abandonWidget()
    }

    private fun finishWidget() {
        val pending = adding ?: return
        val provider = launcher.widgets.info(pending.id)?.provider?.flattenToString() ?: return abandonWidget()
        launcher.layout.update { it.add(pending.page, pending.w, pending.h) { id -> WidgetItem(id, pending.id, provider) } }
        state.pageToShow = launcher.layout.value.placed.firstOrNull { (it.item as? WidgetItem)?.widgetId == pending.id }?.page
        adding = null
    }

    private fun abandonWidget() {
        adding?.let { launcher.widgets.host.deleteAppWidgetId(it.id) }
        adding = null
    }

    private fun growFrom(from: Rect): Bundle? {
        if (from.isEmpty) return null
        return ActivityOptions.makeScaleUpAnimation(
            window.decorView, from.left.toInt(), from.top.toInt(), from.width.toInt(), from.height.toInt(),
        ).toBundle()
    }

    private fun Rect.toAndroid() = if (isEmpty) null else android.graphics.Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())

    private companion object {
        const val SET_UP_WIDGET = 7
        const val ADDING = "adding_widget"
    }
}
