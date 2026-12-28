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

/**
 * The phone's battery. [currentMa] is how much current is flowing (positive), [temperature] is in °C,
 * [toFullMs] is Android's own estimate of the time to a full charge, or -1 when it has none.
 */
data class Battery(
    val level: Int,
    val charging: Boolean,
    val temperature: Float? = null,
    val currentMa: Int? = null,
    val toFullMs: Long = -1,
    val plug: String? = null,
)

/** One reading of the battery level, kept to draw the last day and to work out how fast it's draining. */
data class BatterySample(val at: Long, val level: Int, val charging: Boolean)

/** The battery level, kept up to date while anything is listening. No permission is needed for this. */
class BatteryWatch(private val context: Context) {
    private val _battery = MutableStateFlow(Battery(-1, false))
    val battery: StateFlow<Battery> = _battery.asStateFlow()
    private val _history = MutableStateFlow<List<BatterySample>>(emptyList())
    /** Readings from the last day, oldest first. */
    val history: StateFlow<List<BatterySample>> = _history.asStateFlow()
    private val file = java.io.File(context.filesDir, "battery-history.txt")
    private var users = 0

    init {
        _history.value = try {
            file.takeIf { it.isFile }?.readLines()?.mapNotNull { line ->
                val p = line.split(',')
                if (p.size == 3) BatterySample(p[0].toLong(), p[1].toInt(), p[2] == "1") else null
            }.orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
    }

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
        val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val manager = context.getSystemService(BatteryManager::class.java)
        // Phones report this in microamps, a few in milliamps; anything this large must be microamps.
        val raw = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        val current = if (raw == Int.MIN_VALUE || raw == 0) null else kotlin.math.abs(if (kotlin.math.abs(raw) > 20_000) raw / 1000 else raw)
        val toFull = if (charging && android.os.Build.VERSION.SDK_INT >= 28) manager?.computeChargeTimeRemaining() ?: -1 else -1
        val plug = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Plugged in"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> null
        }
        val pct = if (level < 0) -1 else level * 100 / scale
        _battery.value = Battery(pct, charging, if (tenths == Int.MIN_VALUE) null else tenths / 10f, current, toFull, plug)
        if (pct >= 0) record(pct, charging)
    }

    private fun record(level: Int, charging: Boolean) {
        val now = System.currentTimeMillis()
        val list = _history.value
        val last = list.lastOrNull()
        if (last != null && last.level == level && last.charging == charging && now - last.at < 15 * 60_000) return
        val next = (list + BatterySample(now, level, charging)).filter { now - it.at < DAY }
        _history.value = next
        try {
            file.writeText(next.joinToString("\n") { "${it.at},${it.level},${if (it.charging) 1 else 0}" })
        } catch (_: java.io.IOException) {
        }
    }

    companion object {
        const val DAY = 24 * 60 * 60_000L

        /**
         * How long the battery should last, in ms, from the drain since it was last unplugged (or the last three
         * hours, whichever is shorter). Null until there's enough to go on: at least 20 minutes and a 2% drop.
         */
        fun timeLeft(history: List<BatterySample>, now: Long, level: Int): Long? {
            val since = history.takeLastWhile { !it.charging }.filter { now - it.at <= 3 * 60 * 60_000L }
            val first = since.firstOrNull() ?: return null
            val drop = first.level - level
            val spent = now - first.at
            if (spent < 20 * 60_000L || drop < 2) return null
            return (level * spent / drop.toDouble()).toLong()
        }

        /** How much it has gone up or down since it was last plugged in or unplugged, and over how long. */
        fun sinceSwitch(history: List<BatterySample>, now: Long, level: Int, charging: Boolean): Pair<Int, Long>? {
            val run = history.takeLastWhile { it.charging == charging }
            val first = run.firstOrNull() ?: return null
            return (level - first.level) to (now - first.at)
        }
    }
}
