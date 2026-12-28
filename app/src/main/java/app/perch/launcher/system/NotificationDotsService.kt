package app.perch.launcher.system

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Tracks which apps have a notification waiting. Only package names are kept, never the contents. */
class NotificationDotsService : NotificationListenerService() {
    override fun onListenerConnected() = refresh()
    override fun onListenerDisconnected() { waiting.value = emptySet() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val active = try {
            activeNotifications.orEmpty()
        } catch (_: SecurityException) { // called while the listener is being unbound
            return
        }
        val users = getSystemService(UserManager::class.java)
        waiting.value = active
            .filterNot { it.isOngoing || it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 }
            .filter { showsBadge(it) }
            .map { dotKey(it.packageName, users.getSerialNumberForUser(it.user)) }
            .toSet()
    }

    private fun showsBadge(sbn: StatusBarNotification): Boolean {
        val ranking = Ranking()
        return !currentRanking.getRanking(sbn.key, ranking) || ranking.canShowBadge()
    }

    companion object {
        private val waiting = MutableStateFlow<Set<String>>(emptySet())
        val dots: StateFlow<Set<String>> = waiting

        fun dotKey(pkg: String, user: Long) = "$pkg@$user"

        fun isEnabled(context: Context) =
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        fun component(context: Context) = ComponentName(context, NotificationDotsService::class.java)
    }
}
