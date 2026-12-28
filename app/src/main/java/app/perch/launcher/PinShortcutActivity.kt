package app.perch.launcher

import android.content.pm.LauncherApps
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import app.perch.launcher.data.ShortcutItem
import app.perch.launcher.ui.PerchTheme

/** Confirms an app's request to put something on the home screen, such as a web page from a browser. */
class PinShortcutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launcher = (application as LauncherApp).launcher
        val request = getSystemService(LauncherApps::class.java).getPinItemRequest(intent)
        val shortcut = request?.takeIf { it.isValid && it.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT }?.shortcutInfo
        if (shortcut == null) {
            if (request != null) launcher.system.say("Add widgets by holding an empty part of the home screen")
            finish()
            return
        }
        val label = (shortcut.shortLabel ?: shortcut.longLabel ?: "Shortcut").toString()
        setContent {
            CompositionLocalProvider(LocalLauncher provides launcher) {
                PerchTheme(launcher.settings.value) {
                    AlertDialog(
                        onDismissRequest = ::finish,
                        title = { Text("Add to home screen?") },
                        text = { Text(label) },
                        confirmButton = {
                            TextButton({
                                if (request.accept()) {
                                    launcher.layout.update {
                                        it.add { id -> ShortcutItem(id, shortcut.`package`, shortcut.id, launcher.serial(shortcut.userHandle), label) }
                                    }
                                }
                                finish()
                            }) { Text("Add") }
                        },
                        dismissButton = { TextButton(::finish) { Text("Cancel") } },
                    )
                }
            }
        }
    }
}
