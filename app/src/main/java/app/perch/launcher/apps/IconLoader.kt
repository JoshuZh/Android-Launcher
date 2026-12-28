package app.perch.launcher.apps

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import app.perch.launcher.data.IconShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class IconStyle(
    val shape: IconShape = IconShape.SYSTEM,
    val pack: String? = null,
    val themed: Boolean = false,
    val dark: Boolean = false,
)

/** Draws app icons in the chosen style and keeps the results in memory. */
class IconLoader(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val density = (context.resources.displayMetrics.densityDpi * 1.5f).toInt()
    private val size = (64 * context.resources.displayMetrics.density).toInt().coerceIn(96, 288)
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }
    private val packLock = Mutex()
    private var loadedPack: Pair<String, IconPack?>? = null

    fun cached(app: AppEntry, style: IconStyle): ImageBitmap? = cache.get(cacheKey(app, style))

    suspend fun load(app: AppEntry, style: IconStyle): ImageBitmap? = withContext(Dispatchers.Default) {
        cached(app, style) ?: app.info?.let { info ->
            try {
                val fromPack = style.pack?.let { pack(it) }?.icon("${app.key.pkg}/${app.key.cls}", density)
                val bitmap = if (fromPack != null) plain(fromPack) else styled(info.getIcon(density), style)
                badge(bitmap, app.isWork, info.user)
            } catch (e: RuntimeException) { // broken resources in someone else's app
                Log.w("Perch", "No icon for ${app.key.raw}", e)
                null
            }
        }?.also { cache.put(cacheKey(app, style), it) }
    }

    suspend fun load(shortcut: ShortcutInfo, style: IconStyle): ImageBitmap? = withContext(Dispatchers.Default) {
        try {
            launcherApps.getShortcutIconDrawable(shortcut, density)?.let { styled(it, style.copy(themed = false)).asImageBitmap() }
        } catch (e: RuntimeException) {
            Log.w("Perch", "No icon for shortcut", e)
            null
        }
    }

    /** Themed icons follow the wallpaper colours, so they must be redrawn when those change. */
    fun clear() = cache.evictAll()

    private fun cacheKey(app: AppEntry, style: IconStyle) = "${app.key.raw}|${app.revision}|$style"

    private suspend fun pack(pkg: String): IconPack? = packLock.withLock {
        loadedPack?.takeIf { it.first == pkg }?.let { return it.second }
        IconPack.load(context, pkg).also { loadedPack = pkg to it }
    }

    private fun badge(bitmap: Bitmap, isWork: Boolean, user: android.os.UserHandle): ImageBitmap {
        if (!isWork) return bitmap.asImageBitmap()
        val badged = context.packageManager.getUserBadgedIcon(android.graphics.drawable.BitmapDrawable(context.resources, bitmap), user)
        return plain(badged).asImageBitmap()
    }

    private fun plain(icon: Drawable): Bitmap = createBitmap(size, size).also {
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(it))
    }

    private fun styled(icon: Drawable, style: IconStyle): Bitmap {
        val content = createBitmap(size, size)
        val canvas = Canvas(content)
        if (icon is AdaptiveIconDrawable) {
            val mono = if (style.themed && Build.VERSION.SDK_INT >= 33) icon.monochrome else null
            if (mono != null) {
                canvas.drawColor(themeColor(if (style.dark) "system_accent1_800" else "system_accent1_100"))
                mono.mutate().setTint(themeColor(if (style.dark) "system_accent1_100" else "system_accent1_700"))
                drawLayer(canvas, mono)
            } else {
                drawLayer(canvas, icon.background ?: ColorDrawable(Color.WHITE))
                icon.foreground?.let { drawLayer(canvas, it) }
            }
        } else {
            // Older icons have no layers: sit them on a plate so every icon has the same outline.
            canvas.drawColor(Color.WHITE)
            val inset = (size * 0.14f).toInt()
            icon.setBounds(inset, inset, size - inset, size - inset)
            icon.draw(canvas)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        return createBitmap(size, size).also { Canvas(it).drawPath(outline(style.shape, size.toFloat()), paint) }
    }

    /** Adaptive layers are 108dp wide with the middle 72dp visible. */
    private fun drawLayer(canvas: Canvas, layer: Drawable) = canvas.withSave {
        val extra = size / 4
        layer.setBounds(-extra, -extra, size + extra, size + extra)
        layer.draw(this)
    }

    private fun themeColor(name: String): Int {
        val id = context.resources.getIdentifier(name, "color", "android")
        return if (id != 0) context.getColor(id) else Color.GRAY
    }

    companion object {
        /** Leaves a hair of room so anti-aliased edges are not cut off. */
        fun outline(shape: IconShape, size: Float): Path {
            val box = RectF(0f, 0f, size, size).apply { inset(size * 0.01f, size * 0.01f) }
            val radius = box.width() / 2
            return Path().apply {
                when (shape) {
                    IconShape.SYSTEM -> {
                        set(AdaptiveIconDrawable(ColorDrawable(), ColorDrawable()).apply { setBounds(0, 0, 100, 100) }.iconMask)
                        transform(Matrix().apply { setRectToRect(RectF(0f, 0f, 100f, 100f), box, Matrix.ScaleToFit.FILL) })
                    }
                    IconShape.CIRCLE -> addOval(box, Path.Direction.CW)
                    IconShape.SQUARE -> addRoundRect(box, size * 0.06f, size * 0.06f, Path.Direction.CW)
                    IconShape.ROUNDED -> addRoundRect(box, size * 0.24f, size * 0.24f, Path.Direction.CW)
                    IconShape.TEARDROP -> addRoundRect(
                        box,
                        floatArrayOf(radius, radius, radius, radius, size * 0.1f, size * 0.1f, radius, radius),
                        Path.Direction.CW,
                    )
                    IconShape.SQUIRCLE -> {
                        for (step in 0 until 120) {
                            val angle = 2 * Math.PI * step / 120
                            val x = box.centerX() + radius * superellipse(cos(angle))
                            val y = box.centerY() + radius * superellipse(sin(angle))
                            if (step == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }
                }
            }
        }

        private fun superellipse(v: Double) = (sign(v) * abs(v).pow(2.0 / 4.2)).toFloat()
    }
}
