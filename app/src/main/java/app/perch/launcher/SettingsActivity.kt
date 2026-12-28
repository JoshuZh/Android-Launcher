package app.perch.launcher

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.perch.launcher.ui.PerchTheme
import app.perch.launcher.ui.SettingsScreen
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : ComponentActivity() {
    private val launcher by lazy { (application as LauncherApp).launcher }

    private val askHome = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val text = launcher.exportBackup()
            val saved = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
                } catch (e: IOException) {
                    Log.w("Perch", "Backup failed", e)
                    false
                }
            }
            launcher.system.say(if (saved) "Backup saved" else "The backup could not be saved there")
        }
    }

    private val load = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                } catch (e: IOException) {
                    Log.w("Perch", "Restore failed", e)
                    null
                }
            }
            launcher.system.say(if (text != null && launcher.importBackup(text)) "Backup restored" else "That file isn’t a Perch backup")
        }
    }

    private val importPack = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val name = withContext(Dispatchers.IO) {
                try {
                    contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                } catch (e: Exception) {
                    null
                }
            } ?: "Your icon pack"
            val apps = launcher.apps.value.orEmpty()
            val count = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openInputStream(uri)?.use { launcher.icons.ownIcons.importPack(it, apps) } ?: 0
                } catch (e: Exception) {
                    Log.w("Perch", "Icon pack import failed", e)
                    0
                }
            }
            if (count > 0) {
                launcher.icons.clear()
                launcher.settings.update { it.copy(ownPack = name.substringBeforeLast('.'), ownIconsVersion = it.ownIconsVersion + 1) }
                launcher.system.say("Icons added for $count apps")
            } else {
                launcher.system.say("No pictures in that file matched your apps. Name each one after its app, like WhatsApp.png")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by launcher.settings.flow.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalLauncher provides launcher) {
                PerchTheme(settings) {
                    SettingsScreen(
                        onClose = ::finish,
                        askToBeHome = { askHome.launch(launcher.system.homeRoleRequest()) },
                        saveBackup = { save.launch("perch-backup.json") },
                        loadBackup = { load.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                        importIcons = { importPack.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                        removeIcons = {
                            launcher.icons.ownIcons.clearPack()
                            launcher.icons.clear()
                            launcher.settings.update { it.copy(ownPack = null, ownIconsVersion = it.ownIconsVersion + 1) }
                        },
                    )
                }
            }
        }
    }
}
