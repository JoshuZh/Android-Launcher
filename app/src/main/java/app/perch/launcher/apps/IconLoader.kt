package app.perch.launcher.apps

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.core.graphics.ColorUtils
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
    /** The wallpaper's main colour (ARGB) for tinted icons, or null to use the system's own. */
    val tint: Int? = null,
    /** Flattens busy icon backgrounds to one colour, so the home screen looks calmer. */
    val simple: Boolean = false,
    /** How much of each app's own colour shows through a coloured icon. 0 makes every icon the same. */
    val hint: Float = 0.2f,
    /** A fixed colour for the symbol on coloured icons, or null to work it out from the plate. */
    val symbol: Int? = null,
    /** A ring around the icon, as a share of the icon's width. 0 is none. */
    val border: Float = 0f,
    /** The ring's colour, or null to match the symbol. */
    val borderColor: Int? = null,
    /** Draws a clean letter icon for apps with no icon of their own, or a busy picture for one. */
    val auto: Boolean = false,
    /** Goes up whenever the user's own icons change, so cached icons are redrawn. */
    val own: Int = 0,
    /** Fixed plate and symbol colours, for white or dark circle icons. */
    val plate: Int? = null,
    val glyph: Int? = null,
)

/** Draws app icons in the chosen style and keeps the results in memory. */
class IconLoader(private val context: Context) {
    val ownIcons = OwnIcons(context)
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
                // The user's own picture for this app comes first, then their imported pack, then an installed pack.
                val own = (ownIcons.customIcon(app.key) ?: ownIcons.packIcon(app.key.pkg))?.let { android.graphics.BitmapFactory.decodeFile(it.path) }
                val fromPack = if (own != null) null else style.pack?.let { pack(it) }?.icon("${app.key.pkg}/${app.key.cls}", density)
                val bitmap = when {
                    own != null -> fromPicture(own, style)
                    fromPack != null -> plain(fromPack)
                    else -> styled(info.getIcon(density), style, app.label)
                }
                badge(bitmap, app.isWork, info.user)
            } catch (e: RuntimeException) { // broken resources in someone else's app
                Log.w("Perch", "No icon for ${app.key.raw}", e)
                null
            }
        }?.also { cache.put(cacheKey(app, style), it) }
    }

    suspend fun load(shortcut: ShortcutInfo, style: IconStyle): ImageBitmap? = withContext(Dispatchers.Default) {
        try {
            launcherApps.getShortcutIconDrawable(shortcut, density)?.let { styled(it, style.copy(themed = false, auto = false), null).asImageBitmap() }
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

    /** A picture with its own see-through shape keeps it; a square picture is cut to the icon shape. */
    private fun fromPicture(picture: Bitmap, style: IconStyle): Bitmap {
        val scaled = createBitmap(size, size).also { Canvas(it).drawBitmap(picture, null, android.graphics.Rect(0, 0, size, size), Paint(Paint.FILTER_BITMAP_FLAG)) }
        if (coverage(scaled) < 0.95f) return scaled
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        return createBitmap(size, size).also { Canvas(it).drawPath(outline(style.shape, size.toFloat()), paint) }
    }

    private fun plain(icon: Drawable): Bitmap = createBitmap(size, size).also {
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(it))
    }

    private fun styled(icon: Drawable, style: IconStyle, label: String?): Bitmap {
        val content = createBitmap(size, size)
        val canvas = Canvas(content)
        val (plate, glyph) = colours(icon, style)
        if (style.auto && label != null && (isPlaceholder(icon) || isBusy(icon))) {
            // A clean letter in place of a missing icon or a busy picture that would look muddy at this size.
            drawLetter(canvas, label, if (style.themed) plate else vivid(averageColor(icon)), if (style.themed) glyph else Color.WHITE)
        } else if (style.themed) {
            drawTinted(canvas, icon, style)
        } else if (icon is AdaptiveIconDrawable) {
            val background = icon.background ?: ColorDrawable(Color.WHITE)
            if (style.simple && background !is ColorDrawable) canvas.drawColor(averageColor(background)) else drawLayer(canvas, background)
            icon.foreground?.let { drawLayer(canvas, it) }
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
        val path = outline(style.shape, size.toFloat())
        return createBitmap(size, size).also { out ->
            val c = Canvas(out)
            c.drawPath(path, paint)
            if (style.border > 0f) {
                // The ring sits just inside the outline, so it never changes the icon's size or shape.
                val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = size * style.border * 2
                    color = style.borderColor ?: if (style.themed) glyph else if (style.dark) 0xD9FFFFFF.toInt() else 0xCC1F2937.toInt()
                }
                c.withSave {
                    clipPath(path)
                    drawPath(path, ring)
                }
            }
        }
    }

    /** The plate and symbol colours for a coloured icon. */
    private fun colours(icon: Drawable, style: IconStyle): Pair<Int, Int> {
        if (style.plate != null) {
            val own = averageColor(icon)
            return ColorUtils.blendARGB(style.plate, own, style.hint * 0.5f) to (style.symbol ?: style.glyph ?: Color.DKGRAY)
        }
        val accent = style.tint ?: if (Build.VERSION.SDK_INT >= 31) themeColor("system_accent1_500") else 0xFF4A5BD0.toInt()
        val own = averageColor(icon)
        val plate = ColorUtils.blendARGB(
            if (style.dark) ColorUtils.blendARGB(accent, Color.BLACK, 0.72f) else ColorUtils.blendARGB(accent, Color.WHITE, 0.82f),
            own, style.hint,
        )
        val glyph = style.symbol ?: ColorUtils.blendARGB(
            if (style.dark) ColorUtils.blendARGB(accent, Color.WHITE, 0.72f) else ColorUtils.blendARGB(accent, Color.BLACK, 0.5f),
            own, style.hint * 1.1f,
        )
        return plate to glyph
    }

    private fun drawLetter(canvas: Canvas, label: String, plate: Int, glyph: Int) {
        canvas.drawColor(plate)
        val letter = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glyph
            textSize = size * 0.46f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bounds = android.graphics.Rect()
        paint.getTextBounds(letter, 0, letter.length, bounds)
        canvas.drawText(letter, size / 2f, size / 2f - bounds.exactCenterY(), paint)
    }

    /** Android's stand-in icon, shown for apps that ship none. */
    private fun isPlaceholder(icon: Drawable): Boolean {
        val stand = try { context.packageManager.defaultActivityIcon } catch (e: RuntimeException) { return false }
        fun small(d: Drawable) = createBitmap(16, 16).also { b ->
            val keep = android.graphics.Rect(d.bounds)
            d.setBounds(0, 0, 16, 16); d.draw(Canvas(b)); d.bounds = keep
        }
        return small(icon).sameAs(small(stand))
    }

    /**
     * A picture rather than a symbol: it fills the icon and has many different colours, like a photo or a detailed
     * painting. Those turn to mush at home screen size, so they get a letter icon when the option is on.
     */
    private fun isBusy(icon: Drawable): Boolean {
        val n = 24
        val b = createBitmap(n, n)
        val keep = android.graphics.Rect(icon.bounds)
        if (icon is AdaptiveIconDrawable) {
            val c = Canvas(b)
            icon.background?.let { it.setBounds(-n / 4, -n / 4, n + n / 4, n + n / 4); it.draw(c) }
            icon.foreground?.let { it.setBounds(-n / 4, -n / 4, n + n / 4, n + n / 4); it.draw(c) }
        } else {
            icon.setBounds(0, 0, n, n); icon.draw(Canvas(b))
        }
        icon.bounds = keep
        val buckets = HashSet<Int>()
        var solid = 0
        for (y in 0 until n) for (x in 0 until n) {
            val c = b.getPixel(x, y)
            if (Color.alpha(c) < 128) continue
            solid++
            buckets += (Color.red(c) shr 5 shl 6) or (Color.green(c) shr 5 shl 3) or (Color.blue(c) shr 5)
        }
        return solid > n * n * 0.8f && buckets.size > 70
    }

    /** A brighter, cleaner version of a colour, for letter icons. */
    private fun vivid(c: Int): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(c, hsl)
        hsl[1] = maxOf(hsl[1], 0.45f)
        hsl[2] = hsl[2].coerceIn(0.38f, 0.55f)
        return ColorUtils.HSLToColor(hsl)
    }

    /** Adaptive layers are 108dp wide with the middle 72dp visible. */
    private fun drawLayer(canvas: Canvas, layer: Drawable) = canvas.withSave {
        val extra = size / 4
        layer.setBounds(-extra, -extra, size + extra, size + extra)
        layer.draw(this)
    }

    /**
     * Tinted icons. The plate and the symbol both come from the wallpaper, with a share of the app's own colour
     * mixed in, so apps stay easy to tell apart. Apps that ship no themed symbol get one made from their own
     * artwork, so every icon on the screen matches rather than a few standing out.
     */
    private fun drawTinted(canvas: Canvas, icon: Drawable, style: IconStyle) {
        val (plate, glyph) = colours(icon, style)
        canvas.drawColor(plate)
        val mono = if (Build.VERSION.SDK_INT >= 33 && icon is AdaptiveIconDrawable) icon.monochrome else null
        if (mono != null) {
            mono.mutate().setTint(glyph)
            drawLayer(canvas, mono)
            return
        }
        val art = createBitmap(size, size)
        val artCanvas = Canvas(art)
        if (icon is AdaptiveIconDrawable) {
            icon.foreground?.let { drawLayer(artCanvas, it) }
        } else {
            val inset = (size * 0.16f).toInt()
            icon.setBounds(inset, inset, size - inset, size - inset)
            icon.draw(artCanvas)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = if (coverage(art) < 0.6f) {
            // A logo on a clear background: one solid symbol.
            PorterDuffColorFilter(glyph, PorterDuff.Mode.SRC_IN)
        } else {
            // Artwork that fills the icon: keep its light and shade, from the plate colour in the dark parts to the symbol colour in the light ones.
            duotone(plate, glyph)
        }
        canvas.drawBitmap(art, 0f, 0f, paint)
    }

    /** Maps brightness onto a two-colour ramp, keeping transparency as it is. */
    private fun duotone(dark: Int, light: Int): ColorMatrixColorFilter {
        fun row(from: Int, to: Int): FloatArray {
            val k = (to - from) / 255f
            return floatArrayOf(0.3f * k, 0.59f * k, 0.11f * k, 0f, from.toFloat())
        }
        val m = row(Color.red(dark), Color.red(light)) + row(Color.green(dark), Color.green(light)) +
            row(Color.blue(dark), Color.blue(light)) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
        return ColorMatrixColorFilter(ColorMatrix(m))
    }

    /** The share of the picture that is solid. */
    private fun coverage(bitmap: Bitmap): Float {
        var solid = 0
        var seen = 0
        for (y in 0 until bitmap.height step 6) for (x in 0 until bitmap.width step 6) {
            seen++
            if (Color.alpha(bitmap.getPixel(x, y)) > 128) solid++
        }
        return if (seen == 0) 0f else solid.toFloat() / seen
    }

    /** The average colour of a drawable's visible pixels, drawn small. */
    private fun averageColor(drawable: Drawable): Int {
        val small = createBitmap(12, 12)
        val bounds = android.graphics.Rect(drawable.bounds)
        drawable.setBounds(0, 0, 12, 12)
        drawable.draw(Canvas(small))
        drawable.bounds = bounds
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0L
        for (y in 0 until 12) for (x in 0 until 12) {
            val c = small.getPixel(x, y)
            val a = Color.alpha(c)
            if (a < 64) continue
            r += Color.red(c) * a
            g += Color.green(c) * a
            b += Color.blue(c) * a
            n += a
        }
        return if (n == 0L) Color.GRAY else Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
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
