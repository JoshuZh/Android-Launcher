package app.perch.launcher.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import app.perch.launcher.data.AppKey
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import androidx.core.graphics.scale

/**
 * Icons the user brings in themselves: a zip of pictures named after apps (an icon pack of their own), and single
 * pictures picked for one app. Every picture is decoded and saved again as a small PNG, so nothing from a zip is
 * ever written to storage as it came.
 */
class OwnIcons(context: Context) {
    private val root = File(context.filesDir, "icons")
    private val pack = File(root, "pack")
    private val custom = File(root, "custom")

    fun packIcon(pkg: String): File? = File(pack, "${safe(pkg)}.png").takeIf { it.isFile }
    fun customIcon(key: AppKey): File? = File(custom, "${safe(key.raw)}.png").takeIf { it.isFile }
    fun hasCustom(key: AppKey) = customIcon(key) != null

    /**
     * Reads a zip of pictures and keeps those whose file name matches an app's package name or label,
     * like "com.whatsapp.png" or "WhatsApp.png". Returns how many apps got an icon.
     */
    fun importPack(input: InputStream, apps: List<AppEntry>): Int {
        val byName = HashMap<String, String>()
        apps.forEach { app ->
            byName.putIfAbsent(norm(app.key.pkg), app.key.pkg)
            byName.putIfAbsent(norm(app.label), app.key.pkg)
        }
        val found = HashMap<String, Bitmap>()
        ZipInputStream(input.buffered()).use { zip ->
            var seen = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++seen > 4000) break
                if (entry.isDirectory) continue
                val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext !in setOf("png", "webp", "jpg", "jpeg")) continue
                val pkg = byName[norm(name.substringBeforeLast('.'))] ?: continue
                if (pkg in found) continue
                val bytes = readCapped(zip, 4 * 1024 * 1024) ?: continue
                decode(bytes)?.let { found[pkg] = it }
            }
        }
        if (found.isEmpty()) return 0
        pack.deleteRecursively()
        pack.mkdirs()
        found.forEach { (pkg, bitmap) -> write(File(pack, "${safe(pkg)}.png"), bitmap) }
        return found.size
    }

    fun clearPack() = pack.deleteRecursively()

    fun setCustom(key: AppKey, input: InputStream): Boolean {
        val bytes = readCapped(input, 12 * 1024 * 1024) ?: return false
        val bitmap = decode(bytes) ?: return false
        custom.mkdirs()
        return write(File(custom, "${safe(key.raw)}.png"), bitmap)
    }

    fun clearCustom(key: AppKey) = File(custom, "${safe(key.raw)}.png").delete()

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val full = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        // Square it from the middle, then bring it to icon size.
        val side = minOf(full.width, full.height)
        val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
        return if (side == SIZE) square else square.scale(SIZE, SIZE)
    }

    private fun write(file: File, bitmap: Bitmap) = try {
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } catch (e: IOException) {
        Log.w("Perch", "Could not save an icon", e)
        false
    }

    private fun readCapped(input: InputStream, max: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > max) return null
        }
        return out.toByteArray()
    }

    companion object {
        const val SIZE = 192
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_")
    }
}
