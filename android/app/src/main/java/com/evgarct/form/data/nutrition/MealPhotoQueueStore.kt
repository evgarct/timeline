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

    /**
     * Keeps device storage tidy: drops queued batches older than 7 days, removes orphaned queue
     * folders not referenced in queue.json, and sweeps draft camera files older than 24 hours.
     */
    fun cleanupStaleLocalFiles(nowMillis: Long = System.currentTimeMillis()) {
        val sevenDaysMs = 7L * 24 * 60 * 60 * 1000
        val oneDayMs = 24L * 60 * 60 * 1000

        val activeIds: Set<String>
        synchronized(lock) {
            val expired = _pending.value.filter { nowMillis - it.createdAtMillis > sevenDaysMs }
            if (expired.isNotEmpty()) {
                val keep = _pending.value.filterNot { nowMillis - it.createdAtMillis > sevenDaysMs }
                persistLocked(keep)
                expired.forEach { File(File(context.filesDir, "meal_capture_queue"), it.localId).deleteRecursively() }
            }
            activeIds = _pending.value.map { it.localId }.toSet()
        }

        val queueRoot = File(context.filesDir, "meal_capture_queue")
        queueRoot.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name !in activeIds) {
                child.deleteRecursively()
            }
        }

        val draftDir = File(context.cacheDir, "food_capture_drafts")
        draftDir.listFiles()?.forEach { file ->
            if (nowMillis - file.lastModified() > oneDayMs) {
                file.delete()
            }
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
