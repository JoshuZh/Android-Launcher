package app.perch.launcher.system

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The song or video playing right now, from whichever app is playing it. */
data class Track(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val app: String,
)

/**
 * Follows media playing in other apps. Android only shares this with apps that may read notifications,
 * which Perch already asks for to show notification dots, so the same switch covers both.
 */
class NowPlaying(private val context: Context) {
    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track.asStateFlow()

    /** False until notification access is allowed. */
    private val _allowed = MutableStateFlow(false)
    val allowed: StateFlow<Boolean> = _allowed.asStateFlow()

    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listenerComponent = ComponentName(context, NotificationDotsService::class.java)
    private var controller: MediaController? = null
    private var listening = false

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() = refresh()
    }

    /** Starts following, or tries again after the user allows access. Safe to call often. */
    fun refresh() {
        val active = try {
            sessions?.getActiveSessions(listenerComponent).orEmpty()
        } catch (_: SecurityException) {
            _allowed.value = false
            follow(emptyList())
            return
        }
        _allowed.value = true
        if (!listening) {
            try {
                sessions?.addOnActiveSessionsChangedListener(sessionsChanged, listenerComponent)
                listening = true
            } catch (_: SecurityException) {
                // Access was taken away between the two calls; the next refresh tries again.
            }
        }
        follow(active)
    }

    fun playPause() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() = controller?.transportControls?.skipToNext()
    fun previous() = controller?.transportControls?.skipToPrevious()

    /** Opens the app that is playing. */
    fun openPlayer() {
        val c = controller ?: return
        c.sessionActivity?.let {
            try {
                it.send()
                return
            } catch (_: android.app.PendingIntent.CanceledException) {
                // fall back to the app's own launcher entry
            }
        }
        context.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
            context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun follow(active: List<MediaController>) {
        val best = active.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: active.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = best
            best?.registerCallback(callback)
        }
        publish()
    }

    private fun publish() {
        val c = controller
        val meta = c?.metadata
        if (c == null || meta == null) {
            _track.value = null
            return
        }
        val label = try {
            context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(c.packageName, 0)).toString()
        } catch (_: Exception) {
            c.packageName
        }
        _track.value = Track(
            title = meta.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(),
            artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty(),
            art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART),
            playing = c.playbackState?.state == PlaybackState.STATE_PLAYING,
            app = label,
        )
    }
}

data class Battery(val level: Int, val charging: Boolean)

/** The battery level, kept up to date while anything is listening. No permission is needed for this. */
class BatteryWatch(private val context: Context) {
    private val _battery = MutableStateFlow(Battery(-1, false))
    val battery: StateFlow<Battery> = _battery.asStateFlow()
    private var users = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = read(intent)
    }

    fun start() {
        if (users++ > 0) return
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
            ?.let(::read)
    }

    fun stop() {
        if (--users > 0) return
        users = 0
        try {
            context.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // not registered
        }
    }

    private fun read(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        _battery.value = Battery(if (level < 0) -1 else level * 100 / scale, charging)
    }
}
