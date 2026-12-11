package com.evgarct.form.work

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import com.evgarct.form.FormApp
import com.evgarct.form.core.network.ApiException
import com.evgarct.form.core.network.SessionExpiredException
import com.evgarct.form.data.models.CreateMealPhotoBatchRequest
import com.evgarct.form.data.models.CreateMealPhotoItemRequest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Drains [com.evgarct.form.data.nutrition.MealPhotoQueueStore] in the background via WorkManager.
 * Enqueued with [NetworkType.CONNECTED] and expedited execution so the user can tap Send and lock
 * the phone immediately without losing photos.
 */
class MealPhotoUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = FormApp.instance
        val queue = app.mealPhotoQueueStore
        val repo = app.mealPhotoRepository

        val pending = queue.snapshot()
        if (pending.isEmpty()) return Result.success()

        var needsRetry = false

        for (item in pending) {
            val existingFiles = item.photos.filter { File(it.fullPath).exists() }
            if (existingFiles.isEmpty()) {
                queue.remove(item.localId, deleteFiles = true)
                continue
            }

            try {
                val createReq = CreateMealPhotoBatchRequest(
                    mealDate = item.mealDate,
                    timezone = item.timezone,
                    mealType = item.mealType,
                    note = item.note?.takeIf { it.isNotBlank() },
                    photos = existingFiles.map { p ->
                        CreateMealPhotoItemRequest(
                            sizeBytes = p.sizeBytes,
                            thumbnailSizeBytes = p.thumbSizeBytes,
                            width = p.width,
                            height = p.height,
                            mimeType = "image/jpeg",
                            detectedBarcode = p.detectedBarcode
                        )
                    }
                )

                val created = repo.createBatch(createReq).getOrThrow()
                queue.update(item.localId) {
                    it.copy(remoteBatchId = created.batch.id, uploadedCount = 0, errorMessage = null)
                }

                existingFiles.forEachIndexed { idx, localPhoto ->
                    val target = created.uploads.getOrNull(idx) ?: return@forEachIndexed
                    repo.uploadFileToPresignedUrl(target.uploadUrl, File(localPhoto.fullPath), target.contentType)
                        .getOrThrow()
                    val thumbUrl = target.thumbnailUploadUrl
                    val thumbFile = File(localPhoto.thumbPath)
                    if (thumbUrl != null && thumbFile.exists()) {
                        repo.uploadFileToPresignedUrl(thumbUrl, thumbFile, "image/jpeg").getOrThrow()
                    }
                    queue.update(item.localId) { it.copy(uploadedCount = idx + 1) }
                }

                repo.completeBatch(created.batch.id).getOrThrow()
                queue.remove(item.localId, deleteFiles = true)
                _completedDates.tryEmit(item.mealDate)
            } catch (e: SessionExpiredException) {
                Log.w(TAG, "Session expired while uploading meal photo batch ${item.localId}")
                queue.update(item.localId) { it.copy(errorMessage = "Session expired") }
                return Result.failure()
            } catch (e: ApiException) {
                Log.e(TAG, "API error uploading meal photo batch ${item.localId}: ${e.code} ${e.message}")
                if (e.code in 400..499 && e.code != 408 && e.code != 429) {
                    queue.update(item.localId) { it.copy(errorMessage = e.message ?: "Upload rejected") }
                } else {
                    queue.update(item.localId) { it.copy(errorMessage = null) }
                    needsRetry = true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Transient error uploading meal photo batch ${item.localId}", e)
                needsRetry = true
            }
        }

        return if (needsRetry) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "MealPhotoUploadWorker"
        private const val UNIQUE_WORK_NAME = "meal-photo-upload-queue"

        private val _completedDates = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val completedDates: SharedFlow<String> = _completedDates.asSharedFlow()

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<MealPhotoUploadWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }
}
