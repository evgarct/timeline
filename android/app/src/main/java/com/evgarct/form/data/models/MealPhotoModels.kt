package com.evgarct.form.data.models

import kotlinx.serialization.Serializable

@Serializable
data class MealPhotoItem(
    val id: String,
    val sortOrder: Int = 0,
    val role: String = "dish",
    val includeInPdf: Boolean = true,
    val detectedBarcode: String? = null,
    val mimeType: String = "image/jpeg",
    val width: Int? = null,
    val height: Int? = null,
    val sizeBytes: Int = 0,
    val url: String = "",
    val thumbnailUrl: String = "",
    val expiresAt: String = "",
    val createdAt: String = ""
)

@Serializable
data class MealPhotoBatch(
    val id: String,
    val mealDate: String,
    val timezone: String,
    val mealType: String,
    val note: String? = null,
    val status: String,
    val clarificationQuestion: String? = null,
    val clarificationOptions: List<String> = emptyList(),
    val clarificationAnswer: String? = null,
    val errorMessage: String? = null,
    val linkedEntryIds: List<String> = emptyList(),
    val expiresAt: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
    val photos: List<MealPhotoItem> = emptyList()
) {
    val parsedMealType: MealType
        get() = MealType.entries.firstOrNull { it.name.equals(mealType, ignoreCase = true) } ?: MealType.LUNCH

    val isPending: Boolean
        get() = status in setOf("uploading", "queued", "parsing", "needs_clarification")

    val isProcessing: Boolean
        get() = status in setOf("uploading", "queued", "parsing")
}

@Serializable
data class MealPhotoBatchListResponse(
    val batches: List<MealPhotoBatch> = emptyList()
)

@Serializable
data class MealPhotoBatchSingleResponse(
    val batch: MealPhotoBatch
)

@Serializable
data class CreateMealPhotoItemRequest(
    val sizeBytes: Int,
    val thumbnailSizeBytes: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val mimeType: String = "image/jpeg",
    val detectedBarcode: String? = null
)

@Serializable
data class CreateMealPhotoBatchRequest(
    val mealDate: String,
    val timezone: String,
    val mealType: String,
    val note: String? = null,
    val photos: List<CreateMealPhotoItemRequest>
)

@Serializable
data class MealPhotoPresignedUpload(
    val photoId: String,
    val contentType: String = "image/jpeg",
    val uploadUrl: String,
    val thumbnailUploadUrl: String? = null
)

@Serializable
data class CreateMealPhotoBatchResponse(
    val batch: MealPhotoBatch,
    val uploads: List<MealPhotoPresignedUpload>
)

@Serializable
data class MealPhotoUpdateItem(
    val photoId: String,
    val role: String? = null,
    val includeInPdf: Boolean? = null
)

@Serializable
data class PatchMealPhotoBatchRequest(
    val mealDate: String? = null,
    val mealType: String? = null,
    val note: String? = null,
    val clarificationAnswer: String? = null,
    val action: String? = null,
    val photoUpdates: List<MealPhotoUpdateItem>? = null
)

@Serializable
data class LocalPendingPhoto(
    val fullPath: String,
    val thumbPath: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Int,
    val thumbSizeBytes: Int,
    val detectedBarcode: String? = null
)

@Serializable
data class LocalPendingPhotoBatch(
    val localId: String,
    val mealDate: String,
    val timezone: String,
    val mealType: String,
    val note: String? = null,
    val photos: List<LocalPendingPhoto>,
    val uploadedCount: Int = 0,
    val remoteBatchId: String? = null,
    val errorMessage: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val parsedMealType: MealType
        get() = MealType.entries.firstOrNull { it.name.equals(mealType, ignoreCase = true) } ?: MealType.LUNCH
}
