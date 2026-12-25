package com.evgarct.form.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.evgarct.form.core.network.ApiClient
import com.evgarct.form.data.models.CreateMealPhotoBatchRequest
import com.evgarct.form.data.models.CreateMealPhotoBatchResponse
import com.evgarct.form.data.models.MealPhotoBatch
import com.evgarct.form.data.models.MealPhotoBatchListResponse
import com.evgarct.form.data.models.MealPhotoBatchSingleResponse
import com.evgarct.form.data.models.MealPhotoUpdateItem
import com.evgarct.form.data.models.PatchMealPhotoBatchRequest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [onBatchQueued] runs after every call that puts a batch into Hermes' queue. Nothing polls for
 * queued batches at a short interval, so a new call of that kind must report it too.
 */
class MealPhotoRepository(
    private val apiClient: ApiClient,
    private val onBatchQueued: () -> Unit = {}
) {

    @OptIn(ExperimentalSerializationApi::class)
    private val requestJson = Json(apiClient.json) {
        explicitNulls = false
    }

    suspend fun listBatchesForDate(mealDate: String): Result<List<MealPhotoBatch>> = runCatching {
        val raw = apiClient.get("/api/nutrition/photo-batches", mapOf("date" to mealDate))
        apiClient.json.decodeFromString<MealPhotoBatchListResponse>(raw).batches
    }

    suspend fun listBatches(status: String? = null, limit: Int = 20): Result<List<MealPhotoBatch>> = runCatching {
        val params = buildMap {
            if (!status.isNullOrBlank()) put("status", status)
            put("limit", limit.toString())
        }
        val raw = apiClient.get("/api/nutrition/photo-batches", params)
        apiClient.json.decodeFromString<MealPhotoBatchListResponse>(raw).batches
    }

    suspend fun createBatch(request: CreateMealPhotoBatchRequest): Result<CreateMealPhotoBatchResponse> = runCatching {
        val body = requestJson.encodeToString(request)
        val raw = apiClient.postJson("/api/nutrition/photo-batches", body)
        apiClient.json.decodeFromString<CreateMealPhotoBatchResponse>(raw)
    }

    suspend fun uploadFileToPresignedUrl(url: String, file: File, contentType: String = "image/jpeg"): Result<Unit> = runCatching {
        apiClient.putBytesExternal(url, file.readBytes(), contentType)
    }

    suspend fun completeBatch(batchId: String): Result<MealPhotoBatch> = patchBatch(
        batchId,
        PatchMealPhotoBatchRequest(action = "complete")
    ).onSuccess { onBatchQueued() }

    suspend fun retryBatch(batchId: String): Result<MealPhotoBatch> = patchBatch(
        batchId,
        PatchMealPhotoBatchRequest(action = "retry")
    ).onSuccess { onBatchQueued() }

    suspend fun answerClarification(batchId: String, answer: String): Result<MealPhotoBatch> = patchBatch(
        batchId,
        PatchMealPhotoBatchRequest(clarificationAnswer = answer)
    ).onSuccess { onBatchQueued() }

    suspend fun setPhotoIncludeInPdf(batchId: String, photoId: String, includeInPdf: Boolean): Result<MealPhotoBatch> = patchBatch(
        batchId,
        PatchMealPhotoBatchRequest(
            photoUpdates = listOf(MealPhotoUpdateItem(photoId = photoId, includeInPdf = includeInPdf))
        )
    )

    suspend fun deleteBatch(batchId: String): Result<Unit> = runCatching {
        apiClient.delete("/api/nutrition/photo-batches/$batchId")
        Unit
    }

    suspend fun downloadPhotoBitmap(relativePath: String): Bitmap? = runCatching {
        val bytes = apiClient.getBytes(relativePath)
        if (bytes.isEmpty()) null else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    private suspend fun patchBatch(batchId: String, patch: PatchMealPhotoBatchRequest): Result<MealPhotoBatch> = runCatching {
        val body = requestJson.encodeToString(patch)
        val raw = apiClient.patchJson("/api/nutrition/photo-batches/$batchId", body)
        apiClient.json.decodeFromString<MealPhotoBatchSingleResponse>(raw).batch
    }
}
