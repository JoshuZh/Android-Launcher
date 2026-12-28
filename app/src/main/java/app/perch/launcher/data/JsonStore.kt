package app.perch.launcher.data

import android.util.AtomicFile
import android.util.Log
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

val PerchJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true // so a later change of defaults can't rearrange a saved home screen
}

/** One value held in memory and written to a JSON file whenever it changes. */
class JsonStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    default: () -> T,
    scope: CoroutineScope,
) {
    /** False on first run, and after a damaged file had to be set aside. */
    var existed = false
        private set

    private val state = MutableStateFlow(read() ?: default())
    private val writing = Mutex()
    val flow: StateFlow<T> = state
    val value: T get() = state.value

    init {
        scope.launch { state.drop(1).collectLatest { save(it) } }
    }

    fun update(change: (T) -> T): T = state.updateAndGet(change)

    private suspend fun save(value: T) = withContext(Dispatchers.IO) {
        writing.withLock {
            val target = AtomicFile(file)
            val out = target.startWrite()
            try {
                out.write(PerchJson.encodeToString(serializer, value).toByteArray())
                target.finishWrite(out)
            } catch (e: java.io.IOException) {
                target.failWrite(out)
                Log.e("Perch", "Could not save ${file.name}", e)
            }
        }
    }

    private fun read(): T? {
        if (!file.exists()) return null
        return try {
            PerchJson.decodeFromString(serializer, AtomicFile(file).readFully().decodeToString()).also { existed = true }
        } catch (e: Exception) {
            Log.e("Perch", "${file.name} is unreadable; keeping a copy and starting fresh", e)
            file.copyTo(File(file.path + ".bad"), overwrite = true)
            null
        }
    }
}
