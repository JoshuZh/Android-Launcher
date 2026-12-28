package app.perch.launcher.widgets

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.SizeF
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.ceil
import kotlin.math.hypot

class WidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        HoldableWidgetView(context)

    private companion object {
        const val HOST_ID = 1024
    }
}

/** A widget view that reports a long press even when the widget itself handles touches. */
@SuppressLint("ViewConstructor")
class HoldableWidgetView(context: Context) : AppWidgetHostView(context) {
    var onHold: () -> Unit = {}

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var held = false
    private val hold = Runnable {
        held = true
        onHold()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = false
                downX = event.x
                downY = event.y
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (hypot(event.x - downX, event.y - downY) > slop) removeCallbacks(hold)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> removeCallbacks(hold)
        }
        if (held && event.actionMasked != MotionEvent.ACTION_DOWN) {
            // The hold replaced the tap, so the widget must not also treat this as a click.
            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            return true
        }
        super.dispatchTouchEvent(event)
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        super.onDetachedFromWindow()
    }
}

data class WidgetGroup(val pkg: String, val label: String, val widgets: List<AppWidgetProviderInfo>)

class Widgets(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val host = WidgetHost(context.applicationContext)

    fun info(widgetId: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(widgetId)

    fun label(widgetId: Int): String? = info(widgetId)?.loadLabel(context.packageManager)

    fun available(): List<WidgetGroup> {
        val pm = context.packageManager
        return context.getSystemService(UserManager::class.java).userProfiles
            .flatMap { manager.getInstalledProvidersForProfile(it) }
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .groupBy { it.provider.packageName }
            .map { (pkg, widgets) ->
                val label = try {
                    pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                    pkg
                }
                WidgetGroup(pkg, label, widgets.sortedBy { it.loadLabel(pm).lowercase() })
            }
            .sortedBy { it.label.lowercase() }
    }

    /** Tells the widget how much room it has, so it can pick the right layout. Sizes are in dp. */
    fun reportSize(view: AppWidgetHostView, width: Float, height: Float) {
        if (Build.VERSION.SDK_INT >= 31) {
            view.updateAppWidgetSize(Bundle(), listOf(SizeF(width, height)))
        } else {
            @Suppress("DEPRECATION")
            view.updateAppWidgetSize(null, width.toInt(), height.toInt(), width.toInt(), height.toInt())
        }
    }

    /** Deletes widget ids that nothing on the home screen uses any more. */
    fun forgetAllExcept(used: Set<Int>) = host.appWidgetIds.filterNot { it in used }.forEach(host::deleteAppWidgetId)

    companion object {
        fun needsSetup(info: AppWidgetProviderInfo): Boolean {
            if (info.configure == null) return false
            if (Build.VERSION.SDK_INT < 28) return true
            val features = info.widgetFeatures
            val optional = if (Build.VERSION.SDK_INT >= 31) AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL else 0
            return optional == 0 || features and optional == 0
        }

        /** Cells needed for a widget, given its minimum size and the size of one cell, both in pixels. */
        fun span(minSize: Int, cell: Float, max: Int) =
            if (cell <= 0f) 1 else ceil(minSize / cell - 0.05f).toInt().coerceIn(1, max)
    }
}
