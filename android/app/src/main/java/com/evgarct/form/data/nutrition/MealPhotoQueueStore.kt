package com.evgarct.form.data.nutrition

import android.content.Context
import com.evgarct.form.data.models.LocalPendingPhotoBatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Durable local queue for meal photo batches waiting for background upload by WorkManager.
 * Persists to `filesDir/meal_capture_queue/queue.json` so batches survive process death and
 * immediate screen lock after tapping Send.
 */
class MealPhotoQueueStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val queueFile: File
        get() = File(File(context.filesDir, "meal_capture_queue").apply { mkdirs() }, "queue.json")

    private val lock = Any()
    private val _pending = MutableStateFlow<List<LocalPendingPhotoBatch>>(loadFromDisk())
    val pending: StateFlow<List<LocalPendingPhotoBatch>> = _pending.asStateFlow()

    fun snapshot(): List<LocalPendingPhotoBatch> = _pending.value

    fun enqueue(batch: LocalPendingPhotoBatch) {
        synchronized(lock) {
            val next = _pending.value.filterNot { it.localId == batch.localId } + batch
            persistLocked(next)
        }
    }

    fun update(localId: String, transform: (LocalPendingPhotoBatch) -> LocalPendingPhotoBatch) {
        synchronized(lock) {
            val next = _pending.value.map { if (it.localId == localId) transform(it) else it }
            persistLocked(next)
        }
    }

    fun remove(localId: String, deleteFiles: Boolean = true) {
        synchronized(lock) {
            val next = _pending.value.filterNot { it.localId == localId }
            persistLocked(next)
        }
        if (deleteFiles) {
            File(File(context.filesDir, "meal_capture_queue"), localId).deleteRecursively()
        }
    }

    private fun loadFromDisk(): List<LocalPendingPhotoBatch> {
        val file = queueFile
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<LocalPendingPhotoBatch>>(file.readText())
        }.getOrDefault(emptyList())
    }

    private fun persistLocked(items: List<LocalPendingPhotoBatch>) {
        runCatching {
            queueFile.writeText(json.encodeToString(items))
        }
        _pending.value = items
    }
}
